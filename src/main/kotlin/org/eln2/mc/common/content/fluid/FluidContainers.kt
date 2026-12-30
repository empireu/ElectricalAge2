package org.eln2.mc.common.content.fluid

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockAndTintGetter
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.RotatedPillarBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.storage.loot.LootParams
import net.minecraft.world.level.storage.loot.parameters.LootContextParams
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions
import net.minecraftforge.fluids.FluidStack
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.fluids.foundation.FluidTransformationManager
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.ceil

data class FluidContainerOptions(
    val volume: Int,
    val maxPressure: Double,
    val maxHydrogenPressure: Double,
    val radius: Double
) {
    val isPressurized get() = maxPressure > 1.0

    fun accepts(fluid: Fluid) = if (isPressurized) {
        PressureTankBlockEntity.isStorable(fluid)
    }
    else {
        isStorableLiquid(fluid)
    }

    fun maxPressureOf(fluid: Fluid) = if (fluid == Eln2ForgeFluids.HYDROGEN.source.get()) {
        maxHydrogenPressure
    }
    else {
        maxPressure
    }

    fun capacityFor(fluid: Fluid) = if (accepts(fluid)) {
        (volume * maxPressureOf(fluid)).toInt()
    }
    else {
        0
    }

    companion object {
        private const val COLDEST_BOILING_POINT = 250.0
        private const val COLDEST_FLUID = 250
        private const val HOTTEST_FLUID = 450

        fun isStorableLiquid(fluid: Fluid): Boolean {
            if (!StorageTankContent.isLiquid(fluid) || fluid.fluidType.temperature !in COLDEST_FLUID..HOTTEST_FLUID) {
                return false
            }

            val boiling = FluidTransformationManager.transformationsByFluid[fluid]?.boiling
                ?: return true

            return !boiling.temperature > COLDEST_BOILING_POINT
        }

        fun isPortable(fluid: Fluid) = PressureTankBlockEntity.isStorable(fluid) || isStorableLiquid(fluid)
    }
}

class FluidContainerItem(block: FluidContainerBlock) : BlockItem(block, Properties().stacksTo(EMPTY_STACK_SIZE)) {
    val options = block.options

    fun getContent(stack: ItemStack): FluidStack = stack.getTagElement(CONTENT)
        ?.let { FluidStack.loadFluidStackFromNBT(it) }
        ?: FluidStack.EMPTY

    fun setContent(stack: ItemStack, content: FluidStack) {
        if (content.isEmpty) {
            stack.removeTagKey(CONTENT)
        }
        else {
            stack.orCreateTag.put(CONTENT, content.writeToNBT(CompoundTag()))
        }
    }

    fun pressureOf(content: FluidStack) = content.amount / options.volume.toDouble()

    fun roomFor(stack: ItemStack, fluid: Fluid): Int {
        val content = getContent(stack)

        if (!content.isEmpty && content.fluid != fluid) {
            return 0
        }

        return (options.capacityFor(fluid) - content.amount).coerceAtLeast(0)
    }

    fun createFilled(content: FluidStack) = ItemStack(this).also { setContent(it, content) }

    private fun getFillLevel(content: FluidStack) =
        content.amount / options.capacityFor(content.fluid).coerceAtLeast(1).toDouble()

    override fun getMaxStackSize(stack: ItemStack) = if (getContent(stack).isEmpty) {
        super.getMaxStackSize(stack)
    }
    else {
        1
    }

    override fun getName(pStack: ItemStack): Component {
        val content = getContent(pStack)
        val name = super.getName(pStack)

        return if (content.isEmpty) {
            name
        }
        else {
            Component.translatable("item.$MODID.fluid_container.filled", name, content.displayName)
        }
    }

    override fun isBarVisible(pStack: ItemStack) = !getContent(pStack).isEmpty

    override fun getBarWidth(pStack: ItemStack) =
        ceil(getFillLevel(getContent(pStack)) * BAR_WIDTH).toInt().coerceIn(1, BAR_WIDTH.toInt())

    override fun getBarColor(pStack: ItemStack) = colorOf(getContent(pStack))

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        val content = getContent(pStack)

        if (!content.isEmpty) {
            pTooltip.add(describe(content, options).copy().withStyle(ChatFormatting.AQUA))
        }

        fun line(key: String, vararg arguments: Any) = pTooltip.add(
            Component.translatable("tooltip.$MODID.fluid_container.$key", *arguments).withStyle(ChatFormatting.GRAY)
        )

        val buckets = (options.volume * options.maxPressure / MILLIBUCKETS_PER_BUCKET).toInt()

        if (options.isPressurized) {
            line("gas", buckets, options.maxPressure.toInt())
        }
        else {
            line("liquid", buckets)
        }

        if (options.maxHydrogenPressure < options.maxPressure) {
            line("hydrogen", options.maxHydrogenPressure.toInt())
        }

