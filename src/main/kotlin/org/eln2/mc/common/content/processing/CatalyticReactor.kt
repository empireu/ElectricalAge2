package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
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

class CatalyticReactorBlock : HeatedReactionMachineBlock(4) {
    override val machine get() = Eln2Chemistry.CATALYTIC_REACTOR

    override fun getCellProvider() = Eln2Chemistry.CATALYTIC_REACTOR_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = CatalyticReactorBlockEntity(pPos, pState)
}

class CatalyticReactorBlockEntity(pos: BlockPos, state: BlockState) :
    HeatedReactionMachineBlockEntity<CatalyticReactorBlockEntity>(
        pos,
        state,
        Eln2Chemistry.CATALYTIC_REACTOR_BLOCK_ENTITY.get(),
        Eln2Chemistry.CATALYTIC_REACTOR
    )
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Chemistry.CATALYTIC_REACTOR_DELEGATE_MAP.value

    override val visibleCharge: ItemStack get() = inventory.catalyst

    @ClientOnly
    override val soundEvent: SoundEvent get() = Eln2Chemistry.CATALYTIC_REACTOR_SOUND.get()
}

class CatalyticReactorBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: CatalyticReactorBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<CatalyticReactorBlockEntity>(ctx, blockEntity, partialTick) {
    private val beds = createInstance(FlwModels.CATALYTIC_REACTOR_BEDS)
    private val glass = createEffect(ctx, FlwModels.CATALYTIC_REACTOR_GLASS, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT)
    private val tubes = createEffect(ctx, FlwModels.CATALYTIC_REACTOR_TUBES, FlwMaterials.GLOWING)
    private val warmth = FramerateIndependentSmoother1d(WARMTH_SMOOTHING)

    init {
        createInstance(FlwModels.CATALYTIC_REACTOR_BODY).toMachineFrame().translate(0.0, 1.0, 0.0).setChanged()
        glass.toMachineFrame().translate(0.0, 1.0, 0.0).setChanged()
        tubes.toMachineFrame().translate(0.0, 1.0, 0.0)
        pose()
    }

    override fun pose() {
        val state = blockEntity.state

        tubes.glowLikeTubes(state.temperature > WARM_TEMPERATURE).setChanged()

        warmth.update(
            if (state.isReacting) {
                1.0
            }
            else {
                0.0
            }
        )

        if (!state.hasCharge) {
            beds.setZeroTransform().setChanged()

            return
        }

        val color = Eln2Chemistry.catalystColor(state.charge)

        fun mix(cold: Int, hot: Int) = (cold + (hot - cold) * WARMTH_SHARE * warmth.value).toInt()

        beds.toMachineFrame().translate(0.0, 1.0, 0.0)
        beds.color(mix(color.r, 255), mix(color.g, 120), mix(color.b, 40), 0xFF).setChanged()
    }

    override fun _delete() {
        super._delete()
        glass.delete()
        tubes.delete()
    }

    companion object {
        private const val WARMTH_SMOOTHING = 1.0
        private const val WARMTH_SHARE = 0.55
        private const val WARM_TEMPERATURE = 320.0
    }
}
