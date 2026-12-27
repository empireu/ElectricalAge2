@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemHandlerHelper
import net.minecraftforge.items.ItemStackHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.ageseries.libage.sim.Simulator
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.InternallyHeated
import org.eln2.mc.common.content.LoadFault
import org.eln2.mc.common.content.RemoteControlledLoadCell
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.ShaftEndObject
import org.eln2.mc.common.content.deliverItems
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3dMask
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min

//#region Model

/**
 * @param pumpedPressure How much the pressure rises when the shaft turns by one radian.
 * @param leakTime The time in which most of the pressure is lost when the shaft stands still.
 * @param ratedTorque The torque that is needed to turn the pump at the working pressure.
 * @param regulationBand The heater reduces its power in this range below the regulated temperature.
 * */
data class DiamondPressOptions(
    val load: RemoteControlledLoadOptions,
    val node: FrictionNodeDescription,
    val maxTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val workingPressure: Quantity<Pressure>,
    val reliefPressure: Quantity<Pressure>,
    val pumpedPressure: Quantity<Pressure>,
    val leakTime: Quantity<Time>,
    val ratedTorque: Quantity<Torque>,
    val capsule: ThermalMassDefinition,
    val insulation: ConnectionParameters,
    val workingTemperature: Quantity<Temperature>,
    val regulatedTemperature: Quantity<Temperature>,
    val regulationBand: Double,
    val pressingTime: Quantity<Time>,
    val cokePerDiamond: Int
) {
    fun torque(pressure: Double) = !ratedTorque * pressure / !workingPressure

    fun nextPressure(pressure: Double, speed: Double, dt: Double) =
        (pressure + (speed * !pumpedPressure - pressure / !leakTime) * dt).coerceIn(0.0, !reliefPressure)

    fun heaterOpening(temperature: Double) =
        ((!regulatedTemperature - temperature) / regulationBand).coerceIn(0.0, 1.0)

    val minimumAngularVelocity: Quantity<AngularVelocity>
        get() = Quantity(!workingPressure / (!pumpedPressure * !leakTime), RADIAN_PER_SECOND)
}

enum class DiamondPressStatus(val translationKey: String) {
    NoCoke("no_coke"),
    OutputFull("output_full"),
    SwitchedOff("switched_off"),
    NoPower("no_power"),
    ReversedPolarity("reversed_polarity"),
    LowPressure("low_pressure"),
    Heating("heating"),
    Pressing("pressing");

    val component: Component get() = Component.translatable("waila.$MODID.diamond_press_status.$translationKey")

    companion object {
        fun of(fault: LoadFault) = when (fault) {
            LoadFault.SwitchedOff -> SwitchedOff
            LoadFault.NoPower -> NoPower
            LoadFault.ReversedPolarity -> ReversedPolarity
        }
    }
}

/**
 * @param pressure The fraction of the pressure at which the relief valve opens.
 * */
data class DiamondPressState(val pressure: Double, val temperature: Double, val hasCapsule: Boolean) {
    fun isCloseTo(other: DiamondPressState) = hasCapsule == other.hasCapsule &&
        pressure.approxEq(other.pressure, PRESSURE_TOLERANCE) &&
        temperature.approxEq(other.temperature, TEMPERATURE_TOLERANCE)

    companion object {
        private const val PRESSURE_TOLERANCE = 0.01
        private const val TEMPERATURE_TOLERANCE = 15.0

        val IDLE = DiamondPressState(0.0, !STANDARD_TEMPERATURE, false)

        fun serialize(state: DiamondPressState, buffer: FriendlyByteBuf) {
            buffer.writeFloat(state.pressure.toFloat())
            buffer.writeFloat(state.temperature.toFloat())
            buffer.writeBoolean(state.hasCapsule)
        }

        fun deserialize(buffer: FriendlyByteBuf) = DiamondPressState(
            buffer.readFloat().toDouble(),
            buffer.readFloat().toDouble(),
            buffer.readBoolean()
        )
    }
}

//#endregion

//#region Cell

/**
 * The shaft drives a pump that builds up the pressure, and the electrical power heats the capsule.
 * */
class DiamondPressCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    override val kineticMap: MonopoleMap,
    val options: DiamondPressOptions
) :
    RemoteControlledLoadCell(ci, electricalMap, signalMap, options.load),
    SidedKineticMonoMapped<DiamondPressCell>,
    InternallyHeated
{
    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    @SimObject
    val kinetic = ShaftEndObject(this, options.node, options.maxTorque)

    @Behavior
    val breakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @Behavior
    val stress = KineticStressBehavior.create(options.maxTorque, this) {
        kinetic.node.extension.impulse / kinetic.node.simulation.dt
    }

    val capsule = options.capsule().also {
        environmentData.loadTemperature(it)
    }

    override val internalTemperature get() = capsule.temperature

    private val environmentSimulator = Simulator().also {
        it.add(capsule)
        environmentData.connect(it, options.insulation, capsule)
    }

    @CrossThreadAccess @Volatile
    var isReady = false

    @CrossThreadAccess
    var pressure = Quantity<Pressure>(0.0)

    @CrossThreadAccess
    var pressedTime = Quantity<Time>(0.0)

    val hasPressure get() = pressure >= options.workingPressure
    val isHot get() = capsule.temperature >= options.workingTemperature
    val isFinished get() = pressedTime >= options.pressingTime
    val progress get() = (!pressedTime / !options.pressingTime).coerceIn(0.0, 1.0)

    override val demandedPower: Double
        get() = if (isReady) {
            !loadOptions.ratedPower * powerCommand * options.heaterOpening(!capsule.temperature)
        }
        else {
            0.0
        }

    @Replicator
    fun replicator(target: DiamondPressBlockEntity) = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(kinetic.node),
        { target.sendRotation(it) },
        this,
        kinetic.node::simulation
    )

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        super.subscribe(subscribers)
        subscribers.addPre(this::pump)
        subscribers.addPost(this::press)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    private fun pump(dt: Double, phase: SimulationPhase) {
        pressure = Quantity(options.nextPressure(!pressure, abs(kinetic.node.angularVelocity), dt))

        val friction = options.node.frictionDescription
        val torque = options.torque(!pressure)

        kinetic.node.coulombFriction = !friction.coulombFriction + torque
        kinetic.node.staticFriction = !friction.staticThreshold + torque
    }

    private fun press(dt: Double, phase: SimulationPhase) {
        if (isReady && hasPressure && isHot) {
            pressedTime = Quantity(!pressedTime + dt)
        }
    }

    override fun consume(energy: Double, dt: Double) {
        capsule.energy = Quantity(!capsule.energy + energy)
        environmentSimulator.step(dt)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        if (isReady || !pressure > MIN_SAVED_PRESSURE) {
            setChanged()
        }

        (container as? DiamondPressBlockEntity)?.update()
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(TEMPERATURE, !capsule.temperature)
        it.putDouble(PRESSURE, !pressure)
        it.putDouble(PRESSED_TIME, !pressedTime)
    }

    override fun loadCellData(tag: CompoundTag) {
        capsule.temperature = Quantity(tag.getDouble(TEMPERATURE), KELVIN)
        pressure = Quantity(tag.getDouble(PRESSURE))
        pressedTime = Quantity(tag.getDouble(PRESSED_TIME))
    }

    companion object {
        private const val TEMPERATURE = "temperature"
        private const val PRESSURE = "pressure"
        private const val PRESSED_TIME = "pressedTime"
        private const val MIN_SAVED_PRESSURE = 1.0
    }
}

//#endregion

//#region Block

class DiamondPressInventory(private val onChanged: () -> Unit) : ItemStackHandler(SLOT_COUNT) {
    val coke: ItemStack get() = getStackInSlot(INPUT_SLOT)

    override fun isItemValid(slot: Int, stack: ItemStack) = slot == INPUT_SLOT && isCoke(stack)

    override fun onContentsChanged(slot: Int) = onChanged()

    fun hasSpace() = getStackInSlot(OUTPUT_SLOT).let { it.isEmpty || it.count < it.maxStackSize }

    fun convert(cokeCount: Int) {
        extractItem(INPUT_SLOT, cokeCount, false)
        setStackInSlot(OUTPUT_SLOT, ItemStack(Items.DIAMOND, getStackInSlot(OUTPUT_SLOT).count + 1))
    }

