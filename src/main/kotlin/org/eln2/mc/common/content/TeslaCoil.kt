@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.NeutralMob
import net.minecraft.world.entity.monster.Enemy
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.ElectricArc
import org.eln2.mc.client.render.foundation.ElectricArcRenderer
import org.eln2.mc.client.render.foundation.ElectricArcs
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.minus
import org.eln2.mc.extensions.plus
import org.eln2.mc.extensions.times
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

//#region Model

data class TeslaCoilOptions(
    val load: RemoteControlledLoadOptions,
    val capacity: Quantity<Energy>,
    val strikeEnergy: Quantity<Energy>,
    val leakage: Quantity<Power>,
    val reach: Double,
    val strikeInterval: Int,
    val damage: Double,
    val jumpReach: Double,
    val maxJumps: Int,
    val jumpDamageFactor: Double
)

data class TeslaCharge(val fraction: Double) {
    fun isCloseTo(other: TeslaCharge) = fraction.approxEq(other.fraction, TOLERANCE)

    companion object {
        private const val TOLERANCE = 0.02

        fun serialize(charge: TeslaCharge, buffer: FriendlyByteBuf) {
            buffer.writeFloat(charge.fraction.toFloat())
        }

        fun deserialize(buffer: FriendlyByteBuf) = TeslaCharge(buffer.readFloat().toDouble())
    }
}

data class TeslaStrike(val points: List<Vec3>) {
    companion object {
        fun serialize(strike: TeslaStrike, buffer: FriendlyByteBuf) {
            buffer.writeCollection(strike.points) { pointBuffer, point ->
                pointBuffer.writeVector3f(point.toVector3f())
            }
        }

        fun deserialize(buffer: FriendlyByteBuf) = TeslaStrike(
            buffer.readList { Vec3(it.readVector3f()) }
        )
    }
}

//#endregion

//#region Cell

class TeslaCoilCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    val options: TeslaCoilOptions
) : RemoteControlledLoadCell(ci, electricalMap, signalMap, options.load) {
    var storedEnergy = Quantity<Energy>(0.0)
        private set

    val chargeFraction get() = !storedEnergy / !options.capacity

    val canStrike get() = storedEnergy >= options.strikeEnergy && fault != LoadFault.SwitchedOff

    override val demandedPower: Double
        get() {
            val replenishment = (!options.capacity - !storedEnergy) / TOP_UP_TIME + leakage

            return min(!loadOptions.ratedPower, replenishment) * electrical.command
        }

    private val leakage get() = !options.leakage * chargeFraction

    @Replicator
    fun replicator(target: TeslaCoilBlockEntity) = TeslaChargeReplicator(this, target)

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    override fun consume(energy: Double, dt: Double) {
        store(energy - leakage * dt)
    }

    fun store(energy: Double) {
        storedEnergy = Quantity((!storedEnergy + energy).coerceIn(0.0, !options.capacity))
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? TeslaCoilBlockEntity)?.defend()
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(STORED_ENERGY, !storedEnergy)
    }

    override fun loadCellData(tag: CompoundTag) {
        storedEnergy = Quantity(tag.getDouble(STORED_ENERGY))
    }

    class TeslaChargeReplicator(
        private val cell: TeslaCoilCell,
        private val blockEntity: TeslaCoilBlockEntity
    ) : ReplicatorBehavior {
        private var replicatedCharge = TeslaCharge(0.0)

        override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
            subscribers.addSubscriber(SubscriberOptions(CHARGE_INTERVAL, ServerPhase.End), this::replicateCharge)
        }

        private fun replicateCharge(dt: Double, phase: ServerPhase) {
            val charge = TeslaCharge(cell.chargeFraction)

            if (charge.isCloseTo(replicatedCharge)) {
                return
            }

            replicatedCharge = charge
            blockEntity.sendCharge(charge)
        }
    }

    companion object {
        private const val STORED_ENERGY = "storedEnergy"
        private const val TOP_UP_TIME = 1.0
        private const val CHARGE_INTERVAL = 4
    }
}

