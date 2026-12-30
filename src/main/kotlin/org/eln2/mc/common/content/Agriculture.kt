@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.tags.BlockTags
import net.minecraft.util.RandomSource
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.BoneMealItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.LevelAccessor
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.FarmBlock
import net.minecraft.world.level.block.LevelEvent
import net.minecraft.world.level.block.PipeBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.items.ItemStackHandler
import org.eln2.mc.*
import org.eln2.mc.common.containers.AutomationItemHandler
import org.eln2.mc.common.content.fluid.FluidPipeBlock
import org.eln2.mc.common.content.fluid.PlayerFluidHandlerProvider
import org.eln2.mc.common.content.modules.Eln2Agriculture
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.fluids.foundation.FillOnlyFluidHandler
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.SingleFractionalFluidTank
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Works like bone meal on an area of 3x3 blocks.
 * */
class FertilizerItem : Item(Properties()) {
    override fun useOn(pContext: UseOnContext): InteractionResult {
        val level = pContext.level

        val player = pContext.player
            ?: return InteractionResult.PASS

        val center = if (level.getBlockState(pContext.clickedPos).block is FarmBlock) {
            pContext.clickedPos.above()
        }
        else {
            pContext.clickedPos
        }

        val grown = BlockPos.betweenClosed(center.offset(-1, 0, -1), center.offset(1, 0, 1))
            .map { it.immutable() }
            .filter { level.isLoaded(it) }
            .filter { BoneMealItem.applyBonemeal(pContext.itemInHand.copy(), level, it, player) }

        if (grown.isEmpty()) {
            return InteractionResult.PASS
        }

        if (!level.isClientSide) {
            grown.forEach { level.levelEvent(LevelEvent.PARTICLES_AND_SOUND_PLANT_GROWTH, it, 0) }

            if (!player.abilities.instabuild) {
                pContext.itemInHand.shrink(1)
            }
        }

        return InteractionResult.sidedSuccess(level.isClientSide)
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.fertilizer.area").withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.fertilizer.sprinkler").withStyle(ChatFormatting.GRAY))
    }
}

/**
 * @param waterPerCycle The water used every [cycleTicks], in millibuckets.
 * @param growthRate How many extra random ticks each plant gets with fertilizer, relative to the vanilla rate.
 * */
data class SprinklerOptions(
    val radius: Int,
    val depth: Int,
    val tankCapacity: Double,
    val waterPerCycle: Double,
    val cycleTicks: Int,
    val growthRate: Double,
    val ticksPerFertilizer: Int
)

class SprinklerBlock : Block(eln2StandardBlockProperties().noOcclusion()), EntityBlock {
    init {
        registerDefaultState(
            PipeBlock.PROPERTY_BY_DIRECTION.values.fold(
                defaultBlockState().setValue(BlockStateProperties.ENABLED, false)
            ) { state, property -> state.setValue(property, false) }
        )
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(pBuilder)
        pBuilder.add(BlockStateProperties.ENABLED)
        PipeBlock.PROPERTY_BY_DIRECTION.values.forEach { pBuilder.add(it) }
    }

    override fun getStateForPlacement(pContext: BlockPlaceContext): BlockState = Direction.values()
        .fold(defaultBlockState()) { state, direction ->
            state.setPipe(direction, pContext.level.getBlockState(pContext.clickedPos.relative(direction)))
        }

    @Deprecated("Deprecated in Java")
    override fun updateShape(
        pState: BlockState,
        pDirection: Direction,
        pNeighborState: BlockState,
        pLevel: LevelAccessor,
        pPos: BlockPos,
        pNeighborPos: BlockPos
    ): BlockState = pState.setPipe(pDirection, pNeighborState)

