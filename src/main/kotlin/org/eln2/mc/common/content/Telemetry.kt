@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visual.DynamicVisual
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.Models
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import dev.engine_room.flywheel.lib.material.SimpleMaterial
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.eln2.mc.*
import org.eln2.mc.client.ClientClock
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.*
import org.eln2.mc.common.blocks.foundation.MultipartVisualizationContext
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.battery.BatteryCell
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.fluids.foundation.IFractionalFluidHandler
import org.eln2.mc.common.parts.foundation.*
import org.eln2.mc.common.sounds.foundation.SimpleLoopingMachineSoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import java.util.Locale
import java.util.WeakHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt

const val PRECISE_INPUT_RESISTANCE = 1e9

/**
 * The signal of the source, corrected for the potential that an input with [PRECISE_INPUT_RESISTANCE] takes away.
 * */
val SignalInputObject.preciseSignal
    get() = signalResistor.potential * (1.0 + SIGNAL_SERIES_RESISTANCE / PRECISE_INPUT_RESISTANCE)

//#region Nixie Display

object NixieFormat {
    const val TUBE_COUNT = 4
    const val MINIMUM = -999.0
    const val MAXIMUM = 9999.0

    data class Symbol(val character: Char, val hasPoint: Boolean) {
        companion object {
            val BLANK = Symbol(' ', false)
        }
    }

    /**
     * Gets the number of decimals that leaves enough tubes for the largest number in the [range].
     * */
    fun countDecimals(range: InstrumentRange): Int {
        val extent = max(abs(range.low), abs(range.high))

        return when {
            extent >= 1000.0 -> 0
            extent >= 100.0 -> 1
            else -> 2
        }
    }

    fun round(value: Double, decimals: Int): Double {
        val scale = 10.0.pow(decimals)

        return round(value.coerceIn(MINIMUM, MAXIMUM) * scale) / scale + 0.0
    }

    /**
     * Gets the symbols from left to right. Drops decimals if the number is too long.
     * */
    fun format(value: Double, decimals: Int): List<Symbol> {
        val symbols = ArrayList<Symbol>()

        for (remainingDecimals in decimals downTo 0) {
            symbols.clear()

            val text = String.format(Locale.ROOT, "%.${remainingDecimals}f", round(value, remainingDecimals))

            text.forEachIndexed { index, character ->
                if (character != '.') {
                    symbols.add(Symbol(character, text.getOrNull(index + 1) == '.'))
                }
            }

            if (symbols.size <= TUBE_COUNT) {
                break
            }
        }

        return List(TUBE_COUNT - symbols.size) { Symbol.BLANK } + symbols
    }
}

class NixieDisplayCell(
    ci: CellCreateInfo,
    signalMap: MonopoleMap,
    defaultRange: InstrumentRange
) : InstrumentCell(ci, signalMap), RangedInstrument {
    @SimObject
    val electrical = SignalInputObject(this, PRECISE_INPUT_RESISTANCE)

    @CrossThreadAccess @Volatile
    override var range = defaultRange
        set(value) {
            field = value
            setChanged()
        }

    val reading: Double
        get() {
            val range = this.range


            return NixieFormat.round(
                range.getMeasurement(electrical.preciseSignal),
                NixieFormat.countDecimals(range)
            )
        }

    override val gauge: Double
        get() = reading

    override fun saveCellData() = range.toNbt()

    override fun loadCellData(tag: CompoundTag) {
        range = InstrumentRange.fromNbt(tag)
    }
}

class NixieDisplayPart(ci: PartCreateInfo, provider: RegistryObject<CellProvider<NixieDisplayCell>>) :
    RangedInstrumentPart<NixieDisplayCell>(ci, provider, Eln2Signal.NIXIE_DISPLAY_KNOBS)
{
    val signalTerminal = defineSignalTerminal(15.0, 1.0, 7.5, MyColor.BLUE)

    @ClientOnly
    val renderSymbols: List<NixieFormat.Symbol>
        get() = NixieFormat.format(
            renderGauge,
            NixieFormat.countDecimals(InstrumentRange(knobLow.rotation, knobHigh.rotation))
        )

    override fun createVisual(ctx: MultipartVisualizationContext) = NixieDisplayPartVisual(ctx, this)

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.signalInput(cell.electrical.signalResistor.potential)
        builder.translateRow("nixie_display_low", cell.range.low.toString())
        builder.translateRow("nixie_display_high", cell.range.high.toString())
    }
}

