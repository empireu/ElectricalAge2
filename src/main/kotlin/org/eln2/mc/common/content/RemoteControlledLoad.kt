@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import net.minecraft.nbt.CompoundTag
import org.ageseries.libage.data.*
import org.ageseries.libage.sim.Pole
import org.ageseries.libage.sim.electrical.Capacitor
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.PowerConsumer
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.MonopoleMap
import org.eln2.mc.PoleMap
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.extensions.loadNbt
import org.eln2.mc.extensions.saveNbt
import org.eln2.mc.mathematics.Base6Direction3d
import kotlin.math.max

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

    override fun offerPolar(remote: ElectricalObject<*>) =
        when (cell.electricalMap.evaluateOrNull(cell, remote.cell)) {
            Pole.Positive -> inputResistor.positive
            Pole.Negative -> inputCapacitor.negative
            null -> signalResistor.positive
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

        isRemoteControlled = connections.any { cell.signalMap.evaluates(cell, it.cell) }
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

    protected abstract val demandedPower: Double

    protected abstract fun consume(energy: Double, dt: Double)

    val fault: LoadFault?
        get() = when {
            electrical.command < COMMAND_EPSILON -> LoadFault.SwitchedOff
            electrical.inputCapacitor.potential < -REVERSED_POTENTIAL -> LoadFault.ReversedPolarity
            demandedPower > MIN_WORKING_POWER && !inputPower < MIN_WORKING_POWER -> LoadFault.NoPower
            else -> null
        }

    override fun getElectricalSizeOnSide(side: Base6Direction3d, targetCell: Cell) = when {
        signalMap.evaluates(this, targetCell) -> ElectricalSize.Signal
        electricalMap.evaluateOrNull(this, targetCell) != null -> ElectricalSize.Standard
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
