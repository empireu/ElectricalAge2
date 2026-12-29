package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.DcMotorCell
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.ShaftBrakeCell
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.ThermalWireCell
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.common.parts.foundation.PartUseInfo
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object ShaftBrakeGameTests {
    private const val FLYWHEEL_SPEED = 40.0

    private val OPTIONS get() = Eln2Kinetic.SHAFT_BRAKE_OPTIONS

    private fun GameTestHelper.placeBrake() = placePart(7, 9, Eln2Kinetic.SHAFT_BRAKE_PART)

    private fun Part.brakeCell() = cellAs<ShaftBrakeCell>()

    private fun Part.flywheelNode() = cellAs<FlywheelCell>().kinetic.node

    private fun Part.setReference(value: Double) = graph().runSuspended {
        cellAs<SignalReferenceCell>().value = value
    }

    private fun <T> Part.read(action: () -> T) = graph().runSuspended { action() }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun brakeStopsAFlywheelAndTakesItsEnergyAsHeat(helper: GameTestHelper) {
        val brake = helper.placeBrake()
        val flywheel = helper.placePart(7, 8, Eln2Kinetic.IRON_FLYWHEEL_PART)
        val cell = brake.brakeCell()
        val body = cell.thermal.thermalBody
        var storedEnergy = 0.0
        var initialHeat = 0.0

        checkConnected(brake, flywheel)

        fun heat() = !body.energy + flywheel.flywheelNode().heatFromFriction

        brake.read {
            flywheel.flywheelNode().angularVelocity = FLYWHEEL_SPEED
            cell.kinetic.shaft.angularVelocity = FLYWHEEL_SPEED
            storedEnergy = flywheel.flywheelNode().kineticEnergy + cell.kinetic.shaft.kineticEnergy
            initialHeat = heat()
            cell.isApplied = true
        }

        helper.startSequence()
            .thenExecuteAfter(20) {
                val lostSpeed = FLYWHEEL_SPEED - brake.read { flywheel.flywheelNode().angularVelocity }
                val inertia = brake.read { flywheel.flywheelNode().inertia + cell.kinetic.shaft.inertia }
                val expected = !OPTIONS.slidingTorque * 20 * SECONDS_PER_TICK / inertia

                checkClose(expected, lostSpeed, 0.15 * expected, "Lost speed after a second")
            }
            .thenExecuteAfter(80) {
                brake.read {
                    checkClose(0.0, flywheel.flywheelNode().angularVelocity, 1e-2, "Speed of the stopped flywheel")
                    checkClose(storedEnergy, heat() - initialHeat, 0.05 * storedEnergy, "Heat in the brake")
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun signalHoldsAMotorAndLetsItGo(helper: GameTestHelper) {
        val source = helper.placePart(5, 10, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

        helper.placePart(6, 10, ELECTRICAL_WIRE_ITEM)

        val motor = helper.placePart(7, 10, Eln2Kinetic.BASIC_DC_MOTOR_PART, FacingDirection.NORTH)

        helper.placePart(8, 10, ELECTRICAL_WIRE_ITEM)
        helper.placePart(9, 10, GROUND_ITEM)
        source.setSourcePotential(10.0)

        val brake = helper.placeBrake()
        val reference = helper.placePart(8, 9, Eln2Signal.SIGNAL_REFERENCE_PART)

        checkConnected(motor, brake)
        checkConnected(reference, brake)
        reference.setReference(100.0)

        fun speed() = motor.read { abs(motor.cellAs<DcMotorCell>().kinetic.node.angularVelocity) }

        helper.startSequence()
            .thenExecuteAfter(60) {
                checkClose(0.0, speed(), 1e-3, "Speed of the motor while the brake holds it")
                reference.setReference(0.0)
            }
            .thenExecuteAfter(60) {
                checkThat(speed() > 1.0) {
                    "The brake still holds the motor, its speed is ${speed()} rad/s"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun handAndForceSettingChangeThePressure(helper: GameTestHelper) {
        val brake = helper.placeBrake()
        val reference = helper.placePart(8, 9, Eln2Signal.SIGNAL_REFERENCE_PART)
        val cell = brake.brakeCell()

        fun checkPressure(expected: Double, label: String) =
            checkClose(expected, brake.read { cell.kinetic.prototype.pressure }, 1e-3, label)

        reference.setReference(0.0)

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkPressure(0.0, "Pressure without a signal")
                brake.onUsedBy(PartUseInfo(helper.makeMockPlayer(), InteractionHand.MAIN_HAND))
                cell.changeForce(0.5)
            }
            .thenExecuteAfter(5) {
                checkPressure(0.5, "Pressure after using the brake by hand")
                reference.setReference(40.0)
            }
            .thenExecuteAfter(5) {
                checkPressure(0.5 * (1.0 - signalAtInput(40.0) / 100.0), "Pressure at a signal of 40 V")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun conduitOnTheLeftCoolsTheBrake(helper: GameTestHelper) {
        val brake = helper.placeBrake()
        val conduit = helper.placePart(6, 9, Eln2Wires.STANDARD_INSULATED_COPPER_THERMAL_WIRE.part)
        val stranger = helper.placePart(8, 9, Eln2Wires.STANDARD_INSULATED_COPPER_THERMAL_WIRE.part)
        val body = conduit.cellAs<ThermalWireCell>().thermalWire.thermalBody

        checkConnected(brake, conduit)

        checkThat(!brake.brakeCell().connections.contains(stranger.cell())) {
            "The brake gives heat to a conduit at its signal side"
        }

        val initial = conduit.read { !body.temperature }

        brake.read { brake.brakeCell().thermal.thermalBody.temperature = Quantity(600.0, KELVIN) }

        helper.startSequence()
            .thenExecuteAfter(40) {
                val temperature = conduit.read { !body.temperature }

                checkThat(temperature > initial + 20.0) {
                    "The conduit only went from $initial K to $temperature K"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun stateOfTheBrakeIsSaved(helper: GameTestHelper) {
        val brake = helper.placeBrake()
        val cell = brake.brakeCell()

        val tag = brake.read {
            cell.isApplied = true
            cell.changeForce(0.35)
            cell.kinetic.shaft.angularVelocity = 12.0
            cell.graph.toNbt()
        }

        val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
            .getCellByLocator(cell.locator) as ShaftBrakeCell

        checkThat(restored.isApplied) { "The brake forgot that it is applied" }
        checkClose(0.35, restored.force, 1e-9, "Restored force")
        checkClose(12.0, restored.kinetic.shaft.angularVelocity, 1e-9, "Restored speed")
        helper.succeed()
    }
}
