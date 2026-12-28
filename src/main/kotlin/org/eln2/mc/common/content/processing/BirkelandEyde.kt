package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.ElectricArc
import org.eln2.mc.client.render.foundation.ElectricArcRenderer
import org.eln2.mc.client.render.foundation.ElectricArcs
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.ContinuousLoadCell
import org.eln2.mc.common.content.ThermalWireObject
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.extensions.plus
import org.eln2.mc.extensions.times
import org.eln2.mc.integration.ComponentDisplayList
import org.joml.Quaternionf
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

//#region Hot Gas Port

data class HotGasOptions(
    val port: ThermalMassDefinition,
    val gasTemperature: Quantity<Temperature>,
    val powerShare: Double
) {
    /**
     * Gets the power that the gas gives to a port, which falls to zero when the port is as hot as the gas.
     * */
    fun transferredPower(gasPower: Quantity<Power>, portTemperature: Quantity<Temperature>): Quantity<Power> {
        val share = (!gasTemperature - !portTemperature) / (!gasTemperature - !STANDARD_TEMPERATURE)

        return Quantity(!gasPower * share.coerceIn(0.0, 1.0))
    }
}

/**
 * Passes the heat of the gas that leaves a machine to a boiler or to thermal wires.
 * */
class HotGasPortCell(
    ci: CellCreateInfo,
    override val thermalMap: MonopoleMap,
    private val options: HotGasOptions
) : Cell(ci), SidedThermalMonoMapped<HotGasPortCell> {
    override val thermalSize: ThermalSize
        get() = ThermalSize.Any

    @SimObject
    val thermal = ThermalWireObject(this, options.port())

    @CrossThreadAccess @Volatile
    var gasPower = Quantity<Power>(0.0)

    val temperature get() = thermal.thermalBody.temperature

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        if (!gasPower <= 0.0) {
            return
        }

        val power = options.transferredPower(gasPower, temperature)

        thermal.thermalBody.energy = Quantity(!thermal.thermalBody.energy + !power * dt)
        setChanged()
    }
}

class HotGasPortBlock : MultiblockDelegateUprightHorizontalDirectionCellBlock<HotGasPortCell>() {
    override fun getCellProvider() = Eln2Chemistry.HOT_GAS_PORT_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = HotGasPortBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true
}

class HotGasPortBlockEntity(pos: BlockPos, state: BlockState) :
    MultiblockDelegateCellBlockEntity<HotGasPortCell>(pos, state, Eln2Chemistry.HOT_GAS_PORT_BLOCK_ENTITY.get())
{
    override fun submitDisplay(builder: ComponentDisplayList) {
        super.submitDisplay(builder)
        builder.quantity(cell.temperature)
    }
}

//#endregion

//#region Blocks

abstract class BirkelandEydeBlock(private val name: String) : LitCellMachineBlock<ContinuousLoadCell>(LIGHT_LEVEL) {
    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "sides").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.$name.$it").withStyle(ChatFormatting.GRAY))
        }
    }

    companion object {
        private const val LIGHT_LEVEL = 15
    }
}

class PrimitiveBirkelandEydeBlock : BirkelandEydeBlock("primitive_birkeland_eyde_furnace") {
    override fun getCellProvider() = Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = PrimitiveBirkelandEydeBlockEntity(pPos, pState)
}

class MagneticBirkelandEydeBlock : BirkelandEydeBlock("birkeland_eyde_furnace") {
    override fun getCellProvider() = Eln2Chemistry.BIRKELAND_EYDE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = MagneticBirkelandEydeBlockEntity(pPos, pState)
}

/**
 * Burns the nitrogen of the air to nitrogen dioxide in electric arcs.
 * */
abstract class BirkelandEydeBlockEntity(
    pos: BlockPos,
    state: BlockState,
    type: BlockEntityType<*>,
    options: AirMachineOptions
) : AirMachineBlockEntity(pos, state, type, options) {
    @ClientOnly
    val arcs = ElectricArcs()

    @ClientOnly
    val isArcing get() = indicator.isLit

    @ClientOnly
    protected abstract val pitch: Double

    @ClientOnly
    private val sound = MachineSound(this, { Eln2Chemistry.BIRKELAND_EYDE_SOUND.get() }) {
        if (isArcing) {
            SoundInfo(pitch = pitch, volume = 1.0)
        }
        else {
            SoundInfo.QUIET
        }
    }

    override fun findOutput(side: Direction?) = 0

    /**
     * Gets the paths of the arcs that burn at the moment, relative to the block.
     * */
    @ClientOnly
    protected abstract fun createArcs(time: Long): List<List<Vec3>>

    @ClientOnly
    override fun clientTick() {
        val time = level!!.gameTime

        sound.tick()
        arcs.removeExpired(time)

        if (isArcing) {
            createArcs(time).forEach {
                arcs.add(ElectricArc(it, ARC_THICKNESS, time, ARC_LIFETIME, ARC_SUBDIVISIONS))
            }
        }
    }

    companion object {
        private const val ARC_THICKNESS = 0.03
        private const val ARC_LIFETIME = 2
        private const val ARC_SUBDIVISIONS = 2
    }
}

