package org.eln2.mc.gametest

import net.minecraft.commands.arguments.EntityAnchorArgument
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.VOLT
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.foundation.GridCellBlockEntity
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.GridConverterBlockEntity
import org.eln2.mc.common.content.GridConverterCell
import org.eln2.mc.common.content.GridConverterMode
import org.eln2.mc.common.content.GridConverterObject
import org.eln2.mc.common.content.GridConverterStatus
import org.eln2.mc.common.content.HighPowerConverterBlockEntity
import org.eln2.mc.common.content.ResistanceHeaterBlockEntity
import org.eln2.mc.common.content.ScrewdriverScrollable
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.grids.GridTerminalHandle
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection
import org.eln2.mc.pickGameObject
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object GridConverterGameTests {
    private const val PLANT_POTENTIAL = 400.0
    private const val LINE_POTENTIAL = 10000.0
    private const val WORKSHOP_POTENTIAL = 240.0
    private const val INPUT_NEGATIVE = 0
    private const val INPUT_POSITIVE = 1
    private const val OUTPUT_NEGATIVE = 2
    private const val OUTPUT_POSITIVE = 3
    private const val SINGLE_POSITION = 6
    private const val HEAVY_LOAD_RESISTANCE = 1.25

    private fun GameTestHelper.placeGridConverter(x: Int, z: Int): GridConverterBlockEntity {
        val position = arenaPosition(x, z)

        placeBigBlockFacingNorth(position, Eln2PowerDevices.GRID_CONVERTER_BLOCK_ITEM.get())

        return getBlockEntity(position) as? GridConverterBlockEntity
            ?: gameTestFail("Could not place a grid converter at $position")
    }

    private fun GameTestHelper.placeHighPowerConverter(x: Int, z: Int): HighPowerConverterBlockEntity {
        val position = arenaPosition(x, z)

        placeBigBlockFacingNorth(position, Eln2PowerDevices.HIGH_POWER_CONVERTER_BLOCK_ITEM.get())

        return getBlockEntity(position) as? HighPowerConverterBlockEntity
            ?: gameTestFail("Could not place a high-power converter at $position")
    }

    private fun <T> GridConverterBlockEntity.read(reader: (GridConverterCell) -> T): T = cell.graph.runSuspended {
        reader(cell)
    }

    private fun GameTestHelper.powerInput(
        blockEntity: GridCellBlockEntity<*>,
        negativeTerminal: Int,
        positiveTerminal: Int,
        potential: Double
    ): Part {
        val source = placePart(1, 10, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val positive = placePart(2, 10, POWER_INTERFACE)
        val ground = placePart(1, 3, GROUND_ITEM)
        val negative = placePart(2, 3, POWER_INTERFACE)

        checkConnected(source, positive)
        checkConnected(ground, negative)
        connectTerminal(blockEntity, positiveTerminal, positive)
        connectTerminal(blockEntity, negativeTerminal, negative)
        source.setSourcePotential(potential)

        return source
    }

    private fun GameTestHelper.loadOutput(
        blockEntity: GridCellBlockEntity<*>,
        negativeTerminal: Int,
        positiveTerminal: Int
    ): LoadCircuit {
        val load = placeBulbLoad(12, 10)
        val positive = placePart(11, 11, POWER_INTERFACE)
        val ground = placePart(12, 2, GROUND_ITEM)
        val negative = placePart(11, 2, POWER_INTERFACE)

        checkConnected(positive, partAt(12, 11))
        checkConnected(ground, negative)
        connectTerminal(blockEntity, positiveTerminal, positive)
        connectTerminal(blockEntity, negativeTerminal, negative)

        return load
    }

    private fun checkBulbPotential(load: LoadCircuit, expected: Double) = load.load.graph().runSuspended {
        checkClose(expected, abs(load.loadCell.current) * BULB_RESISTANCE, 8.0, "Potential of the bulb")
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun twoGridConvertersCarryPowerAtTenKilovolts(helper: GameTestHelper) {
        val stepUp = helper.placeGridConverter(4, 7)
        val stepDown = helper.placeGridConverter(8, 7)

        stepUp.read { it.regulator.low.setPotential = PLANT_POTENTIAL }
        stepDown.cell.switchMode()

        helper.powerInput(stepUp, GridConverterObject.LOW_NEGATIVE, GridConverterObject.LOW_POSITIVE, PLANT_POTENTIAL)
        helper.connectTerminals(
            stepUp, GridConverterObject.HIGH_NEGATIVE, stepDown, GridConverterObject.HIGH_NEGATIVE
        )
        helper.connectTerminals(
            stepUp, GridConverterObject.HIGH_POSITIVE, stepDown, GridConverterObject.HIGH_POSITIVE
        )

        val load = helper.loadOutput(stepDown, GridConverterObject.LOW_NEGATIVE, GridConverterObject.LOW_POSITIVE)

        helper.startSequence()
            .thenExecuteAfter(120) {
                stepUp.read {
                    checkClose(LINE_POTENTIAL, it.regulator.outputPotential, 200.0, "Potential of the line")
                    checkThat(it.regulator.status == GridConverterStatus.Working) {
                        "The first converter is ${it.regulator.status}"
                    }
                }

                stepDown.read {
                    checkClose(LINE_POTENTIAL, it.regulator.inputPotential, 200.0, "Potential at the other end")
                    checkClose(WORKSHOP_POTENTIAL, it.regulator.outputPotential, 5.0, "Output of the second converter")
                }

                checkBulbPotential(load, WORKSHOP_POTENTIAL)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun gridConverterWithoutCablesStaysCold(helper: GameTestHelper) {
        val converter = helper.placeGridConverter(SINGLE_POSITION, SINGLE_POSITION)
        val initialTemperature = converter.read { !it.thermal.thermalBody.temperature }

        helper.startSequence()
            .thenExecuteAfter(20) {
                converter.cell.switchMode()
            }
            .thenExecuteAfter(20) {
                converter.read {
                    checkClose(initialTemperature, !it.thermal.thermalBody.temperature, 0.5, "Temperature")
                    checkThat(it.regulator.outputPotential.isFinite() && it.regulator.inputPotential.isFinite()) {
                        "The simulation of a converter without cables is broken"
                    }
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun emptyHandOnAnUpperBlockChangesTheDirection(helper: GameTestHelper) {
        val converter = helper.placeGridConverter(SINGLE_POSITION, SINGLE_POSITION)
        val player = helper.makeMockPlayer()
        val upperBlock = helper.absolutePos(arenaPosition(SINGLE_POSITION + 1, SINGLE_POSITION - 1)).above(2)

        val hit = BlockHitResult(Vec3.atCenterOf(upperBlock), Direction.SOUTH, upperBlock, false)

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY)

        val result = helper.level.getBlockState(upperBlock).use(helper.level, player, InteractionHand.MAIN_HAND, hit)

        checkThat(result != InteractionResult.PASS && result != InteractionResult.FAIL) {
            "Using the converter returned $result"
        }

        checkThat(converter.read { it.regulator.mode } == GridConverterMode.StepDown) {
            "The direction did not change"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun gridConverterKeepsItsSettingsWhenSaved(helper: GameTestHelper) {
        val converter = helper.placeGridConverter(SINGLE_POSITION, SINGLE_POSITION)

        converter.cell.switchMode()

        val tag = converter.read {
            it.regulator.low.setPotential = 480.0
            it.regulator.high.setPotential = 6000.0
            it.regulator.high.capacitor.lastPotential = 5000.0
            it.graph.toNbt()
        }

        val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
            .getCellByLocator(converter.cell.locator) as GridConverterCell

        checkThat(restored.regulator.mode == GridConverterMode.StepDown) { "The direction was not saved" }
        checkClose(480.0, restored.regulator.low.setPotential, 1e-6, "Low side")
        checkClose(6000.0, restored.regulator.high.setPotential, 1e-6, "High side")
        checkClose(5000.0, restored.regulator.high.capacitor.lastPotential, 1e-6, "Capacitor")
        helper.succeed()
    }

    private fun GameTestHelper.playerLookingAt(from: BlockPos, target: Vec3): Player {
        val player = makeMockPlayer()
        val absolute = absolutePos(from)

        player.moveTo(absolute.x + 0.5, absolute.y.toDouble(), absolute.z + 0.5, 0.0f, 0.0f)
        player.lookAt(EntityAnchorArgument.Anchor.EYES, target)

        return player
    }

    private fun GameTestHelper.checkPick(blockEntity: GridCellBlockEntity<*>, terminalIndex: Int, from: BlockPos) {
        val terminal = blockEntity.gridTerminalSystem.instances[terminalIndex]
            ?: gameTestFail("Terminal $terminalIndex is missing")

        val attachment = terminal.gridEndpointInfo.attachment
        val player = playerLookingAt(from, Vec3(attachment.x, attachment.y, attachment.z))
        val picked = GridTerminalHandle.pick(level, player)?.terminal

        checkThat(picked === terminal) {
            "Looking at terminal $terminalIndex from $from picks ${picked?.terminalID}"
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everyTerminalOfTheConvertersCanBePicked(helper: GameTestHelper) {
        val gridConverter = helper.placeGridConverter(4, 8)
        val highPowerConverter = helper.placeHighPowerConverter(9, 8)

        helper.checkPick(gridConverter, GridConverterObject.LOW_NEGATIVE, arenaPosition(2, 8))
        helper.checkPick(gridConverter, GridConverterObject.LOW_POSITIVE, arenaPosition(2, 8))
        helper.checkPick(gridConverter, GridConverterObject.HIGH_NEGATIVE, arenaPosition(4, 6))
        helper.checkPick(gridConverter, GridConverterObject.HIGH_POSITIVE, arenaPosition(5, 6))
        helper.checkPick(gridConverter, GridConverterObject.HIGH_NEGATIVE, arenaPosition(3, 9))
        helper.checkPick(gridConverter, GridConverterObject.HIGH_POSITIVE, arenaPosition(6, 9))
        helper.checkPick(highPowerConverter, INPUT_NEGATIVE, arenaPosition(7, 8))
        helper.checkPick(highPowerConverter, INPUT_POSITIVE, arenaPosition(7, 8))
        helper.checkPick(highPowerConverter, OUTPUT_NEGATIVE, arenaPosition(12, 8))
        helper.checkPick(highPowerConverter, OUTPUT_POSITIVE, arenaPosition(12, 8))
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun screwdriverSetsTheSideThatItAimsAt(helper: GameTestHelper) {
        val converter = helper.placeGridConverter(SINGLE_POSITION, SINGLE_POSITION)
        val player = helper.placeServerPlayer(arenaPosition(SINGLE_POSITION, SINGLE_POSITION + 2))
        val lowest = Vec3.atCenterOf(helper.absolutePos(arenaPosition(SINGLE_POSITION, SINGLE_POSITION)))
        val initialLow = converter.read { it.regulator.low.setPotential }
        val initialHigh = converter.read { it.regulator.high.setPotential }

        fun scroll(target: Vec3) {
            player.lookAt(EntityAnchorArgument.Anchor.EYES, target)

            val picked = pickGameObject<ScrewdriverScrollable>(player)?.target
                ?: gameTestFail("The screwdriver does not find the converter")

            picked.scrollScrewdriver(player, -1.0)
        }

        scroll(lowest)
        checkClose(initialLow - 5.0, converter.read { it.regulator.low.setPotential }, 1e-6, "Low side")
        checkClose(initialHigh, converter.read { it.regulator.high.setPotential }, 1e-6, "High side")

        scroll(lowest.add(1.0, 1.0, -1.0))
        checkClose(initialLow - 5.0, converter.read { it.regulator.low.setPotential }, 1e-6, "Low side")
        checkClose(initialHigh - 100.0, converter.read { it.regulator.high.setPotential }, 1e-6, "High side")

        player.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun gridConverterBreaksWhenItsLowSideGetsTooMuch(helper: GameTestHelper) {
        val converter = helper.placeGridConverter(SINGLE_POSITION, SINGLE_POSITION)

        helper.powerInput(converter, GridConverterObject.LOW_NEGATIVE, GridConverterObject.LOW_POSITIVE, 1300.0)

        helper.startSequence()
            .thenExecuteAfter(120) {
                for (x in 0..1) {
                    for (y in 0..2) {
                        for (z in -1..0) {
                            val position = arenaPosition(SINGLE_POSITION + x, SINGLE_POSITION + z).above(y)

                            checkThat(helper.getBlockState(position).isAir) {
                                "The block at $position is still there"
                            }
                        }
                    }
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun highPowerConverterHoldsItsOutput(helper: GameTestHelper) {
        val converter = helper.placeHighPowerConverter(SINGLE_POSITION, SINGLE_POSITION)

        helper.powerInput(converter, INPUT_NEGATIVE, INPUT_POSITIVE, PLANT_POTENTIAL)

        val load = helper.loadOutput(converter, OUTPUT_NEGATIVE, OUTPUT_POSITIVE)

        converter.cell.graph.runSuspended {
            converter.cell.converter.setpointPotential = Quantity(WORKSHOP_POTENTIAL, VOLT)
        }

        helper.startSequence()
            .thenExecuteAfter(80) {
                converter.cell.graph.runSuspended {
                    val source = converter.cell.converter.outputSource

                    checkClose(WORKSHOP_POTENTIAL, source.potential, 5.0, "Output of the converter")
                }

                checkBulbPotential(load, WORKSHOP_POTENTIAL)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun highPowerConverterHoldsItsOutputNearItsRating(helper: GameTestHelper) {
        val converter = helper.placeHighPowerConverter(SINGLE_POSITION, SINGLE_POSITION)

        val rheostat = helper.placeCellBlock(
            arenaPosition(12, 11), Eln2HeatGenerators.RHEOSTAT_BLOCK.block.get()
        ) as ResistanceHeaterBlockEntity

        val positive = helper.placePart(11, 11, POWER_INTERFACE)
        val rheostatGround = helper.placePart(13, 11, GROUND_ITEM)
        val ground = helper.placePart(12, 2, GROUND_ITEM)
        val negative = helper.placePart(11, 2, POWER_INTERFACE)

        checkThat(rheostat.cell.connections.containsAll(listOf(positive.cell(), rheostatGround.cell()))) {
            "The rheostat is not connected on both sides"
        }

        checkConnected(ground, negative)
        helper.powerInput(converter, INPUT_NEGATIVE, INPUT_POSITIVE, PLANT_POTENTIAL)
        helper.connectTerminal(converter, OUTPUT_POSITIVE, positive)
        helper.connectTerminal(converter, OUTPUT_NEGATIVE, negative)

        converter.cell.graph.runSuspended {
            converter.cell.converter.setpointPotential = Quantity(WORKSHOP_POTENTIAL, VOLT)
            rheostat.cell.changeResistance(Quantity(HEAVY_LOAD_RESISTANCE, OHM))
        }

        val expectedPower = WORKSHOP_POTENTIAL * WORKSHOP_POTENTIAL / HEAVY_LOAD_RESISTANCE

        helper.startSequence()
            .thenExecuteAfter(100) {
                converter.cell.graph.runSuspended {
                    val source = converter.cell.converter.outputSource

                    checkClose(WORKSHOP_POTENTIAL, source.potential, 5.0, "Output of the converter")
                    checkClose(expectedPower, source.power, expectedPower * 0.05, "Power of the converter")
                }
            }
            .thenSucceed()
    }
}
