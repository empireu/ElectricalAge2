package org.eln2.mc.common.content.guns

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.Holder
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientGamePacketListener
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.util.Mth
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.damagesource.DamageType
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.monster.Enemy
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import org.ageseries.libage.data.*
import org.eln2.mc.MODID
import org.eln2.mc.OnClientThread
import org.eln2.mc.OnServerThread
import org.eln2.mc.client.guns.GunMounts
import org.eln2.mc.common.content.modules.Eln2Firearms
import org.eln2.mc.extensions.eln2StandardBlockProperties
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * @param turnRate Degrees per second.
 * @param pitches Degrees, where the horizon is 0 and negative angles point up.
 * */
data class GunTurretOptions(
    val range: Quantity<Distance>,
    val turnRate: Double,
    val pitches: ClosedFloatingPointRange<Double>
)

class GunTurretBlock : HorizontalDirectionalBlock(eln2StandardBlockProperties().noOcclusion()), EntityBlock {
    init {
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        pBuilder.add(FACING)
    }

    override fun getStateForPlacement(pContext: BlockPlaceContext): BlockState =
        defaultBlockState().setValue(FACING, pContext.horizontalDirection)

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = GunTurretBlockEntity(pPos, pState)

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T> = BlockEntityTicker { level, _, _, blockEntity ->
        if (blockEntity is GunTurretBlockEntity) {
            if (level.isClientSide) {
                blockEntity.clientTick()
            }
            else {
                blockEntity.serverTick()
            }
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        listOf("purpose", "use", "creative").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.gun_turret.$it").withStyle(ChatFormatting.GRAY))
        }
    }

    @Deprecated("Deprecated in Java")
    override fun getShape(
        pState: BlockState,
        pLevel: BlockGetter,
        pPos: BlockPos,
        pContext: CollisionContext
    ): VoxelShape = SHAPE

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult {
        val turret = pLevel.getBlockEntity(pPos) as? GunTurretBlockEntity
            ?: return InteractionResult.PASS

        val stack = pPlayer.getItemInHand(pHand)
        val isTaking = stack.isEmpty && !turret.gunStack.isEmpty && pHand == InteractionHand.MAIN_HAND

        if (stack.item !is GunItem && !isTaking) {
            return InteractionResult.PASS
        }

        if (!pLevel.isClientSide) {
            val previousGun = turret.exchangeGun(stack.split(1))

            if (!previousGun.isEmpty) {
                pPlayer.inventory.placeItemBackInInventory(previousGun)
            }
        }

        return InteractionResult.sidedSuccess(pLevel.isClientSide)
    }

    @Deprecated("Deprecated in Java")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block)) {
            (pLevel.getBlockEntity(pPos) as? GunTurretBlockEntity)?.let {
                Containers.dropItemStack(
                    pLevel, pPos.x.toDouble(), pPos.y.toDouble(), pPos.z.toDouble(), it.gunStack
                )
            }
        }

        @Suppress("DEPRECATION")
        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }

    companion object {
        private val SHAPE = Shapes.or(
            box(1.5, 0.0, 1.5, 14.5, 1.5, 14.5),
            box(4.0, 1.5, 4.0, 12.0, 11.0, 12.0)
        )
    }
}

/**
 * Points its gun at hostile mobs and shoots them. It needs no ammunition and no energy.
 * */
