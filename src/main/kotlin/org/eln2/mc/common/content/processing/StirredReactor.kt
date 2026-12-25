package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.SimpleContainerData
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.FluidUtil
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.fluids.capability.templates.FluidTank
import net.minecraftforge.items.ItemHandlerHelper
import net.minecraftforge.items.ItemStackHandler
import net.minecraftforge.items.SlotItemHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.map
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.client.render.foundation.addScaledParticle
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.containers.ContainerHelper
import org.eln2.mc.common.containers.MyAbstractContainerScreen
import org.eln2.mc.common.content.ShaftEndObject
import org.eln2.mc.common.content.ThermalWireObject
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.constructMenuHelper2
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.joml.Quaternionf
import kotlin.math.abs

//#region Model

data class StirredReactorOptions(
    val node: FrictionNodeDescription,
    val ratedAngularVelocity: Quantity<AngularVelocity>,
    val stirringTorque: Quantity<Torque>,
    val maxTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val vessel: ThermalMassDefinition,
    val leakage: ConnectionParameters,
    val breakdownTemperature: Quantity<Temperature>,
    val minimumStirring: Double,
    val tankCapacity: Int
) {
    val minimumAngularVelocity get() = Quantity(!ratedAngularVelocity * minimumStirring, RADIAN_PER_SECOND)

    fun stirring(speed: Double) = (abs(speed) / !ratedAngularVelocity).coerceIn(0.0, 1.0)

    fun torque(speed: Double, fill: Double): Double {
        val relativeSpeed = speed / !ratedAngularVelocity

        return !stirringTorque * fill * relativeSpeed * relativeSpeed
    }
}

enum class StirredReactorStatus(val translationKey: String) {
    NoCharge("no_charge"),
    OutputFull("output_full"),
    NotStirred("not_stirred"),
    TooCold("too_cold"),
    TooHot("too_hot"),
    Reacting("reacting");

    val component: Component get() = Component.translatable("waila.$MODID.stirred_reactor_status.$translationKey")
}

data class StirredReactorState(
    val fluid: FluidStack,
    val fill: Double,
    val stirring: Double,
    val isReacting: Boolean
) {
    fun isCloseTo(other: StirredReactorState) =
        isReacting == other.isReacting &&
            fluid.fluid.isSame(other.fluid.fluid) &&
            fill.approxEq(other.fill, TOLERANCE) &&
            stirring.approxEq(other.stirring, TOLERANCE)

    companion object {
        private const val TOLERANCE = 0.02

        val EMPTY = StirredReactorState(FluidStack.EMPTY, 0.0, 0.0, false)

        fun serialize(state: StirredReactorState, buffer: FriendlyByteBuf) {
            buffer.writeFluidStack(state.fluid)
            buffer.writeFloat(state.fill.toFloat())
            buffer.writeFloat(state.stirring.toFloat())
            buffer.writeBoolean(state.isReacting)
        }

        fun deserialize(buffer: FriendlyByteBuf) = StirredReactorState(
            buffer.readFluidStack(),
            buffer.readFloat().toDouble(),
            buffer.readFloat().toDouble(),
            buffer.readBoolean()
        )
    }
}

//#endregion

//#region Cell

class StirredReactorCell(
    ci: CellCreateInfo,
    override val kineticMap: MonopoleMap,
    override val thermalMap: MonopoleMap,
    val options: StirredReactorOptions
) : Cell(ci), SidedKineticMonoMapped<StirredReactorCell>, SidedThermalMonoMapped<StirredReactorCell> {
    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    override val thermalSize: ThermalSize
        get() = ThermalSize.Any

    @SimObject
    val kinetic = ShaftEndObject(this, options.node, options.maxTorque)

    @SimObject
    val thermal = ThermalWireObject(this, options.vessel(), options.leakage)

    @Behavior
    val kineticBreakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @Behavior
    val stress = KineticStressBehavior.create(options.maxTorque, this) {
        kinetic.node.extension.impulse / kinetic.node.simulation.dt
    }

    @Behavior
    val thermalBreakdown = ThermalBreakdownBehavior.create(
        options.breakdownTemperature, this, thermal.thermalBody::temperature
    )

    @CrossThreadAccess @Volatile
    var fill = 0.0

    @CrossThreadAccess @Volatile
    var reactionPower = Quantity<Power>(0.0)

    val temperature get() = thermal.thermalBody.temperature

    @Replicator
    fun replicator(target: StirredReactorBlockEntity) = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(kinetic.node),
        { target.sendRotation(it) },
        this,
        kinetic.node::simulation
    )

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        val load = options.torque(kinetic.node.angularVelocity, fill)
        val friction = options.node.frictionDescription

        kinetic.node.coulombFriction = !friction.coulombFriction + load
        kinetic.node.staticFriction = !friction.staticThreshold + load

        thermal.thermalBody.energy = Quantity(!thermal.thermalBody.energy + !reactionPower * dt)

        if (!kinetic.node.angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? StirredReactorBlockEntity)?.update(dt)
    }
}

