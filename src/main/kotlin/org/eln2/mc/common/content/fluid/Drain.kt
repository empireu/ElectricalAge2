package org.eln2.mc.common.content.fluid

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.util.RandomSource
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import org.eln2.mc.MODID
import org.eln2.mc.ServerOnly
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IFractionalFluidHandler
import org.eln2.mc.common.fluids.foundation.IOverflowFluidHandler
import org.eln2.mc.common.fluids.foundation.PhysicalFluidManager
import org.eln2.mc.extensions.eln2StandardBlockProperties
import kotlin.math.floor
import kotlin.math.min

data class DrainOptions(val maxFlow: Double)

class DrainBlock(val options: DrainOptions) : Block(eln2StandardBlockProperties().noOcclusion()), EntityBlock {
    init {
        registerDefaultState(getStateDefinition().any().setValue(ACTIVE, false))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        pBuilder.add(ACTIVE)
    }

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState): BlockEntity = DrainBlockEntity(pPos, pState)

    override fun <T : BlockEntity?> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>,
    ): BlockEntityTicker<T>? {
        if (pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { _, _, _, blockEntity ->
            (blockEntity as? DrainBlockEntity)?.serverTick()
        }
    }

    override fun animateTick(pState: BlockState, pLevel: Level, pPos: BlockPos, pRandom: RandomSource) {
        if (!pState.getValue(ACTIVE) || pRandom.nextInt(SOUND_CHANCE) != 0) {
            return
        }

        pLevel.playLocalSound(
            pPos,
            SoundEvents.WATER_AMBIENT,
            SoundSource.BLOCKS,
            0.3f,
            0.6f + pRandom.nextFloat() * 0.3f,
            false
        )
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.drain"))
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getShape(
        pState: BlockState,
        pLevel: BlockGetter,
        pPos: BlockPos,
        pContext: CollisionContext,
    ): VoxelShape = SHAPE

    companion object {
        val ACTIVE = BlockStateProperties.LIT

        private const val SOUND_CHANCE = 6
        private val SHAPE = box(0.0, 0.0, 0.0, 16.0, 13.0, 16.0)
    }
}

class DrainBlockEntity(pPos: BlockPos, pState: BlockState) :
    BlockEntity(Eln2ForgeFluids.DRAIN_BLOCK_ENTITY.get(), pPos, pState) {

    private val maxAmountPerTick = (pState.block as DrainBlock).options.maxFlow / TICKS_PER_SECOND

    inner class DrainHandler : IFractionalFluidHandler, IOverflowFluidHandler {
        var remainingAmount = maxAmountPerTick

        override fun getTanks(): Int = 1

        override fun getFluidInTank(tank: Int): FluidStack = FluidStack.EMPTY

        override fun getFractionalFluidInTank(tank: Int): FractionalFluidStack = FractionalFluidStack.EMPTY

        override fun getTankCapacity(tank: Int): Int = maxAmountPerTick.toInt()

        override fun getFractionalTankCapacity(tank: Int): Double = maxAmountPerTick

        override fun isFluidValid(tank: Int, stack: FluidStack): Boolean = isDrainable(stack.fluid)

        override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction): Double {
            if (resource.isEmpty || !isDrainable(resource.fluid)) {
                return 0.0
            }

            val accepted = min(resource.amount, remainingAmount)

            if (action == IFluidHandler.FluidAction.EXECUTE) {
                remainingAmount -= accepted
            }

            return accepted
        }

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction): Int {
            if (resource.isEmpty) {
                return 0
            }

            val accepted = floor(min(resource.amount.toDouble(), remainingAmount))

            return fillFractional(FractionalFluidStack(resource.fluid, accepted), action).toInt()
        }

        override fun drainFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
            FractionalFluidStack.EMPTY

        override fun drainFractional(maxDrain: Double, action: IFluidHandler.FluidAction) = FractionalFluidStack.EMPTY

        override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY

        override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY
    }

    private val handler = DrainHandler()
    private val handlerLazy: LazyOptional<DrainHandler> = LazyOptional.of { handler }

    @ServerOnly
    private var activeTicks = 0

    @ServerOnly
    fun serverTick() {
        if (handler.remainingAmount < maxAmountPerTick) {
            handler.remainingAmount = maxAmountPerTick
            activeTicks = ACTIVE_TICKS
        }
        else if (activeTicks > 0) {
            activeTicks--
        }

        val isActive = activeTicks > 0

        if (blockState.getValue(DrainBlock.ACTIVE) != isActive) {
            (level as ServerLevel).setBlock(
                blockPos,
                blockState.setValue(DrainBlock.ACTIVE, isActive),
                Block.UPDATE_CLIENTS
            )
        }
    }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> {
        if (cap == ForgeCapabilities.FLUID_HANDLER && side != null && side.axis.isHorizontal) {
            return handlerLazy.cast()
        }

        return super.getCapability(cap, side)
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        handlerLazy.invalidate()
    }

    companion object {
        private const val TICKS_PER_SECOND = 20.0
        private const val ACTIVE_TICKS = 40

        fun isDrainable(fluid: Fluid) = PhysicalFluidManager.getProperties(fluid)?.isGaseous != true
    }
}
