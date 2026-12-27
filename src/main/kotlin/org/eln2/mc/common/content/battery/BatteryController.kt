package org.eln2.mc.common.content.battery

import dev.engine_room.flywheel.api.instance.Instance
import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.material.SimpleMaterial
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.MenuProvider
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerLevelAccess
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
import net.minecraftforge.network.NetworkEvent
import net.minecraftforge.network.NetworkHooks
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.map
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.ElectricalPin
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.screens.BatteryControllerScreen
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.common.blocks.foundation.GridCellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.MAX_SIGNAL
import org.eln2.mc.common.content.ThermalWireObject
import org.eln2.mc.common.content.modules.Eln2Batteries
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.grids.GridConnectionCell
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridNode
import org.eln2.mc.common.network.Networking
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.useSubTagIfPreset
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import java.util.function.Consumer
import java.util.function.Supplier
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

//#region Model

data class BatteryControllerOptions(
    val rating: BatteryRegulatorRating,
    val defaultSettings: BatterySettings,
    val thermal: ThermalMassDefinition,
    val leakage: ConnectionParameters,
    val deratingTemperature: Quantity<Temperature>,
    val shutdownTemperature: Quantity<Temperature>,
    val breakdownPotential: Quantity<Potential>
) {
    fun thermalLimit(temperature: Quantity<Temperature>) = map(
        !temperature,
        !deratingTemperature,
        !shutdownTemperature,
        1.0,
        0.0
    ).coerceIn(0.0, 1.0)
}

fun BatterySettings.toNbt() = CompoundTag().also { tag ->
    BatterySetting.entries.forEach { tag.putDouble(it.key, this[it]) }
    tag.putBoolean(IS_ENABLED, isEnabled)
}

fun readBatterySettings(tag: CompoundTag, defaults: BatterySettings): BatterySettings {
    val values = BatterySetting.entries.map { if (tag.contains(it.key)) tag.getDouble(it.key) else defaults[it] }

    return BatterySettings(values, !tag.contains(IS_ENABLED) || tag.getBoolean(IS_ENABLED))
}

private const val IS_ENABLED = "isEnabled"

fun BatterySettings.write(buffer: FriendlyByteBuf) {
    BatterySetting.entries.forEach { buffer.writeDouble(this[it]) }
    buffer.writeBoolean(isEnabled)
}

fun readBatterySettings(buffer: FriendlyByteBuf) =
    BatterySettings(BatterySetting.entries.map { buffer.readDouble() }, buffer.readBoolean())

data class BatteryReadout(
    val status: BatteryRegulatorStatus,
    val busPotential: Double,
    val busCurrent: Double,
    val batteryPotential: Double,
    val batteryCurrent: Double,
    val charge: Double,
    val isCalibrated: Boolean,
    val temperature: Quantity<Temperature>
) {
    val batteryPower get() = batteryPotential * batteryCurrent

    fun write(buffer: FriendlyByteBuf) {
        buffer.writeEnum(status)
        buffer.writeFloat(busPotential.toFloat())
        buffer.writeFloat(busCurrent.toFloat())
        buffer.writeFloat(batteryPotential.toFloat())
        buffer.writeFloat(batteryCurrent.toFloat())
        buffer.writeFloat(charge.toFloat())
        buffer.writeBoolean(isCalibrated)
        buffer.writeFloat((!temperature).toFloat())
    }

    companion object {
        fun read(buffer: FriendlyByteBuf) = BatteryReadout(
            status = buffer.readEnum(BatteryRegulatorStatus::class.java),
            busPotential = buffer.readFloat().toDouble(),
            busCurrent = buffer.readFloat().toDouble(),
            batteryPotential = buffer.readFloat().toDouble(),
            batteryCurrent = buffer.readFloat().toDouble(),
            charge = buffer.readFloat().toDouble(),
            isCalibrated = buffer.readBoolean(),
            temperature = Quantity(buffer.readFloat().toDouble(), KELVIN)
        )
    }
}

