package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.instance.Instance
import dev.engine_room.flywheel.api.visual.SectionTrackedVisual
import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.Button
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.SimpleContainerData
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.Hopper
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.IItemHandlerModifiable
import net.minecraftforge.items.ItemHandlerHelper
import net.minecraftforge.items.ItemStackHandler
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.Energy
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.WATT
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.ServerOnly
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.common.containers.ContainerHelper
import org.eln2.mc.common.containers.MyAbstractContainerScreen
import org.eln2.mc.common.containers.SlotItemHandlerWithPlacePredicate
import org.eln2.mc.common.content.fluid.FluidContainerItem
import org.eln2.mc.common.content.fluid.FluidContainerOptions
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IFractionalFluidHandler
import org.eln2.mc.common.fluids.foundation.SingleFractionalFluidTank
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.extensions.eln2StillValid
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.resource
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

data class FillingStationOptions(val gasFlow: Double, val liquidFlow: Double, val heatShare: Double) {
    fun flowOf(options: FluidContainerOptions) = if (options.isPressurized) {
        gasFlow
    }
    else {
        liquidFlow
    }

    companion object {
        val LIQUID_WORK_PER_MILLIBUCKET: Quantity<Energy> = Quantity(2.0, JOULE)

        fun workPerMillibucket(options: FluidContainerOptions, pressure: Double) = if (options.isPressurized) {
            GasCompressorOptions.workPerMillibucket(pressure)
        }
        else {
            LIQUID_WORK_PER_MILLIBUCKET
        }
    }
}

enum class FillingStationMode(val id: String) {
    Filling("filling"),
    Draining("draining")
}

enum class FillingStationStatus(val id: String) {
    NoFluid("no_fluid"),
    NoContainer("no_container"),
    WrongContainer("wrong_container"),
    Full("full"),
    Empty("empty"),
    Blocked("blocked"),
    Stopped("stopped"),
    Filling("filling"),
    Draining("draining")
}

data class ShownContainer(val stack: ItemStack) {
    companion object {
        val NONE = ShownContainer(ItemStack.EMPTY)

        fun serialize(container: ShownContainer, buffer: FriendlyByteBuf) {
            buffer.writeItem(container.stack)
        }

        fun deserialize(buffer: FriendlyByteBuf) = ShownContainer(buffer.readItem())
    }
}

class FillingStationBlock<C : ProcessingCell>(
    workBox: ProcessingCellRegistryItem<C>,
    val options: FillingStationOptions
) : ProcessingMachineBlock<C, FillingStationBlockEntity<C>>(workBox) {
    override fun getTitle(): Component = Component.translatable("menu.$MODID.filling_station")

    override fun createMenu(
        pBlockEntity: FillingStationBlockEntity<C>,
        pContainerId: Int,
        pPlayerInventory: Inventory
    ) = FillingStationMenu(pBlockEntity, pContainerId, pPlayerInventory)

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = FillingStationBlockEntity<C>(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        fun line(key: String, vararg arguments: Any) = pTooltip.add(
            Component.translatable("tooltip.$MODID.filling_station.$key", *arguments).withStyle(ChatFormatting.GRAY)
        )

        line("flow", options.liquidFlow.toInt(), options.gasFlow.toInt())
        line("sides")
        line("chest")
    }
}

