package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.content.battery.BatteryCell
import org.eln2.mc.common.content.battery.PolarBatteryCell
import org.eln2.mc.common.content.modules.Eln2Batteries
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object BatteryGameTests {
    private val BATTERY get() = Eln2Batteries.BATTERY_PART_12V

    private fun GameTestHelper.placeBulbBattery(facing: FacingDirection, x: Int): Pair<Part, LoadCircuit> {
        val load = placeBulbLoad(x, 4)
        val battery = placePart(x, 6, BATTERY, facing)
        placePart(x, 7, GROUND_ITEM)

        checkConnected(battery, partAt(x, 5))

        return Pair(battery, load)
    }

    private fun GameTestHelper.placeShortedBattery(x: Int): Part {
        placePart(x, 4, GROUND_ITEM)
        placePart(x, 5, ELECTRICAL_WIRE_ITEM)
        val battery = placePart(x, 6, BATTERY)
        placePart(x, 7, GROUND_ITEM)

        checkConnected(battery, partAt(x, 5))

        return battery
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun batteryStartsMostlyChargedWithTwelveVoltOpenCircuit(helper: GameTestHelper) {
        val battery = helper.placePart(4, 6, BATTERY)
        helper.placePart(4, 7, GROUND_ITEM)
        val cell = battery.cellAs<PolarBatteryCell>()

        helper.startSequence()
            .thenExecuteAfter(5) {
                battery.graph().runSuspended {
                    checkClose(0.9, cell.simulation.charge, 1e-3, "Initial charge")
                    checkClose(1.0, cell.simulation.remainingCapacity, 1e-3, "Initial capacity")

                    val potential = cell.generator.source.potential

                    checkThat(potential in 12.4..12.7) {
                        "Open circuit potential of a 90 percent charged 12 V battery was $potential"
                    }
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun batteryCurrentIsPotentialOverLoadPlusInternalResistance(helper: GameTestHelper) {
        val (battery, load) = helper.placeBulbBattery(FacingDirection.NORTH, 4)
        val cell = battery.cellAs<PolarBatteryCell>()

        helper.startSequence()
            .thenExecuteAfter(10) {
                battery.graph().runSuspended {
                    val potential = cell.generator.source.potential
                    val totalResistance = BULB_RESISTANCE + cell.simulation.resistance + 2.0 * GROUND_RESISTANCE +
                        ELECTRICAL_WIRE_RESISTANCE

                    val expectedCurrent = potential / totalResistance

                    checkClose(expectedCurrent, abs(load.loadCell.current), expectedCurrent * 0.01, "Load current")

                    checkClose(
                        expectedCurrent * BULB_RESISTANCE,
                        abs(load.loadCell.potential),
                        expectedCurrent * BULB_RESISTANCE * 0.01,
                        "Load potential"
                    )

                    checkClose(
                        expectedCurrent,
                        cell.generator.source.current,
                        expectedCurrent * 0.01,
                        "Source current leaving the battery"
                    )
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun shortCircuitDrainsAndHeatsTheBattery(helper: GameTestHelper) {
        val battery = helper.placeShortedBattery(4)
        val cell = battery.cellAs<PolarBatteryCell>()
        var initialCharge = 0.0
        var initialEnergy = 0.0

        helper.startSequence()
            .thenExecuteAfter(1) {
                battery.graph().runSuspended {
                    initialCharge = cell.simulation.charge
                    initialEnergy = !cell.thermalWire.thermalBody.energy
                }
            }
            .thenExecuteAfter(10) {
                battery.graph().runSuspended {
                    val current = cell.generator.source.current
                    val resistiveHeat = current * current * cell.simulation.resistance * 10.0 * SECONDS_PER_TICK
                    val gain = !cell.thermalWire.thermalBody.energy - initialEnergy

                    checkThat(current in 1000.0..6000.0) { "Short circuit current was $current A" }
                    checkThat(cell.simulation.charge < initialCharge) { "The battery lost no charge" }

                    checkThat(gain in 0.8 * resistiveHeat..3.0 * resistiveHeat) {
                        "The battery gained $gain J, its resistor made about $resistiveHeat J"
                    }
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun voltageSourceAboveBatteryPotentialChargesTheBattery(helper: GameTestHelper) {
        val battery = helper.placePart(4, 7, BATTERY, FacingDirection.SOUTH)
        helper.placePart(4, 6, GROUND_ITEM)
        val wire = helper.placePart(4, 8, ELECTRICAL_WIRE_ITEM)
        val source = helper.placePart(4, 9, VOLTAGE_SOURCE_ITEM, FacingDirection.NORTH)
        val cell = battery.cellAs<PolarBatteryCell>()
        val sourcePotential = 14.0
        var initialCharge = 0.0

        checkConnected(source, wire)
        checkConnected(wire, battery)

        battery.graph().runSuspended {
            cell.setCharge(0.5)
        }

        source.setSourcePotential(sourcePotential)

        helper.startSequence()
            .thenExecuteAfter(5) {
                battery.graph().runSuspended {
                    initialCharge = cell.simulation.charge
                }
            }
            .thenExecuteAfter(200) {
                battery.graph().runSuspended {
                    val expectedCurrent = (sourcePotential - cell.generator.source.potential) / (
                        VOLTAGE_SOURCE_RESISTANCE + ELECTRICAL_WIRE_RESISTANCE + cell.generator.resistor.resistance +
                            GROUND_RESISTANCE
                        )

                    checkClose(
                        -expectedCurrent, cell.generator.source.current, expectedCurrent * 0.05, "Charging current"
                    )

                    checkThat(cell.simulation.charge > initialCharge) { "The battery took no charge" }
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun reversedBatteryDrivesTheOppositePotentialAcrossTheLoad(helper: GameTestHelper) {
        val (forwardBattery, forwardLoad) = helper.placeBulbBattery(FacingDirection.NORTH, 4)
        val (reversedBattery, reversedLoad) = helper.placeBulbBattery(FacingDirection.SOUTH, 9)

        helper.startSequence()
            .thenExecuteAfter(10) {
                forwardBattery.graph().runSuspended {
                    val forwardPotential = forwardLoad.loadCell.potential
                    val reversedPotential = reversedLoad.loadCell.potential

                    checkThat(abs(forwardPotential) > 1.0) {
                        "The load should see most of the battery potential, got $forwardPotential"
                    }

                    checkThat(forwardPotential * reversedPotential < 0.0) {
                        "Load potentials should have opposite signs, got $forwardPotential and $reversedPotential"
                    }

                    checkClose(
                        abs(forwardPotential),
                        abs(reversedPotential),
                        abs(forwardPotential) * 0.01,
                        "Load potential magnitude"
                    )

                    checkThat(forwardBattery.cellAs<PolarBatteryCell>().generator.source.current > 0.0) {
                        "A discharging battery must have positive source current"
                    }

                    checkThat(reversedBattery.cellAs<PolarBatteryCell>().generator.source.current > 0.0) {
                        "A discharging reversed battery must have positive source current"
                    }
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun overheatedBatteryVentsAndThenBursts(helper: GameTestHelper) {
        val battery = helper.placePart(6, 6, BATTERY)
        val cell = battery.cellAs<BatteryCell>()
        val body = cell.thermalWire.thermalBody
        val glass = arenaPosition(7, 6)

        helper.setBlock(glass, Blocks.GLASS)

        battery.graph().runSuspended {
            body.temperature = Quantity(108.0, CELSIUS)
        }

        helper.startSequence()
            .thenExecuteAfter(2) {
                battery.graph().runSuspended {
                    checkThat(cell.simulation.state.water < 1.0) { "The battery lost no water" }
                    checkThat(cell.simulation.remainingCapacity < 1.0) { "The battery lost no capacity" }
                    checkClose(107.0, body.temperature .. CELSIUS, 0.5, "Temperature while boiling")
                    cell.simulation.state = cell.simulation.state.copy(water = 0.5)
                    body.temperature = Quantity(200.0, CELSIUS)
                }

                checkThat(helper.partOrNullAt(arenaPosition(6, 6)) != null) { "The battery burst before it was dry" }
            }
            .thenWaitUntil {
                checkThat(helper.partOrNullAt(arenaPosition(6, 6)) == null) { "The battery is still there" }
                checkThat(helper.getBlockState(glass).isAir) { "The glass next to the battery is still there" }
            }
            .thenSucceed()
    }
}
