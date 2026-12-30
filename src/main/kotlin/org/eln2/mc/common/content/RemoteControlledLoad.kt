@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import com.google.common.util.concurrent.AtomicDouble
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.Pole
import org.ageseries.libage.sim.electrical.Capacitor
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.PowerConsumer
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.CrossThreadAccess
import org.eln2.mc.MonopoleMap
import org.eln2.mc.OnServerThread
import org.eln2.mc.PoleMap
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.extensions.loadNbt
import org.eln2.mc.extensions.saveNbt
import org.eln2.mc.mathematics.Base6Direction3d
import kotlin.math.max
import kotlin.math.min

data class RemoteControlledLoadOptions(
    val ratedPower: Quantity<Power>,
    val inputResistance: Quantity<Resistance>,
    val inputCapacitance: Quantity<Capacitance>,
    val minEquivalentResistance: Quantity<Resistance>,
    val breakdownPotential: Quantity<Potential>
)

enum class LoadFault(val translationKey: String) {
    SwitchedOff("switched_off"),
    NoPower("no_power"),
    ReversedPolarity("reversed_polarity");
}

class RemoteControlledLoadObject(cell: RemoteControlledLoadCell) :
    ElectricalObject<RemoteControlledLoadCell>(cell),
    PersistentObject
{
    val inputResistor = Resistor().also { it.resistance = !cell.loadOptions.inputResistance }
    val inputCapacitor = Capacitor().also { it.capacitance = !cell.loadOptions.inputCapacitance }
    val inputConsumer = PowerConsumer().also { it.minEquivalentResistance = !cell.loadOptions.minEquivalentResistance }
    val signalResistor = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }

    var isRemoteControlled = false
        private set

    val command: Double
        get() = if (isRemoteControlled) {
            (signalResistor.potential / MAX_SIGNAL).coerceIn(0.0, 1.0)
        }
        else {
            1.0
        }

    override fun offerPort(neighbor: Locator) =
        when (cell.electricalMap.evaluateOrNull(cell.locator, neighbor)) {
            Pole.Positive -> inputResistor.positive
            Pole.Negative -> inputCapacitor.negative
            null -> if (cell.signalMap.evaluates(cell.locator, neighbor)) {
                signalResistor.positive
            }
            else {
                null
            }
        }

    override fun addComponents(circuit: ElectricalComponentSet) {
        circuit.add(inputResistor)
        circuit.add(inputCapacitor)
        circuit.add(inputConsumer)
        circuit.add(signalResistor)
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)
        map.join(inputResistor.negative, inputCapacitor.positive)
        map.join(inputCapacitor.positive, inputConsumer.positive)
        map.join(inputCapacitor.negative, inputConsumer.negative)
        map.ground(signalResistor.negative)

        isRemoteControlled = isConnected(signalResistor.positive)
    }

    override fun saveObjectNbt() = CompoundTag().also {
        it.put(CAPACITOR, inputCapacitor.saveNbt())
    }

    override fun loadObjectNbt(tag: CompoundTag) {
        inputCapacitor.loadNbt(tag.getCompound(CAPACITOR))
    }

    companion object {
        private const val CAPACITOR = "capacitor"
    }
}

abstract class RemoteControlledLoadCell(
    ci: CellCreateInfo,
    val electricalMap: PoleMap,
    val signalMap: MonopoleMap,
    val loadOptions: RemoteControlledLoadOptions
) : Cell(ci), SidedElectrical<RemoteControlledLoadCell> {
    @SimObject
    val electrical = RemoteControlledLoadObject(this)

    @Behavior
    val dielectricBreakdown = DielectricBreakdownBehavior.create(this).also {
        it.addPort(electrical.inputConsumer, !loadOptions.breakdownPotential, !loadOptions.breakdownPotential)
    }

    var inputPower = Quantity<Power>(0.0)
        private set

    protected open val powerCommand: Double
        get() = electrical.command

    protected abstract val demandedPower: Double

    protected abstract fun consume(energy: Double, dt: Double)

    val fault: LoadFault?
        get() = when {
            powerCommand < COMMAND_EPSILON -> LoadFault.SwitchedOff
            electrical.inputCapacitor.potential < -REVERSED_POTENTIAL -> LoadFault.ReversedPolarity
            demandedPower > MIN_WORKING_POWER && !inputPower < MIN_WORKING_POWER -> LoadFault.NoPower
            else -> null
        }

    override fun getElectricalSizeOnSide(side: Base6Direction3d, neighbor: Locator) = when {
        signalMap.evaluates(locator, neighbor) -> ElectricalSize.Signal
        electricalMap.evaluateOrNull(locator, neighbor) != null -> ElectricalSize.Standard
        else -> null
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
        subscribers.addPost(this::simulationPost)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        electrical.inputConsumer.targetPower = demandedPower
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        val power = max(electrical.inputConsumer.power, 0.0)

        inputPower = Quantity(power)
        consume(power * dt, dt)
    }

    companion object {
        private const val COMMAND_EPSILON = 0.01
        private const val REVERSED_POTENTIAL = 1.0
        private const val MIN_WORKING_POWER = 1.0
    }
}

/**
 * Implemented by the block entities of a [BatchLoadCell] or a [ContinuousLoadCell].
 * They are updated after the simulation of every tick.
 * */