class FillingStationBlockEntity<C : ProcessingCell>(pPos: BlockPos, pState: BlockState) :
    ProcessingMachineBlockEntity<C>(pPos, pState) {
    override val sound: RegistryObject<SoundEvent>
        get() = Eln2Processing.FILLING_STATION_SOUND

    private val options get() = (blockState.block as FillingStationBlock<*>).options

    private val pipeSide: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    val tank = SingleFractionalFluidTank(TANK_CAPACITY, FluidContainerOptions::isPortable, ::setChanged)

    val inventory = object : ItemStackHandler(1) {
        override fun getSlotLimit(slot: Int) = 1

        override fun isItemValid(slot: Int, stack: ItemStack) = stack.item is FluidContainerItem

        override fun onContentsChanged(slot: Int) {
            onContainerChanged()
        }
    }

    override val droppedInventory
        get() = inventory

    @ServerOnly
    val data = FillingStationData()

    var mode = FillingStationMode.Filling
        private set

    var status = FillingStationStatus.NoFluid
        private set

    @ClientOnly
    var shownContainer = ShownContainer.NONE
        private set

    private val itemsLazy = LazyOptional.of<IItemHandler> { AutomationHandler() }
    private val fluidLazy = LazyOptional.of<IFractionalFluidHandler> { PipeHandler() }

    private var sourceSide: Direction? = null
    private var pendingAmount = 0.0
    private var idleTicks = 0

    private val container: ItemStack
        get() = inventory.getStackInSlot(CONTAINER_SLOT)

    override fun <T : Any?> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> = when {
        cap == ForgeCapabilities.ITEM_HANDLER -> itemsLazy.cast()
        cap == ForgeCapabilities.FLUID_HANDLER && (side == null || side == pipeSide) -> fluidLazy.cast()
        else -> super.getCapability(cap, side)
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        itemsLazy.invalidate()
        fluidLazy.invalidate()
    }

    private fun onContainerChanged() {
        setChanged()

        if (container.isEmpty) {
            sourceSide = null
        }

        sendContainer()
    }

    @ServerOnly
    private fun sendContainer() {
        val level = this.level

        if (level != null && !level.isClientSide) {
            sendBulkPacket(ShownContainer::serialize, ShownContainer(container.copy()))
        }
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        sendContainer()

        return super.getUpdateTag()
    }

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        super.setupPacketsOnClient(handler)

        handler.withHandler<ShownContainer>(ShownContainer::deserialize) {
            shownContainer = it
        }
    }

    @ServerOnly
    fun toggleMode() {
        mode = if (mode == FillingStationMode.Filling) {
            FillingStationMode.Draining
        }
        else {
            FillingStationMode.Filling
        }

        pendingAmount = 0.0
        setChanged()
    }

    private fun findNeighborFluids() = findNeighbor(ForgeCapabilities.FLUID_HANDLER, pipeSide)

    private fun <T> findNeighbor(capability: Capability<T>, side: Direction): T? {
        val position = blockPos.relative(side)

        if (!level!!.isLoaded(position)) {
            return null
        }

        val neighbor = level!!.getBlockEntity(position)

        if (neighbor == null || neighbor is Hopper) {
            return null
        }

        return neighbor.getCapability(capability, side.opposite).resolve().orElse(null)
    }

    private fun findFluidToFill(): Fluid? {
        if (tank.amount >= 1.0) {
            return tank.fluid
        }

        val offered = findNeighborFluids()?.drain(TANK_CAPACITY.toInt(), IFluidHandler.FluidAction.SIMULATE)

        return offered?.fluid?.takeIf { !offered.isEmpty && tank.accepts(it) }
    }

    private fun canUse(stack: ItemStack, fluidToFill: Fluid?): Boolean {
        val item = stack.item as? FluidContainerItem
            ?: return false

        val content = item.getContent(stack)

        return when (mode) {
            FillingStationMode.Filling -> {
                val fluid = fluidToFill ?: content.fluid

                content.isEmpty && fluidToFill == null || item.roomFor(stack, fluid) > 0
            }
            FillingStationMode.Draining -> !content.isEmpty && canTake(content.fluid)
        }
    }

    private fun canTake(fluid: Fluid) = tank.amount < 1.0 || tank.fluid == fluid

    private fun prepareTank(fluid: Fluid) {
        if (tank.amount < 1.0 && tank.fluid != fluid) {
            tank.content = FractionalFluidStack.EMPTY
        }
    }

    @ServerOnly
    override fun serverTick() {
        val fluidToFill = if (mode == FillingStationMode.Filling) {
            findFluidToFill()
        }
        else {
            null
        }

        if (level!!.gameTime % EXCHANGE_INTERVAL == 0L) {
            returnContainer(fluidToFill)
            takeContainer(fluidToFill)
        }

        when (mode) {
            FillingStationMode.Filling -> fill(fluidToFill)
            FillingStationMode.Draining -> drain()
        }

        data.update(tank.content.quantized(), mode, status)
    }

    private fun returnContainer(fluidToFill: Fluid?) {
        val side = sourceSide
            ?: return

        val stack = container

        if (canUse(stack, fluidToFill)) {
            return
        }

        val chest = findNeighbor(ForgeCapabilities.ITEM_HANDLER, side)
            ?: return

        if (ItemHandlerHelper.insertItemStacked(chest, stack.copy(), false).isEmpty) {
            inventory.setStackInSlot(CONTAINER_SLOT, ItemStack.EMPTY)
        }
    }

    private fun takeContainer(fluidToFill: Fluid?) {
        if (!container.isEmpty || mode == FillingStationMode.Filling && fluidToFill == null) {
            return
        }

        for (side in listOf(pipeSide.opposite, Direction.DOWN, Direction.UP)) {
            val chest = findNeighbor(ForgeCapabilities.ITEM_HANDLER, side)
                ?: continue

            for (slot in 0 until chest.slots) {
                if (!canUse(chest.getStackInSlot(slot), fluidToFill)) {
                    continue
                }

                val taken = chest.extractItem(slot, 1, false)

                if (!taken.isEmpty) {
                    inventory.setStackInSlot(CONTAINER_SLOT, taken)
                    sourceSide = side
                    return
                }
            }
        }
    }

    private fun fill(fluid: Fluid?) {
        val stack = container
        val item = stack.item as? FluidContainerItem

        val room = if (item == null || fluid == null) {
            0
        }
        else {
            item.roomFor(stack, fluid)
        }

        val isReady = room > 0
        val speed = updateCell(isReady)

        if (item == null || fluid == null || !isReady) {
            cell.loadPower = Quantity(0.0, WATT)

            status = when {
                fluid == null -> FillingStationStatus.NoFluid
                item == null -> FillingStationStatus.NoContainer
                item.options.capacityFor(fluid) > 0 && isHolding(item, stack, fluid) -> FillingStationStatus.Full
                else -> FillingStationStatus.WrongContainer
            }

            return
        }

        val possible = options.flowOf(item.options) * speed * TICK_DURATION

        if (possible > 0.0) {
            pull(fluid, possible)
        }

        val available = min(tank.amount, room.toDouble())
        val moved = takePending(possible, available)
        val content = item.getContent(stack)

        if (moved > 0) {
            tank.drainFractional(moved.toDouble(), IFluidHandler.FluidAction.EXECUTE)
            changeContent(item, stack, FluidStack(fluid, content.amount + moved))
        }

        loadCell(item, item.pressureOf(content), possible, available, speed)

        status = if (possible > 0.0) {
            FillingStationStatus.Filling
        }
        else {
            FillingStationStatus.Stopped
        }
    }

    private fun isHolding(item: FluidContainerItem, stack: ItemStack, fluid: Fluid) =
        item.getContent(stack).fluid == fluid

    private fun drain() {
        push()

        val stack = container
        val item = stack.item as? FluidContainerItem
        val content = item?.getContent(stack) ?: FluidStack.EMPTY

        if (item == null || content.isEmpty) {
            updateCell(false)
            cell.loadPower = Quantity(0.0, WATT)

            status = if (item == null) {
                FillingStationStatus.NoContainer
            }
            else {
                FillingStationStatus.Empty
            }

            return
        }

        prepareTank(content.fluid)

        val available = min(tank.spaceFor(content.fluid), content.amount.toDouble())
        val isBlocked = available < 1.0
        val flowsByItself = item.options.isPressurized
        val speed = updateCell(!isBlocked && !flowsByItself)

        val possible = if (flowsByItself) {
            GAS_RELEASE_FLOW * TICK_DURATION
        }
        else {
            options.liquidFlow * speed * TICK_DURATION
        }

        val moved = takePending(possible, available)

        if (moved > 0) {
            tank.fillFractional(
                FractionalFluidStack(content.fluid, moved.toDouble()), IFluidHandler.FluidAction.EXECUTE
            )

            changeContent(item, stack, FluidStack(content, content.amount - moved))
            push()
        }

        if (flowsByItself || isBlocked) {
            cell.loadPower = Quantity(0.0, WATT)
        }
        else {
            loadCell(item, 1.0, possible, available, speed)
        }

        status = when {
            isBlocked -> FillingStationStatus.Blocked
            possible > 0.0 -> FillingStationStatus.Draining
            else -> FillingStationStatus.Stopped
        }
    }

    private fun updateCell(isReady: Boolean): Double {
        idleTicks = if (isReady) {
            0
        }
        else {
            min(idleTicks + 1, RUN_ON_TICKS)
        }

        cell.isActive = idleTicks < RUN_ON_TICKS
        cell.thermalFactor = options.heatShare

        return cell.processingSpeed
    }

    private fun loadCell(
        item: FluidContainerItem,
        pressure: Double,
        possible: Double,
        available: Double,
        speed: Double
    ) {
        val load = if (possible > 0.0) {
            min(1.0, available / possible)
        }
        else {
            1.0
        }

        val work = FillingStationOptions.workPerMillibucket(item.options, pressure)
        val power = options.flowOf(item.options) * !work * load

        cell.loadPower = Quantity(power / max(speed, MIN_LOADED_SPEED), WATT)
    }

    private fun takePending(possible: Double, available: Double): Int {
        pendingAmount += possible

        val whole = pendingAmount.toInt()
        val moved = min(whole, (available + FractionalFluidStack.EPSILON).toInt())

        pendingAmount = if (moved < whole) {
            0.0
        }
        else {
            pendingAmount - whole
        }

        return moved
    }

    private fun changeContent(item: FluidContainerItem, stack: ItemStack, content: FluidStack) {
        val hadFluid = !item.getContent(stack).isEmpty

        item.setContent(stack, content)
        setChanged()

        if (hadFluid == content.isEmpty) {
            sendContainer()
        }
    }

    private fun pull(fluid: Fluid, amount: Double) {
        prepareTank(fluid)

        val wanted = min(tank.spaceFor(fluid), amount)
        val source = findNeighborFluids()

        if (source == null || wanted < FractionalFluidStack.EPSILON) {
            return
        }

        val pulled = if (source is IFractionalFluidHandler) {
            source.drainFractional(FractionalFluidStack(fluid, wanted), IFluidHandler.FluidAction.EXECUTE)
        }
        else {
            val whole = min(ceil(wanted), tank.spaceFor(fluid)).toInt()
            val drained = source.drain(FluidStack(fluid, whole), IFluidHandler.FluidAction.EXECUTE)

            FractionalFluidStack(drained.fluid, drained.amount.toDouble())
        }

        tank.fillFractional(pulled, IFluidHandler.FluidAction.EXECUTE)
    }

    private fun push() {
        val content = tank.content

        if (content.isEmpty) {
            return
        }

        val receiver = findNeighborFluids()
            ?: return

        val accepted = if (receiver is IFractionalFluidHandler) {
            receiver.fillFractional(content.copy(), IFluidHandler.FluidAction.EXECUTE)
        }
        else {
            receiver.fill(content.quantized(), IFluidHandler.FluidAction.EXECUTE).toDouble()
        }

        if (accepted > 0.0) {
            tank.drainFractional(accepted, IFluidHandler.FluidAction.EXECUTE)
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        super.submitDisplay(builder)
        builder.add(Component.translatable("waila.$MODID.filling_station.${status.id}"))

        val stack = container
        val item = stack.item as? FluidContainerItem
            ?: return

        builder.add(stack.hoverName)
        builder.add(FluidContainerItem.describe(item.getContent(stack), item.options))
    }

    @ServerOnly
    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(TANK, tank.toNbt())
        pTag.put(INVENTORY, inventory.serializeNBT())
        pTag.putBoolean(DRAINING, mode == FillingStationMode.Draining)
        sourceSide?.let { pTag.putInt(SOURCE_SIDE, it.get3DDataValue()) }
    }

    @ServerOnly
    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        tank.loadNbt(pTag.getCompound(TANK))
        inventory.deserializeNBT(pTag.getCompound(INVENTORY))

        mode = if (pTag.getBoolean(DRAINING)) {
            FillingStationMode.Draining
        }
        else {
            FillingStationMode.Filling
        }

        sourceSide = if (pTag.contains(SOURCE_SIDE)) {
            Direction.from3DDataValue(pTag.getInt(SOURCE_SIDE))
        }
        else {
            null
        }
    }

    private inner class AutomationHandler : IItemHandler by inventory {
        private fun canUseNow(stack: ItemStack) = canUse(stack, findUsedFluid())

        private fun findUsedFluid() = if (mode == FillingStationMode.Filling) {
            findFluidToFill()
        }
        else {
            null
        }

        override fun isItemValid(slot: Int, stack: ItemStack) = canUseNow(stack)

        override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack = if (canUseNow(stack)) {
            inventory.insertItem(slot, stack, simulate)
        }
        else {
            stack
        }

        override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack = if (canUseNow(container)) {
            ItemStack.EMPTY
        }
        else {
            inventory.extractItem(slot, amount, simulate)
        }
    }

    private inner class PipeHandler : IFractionalFluidHandler by tank {
        private val isFilling get() = mode == FillingStationMode.Filling

        override fun isFluidValid(tank: Int, stack: FluidStack) =
            isFilling && this@FillingStationBlockEntity.tank.accepts(stack.fluid) && canTake(stack.fluid)

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction): Int {
            if (!isFluidValid(0, resource)) {
                return 0
            }

            prepareTank(resource.fluid)

            return tank.fill(resource, action)
        }

        override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction): Double {
            if (resource.isEmpty || !isFluidValid(0, resource.unit())) {
                return 0.0
            }

            prepareTank(resource.fluid)

            return tank.fillFractional(resource, action)
        }

        override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack = if (isFilling) {
            FluidStack.EMPTY
        }
        else {
            tank.drain(resource, action)
        }

        override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack = if (isFilling) {
            FluidStack.EMPTY
        }
        else {
            tank.drain(maxDrain, action)
        }

        override fun drainFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
            if (isFilling) {
                FractionalFluidStack.EMPTY
            }
            else {
                tank.drainFractional(resource, action)
            }

        override fun drainFractional(maxDrain: Double, action: IFluidHandler.FluidAction) = if (isFilling) {
            FractionalFluidStack.EMPTY
        }
        else {
            tank.drainFractional(maxDrain, action)
        }
    }

    companion object {
        const val CONTAINER_SLOT = 0
        const val TANK_CAPACITY = 1000.0
        const val GAS_RELEASE_FLOW = 200.0
        private const val TICK_DURATION = 0.05
        private const val EXCHANGE_INTERVAL = 10L
        private const val RUN_ON_TICKS = 60
        private const val MIN_LOADED_SPEED = 0.1
        private const val TANK = "tank"
        private const val INVENTORY = "inventory"
        private const val DRAINING = "isDraining"
        private const val SOURCE_SIDE = "sourceSide"
    }
}