//#endregion

//#region Inventory

class StirredReactorTanks(capacity: Int, private val isIngredient: (FluidStack) -> Boolean, onChanged: () -> Unit) {
    private val all = List(ReactingRecipe.MAX_FLUIDS * 2) {
        object : FluidTank(capacity) {
            override fun onContentsChanged() = onChanged()
        }
    }

    val inputs: List<FluidTank> = all.take(ReactingRecipe.MAX_FLUIDS)
    val outputs: List<FluidTank> = all.drop(ReactingRecipe.MAX_FLUIDS)
    val contents get() = all.map { it.fluid }
    val fill get() = all.maxOf { it.fluidAmount.toDouble() / it.capacity }

    val pipeHandler: IFluidHandler = Handler(outputs)
    val playerHandler: IFluidHandler = Handler(outputs + inputs)

    fun hasSpaceFor(products: List<FluidStack>) = products.withIndex().all { (index, product) ->
        outputs[index].fill(product, IFluidHandler.FluidAction.SIMULATE) == product.amount
    }

    fun convert(recipe: ReactingRecipe) {
        recipe.inputFluids.forEach { input ->
            inputs.first { it.fluid.isFluidEqual(input) }.drain(input.amount, IFluidHandler.FluidAction.EXECUTE)
        }

        recipe.outputFluids.forEachIndexed { index, product ->
            outputs[index].fill(product, IFluidHandler.FluidAction.EXECUTE)
        }
    }

    fun save() = ListTag().also { list ->
        all.forEach { list.add(it.writeToNBT(CompoundTag())) }
    }

    fun load(list: ListTag) = all.forEachIndexed { index, tank ->
        tank.readFromNBT(list.getCompound(index))
    }

    private inner class Handler(private val drained: List<FluidTank>) : IFluidHandler {
        override fun getTanks() = all.size

        override fun getFluidInTank(tank: Int): FluidStack = all[tank].fluid

        override fun getTankCapacity(tank: Int) = all[tank].capacity

        override fun isFluidValid(tank: Int, stack: FluidStack) = tank < inputs.size && isIngredient(stack)

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction): Int {
            if (resource.isEmpty || !isIngredient(resource)) {
                return 0
            }

            val tank = inputs.firstOrNull { it.fluid.isFluidEqual(resource) }
                ?: inputs.firstOrNull { it.isEmpty }
                ?: return 0

            return tank.fill(resource, action)
        }

        override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack =
            drained.firstOrNull { it.fluid.isFluidEqual(resource) }?.drain(resource, action) ?: FluidStack.EMPTY

        override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack =
            drained.firstOrNull { !it.isEmpty }?.drain(maxDrain, action) ?: FluidStack.EMPTY
    }
}

