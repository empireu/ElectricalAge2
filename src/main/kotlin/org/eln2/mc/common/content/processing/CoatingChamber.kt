package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.BlockState
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.eln2.mc.*
import org.eln2.mc.client.ClientClock
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.content.modules.Eln2ThinFilms
import kotlin.math.PI
import kotlin.random.Random

class CoatingChamberBlock : HeatedReactionMachineBlock(9) {
    override val machine get() = Eln2ThinFilms.COATING_CHAMBER

    override fun getCellProvider() = Eln2ThinFilms.COATING_CHAMBER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = CoatingChamberBlockEntity(pPos, pState)
}

class CoatingChamberBlockEntity(pos: BlockPos, state: BlockState) :
    HeatedReactionMachineBlockEntity<CoatingChamberBlockEntity>(
        pos,
        state,
        Eln2ThinFilms.COATING_CHAMBER_BLOCK_ENTITY.get(),
        Eln2ThinFilms.COATING_CHAMBER
    )
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2ThinFilms.COATING_CHAMBER_DELEGATE_MAP.value

    override val visibleCharge: ItemStack get() = inventory.input

    @ClientOnly
    override val soundEvent: SoundEvent get() = Eln2ThinFilms.COATING_CHAMBER_SOUND.get()
}

class CoatingChamberBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: CoatingChamberBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<CoatingChamberBlockEntity>(ctx, blockEntity, partialTick) {
    private val carrier = createInstance(FlwModels.COATING_CHAMBER_CARRIER)
    private val wafers = createInstance(FlwModels.COATING_CHAMBER_WAFERS)
    private val filament = createEffect(ctx, FlwModels.COATING_CHAMBER_FILAMENT, FlwMaterials.GLOWING)
    private val plasma = createEffect(ctx, FlwModels.COATING_CHAMBER_PLASMA, FlwMaterials.GLOWING)
    private val tubes = createEffect(ctx, FlwModels.COATING_CHAMBER_TUBE_GLOW, FlwMaterials.GLOWING)
    private val tubeGlass =
        createEffect(ctx, FlwModels.COATING_CHAMBER_TUBE_GLASS, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT)
    private val jar = createEffect(ctx, FlwModels.COATING_CHAMBER_JAR, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT)
    private val speed = FramerateIndependentSmoother1d(SPEED_SMOOTHING)
    private var angle = 0.0
    private var previousTime = ClientClock.milliseconds

    init {
        createInstance(FlwModels.COATING_CHAMBER_BODY).toMachineFrame().setChanged()
        tubeGlass.toMachineFrame().setChanged()
        jar.toMachineFrame().setChanged()
        tubes.toMachineFrame()
        pose()
    }

    override fun pose() {
        val state = blockEntity.state

        tubes.glowLikeTubes(state.temperature > WARM_TEMPERATURE).setChanged()
        turnCarrier(state)

        if (state.temperature > GLOWING_TEMPERATURE) {
            val glow = HeatGlow.evaluate(state.temperature + FILAMENT_EXCESS)

            filament.toMachineFrame()
            filament.color(glow.x.toInt(), glow.y.toInt(), glow.z.toInt(), 0xFF).setChanged()
        }
        else {
            filament.toMachineFrame()
            filament.color(COLD_WIRE, COLD_WIRE, COLD_WIRE, 0xFF).setChanged()
        }

        // Metals evaporate from the glowing wire, but a plasma knocks them off the target while the chamber is colder:
        if (state.isReacting && state.temperature < GLOWING_TEMPERATURE) {
            val brightness = 0.86 + 0.14 * Random.nextDouble()

            plasma.toMachineFrame()
            plasma.color(
                (214 * brightness).toInt(), (120 * brightness).toInt(), (246 * brightness).toInt(), 0xFF
            ).setChanged()
        }
        else {
            plasma.setZeroTransform().setChanged()
        }
    }

    private fun turnCarrier(state: HeatedReactionState) {
        val time = ClientClock.milliseconds

        speed.update(
            if (state.isReacting) {
                RATED_SPEED
            }
            else {
                0.0
            }
        )

        angle = (angle + speed.value * (time - previousTime) / 1000.0) % (2.0 * PI)
        previousTime = time

        carrier.toMachineFrame().turnWithShaft(Direction.UP, angle).setChanged()

        if (!state.hasCharge) {
            wafers.setZeroTransform().setChanged()

            return
        }

        val color = Eln2ThinFilms.chargeColor(state.charge)

        wafers.toMachineFrame().turnWithShaft(Direction.UP, angle)
        wafers.color(color.r, color.g, color.b, 0xFF).setChanged()
    }

    override fun _delete() {
        super._delete()
        listOf(filament, plasma, tubes, tubeGlass, jar).forEach { it.delete() }
    }

    companion object {
        private const val WARM_TEMPERATURE = 320.0
        private const val GLOWING_TEMPERATURE = 900.0
        private const val FILAMENT_EXCESS = 900.0
        private const val COLD_WIRE = 70
        private const val SPEED_SMOOTHING = 1.0
        private const val RATED_SPEED = 1.6
    }
}