class NixieDisplayPartVisual(ctx: MultipartVisualizationContext, part: NixieDisplayPart) :
    ConnectedPartWithKnobsVisual<NixieDisplayPart>(
        ctx,
        part,
        FlwModels.NIXIE_DISPLAY_BODY,
        Eln2Signal.NIXIE_DISPLAY_CONNECTIONS
    )
{
    private val instances = ArrayList<TransformedInstance>()
    private var shownSymbols = emptyList<NixieFormat.Symbol>()

    init {
        updateSymbols()
    }

    private fun updateSymbols() {
        val symbols = part.renderSymbols

        if (symbols == shownSymbols) {
            return
        }

        shownSymbols = symbols
        deleteSymbols()

        symbols.forEachIndexed { index, symbol ->
            when (symbol.character) {
                ' ' -> { }
                '-' -> addSymbol(FlwModels.NIXIE_DISPLAY_MINUS, index)
                else -> addSymbol(FlwModels.NIXIE_DISPLAY_DIGITS[symbol.character.digitToInt()], index)
            }

            if (symbol.hasPoint) {
                addSymbol(FlwModels.NIXIE_DISPLAY_POINT, index)
            }
        }
    }

    private fun addSymbol(model: PartialModel, index: Int) {
        val instance = visualizationContext.createPartInstance(model, FlwMaterials.GLOWING)

        instance.setIdentityTransform()
            .partTransformation(visualizationContext.parent, part)
            .translate(index * TUBE_SPACING / 16.0, 0.0, 0.0)
            .setChanged()

        instances.add(instance)
    }

    private fun deleteSymbols() {
        instances.forEach { it.delete() }
        instances.clear()
    }

    override fun beginFrame(ctx: DynamicVisual.Context) {
        super.beginFrame(ctx)
        updateSymbols()
    }

    override fun _delete() {
        super._delete()
        deleteSymbols()
    }

    companion object {
        private const val TUBE_SPACING = 3.0
    }
}

@ClientOnly
private fun MultipartVisualizationContext.createPartInstance(
    model: PartialModel,
    material: SimpleMaterial? = null
): TransformedInstance {
    val appliedModel = if (material == null) {
        Models.partial(model)
    }
    else {
        PartialModelHelper.applyMaterial(model, material)
    }

    return this.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, appliedModel)
        .createInstance()
}

//#endregion

//#region Siren

class SirenCell(ci: CellCreateInfo, signalMap: MonopoleMap) : InstrumentCell(ci, signalMap) {
    @SimObject
    val electrical = SignalInputObject(this)

    @CrossThreadAccess @Volatile
    var isActive = false
        private set

    @OnServerThread
    var isSilent = false
        set(value) {
            field = value
            setChanged()
        }

    override val gauge: Double
        get() = if (isActive) {
            1.0
        }
        else {
            0.0
        }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPost(this::tickPost)
    }

    private fun tickPost(dt: Double, phase: SimulationPhase) {
        val threshold = if (isActive) {
            LOWER_THRESHOLD
        }
        else {
            UPPER_THRESHOLD
        }

        isActive = electrical.signalResistor.potential > threshold
    }

    override fun saveCellData() = CompoundTag().also {
        it.putBoolean(SILENT, isSilent)
    }

    override fun loadCellData(tag: CompoundTag) {
        isSilent = tag.getBoolean(SILENT)
    }

    companion object {
        private const val SILENT = "silent"
        private const val UPPER_THRESHOLD = 0.5 * MAX_SIGNAL
        private const val LOWER_THRESHOLD = 0.45 * MAX_SIGNAL
    }
}