class StirredReactorInventory(
    private val recipes: () -> List<ReactingRecipe>,
    private val onChanged: () -> Unit
) : ItemStackHandler(3) {
    val input: ItemStack get() = getStackInSlot(INPUT)
    val catalyst: ItemStack get() = getStackInSlot(CATALYST)

    override fun onContentsChanged(slot: Int) = onChanged()

    override fun isItemValid(slot: Int, stack: ItemStack) = when (slot) {
        INPUT -> recipes().any { !it.inputItem.isEmpty && it.inputItem.test(stack) }
        CATALYST -> recipes().any { !it.catalyst.isEmpty && it.catalyst.test(stack) }
        else -> false
    }

    override fun getSlotLimit(slot: Int) = if (slot == CATALYST) {
        1
    }
    else {
        super.getSlotLimit(slot)
    }

    fun hasSpaceFor(product: ItemStack): Boolean {
        val current = getStackInSlot(OUTPUT)

        return product.isEmpty || current.isEmpty || (ItemHandlerHelper.canItemStacksStack(current, product) &&
            current.count + product.count <= current.maxStackSize)
    }

    fun convert(recipe: ReactingRecipe) {
        if (!recipe.inputItem.isEmpty) {
            extractItem(INPUT, recipe.inputCount, false)
        }

        if (!recipe.outputItem.isEmpty) {
            val product = recipe.outputItem.copy()

            product.grow(getStackInSlot(OUTPUT).count)
            setStackInSlot(OUTPUT, product)
        }
    }

    companion object {
        const val INPUT = 0
        const val CATALYST = 1
        const val OUTPUT = 2
    }
}

//#endregion

//#region Block

class StirredReactorBlock : UprightHorizontalDirectionCellBlock<StirredReactorCell>(
    eln2StandardBlockProperties().noOcclusion()
) {
    override fun getCellProvider() = Eln2Processing.STIRRED_REACTOR_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = StirredReactorBlockEntity(pPos, pState)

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
            (blockEntity as? StirredReactorBlockEntity)?.clientTick()
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "sides", "bucket").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.stirred_reactor.$it").withStyle(ChatFormatting.GRAY))
        }
    }

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult {
        val reactor = pLevel.getBlockEntity(pPos) as? StirredReactorBlockEntity
            ?: return InteractionResult.PASS

        if (FluidUtil.getFluidHandler(pPlayer.getItemInHand(pHand)).isPresent) {
            if (!pLevel.isClientSide) {
                FluidUtil.interactWithFluidHandler(pPlayer, pHand, reactor.tanks.playerHandler)
            }

            return InteractionResult.sidedSuccess(pLevel.isClientSide)
        }

        return pLevel.constructMenuHelper2<StirredReactorBlockEntity>(
            pPos,
            pPlayer,
            Component.translatable("block.$MODID.stirred_reactor"),
            ::StirredReactorMenu
        )
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block) && !pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? StirredReactorBlockEntity)?.dropContents()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

class StirredReactorBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<StirredReactorCell>(pos, state, Eln2Processing.STIRRED_REACTOR_BLOCK_ENTITY.get()),
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    private val options get() = Eln2Processing.STIRRED_REACTOR_OPTIONS

    private var isChargeChanged = true
    private var recipeId: ResourceLocation? = null
    private var sentState = StirredReactorState.EMPTY

    var recipe: ReactingRecipe? = null
        private set

    var progress = 0.0
        private set

    var status = StirredReactorStatus.NoCharge
        private set

    val tanks = StirredReactorTanks(options.tankCapacity, ::isIngredient, ::markChanged)
    val inventory = StirredReactorInventory({ recipes(level!!) }, ::markChanged)
    val menuData = StirredReactorMenuData()

    private val fluidLazy = LazyOptional.of { tanks.pipeHandler }

    private val itemLazy = LazyOptional.of {
        object : ItemStackHandler(0) {
            override fun getSlots() = inventory.slots

            override fun getStackInSlot(slot: Int): ItemStack = inventory.getStackInSlot(slot)

            override fun getSlotLimit(slot: Int) = inventory.getSlotLimit(slot)

            override fun isItemValid(slot: Int, stack: ItemStack) = inventory.isItemValid(slot, stack)

            override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack =
                inventory.insertItem(slot, stack, simulate)

            override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack =
                if (slot == StirredReactorInventory.OUTPUT) {
                    inventory.extractItem(slot, amount, simulate)
                }
                else {
                    ItemStack.EMPTY
                }
        }
    }

    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    @ClientOnly
    var state = StirredReactorState.EMPTY
        private set

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<StirredReactorBlockEntity>? = null

    private fun markChanged() {
        isChargeChanged = true
        setChanged()
    }

    private fun isIngredient(fluid: FluidStack) = recipes(level!!).any { recipe ->
        recipe.inputFluids.any { it.isFluidEqual(fluid) }
    }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> = when (cap) {
        ForgeCapabilities.FLUID_HANDLER -> fluidLazy.cast()
        ForgeCapabilities.ITEM_HANDLER -> itemLazy.cast()
        else -> super.getCapability(cap, side)
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fluidLazy.invalidate()
        itemLazy.invalidate()
    }

    @ServerOnly
    fun update(dt: Double) {
        if (isChargeChanged) {
            isChargeChanged = false
            selectRecipe()
        }

        val stirring = options.stirring(cell.kinetic.node.angularVelocity)

        status = evaluateStatus(stirring)
        react(stirring, dt)
        cell.fill = tanks.fill

        menuData.temperature = cell.temperature
        menuData.minTemperature = recipe?.conditions?.minTemperature ?: Quantity(0.0)
        menuData.maxTemperature = recipe?.conditions?.maxTemperature ?: Quantity(0.0)
        menuData.progress = progress
        menuData.stirring = stirring
        menuData.status = status
        tanks.contents.forEachIndexed { index, fluid -> menuData.setFluid(index, fluid) }

        sendState(
            StirredReactorState(
                tanks.contents.maxBy { it.amount }.copy(),
                tanks.fill,
                stirring,
                status == StirredReactorStatus.Reacting
            )
        )
    }

    private fun selectRecipe() {
        recipe = recipes(level!!)
            .filter { it.matches(tanks.inputs.map { tank -> tank.fluid }, inventory.input, inventory.catalyst) }
            .maxByOrNull { it.inputFluids.size + it.inputCount.coerceAtMost(1) }

        if (recipe?.recipeId != recipeId) {
            recipeId = recipe?.recipeId
            progress = 0.0
        }
    }

    private fun evaluateStatus(stirring: Double): StirredReactorStatus {
        val recipe = this.recipe
            ?: return StirredReactorStatus.NoCharge

        return when {
            !tanks.hasSpaceFor(recipe.outputFluids) -> StirredReactorStatus.OutputFull
            !inventory.hasSpaceFor(recipe.outputItem) -> StirredReactorStatus.OutputFull
            stirring < options.minimumStirring -> StirredReactorStatus.NotStirred
            cell.temperature < recipe.conditions.minTemperature -> StirredReactorStatus.TooCold
            cell.temperature > recipe.conditions.maxTemperature -> StirredReactorStatus.TooHot
            else -> StirredReactorStatus.Reacting
        }
    }

    private fun react(stirring: Double, dt: Double) {
        val recipe = this.recipe

        if (recipe == null || status != StirredReactorStatus.Reacting) {
            cell.reactionPower = Quantity(0.0)

            return
        }

        val rate = stirring / !recipe.conditions.duration

        cell.reactionPower = Quantity(!recipe.conditions.releasedHeat * rate, WATT)
        progress += rate * dt
        setChanged()

        if (progress < 1.0) {
            return
        }

        progress = 0.0
        tanks.convert(recipe)
        inventory.convert(recipe)

        level!!.playSound(
            null, blockPos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, FINISH_VOLUME, FINISH_PITCH
        )
    }

    @ServerOnly
    private fun sendState(state: StirredReactorState) {
        if (!state.isCloseTo(sentState)) {
            sentState = state
            sendBulkPacket(StirredReactorState::serialize, state)
        }
    }

    @ServerOnly
    fun sendRotation(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendRotation(RotatingKineticState.accessor(cell.kinetic.node).get())
            sendBulkPacket(StirredReactorState::serialize, sentState)
        }

        return super.getUpdateTag()
    }

    @ServerOnly
    fun dropContents() {
        for (slot in 0 until inventory.slots) {
            Containers.dropItemStack(
                level!!,
                blockPos.x.toDouble(), blockPos.y.toDouble(), blockPos.z.toDouble(),
                inventory.getStackInSlot(slot)
            )
        }
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<RotatingKineticState>(RotatingKineticState::deserialize) {
            rotation.load(it)
        }

        handler.withHandler<StirredReactorState>(StirredReactorState::deserialize) {
            state = it
        }
    }

    @ClientOnly
    fun clientTick() {
        startSound()

        if (state.isReacting) {
            emitBubbles()
        }
    }

    @ClientOnly
    private fun emitBubbles() {
        val random = level!!.random

        if (random.nextDouble() > BUBBLE_RATE * state.stirring) {
            return
        }

        val position = Vec3.atBottomCenterOf(blockPos)
            .add(0.0, FLOOR_HEIGHT + CHARGE_HEIGHT * state.fill + BUBBLE_HEIGHT, 0.0)
            .add(Vec3.atLowerCornerOf(facing.opposite.normal).scale(0.1 + 0.2 * random.nextDouble()))
            .add(Vec3.atLowerCornerOf(facing.clockWise.normal).scale((random.nextDouble() - 0.5) * 0.4))

        addScaledParticle(ParticleTypes.BUBBLE_POP, position, Vec3(0.0, 0.004, 0.0), BUBBLE_SCALE)
    }

    @ClientOnly
    private fun startSound() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(
            this, Eln2Processing.STIRRED_REACTOR_SOUND.get()
        ).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                val isStirringFluid = state.stirring > MIN_AUDIBLE_STIRRING && state.fill > 0.0

                sound.soundInfo = when {
                    !isStirringFluid -> SoundInfo.QUIET
                    state.isReacting -> SoundInfo(pitch = 0.85 + 0.25 * state.stirring, volume = 0.9)
                    else -> SoundInfo(pitch = 0.75 + 0.25 * state.stirring, volume = 0.35 * state.stirring)
                }
            }

            sound.registerOnAudioManager()
        }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(INVENTORY, inventory.serializeNBT())
        pTag.put(TANKS, tanks.save())
        pTag.putDouble(PROGRESS, progress)

        recipeId?.also {
            pTag.putString(RECIPE, it.toString())
        }
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        inventory.deserializeNBT(pTag.getCompound(INVENTORY))
        tanks.load(pTag.getList(TANKS, Tag.TAG_COMPOUND.toInt()))
        progress = pTag.getDouble(PROGRESS)
        isChargeChanged = true

        if (pTag.contains(RECIPE)) {
            recipeId = ResourceLocation.parse(pTag.getString(RECIPE))
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)
        builder.quantity(cell.temperature)

        if (status == StirredReactorStatus.NotStirred) {
            builder.translateQuantityRow("minimum_speed", options.minimumAngularVelocity)
        }

        builder.quantity(cell.kinetic.node.angularVelocityQuantity)

        tanks.contents.filter { !it.isEmpty }.forEach {
            builder.add(it.displayName.copy().append(": ${it.amount} / ${options.tankCapacity} mB"))
        }

        if (progress > 0.0) {
            builder.progress(progress)
        }
    }

    companion object {
        const val FLOOR_HEIGHT = 3.2 / 16.0
        const val CHARGE_HEIGHT = 8.0 / 16.0

        private const val INVENTORY = "inventory"
        private const val TANKS = "tanks"
        private const val PROGRESS = "progress"
        private const val RECIPE = "recipe"
        private const val FINISH_VOLUME = 0.25f
        private const val FINISH_PITCH = 0.9f
        private const val BUBBLE_RATE = 1.0
        private const val BUBBLE_SCALE = 0.9f
        private const val BUBBLE_HEIGHT = 0.02
        private const val MIN_AUDIBLE_STIRRING = 0.03

        fun recipes(level: Level): List<ReactingRecipe> =
            level.recipeManager.getAllRecipesFor(Eln2Processing.REACTING_RECIPE)
    }
}

