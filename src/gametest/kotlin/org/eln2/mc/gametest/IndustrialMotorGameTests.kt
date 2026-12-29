package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.addPost
import org.eln2.mc.common.cells.foundation.addPre
import org.eln2.mc.common.content.DcMotorCell
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs
import kotlin.math.max

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object IndustrialMotorGameTests {
    private const val RATED_POTENTIAL = 240.0
    private const val RUN_TICKS = 400
    private const val FULL_SPEED_TICKS = 800

    private class Drive(val cell: DcMotorCell) {
        var peakCurrent = 0.0

        val current get() = cell.graph.runSuspended { cell.electrical.armatureResistor.current }
        val resistance get() = cell.graph.runSuspended { cell.electrical.armatureResistor.resistance }
        val speed get() = cell.graph.runSuspended { abs(cell.kinetic.node.angularVelocity) }
    }

    private fun GameTestHelper.placeDrive(potential: Double, loadTorque: () -> Double): Drive {
        val source = placePart(5, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        placePart(6, 8, ELECTRICAL_WIRE_ITEM)
        val motor = placePart(7, 8, Eln2Kinetic.INDUSTRIAL_DC_MOTOR_PART, FacingDirection.NORTH)
        placePart(8, 8, ELECTRICAL_WIRE_ITEM)
        placePart(9, 8, GROUND_ITEM)
        placePart(7, 7, Eln2Kinetic.STEEL_FLYWHEEL_PART, FacingDirection.NORTH)

        val drive = Drive(motor.cellAs())
        val cell = drive.cell

        cell.graph.runSuspended {
            cell.graph.simulationThreadSubscribers.addPre { _, _ ->
                val node = cell.kinetic.node

                node.externalTorque -= loadTorque() * node.angularVelocity.coerceIn(-1.0, 1.0)
            }

            cell.graph.simulationThreadSubscribers.addPost { _, _ ->
                drive.peakCurrent = max(drive.peakCurrent, abs(cell.electrical.armatureResistor.current))
            }
        }

        source.setSourcePotential(potential)

        return drive
    }

    @GameTest(template = ARENA, timeoutTicks = 1200)
    @JvmStatic
    fun industrialMotorPullsItsRatedLoad(helper: GameTestHelper) {
        val options = Eln2Kinetic.INDUSTRIAL_DC_MOTOR_OPTIONS
        val limit = !Eln2Kinetic.INDUSTRIAL_DC_MOTOR_STARTER.maxCurrent
        val ratedSpeed = !Eln2Kinetic.INDUSTRIAL_DC_MOTOR_SPEED
        val ratedPower = !Eln2Kinetic.INDUSTRIAL_DC_MOTOR_POWER
        var torque = 0.0
        val drive = helper.placeDrive(RATED_POTENTIAL) { torque }

        helper.startSequence()
            .thenExecuteAfter(FULL_SPEED_TICKS) {
                LOG.info("Unloaded: peak ${drive.peakCurrent} A, ${drive.current} A, ${drive.speed} rad/s")

                checkThat(drive.peakCurrent > limit * 0.5 && drive.peakCurrent < limit * 1.03) {
                    "The motor starts with ${drive.peakCurrent} A"
                }
                checkClose(!options.armatureResistance, drive.resistance, 1e-9, "Resistance after the start")
                checkClose(ratedSpeed * 1.07, drive.speed, ratedSpeed * 0.04, "Speed without load")

                torque = ratedPower / ratedSpeed
            }
            .thenExecuteAfter(200) {
                val power = torque * drive.speed

                LOG.info(
                    "Loaded: $power W, ${drive.current} A, ${drive.speed} rad/s, " +
                        "${drive.cell.thermal.thermalBody.temperature}"
                )

                checkClose(ratedPower, power, ratedPower * 0.04, "Power at the shaft")
                checkClose(!options.armatureResistance, drive.resistance, 1e-9, "Resistance under load")
                checkThat(abs(drive.current) < 200.0) { "The motor takes ${drive.current} A" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 700)
    @JvmStatic
    fun industrialMotorRunsAtHalfSpeedOnHalfTheVoltage(helper: GameTestHelper) {
        val drive = helper.placeDrive(RATED_POTENTIAL / 2.0) { 0.0 }

        helper.startSequence()
            .thenExecuteAfter(RUN_TICKS) {
                checkClose(
                    !Eln2Kinetic.INDUSTRIAL_DC_MOTOR_OPTIONS.armatureResistance, drive.resistance, 1e-9,
                    "Resistance after the start"
                )
                checkClose(
                    !Eln2Kinetic.INDUSTRIAL_DC_MOTOR_SPEED * 0.53, drive.speed,
                    !Eln2Kinetic.INDUSTRIAL_DC_MOTOR_SPEED * 0.03, "Speed at half the voltage"
                )
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 700)
    @JvmStatic
    fun blockedIndustrialMotorLimitsItsCurrent(helper: GameTestHelper) {
        val limit = !Eln2Kinetic.INDUSTRIAL_DC_MOTOR_STARTER.maxCurrent
        val drive = helper.placeDrive(RATED_POTENTIAL) { 5000.0 }

        helper.startSequence()
            .thenExecuteAfter(100) {
                checkThat(drive.speed < 2.0) { "The motor turns with ${drive.speed} rad/s" }
                checkThat(drive.peakCurrent < limit * 1.03) { "The motor takes ${drive.peakCurrent} A" }
            }
            .thenSucceed()
    }
}
