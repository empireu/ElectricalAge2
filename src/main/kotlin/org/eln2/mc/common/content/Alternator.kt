@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.context.UseOnContext
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.Pole
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.Inductor
import org.ageseries.libage.sim.electrical.LinearDiode
import org.ageseries.libage.sim.electrical.PotentialSource
import org.ageseries.libage.sim.electrical.Resistor
import org.ageseries.libage.sim.kinetic.KineticExtension
import org.ageseries.libage.sim.kinetic.KineticMono
import org.ageseries.libage.sim.kinetic.KineticNodeSet
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.common.blocks.foundation.MultipartVisualizationContext
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.parts.foundation.PartCreateInfo
import org.eln2.mc.common.sounds.foundation.SimpleLoopingPartSoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.getQuantity
import org.eln2.mc.extensions.loadNbt
import org.eln2.mc.extensions.putQuantity
import org.eln2.mc.extensions.saveNbt
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.Base6Direction3dMask
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max

data class AlternatorOptions(
    val node: FrictionNodeDescription,
    val regulatedAngularVelocity: Quantity<AngularVelocity>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val armatureResistance: Quantity<Resistance>,
    val armatureInductance: Quantity<Inductance>,
    val rectifierResistance: Quantity<Resistance>,
    val fieldTimeConstant: Quantity<Time>,
    val maxCurrent: Quantity<Current>,
    val defaultPotential: Quantity<Potential>,
    val maxPotential: Quantity<Potential>,
    val breakdownPotential: Quantity<Potential>,
    val breakdownTemperature: Quantity<Temperature>,
    val thermalDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters
) {
    val nominalPower = Quantity<Power>(!maxCurrent * !defaultPotential)
}

class AlternatorKineticObject(cell: AlternatorCell) : KineticObject<AlternatorCell>(cell), PersistentObject {
    val node = KineticMono()

    init {
        cell.options.node.applyTo(node)
    }

    override fun addNodes(builder: KineticNodeSet) {
        builder.add(node)
    }

    override fun offerExtension(remote: KineticObject<*>): KineticExtension = node.extension

    override fun saveObjectNbt() = node.saveNbt()

    override fun loadObjectNbt(tag: CompoundTag) = node.loadNbt(tag)
}

class AlternatorElectricalObject(cell: AlternatorCell) : ElectricalObject<AlternatorCell>(cell) {
    val source = PotentialSource().also { it.potential = 0.0 }
    val armatureResistor = Resistor().also { it.resistance = !cell.options.armatureResistance }
    val armatureInductor = Inductor().also { it.inductance = !cell.options.armatureInductance }
    val signalResistor = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }

    val rectifier = LinearDiode().also {
        it.forwardResistance = !cell.options.rectifierResistance
        it.reverseResistance = RECTIFIER_REVERSE_RESISTANCE
    }

    var isRemoteControlled = false
        private set

    val current get() = rectifier.current

    val command: Double
        get() = if (isRemoteControlled) {
            (signalResistor.potential / MAX_SIGNAL).coerceIn(0.0, 1.0)
        }
        else {
            1.0
        }

    override fun offerPolar(remote: ElectricalObject<*>) =
        when (cell.electricalMap.evaluateOrNull(cell, remote.cell)) {
            Pole.Positive -> rectifier.negative
            Pole.Negative -> armatureResistor.negative
            null -> signalResistor.positive
        }

    override fun addComponents(circuit: ElectricalComponentSet) {
        circuit.add(source)
        circuit.add(armatureResistor)
        circuit.add(armatureInductor)
        circuit.add(rectifier)
        circuit.add(signalResistor)
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)
        map.join(armatureResistor.positive, armatureInductor.negative)
        map.join(armatureInductor.positive, source.negative)
        map.join(source.positive, rectifier.positive)
        map.ground(signalResistor.negative)

        isRemoteControlled = connections.any { cell.signalMap.evaluates(cell, it.cell) }
    }

    companion object {
        private const val RECTIFIER_REVERSE_RESISTANCE = 1e6
    }
}