/**
 * Its arcs start at the narrow end of two horns and climb up, until they are too long and break.
 * */
class PrimitiveBirkelandEydeBlockEntity(pos: BlockPos, state: BlockState) :
    BirkelandEydeBlockEntity(
        pos,
        state,
        Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_BLOCK_ENTITY.get(),
        Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_OPTIONS
    ),
    BigBlockRepresentativeBlockEntity<PrimitiveBirkelandEydeBlockEntity>
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_DELEGATE_MAP.value

    @ClientOnly
    override val pitch get() = 1.15

    @ServerOnly
    override fun onDestroyed() = destroyDelegates()

    override fun createArcs(time: Long) = List(ARC_COUNT) { index ->
        val phase = (time + index * CLIMBING_TICKS / ARC_COUNT) % CLIMBING_TICKS

        createHornArc(phase.toDouble() / CLIMBING_TICKS)
    }

    private fun createHornArc(climb: Double): List<Vec3> {
        val axis = Vec3.atLowerCornerOf(representativeFacing.clockWise.normal)
        val center = Vec3(0.5, HORN_BOTTOM + HORN_HEIGHT * climb, 0.5)
        val halfGap = HORN_GAP + HORN_SPREAD * climb.pow(HORN_EXPONENT)

        return List(ARC_POINTS) {
            val share = it.toDouble() / (ARC_POINTS - 1)
            val bow = ARC_BOW * climb * 4.0 * share * (1.0 - share)

            center + axis * (halfGap * (2.0 * share - 1.0)) + Vec3(0.0, bow, 0.0)
        }
    }

    companion object {
        private const val ARC_COUNT = 3
        private const val ARC_POINTS = 6
        private const val CLIMBING_TICKS = 24L
        private const val ARC_BOW = 0.32
        private const val HORN_BOTTOM = 18.4 / 16.0
        private const val HORN_HEIGHT = 20.0 / 16.0

        // The shape of the horns in the model:
        private const val HORN_GAP = 0.7 / 16.0
        private const val HORN_SPREAD = 4.3 / 16.0
        private const val HORN_EXPONENT = 2.2
    }
}

/**
 * Its magnet pushes the arcs apart, up and down in turns, until they fill a disc.
 * */
class MagneticBirkelandEydeBlockEntity(pos: BlockPos, state: BlockState) :
    BirkelandEydeBlockEntity(
        pos,
        state,
        Eln2Chemistry.BIRKELAND_EYDE_BLOCK_ENTITY.get(),
        Eln2Chemistry.BIRKELAND_EYDE_OPTIONS
    ),
    BigBlockRepresentativeBlockEntity<MagneticBirkelandEydeBlockEntity>
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Chemistry.BIRKELAND_EYDE_DELEGATE_MAP.value

    @ClientOnly
    override val pitch get() = 0.85

    override fun update() {
        super.update()

        val port = level!!.getBlockEntity(blockPos.relative(representativeFacing, HOT_GAS_PORT_DISTANCE))
            as? HotGasPortBlockEntity

        if (port != null && port.hasCell) {
            port.cell.gasPower = Quantity(!cell.inputPower * Eln2Chemistry.HOT_GAS_OPTIONS.powerShare)
        }
    }

    @ServerOnly
    override fun onDestroyed() = destroyDelegates()

    override fun createArcs(time: Long) = List(ARC_COUNT) { index ->
        val ticks = time + index * SPREADING_TICKS / ARC_COUNT
        val isUpper = (ticks / SPREADING_TICKS + index) % 2 == 0L

        createHalfCircle((ticks % SPREADING_TICKS + 1.0) / SPREADING_TICKS, isUpper)
    }

    private fun createHalfCircle(size: Double, isUpper: Boolean): List<Vec3> {
        val axis = Vec3.atLowerCornerOf(representativeFacing.clockWise.normal)
        val radius = DISC_RADIUS * size

        val center = Vec3(0.5, DISC_HEIGHT, 0.5) +
            Vec3.atLowerCornerOf(representativeFacing.normal) * DISC_DISTANCE

        val upwards = if (isUpper) {
            1.0
        }
        else {
            -1.0
        }

        return List(ARC_POINTS) {
            val angle = PI * it / (ARC_POINTS - 1)

            center + axis * (radius * cos(angle)) + Vec3(0.0, upwards * radius * sin(angle), 0.0)
        }
    }

    override fun getRenderBoundingBox(): AABB = AABB(blockPos).inflate(RENDER_RADIUS)

    companion object {
        const val DISC_HEIGHT = 1.5
        const val DISC_DISTANCE = 1.0
        const val DISC_RADIUS = 15.5 / 16.0
        const val HOT_GAS_PORT_DISTANCE = 2

        private const val ARC_COUNT = 5
        private const val ARC_POINTS = 9
        private const val SPREADING_TICKS = 10L
        private const val RENDER_RADIUS = 3.0
    }
}

