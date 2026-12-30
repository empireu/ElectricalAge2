package org.eln2.mc.common.content.vehicles

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.SimpleMenuProvider
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ChestMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.items.IItemHandlerModifiable
import net.minecraftforge.items.wrapper.InvWrapper
import org.ageseries.libage.data.Distance
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.ServerOnly
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IFractionalFluidHandler
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class VehicleInterfaceOptions(val reach: Quantity<Distance>)

class VehicleInterfaceBlock : HorizontalDirectionalBlock(eln2StandardBlockProperties().noOcclusion()), EntityBlock {
    init {
        registerDefaultState(
            stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(BlockStateProperties.ATTACHED, false)
        )
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        pBuilder.add(FACING, BlockStateProperties.ATTACHED)
    }

    override fun getStateForPlacement(pContext: BlockPlaceContext): BlockState =
        defaultBlockState().setValue(FACING, pContext.horizontalDirection)

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = VehicleInterfaceBlockEntity(pPos, pState)

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { _, _, _, blockEntity ->
            (blockEntity as? VehicleInterfaceBlockEntity)?.serverTick()
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "fuel").forEach { key ->
            pTooltip.add(Component.translatable("tooltip.$MODID.vehicle_interface.$key").withStyle(ChatFormatting.GRAY))
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult {
        if (!pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? VehicleInterfaceBlockEntity)?.openTrunk(pPlayer)
        }

        return InteractionResult.sidedSuccess(pLevel.isClientSide)
    }
}

