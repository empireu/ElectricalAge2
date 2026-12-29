package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visual.DynamicVisual
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.Models
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual
import net.minecraft.client.Minecraft
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.context.UseOnContext
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.*
import org.eln2.mc.common.UnitPreferences
import org.eln2.mc.common.blocks.foundation.MultipartVisualizationContext
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.events.AtomicUpdate
import org.eln2.mc.common.events.runPre
import org.eln2.mc.common.parts.foundation.*
import org.eln2.mc.extensions.getQuantity
import org.eln2.mc.extensions.putQuantity
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round

data class CircuitBreakerOptions(
    val closedResistance: Quantity<Resistance>,
    val openResistance: Quantity<Resistance>,
    val thermalDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters,
    val breakdownTemperature: Quantity<Temperature>,
    val breakdownPotential: Quantity<Potential>,
    val minTripCurrent: Quantity<Current>,
    val maxTripCurrent: Quantity<Current>,
    val defaultTripCurrent: Quantity<Current>,
    val delay: Quantity<Time>,
    val shortestDelay: Quantity<Time>
) {
    fun tripRate(current: Double, tripCurrent: Double): Double {
        val ratio = current / tripCurrent

        return min((ratio * ratio - 1.0) / !delay, 1.0 / !shortestDelay)
    }
}

enum class CircuitBreakerState(val translationKey: String) {
    Off("off"),
    On("on"),
    Tripped("tripped")
}

interface CircuitBreakerEventConsumer {
    @CrossThreadAccess
    fun onBreakerStateChanged()
}

class CircuitBreakerCell(
    ci: CellCreateInfo,
    override val electricalMap: PoleMap,
    val options: CircuitBreakerOptions
) : Cell(ci), SidedElectricalMapped<CircuitBreakerCell> {
    override val electricalSize: ElectricalSize
        get() = ElectricalSize.Standard

    @SimObject
    val electrical = PolarResistorObject(this, electricalMap).also {
        it.component.resistance = !options.openResistance
    }

    @SimObject
    val thermal = ThermalWireObject(this, options.thermalDefinition(), options.leakage)

    @Behavior
    val thermalBreakdown = ThermalBreakdownBehavior.create(options.breakdownTemperature, this) {
        thermal.thermalBody.temperature
    }

    @Behavior
    val dielectricBreakdown = DielectricBreakdownBehavior.create(this).also {
        it.addPort(electrical.component, !options.breakdownPotential, !options.breakdownPotential)
    }

    @CrossThreadAccess
    var state = CircuitBreakerState.Off
        private set

    @CrossThreadAccess
    var tripCurrent = options.defaultTripCurrent
        private set

    private var plunger = 0.0
    private val stateUpdate = AtomicUpdate<CircuitBreakerState>()
    private var eventConsumer: CircuitBreakerEventConsumer? = null

    fun bind(consumer: CircuitBreakerEventConsumer) {
        require(eventConsumer == null)
        eventConsumer = consumer
    }

    fun unbind() {
        eventConsumer = null
    }

    fun requestState(newState: CircuitBreakerState) {
        stateUpdate.setLatest(newState)
    }

    fun changeTripCurrent(value: Quantity<Current>) {
        tripCurrent = Quantity((!value).coerceIn(!options.minTripCurrent, !options.maxTripCurrent))
        setChanged()
    }

    override fun thermalObjectPredicate(remote: ThermalObject<*>) = false

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::tickPre)
        subscribers.addPost(this::tickPost)
    }

    private fun tickPre(dt: Double, phase: SimulationPhase) {
        stateUpdate.consume {
            changeState(it)
        }
    }

    private fun tickPost(dt: Double, phase: SimulationPhase) {
        thermal.thermalBody.energy += Quantity(electrical.component.power * dt, JOULE)

        val current = if (state == CircuitBreakerState.On) {
            abs(electrical.component.current)
        }
        else {
            0.0
        }

        plunger = max(0.0, plunger + options.tripRate(current, !tripCurrent) * dt)

        if (plunger >= 1.0) {
            changeState(CircuitBreakerState.Tripped)
        }
    }

    private fun changeState(newState: CircuitBreakerState) {
        if (state == newState) {
            return
        }

        state = newState
        plunger = 0.0
        updateResistance()
        setChanged()
        eventConsumer?.onBreakerStateChanged()
    }

    private fun updateResistance() {
        val resistance = if (state == CircuitBreakerState.On) {
            options.closedResistance
        }
        else {
            options.openResistance
        }

        electrical.component.updateResistance(!resistance)
    }

    override fun saveCellData() = CompoundTag().also {
        it.putInt(STATE, state.ordinal)
        it.putQuantity(TRIP_CURRENT, tripCurrent)
    }

    override fun loadCellData(tag: CompoundTag) {
        state = CircuitBreakerState.entries[tag.getInt(STATE)]
        changeTripCurrent(tag.getQuantity(TRIP_CURRENT))
        updateResistance()
    }

    companion object {
        private const val STATE = "state"
        private const val TRIP_CURRENT = "tripCurrent"
    }
}