data class BatterySample(val potential: Float, val current: Float, val charge: Float) {
    fun write(buffer: FriendlyByteBuf) {
        buffer.writeFloat(potential)
        buffer.writeFloat(current)
        buffer.writeFloat(charge)
    }

    companion object {
        fun read(buffer: FriendlyByteBuf) = BatterySample(buffer.readFloat(), buffer.readFloat(), buffer.readFloat())
    }
}

class BatteryHistory {
    private val stored = ArrayDeque<BatterySample>()

    val samples: List<BatterySample> get() = stored

    var sampleCount = 0L
        private set

    fun add(sample: BatterySample) {
        if (stored.size == CAPACITY) {
            stored.removeFirst()
        }

        stored.addLast(sample)
        sampleCount++
    }

    fun samplesAfter(count: Long) = stored.takeLast((sampleCount - count).coerceIn(0, stored.size.toLong()).toInt())

    companion object {
        const val CAPACITY = 240
        const val INTERVAL_TICKS = 100
    }
}

data class BatteryControllerActivity(val status: BatteryRegulatorStatus, val charge: Double, val load: Double) {
    fun quantized() = BatteryControllerActivity(status, quantize(charge), quantize(load))

    companion object {
        private const val STEPS = 40.0

        val NONE = BatteryControllerActivity(BatteryRegulatorStatus.Standby, 0.0, 0.0)

        private fun quantize(value: Double) = (value * STEPS).roundToInt() / STEPS

        fun serialize(activity: BatteryControllerActivity, buffer: FriendlyByteBuf) {
            buffer.writeEnum(activity.status)
            buffer.writeFloat(activity.charge.toFloat())
            buffer.writeFloat(activity.load.toFloat())
        }

        fun deserialize(buffer: FriendlyByteBuf) = BatteryControllerActivity(
            buffer.readEnum(BatteryRegulatorStatus::class.java),
            buffer.readFloat().toDouble(),
            buffer.readFloat().toDouble()
        )
    }
}

val BatteryRegulatorStatus.component: Component
    get() = Component.translatable("waila.$MODID.battery_controller_status.$translationKey")

//#endregion

//#region Cell

class BatteryControllerObject(cell: BatteryControllerCell) :
    ElectricalObject<BatteryControllerCell>(cell),
    PersistentObject
{
    val regulator = BatteryRegulator(cell.options.rating, cell.options.defaultSettings)
    val signalInput = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }
    val signalOutput = SignalSource()

    var isRemoteControlled = false
        private set

    val command: Double
        get() = if (isRemoteControlled) {
            (signalInput.potential / MAX_SIGNAL).coerceIn(0.0, 1.0)
        }
        else {
            1.0
        }

    override fun offerPolar(remote: ElectricalObject<*>): ElectricalPin? = when {
        cell.signalInputMap.evaluates(cell, remote.cell) -> signalInput.positive
        cell.signalOutputMap.evaluates(cell, remote.cell) -> signalOutput.offerOutput()
        else -> null
    }

    override fun offerTerminal(gc: GridConnectionCell, m0: GridConnectionCell.NodeInfo): ElectricalPin? =
        when (m0.terminal) {
            BUS_NEGATIVE -> regulator.bus.source.negative
            BUS_POSITIVE -> regulator.bus.resistor.positive
            BATTERY_NEGATIVE -> regulator.battery.source.negative
            BATTERY_POSITIVE -> regulator.battery.resistor.positive
            else -> null
        }

    override fun addComponents(circuit: ElectricalComponentSet) {
        for (port in listOf(regulator.bus, regulator.battery)) {
            circuit.add(port.source)
            circuit.add(port.resistor)
        }

        circuit.add(signalInput)
        circuit.add(signalOutput)
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)

        for (port in listOf(regulator.bus, regulator.battery)) {
            map.join(port.source.positive, port.resistor.negative)
        }

        map.ground(signalInput.negative)
        signalOutput.build(map)

        isRemoteControlled = connections.any { cell.signalInputMap.evaluates(cell, it.cell) }
    }

    override fun saveObjectNbt() = CompoundTag().also {
        val state = regulator.state

        it.putDouble(LINK_ENERGY, state.linkEnergy)
        it.putDouble(CHARGE, state.charge)
        it.putBoolean(IS_CALIBRATED, state.isCalibrated)
        it.putBoolean(IS_FULL, state.isFull)
        it.putBoolean(IS_EMPTY, state.isEmpty)
    }

    override fun loadObjectNbt(tag: CompoundTag) {
        regulator.state = BatteryRegulatorState(
            linkEnergy = tag.getDouble(LINK_ENERGY),
            charge = tag.getDouble(CHARGE),
            isCalibrated = tag.getBoolean(IS_CALIBRATED),
            isFull = tag.getBoolean(IS_FULL),
            isEmpty = tag.getBoolean(IS_EMPTY)
        )
    }

    companion object {
        const val BUS_NEGATIVE = 0
        const val BUS_POSITIVE = 1
        const val BATTERY_NEGATIVE = 2
        const val BATTERY_POSITIVE = 3

        private const val LINK_ENERGY = "linkEnergy"
        private const val CHARGE = "charge"
        private const val IS_CALIBRATED = "isCalibrated"
        private const val IS_FULL = "isFull"
        private const val IS_EMPTY = "isEmpty"
    }
}