class AlternatorCell(
    ci: CellCreateInfo,
    override val kineticMap: MonopoleMap,
    val electricalMap: PoleMap,
    val signalMap: MonopoleMap,
    val options: AlternatorOptions
) : Cell(ci), SidedKineticMonoMapped<AlternatorCell>, SidedElectrical<AlternatorCell> {
    enum class Status(val translationKey: String) {
        Generating("generating"),
        NoLoad("no_load"),
        Overloaded("overloaded"),
        TooSlow("too_slow"),
        SwitchedOff("switched_off");
    }

    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    @SimObject
    val kinetic = AlternatorKineticObject(this)

    @SimObject
    val electrical = AlternatorElectricalObject(this)

    @SimObject
    val thermal = ThermalWireObject(this, options.thermalDefinition(), options.leakage)

    @Behavior
    val thermalBreakdown = ThermalBreakdownBehavior.create(options.breakdownTemperature, this) {
        thermal.thermalBody.temperature
    }

    @Behavior
    val kineticBreakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @Behavior
    val dielectricBreakdown = DielectricBreakdownBehavior.create(this).also {
        it.addPort(electrical.rectifier, !options.breakdownPotential, !options.breakdownPotential)
    }

    var setpoint = options.defaultPotential
        private set

    var fieldFlux = 0.0
        private set

    var currentLimit = 1.0
        private set

    var outputPotential = Quantity<Potential>(0.0)
        private set

    var outputPower = Quantity<Power>(0.0)
        private set

    val flux get() = fieldFlux * currentLimit

    val status: Status
        get() = when {
            electrical.command.approxEq(0.0, COMMAND_EPSILON) -> Status.SwitchedOff
            abs(kinetic.node.angularVelocity) < !options.regulatedAngularVelocity -> Status.TooSlow
            currentLimit < OVERLOAD_THRESHOLD -> Status.Overloaded
            electrical.current < LOAD_THRESHOLD -> Status.NoLoad
            else -> Status.Generating
        }

    @Replicator
    fun kineticReplicator(target: InternalKineticStateConsumer) = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(kinetic.node),
        target,
        this,
        kinetic.node::simulation
    )

    @Replicator
    fun powerReplicator(target: PowerLoadConsumer) = AlternatorPowerReplicator(this, target)

    override fun thermalObjectPredicate(remote: ThermalObject<*>) = false

    override fun getElectricalSizeOnSide(side: Base6Direction3d, targetCell: Cell) = when {
        signalMap.evaluates(this, targetCell) -> ElectricalSize.Signal
        electricalMap.evaluateOrNull(this, targetCell) != null -> ElectricalSize.Standard
        else -> null
    }

    fun changeSetpoint(value: Quantity<Potential>) {
        setpoint = Quantity((!value).coerceIn(0.0, !options.maxPotential))
        setChanged()
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::tickPre)
        subscribers.addPost(this::tickPost)
    }

    private fun tickPre(dt: Double, phase: SimulationPhase) {
        val speed = abs(kinetic.node.angularVelocity)
        val targetFlux = !setpoint * electrical.command / max(speed, !options.regulatedAngularVelocity)

        fieldFlux += (targetFlux - fieldFlux) * (1.0 - exp(-dt / !options.fieldTimeConstant))
        electrical.source.potential = flux * speed
    }

    private fun tickPost(dt: Double, phase: SimulationPhase) {
        val current = electrical.current
        val generatedCurrent = max(current, 0.0)
        val direction = (kinetic.node.angularVelocity / REVERSAL_ANGULAR_VELOCITY).coerceIn(-1.0, 1.0)
        val droop = generatedCurrent * (!options.armatureResistance + !options.rectifierResistance)

        kinetic.node.externalTorque = -direction * flux * generatedCurrent
        outputPotential = Quantity(electrical.source.potential - droop)
        outputPower = Quantity(!outputPotential * generatedCurrent)

        currentLimit = (currentLimit * exp(LIMITER_RATE * (1.0 - generatedCurrent / !options.maxCurrent) * dt))
            .coerceIn(MIN_CURRENT_LIMIT, 1.0)

        val electricalLoss = (electrical.armatureResistor.power + electrical.rectifier.power) * dt

        thermal.thermalBody.energy += Quantity(electricalLoss + kinetic.node.deltaHeatFromFriction, JOULE)

        if (!kinetic.node.angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }

    override fun saveCellData() = CompoundTag().also {
        it.putQuantity(SETPOINT, setpoint)
        it.putDouble(FIELD_FLUX, fieldFlux)
        it.putDouble(CURRENT_LIMIT, currentLimit)
    }

    override fun loadCellData(tag: CompoundTag) {
        setpoint = tag.getQuantity(SETPOINT)
        fieldFlux = tag.getDouble(FIELD_FLUX)
        currentLimit = tag.getDouble(CURRENT_LIMIT)
    }

    companion object {
        private const val SETPOINT = "setpoint"
        private const val FIELD_FLUX = "fieldFlux"
        private const val CURRENT_LIMIT = "currentLimit"
        private const val REVERSAL_ANGULAR_VELOCITY = 0.5
        private const val LIMITER_RATE = 3.0
        private const val MIN_CURRENT_LIMIT = 0.01
        private const val OVERLOAD_THRESHOLD = 0.98
        private const val LOAD_THRESHOLD = 0.1
        private const val COMMAND_EPSILON = 0.01
    }
}