//#endregion

//#region Menu

class StirredReactorMenuData : SimpleContainerData(TANK_DATA + 2 * TANK_COUNT) {
    var temperature: Quantity<Temperature>
        get() = Quantity(this.get(TEMPERATURE).toDouble(), KELVIN)
        set(value) { this.set(TEMPERATURE, (!value).toInt()) }

    var minTemperature: Quantity<Temperature>
        get() = Quantity(this.get(MIN_TEMPERATURE).toDouble(), KELVIN)
        set(value) { this.set(MIN_TEMPERATURE, (!value).toInt()) }

    var maxTemperature: Quantity<Temperature>
        get() = Quantity(this.get(MAX_TEMPERATURE).toDouble(), KELVIN)
        set(value) { this.set(MAX_TEMPERATURE, (!value).toInt()) }

    var progress: Double
        get() = this.get(PROGRESS) / RESOLUTION
        set(value) { this.set(PROGRESS, (value * RESOLUTION).toInt()) }

    var stirring: Double
        get() = this.get(STIRRING) / RESOLUTION
        set(value) { this.set(STIRRING, (value * RESOLUTION).toInt()) }

    var status: StirredReactorStatus
        get() = StirredReactorStatus.entries[this.get(STATUS)]
        set(value) { this.set(STATUS, value.ordinal) }

