package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.RADIAN_PER_SECOND
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.LoadFault
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.VariableSpeedMotorCell
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object VariableSpeedMotorGameTests {
    private val OPTIONS get() = Eln2Kinetic.VARIABLE_SPEED_MOTOR_OPTIONS

    private fun GameTestHelper.placeMotor() =
        placePart(8, 8, Eln2Kinetic.VARIABLE_SPEED_MOTOR_PART, FacingDirection.NORTH)

    private fun Part.motor() = cellAs<VariableSpeedMotorCell>()

    private fun <T> Part.read(action: (VariableSpeedMotorCell) -> T) = graph().runSuspended {
        action(motor())
    }

    private fun Part.speed() = read { it.kinetic.node.angularVelocity }

    private fun Part.changeSpeed(angularVelocity: Double) = read {
        it.changeSetpoint(Quantity(angularVelocity, RADIAN_PER_SECOND))
    }

    private fun GameTestHelper.connectSource(motor: Part, potential: Double = 240.0) {
        val source = placePart(6, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val positiveWire = placePart(7, 8, ELECTRICAL_WIRE_ITEM)
        val negativeWire = placePart(9, 8, ELECTRICAL_WIRE_ITEM)

        placePart(10, 8, GROUND_ITEM)
        checkConnected(positiveWire, motor)
        checkConnected(motor, negativeWire)
        source.setSourcePotential(potential)
    }

    @GameTest(template = ARENA, timeoutTicks = 700)
    @JvmStatic
    fun motorSpinsUpAFlywheelAndHoldsItsSpeed(helper: GameTestHelper) {
        val motor = helper.placeMotor()
        val flywheel = helper.placePart(8, 7, Eln2Kinetic.STEEL_FLYWHEEL_PART)
        val initialTemperature = motor.read { !it.thermal.thermalBody.temperature }
        var inputEnergy = 0.0

        checkConnected(motor, flywheel)
        helper.connectSource(motor)

        fun measure() {
            val power = motor.read { !it.inputPower }

            checkThat(power < 1.01 * !OPTIONS.load.ratedPower) {
                "The motor draws $power W"
            }

            inputEnergy += power * SECONDS_PER_TICK
        }

        helper.startSequence()
            .thenExecuteFor(100) { measure() }
            .thenExecute {
                checkClose(29.0, motor.speed(), 2.5, "Speed after 5 seconds of full torque")
            }
            .thenExecuteFor(400) { measure() }
            .thenExecute {
                val target = !OPTIONS.defaultAngularVelocity
                val kineticEnergy = flywheel.graph().runSuspended {
                    flywheel.cellAs<FlywheelCell>().kinetic.node.kineticEnergy + motor.motor().kinetic.node.kineticEnergy
                }

                val heat = motor.read {
                    (!it.thermal.thermalBody.temperature - initialTemperature) *
                        !it.thermal.thermalBody.mass * !it.thermal.thermalBody.material.specificHeat
                }

                checkClose(target, motor.speed(), !OPTIONS.slip, "Final speed")
                checkClose(1.0, (kineticEnergy + heat) / inputEnergy, 0.05, "Share of the energy that is accounted for")

                checkThat(kineticEnergy / inputEnergy > 0.85) {
                    "Only $kineticEnergy J of $inputEnergy J reached the flywheel"
                }

                checkThat(motor.motor().status == VariableSpeedMotorCell.Status.Running) {
                    "The status is ${motor.motor().status}"
                }

                checkThat(motor.read { !it.inputPower } < 1500.0) {
                    "The motor draws ${motor.read { !it.inputPower }} W without a load"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun signalScalesTheSpeedOfTheMotor(helper: GameTestHelper) {
        val motor = helper.placeMotor()
        val reference = helper.placePart(8, 9, Eln2Signal.SIGNAL_REFERENCE_PART)
        val referenceCell = reference.cellAs<SignalReferenceCell>()

        checkConnected(reference, motor)
        helper.connectSource(motor)
        motor.changeSpeed(80.0)
        motor.read { referenceCell.value = 50.0 }

        helper.startSequence()
            .thenExecuteAfter(100) {
                checkClose(40.0, motor.speed(), 2.0, "Speed at half the signal")
                motor.read { referenceCell.value = 0.0 }
            }
            .thenExecuteAfter(20) {
                checkClose(0.0, motor.read { !it.inputPower }, 50.0, "Power when switched off")

                checkThat(motor.motor().fault == LoadFault.SwitchedOff) {
                    "The fault is ${motor.motor().fault}"
                }

                motor.read { referenceCell.value = 100.0 }
            }
            .thenExecuteAfter(100) {
                checkClose(80.0, motor.speed(), 2.0, "Speed at the full signal")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun motorCanReverse(helper: GameTestHelper) {
        val motor = helper.placeMotor()

        helper.connectSource(motor)
        motor.changeSpeed(60.0)

        helper.startSequence()
            .thenExecuteAfter(80) {
                checkClose(60.0, motor.speed(), 2.0, "Speed")
                motor.changeSpeed(-60.0)
            }
            .thenExecuteAfter(100) {
                checkClose(-60.0, motor.speed(), 2.0, "Reversed speed")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun hotMotorReducesItsTorque(helper: GameTestHelper) {
        val motor = helper.placeMotor()

        helper.placePart(8, 7, Eln2Kinetic.STEEL_FLYWHEEL_PART)
        helper.connectSource(motor)

        helper.startSequence()
            .thenExecuteFor(20) {
                motor.read { it.thermal.thermalBody.temperature = Quantity(125.0, CELSIUS) }
            }
            .thenExecute {
                checkClose(0.5 * !OPTIONS.maxTorque, motor.read { !it.torque }, 15.0, "Torque at 125 degrees")

                checkThat(motor.motor().status == VariableSpeedMotorCell.Status.Hot) {
                    "The status is ${motor.motor().status}"
                }
            }
            .thenExecuteFor(20) {
                motor.read { it.thermal.thermalBody.temperature = OPTIONS.shutdownTemperature }
            }
            .thenExecute {
                checkClose(0.0, motor.read { !it.torque }, 5.0, "Torque at the shutdown temperature")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun motorStandsStillWithoutPower(helper: GameTestHelper) {
        val motor = helper.placeMotor()

        helper.connectSource(motor, 0.0)

        helper.startSequence()
            .thenExecuteAfter(40) {
                checkClose(0.0, motor.speed(), 1e-3, "Speed without power")

                checkThat(motor.motor().fault == LoadFault.NoPower) {
                    "The fault is ${motor.motor().fault}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun motorStateIsRestored(helper: GameTestHelper) {
        val motor = helper.placeMotor()
        val cell = motor.motor()

        motor.changeSpeed(5000.0)
        checkClose(!OPTIONS.maxAngularVelocity, !cell.setpoint, 1e-9, "Highest setpoint")
        motor.changeSpeed(-33.0)

        val tag = motor.read {
            it.kinetic.node.angularVelocity = 45.0
            it.graph.toNbt()
        }

        val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
        val restoredCell = restored.getCellByLocator(cell.locator) as VariableSpeedMotorCell

        checkClose(-33.0, !restoredCell.setpoint, 1e-9, "Setpoint")
        checkClose(45.0, restoredCell.kinetic.node.angularVelocity, 1e-9, "Speed")
        helper.succeed()
    }
}