class FillingStationData : SimpleContainerData(4) {
    val fluid
        get() = FluidStack(BuiltInRegistries.FLUID.byId(this.get(FLUID)), this.get(AMOUNT))

    val mode
        get() = FillingStationMode.values()[this.get(MODE)]

    val status
        get() = FillingStationStatus.values()[this.get(STATUS)]

    fun update(fluid: FluidStack, mode: FillingStationMode, status: FillingStationStatus) {
        this.set(FLUID, BuiltInRegistries.FLUID.getId(fluid.fluid))
        this.set(AMOUNT, fluid.amount)
        this.set(MODE, mode.ordinal)
        this.set(STATUS, status.ordinal)
    }

    companion object {
        private const val FLUID = 0
        private const val AMOUNT = 1
        private const val MODE = 2
        private const val STATUS = 3
    }
}

class FillingStationMenu private constructor(
    id: Int,
    playerInventory: Inventory,
    inventory: IItemHandlerModifiable,
    val data: FillingStationData,
    private val access: ContainerLevelAccess,
    private val onToggle: () -> Unit
) : AbstractContainerMenu(Eln2Processing.FILLING_STATION_MENU.get(), id) {
    @ServerOnly
    constructor(entity: FillingStationBlockEntity<*>, id: Int, playerInventory: Inventory) : this(
        id,
        playerInventory,
        entity.inventory,
        entity.data,
        ContainerLevelAccess.create(entity.level!!, entity.blockPos),
        entity::toggleMode
    )

    @ClientOnly
    constructor(id: Int, playerInventory: Inventory) : this(
        id,
        playerInventory,
        ItemStackHandler(1),
        FillingStationData(),
        ContainerLevelAccess.NULL,
        { }
    )

    init {
        addSlot(
            SlotItemHandlerWithPlacePredicate(inventory, FillingStationBlockEntity.CONTAINER_SLOT, SLOT_X, SLOT_Y) {
                it.item is FluidContainerItem
            }
        )

        addDataSlots(data)
        ContainerHelper.addPlayerGrid(playerInventory, this::addSlot)
    }

    val container: ItemStack get() = slots[0].item

    override fun clickMenuButton(pPlayer: Player, pId: Int): Boolean {
        if (pId != TOGGLE_BUTTON) {
            return false
        }

        onToggle()

        return true
    }

    override fun stillValid(pPlayer: Player) = eln2StillValid<FillingStationBlock<*>>(access, pPlayer)

    override fun quickMoveStack(pPlayer: Player, pIndex: Int) = ContainerHelper.quickMove(slots, pPlayer, pIndex)

    companion object {
        const val TOGGLE_BUTTON = 0
        private const val SLOT_X = 80
        private const val SLOT_Y = 29
    }
}