        line("station")
    }

    override fun updateCustomBlockEntityTag(
        pPos: BlockPos,
        pLevel: Level,
        pPlayer: Player?,
        pStack: ItemStack,
        pState: BlockState
    ): Boolean {
        (pLevel.getBlockEntity(pPos) as? FluidContainerBlockEntity)?.content = getContent(pStack)

        return super.updateCustomBlockEntityTag(pPos, pLevel, pPlayer, pStack, pState)
    }

    companion object {
        const val CONTENT = "fluidContent"
        private const val EMPTY_STACK_SIZE = 16
        private const val BAR_WIDTH = 13.0
        private const val MILLIBUCKETS_PER_BUCKET = 1000.0
        private const val EMPTY_COLOR = 0x8C8F90
        private const val NO_TINT = 0xFFFFFF
        private const val COLOR_MASK = 0xFFFFFF

        @ClientOnly
        fun colorOf(content: FluidStack) = if (content.isEmpty) {
            EMPTY_COLOR
        }
        else {
            IClientFluidTypeExtensions.of(content.fluid).tintColor and COLOR_MASK
        }

        @ClientOnly
        fun getItemTint(stack: ItemStack, tintIndex: Int): Int {
            val item = stack.item as? FluidContainerItem

            return if (item == null || tintIndex != 0) {
                NO_TINT
            }
            else {
                colorOf(item.getContent(stack))
            }
        }

        @ClientOnly
        fun getBlockTint(level: BlockAndTintGetter?, position: BlockPos?): Int {
            val container = position?.let { level?.getBlockEntity(it) } as? FluidContainerBlockEntity

            return colorOf(container?.content ?: FluidStack.EMPTY)
        }

        fun describe(content: FluidStack, options: FluidContainerOptions): Component = if (options.isPressurized) {
            Component.translatable(
                "tooltip.$MODID.fluid_container.gas_content",
                content.amount,
                options.capacityFor(content.fluid),
                "%.1f".format(content.amount / options.volume.toDouble())
            )
        }
        else {
            Component.translatable(
                "tooltip.$MODID.fluid_container.liquid_content", content.amount, options.capacityFor(content.fluid)
            )
        }
    }
}

class FluidContainerBlock(val options: FluidContainerOptions) :
    RotatedPillarBlock(eln2StandardBlockProperties().noOcclusion()), EntityBlock {
    private val shapes = Direction.Axis.values().associateWith { axis ->
        val near = PIXELS / 2.0 - options.radius
        val far = PIXELS / 2.0 + options.radius

        when (axis) {
            Direction.Axis.X -> box(0.0, 0.0, near, PIXELS, far, far)
            Direction.Axis.Y -> box(near, 0.0, near, far, PIXELS, far)
            Direction.Axis.Z -> box(near, 0.0, 0.0, far, far, PIXELS)
        }
    }

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = FluidContainerBlockEntity(pPos, pState)

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getShape(
        pState: BlockState,
        pLevel: BlockGetter,
        pPos: BlockPos,
        pContext: CollisionContext
    ): VoxelShape = shapes.getValue(pState.getValue(AXIS))

    override fun setPlacedBy(
        pLevel: Level,
        pPos: BlockPos,
        pState: BlockState,
        pPlacer: LivingEntity?,
        pStack: ItemStack
    ) {
        super.setPlacedBy(pLevel, pPos, pState, pPlacer, pStack)
        pLevel.sendBlockUpdated(pPos, pState, pState, UPDATE_ALL)
    }

    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun getDrops(pState: BlockState, pParams: LootParams.Builder): MutableList<ItemStack> {
        val drops = super.getDrops(pState, pParams)
        val container = pParams.getOptionalParameter(LootContextParams.BLOCK_ENTITY) as? FluidContainerBlockEntity

        drops.forEach { container?.writeTo(it) }

        return drops
    }

    override fun getCloneItemStack(
        state: BlockState,
        target: HitResult,
        level: BlockGetter,
        pos: BlockPos,
        player: Player
    ): ItemStack = ItemStack(this).also {
        (level.getBlockEntity(pos) as? FluidContainerBlockEntity)?.writeTo(it)
    }

    companion object {
        private const val PIXELS = 16.0
    }
}

class FluidContainerBlockEntity(pos: BlockPos, state: BlockState) :
    BlockEntity(BlockRegistry.getBlockEntityType(state.block).get(), pos, state), ComponentDisplay {
    var content: FluidStack = FluidStack.EMPTY
        set(value) {
            field = value.copy()
            setChanged()
        }

    fun writeTo(stack: ItemStack) {
        (stack.item as? FluidContainerItem)?.setContent(stack, content)
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)

        if (!content.isEmpty) {
            pTag.put(FluidContainerItem.CONTENT, content.writeToNBT(CompoundTag()))
        }
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        content = FluidStack.loadFluidStackFromNBT(pTag.getCompound(FluidContainerItem.CONTENT))

        val level = this.level

        if (level != null && level.isClientSide) {
            level.sendBlockUpdated(blockPos, blockState, blockState, Block.UPDATE_IMMEDIATE)
        }
    }

    override fun getUpdateTag(): CompoundTag = saveWithoutMetadata()

    override fun getUpdatePacket(): ClientboundBlockEntityDataPacket = ClientboundBlockEntityDataPacket.create(this)

    override fun submitDisplay(builder: ComponentDisplayList) {
        if (content.isEmpty) {
            builder.add(Component.translatable("waila.$MODID.storage_tank.empty"))
            return
        }

        builder.add(content.displayName)
        builder.add(FluidContainerItem.describe(content, (blockState.block as FluidContainerBlock).options))
    }
}