class BatteryControllerCell(
    ci: CellCreateInfo,
    val signalInputMap: MonopoleMap,
    val signalOutputMap: MonopoleMap,
    val options: BatteryControllerOptions
) : Cell(ci), SidedElectrical<BatteryControllerCell> {
    @SimObject
    val thermalWire = ThermalWireObject(this, options.thermal(), options.leakage)

    @SimObject
    val controller = BatteryControllerObject(this)

    @Behavior
    val dielectricBreakdown = DielectricBreakdownBehavior.create(this).also {
        for (port in listOf(controller.regulator.bus, controller.regulator.battery)) {
            it.addPort(port.source, !options.breakdownPotential, !options.breakdownPotential)
            it.addPort(port.resistor, !options.breakdownPotential, !options.breakdownPotential)
        }
    }

    @Node
    val grid = GridNode(this)

    @CrossThreadAccess @Volatile
    var settings = options.defaultSettings.sanitized(options.rating)
        set(value) {
            field = value.sanitized(options.rating)
            setChanged()
        }

    @CrossThreadAccess @Volatile
    var readout = createReadout()
        private set

    @OnServerThread
    val history = BatteryHistory()

    override fun getElectricalSizeOnSide(side: Base6Direction3d, targetCell: Cell) =
        if (signalInputMap.evaluates(this, targetCell) || signalOutputMap.evaluates(this, targetCell)) {
            ElectricalSize.Signal
        }
        else {
            null
        }

    override fun saveCellData() = settings.toNbt()

    override fun loadCellData(tag: CompoundTag) {
        settings = readBatterySettings(tag, options.defaultSettings)
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPost(this::simulationTick)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addSubscriber(
            SubscriberOptions(BatteryHistory.INTERVAL_TICKS, ServerPhase.End), this::recordSample
        )
    }

    private fun simulationTick(dt: Double, phase: SimulationPhase) {
        val regulator = controller.regulator
        val thermalBody = thermalWire.thermalBody

        if (regulator.settings != settings) {
            regulator.settings = settings
        }

        thermalBody.energy += Quantity(
            regulator.step(controller.command, options.thermalLimit(thermalBody.temperature), dt), JOULE
        )

        controller.signalOutput.signal = regulator.state.charge * MAX_SIGNAL
        readout = createReadout()
        setChangedIf(!regulator.outputPower.approxEq(0.0))
    }

    private fun createReadout(): BatteryReadout {
        val regulator = controller.regulator

        return BatteryReadout(
            status = regulator.status,
            busPotential = regulator.bus.potential,
            busCurrent = regulator.bus.absorbedCurrent,
            batteryPotential = regulator.battery.potential,
            batteryCurrent = regulator.chargingCurrent,
            charge = regulator.state.charge,
            isCalibrated = regulator.state.isCalibrated,
            temperature = thermalWire.thermalBody.temperature
        )
    }

    @OnServerThread
    private fun recordSample(dt: Double, phase: ServerPhase) {
        val current = readout

        history.add(
            BatterySample(
                current.batteryPotential.toFloat(), current.batteryCurrent.toFloat(), current.charge.toFloat()
            )
        )
    }
}