class GunTurretBlockEntity(pos: BlockPos, state: BlockState) :
    BlockEntity(Eln2Firearms.GUN_TURRET_BLOCK_ENTITY.get(), pos, state),
    GunMount
{
    private val options get() = Eln2Firearms.GUN_TURRET_OPTIONS

    override var gunStack: ItemStack = ItemStack.EMPTY
        private set

    override val pivot: Vec3 = Vec3.atBottomCenterOf(pos).add(0.0, PIVOT_HEIGHT, 0.0)

    override val isGone get() = isRemoved

    private val serverLevel get() = level as ServerLevel

    private val restingYaw get() = blockState.getValue(HorizontalDirectionalBlock.FACING).toYRot()

    var yaw = state.getValue(HorizontalDirectionalBlock.FACING).toYRot()
        private set

    var pitch = 0.0f
        private set

    private var previousYaw = yaw
    private var previousPitch = pitch
    private var receivedYaw = yaw
    private var receivedPitch = pitch

    private var ticks = 0
    private var nextAlertTime = 0
    private var nextSearchTime = 0

    /**
     * Counts up while the gun charges, null otherwise.
     * */
    private var sequenceTicks: Int? = null

    private val cadence = GunCadence { ticks }
    private val accuracy = GunAccuracyState()

    var target: LivingEntity? = null
        private set

    private val gunner = object : Gunner {
        override val level get() = serverLevel
        override val origin get() = pivot
        override val velocity: Vec3 get() = Vec3.ZERO
        override val reference = GunnerReference.Mount(blockPos)
        override val player get() = null

        override fun owns(entity: Entity) = false

        override fun tryAlert(interval: Int): Boolean {
            if (ticks < nextAlertTime) {
                return false
            }

            nextAlertTime = ticks + interval

            return true
        }

        override fun createDamageSource(type: Holder<DamageType>) =
            MachineDamageSource(type, blockState.block.name)
    }

    override fun findDirection(partialTick: Float): Vec3 = Vec3.directionFromRotation(
        Mth.lerp(partialTick, previousPitch, pitch), Mth.rotLerp(partialTick, previousYaw, yaw)
    )

    fun findYaw(partialTick: Float) = Mth.rotLerp(partialTick, previousYaw, yaw)

    fun findPitch(partialTick: Float) = Mth.lerp(partialTick, previousPitch, pitch)

    /**
     * Mounts the gun and returns the previous one.
     * */
    @OnServerThread
    fun exchangeGun(stack: ItemStack): ItemStack {
        val previousGun = gunStack

        stopSequence()
        gunStack = stack
        target = null
        setChanged()
        level!!.sendBlockUpdated(blockPos, blockState, blockState, Block.UPDATE_CLIENTS)
        level!!.playSound(null, blockPos, SoundEvents.ARMOR_EQUIP_IRON, SoundSource.BLOCKS, 0.8f, 0.8f)

        return previousGun
    }

    @OnServerThread
    fun serverTick() {
        ticks++

        val gun = gunStack.item as? GunItem

        if (gun == null) {
            turnTo(restingYaw, 0.0f)
            return
        }

        val ballistics = gun.createFreeShot(gunStack).ballistics

        updateTarget(min(!options.range, REACH_SHARE * !ballistics.maximumDistance))
        accuracy.update(gun.accuracyOptions(gunStack), AIMING, TICK)

        val target = target
        val aimPoint = target?.let { findVisiblePoint(it) }

        if (target == null || aimPoint == null) {
            stopSequence()
            turnTo(restingYaw, 0.0f)
            return
        }

        val direction = FireControl.findDirection(ballistics, pivot, aimPoint, velocityOf(target))
        val isAimed = turnTo(direction.findYaw(), direction.findPitch())

        operate(gun, isAimed && !isPlayerInFront(aimPoint))
    }

    private fun operate(gun: GunItem, isClear: Boolean) {
        val elapsedTicks = sequenceTicks

        if (elapsedTicks != null) {
            sequenceTicks = elapsedTicks + 1

            if (elapsedTicks + 1 < gun.options.sequenceTicks) {
                return
            }

            if (isClear) {
                sequenceTicks = null
                fire(gun)
            }
            else if (elapsedTicks > gun.options.sequenceTicks + SEQUENCE_PATIENCE) {
                stopSequence()
            }

            return
        }

        if (!isClear || !cadence.isReady()) {
            return
        }

        if (gun.options.sequenceTicks > 0) {
            sequenceTicks = 0
            sendToWitnesses(GunSequenceMessage(gunner.reference, gun, true))
        }
        else {
            fire(gun)
        }
    }

    private fun fire(gun: GunItem) {
        val spread = accuracy.spread(gun.accuracyOptions(gunStack))
        val direction = GunAccuracyState.scatter(Vec3.directionFromRotation(pitch, yaw), spread, Random.Default)

        GunProjectiles.launch(gunner, gun.createFreeShot(gunStack), direction)
        accuracy.addShot(gun.options.accuracy)
        cadence.addShot(gun.options.cooldownTicks)
    }

    private fun stopSequence() {
        if (sequenceTicks == null) {
            return
        }

        sequenceTicks = null
        (gunStack.item as? GunItem)?.let { sendToWitnesses(GunSequenceMessage(gunner.reference, it, false)) }
    }

    private fun updateTarget(reach: Double) {
        if (target?.let { isTarget(it, reach) } == false) {
            target = null
        }

        if (ticks < nextSearchTime) {
            return
        }

        nextSearchTime = ticks + SEARCH_INTERVAL

        if (target?.let { findVisiblePoint(it) } == null) {
            target = findTarget(reach)
        }
    }

    private fun isTarget(entity: LivingEntity, reach: Double) = entity is Enemy &&
        entity.isAlive &&
        !entity.isInvulnerable &&
        entity.level() === level &&
        entity.position().distanceTo(pivot) <= reach

    private fun findTarget(reach: Double) = level!!
        .getEntitiesOfClass(LivingEntity::class.java, AABB(pivot, pivot).inflate(reach)) { isTarget(it, reach) }
        .sortedBy { it.distanceToSqr(pivot) }
        .take(MAXIMUM_CANDIDATES)
        .firstOrNull { findVisiblePoint(it) != null }

    /**
     * Finds a point of the [entity] that the gun can see and point at.
     * */
    private fun findVisiblePoint(entity: LivingEntity) =
        listOf(entity.boundingBox.center, entity.eyePosition).firstOrNull { point ->
            point.subtract(pivot).findPitch().toDouble() in options.pitches && isPathLoaded(point) && isPathFree(point)
        }

    private fun isPathFree(point: Vec3): Boolean {
        val hit = level!!.clip(
            ClipContext(pivot, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null)
        )

        return hit.type == HitResult.Type.MISS
    }

    private fun isPathLoaded(point: Vec3): Boolean {
        val steps = max(1, ceil(pivot.distanceTo(point) / LOADED_PATH_STEP).toInt())

        return (0..steps).all { step ->
            val position = BlockPos.containing(pivot.lerp(point, step.toDouble() / steps))

            level!!.hasChunksAt(position, position)
        }
    }

    private fun velocityOf(entity: LivingEntity) =
        Vec3(entity.x - entity.xo, entity.y - entity.yo, entity.z - entity.zo).scale(1.0 / TICK)

    private fun isPlayerInFront(aimPoint: Vec3) = level!!.players().any {
        !it.isSpectator &&
            GunProjectiles.distanceToPath(it.boundingBox.center, pivot, aimPoint) < PLAYER_CLEARANCE
    }

    /**
     * Turns the gun and tells if it points into the direction.
     * */
    private fun turnTo(targetYaw: Float, targetPitch: Float): Boolean {
        val step = (options.turnRate * TICK).toFloat()
        val limitedPitch = targetPitch.coerceIn(options.pitches.start.toFloat(), options.pitches.endInclusive.toFloat())
        val nextYaw = Mth.approachDegrees(yaw, targetYaw, step)
        val nextPitch = Mth.approach(pitch, limitedPitch, step)

        if (abs(nextYaw - yaw) + abs(nextPitch - pitch) > SMALLEST_TURN) {
            yaw = nextYaw
            pitch = nextPitch
            sendToWitnesses(GunAimMessage(blockPos, yaw, pitch))
            setChanged()
        }

        return abs(Mth.degreesDifference(yaw, targetYaw)) < AIM_TOLERANCE &&
            abs(targetPitch - pitch) < AIM_TOLERANCE
    }

    private fun sendToWitnesses(message: Any) =
        GunProjectiles.sendToWitnesses(serverLevel, pivot, pivot, message)

    @OnClientThread
    fun clientTick() {
        previousYaw = yaw
        previousPitch = pitch
        yaw = receivedYaw
        pitch = receivedPitch
        GunMounts.track(blockPos, this)
    }

    @OnClientThread
    fun receiveAim(message: GunAimMessage) {
        receivedYaw = message.yaw
        receivedPitch = message.pitch
    }

    override fun getRenderBoundingBox(): AABB = AABB(blockPos).inflate(1.5)

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(GUN, gunStack.save(CompoundTag()))
        pTag.putFloat(YAW, yaw)
        pTag.putFloat(PITCH, pitch)
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        gunStack = ItemStack.of(pTag.getCompound(GUN))

        if (pTag.contains(YAW)) {
            receivedYaw = pTag.getFloat(YAW)
            receivedPitch = pTag.getFloat(PITCH)
            yaw = receivedYaw
            pitch = receivedPitch
        }
    }

    override fun getUpdateTag(): CompoundTag = saveWithoutMetadata()

    override fun getUpdatePacket(): Packet<ClientGamePacketListener> = ClientboundBlockEntityDataPacket.create(this)

    companion object {
        const val PIVOT_HEIGHT = 18.0 / 16.0
        private const val GUN = "gun"
        private const val YAW = "yaw"
        private const val PITCH = "pitch"
        private const val TICK = GunProjectile.TICK
        private const val SEARCH_INTERVAL = 10
        private const val SEQUENCE_PATIENCE = 20
        private const val MAXIMUM_CANDIDATES = 64
        private const val REACH_SHARE = 0.9
        private const val LOADED_PATH_STEP = 8.0
        private const val PLAYER_CLEARANCE = 1.2
        private const val AIM_TOLERANCE = 0.8f
        private const val SMALLEST_TURN = 0.01f
        private val AIMING = ShooterMotion.RESTING.copy(aim = 1.0)
    }
}

