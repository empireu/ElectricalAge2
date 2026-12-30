package org.eln2.mc.gametest

import net.minecraft.commands.arguments.EntityAnchorArgument
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.GridPoleBlock
import org.eln2.mc.common.content.GridPoleBlockEntity
import org.eln2.mc.common.content.modules.Eln2Grid
import org.eln2.mc.common.grids.GridTerminalHandle
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object GridPoleGameTests {
    private const val SOURCE_POTENTIAL = 240.0
    private const val RED = 0
    private const val BLUE = 1

    private fun GameTestHelper.placePole(x: Int, z: Int, item: Item, facing: Direction): GridPoleBlockEntity {
        val position = arenaPosition(x, z)

        placeBigBlock(position, item, facing)

        return getBlockEntity(position) as? GridPoleBlockEntity
            ?: gameTestFail("Could not place a pole at $position")
    }

    private val GridPoleBlockEntity.channels get() = (blockState.block as GridPoleBlock).channels

    /**
     * Puts the [player] 2.5 blocks in front of the plate or behind it.
     * */
    private fun lookAtPlate(
        player: ServerPlayer,
        pole: GridPoleBlockEntity,
        terminal: Int,
        side: Double,
        height: Double = 0.0
    ) {
        val plate = pole.channels[terminal].selectionBox.center
        val center = Vec3.atBottomCenterOf(pole.blockPos)
        val target = center.add(
            pole.positiveX.x * plate.x,
            plate.y + height,
            pole.positiveX.z * plate.x
        )

        player.moveTo(
            target.x + pole.positiveZ.x * side * 2.5, center.y, target.z + pole.positiveZ.z * side * 2.5, 0.0f, 0.0f
        )
        player.lookAt(EntityAnchorArgument.Anchor.EYES, target)
    }

    private fun GameTestHelper.checkPlates(player: ServerPlayer, pole: GridPoleBlockEntity) {
        for ((index, terminal) in pole.gridTerminalSystem.instances) {
            for (side in listOf(-1.0, 1.0)) {
                for (height in listOf(-0.1, 0.1)) {
                    lookAtPlate(player, pole, index, side, height)

                    val picked = GridTerminalHandle.pick(level, player)?.terminal

                    checkThat(picked === terminal) {
                        "Looking at plate $index of ${pole.blockState} from $side picks ${picked?.terminalID}"
                    }
                }
            }
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everyColorOfAPoleCanBePickedFromBothSides(helper: GameTestHelper) {
        val player = helper.placeServerPlayer(arenaPosition(8, 8))

        try {
            helper.checkPlates(
                player, helper.placePole(4, 4, Eln2Grid.DOUBLE_GRID_POLE_BLOCK_ITEM.get(), Direction.NORTH)
            )
            helper.checkPlates(
                player, helper.placePole(4, 11, Eln2Grid.DOUBLE_GRID_POLE_BLOCK_ITEM.get(), Direction.EAST)
            )
            helper.checkPlates(
                player, helper.placePole(11, 4, Eln2Grid.LATTICE_TOWER_BLOCK_ITEM.get(), Direction.SOUTH)
            )
            helper.checkPlates(
                player, helper.placePole(11, 11, Eln2Grid.LATTICE_TOWER_BLOCK_ITEM.get(), Direction.WEST)
            )
        }
        finally {
            player.leave()
        }

        helper.succeed()
    }

    private fun GameTestHelper.hangCable(
        player: ServerPlayer,
        first: GridPoleBlockEntity,
        second: GridPoleBlockEntity,
        terminal: Int
    ) {
        player.setItemInHand(
            InteractionHand.MAIN_HAND, ItemStack(Eln2Grid.POWER_GRID_CONNECT_COPPER.item.get(), 64)
        )

        for (pole in listOf(first, second)) {
            lookAtPlate(player, pole, terminal, 1.0)

            val result = player.mainHandItem.use(level, player, InteractionHand.MAIN_HAND)

            player.setItemInHand(InteractionHand.MAIN_HAND, result.`object`)

            checkThat(result.result.consumesAction()) {
                "The cable could not be used on terminal $terminal of $pole"
            }
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun linesOnTheSamePolesStaySeparate(helper: GameTestHelper) {
        val tower = helper.placePole(8, 4, Eln2Grid.LATTICE_TOWER_BLOCK_ITEM.get(), Direction.NORTH)
        val pole = helper.placePole(8, 12, Eln2Grid.DOUBLE_GRID_POLE_BLOCK_ITEM.get(), Direction.NORTH)
        val player = helper.placeServerPlayer(arenaPosition(8, 8))

        try {
            helper.hangCable(player, tower, pole, RED)
            helper.hangCable(player, tower, pole, BLUE)
        }
        finally {
            player.leave()
        }

        val source = helper.placePart(1, 5, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val sourceInterface = helper.placePart(2, 5, POWER_INTERFACE)
        val powered = helper.placeBulbLoad(2, 11)
        val poweredInterface = helper.placePart(3, 12, POWER_INTERFACE)
        val separate = helper.placeBulbLoad(13, 11)
        val separateInterface = helper.placePart(12, 12, POWER_INTERFACE)

        checkConnected(source, sourceInterface)
        checkConnected(poweredInterface, helper.partAt(2, 12))
        checkConnected(separateInterface, helper.partAt(13, 12))
        helper.connectTerminal(tower, RED, sourceInterface)
        helper.connectTerminal(pole, RED, poweredInterface)
        helper.connectTerminal(pole, BLUE, separateInterface)
        source.setSourcePotential(SOURCE_POTENTIAL)

        helper.startSequence()
            .thenExecuteAfter(40) {
                powered.load.graph().runSuspended {
                    val current = SOURCE_POTENTIAL / BULB_RESISTANCE

                    checkClose(current, abs(powered.loadCell.current), 0.05 * current, "Current of the red line")
                    checkClose(0.0, abs(separate.loadCell.current), 1e-3, "Current of the blue line")
                }
            }
            .thenSucceed()
    }
}