class AlternatorPowerReplicator(val cell: AlternatorCell, val consumer: PowerLoadConsumer) : ReplicatorBehavior {
    private var replicatedPower = 0.0

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addSubscriber(SubscriberOptions(INTERVAL, SimulationPhase.Post), this::scan)
    }

    private fun scan(dt: Double, phase: SimulationPhase) {
        val power = !cell.outputPower

        if (!power.approxEq(replicatedPower, TOLERANCE)) {
            replicatedPower = power
            consumer.onPowerLoadChange(power)
        }
    }

    companion object {
        private const val INTERVAL = 5
        private const val TOLERANCE = 100.0
    }
}

class AlternatorPart(
    ci: PartCreateInfo,
    provider: RegistryObject<CellProvider<AlternatorCell>>,
    pipelikeMask: Base6Direction3dMask
) : RotorPart<AlternatorCell>(ci, provider.get(), pipelikeMask),
    PowerLoadConsumer,
    ScrewdriverScrollable,
    ScrewdriverInteractable
{
    override val rotorState: RotatingKineticState
        get() = RotatingKineticState.accessor(cell.kinetic.node).get()

    @ClientOnly
    private var renderPower = 0.0

    @ClientOnly
    private val powerSmoother = FramerateIndependentSmoother1d(0.25)

    @ClientOnly
    private var hum: SimpleLoopingPartSoundInstance<AlternatorPart>? = null

    override fun createVisual(ctx: MultipartVisualizationContext) =
        RotorPartVisual(ctx, this, FlwModels.ALTERNATOR_BODY, FlwModels.ALTERNATOR_ROTOR)

    @ClientOnly
    override fun clientTick() {
        super.clientTick()

        if (hum != null) {
            return
        }

        hum = SimpleLoopingPartSoundInstance(this, Eln2Kinetic.MOTOR_ELECTROMAGNETIC_SOUND.get()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                powerSmoother.update(renderPower)
                sound.soundInfo = SoundInfo.electromagnetic(
                    powerSmoother.value,
                    !Eln2Kinetic.ALTERNATOR_OPTIONS.nominalPower
                )
            }

            sound.registerOnAudioManager()
        }
    }

    @ClientOnly
    override fun setupPacketsOnClient(builder: ClientSidePacketHandlerBuilder) {
        super.setupPacketsOnClient(builder)

        builder.withHandler<PowerPacket>(PowerPacket::deserialize) {
            renderPower = it.power
        }
    }

    @ServerOnly
    override fun onPowerLoadChange(power: Double) {
        sendBulkPacket(PowerPacket::serialize, PowerPacket(power))
    }

    @ServerOnly
    override fun onSyncSuggested() {
        super.onSyncSuggested()

        if (hasCell) {
            onPowerLoadChange(!cell.outputPower)
        }
    }

    @ServerOnly
    override fun scrollScrewdriver(player: ServerPlayer, delta: Double): Boolean {
        val previous = cell.setpoint

        cell.changeSetpoint(Quantity(!previous + delta * SETPOINT_STEP))

        return cell.setpoint != previous
    }

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        if (configValue.isPresent) {
            cell.changeSetpoint(Quantity(configValue.unwrap()))
        }

        context.player?.sendSystemMessage(
            Component.translatable("waila.eln2.alternator_setpoint").append(": ").append(cell.setpoint.classify())
        )
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(
            Component.translatable("waila.eln2.alternator_status")
                .append(": ")
                .append(Component.translatable("waila.eln2.alternator_status.${cell.status.translationKey}"))
        )

        builder.translateQuantityRow("alternator_setpoint", cell.setpoint)
        builder.quantity(cell.outputPotential)
        builder.quantity(Quantity<Current>(cell.electrical.current))
        builder.quantityOutput(cell.outputPower)
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        builder.quantity(cell.thermal.thermalBody.temperature)
    }

    private data class PowerPacket(val power: Double) {
        companion object {
            fun serialize(packet: PowerPacket, buffer: FriendlyByteBuf) {
                buffer.writeDouble(packet.power)
            }

            fun deserialize(buffer: FriendlyByteBuf) = PowerPacket(buffer.readDouble())
        }
    }

    companion object {
        private const val SETPOINT_STEP = 5.0
    }
}