//#endregion

//#region Block

class TeslaCoilBlock : UprightHorizontalDirectionCellBlock<TeslaCoilCell>() {
    override fun getCellProvider() = Eln2PowerDevices.TESLA_COIL_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = TeslaCoilBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (!pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { _, _, _, blockEntity ->
            (blockEntity as? TeslaCoilBlockEntity)?.clientTick()
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        pTooltip.add(
            Component.translatable(
                "tooltip.$MODID.tesla_coil.reach",
                Eln2PowerDevices.TESLA_COIL_OPTIONS.reach.toInt()
            ).withStyle(ChatFormatting.GRAY)
        )

        pTooltip.add(Component.translatable("tooltip.$MODID.tesla_coil.spares").withStyle(ChatFormatting.GRAY))
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block) && !pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? TeslaCoilBlockEntity)?.destroyDelegates()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

class TeslaCoilBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<TeslaCoilCell>(pos, state, Eln2PowerDevices.TESLA_COIL_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<TeslaCoilBlockEntity>,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2PowerDevices.TESLA_COIL_DELEGATE_MAP.value

    private val options get() = Eln2PowerDevices.TESLA_COIL_OPTIONS

    val electrodePosition: Vec3 = Vec3.atLowerCornerOf(pos) + ELECTRODE

    private var cooldown = 0

    @ClientOnly
    val arcs = ElectricArcs()

    @ClientOnly
    private var charge = TeslaCharge(0.0)

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<TeslaCoilBlockEntity>? = null

    @ServerOnly
    fun defend() {
        if (cooldown > 0) {
            cooldown--
            return
        }

        if (!cell.canStrike) {
            return
        }

        val target = findTarget(electrodePosition, options.reach, emptySet())

        if (target == null) {
            cooldown = SEARCH_INTERVAL
            return
        }

        cooldown = options.strikeInterval
        cell.store(-!options.strikeEnergy)
        strike(target)
    }

    @ServerOnly
    fun strike(target: Mob) {
        val level = this.level as ServerLevel
        val struck = LinkedHashSet<Mob>()
        val points = arrayListOf(electrodePosition)
        var damage = options.damage
        var next: Mob? = target

        while (next != null) {
            val center = next.boundingBox.center

            struck.add(next)
            points.add(center)
            next.hurt(level.damageSources().lightningBolt(), damage.toFloat())

            level.sendParticles(
                ParticleTypes.ELECTRIC_SPARK,
                center.x, center.y, center.z,
                SPARK_COUNT,
                0.25, 0.35, 0.25,
                0.1
            )

            damage *= options.jumpDamageFactor

            next = if (struck.size > options.maxJumps) {
                null
            }
            else {
                findTarget(center, options.jumpReach, struck)
            }
        }

        level.playSound(
            null,
            electrodePosition.x, electrodePosition.y, electrodePosition.z,
            Eln2PowerDevices.TESLA_COIL_STRIKE_SOUND.get(),
            SoundSource.BLOCKS,
            1.0f,
            0.9f + level.random.nextFloat() * 0.2f
        )

        val corner = Vec3.atLowerCornerOf(blockPos)

        sendBulkPacket(TeslaStrike::serialize, TeslaStrike(points.map { it - corner }))
    }

    private fun findTarget(origin: Vec3, reach: Double, excluded: Set<Mob>): Mob? {
        val candidates = level!!.getEntitiesOfClass(Mob::class.java, AABB.ofSize(origin, 0.0, 0.0, 0.0).inflate(reach)) {
            it !in excluded && isHostile(it) && it.boundingBox.center.closerThan(origin, reach)
        }

        return candidates
            .sortedBy { it.boundingBox.center.distanceToSqr(origin) }
            .firstOrNull { isExposed(it, origin) }
    }

    private fun isHostile(mob: Mob): Boolean {
        if (mob !is Enemy || !mob.isAlive || mob.hasCustomName()) {
            return false
        }

        val isAttacking = mob.target != null

        return isAttacking || mob !is NeutralMob || mob.isAngry
    }

    private fun isExposed(mob: Mob, origin: Vec3): Boolean {
        val hit = level!!.clip(
            ClipContext(mob.boundingBox.center, origin, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob)
        )

        return hit.type == HitResult.Type.MISS || isOwnBlock(hit.blockPos)
    }

    private fun isOwnBlock(position: BlockPos) =
        position.x == blockPos.x && position.z == blockPos.z && position.y - blockPos.y in 0 until HEIGHT

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<TeslaCharge>(TeslaCharge::deserialize) {
            charge = it
        }

        handler.withHandler<TeslaStrike>(TeslaStrike::deserialize) {
            arcs.add(ElectricArc(it.points, STRIKE_THICKNESS, level!!.gameTime, STRIKE_LIFETIME))
        }
    }

