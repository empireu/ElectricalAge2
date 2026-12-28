package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.ServerOnly
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.common.blocks.foundation.BigBlockRepresentativeBlockEntity
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateMap
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.sounds.foundation.SoundInfo

class AbsorptionColumnBlock : LitMachineBlock(lightLevel = 0) {
    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = AbsorptionColumnBlockEntity(pPos, pState)

    override fun serverTick(blockEntity: BlockEntity) {
        (blockEntity as? AbsorptionColumnBlockEntity)?.serverTick()
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "sides").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.absorption_column.$it").withStyle(ChatFormatting.GRAY))
        }
    }
}

/**
 * Washes a gas out with water, which trickles down through the packing.
 * */
class AbsorptionColumnBlockEntity(pos: BlockPos, state: BlockState) :
    FluidReactorBlockEntity(
        pos,
        state,
        Eln2Chemistry.ABSORPTION_COLUMN_BLOCK_ENTITY.get(),
        Eln2Chemistry.ABSORBING_RECIPE,
        Eln2Chemistry.ABSORPTION_COLUMN_CAPACITY
    ),
    BigBlockRepresentativeBlockEntity<AbsorptionColumnBlockEntity>
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Chemistry.ABSORPTION_COLUMN_DELEGATE_MAP.value

    @ClientOnly
    val isWorking get() = indicator.isLit

    @ClientOnly
    private val sound = MachineSound(this, { Eln2Chemistry.ABSORPTION_COLUMN_SOUND.get() }) {
        if (isWorking) {
            SoundInfo(pitch = 1.0, volume = 0.6)
        }
        else {
            SoundInfo.QUIET
        }
    }

    @ClientOnly
    override fun clientTick() = sound.tick()

    @ServerOnly
    override fun onDestroyed() = destroyDelegates()
}

class AbsorptionColumnBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: AbsorptionColumnBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<AbsorptionColumnBlockEntity>(ctx, blockEntity, partialTick) {
    private val drops = List(DROP_COUNT) { createInstance(FlwModels.ABSORPTION_COLUMN_DROP) }
    private val glass = createEffect(ctx, FlwModels.ABSORPTION_COLUMN_GLASS, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT)

    init {
        createInstance(FlwModels.ABSORPTION_COLUMN).toMachineFrame().translate(0.0, 1.0, 0.0).setChanged()
        glass.toMachineFrame().translate(0.0, 1.0, 0.0).setChanged()
        pose()
    }

    override fun pose() {
        val time = level.gameTime % TIME_PERIOD + Minecraft.getInstance().partialTick

        drops.forEachIndexed { index, drop ->
            if (!blockEntity.isWorking) {
                drop.setZeroTransform().setChanged()

                return@forEachIndexed
            }

            val fall = (time / FALLING_TICKS + index * DROP_STAGGER) % 1.0
            val offset = ((index * DROP_STAGGER * 7.0) % 1.0 - 0.5) * DROP_SPREAD

            drop.toMachineFrame()
                .translate(offset, DROP_TOP - DROP_HEIGHT * fall * fall, 0.0)
                .setChanged()
        }
    }

    override fun _delete() {
        super._delete()
        glass.delete()
    }

    companion object {
        private const val DROP_COUNT = 6
        private const val DROP_STAGGER = 0.381966
        private const val DROP_SPREAD = 2.4 / 16.0
        private const val DROP_TOP = 18.8 / 16.0
        private const val DROP_HEIGHT = 4.0 / 16.0
        private const val FALLING_TICKS = 14.0
        private const val TIME_PERIOD = 24000L
    }
}
