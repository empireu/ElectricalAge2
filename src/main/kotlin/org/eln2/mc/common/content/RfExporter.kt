@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.instance.Instance
import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.core.particles.DustParticleOptions
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.energy.IEnergyStorage
import org.ageseries.libage.data.registerHandler
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.client.render.foundation.ElectricArc
import org.eln2.mc.client.render.foundation.ElectricArcRenderer
import org.eln2.mc.client.render.foundation.ElectricArcs
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import java.util.function.Consumer
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

//#region Model

data class RfExporterOptions(val charge: ChargeableLoadOptions, val efficiency: Double) {
    val energyPerFe = JOULES_PER_FE / efficiency
    val ratedOutput = (!charge.load.ratedPower / TICKS_PER_SECOND / energyPerFe).roundToInt()
    val capacity = floor(!charge.capacity / energyPerFe).toInt()

    companion object {
        private const val TICKS_PER_SECOND = 20.0
    }
}

enum class RfExporterStatus(val translationKey: String) {
    SwitchedOff("switched_off"),
    NoPower("no_power"),
    ReversedPolarity("reversed_polarity"),
    NoReceiver("no_receiver"),
    Waiting("waiting"),
    Exporting("exporting");

    val component: Component get() = Component.translatable("waila.$MODID.rf_exporter_status.$translationKey")

    companion object {
        fun of(fault: LoadFault) = when (fault) {
            LoadFault.SwitchedOff -> SwitchedOff
            LoadFault.NoPower -> NoPower
            LoadFault.ReversedPolarity -> ReversedPolarity
        }
    }
}

data class RfExporterActivity(val charge: Double, val output: Double) {
    fun quantized() = RfExporterActivity(quantize(charge), quantize(output))

    fun approach(target: RfExporterActivity, rate: Double) = RfExporterActivity(
        charge + (target.charge - charge) * rate,
        output + (target.output - output) * rate
    )

    companion object {
        private const val STEPS = 32.0

        val NONE = RfExporterActivity(0.0, 0.0)

        private fun quantize(value: Double) = (value * STEPS).roundToInt() / STEPS

        fun serialize(activity: RfExporterActivity, buffer: FriendlyByteBuf) {
            buffer.writeFloat(activity.charge.toFloat())
            buffer.writeFloat(activity.output.toFloat())
        }

        fun deserialize(buffer: FriendlyByteBuf) =
            RfExporterActivity(buffer.readFloat().toDouble(), buffer.readFloat().toDouble())
    }
}

//#endregion

//#region Cell

class RfExporterCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    val options: RfExporterOptions
) : ChargeableLoadCell(ci, electricalMap, signalMap, options.charge) {
    val storedFe get() = floor(!storedEnergy / options.energyPerFe).toInt()

    @OnServerThread
    fun removeFe(amount: Int) = store(-amount * options.energyPerFe)

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? RfExporterBlockEntity)?.update()
    }
}

//#endregion

//#region Block

open class RfExporterBlock(
    private val cellProviderSupplier: () -> CellProvider<RfExporterCell> = { Eln2PowerDevices.RF_EXPORTER_CELL.get() },
    private val blockEntityFactory: (BlockPos, BlockState) -> RfExporterBlockEntity = { pos, state ->
        RfExporterBlockEntity(pos, state)
    },
    val options: RfExporterOptions = Eln2PowerDevices.RF_EXPORTER_OPTIONS,
    private val purposeTranslationKey: String = "tooltip.$MODID.rf_exporter.purpose"
) : UprightHorizontalDirectionCellBlock<RfExporterCell>() {
    override fun getCellProvider() = cellProviderSupplier()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = blockEntityFactory(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        pTooltip.add(Component.translatable(purposeTranslationKey).withStyle(ChatFormatting.GRAY))

        pTooltip.add(
            Component.translatable(
                "tooltip.$MODID.rf_exporter.output",
                options.ratedOutput
            ).withStyle(ChatFormatting.GRAY)
        )
    }

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (!pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { _, _, _, blockEntity ->
            (blockEntity as? RfExporterBlockEntity)?.clientTick()
        }
    }
}

