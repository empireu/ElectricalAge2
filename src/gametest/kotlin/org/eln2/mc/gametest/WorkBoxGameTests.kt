package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.addPost
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.KineticProcessingCell
import org.eln2.mc.common.content.processing.MotorProcessingCell
import org.eln2.mc.common.content.processing.SimpleProcessingMachineBlockEntity
import org.eln2.mc.common.recipes.foundation.INPUT_SLOT
import org.eln2.mc.common.recipes.foundation.OUTPUT_SLOT
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs
import kotlin.math.max

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object WorkBoxGameTests {
    private const val WORKSHOP_POTENTIAL = 240.0
    private const val WORK_TICKS = 400
    private const val CRUSHING_TICKS = 100

    private fun GameTestHelper.placeCrusher(
        x: Int,
        z: Int,
        machine: Eln2Processing.ProcessingMachineRegistryItem
    ): SimpleProcessingMachineBlockEntity<*, *> {
        val crusher = placeCellBlock(
            arenaPosition(x, z), machine.blockAndItem.block.get()
        ) as SimpleProcessingMachineBlockEntity<*, *>

        crusher.inventoryHandler.setStackInSlot(INPUT_SLOT, ItemStack(Items.IRON_INGOT, 64))

        return crusher
    }

    private fun GameTestHelper.placeMotorCrusher(
        z: Int,
        machine: Eln2Processing.ProcessingMachineRegistryItem,
        potential: Double
    ): SimpleProcessingMachineBlockEntity<*, *> {
        val source = placePart(6, z, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        placePart(7, z, ELECTRICAL_WIRE_ITEM)
        val crusher = placeCrusher(8, z, machine)
        placePart(9, z, ELECTRICAL_WIRE_ITEM)
        placePart(10, z, GROUND_ITEM)
        source.setSourcePotential(potential)

        return crusher
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun industrialMotorStartsWithoutACurrentPeak(helper: GameTestHelper) {
        val crusher = helper.placeMotorCrusher(7, Eln2Processing.CRUSHER_INDUSTRIAL_DC_MOTOR, WORKSHOP_POTENTIAL)
        val cell = crusher.cell as MotorProcessingCell
        val limit = !Eln2Processing.INDUSTRIAL_DC_MOTOR_STARTER.maxCurrent

        var peak = 0.0

        cell.graph.runSuspended {
            cell.graph.simulationThreadSubscribers.addPost { _, _ ->
                peak = max(peak, abs(cell.motor.armatureResistor.current))
            }
        }

        helper.startSequence()
            .thenExecuteAfter(WORK_TICKS) {
                val (current, speed, resistance) = cell.graph.runSuspended {
                    Triple(
                        abs(cell.motor.armatureResistor.current),
                        cell.processingSpeed,
                        cell.motor.armatureResistor.resistance
                    )
                }

                LOG.info("Industrial motor: peak $peak A, then $current A at ${speed * 100.0} percent speed")

                checkThat(peak > limit * 0.5 && peak < limit * 1.03) {
                    "The motor starts with $peak A"
                }

                checkThat(speed > 1.0 && speed < 1.2) {
                    "The crusher works at ${speed * 100.0} percent"
                }

                checkClose(
                    !Eln2Processing.INDUSTRIAL_DC_MOTOR_OPTIONS.armatureResistance, resistance, 1e-9,
                    "Resistance after the start"
                )

                checkThat(!cell.thermalWire.thermalBody.temperature < 330.0) {
                    "The box has ${cell.thermalWire.thermalBody.temperature}"
                }

                checkThat(crusher.inventoryHandler.getStackInSlot(OUTPUT_SLOT).count > 0) {
                    "The crusher made nothing"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun brushedMotorStillWorksAtItsOwnVoltage(helper: GameTestHelper) {
        val crusher = helper.placeMotorCrusher(7, Eln2Processing.CRUSHER_BRUSHED_DC_MOTOR, 50.0)
        val cell = crusher.cell as MotorProcessingCell

        helper.startSequence()
            .thenExecuteAfter(200) {
                val speed = cell.graph.runSuspended { cell.processingSpeed }

                checkThat(speed > 0.95 && speed < 1.4) {
                    "The crusher works at ${speed * 100.0} percent"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun steelWorkBoxCrushesFourTimesAsFast(helper: GameTestHelper) {
        fun drive(
            z: Int,
            machine: Eln2Processing.ProcessingMachineRegistryItem
        ): Pair<SimpleProcessingMachineBlockEntity<*, *>, () -> Unit> {
            val flywheel = helper.placePart(7, z, Eln2Kinetic.STEEL_FLYWHEEL_PART, FacingDirection.EAST)
            val crusher = helper.placeCrusher(8, z, machine)
            val cell = crusher.cell as KineticProcessingCell

            checkThat(cell.connections.contains(flywheel.cell())) {
                "The flywheel did not connect to the crusher"
            }

            return crusher to {
                cell.graph.runSuspended {
                    val speed = !cell.options.nominalAngularVelocity
                    flywheel.cellAs<FlywheelCell>().kinetic.node.angularVelocity = speed
                    cell.kinetic.node.angularVelocity = speed
                }
            }
        }

        val (primitive, turnPrimitive) = drive(4, Eln2Processing.CRUSHER_PRIMITIVE_KINETIC)
        val (steel, turnSteel) = drive(10, Eln2Processing.CRUSHER_STEEL_KINETIC)

        helper.startSequence()
            .thenExecuteFor(CRUSHING_TICKS) {
                turnPrimitive()
                turnSteel()
            }
            .thenExecute {
                val slow = primitive.data.progress.toDouble()
                val fast = steel.data.progress.toDouble()

                LOG.info("Crushers: progress $slow with the primitive box, $fast with the steel one")

                checkThat(slow > 0.05 && fast < 1.0) {
                    "The crushers are at $slow and $fast"
                }

                checkClose(Eln2Processing.STRONG_CRUSHER_SPEED, fast / slow, 0.3, "Speed of the steel box")
            }
            .thenSucceed()
    }
}