class FillingStationScreen(menu: FillingStationMenu, playerInventory: Inventory, title: Component) :
    MyAbstractContainerScreen<FillingStationMenu>(menu, playerInventory, title) {
    private lateinit var modeButton: Button

    override fun init() {
        super.init()

        modeButton = addRenderableWidget(
            Button.builder(Component.empty()) { toggleMode() }
                .bounds(leftPos + BUTTON_X, topPos + BUTTON_Y, BUTTON_WIDTH, BUTTON_HEIGHT)
                .build()
        )

        updateButton()
    }

    private fun toggleMode() {
        minecraft?.gameMode?.handleInventoryButtonClick(menu.containerId, FillingStationMenu.TOGGLE_BUTTON)
    }

    override fun containerTick() {
        super.containerTick()
        updateButton()
    }

    private fun updateButton() {
        modeButton.message = Component.translatable("gui.$MODID.filling_station.${menu.data.mode.id}")
    }

    private fun findContainedFluid(): FluidStack {
        val stack = menu.container

        return (stack.item as? FluidContainerItem)?.getContent(stack) ?: FluidStack.EMPTY
    }

    private fun findContainerCapacity(fluid: Fluid) =
        (menu.container.item as? FluidContainerItem)?.options?.capacityFor(fluid) ?: 0

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        blitHelper(pGuiGraphics, TEXTURE)

        val contained = findContainedFluid()

        renderFluid(pGuiGraphics, TANK_X, menu.data.fluid, FillingStationBlockEntity.TANK_CAPACITY.toInt())
        renderFluid(pGuiGraphics, CONTAINER_X, contained, findContainerCapacity(contained.fluid))

        val isRunning = menu.data.status == FillingStationStatus.Filling ||
            menu.data.status == FillingStationStatus.Draining

        val isReversed = menu.data.mode == FillingStationMode.Draining

        if (isRunning || isReversed) {
            pGuiGraphics.fill(
                leftPos + ARROW_X, topPos + ARROW_Y,
                leftPos + ARROW_X + ARROW_WIDTH, topPos + ARROW_Y + ARROW_HEIGHT,
                PANEL_COLOR
            )

            val row = when {
                !isRunning -> 2
                isReversed -> 1
                else -> 0
            }

            pGuiGraphics.blit(
                TEXTURE, leftPos + ARROW_X, topPos + ARROW_Y, ARROW_U, row * ARROW_HEIGHT, ARROW_WIDTH, ARROW_HEIGHT
            )
        }
    }

    private fun renderFluid(graphics: GuiGraphics, x: Int, fluid: FluidStack, capacity: Int) {
        if (fluid.isEmpty || capacity <= 0) {
            return
        }

        val height = (fluid.amount.toLong() * GAUGE_HEIGHT / capacity).toInt().coerceIn(1, GAUGE_HEIGHT)
        val left = leftPos + x
        val bottom = topPos + GAUGE_Y + GAUGE_HEIGHT
        val color = IClientFluidTypeExtensions.of(fluid.fluid).tintColor or OPAQUE

        graphics.fill(left, bottom - height, left + GAUGE_WIDTH, bottom, color)
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) {
        super.renderLabels(pGuiGraphics, pMouseX, pMouseY)

        pGuiGraphics.drawString(
            font,
            Component.translatable("waila.$MODID.filling_station.${menu.data.status.id}"),
            STATUS_X, STATUS_Y, LABEL_COLOR, false
        )
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)

        val contained = findContainedFluid()

        val (fluid, capacity) = when {
            isOverGauge(TANK_X, pMouseX, pMouseY) -> {
                Pair(menu.data.fluid, FillingStationBlockEntity.TANK_CAPACITY.toInt())
            }
            isOverGauge(CONTAINER_X, pMouseX, pMouseY) -> {
                Pair(contained, findContainerCapacity(contained.fluid))
            }
            else -> return
        }

        val text = if (fluid.isEmpty) {
            listOf(Component.translatable("tooltip.$MODID.reaction.empty"))
        }
        else {
            listOf(
                fluid.displayName,
                Component.literal("${fluid.amount} / $capacity mB").withStyle(ChatFormatting.GRAY)
            )
        }

        pGuiGraphics.renderComponentTooltip(font, text, pMouseX, pMouseY)
    }

    private fun isOverGauge(x: Int, mouseX: Int, mouseY: Int) =
        isHovering(x, GAUGE_Y, GAUGE_WIDTH, GAUGE_HEIGHT, mouseX.toDouble(), mouseY.toDouble())

    companion object {
        private val TEXTURE = resource("textures/gui/container/filling_station.png")
        private const val TANK_X = 26
        private const val CONTAINER_X = 104
        private const val GAUGE_Y = 17
        private const val GAUGE_WIDTH = 12
        private const val GAUGE_HEIGHT = 40
        private const val ARROW_X = 45
        private const val ARROW_Y = 31
        private const val ARROW_U = 176
        private const val ARROW_WIDTH = 28
        private const val ARROW_HEIGHT = 12
        private const val BUTTON_X = 124
        private const val BUTTON_Y = 27
        private const val BUTTON_WIDTH = 44
        private const val BUTTON_HEIGHT = 20
        private const val STATUS_X = 10
        private const val STATUS_Y = 66
        private const val LABEL_COLOR = 0x404040
        private const val PANEL_COLOR = 0xFFC6C6C6.toInt()
        private const val OPAQUE = 0xFF000000.toInt()
    }
}