    companion object {
        const val INPUT_SLOT = 0
        const val OUTPUT_SLOT = 1
        const val SLOT_COUNT = 2

        fun isCoke(stack: ItemStack) =
            stack.`is`(Eln2Ingredients.COKE.get()) || stack.`is`(Eln2Ingredients.COKE_DUST.get())
    }
}

class DiamondPressItemHandler(private val inventory: DiamondPressInventory) : IItemHandler by inventory {
    override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack =
        if (slot == DiamondPressInventory.OUTPUT_SLOT) {
            inventory.extractItem(slot, amount, simulate)
        }
        else {
            ItemStack.EMPTY
        }
}

class DiamondPressBlock : UprightHorizontalDirectionCellBlock<DiamondPressCell>() {
    override val pipelikeMask get() = Base6Direction3dMask.FRONT

    override fun getCellProvider() = Eln2Processing.DIAMOND_PRESS_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = DiamondPressBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "drive", "sides").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.diamond_press.$it").withStyle(ChatFormatting.GRAY))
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
        val press = pLevel.getBlockEntity(pPos) as? DiamondPressBlockEntity
            ?: return InteractionResult.PASS

        return press.interact(pPlayer, pHand)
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
            (pLevel.getBlockEntity(pPos) as? DiamondPressBlockEntity)?.also {
                it.dropContents()
                it.destroyDelegates()
            }
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

class DiamondPressBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<DiamondPressCell>(pos, state, Eln2Processing.DIAMOND_PRESS_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<DiamondPressBlockEntity>,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    private val options get() = Eln2Processing.DIAMOND_PRESS_OPTIONS

    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Processing.DIAMOND_PRESS_DELEGATE_MAP.value

    val inventory = DiamondPressInventory { setChanged() }

    private val itemLazy = LazyOptional.of { DiamondPressItemHandler(inventory) }

    var status = DiamondPressStatus.NoCoke
        private set

    private var sentState = DiamondPressState.IDLE

    @ClientOnly
    var state = DiamondPressState.IDLE
        private set

    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    private val outputSide get() = representativeFacing.clockWise

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            itemLazy.cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        itemLazy.invalidate()
    }

    override fun onDelegateUse(
        delegate: BlockEntity,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ) = interact(pPlayer, pHand)

    /**
     * Puts coke in. An empty hand takes the diamonds out, or the coke if there are none.
     * */
    fun interact(player: Player, hand: InteractionHand): InteractionResult {
        val stack = player.getItemInHand(hand)
        val isCoke = DiamondPressInventory.isCoke(stack)

        if (!isCoke && (!stack.isEmpty || hand != InteractionHand.MAIN_HAND)) {
            return InteractionResult.PASS
        }

        if (level!!.isClientSide) {
            return InteractionResult.SUCCESS
        }

        if (isCoke) {
            player.setItemInHand(hand, inventory.insertItem(DiamondPressInventory.INPUT_SLOT, stack, false))
            return InteractionResult.CONSUME
        }

        val slot = if (inventory.getStackInSlot(DiamondPressInventory.OUTPUT_SLOT).isEmpty) {
            DiamondPressInventory.INPUT_SLOT
        }
        else {
            DiamondPressInventory.OUTPUT_SLOT
        }

        ItemHandlerHelper.giveItemToPlayer(player, inventory.extractItem(slot, Item.MAX_STACK_SIZE, false))

        return InteractionResult.CONSUME
    }

    @ServerOnly
    fun update() {
        val obstacle = when {
            !inventory.hasSpace() -> DiamondPressStatus.OutputFull
            inventory.coke.count < options.cokePerDiamond -> DiamondPressStatus.NoCoke
            else -> null
        }

        cell.isReady = obstacle == null

        if (obstacle == DiamondPressStatus.NoCoke) {
            cell.pressedTime = Quantity(0.0)
        }

        if (obstacle == null && cell.isFinished) {
            finishDiamond()
        }

        if (level!!.gameTime % DELIVERY_INTERVAL == 0L) {
            inventory.deliverItems(
                level!!,
                blockPos.above().relative(outputSide),
                outputSide,
                listOf(DiamondPressInventory.OUTPUT_SLOT)
            )
        }

        status = obstacle
            ?: cell.fault?.let { DiamondPressStatus.of(it) }
            ?: when {
                !cell.isHot -> DiamondPressStatus.Heating
                !cell.hasPressure -> DiamondPressStatus.LowPressure
                else -> DiamondPressStatus.Pressing
            }

        sendState()
    }

    private fun finishDiamond() {
        inventory.convert(options.cokePerDiamond)
        cell.pressedTime = Quantity(0.0)
        level!!.playSound(null, blockPos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0f, 0.8f)
    }

    @ServerOnly
    private fun sendState() {
        val state = DiamondPressState(
            !cell.pressure / !options.reliefPressure,
            !cell.capsule.temperature,
            !inventory.coke.isEmpty
        )

        if (!state.isCloseTo(sentState)) {
            sentState = state
            sendBulkPacket(DiamondPressState::serialize, state)
        }
    }

    @ServerOnly
    fun sendRotation(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        sendBulkPacket(DiamondPressState::serialize, sentState)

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
        handler.withHandler<DiamondPressState>(DiamondPressState::deserialize) {
            state = it
        }

        handler.withHandler<RotatingKineticState>(RotatingKineticState::deserialize) {
            rotation.load(it)
        }
    }

    override fun getRenderBoundingBox(): AABB = AABB(blockPos).minmax(AABB(blockPos.above()))

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(INVENTORY, inventory.serializeNBT())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        inventory.deserializeNBT(pTag.getCompound(INVENTORY))
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)
        builder.quantity(cell.pressure)
        builder.quantity(cell.capsule.temperature)
        builder.quantityInput(cell.inputPower)
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)

        if (cell.pressedTime > Quantity(0.0)) {
            builder.progress(cell.progress)
        }
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        private const val INVENTORY = "inventory"
        private const val DELIVERY_INTERVAL = 4L
    }
}

