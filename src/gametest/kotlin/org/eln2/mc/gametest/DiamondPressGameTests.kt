package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.*
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.VariableSpeedMotorCell
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.DiamondPressBlockEntity
import org.eln2.mc.common.content.processing.DiamondPressCell
import org.eln2.mc.common.content.processing.DiamondPressInventory
import org.eln2.mc.common.content.processing.DiamondPressStatus
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object DiamondPressGameTests {
    private val POSITION = arenaPosition(8, 10)
    private const val COKE_COUNT = 9
    private const val SPEED = 25.0
    private val OPTIONS get() = Eln2Processing.DIAMOND_PRESS_OPTIONS

    private fun GameTestHelper.placePress(isPowered: Boolean = true): DiamondPressBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2Processing.DIAMOND_PRESS_BLOCK_ITEM.get())

        val press = getBlockEntity(POSITION) as? DiamondPressBlockEntity
            ?: gameTestFail("Could not place a diamond press at $POSITION")

        if (isPowered) {
            val source = placePart(6, 10, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

            placePart(7, 10, ELECTRICAL_WIRE_ITEM)
            placePart(9, 10, ELECTRICAL_WIRE_ITEM)
            placePart(10, 10, GROUND_ITEM)
            source.setSourcePotential(240.0)
        }

        press.inventory.insertItem(
            DiamondPressInventory.INPUT_SLOT, ItemStack(Eln2Ingredients.COKE.get(), COKE_COUNT), false
        )

        return press
    }

    private fun GameTestHelper.placeFlywheel(press: DiamondPressBlockEntity): Part {
        val flywheel = placePart(POSITION.north(), Eln2Kinetic.IRON_FLYWHEEL_PART)

        checkThat(press.cell.connections.contains(flywheel.cell())) {
            "The flywheel is not connected to the press"
        }

        return flywheel
    }

    private fun DiamondPressBlockEntity.spin(flywheel: Part, speed: Double) = cell.graph.runSuspended {
        flywheel.cellAs<FlywheelCell>().kinetic.node.angularVelocity = speed
    }

    private fun DiamondPressBlockEntity.prepare(pressedTime: Double) = cell.graph.runSuspended {
        cell.capsule.temperature = Quantity(1850.0, KELVIN)
        cell.pressure = Quantity(5.5, GIGA * PASCAL)
        cell.pressedTime = Quantity(pressedTime)
    }

    private fun DiamondPressBlockEntity.diamonds() = inventory.getStackInSlot(DiamondPressInventory.OUTPUT_SLOT)

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun diamondPressGrowsADiamond(helper: GameTestHelper) {
        val press = helper.placePress()
        val flywheel = helper.placeFlywheel(press)

        press.prepare(!OPTIONS.pressingTime - 5.0)

        helper.startSequence()
            .thenExecuteFor(80) { press.spin(flywheel, SPEED) }
            .thenExecute {
                checkThat(press.status == DiamondPressStatus.Pressing && press.diamonds().isEmpty) {
                    "The status is ${press.status} with ${press.diamonds()}, " +
                        "${press.cell.pressure.classify()}, ${press.cell.capsule.temperature.classify()}"
                }
            }
            .thenExecuteFor(40) { press.spin(flywheel, SPEED) }
            .thenExecute {
                checkThat(press.diamonds().`is`(Items.DIAMOND) && press.diamonds().count == 1) {
                    "The output is ${press.diamonds()} after ${press.cell.pressedTime.classify()}"
                }

                checkThat(press.inventory.coke.count == COKE_COUNT - OPTIONS.cokePerDiamond) {
                    "${press.inventory.coke.count} coke is left"
                }

                val handler = press.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.EAST)
                    .orElseThrow { AssertionError("The press has no item handler") }

                checkThat(handler.extractItem(DiamondPressInventory.INPUT_SLOT, 1, true).isEmpty) {
                    "Pipes can take the coke out"
                }

                checkThat(handler.extractItem(DiamondPressInventory.OUTPUT_SLOT, 1, true).`is`(Items.DIAMOND)) {
                    "Pipes can't take the diamond out"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 8000, batch = LONG_BATCH)
    @JvmStatic
    fun diamondPressMakesADiamondFromAColdStart(helper: GameTestHelper) {
        val press = helper.placePress()
        val shaft = helper.placePart(8, 9, Eln2Kinetic.PRIMITIVE_STANDARD_IRON_STRAIGHT_JOINT.partInfo)
        val motor = helper.placePart(8, 8, Eln2Kinetic.VARIABLE_SPEED_MOTOR_PART, FacingDirection.SOUTH)
        val source = helper.placePart(10, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.WEST)
        var startTick = 0L
        var maxMotorPower = 0.0

        helper.placePart(9, 8, ELECTRICAL_WIRE_ITEM)
        helper.placePart(7, 8, ELECTRICAL_WIRE_ITEM)
        helper.placePart(6, 8, GROUND_ITEM)
        source.setSourcePotential(240.0)
        checkConnected(motor, shaft)
        helper.setBlock(POSITION.east().above(), Blocks.CHEST)

        val chest = helper.getBlockEntity(POSITION.east().above()) as ChestBlockEntity

        checkThat(press.cell.connections.contains(shaft.cell())) {
            "The shaft is not connected to the press"
        }

        motor.graph().runSuspended {
            motor.cellAs<VariableSpeedMotorCell>().changeSetpoint(Quantity(4.0, REVOLUTION_PER_SECOND))
        }

        helper.startSequence()
            .thenWaitUntil {
                maxMotorPower = maxOf(maxMotorPower, !motor.cellAs<VariableSpeedMotorCell>().inputPower)

                checkThat(press.status == DiamondPressStatus.Pressing) {
                    "The status is ${press.status} at ${press.cell.pressure.classify()}, " +
                        press.cell.capsule.temperature.classify()
                }
            }
            .thenExecute {
                startTick = helper.tick

                LOG.info(
                    "The diamond press started after ${startTick * SECONDS_PER_TICK} s, " +
                        "the motor took at most $maxMotorPower W"
                )
            }
            .thenWaitUntil {
                checkThat(chest.countItem(Items.DIAMOND) == 1) {
                    "The progress is ${press.cell.progress}, the status is ${press.status} with ${press.diamonds()}"
                }
            }
            .thenExecute {
                val duration = (helper.tick - startTick) * SECONDS_PER_TICK

                checkClose(!OPTIONS.pressingTime, duration, 5.0, "Time for one diamond")

                checkThat(!motor.cellAs<VariableSpeedMotorCell>().thermal.thermalBody.temperature < 380.0) {
                    "The motor overheats"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun diamondPressNeedsBothPressureAndHeat(helper: GameTestHelper) {
        val press = helper.placePress()
        val flywheel = helper.placeFlywheel(press)

        press.prepare(0.0)

        helper.startSequence()
            .thenExecuteFor(20) { press.spin(flywheel, SPEED) }
            .thenExecute {
                press.cell.graph.runSuspended {
                    checkThat(!press.cell.pressedTime > 0.5) {
                        "Nothing happens at ${press.cell.pressure.classify()}"
                    }

                    press.cell.pressedTime = Quantity(0.0)
                    press.cell.pressure = Quantity(3.0, GIGA * PASCAL)
                }
            }
            .thenExecuteFor(20) { press.spin(flywheel, 5.0) }
            .thenExecute {
                checkThat(press.status == DiamondPressStatus.LowPressure && !press.cell.pressedTime == 0.0) {
                    "The status without pressure is ${press.status}, pressed for ${press.cell.pressedTime.classify()}"
                }

                press.cell.graph.runSuspended {
                    press.cell.pressure = Quantity(6.0, GIGA * PASCAL)
                    press.cell.capsule.temperature = Quantity(900.0, KELVIN)
                }
            }
            .thenExecuteFor(20) { press.spin(flywheel, SPEED) }
            .thenExecute {
                checkThat(press.status == DiamondPressStatus.Heating && !press.cell.pressedTime == 0.0) {
                    "The status of a cold press is ${press.status}, pressed for ${press.cell.pressedTime.classify()}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 1300, batch = LONG_BATCH)
    @JvmStatic
    fun diamondPressPumpTakesTheRatedTorque(helper: GameTestHelper) {
        val press = helper.placePress(isPowered = false)
        val flywheel = helper.placeFlywheel(press)
        val speed = !OPTIONS.minimumAngularVelocity * 1.02

        press.cell.graph.runSuspended {
            press.cell.pressure = Quantity(4.0, GIGA * PASCAL)
        }

        helper.startSequence()
            .thenExecuteFor(1100) { press.spin(flywheel, speed) }
            .thenExecute {
                val relativePressure = !press.cell.pressure / !OPTIONS.workingPressure

                checkClose(1.02, relativePressure, 0.03, "Pressure at the minimum speed")

                checkClose(
                    !OPTIONS.ratedTorque * relativePressure,
                    press.cell.kinetic.node.coulombFriction - !OPTIONS.node.frictionDescription.coulombFriction,
                    1.0,
                    "Torque of the pump"
                )

                checkThat(press.status == DiamondPressStatus.NoPower) {
                    "The status without electricity is ${press.status}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun diamondPressKeepsAnUnfinishedDiamondWhenSaved(helper: GameTestHelper) {
        val press = helper.placePress(isPowered = false)

        press.prepare(100.0)

        helper.startSequence()
            .thenExecuteAfter(5) {
                val graph = press.cell.graph

                val (tag, pressure) = graph.runSuspended {
                    graph.toNbt() to !press.cell.pressure
                }

                val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
                val cell = restored.getCellByLocator(press.cell.locator) as DiamondPressCell

                checkThat(!cell.pressedTime >= 100.0) { "The restored press was running for ${cell.pressedTime.classify()}" }
                checkClose(pressure, !cell.pressure, 1.0, "Restored pressure")
                checkClose(1850.0, !cell.capsule.temperature, 10.0, "Restored temperature")

                press.load(press.saveWithoutMetadata())

                checkThat(press.inventory.coke.count == COKE_COUNT) {
                    "The restored press has ${press.inventory.coke}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun diamondPressHeaterReachesItsTemperature(helper: GameTestHelper) {
        val heatLoss = !OPTIONS.insulation.conductance * (!OPTIONS.workingTemperature - !STANDARD_TEMPERATURE)
        val opening = OPTIONS.heaterOpening(!OPTIONS.workingTemperature)

        checkThat(!OPTIONS.load.ratedPower * opening > 1.5 * heatLoss) {
            "The heater has ${!OPTIONS.load.ratedPower * opening} W for a loss of $heatLoss W"
        }

        checkClose(0.0, OPTIONS.heaterOpening(!OPTIONS.regulatedTemperature), 1e-9, "Heater above its temperature")

        var pressure = 0.0

        repeat(60000) {
            pressure = OPTIONS.nextPressure(pressure, 60.0, 0.01)
        }

        checkClose(!OPTIONS.reliefPressure, pressure, 1.0, "Pressure at a high speed")

        helper.succeed()
    }
}