    fun getFluid(tank: Int) = FluidStack(
        BuiltInRegistries.FLUID.byId(this.get(TANK_DATA + 2 * tank)),
        this.get(TANK_DATA + 2 * tank + 1)
    )

    fun setFluid(tank: Int, fluid: FluidStack) {
        this.set(TANK_DATA + 2 * tank, BuiltInRegistries.FLUID.getId(fluid.fluid))
        this.set(TANK_DATA + 2 * tank + 1, fluid.amount)
    }

    companion object {
        const val TANK_COUNT = 2 * ReactingRecipe.MAX_FLUIDS

        private const val TEMPERATURE = 0
        private const val MIN_TEMPERATURE = 1
        private const val MAX_TEMPERATURE = 2
        private const val PROGRESS = 3
        private const val STIRRING = 4
        private const val STATUS = 5
        private const val TANK_DATA = 6
        private const val RESOLUTION = 16384.0
    }
}

class StirredReactorMenu(
    pContainerId: Int,
    playerInventory: Inventory,
    inventory: StirredReactorInventory,
    val data: StirredReactorMenuData,
    val access: ContainerLevelAccess
) : AbstractContainerMenu(Eln2Processing.STIRRED_REACTOR_MENU.get(), pContainerId) {
    @ServerOnly
    constructor(entity: StirredReactorBlockEntity, id: Int, playerInventory: Inventory) : this(
        id,
        playerInventory,
        entity.inventory,
        entity.menuData,
        ContainerLevelAccess.create(entity.level!!, entity.blockPos)
    )

    constructor(pContainerId: Int, playerInventory: Inventory) : this(
        pContainerId,
        playerInventory,
        StirredReactorInventory({ StirredReactorBlockEntity.recipes(playerInventory.player.level()) }) { },
        StirredReactorMenuData(),
        ContainerLevelAccess.NULL
    )

    init {
        addSlot(SlotItemHandler(inventory, StirredReactorInventory.INPUT, 62, 18))
        addSlot(SlotItemHandler(inventory, StirredReactorInventory.CATALYST, 62, 38))
        addSlot(SlotItemHandler(inventory, StirredReactorInventory.OUTPUT, 152, 28))
        addDataSlots(data)
        ContainerHelper.addPlayerGrid(playerInventory, this::addSlot)
    }

    override fun stillValid(pPlayer: Player) =
        stillValid(access, pPlayer, Eln2Processing.STIRRED_REACTOR_BLOCK.block.get())

    override fun quickMoveStack(pPlayer: Player, pIndex: Int) = ContainerHelper.quickMove(slots, pPlayer, pIndex)
}