//#endregion

//#region Block

class BatteryControllerModels(val body: PartialModel, val glow: PartialModel, val glass: PartialModel? = null)

class BatteryControllerVariant(
    val options: BatteryControllerOptions,
    val cellProvider: Supplier<CellProvider<BatteryControllerCell>>,
    val models: Supplier<BatteryControllerModels>
)

class BatteryControllerBlock(val variant: BatteryControllerVariant) :
    UprightHorizontalDirectionCellBlock<BatteryControllerCell>()
{
    override fun getCellProvider(): CellProvider<BatteryControllerCell> = variant.cellProvider.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = BatteryControllerBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        val rating = variant.options.rating

        pTooltip.add(
            Component.translatable("tooltip.$MODID.battery_controller.purpose").withStyle(ChatFormatting.GRAY)
        )

        pTooltip.add(
            Component.translatable(
                "tooltip.$MODID.battery_controller.rating",
                Quantity(rating.power, WATT).classify(),
                (rating.efficiency * 100.0).roundToInt()
            ).withStyle(ChatFormatting.GRAY)
        )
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
        if (pLevel.isClientSide) {
            return InteractionResult.SUCCESS
        }

        val entity = pLevel.getBlockEntity(pPos) as? BatteryControllerBlockEntity

        if (entity == null || !entity.hasCell) {
            return InteractionResult.FAIL
        }

        NetworkHooks.openScreen(pPlayer as ServerPlayer, entity, entity::writeScreenData)

        return InteractionResult.CONSUME
    }

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T> = BlockEntityTicker { level, _, _, blockEntity ->
        if (blockEntity is BatteryControllerBlockEntity) {
            if (level.isClientSide) {
                blockEntity.clientTick()
            }
            else {
                blockEntity.serverTick()
            }
        }
    }
}