class SirenPart(ci: PartCreateInfo, provider: RegistryObject<CellProvider<SirenCell>>) :
    InstrumentPart<SirenCell>(ci, provider),
    TickablePart,
    ScrewdriverInteractable
{
    val signalTerminal = defineSignalTerminal(11.5, 1.0, 7.5, MyColor.BLUE)

    @ClientOnly
    private var isSilent = false

    @ClientOnly
    private var sound: SirenSoundInstance? = null

    @ClientOnly
    val isBlaring get() = !isRemoved && renderGauge > 0.5 && !isSilent

    override fun getSyncTag() = super.getSyncTag().also {
        it.putBoolean(SILENT, hasCell && cell.isSilent)
    }

    @ClientOnly
    override fun handleSyncTag(tag: CompoundTag) {
        super.handleSyncTag(tag)
        isSilent = tag.getBoolean(SILENT)
    }

    override fun onAdded() {
        if (placement.level.isClientSide) {
            placement.multipart.addTicker(this)
        }
    }

    @ClientOnly
    override fun clientTick() {
        if (!isBlaring) {
            sound = null
        }
        else if (sound == null) {
            sound = SirenSoundInstance(this).also { it.registerOnAudioManager() }
        }
    }

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        cell.isSilent = !cell.isSilent
        setSyncDirty()

        (context.player as? ServerPlayer)?.displayClientMessage(createSoundText(cell.isSilent), true)
    }

    private fun createSoundText(isSilent: Boolean): Component = Component.translatable(
        if (isSilent) {
            "waila.eln2.siren_silent"
        }
        else {
            "waila.eln2.siren_loud"
        }
    )

    override fun createVisual(ctx: MultipartVisualizationContext) = SirenPartVisual(ctx, this)

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.signalInput(cell.electrical.signalResistor.potential)
        builder.add(createSoundText(cell.isSilent))
    }

    companion object {
        private const val SILENT = "silent"
    }
}

@ClientOnly
class SirenSoundInstance(private val part: SirenPart) :
    SimpleLoopingMachineSoundInstance<SirenPart>(Eln2Signal.SIREN_SOUND.get())
{
    init {
        soundInfo = SoundInfo(pitch = 1.0, volume = 1.0)
    }

    override fun getPosition() = part.placement.mountingPointWorld

    override fun shouldRemove() = !part.isBlaring
}

class SirenPartVisual(ctx: MultipartVisualizationContext, part: SirenPart) :
    ConnectedPartWithKnobsVisual<SirenPart>(ctx, part, FlwModels.SIREN_BODY, Eln2Signal.SIREN_CONNECTIONS)
{
    private val reflector = ctx.createPartInstance(FlwModels.SIREN_REFLECTOR)
    private val lamp = ctx.createPartInstance(FlwModels.SIREN_LAMP, FlwMaterials.GLOWING)
    private val beam = ctx.createPartInstance(FlwModels.SIREN_BEAM, FlwMaterials.LIGHT_BEAM)

    private var wasActive: Boolean? = null

    init {
        pose()
    }

    private fun pose() {
        val isActive = part.renderGauge > 0.5

        if (!isActive && wasActive == false) {
            return
        }

        wasActive = isActive

        val angle = if (isActive) {
            2.0 * PI * (ClientClock.milliseconds % PERIOD) / PERIOD
        }
        else {
            0.0
        }

        reflector.poseRotated(angle).setChanged()

        if (isActive) {
            lamp.poseRotated(angle).setChanged()
            beam.poseRotated(angle).setChanged()
        }
        else {
            lamp.setZeroTransform().setChanged()
            beam.setZeroTransform().setChanged()
        }
    }

    private fun TransformedInstance.poseRotated(angle: Double) = this.setIdentityTransform()
        .partTransformation(visualizationContext.parent, part)
        .translate(0.5, 0.0, 0.5)
        .rotateY(angle.toFloat())
        .translate(-0.5, 0.0, -0.5)

    override fun beginFrame(ctx: DynamicVisual.Context) {
        super.beginFrame(ctx)
        pose()
    }

    override fun updateLight(partialTick: Float) {
        super.updateLight(partialTick)
        visualizationContext.parent.relightInstances(reflector)
    }

    override fun _delete() {
        super._delete()
        reflector.delete()
        lamp.delete()
        beam.delete()
    }

    companion object {
        private const val PERIOD = 1200L
    }
}