//#endregion

//#region Visuals

class PrimitiveBirkelandEydeBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: PrimitiveBirkelandEydeBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<PrimitiveBirkelandEydeBlockEntity>(ctx, blockEntity, partialTick) {
    private val arcs = ElectricArcRenderer(ctx.instancerProvider(), Vec3.atLowerCornerOf(visualPosition))
    private val tubes = createEffect(ctx, FlwModels.PRIMITIVE_BIRKELAND_EYDE_TUBES, FlwMaterials.GLOWING)

    private val glass = createEffect(
        ctx, FlwModels.PRIMITIVE_BIRKELAND_EYDE_GLASS, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT
    )

    init {
        createInstance(FlwModels.PRIMITIVE_BIRKELAND_EYDE_BASE).toMachineFrame().setChanged()
        createInstance(FlwModels.PRIMITIVE_BIRKELAND_EYDE_CHAMBER).toMachineFrame().translate(0.0, 1.0, 0.0).setChanged()
        glass.toMachineFrame().translate(0.0, 1.0, 0.0).setChanged()
        tubes.toMachineFrame()
        pose()
    }

    override fun pose() {
        tubes.glowLikeTubes(blockEntity.isArcing).setChanged()
        arcs.pose(blockEntity.arcs.active, level.gameTime)
    }

    override fun _delete() {
        super._delete()
        arcs.delete()
        tubes.delete()
        glass.delete()
    }
}

class MagneticBirkelandEydeBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: MagneticBirkelandEydeBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<MagneticBirkelandEydeBlockEntity>(ctx, blockEntity, partialTick) {
    private val arcs = ElectricArcRenderer(ctx.instancerProvider(), Vec3.atLowerCornerOf(visualPosition))
    private val spread = FramerateIndependentSmoother1d(SPREAD_SMOOTHING)
    private val tubes = createEffect(ctx, FlwModels.BIRKELAND_EYDE_TUBES, FlwMaterials.GLOWING)
    private val disc = createEffect(ctx, FlwModels.BIRKELAND_EYDE_DISC, FlwMaterials.LIGHT_BEAM)
    private val glass = createEffect(ctx, FlwModels.BIRKELAND_EYDE_GLASS, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT)
    private var poseTime = Long.MIN_VALUE

    init {
        createInstance(FlwModels.BIRKELAND_EYDE_BASE).toMachineFrame().setChanged()
        createInstance(FlwModels.BIRKELAND_EYDE_CHAMBER).toChamberFrame().setChanged()
        glass.toChamberFrame().setChanged()
        tubes.toMachineFrame()
        pose()
    }

    private fun TransformedInstance.toChamberFrame() = this.toMachineFrame()
        .translate(0.0, 1.0, -MagneticBirkelandEydeBlockEntity.DISC_DISTANCE)

    override fun pose() {
        spread.update(
            if (blockEntity.isArcing) {
                1.0
            }
            else {
                0.0
            }
        )

        tubes.glowLikeTubes(blockEntity.isArcing).setChanged()
        arcs.pose(blockEntity.arcs.active, level.gameTime)

        if (level.gameTime != poseTime) {
            poseTime = level.gameTime
            poseDisc()
        }
    }

    private fun poseDisc() {
        if (spread.value < MIN_SPREAD) {
            disc.setZeroTransform().setChanged()

            return
        }

        val size = (spread.value * (1.0 + DISC_FLICKER * (Random.nextDouble() - 0.5))).toFloat()
        val brightness = (255.0 * (1.0 - DISC_FLICKER * Random.nextDouble())).toInt()

        disc.toMachineFrame()
            .translate(0.5, MagneticBirkelandEydeBlockEntity.DISC_HEIGHT, 0.5 - MagneticBirkelandEydeBlockEntity.DISC_DISTANCE)
            .rotate(Quaternionf().rotationZ((Random.nextDouble() * 2.0 * PI).toFloat()))
            .scale(size, size, 1.0f)
            .translate(-0.5, -0.5, -0.5)

        disc.color(brightness, brightness, brightness, 0xFF).setChanged()
    }

    override fun _delete() {
        super._delete()
        arcs.delete()
        tubes.delete()
        disc.delete()
        glass.delete()
    }

    companion object {
        private const val SPREAD_SMOOTHING = 0.4
        private const val MIN_SPREAD = 0.02
        private const val DISC_FLICKER = 0.12
    }
}

/**
 * Colors the gas in the thyratrons, which flickers while they switch.
 * */
private fun TransformedInstance.glowLikeTubes(isSwitching: Boolean): TransformedInstance {
    val brightness = if (isSwitching) {
        0.8 + 0.2 * Random.nextDouble()
    }
    else {
        IDLE_TUBE_BRIGHTNESS
    }

    this.color((190 * brightness).toInt(), (120 * brightness).toInt(), (255 * brightness).toInt(), 0xFF)

    return this
}

private const val IDLE_TUBE_BRIGHTNESS = 0.12

//#endregion