open class RfExporterBlockEntity(
    pos: BlockPos,
    state: BlockState,
    blockEntityType: BlockEntityType<out RfExporterBlockEntity> = Eln2PowerDevices.RF_EXPORTER_BLOCK_ENTITY.get()
) :
    CellBlockEntity<RfExporterCell>(pos, state, blockEntityType),
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    val options get() = (blockState.block as RfExporterBlock).options

    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    private var availableFe = 0
    private var takenFe = 0
    private var hasReceiver = false
    private var activity = RfExporterActivity.NONE
    private var sentActivity = RfExporterActivity.NONE

    var exportedFe = 0
        private set

    /**
     * Other blocks can take energy while the simulation is running.
     * The taken energy is removed from the cell in [update], after the simulation.
     * */
    private val output = object : IEnergyStorage {
        override fun receiveEnergy(maxReceive: Int, simulate: Boolean) = 0

        override fun extractEnergy(maxExtract: Int, simulate: Boolean): Int {
            val amount = min(maxExtract, availableFe).coerceAtLeast(0)

            if (!simulate) {
                availableFe -= amount
                takenFe += amount
            }

            return amount
        }

        override fun getEnergyStored() = availableFe

        override fun getMaxEnergyStored() = options.capacity

        override fun canExtract() = true

        override fun canReceive() = false
    }

    private val outputLazy = LazyOptional.of { output }

    @ClientOnly
    val arcs = ElectricArcs()

    @ClientOnly
    private var receivedActivity = RfExporterActivity.NONE

    @ClientOnly
    var shownActivity = RfExporterActivity.NONE
        private set

    @ClientOnly
    var lastPhase = 0.0
        private set

    @ClientOnly
    var phase = 0.0
        private set

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<RfExporterBlockEntity>? = null

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.ENERGY && (side == null || side == facing)) {
            outputLazy.cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        outputLazy.invalidate()
    }

    @ServerOnly
    fun update() {
        availableFe = cell.storedFe - takenFe
        push()
        cell.removeFe(takenFe)
        exportedFe = takenFe
        takenFe = 0
        replicateActivity()
    }

    @ServerOnly
    private fun push() {
        val receiver = findReceiver()

        hasReceiver = receiver != null

        if (receiver != null && availableFe > 0) {
            output.extractEnergy(receiver.receiveEnergy(availableFe, false), false)
        }
    }

    @ServerOnly
    private fun findReceiver(): IEnergyStorage? {
        val position = blockPos.relative(facing)

        if (!level!!.isLoaded(position)) {
            return null
        }

        return level!!.getBlockEntity(position)
            ?.getCapability(ForgeCapabilities.ENERGY, facing.opposite)
            ?.resolve()
            ?.orElse(null)
            ?.takeIf { it.canReceive() }
    }

    @ServerOnly
    private fun replicateActivity() {
        val current = RfExporterActivity(
            cell.chargeLevel.fraction,
            (exportedFe.toDouble() / options.ratedOutput).coerceAtMost(1.0)
        )

        activity = activity.approach(current, ACTIVITY_SMOOTHING)

        if (activity.quantized() != sentActivity) {
            sentActivity = activity.quantized()
            sendActivity()
        }
    }

    @ServerOnly
    private fun sendActivity() {
        sendBulkPacket(RfExporterActivity::serialize, sentActivity)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        sendActivity()

        return super.getUpdateTag()
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<RfExporterActivity>(RfExporterActivity::deserialize) {
            receivedActivity = it
        }
    }

    @ClientOnly
    fun clientTick() {
        startSound()
        arcs.removeExpired(level!!.gameTime)

        shownActivity = shownActivity.approach(receivedActivity, SHOWN_SMOOTHING)
        lastPhase = phase
        phase += phaseStep()

        if (phase > PHASE_PERIOD) {
            phase -= PHASE_PERIOD
            lastPhase -= PHASE_PERIOD
        }

        emitWorkingEffects()
    }

    @ClientOnly
    protected open fun phaseStep() = IDLE_SPEED * shownActivity.charge + WORKING_SPEED * shownActivity.output

    @ClientOnly
    protected open fun soundPitch(output: Double) = 0.7 + 0.5 * output

    @ClientOnly
    protected open fun soundVolume(output: Double) = 0.05 + 0.2 * output

    @ClientOnly
    protected open fun emitWorkingEffects() {
        emitArc()
        emitDust()
    }

    @ClientOnly
    private fun emitArc() {
        val random = level!!.random

        if (random.nextDouble() > ARC_RATE * shownActivity.output) {
            return
        }

        val angle = random.nextDouble() * 2.0 * PI
        val height = CORE_HEIGHT + (random.nextDouble() - 0.5) * 0.1
        val surface = Vec3(0.5 + CORE_RADIUS * cos(angle), height, 0.5 + CORE_RADIUS * sin(angle))
        val poleTip = Vec3(0.5, CORE_HEIGHT + POLE_DISTANCE, 0.5)
        val oppositePoleTip = Vec3(0.5, CORE_HEIGHT - POLE_DISTANCE, 0.5)

        arcs.add(
            ElectricArc(listOf(poleTip, surface, oppositePoleTip), ARC_THICKNESS, level!!.gameTime, ARC_LIFETIME)
        )
    }

    @ClientOnly
    private fun emitDust() {
        val random = level!!.random

        if (random.nextDouble() > DUST_RATE * shownActivity.output) {
            return
        }

        val angle = random.nextDouble() * 2.0 * PI

        level!!.addParticle(
            DustParticleOptions(DustParticleOptions.REDSTONE_PARTICLE_COLOR, DUST_SCALE),
            blockPos.x + 0.5 + DUST_RADIUS * cos(angle),
            blockPos.y + CORE_HEIGHT + (random.nextDouble() - 0.5) * 0.3,
            blockPos.z + 0.5 + DUST_RADIUS * sin(angle),
            0.0, 0.0, 0.0
        )
    }

    @ClientOnly
    private fun startSound() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(this, Eln2PowerDevices.POWER_ELECTROMAGNETIC_SOUND.get()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = if (shownActivity.output < SILENT_OUTPUT) {
                    SoundInfo.QUIET
                }
                else {
                    SoundInfo(
                        pitch = soundPitch(shownActivity.output),
                        volume = soundVolume(shownActivity.output)
                    )
                }
            }

            sound.registerOnAudioManager()
        }
    }

    val status: RfExporterStatus
        get() {
            val fault = cell.fault

            return when {
                fault != null -> RfExporterStatus.of(fault)
                exportedFe > 0 -> RfExporterStatus.Exporting
                hasReceiver -> RfExporterStatus.Waiting
                else -> RfExporterStatus.NoReceiver
            }
        }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)
        builder.quantityInput(cell.inputPower)
        builder.add(Component.translatable("waila.$MODID.rf_exporter_output", exportedFe))
    }

    companion object {
        const val CORE_HEIGHT = 0.5

        private const val PHASE_PERIOD = 4.0 * PI
        private const val ACTIVITY_SMOOTHING = 0.2
        private const val SHOWN_SMOOTHING = 0.15
        private const val IDLE_SPEED = 0.03
        private const val WORKING_SPEED = 0.3
        private const val ARC_RATE = 0.35
        private const val ARC_THICKNESS = 0.014
        private const val ARC_LIFETIME = 4
        private const val CORE_RADIUS = 0.13
        private const val POLE_DISTANCE = 0.21
        private const val DUST_RATE = 0.2
        private const val DUST_RADIUS = 0.24
        private const val DUST_SCALE = 0.4f
        private const val SILENT_OUTPUT = 0.02
    }
}