//#endregion

//#region Level Sensor

object LevelMeasurement {
    /**
     * Gets how full the storage at the [position] is, from 0 to 1, or null if nothing is stored there.
     * */
    fun measure(level: ServerLevel, position: BlockPos, side: Direction): Double? {
        val blockEntity = level.getBlockEntity(position)
            ?: return null

        return findCapability(blockEntity, ForgeCapabilities.FLUID_HANDLER, side)?.let { getFluidLevel(it) }
            ?: findCapability(blockEntity, ForgeCapabilities.ITEM_HANDLER, side)?.let { getItemLevel(it) }
            ?: getCharge(level, blockEntity)
    }

    private fun <T : Any> findCapability(blockEntity: BlockEntity, capability: Capability<T>, side: Direction): T? =
        blockEntity.getCapability(capability, side).resolve().orElse(null)
            ?: blockEntity.getCapability(capability, null).resolve().orElse(null)

    /**
     * Gets the level of the fullest tank, because some machines hold liquids and gases in separate ones.
     * */
    private fun getFluidLevel(handler: IFluidHandler): Double? {
        if (handler is IFractionalFluidHandler && handler.sharesCapacityBetweenTanks) {
            val amount = handler.storedAmount
            val freeSpace = handler.getFractionalTankCapacity(0) - handler.getFractionalFluidInTank(0).amount
            val capacity = amount + freeSpace

            return if (capacity > 0.0) {
                amount / capacity
            }
            else {
                null
            }
        }

        return (0 until handler.tanks)
            .filter { handler.getTankCapacity(it) > 0 }
            .maxOfOrNull { handler.getFluidInTank(it).amount.toDouble() / handler.getTankCapacity(it) }
    }

    private fun getItemLevel(handler: IItemHandler): Double? {
        if (handler.slots == 0) {
            return null
        }

        val filledSlots = (0 until handler.slots).sumOf {
            val stack = handler.getStackInSlot(it)

            if (stack.isEmpty) {
                0.0
            }
            else {
                stack.count.toDouble() / min(handler.getSlotLimit(it), stack.maxStackSize)
            }
        }

        return filledSlots / handler.slots
    }

    private fun getCharge(level: ServerLevel, blockEntity: BlockEntity) =
        listOfNotNull(blockEntity, findMultiblockRepresentative(level, blockEntity))
            .filterIsInstance<CellContainer>()
            .flatMap { it.getCells() }
            .filterIsInstance<BatteryCell>()
            .firstOrNull()
            ?.simulation
            ?.charge
}

class LevelSensorCell(
    ci: CellCreateInfo,
    signalMap: MonopoleMap,
    defaultRange: InstrumentRange
) : RangedInstrumentCell(ci, signalMap, defaultRange) {
    /**
     * The level in percent.
     * */
    @CrossThreadAccess @Volatile
    override var measurement = 0.0
        private set

    @OnServerThread
    var hasTarget = false
        private set

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addSubscriber(SubscriberOptions(INTERVAL, ServerPhase.End), this::measure)
    }

    @OnServerThread
    private fun measure(dt: Double, phase: ServerPhase) {
        val level = (container as? BlockEntity)?.level as? ServerLevel
            ?: return

        val directions = listOf(
            locator.requireLocator(Locators.SUBSTRATE_FACE).opposite,
            locator.transformPartWorld(Base6Direction3d.Front)
        )

        val position = locator.requireLocator(Locators.BLOCK)

        if (directions.any { !level.isLoaded(position.relative(it)) }) {
            return
        }

        val fraction = directions.firstNotNullOfOrNull {
            LevelMeasurement.measure(level, position.relative(it), it.opposite)
        }

        hasTarget = fraction != null

        val newMeasurement = 100.0 * (fraction ?: 0.0)

        if (!newMeasurement.approxEq(measurement)) {
            measurement = newMeasurement
            setChanged()
        }
    }

    override fun saveCellData() = super.saveCellData().also {
        it.putDouble(LEVEL, measurement)
    }

    override fun loadCellData(tag: CompoundTag) {
        super.loadCellData(tag)
        measurement = tag.getDouble(LEVEL)
    }

    companion object {
        private const val INTERVAL = 4
        private const val LEVEL = "level"
    }
}