    private fun BlockState.setPipe(direction: Direction, neighbor: BlockState) = this.setValue(
        PipeBlock.PROPERTY_BY_DIRECTION.getValue(direction),
        direction != Direction.UP && neighbor.block is FluidPipeBlock
    )

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = SprinklerBlockEntity(pPos, pState)

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T> = BlockEntityTicker { level, _, _, blockEntity ->
        if (blockEntity is SprinklerBlockEntity) {
            if (level.isClientSide) {
                blockEntity.clientTick()
            }
            else {
                blockEntity.serverTick()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun getShape(
        pState: BlockState,
        pLevel: BlockGetter,
        pPos: BlockPos,
        pContext: CollisionContext
    ): VoxelShape = SHAPE

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult {
        val sprinkler = pLevel.getBlockEntity(pPos) as? SprinklerBlockEntity
            ?: return InteractionResult.PASS

        val stack = pPlayer.getItemInHand(pHand)

        if (!sprinkler.inventory.isItemValid(0, stack)) {
            return InteractionResult.PASS
        }

        if (!pLevel.isClientSide) {
            val remainder = sprinkler.inventory.insertItem(0, stack.copy(), false)

            if (!pPlayer.abilities.instabuild) {
                pPlayer.setItemInHand(pHand, remainder)
            }
        }

        return InteractionResult.sidedSuccess(pLevel.isClientSide)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block)) {
            (pLevel.getBlockEntity(pPos) as? SprinklerBlockEntity)?.also {
                Containers.dropItemStack(
                    pLevel,
                    pPos.x.toDouble(), pPos.y.toDouble(), pPos.z.toDouble(),
                    it.inventory.getStackInSlot(0)
                )
            }
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.sprinkler.water").withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.sprinkler.fertilizer").withStyle(ChatFormatting.GRAY))
    }

    companion object {
        private val SHAPE = box(4.0, 0.0, 4.0, 12.0, 15.0, 12.0)
    }
}