private fun Vec3.findYaw() = Math.toDegrees(Mth.atan2(-x, z)).toFloat()

private fun Vec3.findPitch() = Math.toDegrees(-Mth.atan2(y, hypot(x, z))).toFloat()

/**
 * Finds out where to aim.
 * */
object FireControl {
    private const val CORRECTIONS = 3
    private const val MAXIMUM_STEPS = 400

    private class Arrival(val position: Vec3, val time: Double)

    /**
     * Finds the direction in which a projectile hits a target that keeps its velocity.
     * The drop and the flight time of the projectile are taken into account.
     * */
    fun findDirection(options: BallisticOptions, start: Vec3, target: Vec3, targetVelocity: Vec3): Vec3 {
        var aimPoint = target

        repeat(CORRECTIONS) {
            val arrival = simulate(options, start, aimPoint)
            val meetingPoint = target.add(targetVelocity.scale(arrival.time))

            aimPoint = aimPoint.add(meetingPoint.subtract(arrival.position))
        }

        return aimPoint.subtract(start).normalize()
    }

    fun findElevation(options: BallisticOptions, distance: Double) =
        asin(findDirection(options, Vec3.ZERO, Vec3(0.0, 0.0, distance), Vec3.ZERO).y)

    private fun simulate(options: BallisticOptions, start: Vec3, aimPoint: Vec3): Arrival {
        val path = aimPoint.subtract(start)
        val distance = path.length()
        val flight = BallisticFlight(options, start, path.normalize().scale(!options.muzzleSpeed))
        val step = GunProjectile.TICK / flight.stepsFor(GunProjectile.TICK)
        var time = 0.0

        repeat(MAXIMUM_STEPS) {
            val previousPosition = flight.position
            val previousDistance = flight.distance

            flight.advance(step)
            time += step

            if (flight.distance >= distance) {
                val fraction = (distance - previousDistance) / (flight.distance - previousDistance)

                return Arrival(previousPosition.lerp(flight.position, fraction), time - step * (1.0 - fraction))
            }
        }

        return Arrival(flight.position, time)
    }
}
