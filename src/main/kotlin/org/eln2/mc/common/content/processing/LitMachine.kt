package org.eln2.mc.common.content.processing

import java.util.function.Consumer
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.RenderShape
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraftforge.client.extensions.common.IClientBlockExtensions
import org.ageseries.libage.data.registerHandler
import org.eln2.mc.ClientOnly
import org.eln2.mc.ServerOnly
import org.eln2.mc.common.blocks.foundation.ReplaceVanillaParticlesBlockExtension
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.Cell
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.eln2StandardBlockProperties

/**
 * Implemented by the block entities of [LitCellMachineBlock] and [LitMachineBlock].
 * */
interface MachineBlockEntity {
    @ClientOnly
    fun clientTick()

    /**
     * Called when the block is removed, before the block entity is.
     * */
    @ServerOnly
    fun onDestroyed()
}

private fun litProperties(lightLevel: Int) = eln2StandardBlockProperties().noOcclusion().lightLevel {
    if (it.getValue(BlockStateProperties.LIT)) {
        lightLevel
    }
    else {
        0
    }
}

private fun notifyDestroyed(state: BlockState, level: Level, pos: BlockPos, newState: BlockState) {
    if (!state.`is`(newState.block) && !level.isClientSide) {
        (level.getBlockEntity(pos) as? MachineBlockEntity)?.onDestroyed()
    }
}

/**
 * A machine with a cell that gives off light while its block state is lit.
 * */
abstract class LitCellMachineBlock<C : Cell>(lightLevel: Int) :
    UprightHorizontalDirectionCellBlock<C>(litProperties(lightLevel))
{
    init {
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(pBuilder)
        pBuilder.add(BlockStateProperties.LIT)
    }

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
            (blockEntity as? MachineBlockEntity)?.clientTick()
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        notifyDestroyed(pState, pLevel, pPos, pNewState)
        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

/**
 * A machine without a cell that gives off light while its block state is lit.
 * */
abstract class LitMachineBlock(lightLevel: Int) :
    HorizontalDirectionalBlock(litProperties(lightLevel)), EntityBlock
{
    init {
        registerDefaultState(
            stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(BlockStateProperties.LIT, false)
        )
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        pBuilder.add(FACING, BlockStateProperties.LIT)
    }

    override fun getStateForPlacement(pContext: BlockPlaceContext): BlockState =
        defaultBlockState().setValue(FACING, pContext.horizontalDirection)

    override fun initializeClient(consumer: Consumer<IClientBlockExtensions?>) {
        consumer.accept(ReplaceVanillaParticlesBlockExtension)
    }

    @Deprecated("Deprecated in Java")
    override fun getRenderShape(pState: BlockState) = RenderShape.INVISIBLE

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ) = BlockEntityTicker<T> { level, _, _, blockEntity ->
        if (level.isClientSide) {
            (blockEntity as? MachineBlockEntity)?.clientTick()
        }
        else {
            serverTick(blockEntity)
        }
    }

    @ServerOnly
    protected abstract fun serverTick(blockEntity: BlockEntity)

    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        notifyDestroyed(pState, pLevel, pPos, pNewState)
        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

/**
 * Lights the block of a machine while it works, which also tells the client about it.
 * Short breaks don't show, because every change updates the light around the block.
 * */
class WorkIndicator(private val blockEntity: BlockEntity) {
    private var remainingTicks = 0

    val isLit: Boolean get() = blockEntity.blockState.getValue(BlockStateProperties.LIT)

    @ServerOnly
    fun update(isWorking: Boolean) {
        remainingTicks = if (isWorking) {
            HOLD_TICKS
        }
        else {
            (remainingTicks - 1).coerceAtLeast(0)
        }

        val shouldBeLit = remainingTicks > 0

        if (isLit != shouldBeLit) {
            blockEntity.level!!.setBlockAndUpdate(
                blockEntity.blockPos,
                blockEntity.blockState.setValue(BlockStateProperties.LIT, shouldBeLit)
            )
        }
    }

    companion object {
        private const val HOLD_TICKS = 20
    }
}

/**
 * The looping sound of a machine, which starts with the first tick.
 * */
@ClientOnly
class MachineSound(
    private val blockEntity: BlockEntity,
    private val soundEvent: () -> SoundEvent,
    private val soundInfo: () -> SoundInfo
) {
    private var instance: SimpleLoopingBlockEntitySoundInstance<BlockEntity>? = null

    fun tick() {
        if (instance != null) {
            return
        }

        instance = SimpleLoopingBlockEntitySoundInstance(blockEntity, soundEvent()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = soundInfo()
            }

            sound.registerOnAudioManager()
        }
    }
}