class LevelSensorPart(ci: PartCreateInfo, provider: RegistryObject<CellProvider<LevelSensorCell>>) :
    RangedInstrumentPart<LevelSensorCell>(ci, provider, Eln2Signal.LEVEL_SENSOR_KNOBS)
{
    val signalTerminal = defineSignalTerminal(11.75, 1.0, 7.5, MyColor.GREEN)

    override fun createVisual(ctx: MultipartVisualizationContext) =
        InstrumentPartVisual(ctx, this, Eln2Signal.LEVEL_SENSOR_MODELS)

    override fun submitDisplay(builder: ComponentDisplayList) {
        if (cell.hasTarget) {
            builder.translatePercent("level_sensor_level", cell.measurement / 100.0)
        }
        else {
            builder.add(Component.translatable("waila.eln2.level_sensor_no_target"))
        }

        builder.signalOutput(cell.signal)
        builder.translatePercent("level_sensor_low", cell.range.low / 100.0)
        builder.translatePercent("level_sensor_high", cell.range.high / 100.0)
    }
}

//#endregion

//#region Signal Radio

/**
 * Holds what the transmitters sent recently. Transmissions that are not repeated disappear after a few ticks.
 * */
object SignalRadio {
    const val LOWEST_CHANNEL = 1
    const val HIGHEST_CHANNEL = 999
    const val RANGE = 512.0
    const val INTERVAL = 2
    private const val LIFETIME = 10L

    private class Transmission(val position: BlockPos, val signal: Double, val gameTime: Long)

    private val channelsByLevel = WeakHashMap<ServerLevel, HashMap<Int, HashMap<Locator, Transmission>>>()

    @OnServerThread
    fun transmit(level: ServerLevel, channel: Int, locator: Locator, signal: Double) {
        channelsByLevel
            .computeIfAbsent(level) { HashMap() }
            .computeIfAbsent(channel) { HashMap() }[locator] =
            Transmission(locator.requireLocator(Locators.BLOCK), signal, level.gameTime)
    }

    /**
     * Gets the highest signal on the [channel] in range of the [position], or null if nobody transmits there.
     * */
    @OnServerThread
    fun receive(level: ServerLevel, channel: Int, position: BlockPos): Double? {
        val transmissions = channelsByLevel[level]?.get(channel)
            ?: return null

        transmissions.values.removeIf { abs(level.gameTime - it.gameTime) > LIFETIME }

        return transmissions.values
            .filter { it.position.distSqr(position) <= RANGE * RANGE }
            .maxOfOrNull { it.signal }
    }
}

interface RadioStation {
    var channel: Int
}

class RadioTransmitterCell(ci: CellCreateInfo, signalMap: MonopoleMap) : InstrumentCell(ci, signalMap), RadioStation {
    @SimObject
    val electrical = SignalInputObject(this, PRECISE_INPUT_RESISTANCE)

    @OnServerThread
    override var channel = SignalRadio.LOWEST_CHANNEL
        set(value) {
            field = value
            setChanged()
        }

    @CrossThreadAccess @Volatile
    var signal = 0.0
        private set

    override val gauge: Double
        get() = signal / MAX_SIGNAL

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPost(this::tickPost)
    }

    private fun tickPost(dt: Double, phase: SimulationPhase) {
        signal = electrical.preciseSignal
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addSubscriber(SubscriberOptions(SignalRadio.INTERVAL, ServerPhase.End), this::transmit)
    }

    @OnServerThread
    private fun transmit(dt: Double, phase: ServerPhase) {
        SignalRadio.transmit(graph.level, channel, locator, signal)
    }

    override fun saveCellData() = CompoundTag().also {
        it.putInt(CHANNEL, channel)
    }

    override fun loadCellData(tag: CompoundTag) {
        channel = tag.getInt(CHANNEL)
    }

    companion object {
        private const val CHANNEL = "channel"
    }
}