class BatteryControllerBlockEntity(pos: BlockPos, state: BlockState) :
    GridCellBlockEntity<BatteryControllerCell>(pos, state, Eln2Batteries.BATTERY_CONTROLLER_BLOCK_ENTITY.get()),
    BulkPacketHandlerBlockEntity,
    ComponentDisplay,
    ItemPersistent,
    MenuProvider
{
    val variant get() = (blockState.block as BatteryControllerBlock).variant

    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    private var sentActivity = BatteryControllerActivity.NONE

    override fun createTerminals() {
        val categories = listOf(GridMaterialCategory.PowerGrid)

        fun terminal(x: Double, z: Double, color: MyColor) = defineCellBoxTerminalBB(
            x, 13.0, z,
            1.8, 3.0, 1.8,
            highlightColor = color,
            categories = categories
        )

        terminal(2.1, 2.1, MyColor.BLUE)
        terminal(5.1, 2.1, MyColor.RED)
        terminal(9.1, 2.1, MyColor.BLUE)
        terminal(12.1, 2.1, MyColor.RED)
    }

    override val order get() = ItemPersistentLoadOrder.AfterSim

    override fun saveToItemNbt(tag: CompoundTag) {
        if (cell.settings != cell.options.defaultSettings.sanitized(cell.options.rating)) {
            tag.put(SETTINGS, cell.settings.toNbt())
        }
    }

    override fun loadFromItemNbt(tag: CompoundTag?) {
        tag?.useSubTagIfPreset(SETTINGS) {
            cell.settings = readBatterySettings(it, cell.options.defaultSettings)
        }
    }

    @ServerOnly
    fun writeScreenData(buffer: FriendlyByteBuf) {
        buffer.writeBlockPos(blockPos)
        cell.settings.write(buffer)
        cell.readout.write(buffer)
        buffer.writeCollection(cell.history.samples) { sampleBuffer, sample -> sample.write(sampleBuffer) }
    }

    override fun createMenu(pContainerId: Int, pPlayerInventory: Inventory, pPlayer: Player) =
        BatteryControllerMenu(pContainerId, this, pPlayer as ServerPlayer)

    override fun getDisplayName(): Component = blockState.block.name

    @ServerOnly
    fun serverTick() {
        if (!hasCell) {
            return
        }

        val readout = cell.readout

        val activity = BatteryControllerActivity(
            readout.status,
            readout.charge,
            (abs(readout.batteryPower) / variant.options.rating.power).coerceAtMost(1.0)
        ).quantized()

        if (activity != sentActivity) {
            sentActivity = activity
            sendActivity()
        }
    }

    @ServerOnly
    private fun sendActivity() {
        sendBulkPacket(BatteryControllerActivity::serialize, sentActivity)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        sendActivity()

        return super.getUpdateTag()
    }

    @ClientOnly
    var activity = BatteryControllerActivity.NONE
        private set

    @ClientOnly
    var shownLoad = 0.0
        private set

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<BatteryControllerBlockEntity>? = null

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<BatteryControllerActivity>(BatteryControllerActivity::deserialize) {
            activity = it
        }
    }

    @ClientOnly
    fun clientTick() {
        shownLoad += (activity.load - shownLoad) * LOAD_SMOOTHING

        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(
            this, Eln2PowerDevices.POWER_ELECTROMAGNETIC_SOUND.get()
        ).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = if (shownLoad < SILENT_LOAD) {
                    SoundInfo.QUIET
                }
                else {
                    SoundInfo(pitch = 0.6 + 0.4 * shownLoad, volume = 0.04 + 0.2 * shownLoad)
                }
            }

            sound.registerOnAudioManager()
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        val readout = cell.readout

        builder.add(readout.status.component)
        builder.charge(readout.charge)
        builder.quantityInput(Quantity(readout.busPotential, VOLT))
        builder.quantityOutput(Quantity(readout.batteryPotential, VOLT))
        builder.quantityOutput(Quantity(abs(readout.batteryPower), WATT))
        builder.quantity(readout.temperature)

        if (cell.controller.isRemoteControlled) {
            builder.signalInput(cell.controller.signalInput.potential)
        }

        builder.signalOutput(cell.controller.signalOutput.signal)
    }

    companion object {
        private const val SETTINGS = "settings"
        private const val LOAD_SMOOTHING = 0.15
        private const val SILENT_LOAD = 0.01
    }
}

//#endregion

//#region Menu