class StirredReactorScreen(menu: StirredReactorMenu, playerInventory: Inventory, title: Component) :
    MyAbstractContainerScreen<StirredReactorMenu>(menu, playerInventory, title)
{
    private val options get() = Eln2Processing.STIRRED_REACTOR_OPTIONS

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        blitHelper(pGuiGraphics, TEXTURE)
        renderTemperature(pGuiGraphics)
        TANK_X.indices.forEach { renderTank(pGuiGraphics, it) }

        pGuiGraphics.fill(
            leftPos + STIRRING_X, topPos + STIRRING_Y,
            leftPos + STIRRING_X + (menu.data.stirring * STIRRING_WIDTH).toInt(), topPos + STIRRING_Y + STIRRING_HEIGHT,
            STIRRING_COLOR
        )

        pGuiGraphics.blit(
            TEXTURE,
            leftPos + ARROW_X, topPos + ARROW_Y,
            FILL_U, ARROW_V,
            (menu.data.progress * ARROW_WIDTH).toInt(), ARROW_HEIGHT
        )
    }

    private fun renderTank(graphics: GuiGraphics, tank: Int) {
        val fluid = menu.data.getFluid(tank)

        if (fluid.isEmpty) {
            return
        }

        val height = (fluid.amount * GAUGE_HEIGHT / options.tankCapacity).coerceIn(1, GAUGE_HEIGHT)
        val left = leftPos + TANK_X[tank]
        val bottom = topPos + GAUGE_Y + GAUGE_HEIGHT
        val color = IClientFluidTypeExtensions.of(fluid.fluid).tintColor or OPAQUE

        graphics.fill(left, bottom - height, left + TANK_WIDTH, bottom, color)
    }

    private fun temperatureHeight(temperature: Quantity<Temperature>) =
        map(!temperature, MIN_TEMPERATURE, MAX_TEMPERATURE, 0.0, GAUGE_HEIGHT.toDouble()).toInt().coerceIn(0, GAUGE_HEIGHT)

    private fun renderTemperature(graphics: GuiGraphics) {
        val left = leftPos + THERMOMETER_X
        val bottom = topPos + GAUGE_Y + GAUGE_HEIGHT
        val height = temperatureHeight(menu.data.temperature)

        graphics.blit(TEXTURE, left, bottom - height, FILL_U, GAUGE_HEIGHT - height, THERMOMETER_WIDTH, height)

        if (!menu.data.maxTemperature > 0.0) {
            listOf(menu.data.minTemperature, menu.data.maxTemperature).forEach {
                val marker = bottom - temperatureHeight(it)

                graphics.fill(left - 1, marker, left + THERMOMETER_WIDTH + 1, marker + 1, MARKER_COLOR)
            }
        }
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) {
        super.renderLabels(pGuiGraphics, pMouseX, pMouseY)
        pGuiGraphics.drawString(font, menu.data.status.component, STATUS_X, STATUS_Y, LABEL_COLOR, false)
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)

        val text = describe(pMouseX.toDouble(), pMouseY.toDouble())

        if (text.isNotEmpty()) {
            pGuiGraphics.renderComponentTooltip(font, text, pMouseX, pMouseY)
        }
    }

    private fun describe(mouseX: Double, mouseY: Double): List<Component> {
        if (isHovering(THERMOMETER_X, GAUGE_Y, THERMOMETER_WIDTH, GAUGE_HEIGHT, mouseX, mouseY)) {
            val temperature = Component.literal(menu.data.temperature.classify())

            return if (!menu.data.maxTemperature > 0.0) {
                listOf(
                    temperature,
                    Component.translatable(
                        "tooltip.$MODID.stirred_reactor.window",
                        menu.data.minTemperature.classify(),
                        menu.data.maxTemperature.classify()
                    ).withStyle(ChatFormatting.GRAY)
                )
            }
            else {
                listOf(temperature)
            }
        }

        if (isHovering(STIRRING_X, STIRRING_Y, STIRRING_WIDTH, STIRRING_HEIGHT, mouseX, mouseY)) {
            return listOf(
                Component.translatable(
                    "tooltip.$MODID.stirred_reactor.stirring",
                    (menu.data.stirring * 100.0).toInt(),
                    options.minimumAngularVelocity.classify()
                )
            )
        }

        val tank = TANK_X.indices.firstOrNull {
            isHovering(TANK_X[it], GAUGE_Y, TANK_WIDTH, GAUGE_HEIGHT, mouseX, mouseY)
        } ?: return emptyList()

        val fluid = menu.data.getFluid(tank)

        return if (fluid.isEmpty) {
            listOf(Component.translatable("tooltip.$MODID.stirred_reactor.empty"))
        }
        else {
            listOf(
                fluid.displayName,
                Component.literal("${fluid.amount} / ${options.tankCapacity} mB").withStyle(ChatFormatting.GRAY)
            )
        }
    }

    companion object {
        private val TEXTURE = resource("textures/gui/container/stirred_reactor.png")
        private val TANK_X = listOf(26, 43, 118, 135)
        private const val OPAQUE = 0xFF000000.toInt()
        private const val MIN_TEMPERATURE = 273.15
        private const val MAX_TEMPERATURE = 973.15
        private const val FILL_U = 176
        private const val GAUGE_Y = 17
        private const val GAUGE_HEIGHT = 40
        private const val TANK_WIDTH = 12
        private const val THERMOMETER_X = 10
        private const val THERMOMETER_WIDTH = 8
        private const val MARKER_COLOR = 0xFF202020.toInt()
        private const val STIRRING_X = 84
        private const val STIRRING_Y = 45
        private const val STIRRING_WIDTH = 28
        private const val STIRRING_HEIGHT = 3
        private const val STIRRING_COLOR = 0xFF7FB3D1.toInt()
        private const val ARROW_X = 84
        private const val ARROW_Y = 28
        private const val ARROW_V = 42
        private const val ARROW_WIDTH = 28
        private const val ARROW_HEIGHT = 12
        private const val STATUS_X = 10
        private const val STATUS_Y = 64
        private const val LABEL_COLOR = 0x404040
    }
}