class RadioReceiverCell(ci: CellCreateInfo, signalMap: MonopoleMap) : SignalOutputCell(ci, signalMap), RadioStation {
    @OnServerThread
    override var channel = SignalRadio.LOWEST_CHANNEL
        set(value) {
            field = value
            setChanged()
        }

    @OnServerThread
    var isReceiving = false
        private set

    @CrossThreadAccess @Volatile
    override var signal = 0.0
        private set

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addSubscriber(SubscriberOptions(SignalRadio.INTERVAL, ServerPhase.End), this::receive)
    }

    @OnServerThread
    private fun receive(dt: Double, phase: ServerPhase) {
        val received = SignalRadio.receive(graph.level, channel, locator.requireLocator(Locators.BLOCK))

        isReceiving = received != null

        val newSignal = received ?: 0.0

        if (!newSignal.approxEq(signal)) {
            signal = newSignal
            setChanged()
        }
    }

    override fun saveCellData() = CompoundTag().also {
        it.putInt(CHANNEL, channel)
        it.putDouble(SIGNAL, signal)
    }

    override fun loadCellData(tag: CompoundTag) {
        channel = tag.getInt(CHANNEL)
        signal = tag.getDouble(SIGNAL)
    }

    companion object {
        private const val CHANNEL = "channel"
        private const val SIGNAL = "signal"
    }
}

data class RadioModels(val instrument: InstrumentModels, val knob: PartialModel)

abstract class RadioPart<C>(
    ci: PartCreateInfo,
    provider: RegistryObject<CellProvider<C>>,
    private val models: RadioModels
) : AdjustableInstrumentPart<C>(ci, provider) where C : InstrumentCell, C : RadioStation {
    val channelKnob = addInstrumentKnob(
        models.knob,
        "knob_channel",
        KNOB_X, KNOB_Y, KNOB_Z,
        SignalRadio.LOWEST_CHANNEL.toDouble(), SignalRadio.HIGHEST_CHANNEL.toDouble(),
        "radio_channel_knob"
    )

    override fun onCellAcquired() {
        knobMap.loadChanges {
            channelKnob.rotation = cell.channel.toDouble()
        }
    }

    override fun onKnobMapChanged() {
        if (placement.level.isClientSide) {
            return
        }

        if (hasCell) {
            cell.channel = channelKnob.rotation.roundToInt()
        }

        sendBulkPacket(KnobMap.SyncPacket::serialize, knobMap.getSyncPacket())
    }

    override fun createVisual(ctx: MultipartVisualizationContext) =
        InstrumentPartVisual(ctx, this, models.instrument)

    companion object {
        private const val KNOB_X = 5.1
        private const val KNOB_Y = 3.5
        private const val KNOB_Z = 9.6
    }
}

class RadioTransmitterPart(ci: PartCreateInfo, provider: RegistryObject<CellProvider<RadioTransmitterCell>>) :
    RadioPart<RadioTransmitterCell>(ci, provider, Eln2Signal.RADIO_TRANSMITTER_MODELS)
{
    val signalTerminal = defineSignalTerminal(11.75, 1.0, 7.5, MyColor.BLUE)

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.translateRow("radio_channel", cell.channel.toString())
        builder.signalInput(cell.signal)
    }
}

class RadioReceiverPart(ci: PartCreateInfo, provider: RegistryObject<CellProvider<RadioReceiverCell>>) :
    RadioPart<RadioReceiverCell>(ci, provider, Eln2Signal.RADIO_RECEIVER_MODELS)
{
    val signalTerminal = defineSignalTerminal(11.75, 1.0, 7.5, MyColor.GREEN)

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.translateRow("radio_channel", cell.channel.toString())

        if (!cell.isReceiving) {
            builder.add(Component.translatable("waila.eln2.radio_no_transmitter"))
        }

        builder.signalOutput(cell.signal)
    }
}

//#endregion