class BatteryControllerMenu private constructor(
    containerId: Int,
    private val entity: BatteryControllerBlockEntity?,
    private val viewer: ServerPlayer?,
    private val access: ContainerLevelAccess,
    val options: BatteryControllerOptions,
    settings: BatterySettings,
    readout: BatteryReadout,
    samples: List<BatterySample>
) : AbstractContainerMenu(Eln2Batteries.BATTERY_CONTROLLER_MENU.get(), containerId) {
    var settings = settings
        private set

    var readout = readout
        private set

    val history = BatteryHistory().also { history -> samples.forEach(history::add) }

    private var sentSampleCount = entity?.cell?.history?.sampleCount ?: 0L
    private var tickCount = 0
    private var revision = 0

    @ServerOnly
    constructor(containerId: Int, entity: BatteryControllerBlockEntity, viewer: ServerPlayer) : this(
        containerId,
        entity,
        viewer,
        ContainerLevelAccess.create(entity.level!!, entity.blockPos),
        entity.variant.options,
        entity.cell.settings,
        entity.cell.readout,
        emptyList()
    )

    override fun broadcastChanges() {
        super.broadcastChanges()

        val entity = this.entity
            ?: return

        if (tickCount++ % UPDATE_INTERVAL != 0 || !entity.hasCell) {
            return
        }

        val cell = entity.cell
        val samples = cell.history.samplesAfter(sentSampleCount)

        sentSampleCount = cell.history.sampleCount

        Networking.send(
            BatteryControllerUpdateMessage(containerId, revision, cell.settings, cell.readout, samples), viewer!!
        )
    }

    @ClientOnly
    fun onUpdate(message: BatteryControllerUpdateMessage) {
        if (message.revision == revision) {
            settings = message.settings
        }

        readout = message.readout
        message.samples.forEach(history::add)
    }

    @ClientOnly
    fun changeSettings(changed: BatterySettings) {
        settings = changed.sanitized(options.rating)
        revision++
        Networking.sendToServer(BatteryControllerSettingsMessage(containerId, revision, settings))
    }

    @ServerOnly
    fun onSettings(changed: BatterySettings, revision: Int) {
        val entity = this.entity
            ?: return

        this.revision = revision

        if (entity.hasCell && !entity.isRemoved) {
            entity.cell.settings = changed
        }
    }

    override fun quickMoveStack(pPlayer: Player, pIndex: Int): ItemStack = ItemStack.EMPTY

    override fun stillValid(pPlayer: Player) = entity == null || stillValid(access, pPlayer, entity.blockState.block)

    companion object {
        private const val UPDATE_INTERVAL = 2

        @ClientOnly
        fun read(containerId: Int, inventory: Inventory, buffer: FriendlyByteBuf): BatteryControllerMenu {
            val block = inventory.player.level().getBlockState(buffer.readBlockPos()).block

            val variant = (block as? BatteryControllerBlock)?.variant
                ?: Eln2Batteries.BATTERY_CONTROLLER_VARIANT

            return BatteryControllerMenu(
                containerId,
                null,
                null,
                ContainerLevelAccess.NULL,
                variant.options,
                readBatterySettings(buffer),
                BatteryReadout.read(buffer),
                buffer.readList(BatterySample::read)
            )
        }
    }
}

class BatteryControllerUpdateMessage(
    val containerId: Int,
    val revision: Int,
    val settings: BatterySettings,
    val readout: BatteryReadout,
    val samples: List<BatterySample>
) {
    companion object {
        fun encode(message: BatteryControllerUpdateMessage, buffer: FriendlyByteBuf) {
            buffer.writeVarInt(message.containerId)
            buffer.writeVarInt(message.revision)
            message.settings.write(buffer)
            message.readout.write(buffer)
            buffer.writeCollection(message.samples) { sampleBuffer, sample -> sample.write(sampleBuffer) }
        }

        fun decode(buffer: FriendlyByteBuf) = BatteryControllerUpdateMessage(
            buffer.readVarInt(),
            buffer.readVarInt(),
            readBatterySettings(buffer),
            BatteryReadout.read(buffer),
            buffer.readList(BatterySample::read)
        )

        fun handle(message: BatteryControllerUpdateMessage, supplier: Supplier<NetworkEvent.Context>) {
            val context = supplier.get()

            context.enqueueWork {
                BatteryControllerScreen.onUpdate(message)
            }

            context.packetHandled = true
        }
    }
}

class BatteryControllerSettingsMessage(val containerId: Int, val revision: Int, val settings: BatterySettings) {
    companion object {
        fun encode(message: BatteryControllerSettingsMessage, buffer: FriendlyByteBuf) {
            buffer.writeVarInt(message.containerId)
            buffer.writeVarInt(message.revision)
            message.settings.write(buffer)
        }

        fun decode(buffer: FriendlyByteBuf) =
            BatteryControllerSettingsMessage(buffer.readVarInt(), buffer.readVarInt(), readBatterySettings(buffer))

        fun handle(message: BatteryControllerSettingsMessage, supplier: Supplier<NetworkEvent.Context>) {
            val context = supplier.get()

            context.enqueueWork {
                val player = context.sender
                    ?: return@enqueueWork

                val menu = player.containerMenu as? BatteryControllerMenu
                    ?: return@enqueueWork

                if (menu.containerId == message.containerId && menu.stillValid(player)) {
                    menu.onSettings(message.settings, message.revision)
                }
            }

            context.packetHandled = true
        }
    }
}