//#endregion

//#region Visual

class DiamondPressBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: DiamondPressBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<DiamondPressBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)
    private val pressure = FramerateIndependentSmoother1d(PRESSURE_SMOOTHING)
    private val ram = createInstance(FlwModels.DIAMOND_PRESS_RAM)
    private val rotor = createInstance(FlwModels.DIAMOND_PRESS_ROTOR)
    private val needle = createInstance(FlwModels.DIAMOND_PRESS_NEEDLE)

    private val capsule = ctx.instancerProvider()
        .instancer(
            InstanceTypes.TRANSFORMED,
            PartialModelHelper.applyMaterial(FlwModels.DIAMOND_PRESS_CAPSULE, FlwMaterials.GLOWING)
        )
        .createInstance()

    init {
        createInstance(FlwModels.DIAMOND_PRESS_BODY).toMachineFrame().setChanged()
        pose()
    }

    override fun pose() {
        val state = blockEntity.state

        pressure.update(state.pressure)

        ram.toMachineFrame()
            .translate(0.0, -RAM_TRAVEL * min(1.0, pressure.value / CONTACT_PRESSURE), 0.0)
            .setChanged()

        rotor.toMachineFrame()
            .turnWithShaft(Direction.NORTH, rotation.update())
            .setChanged()

        needle.toMachineFrame()
            .translate(0.5, GAUGE_HEIGHT, 0.0)
            .rotateZ(((0.5 - pressure.value) * GAUGE_ANGLE).toFloat())
            .translate(-0.5, -GAUGE_HEIGHT, 0.0)
            .setChanged()

        poseCapsule(state)
    }

    private fun poseCapsule(state: DiamondPressState) {
        if (state.hasCapsule) {
            val color = HeatGlow.evaluate(state.temperature)

            capsule.toMachineFrame().color(color.x.toInt(), color.y.toInt(), color.z.toInt(), 0xFF)
        }
        else {
            capsule.setZeroTransform()
        }

        capsule.setChanged()
    }

    override fun _delete() {
        super._delete()
        capsule.delete()
    }

    companion object {
        private const val PRESSURE_SMOOTHING = 0.4
        private const val RAM_TRAVEL = 1.6 / 16.0
        private const val CONTACT_PRESSURE = 0.1
        private const val GAUGE_HEIGHT = 27.6 / 16.0
        private const val GAUGE_ANGLE = 1.5 * PI
    }
}

//#endregion