class PrimitiveRfExporterBlockEntity(pos: BlockPos, state: BlockState) :
    RfExporterBlockEntity(pos, state, Eln2PowerDevices.PRIMITIVE_RF_EXPORTER_BLOCK_ENTITY.get())
{
    @ClientOnly
    override fun phaseStep() = ROTOR_IDLE_SPEED * shownActivity.charge + ROTOR_WORKING_SPEED * shownActivity.output

    @ClientOnly
    override fun soundPitch(output: Double) = 0.55 + 0.35 * output

    @ClientOnly
    override fun soundVolume(output: Double) = 0.04 + 0.14 * output

    @ClientOnly
    override fun emitWorkingEffects() {
        val random = level!!.random

        if (random.nextDouble() > SPARK_RATE * shownActivity.output) {
            return
        }

        level!!.addParticle(
            DustParticleOptions(DustParticleOptions.REDSTONE_PARTICLE_COLOR, SPARK_SCALE),
            blockPos.x + 0.5 + (random.nextDouble() - 0.5) * 0.28,
            blockPos.y + ROTOR_CENTER_Y + (random.nextDouble() - 0.5) * 0.12,
            blockPos.z + 0.5 + (random.nextDouble() - 0.5) * 0.28,
            0.0, 0.0, 0.0
        )
    }

    companion object {
        const val ROTOR_CENTER_Y = 0.5
        const val ROTOR_CENTER_Z = 0.5

        private const val ROTOR_IDLE_SPEED = 0.08
        private const val ROTOR_WORKING_SPEED = 0.65
        private const val SPARK_RATE = 0.14
        private const val SPARK_SCALE = 0.35f
    }
}

