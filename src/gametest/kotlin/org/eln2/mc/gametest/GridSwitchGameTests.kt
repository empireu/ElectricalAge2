package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.animal.Cow
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.GridSwitchBlockEntity
import org.eln2.mc.common.content.GridSwitchCell
import org.eln2.mc.common.content.GridSwitchObject
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.VoltageSourceCell
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object GridSwitchGameTests {
    private const val LINE_POTENTIAL = 10000.0
    private const val LOAD_RESISTANCE = 200.0
    private const val LOAD_CURRENT = LINE_POTENTIAL / LOAD_RESISTANCE
    private const val SWITCH_X = 6
    private const val SWITCH_Z = 6

    private fun GameTestHelper.placeGridSwitch(): GridSwitchBlockEntity {
        val position = arenaPosition(SWITCH_X, SWITCH_Z)

        placeBigBlockFacingNorth(position, Eln2PowerDevices.GRID_SWITCH_BLOCK_ITEM.get())

        return getBlockEntity(position) as? GridSwitchBlockEntity
            ?: gameTestFail("Could not place a grid switch at $position")
    }

    private fun <T> GridSwitchBlockEntity.read(reader: (GridSwitchCell) -> T): T = cell.graph.runSuspended {
        reader(cell)
    }

    private fun GridSwitchBlockEntity.current() = read { abs(it.electrical.contacts.current) }

    private fun GameTestHelper.connectLine(gridSwitch: GridSwitchBlockEntity, potential: Double, isLoaded: Boolean) {
        val source = placePart(1, 10, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val input = placePart(2, 10, POWER_INTERFACE)
        val output = placePart(11, 10, POWER_INTERFACE)

        checkConnected(source, input)

        if (isLoaded) {
            checkConnected(placePart(12, 10, GROUND_ITEM), output)
        }

        connectTerminal(gridSwitch, GridSwitchObject.LEFT, input)
        connectTerminal(gridSwitch, GridSwitchObject.RIGHT, output)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.also {
                it.source.potential = potential
                it.resistors.crossResistance = 2.0 * LOAD_RESISTANCE
            }
        }
    }

    private fun GameTestHelper.placeCow(z: Int): Cow {
        val position = arenaPosition(SWITCH_X, z)

        setBlock(position.below(), Blocks.STONE)

        return spawnWithNoFreeWill(EntityType.COW, position)
    }

    private fun GameTestHelper.placeControl(value: Double): Part =
        placePart(SWITCH_X, SWITCH_Z + 1, Eln2Signal.SIGNAL_REFERENCE_PART).also { it.setReference(value) }

    private fun Part.setReference(value: Double) = graph().runSuspended {
        cellAs<SignalReferenceCell>().value = value
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun gridSwitchArcClimbsAndBreaksUnderLoad(helper: GameTestHelper) {
        val gridSwitch = helper.placeGridSwitch()

        helper.connectLine(gridSwitch, LINE_POTENTIAL, true)

        var earlyLength = 0.0
        var initialTemperature = 0.0

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkClose(0.0, gridSwitch.current(), 0.01, "Current through the open switch")
                gridSwitch.cell.toggle()
            }
            .thenExecuteAfter(30) {
                checkClose(LOAD_CURRENT, gridSwitch.current(), 0.5, "Current through the closed switch")
                initialTemperature = gridSwitch.read { !it.thermal.thermalBody.temperature }
                gridSwitch.cell.toggle()
            }
            .thenExecuteAfter(10) {
                earlyLength = gridSwitch.read { it.arc.length }

                checkThat(earlyLength > 0.0) { "Opening the switch under load made no arc" }
                checkThat(gridSwitch.current() > LOAD_CURRENT * 0.5) { "The arc carries almost no current" }
                checkThat(gridSwitch.blockState.getValue(BlockStateProperties.LIT)) { "The arc gives no light" }
            }
            .thenExecuteAfter(20) {
                val length = gridSwitch.read { it.arc.length }

                checkThat(length > earlyLength) { "The arc did not grow, it is $length m long" }
            }
            .thenExecuteAfter(60) {
                gridSwitch.read {
                    checkThat(!it.arc.isBurning) { "The arc still burns with ${it.arc.length} m" }

                    checkThat(!it.thermal.thermalBody.temperature > initialTemperature + 5.0) {
                        "The arc did not heat the contacts"
                    }
                }

                checkClose(0.0, gridSwitch.current(), 0.01, "Current after the arc broke")
                checkThat(!gridSwitch.blockState.getValue(BlockStateProperties.LIT)) { "The light is still on" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun gridSwitchWithoutLoadMakesNoArc(helper: GameTestHelper) {
        val gridSwitch = helper.placeGridSwitch()

        helper.connectLine(gridSwitch, LINE_POTENTIAL, false)
        gridSwitch.cell.toggle()

        helper.startSequence()
            .thenExecuteAfter(30) {
                gridSwitch.cell.toggle()
            }
            .thenExecuteFor(20) {
                checkThat(!gridSwitch.read { it.arc.isBurning }) { "There is an arc without a load" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun gridSwitchArcBreaksEarlyAtALowVoltage(helper: GameTestHelper) {
        val gridSwitch = helper.placeGridSwitch()

        helper.connectLine(gridSwitch, 800.0, true)
        gridSwitch.cell.toggle()

        helper.startSequence()
            .thenExecuteAfter(30) {
                gridSwitch.cell.toggle()
            }
            .thenExecuteAfter(15) {
                checkThat(!gridSwitch.read { it.arc.isBurning }) { "The arc of 800 V still burns" }
                checkClose(0.0, gridSwitch.current(), 0.01, "Current after the arc broke")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun signalControlsTheGridSwitch(helper: GameTestHelper) {
        val gridSwitch = helper.placeGridSwitch()
        val control = helper.placeControl(0.0)

        checkThat(control.cell() in gridSwitch.cell.connections) { "The signal is not connected" }

        helper.startSequence()
            .thenExecuteAfter(10) {
                checkThat(!gridSwitch.cell.toggle()) { "The switch can be turned by hand despite the signal" }
                checkThat(!gridSwitch.read { it.isClosed }) { "The switch is closed at 0 V" }
                control.setReference(80.0)
            }
            .thenExecuteAfter(10) {
                checkThat(gridSwitch.read { it.isClosed }) { "The switch is open at 80 V" }
                control.setReference(50.0)
            }
            .thenExecuteAfter(10) {
                checkThat(gridSwitch.read { it.isClosed }) { "The switch opened at 50 V" }
                control.setReference(20.0)
            }
            .thenExecuteAfter(10) {
                checkThat(!gridSwitch.read { it.isClosed }) { "The switch is closed at 20 V" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun arcHurtsWhoStandsBesideTheGridSwitch(helper: GameTestHelper) {
        val gridSwitch = helper.placeGridSwitch()

        helper.connectLine(gridSwitch, LINE_POTENTIAL, true)
        gridSwitch.cell.toggle()

        val near = helper.placeCow(SWITCH_Z + 1)
        val far = helper.placeCow(SWITCH_Z + 5)
        val initialHealth = far.health

        helper.startSequence()
            .thenExecuteAfter(30) {
                checkThat(near.health == initialHealth) { "The closed switch hurts" }
                gridSwitch.cell.toggle()
            }
            .thenExecuteAfter(20) {
                checkThat(near.health < initialHealth) { "The arc does not hurt" }
                checkThat(far.health == initialHealth) { "The arc hurts from 5 blocks away" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun emptyHandOnAnUpperBlockTurnsTheGridSwitch(helper: GameTestHelper) {
        val gridSwitch = helper.placeGridSwitch()
        val player = helper.makeMockPlayer()
        val upperBlock = helper.absolutePos(arenaPosition(SWITCH_X + 1, SWITCH_Z)).above(1)
        val hit = BlockHitResult(Vec3.atCenterOf(upperBlock), Direction.SOUTH, upperBlock, false)

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY)

        val result = helper.level.getBlockState(upperBlock).use(helper.level, player, InteractionHand.MAIN_HAND, hit)

        checkThat(result != InteractionResult.PASS && result != InteractionResult.FAIL) {
            "Using the switch returned $result"
        }

        checkThat(gridSwitch.read { it.isClosed }) { "The switch did not close" }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun closedGridSwitchStaysClosedWhenSaved(helper: GameTestHelper) {
        val gridSwitch = helper.placeGridSwitch()

        gridSwitch.cell.toggle()

        val tag = gridSwitch.read { it.graph.toNbt() }

        val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
            .getCellByLocator(gridSwitch.cell.locator) as GridSwitchCell

        checkThat(restored.isClosed) { "The switch opened" }
        checkClose(
            !restored.options.closedResistance, restored.electrical.contacts.resistance, 1e-9, "Resistance of the contacts"
        )
        helper.succeed()
    }
}