//#endregion

//#region Visual

class StirredReactorBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: StirredReactorBlockEntity,
    partialTick: Float
) : AnimatedMachineVisual<StirredReactorBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)
    private val drive = createInstance(FlwModels.STIRRED_REACTOR_DRIVE)
    private val impeller = createInstance(FlwModels.STIRRED_REACTOR_IMPELLER)

    private val charge = ctx.instancerProvider()
        .instancer(
            InstanceTypes.TRANSFORMED,
            PartialModelHelper.applyMaterial(
                FlwModels.STIRRED_REACTOR_CHARGE, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT
            )
        )
        .createInstance()

    override val facing: Direction
        get() = blockEntity.facing

    init {
        createInstance(FlwModels.STIRRED_REACTOR_BODY).toMachineFrame().setChanged()
        pose()
    }

    override fun spannedSections(): LongSet {
        val result = LongOpenHashSet()

        result.add(SectionPos.asLong(pos))

        Direction.entries.forEach {
            result.add(SectionPos.asLong(pos.relative(it)))
        }

        return result
    }

    override fun pose() {
        val angle = rotation.update()

        drive.toMachineFrame()
            .turnWithShaft(Direction.NORTH, angle)
            .setChanged()

        impeller.toMachineFrame()
            .translate(0.5, 0.0, STIRRER_Z)
            .rotate(Quaternionf().rotationY(angle.toFloat()))
            .translate(-0.5, 0.0, -STIRRER_Z)
            .setChanged()

        poseCharge()
    }

    private fun poseCharge() {
        val state = blockEntity.state

        if (state.fluid.isEmpty || state.fill <= 0.0) {
            charge.setZeroTransform().setChanged()

            return
        }

        val tint = IClientFluidTypeExtensions.of(state.fluid.fluid).tintColor

        charge.toMachineFrame()
            .translate(0.0, StirredReactorBlockEntity.FLOOR_HEIGHT, 0.0)
            .scale(1.0f, state.fill.coerceIn(MIN_FILL, 1.0).toFloat(), 1.0f)
            .translate(0.0, -StirredReactorBlockEntity.FLOOR_HEIGHT, 0.0)

        charge.color(tint shr 16 and 0xFF, tint shr 8 and 0xFF, tint and 0xFF, CHARGE_ALPHA).setChanged()
    }

    override fun _delete() {
        super._delete()
        charge.delete()
    }

    companion object {
        private const val STIRRER_Z = 9.4 / 16.0
        private const val MIN_FILL = 0.04
        private const val CHARGE_ALPHA = 0xB8
    }
}

//#endregion