//#endregion

//#region Visual

class RfExporterBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: RfExporterBlockEntity,
    partialTick: Float
) : AnimatedMachineVisual<RfExporterBlockEntity>(ctx, blockEntity, partialTick) {
    private val outerRing = createInstance(FlwModels.RF_EXPORTER_RING)
    private val innerRing = createInstance(FlwModels.RF_EXPORTER_RING)
    private val crystal = createGlow(FlwModels.RF_EXPORTER_CRYSTAL)
    private val conduits = createGlow(FlwModels.RF_EXPORTER_CONDUITS)
    private val gauge = createGlow(FlwModels.RF_EXPORTER_GAUGE)
    private val arcs = ElectricArcRenderer(ctx.instancerProvider(), Vec3.atLowerCornerOf(visualPosition))

    override val facing: Direction
        get() = blockEntity.facing

    init {
        createInstance(FlwModels.RF_EXPORTER_BODY).toMachineFrame().setChanged()
        conduits.toMachineFrame()
        pose()
    }

    private fun createGlow(model: PartialModel) = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, PartialModelHelper.applyMaterial(model, FlwMaterials.GLOWING))
        .createInstance()

    private fun TransformedInstance.glow(brightness: Double) {
        val level = (brightness.coerceIn(0.0, 1.0) * 255.0).toInt()

        this.color(level, level, level, 0xFF).setChanged()
    }

    override fun spannedSections(): LongSet {
        val result = LongOpenHashSet()

        BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1)).forEach {
            result.add(SectionPos.asLong(it))
        }

        return result
    }

    override fun pose() {
        val partialTick = Minecraft.getInstance().partialTick
        val phase = blockEntity.lastPhase + (blockEntity.phase - blockEntity.lastPhase) * partialTick
        val time = level.gameTime + partialTick.toDouble()
        val output = blockEntity.shownActivity.output
        val excitation = max(blockEntity.shownActivity.charge, output)
        val pulse = 0.5 + 0.5 * sin(time * PULSE_SPEED)
        val bobbing = BOB * excitation * sin(time * BOB_SPEED)
        val height = RfExporterBlockEntity.CORE_HEIGHT - SAG * (1.0 - excitation) + bobbing

        crystal.toMachineFrame()
            .translate(0.5, height, 0.5)
            .rotateY(phase.toFloat())
            .scale(1.0f, STRETCH, 1.0f)
            .rotateZ(CORNER_ROLL)
            .rotateX(CORNER_PITCH)
            .translate(-0.5, -0.5, -0.5)
            .glow(0.3 + 0.35 * excitation + 0.35 * output * (0.7 + 0.3 * pulse))

        poseRing(outerRing, -0.5 * phase, OUTER_TILT * excitation, 1.0)
        poseRing(innerRing, 1.5 * phase, -INNER_TILT * excitation, INNER_SCALE)

        conduits.glow(0.2 + 0.25 * excitation + output * (0.35 + 0.2 * pulse))

        gauge.toMachineFrame()
            .translate(GAUGE_START, 0.0, 0.0)
            .scale(output.coerceAtLeast(MIN_GAUGE).toFloat(), 1.0f, 1.0f)
            .translate(-GAUGE_START, 0.0, 0.0)
            .glow(1.0)

        arcs.pose(blockEntity.arcs.active, level.gameTime)
    }

    private fun poseRing(ring: TransformedInstance, angle: Double, tilt: Double, scale: Double) {
        ring.toMachineFrame()
            .translate(0.5, RfExporterBlockEntity.CORE_HEIGHT, 0.5)
            .rotateY(angle.toFloat())
            .rotateX(tilt.toFloat())
            .scale(scale.toFloat())
            .translate(-0.5, -0.5, -0.5)
            .setChanged()
    }

    override fun collectCrumblingInstances(consumer: Consumer<Instance?>) {
        super.collectCrumblingInstances(consumer)
        consumer.accept(crystal)
    }

    override fun _delete() {
        super._delete()
        crystal.delete()
        conduits.delete()
        gauge.delete()
        arcs.delete()
    }

    companion object {
        private const val PULSE_SPEED = 0.25
        private const val BOB = 0.012
        private const val BOB_SPEED = 0.09
        private const val SAG = 0.03
        private const val OUTER_TILT = 0.5
        private const val INNER_TILT = 0.9
        private const val INNER_SCALE = 0.84
        private const val GAUGE_START = 7.3 / 16.0
        private const val MIN_GAUGE = 0.001
        private const val STRETCH = 1.35f
        private const val CORNER_PITCH = (PI / 4.0).toFloat()
        private val CORNER_ROLL = atan(1.0 / sqrt(2.0)).toFloat()
    }
}

class PrimitiveRfExporterBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: PrimitiveRfExporterBlockEntity,
    partialTick: Float
) : AnimatedMachineVisual<PrimitiveRfExporterBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotor = createInstance(FlwModels.PRIMITIVE_RF_EXPORTER_ROTOR)
    private val glow = createGlow(FlwModels.PRIMITIVE_RF_EXPORTER_GLOW)
    private val gauge = createGlow(FlwModels.PRIMITIVE_RF_EXPORTER_GAUGE)

    override val facing: Direction
        get() = blockEntity.facing

    init {
        createInstance(FlwModels.PRIMITIVE_RF_EXPORTER_BODY).toMachineFrame().setChanged()
        glow.toMachineFrame()
        pose()
    }

    private fun createGlow(model: PartialModel) = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, PartialModelHelper.applyMaterial(model, FlwMaterials.GLOWING))
        .createInstance()

    private fun TransformedInstance.glow(brightness: Double) {
        val level = (brightness.coerceIn(0.0, 1.0) * 255.0).toInt()

        this.color(level, level, level, 0xFF).setChanged()
    }

    override fun spannedSections(): LongSet = LongOpenHashSet.of(SectionPos.asLong(pos))

    override fun pose() {
        val partialTick = Minecraft.getInstance().partialTick
        val phase = blockEntity.lastPhase + (blockEntity.phase - blockEntity.lastPhase) * partialTick
        val output = blockEntity.shownActivity.output
        val excitation = max(blockEntity.shownActivity.charge, output)

        rotor.toMachineFrame()
            .translate(0.5, PrimitiveRfExporterBlockEntity.ROTOR_CENTER_Y, PrimitiveRfExporterBlockEntity.ROTOR_CENTER_Z)
            .rotateX(phase.toFloat())
            .translate(-0.5, -PrimitiveRfExporterBlockEntity.ROTOR_CENTER_Y, -PrimitiveRfExporterBlockEntity.ROTOR_CENTER_Z)
            .setChanged()

        glow.glow(0.15 + 0.3 * excitation + 0.55 * output)

        gauge.toMachineFrame()
            .translate(GAUGE_START, 0.0, 0.0)
            .scale(output.coerceAtLeast(MIN_GAUGE).toFloat(), 1.0f, 1.0f)
            .translate(-GAUGE_START, 0.0, 0.0)
            .glow(1.0)
    }

    override fun _delete() {
        super._delete()
        glow.delete()
        gauge.delete()
    }

    companion object {
        private const val GAUGE_START = 7.3 / 16.0
        private const val MIN_GAUGE = 0.001
    }
}

//#endregion