    @ServerOnly
    fun sendCharge(charge: TeslaCharge) {
        sendBulkPacket(TeslaCharge::serialize, charge)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendCharge(TeslaCharge(cell.chargeFraction))
        }

        return super.getUpdateTag()
    }

    @ClientOnly
    fun clientTick() {
        startSound()
        arcs.removeExpired(level!!.gameTime)
        emitStreamer()
    }

    @ClientOnly
    private fun emitStreamer() {
        val random = level!!.random

        if (random.nextDouble() > STREAMER_RATE * charge.fraction) {
            return
        }

        val angle = random.nextDouble() * 2.0 * PI
        val direction = Vec3(cos(angle), random.nextDouble() * 1.1 - 0.3, sin(angle))
        val start = ELECTRODE + Vec3(cos(angle), 0.0, sin(angle)) * ELECTRODE_RADIUS
        val length = 0.3 + 0.6 * random.nextDouble() * charge.fraction

        arcs.add(
            ElectricArc(
                listOf(start, start + direction * length),
                STREAMER_THICKNESS,
                level!!.gameTime,
                STREAMER_LIFETIME
            )
        )
    }

    @ClientOnly
    private fun startSound() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(this, Eln2PowerDevices.POWER_ELECTROMAGNETIC_SOUND.get()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = if (charge.fraction < SILENT_CHARGE) {
                    SoundInfo.QUIET
                }
                else {
                    SoundInfo(pitch = 0.8 + 0.6 * charge.fraction, volume = 0.3 * charge.fraction)
                }
            }

            sound.registerOnAudioManager()
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.translatePercent("charge", cell.chargeFraction)
        builder.quantityInput(cell.inputPower)

        cell.fault?.also {
            builder.add(Component.translatable("waila.$MODID.load_fault.${it.translationKey}"))
        }
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        const val HEIGHT = 3

        private val ELECTRODE = Vec3(0.5, 2.62, 0.5)
        private const val ELECTRODE_RADIUS = 0.46
        private const val SEARCH_INTERVAL = 5
        private const val SPARK_COUNT = 10
        private const val STRIKE_THICKNESS = 0.05
        private const val STRIKE_LIFETIME = 7
        private const val STREAMER_RATE = 0.35
        private const val STREAMER_THICKNESS = 0.018
        private const val STREAMER_LIFETIME = 3
        private const val SILENT_CHARGE = 0.02
    }
}

//#endregion

//#region Visual

class TeslaCoilBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: TeslaCoilBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<TeslaCoilBlockEntity>(ctx, blockEntity, partialTick) {
    private val arcs = ElectricArcRenderer(ctx.instancerProvider(), Vec3.atLowerCornerOf(visualPosition))

    init {
        createInstance(FlwModels.TESLA_COIL)
            .toMachineFrame()
            .translate(0.0f, 1.0f, 0.0f)
            .setChanged()

        pose()
    }

    override fun pose() {
        arcs.pose(blockEntity.arcs.active, level.gameTime)
    }

    override fun _delete() {
        super._delete()
        arcs.delete()
    }
}

//#endregion
