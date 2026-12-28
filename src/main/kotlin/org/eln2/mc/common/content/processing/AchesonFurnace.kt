package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.joml.Quaternionf
import kotlin.math.sin

class AchesonFurnaceBlock : HeatedReactionMachineBlock(9) {
    override val machine get() = Eln2Chemistry.ACHESON_FURNACE

    override fun getCellProvider() = Eln2Chemistry.ACHESON_FURNACE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = AchesonFurnaceBlockEntity(pPos, pState)
}

class AchesonFurnaceBlockEntity(pos: BlockPos, state: BlockState) :
    HeatedReactionMachineBlockEntity<AchesonFurnaceBlockEntity>(
        pos,
        state,
        Eln2Chemistry.ACHESON_FURNACE_BLOCK_ENTITY.get(),
        Eln2Chemistry.ACHESON_FURNACE
    )
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Chemistry.ACHESON_FURNACE_DELEGATE_MAP.value

    @ClientOnly
    override val soundEvent: SoundEvent get() = Eln2Chemistry.ACHESON_FURNACE_SOUND.get()
}

class AchesonFurnaceBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: AchesonFurnaceBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<AchesonFurnaceBlockEntity>(ctx, blockEntity, partialTick) {
    private val charge = createInstance(FlwModels.ACHESON_FURNACE_CHARGE)
    private val chargeGlow = createEffect(ctx, FlwModels.ACHESON_FURNACE_CHARGE_GLOW, FlwMaterials.GLOWING)
    private val coreGlow = createEffect(ctx, FlwModels.ACHESON_FURNACE_CORE_GLOW, FlwMaterials.GLOWING)
    private val tubes = createEffect(ctx, FlwModels.ACHESON_FURNACE_TUBE_GLOW, FlwMaterials.GLOWING)
    private val glass = createEffect(ctx, FlwModels.ACHESON_FURNACE_GLASS, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT)
    private val flames = FLAMES.map { Flame(it, createEffect(ctx, FlwModels.ACHESON_FURNACE_FLAME, FlwMaterials.GLOWING)) }
    private val burning = FramerateIndependentSmoother1d(FLAME_SMOOTHING)

    init {
        createInstance(FlwModels.ACHESON_FURNACE_BODY).toTroughFrame().setChanged()
        glass.toTroughFrame().setChanged()
        coreGlow.toTroughFrame()
        tubes.toTroughFrame()
        pose()
    }

    private fun TransformedInstance.toTroughFrame() = this.toMachineFrame().translate(0.0, 0.0, -1.0)

    override fun pose() {
        val state = blockEntity.state
        val glow = HeatGlow.evaluate(state.temperature)

        tubes.glowLikeTubes(state.temperature > WARM_TEMPERATURE).setChanged()
        coreGlow.color(glow.x.toInt(), glow.y.toInt(), glow.z.toInt(), 0xFF).setChanged()

        if (state.hasCharge) {
            charge.toTroughFrame().setChanged()
            chargeGlow.toTroughFrame()
            chargeGlow.color(glow.x.toInt(), glow.y.toInt(), glow.z.toInt(), 0xFF).setChanged()
        }
        else {
            charge.setZeroTransform().setChanged()
            chargeGlow.setZeroTransform().setChanged()
        }

        burning.update(
            if (state.isReacting) {
                1.0
            }
            else {
                0.0
            }
        )

        val time = (level.gameTime % TIME_PERIOD + Minecraft.getInstance().partialTick) / 20.0

        flames.forEachIndexed { index, flame -> flame.pose(index, time) }
    }

    private fun Flame.pose(index: Int, time: Double) {
        if (burning.value < MIN_FLAME) {
            instance.setZeroTransform().setChanged()

            return
        }

        val phase = time + 1.7 * index
        val flicker = 0.75 + 0.22 * sin(phase * 7.0) + 0.12 * sin(phase * 15.7 + index)
        val height = (burning.value * flicker).toFloat()
        val width = (burning.value * (0.8 + 0.2 * flicker)).toFloat()

        instance.toTroughFrame()
            .translate(position.x, position.y, position.z)
            .rotate(Quaternionf().rotationY((phase * FLAME_TURN).toFloat()))
            .scale(width, height, width)
            .translate(-0.5, 0.0, -0.5)
            .setChanged()
    }

    override fun _delete() {
        super._delete()
        flames.forEach { it.instance.delete() }
        listOf(chargeGlow, coreGlow, tubes, glass).forEach { it.delete() }
    }

    private class Flame(val position: Vec3, val instance: TransformedInstance)

    companion object {
        private const val WARM_TEMPERATURE = 320.0
        private const val FLAME_SMOOTHING = 0.6
        private const val FLAME_TURN = 0.7
        private const val MIN_FLAME = 0.02
        private const val TIME_PERIOD = 24000L

        private fun flame(x: Double, y: Double, z: Double) = Vec3(x / 16.0, y / 16.0, z / 16.0)

        private val FLAMES = listOf(
            flame(-4.0, 15.7, 0.0), flame(2.0, 15.7, 0.4), flame(8.6, 15.7, -1.4), flame(15.0, 15.7, 1.0),
            flame(20.6, 15.7, 0.8), flame(-6.4, 13.3, 7.8), flame(5.2, 13.3, 7.9), flame(18.2, 13.3, 7.7),
            flame(-2.4, 13.3, -7.8), flame(10.8, 13.3, -7.9), flame(23.0, 13.3, -7.7)
        )
    }
}
