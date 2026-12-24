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
import net.minecraft.world.entity.ai.village.poi.PoiManager
import net.minecraft.world.entity.ai.village.poi.PoiTypes
import net.minecraft.world.entity.monster.Enemy
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.LightningRodBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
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
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

//#region Model

data class TeslaCoilOptions(
    val charge: ChargeableLoadOptions,
    val strikeEnergy: Quantity<Energy>,
    val reach: Double,
    val strikeInterval: Int,
    val damage: Double,
    val jumpReach: Double,
    val maxJumps: Int,
    val jumpDamageFactor: Double
)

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
) : ChargeableLoadCell(ci, electricalMap, signalMap, options.charge) {
    val canStrike get() = storedEnergy >= options.strikeEnergy && fault != LoadFault.SwitchedOff

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? TeslaCoilBlockEntity)?.defend()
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
        pTooltip.add(Component.translatable("tooltip.$MODID.tesla_coil.rods").withStyle(ChatFormatting.GRAY))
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
    ChargeLevelConsumer,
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
    private var charge = ChargeLevel.EMPTY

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

        val rod = if (target == null && cell.chargeLevel.fraction >= ROD_CHARGE) {
            findLightningRod()
        }
        else {
            null
        }

        if (target == null && rod == null) {
            cooldown = SEARCH_INTERVAL
            return
        }

        cooldown = options.strikeInterval
        cell.store(-!options.strikeEnergy)

        if (target != null) {
            strike(target)
        }
        else if (rod != null) {
            strike(rod)
        }
    }

    @ServerOnly
    private fun findLightningRod(): BlockPos? {
        val level = this.level as ServerLevel

        return level.poiManager.findClosest(
            { it.`is`(PoiTypes.LIGHTNING_ROD) },
            { isRodExposed(it) },
            BlockPos.containing(electrodePosition),
            ceil(options.reach).toInt(),
            PoiManager.Occupancy.ANY
        ).orElse(null)
    }

    private fun isRodExposed(position: BlockPos): Boolean {
        val state = level!!.getBlockState(position)

        if (state.block !is LightningRodBlock) {
            return false
        }

        val tip = tipOf(position, state)

        if (!tip.closerThan(electrodePosition, options.reach)) {
            return false
        }

        val hit = level!!.clip(
            ClipContext(tip, electrodePosition, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null)
        )

        return hit.type == HitResult.Type.MISS || hit.blockPos == position || isOwnBlock(hit.blockPos)
    }

    private fun tipOf(position: BlockPos, state: BlockState): Vec3 =
        Vec3.atCenterOf(position) + Vec3.atLowerCornerOf(state.getValue(LightningRodBlock.FACING).normal) * ROD_LENGTH

    @ServerOnly
    fun strike(rod: BlockPos) {
        val level = this.level as ServerLevel
        val state = level.getBlockState(rod)
        val tip = tipOf(rod, state)

        (state.block as LightningRodBlock).onLightningStrike(state, level, rod)
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, tip.x, tip.y, tip.z, SPARK_COUNT, 0.1, 0.1, 0.1, 0.1)
        showStrike(listOf(electrodePosition, tip))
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

        showStrike(points)
    }

    @ServerOnly
    private fun showStrike(points: List<Vec3>) {
        val level = this.level as ServerLevel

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
        handler.withHandler<ChargeLevel>(ChargeLevel::deserialize) {
            charge = it
        }

        handler.withHandler<TeslaStrike>(TeslaStrike::deserialize) {
            arcs.add(ElectricArc(it.points, STRIKE_THICKNESS, level!!.gameTime, STRIKE_LIFETIME))
        }
    }

    @ServerOnly
    override fun sendChargeLevel(level: ChargeLevel) {
        sendBulkPacket(ChargeLevel::serialize, level)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendChargeLevel(cell.chargeLevel)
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
        builder.charge(cell.chargeLevel.fraction)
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
        private const val ROD_CHARGE = 0.95
        private const val ROD_LENGTH = 0.48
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