//#endregion

//#region Visual

class BatteryControllerBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: BatteryControllerBlockEntity,
    partialTick: Float
) : AnimatedMachineVisual<BatteryControllerBlockEntity>(ctx, blockEntity, partialTick) {
    private val models = blockEntity.variant.models.get()
    private val glow = createGlow(models.glow)
    private val glass = models.glass?.let { createEffect(it, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT) }
    private val bar = createGlow(FlwModels.BATTERY_CONTROLLER_BAR)
    private val chargingLamp = createGlow(FlwModels.BATTERY_CONTROLLER_CHARGING_LAMP)
    private val dischargingLamp = createGlow(FlwModels.BATTERY_CONTROLLER_DISCHARGING_LAMP)
    private val faultLamp = createGlow(FlwModels.BATTERY_CONTROLLER_FAULT_LAMP)
    private val effects = listOfNotNull(glow, glass, bar, chargingLamp, dischargingLamp, faultLamp)

    override val facing: Direction
        get() = blockEntity.facing

    init {
        createInstance(models.body).toMachineFrame().setChanged()
        effects.forEach { it.toMachineFrame().setChanged() }
        pose()
    }

    private fun createEffect(model: PartialModel, material: SimpleMaterial) = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, PartialModelHelper.applyMaterial(model, material))
        .createInstance()

    private fun createGlow(model: PartialModel) = createEffect(model, FlwMaterials.GLOWING)

    private fun TransformedInstance.glow(brightness: Double) {
        val level = (brightness.coerceIn(0.0, 1.0) * 255.0).toInt()

        this.color(level, level, level, 0xFF).setChanged()
    }

    override fun spannedSections(): LongSet {
        val result = LongOpenHashSet()

        BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1)).forEach {
            result.add(SectionPos.asLong(it))
        }

        return result
    }

    override fun pose() {
        val time = level.gameTime + Minecraft.getInstance().partialTick.toDouble()
        val status = blockEntity.activity.status
        val pulse = 0.75 + 0.25 * sin(time * PULSE_SPEED)

        fun lamp(isOn: Boolean) = if (isOn) pulse else LAMP_OFF

        glow.glow(if (status == BatteryRegulatorStatus.Standby) GLOW_OFF else GLOW_IDLE + GLOW_LOAD * blockEntity.shownLoad)

        bar.toMachineFrame()
            .translate(BAR_START, 0.0, 0.0)
            .scale(blockEntity.activity.charge.coerceAtLeast(MIN_BAR).toFloat(), 1.0f, 1.0f)
            .translate(-BAR_START, 0.0, 0.0)
            .glow(1.0)

        chargingLamp.glow(
            lamp(status == BatteryRegulatorStatus.Charging || status == BatteryRegulatorStatus.Floating)
        )

        dischargingLamp.glow(lamp(status == BatteryRegulatorStatus.Discharging))

        faultLamp.glow(
            lamp(
                status.isFault || status == BatteryRegulatorStatus.Empty || status == BatteryRegulatorStatus.Hot
            )
        )
    }

    override fun collectCrumblingInstances(consumer: Consumer<Instance?>) {
        super.collectCrumblingInstances(consumer)
        effects.forEach { consumer.accept(it) }
    }

    override fun _delete() {
        super._delete()
        effects.forEach { it.delete() }
    }

    companion object {
        private const val PULSE_SPEED = 0.15
        private const val LAMP_OFF = 0.22
        private const val GLOW_OFF = 0.12
        private const val GLOW_IDLE = 0.4
        private const val GLOW_LOAD = 0.6
        private const val BAR_START = 3.3 / 16.0
        private const val MIN_BAR = 0.001
    }
}

//#endregion