class SprinklerBlockEntity(pos: BlockPos, state: BlockState) :
    BlockEntity(Eln2Processing.SPRINKLER_BLOCK_ENTITY.get(), pos, state),
    PlayerFluidHandlerProvider,
    ComponentDisplay
{
    private val options get() = Eln2Processing.SPRINKLER_OPTIONS

    val tank = SingleFractionalFluidTank(options.tankCapacity, { it.isSame(Fluids.WATER) }, ::setChanged)

    override val playerFluidHandler get() = tank

    val inventory = object : ItemStackHandler(1) {
        override fun onContentsChanged(slot: Int) = setChanged()

        override fun isItemValid(slot: Int, stack: ItemStack) =
            stack.`is`(Eln2Processing.FERTILIZER.get()) || stack.`is`(Eln2Agriculture.PRESS_CAKE.get())
    }

    /**
     * The time until the next fertilizer is used.
     * */
    @ServerOnly
    var fertilizedTicks = 0
        private set

    private val fluidLazy = LazyOptional.of { FillOnlyFluidHandler(tank) }
    private val itemLazy = LazyOptional.of { AutomationItemHandler(inventory) }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> = when {
        cap == ForgeCapabilities.FLUID_HANDLER && side != Direction.UP -> fluidLazy.cast()
        cap == ForgeCapabilities.ITEM_HANDLER -> itemLazy.cast()
        else -> super.getCapability(cap, side)
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fluidLazy.invalidate()
        itemLazy.invalidate()
    }

    private val hasWater get() = tank.amount + FractionalFluidStack.EPSILON >= options.waterPerCycle

    @ServerOnly
    fun serverTick() {
        val level = this.level as ServerLevel

        if ((level.gameTime + blockPos.asLong()) % options.cycleTicks != 0L) {
            return
        }

        val isWorking = hasWater

        if (blockState.getValue(BlockStateProperties.ENABLED) != isWorking) {
            level.setBlockAndUpdate(blockPos, blockState.setValue(BlockStateProperties.ENABLED, isWorking))
        }

        if (isWorking) {
            tank.drainFractional(options.waterPerCycle, IFluidHandler.FluidAction.EXECUTE)
            sprinkle(level)
        }
    }

    @ServerOnly
    fun sprinkle(level: ServerLevel) {
        val plants = ArrayList<BlockPos>()

        val area = BlockPos.betweenClosed(
            blockPos.offset(-options.radius, -options.depth, -options.radius),
            blockPos.offset(options.radius, 0, options.radius)
        )

        for (position in area) {
            if (!level.isLoaded(position)) {
                continue
            }

            val state = level.getBlockState(position)

            when {
                state.block is FarmBlock -> {
                    if (state.getValue(FarmBlock.MOISTURE) < FarmBlock.MAX_MOISTURE) {
                        level.setBlock(
                            position,
                            state.setValue(FarmBlock.MOISTURE, FarmBlock.MAX_MOISTURE),
                            UPDATE_CLIENTS
                        )
                    }
                }

                state.`is`(BlockTags.FIRE) -> {
                    level.removeBlock(position, false)
                    level.levelEvent(LevelEvent.SOUND_EXTINGUISH_FIRE, position, 0)
                }

                state.`is`(BlockTags.CROPS) || state.`is`(BlockTags.SAPLINGS) -> {
                    plants.add(position.immutable())
                }
            }
        }

        if (plants.isNotEmpty() && usesFertilizer()) {
            growPlants(level, plants)
        }
    }

    private fun usesFertilizer(): Boolean {
        if (fertilizedTicks <= 0) {
            val extracted = inventory.extractItem(0, 1, false)

            if (extracted.isEmpty) {
                return false
            }

            fertilizedTicks = if (extracted.`is`(Eln2Agriculture.PRESS_CAKE.get())) {
                options.ticksPerFertilizer / PRESS_CAKE_DURATION_DIVISOR
            }
            else {
                options.ticksPerFertilizer
            }
        }

        fertilizedTicks -= options.cycleTicks
        setChanged()

        return true
    }

    private fun growPlants(level: ServerLevel, plants: List<BlockPos>) {
        val probability = options.growthRate * options.cycleTicks * VANILLA_RANDOM_TICKS / BLOCKS_PER_SECTION

        plants.forEach { position ->
            if (level.random.nextDouble() < probability) {
                val state = level.getBlockState(position)

                if (state.isRandomlyTicking) {
                    state.randomTick(level, position, level.random)
                }
            }
        }
    }

    @ClientOnly
    fun clientTick() {
        val level = this.level!!

        if (!blockState.getValue(BlockStateProperties.ENABLED)) {
            return
        }

        val angle = TURN_PER_TICK * level.gameTime

        repeat(ARM_COUNT) { arm ->
            val direction = angle + arm * 2.0 * PI / ARM_COUNT

            repeat(DROPS_PER_ARM) {
                spawnDrop(level, direction, level.random)
            }
        }

        if (level.gameTime % SOUND_INTERVAL == 0L) {
            level.playLocalSound(blockPos, SoundEvents.WEATHER_RAIN, SoundSource.BLOCKS, 0.12f, 1.5f, false)
        }
    }

    @ClientOnly
    private fun spawnDrop(level: Level, direction: Double, random: RandomSource) {
        val progress = random.nextDouble()
        val distance = progress * (options.radius + 0.5)
        val spread = direction - progress * JET_TRAIL + (random.nextDouble() - 0.5) * JET_SPREAD
        val height = NOZZLE_HEIGHT + 4.0 * JET_HEIGHT * progress * (1.0 - progress) - progress * NOZZLE_HEIGHT

        level.addParticle(
            ParticleTypes.FALLING_WATER,
            blockPos.x + 0.5 + distance * cos(spread),
            blockPos.y + height,
            blockPos.z + 0.5 + distance * sin(spread),
            0.0, 0.0, 0.0
        )
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(TANK, tank.toNbt())
        pTag.put(INVENTORY, inventory.serializeNBT())
        pTag.putInt(FERTILIZED_TICKS, fertilizedTicks)
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        tank.loadNbt(pTag.getCompound(TANK))
        inventory.deserializeNBT(pTag.getCompound(INVENTORY))
        fertilizedTicks = pTag.getInt(FERTILIZED_TICKS)
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(
            Component.translatable(
                when {
                    !hasWater -> "waila.$MODID.sprinkler_dry"
                    fertilizedTicks > 0 || !inventory.getStackInSlot(0).isEmpty -> "waila.$MODID.sprinkler_fertilizing"
                    else -> "waila.$MODID.sprinkler_watering"
                }
            )
        )

        builder.translateRow("sprinkler_water", tank.describeAmount())
        builder.translateRow("sprinkler_fertilizer", inventory.getStackInSlot(0).count.toString())
    }

    companion object {
        private const val TANK = "tank"
        private const val INVENTORY = "inventory"
        private const val FERTILIZED_TICKS = "fertilizedTicks"
        private const val UPDATE_CLIENTS = 2
        private const val VANILLA_RANDOM_TICKS = 3.0
        private const val BLOCKS_PER_SECTION = 4096.0
        private const val TURN_PER_TICK = 0.09
        private const val ARM_COUNT = 2
        private const val DROPS_PER_ARM = 4
        private const val JET_TRAIL = 0.5
        private const val JET_SPREAD = 0.12
        private const val JET_HEIGHT = 1.1
        private const val NOZZLE_HEIGHT = 0.95
        private const val SOUND_INTERVAL = 30L
        private const val PRESS_CAKE_DURATION_DIVISOR = 3
    }
}