interface PoweredMachine {
    @OnServerThread
    fun update()
}

/**
 * Collects the energy for one batch at a time while [isReady] is set.
 * */
class BatchLoadCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    loadOptions: RemoteControlledLoadOptions,
    val energyPerBatch: Quantity<Energy>
) : RemoteControlledLoadCell(ci, electricalMap, signalMap, loadOptions) {
    @CrossThreadAccess @Volatile
    var isReady = false

    @CrossThreadAccess
    var absorbedEnergy = Quantity<Energy>(0.0)
        private set

    val isFinished get() = absorbedEnergy >= energyPerBatch
    val progress get() = (!absorbedEnergy / !energyPerBatch).coerceIn(0.0, 1.0)

    override val demandedPower: Double
        get() = if (isReady && !isFinished) {
            !loadOptions.ratedPower * powerCommand
        }
        else {
            0.0
        }

    override fun consume(energy: Double, dt: Double) {
        if (isReady) {
            absorbedEnergy = Quantity(!absorbedEnergy + energy)
        }
    }

    @OnServerThread
    fun startOver() {
        absorbedEnergy = Quantity(0.0)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? PoweredMachine)?.update()
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(ABSORBED_ENERGY, !absorbedEnergy)
    }

    override fun loadCellData(tag: CompoundTag) {
        absorbedEnergy = Quantity(tag.getDouble(ABSORBED_ENERGY))
    }

    companion object {
        private const val ABSORBED_ENERGY = "absorbedEnergy"
    }
}

/**
 * Takes its rated power while [isReady] is set, and hands the energy to its machine every tick.
 * */
class ContinuousLoadCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    loadOptions: RemoteControlledLoadOptions
) : RemoteControlledLoadCell(ci, electricalMap, signalMap, loadOptions) {
    @CrossThreadAccess @Volatile
    var isReady = false

    @CrossThreadAccess
    private val absorbedEnergy = AtomicDouble()

    override val demandedPower: Double
        get() = if (isReady) {
            !loadOptions.ratedPower * powerCommand
        }
        else {
            0.0
        }

    override fun consume(energy: Double, dt: Double) {
        absorbedEnergy.addAndGet(energy)
    }

    @OnServerThread
    fun takeEnergy() = Quantity<Energy>(absorbedEnergy.getAndSet(0.0))

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? PoweredMachine)?.update()
    }
}

data class ChargeableLoadOptions(
    val load: RemoteControlledLoadOptions,
    val capacity: Quantity<Energy>,
    val leakage: Quantity<Power>
)

data class ChargeLevel(val fraction: Double) {
    fun isCloseTo(other: ChargeLevel) = fraction.approxEq(other.fraction, TOLERANCE)

    companion object {
        private const val TOLERANCE = 0.02

        val EMPTY = ChargeLevel(0.0)

        fun serialize(level: ChargeLevel, buffer: FriendlyByteBuf) {
            buffer.writeFloat(level.fraction.toFloat())
        }

        fun deserialize(buffer: FriendlyByteBuf) = ChargeLevel(buffer.readFloat().toDouble())
    }
}

interface ChargeLevelConsumer {
    fun sendChargeLevel(level: ChargeLevel)
}

abstract class ChargeableLoadCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    val chargeOptions: ChargeableLoadOptions
) : RemoteControlledLoadCell(ci, electricalMap, signalMap, chargeOptions.load) {
    var storedEnergy = Quantity<Energy>(0.0)
        private set

    val chargeLevel get() = ChargeLevel(!storedEnergy / !chargeOptions.capacity)

    override val demandedPower: Double
        get() {
            val replenishment = (!chargeOptions.capacity - !storedEnergy) / TOP_UP_TIME + leakage

            return min(!loadOptions.ratedPower, replenishment) * powerCommand
        }

    private val leakage get() = !chargeOptions.leakage * chargeLevel.fraction

    @Replicator
    fun chargeReplicator(target: ChargeLevelConsumer) = ChargeLevelReplicator(this, target)

    override fun consume(energy: Double, dt: Double) {
        store(energy - leakage * dt)
    }

    fun store(energy: Double) {
        storedEnergy = Quantity((!storedEnergy + energy).coerceIn(0.0, !chargeOptions.capacity))
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(STORED_ENERGY, !storedEnergy)
    }

    override fun loadCellData(tag: CompoundTag) {
        storedEnergy = Quantity(tag.getDouble(STORED_ENERGY))
    }

    class ChargeLevelReplicator(
        private val cell: ChargeableLoadCell,
        private val consumer: ChargeLevelConsumer
    ) : ReplicatorBehavior {
        private var replicatedLevel = ChargeLevel.EMPTY

        override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
            subscribers.addSubscriber(SubscriberOptions(REPLICATION_INTERVAL, ServerPhase.End), this::replicateLevel)
        }

        private fun replicateLevel(dt: Double, phase: ServerPhase) {
            val level = cell.chargeLevel

            if (level.isCloseTo(replicatedLevel)) {
                return
            }

            replicatedLevel = level
            consumer.sendChargeLevel(level)
        }
    }

    companion object {
        private const val STORED_ENERGY = "storedEnergy"
        private const val TOP_UP_TIME = 1.0
        private const val REPLICATION_INTERVAL = 4
    }
}
