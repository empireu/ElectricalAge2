package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.core.BlockPos
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.BlockState
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.content.modules.Eln2Chemistry

class HotPressBlock : HeatedReactionMachineBlock(7) {
    override val machine get() = Eln2Chemistry.HOT_PRESS

    override fun getCellProvider() = Eln2Chemistry.HOT_PRESS_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = HotPressBlockEntity(pPos, pState)
}

class HotPressBlockEntity(pos: BlockPos, state: BlockState) :
    HeatedReactionMachineBlockEntity<HotPressBlockEntity>(
        pos,
        state,
        Eln2Chemistry.HOT_PRESS_BLOCK_ENTITY.get(),
        Eln2Chemistry.HOT_PRESS
    )
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Chemistry.HOT_PRESS_DELEGATE_MAP.value

    override val visibleCharge: ItemStack get() = inventory.catalyst

    @ClientOnly
    override val soundEvent: SoundEvent get() = Eln2Chemistry.HOT_PRESS_SOUND.get()
}

class HotPressBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: HotPressBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<HotPressBlockEntity>(ctx, blockEntity, partialTick) {
    private val ram = createInstance(FlwModels.HOT_PRESS_RAM)
    private val mold = createInstance(FlwModels.HOT_PRESS_MOLD)
    private val moldGlow = createEffect(ctx, FlwModels.HOT_PRESS_MOLD_GLOW, FlwMaterials.GLOWING)
    private val tubes = createEffect(ctx, FlwModels.HOT_PRESS_TUBE_GLOW, FlwMaterials.GLOWING)
    private val glass = createEffect(ctx, FlwModels.HOT_PRESS_GLASS, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT)
    private val lift = FramerateIndependentSmoother1d(RAM_SMOOTHING)

    init {
        createInstance(FlwModels.HOT_PRESS_BODY).toWorkFrame().setChanged()
        glass.toWorkFrame().setChanged()
        tubes.toWorkFrame()
        pose()
    }

    private fun TransformedInstance.toWorkFrame() = this.toMachineFrame().translate(0.0, 1.0, 0.0)

    override fun pose() {
        val state = blockEntity.state

        tubes.glowLikeTubes(state.temperature > WARM_TEMPERATURE).setChanged()

        lift.update(
            if (state.isReacting) {
                0.0
            }
            else {
                1.0
            }
        )

        ram.toWorkFrame().translate(0.0, RAM_LIFT * lift.value, 0.0).setChanged()

        if (!state.hasCharge) {
            mold.setZeroTransform().setChanged()
            moldGlow.setZeroTransform().setChanged()

            return
        }

        mold.toWorkFrame().setChanged()

        if (state.temperature < GLOWING_TEMPERATURE) {
            moldGlow.setZeroTransform().setChanged()

            return
        }

        val glow = HeatGlow.evaluate(state.temperature)

        moldGlow.toWorkFrame()
        moldGlow.color(glow.x.toInt(), glow.y.toInt(), glow.z.toInt(), 0xFF).setChanged()
    }

    override fun _delete() {
        super._delete()
        listOf(moldGlow, tubes, glass).forEach { it.delete() }
    }

    companion object {
        private const val WARM_TEMPERATURE = 320.0
        private const val GLOWING_TEMPERATURE = 750.0
        private const val RAM_SMOOTHING = 0.8
        private const val RAM_LIFT = 4.0 / 16.0
    }
}