class VehicleInterfaceBlockEntity(pos: BlockPos, state: BlockState) :
    BlockEntity(Eln2Vehicles.VEHICLE_INTERFACE_BLOCK_ENTITY.get(), pos, state), ComponentDisplay {
    private var parkedVehicle: VehicleEntity? = null
    private var trunk: IItemHandlerModifiable? = null

    @ServerOnly
    val vehicle: VehicleEntity?
        get() = parkedVehicle?.takeIf { !it.isRemoved }

    private val itemsLazy = LazyOptional.of { TrunkHandler() }
    private val fuelLazy = LazyOptional.of { FuelHandler() }

    private val openTrunk get() = trunk.takeIf { vehicle != null }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> = when (cap) {
        ForgeCapabilities.ITEM_HANDLER -> itemsLazy.cast()
        ForgeCapabilities.FLUID_HANDLER -> fuelLazy.cast()
        else -> super.getCapability(cap, side)
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        itemsLazy.invalidate()
        fuelLazy.invalidate()
    }

    @ServerOnly
    fun serverTick() {
        val level = level!!

        if (level.gameTime % SEARCH_INTERVAL != 0L) {
            return
        }

        val found = findVehicle()

        if (found !== parkedVehicle) {
            parkedVehicle = found
            trunk = found?.takeIf { it.options.hasTrunk }?.let { InvWrapper(it.trunk) }
        }

        val isAttached = found != null

        if (blockState.getValue(BlockStateProperties.ATTACHED) != isAttached) {
            level.setBlockAndUpdate(blockPos, blockState.setValue(BlockStateProperties.ATTACHED, isAttached))
        }
    }

    private fun findVehicle(): VehicleEntity? {
        val reach = !Eln2Vehicles.VEHICLE_INTERFACE_OPTIONS.reach
        val center = Vec3.atCenterOf(blockPos)

        return level!!
            .getEntitiesOfClass(VehicleEntity::class.java, AABB(blockPos).inflate(reach + SEARCH_MARGIN)) {
                abs(it.speed) < CarOptions.STANDSTILL_SPEED && distanceTo(it, center) <= reach
            }
            .minByOrNull { distanceTo(it, center) }
    }

    @ServerOnly
    fun openTrunk(player: Player) {
        val vehicle = this.vehicle

        val message = when {
            vehicle == null -> "no_car"
            openTrunk == null -> "no_trunk"
            else -> null
        }

        if (message != null) {
            player.displayClientMessage(Component.translatable("message.$MODID.vehicle_interface.$message"), true)
            return
        }

        player.openMenu(
            SimpleMenuProvider(
                { id, inventory, _ -> ChestMenu.threeRows(id, inventory, vehicle!!.trunk) },
                vehicle!!.displayName
            )
        )
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        val vehicle = this.vehicle

        if (vehicle == null) {
            builder.add(Component.translatable("waila.$MODID.vehicle_interface.no_car"))
            return
        }

        builder.add(vehicle.displayName)

        if (vehicle.options.hasTrunk) {
            val used = (0 until vehicle.trunk.containerSize).count { !vehicle.trunk.getItem(it).isEmpty }

            builder.add(
                Component.translatable("waila.$MODID.vehicle_interface.trunk", used, vehicle.trunk.containerSize)
            )
        }
        else {
            builder.add(Component.translatable("message.$MODID.vehicle_interface.no_trunk"))
        }

        builder.add(
            Component.translatable("message.$MODID.vehicle.fuel", vehicle.tank.fluidAmount, vehicle.tank.capacity)
        )
    }

    private inner class TrunkHandler : IItemHandlerModifiable {
        override fun getSlots() = VehicleEntity.TRUNK_SIZE

        override fun getStackInSlot(slot: Int): ItemStack = openTrunk?.getStackInSlot(slot) ?: ItemStack.EMPTY

        override fun setStackInSlot(slot: Int, stack: ItemStack) {
            openTrunk?.setStackInSlot(slot, stack)
        }

        override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack =
            openTrunk?.insertItem(slot, stack, simulate) ?: stack

        override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack =
            openTrunk?.extractItem(slot, amount, simulate) ?: ItemStack.EMPTY

        override fun getSlotLimit(slot: Int) = openTrunk?.getSlotLimit(slot) ?: ITEM_LIMIT

        override fun isItemValid(slot: Int, stack: ItemStack) = openTrunk?.isItemValid(slot, stack) ?: false
    }

    private inner class FuelHandler : IFractionalFluidHandler {
        private var remainder = FractionalFluidStack.EMPTY

        private fun accepts(fluid: FluidStack) = vehicle?.tank?.isFluidValid(fluid) ?: false

        override fun getTanks() = 1

        override fun getFluidInTank(tank: Int): FluidStack = vehicle?.tank?.fluid ?: FluidStack.EMPTY

        override fun getFractionalFluidInTank(tank: Int): FractionalFluidStack {
            val fuel = getFluidInTank(tank)

            return FractionalFluidStack(fuel.fluid, fuel.amount.toDouble())
        }

        override fun getTankCapacity(tank: Int) = vehicle?.tank?.capacity ?: 0

        override fun getFractionalTankCapacity(tank: Int) = getTankCapacity(tank).toDouble()

        override fun isFluidValid(tank: Int, stack: FluidStack) = accepts(stack)

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction) =
            fillFractional(FractionalFluidStack(resource.fluid, resource.amount.toDouble()), action).toInt()

        override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction): Double {
            val vehicle = this@VehicleInterfaceBlockEntity.vehicle
                ?: return 0.0

            val offered = FluidStack(resource.fluid, 1)

            if (resource.isEmpty || !accepts(offered) || vehicle.tank.fill(offered, SIMULATE) == 0) {
                return 0.0
            }

            val waiting = if (remainder.fluid == resource.fluid) {
                remainder.amount
            }
            else {
                0.0
            }

            val accepted = min(resource.amount, vehicle.tank.space - waiting)
            val total = waiting + accepted

            if (action.execute()) {
                val whole = (total + FractionalFluidStack.EPSILON).toInt()

                if (whole > 0) {
                    vehicle.fillTank(FluidStack(resource.fluid, whole))
                }

                remainder = resource.copyWithAmount((total - whole).coerceAtLeast(0.0))
            }

            return accepted
        }

        override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY

        override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY

        override fun drainFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
            FractionalFluidStack.EMPTY

        override fun drainFractional(maxDrain: Double, action: IFluidHandler.FluidAction) = FractionalFluidStack.EMPTY
    }

    companion object {
        private const val SEARCH_INTERVAL = 10L
        private const val SEARCH_MARGIN = 4.0
        private const val ITEM_LIMIT = 64
        private val SIMULATE = IFluidHandler.FluidAction.SIMULATE

        private fun distanceTo(vehicle: VehicleEntity, point: Vec3) =
            (vehicle.parts.map { it.boundingBox } + vehicle.boundingBox).minOf { distanceTo(it, point) }

        private fun distanceTo(box: AABB, point: Vec3): Double {
            val x = max(0.0, max(box.minX - point.x, point.x - box.maxX))
            val y = max(0.0, max(box.minY - point.y, point.y - box.maxY))
            val z = max(0.0, max(box.minZ - point.z, point.z - box.maxZ))

            return sqrt(x * x + y * y + z * z)
        }
    }
}