class CircuitBreakerPart(ci: PartCreateInfo) :
    CellPart<CircuitBreakerCell>(ci, Eln2BasicComponents.CIRCUIT_BREAKER_CELL.get()),
    ComponentDisplay,
    CircuitBreakerEventConsumer,
    ScrewdriverScrollable,
    ScrewdriverInteractable
{
    @ClientOnly
    var renderState = CircuitBreakerState.Off
        private set

    override fun onCellAcquired() {
        cell.bind(this)
    }

    override fun onCellReleased() {
        cell.unbind()
    }

    @CrossThreadAccess
    override fun onBreakerStateChanged() {
        runPre {
            setSyncDirty()
        }
    }

    override fun onUsedBy(context: PartUseInfo): InteractionResult {
        if (context.hand != InteractionHand.MAIN_HAND || !context.player.mainHandItem.isEmpty) {
            return InteractionResult.PASS
        }

        if (placement.level.isClientSide) {
            return InteractionResult.SUCCESS
        }

        cell.requestState(
            if (cell.state == CircuitBreakerState.On) {
                CircuitBreakerState.Off
            }
            else {
                CircuitBreakerState.On
            }
        )

        return InteractionResult.SUCCESS
    }

    @ServerOnly
    override fun scrollScrewdriver(player: ServerPlayer, delta: Double): Boolean {
        val previous = cell.tripCurrent
        val step = round(log10(!previous) * STEPS_PER_DECADE) + delta

        cell.changeTripCurrent(Quantity(10.0.pow(step / STEPS_PER_DECADE)))

        return !(!cell.tripCurrent).approxEq(!previous)
    }

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        val player = context.player
            ?: return

        if (configValue.isPresent) {
            cell.changeTripCurrent(UnitPreferences.interpret(player, configValue.unwrap()))
        }

        player.sendSystemMessage(
            Component.translatable("waila.eln2.trip_current")
                .append(": ")
                .append(UnitPreferences.classify(player, cell.tripCurrent))
        )
    }

    @ServerOnly
    override fun getSyncTag() = CompoundTag().also {
        it.putInt(STATE, cell.state.ordinal)
    }

    @ClientOnly
    override fun handleSyncTag(tag: CompoundTag) {
        val previous = renderState

        renderState = CircuitBreakerState.entries[tag.getInt(STATE)]

        if (renderState != previous) {
            val (x, y, z) = placement.mountingPointWorld

            placement.level.playSound(
                Minecraft.getInstance().player,
                x, y, z,
                Eln2BasicComponents.SWITCH_SOUND.get(),
                SoundSource.BLOCKS,
                1.3f,
                0.7f
            )
        }
    }

    override fun createVisual(ctx: MultipartVisualizationContext) = CircuitBreakerPartVisual(ctx, this)

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(Component.translatable("waila.$MODID.circuit_breaker.${cell.state.translationKey}"))
        builder.translateQuantityRow("trip_current", cell.tripCurrent)
        builder.quantity(cell.electrical.component.readouts.current)
        builder.quantity(cell.electrical.component.readouts.potential)
        builder.quantity(cell.thermal.thermalBody.temperature)
    }

    companion object {
        private const val STATE = "state"
        private const val STEPS_PER_DECADE = 10.0
    }
}

class CircuitBreakerPartVisual(ctx: MultipartVisualizationContext, part: CircuitBreakerPart) :
    AbstractPartVisual<CircuitBreakerPart>(ctx, part),
    SimpleDynamicVisual
{
    private val body = createInstance(FlwModels.CIRCUIT_BREAKER_BODY).also {
        it.partTransformation(visualizationContext.parent, part)
    }

    private val lever = createInstance(FlwModels.CIRCUIT_BREAKER_LEVER)
    private val flag = createInstance(FlwModels.CIRCUIT_BREAKER_FLAG)
    private val leverSmoother = FramerateIndependentSmoother1d(0.05)

    init {
        update()
    }

    private fun createInstance(model: PartialModel): TransformedInstance = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, Models.partial(model))
        .createInstance()

    private fun update() {
        val target = when (part.renderState) {
            CircuitBreakerState.Off -> LEVER_ANGLE
            CircuitBreakerState.On -> -LEVER_ANGLE
            CircuitBreakerState.Tripped -> 0.0
        }

        val flagHeight = if (part.renderState == CircuitBreakerState.Tripped) {
            0.0
        }
        else {
            -FLAG_TRAVEL
        }

        leverSmoother.update(target)

        lever.setIdentityTransform()
            .partTransformation(visualizationContext.parent, part)
            .translate(0.5, LEVER_HEIGHT, 0.5)
            .rotateX(leverSmoother.value.toFloat())
            .translate(-0.5, -LEVER_HEIGHT, -0.5)
            .setChanged()

        flag.setIdentityTransform()
            .partTransformation(visualizationContext.parent, part)
            .translate(0.0, flagHeight, 0.0)
            .setChanged()
    }

    override fun beginFrame(ctx: DynamicVisual.Context) {
        update()
    }

    override fun updateLight(partialTick: Float) {
        visualizationContext.parent.relightInstances(body, lever, flag)
    }

    override fun _delete() {
        body.delete()
        lever.delete()
        flag.delete()
    }

    companion object {
        private const val LEVER_ANGLE = Math.PI / 6.0
        private const val LEVER_HEIGHT = 6.2 / 16.0
        private const val FLAG_TRAVEL = 0.8 / 16.0
    }
}