class FillingStationVisual<C : ProcessingCell, BE : FillingStationBlockEntity<C>>(
    ctx: VisualizationContext,
    blockEntity: BE,
    partialTick: Float,
    workBox: ProcessingCellType,
    composite: ProcessingMachineCompositeModel
) : ProcessingMachineBlockEntityVisual<C, BE>(ctx, blockEntity, partialTick, workBox, composite) {
    private class ContainerInstances(
        val container: ShownContainer,
        val body: TransformedInstance,
        val band: TransformedInstance
    )

    private val arm = createPart(FlwModels.FILLING_STATION_ARM).also { poseAbove(it, 0.0) }
    private val nozzle = createPart(FlwModels.FILLING_STATION_NOZZLE)
    private val nozzleLift = FramerateIndependentSmoother1d(NOZZLE_SMOOTHING)
    private var shown: ContainerInstances? = null

    private val parts get() = listOfNotNull(arm, nozzle, shown?.body, shown?.band)

    init {
        nozzleLift.value = RAISED
        poseAbove(nozzle, RAISED)
        updateContainer()
    }

    private fun createPart(model: PartialModel): TransformedInstance = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, PartialModelHelper.applyMaterial(model, FlwMaterials.SMOOTH_LIT))
        .createInstance()

    private fun poseAbove(instance: TransformedInstance, lift: Double) {
        instance.setIdentityTransform()
            .translate(visualPos)
            .center()
            .rotateToFace(blockEntity.blockState.getValue(HorizontalDirectionalBlock.FACING))
            .uncenter()
            .translate(0.0, 1.0 + lift, 0.0)
            .setChanged()
    }

    private fun updateContainer() {
        val container = blockEntity.shownContainer

        if (shown?.container === container) {
            return
        }

        shown?.also {
            it.body.delete()
            it.band.delete()
        }

        shown = null

        val item = container.stack.item as? FluidContainerItem
            ?: return

        val models = FlwModels.SHOWN_FLUID_CONTAINERS[BuiltInRegistries.ITEM.getKey(item).path]
            ?: return

        val instances = ContainerInstances(container, createPart(models.first), createPart(models.second))

        poseAbove(instances.body, 0.0)
        instances.band.colorRgb(FluidContainerItem.colorOf(item.getContent(container.stack)))
        poseAbove(instances.band, 0.0)
        shown = instances
        relight(instances.body, instances.band)
    }

    override fun executeFrame(
        dt: Double,
        renderState: ProcessingMachineBlockEntity.ClientState,
        processSpeed: Double
    ) {
        updateContainer()

        val target = if (shown == null) {
            RAISED
        }
        else {
            0.0
        }

        val previousLift = nozzleLift.value

        nozzleLift.update(target)

        if (abs(nozzleLift.value - previousLift) > LIFT_TOLERANCE) {
            poseAbove(nozzle, nozzleLift.value)
        }

        val isFree = level.getBlockState(pos.above()).isAir

        parts.forEach { it.handle().setVisible(isFree) }
    }

    override fun setSectionCollector(sectionCollector: SectionTrackedVisual.SectionCollector) {
        this.lightSections = sectionCollector

        sectionCollector.sections(
            LongOpenHashSet(longArrayOf(SectionPos.asLong(pos), SectionPos.asLong(pos.above())))
        )
    }

    override fun updateLight(p0: Float) {
        super.updateLight(p0)
        relight(parts)
    }

    override fun collectCrumblingInstances(p0: Consumer<Instance?>) {
        super.collectCrumblingInstances(p0)
        p0.accept(arm)
        p0.accept(nozzle)
    }

    override fun _delete() {
        super._delete()
        parts.forEach { it.delete() }
    }

    companion object {
        private const val RAISED = 2.2 / 16.0
        private const val NOZZLE_SMOOTHING = 0.25
        private const val LIFT_TOLERANCE = 1e-6
    }
}
