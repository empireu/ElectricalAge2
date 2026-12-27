package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MINUS
import org.eln2.mc.MODID
import org.eln2.mc.PLUS
import org.eln2.mc.common.content.battery.IndustrialBatteryBlockEntity
import org.eln2.mc.common.content.modules.Eln2Batteries
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object IndustrialBatteryGameTests {
    private val BLOCK get() = Eln2Batteries.INDUSTRIAL_BATTERY_BLOCK.block.get()

    private fun GameTestHelper.placeBattery(position: BlockPos) =
        placeCellBlock(position, BLOCK) as IndustrialBatteryBlockEntity

    @GameTest(template = ARENA)
    @JvmStatic
    fun industrialBatteriesInARowAddUpTheirPotential(helper: GameTestHelper) {
        val load = helper.placeBulbLoad(5, 4)
        val batteries = (6..10).map { helper.placeBattery(arenaPosition(5, it)) }

        helper.placePart(5, 11, GROUND_ITEM)

        helper.startSequence()
            .thenExecuteAfter(10) {
                val cells = batteries.map { it.cell }

                cells.zipWithNext().forEach { (first, second) ->
                    checkThat(first.connections.contains(second)) { "Two batteries in the row are not connected" }
                }

                cells.first().graph.runSuspended {
                    val potential = cells.sumOf { it.generator.source.potential }

                    checkThat(potential in 245.0..258.0) { "The sources add up to $potential V" }
                    checkClose(potential, abs(load.loadCell.potential), 1.0, "Potential of the load")

                    cells.forEach {
                        checkClose(potential / BULB_RESISTANCE, it.generator.source.current, 0.01, "Current")
                    }
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun industrialBatteriesSideBySideStaySeparate(helper: GameTestHelper) {
        val first = helper.placeBattery(arenaPosition(5, 5))
        val second = helper.placeBattery(arenaPosition(6, 5))

        helper.startSequence()
            .thenExecuteAfter(5) {
                val hasElectricalLink = first.cell.generator.connections.any { it.cell == second.cell }

                checkThat(!hasElectricalLink) { "The batteries are connected at their sides" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun industrialBatteryDrivesALoadThroughItsTerminals(helper: GameTestHelper) {
        val battery = helper.placeBattery(arenaPosition(6, 8))
        val load = helper.placeBulbLoad(11, 4)
        val positive = helper.placePart(10, 5, POWER_INTERFACE)
        val negative = helper.placePart(10, 11, POWER_INTERFACE)

        helper.placePart(11, 11, GROUND_ITEM)
        checkConnected(positive, helper.partAt(11, 5))
        helper.connectTerminal(battery, PLUS, positive)
        helper.connectTerminal(battery, MINUS, negative)

        helper.startSequence()
            .thenExecuteAfter(10) {
                battery.cell.graph.runSuspended {
                    val potential = battery.cell.generator.source.potential
                    val current = battery.cell.generator.source.current

                    checkClose(potential, abs(load.loadCell.potential), 0.5, "Potential of the load")
                    checkClose(potential / BULB_RESISTANCE, current, 0.01, "Current")
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun industrialBatteryKeepsItsStateAsAnItem(helper: GameTestHelper) {
        val position = arenaPosition(5, 5)
        val target = arenaPosition(8, 5)
        val battery = helper.placeBattery(position)
        var expectedCapacity = 0.0

        helper.startSequence()
            .thenExecuteAfter(2) {
                battery.cell.graph.runSuspended {
                    battery.cell.setCharge(0.3)
                    battery.cell.simulation.state = battery.cell.simulation.state.copy(cyclingWear = 1.0)
                    expectedCapacity = battery.cell.simulation.remainingCapacity
                }

                val drops = Block.getDrops(
                    helper.getBlockState(position), helper.level, helper.absolutePos(position), battery
                )

                checkThat(drops.size == 1) { "The battery dropped $drops" }

                val absolute = helper.absolutePos(target)
                val state = BLOCK.defaultBlockState()

                helper.level.setBlockAndUpdate(absolute, state)
                BLOCK.setPlacedBy(helper.level, absolute, state, null, drops.single())
            }
            .thenExecuteAfter(3) {
                val placed = (helper.getBlockEntity(target) as IndustrialBatteryBlockEntity).cell

                placed.graph.runSuspended {
                    checkClose(0.3, placed.simulation.charge, 1e-3, "Charge")
                    checkClose(expectedCapacity, placed.simulation.remainingCapacity, 1e-3, "Remaining capacity")
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun overheatedIndustrialBatteryBurstsAndDamagesItsSurroundings(helper: GameTestHelper) {
        val position = arenaPosition(7, 7)
        val battery = helper.placeBattery(position)
        val body = battery.cell.thermalWire.thermalBody
        val glass = listOf(arenaPosition(8, 7), arenaPosition(6, 7))

        glass.forEach { helper.setBlock(it, Blocks.GLASS) }

        battery.cell.graph.runSuspended {
            battery.cell.simulation.state = battery.cell.simulation.state.copy(water = 0.3)
            body.temperature = Quantity(200.0, CELSIUS)
        }

        helper.startSequence()
            .thenWaitUntil {
                checkThat(helper.getBlockState(position).isAir) { "The battery is still there" }
                checkThat(glass.all { helper.getBlockState(it).isAir }) { "The glass is still there" }
            }
            .thenSucceed()
    }
}
