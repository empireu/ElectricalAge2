package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HopperBlock
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraft.world.level.block.entity.HopperBlockEntity
import net.minecraft.world.phys.AABB
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.ConveyorBeltBlockEntity
import org.eln2.mc.common.content.ConveyorTrack
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.SortingBeltBlockEntity
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.PI
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object ConveyorBeltGameTests {
    private const val SPEED = 50.0
    private const val TRAVEL_PER_TICK = SPEED / (2.0 * PI) * 0.125 * SECONDS_PER_TICK

    private fun GameTestHelper.placeBelt(
        position: BlockPos,
        facing: Direction = Direction.NORTH,
        block: Block = Eln2Kinetic.CONVEYOR_BELT_BLOCK.block.get()
    ): ConveyorBeltBlockEntity {
        val absolute = absolutePos(position)

        setBlock(position, block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing))
        block.setPlacedBy(level, absolute, level.getBlockState(absolute), makeMockPlayer(), ItemStack.EMPTY)

        return getBlockEntity(position) as? ConveyorBeltBlockEntity
            ?: gameTestFail("There is no belt at $position")
    }

    private fun GameTestHelper.placeLine(length: Int, x: Int = 8, startZ: Int = 12) = List(length) {
        placeBelt(arenaPosition(x, startZ - it))
    }

    private fun GameTestHelper.placeDrive(belt: ConveyorBeltBlockEntity, x: Int, z: Int): Part {
        val flywheel = placePart(x, z, Eln2Kinetic.IRON_FLYWHEEL_PART, FacingDirection.EAST)

        checkThat(belt.cell.connections.contains(flywheel.cell())) {
            "The flywheel is not connected to the belt"
        }

        return flywheel
    }

    private fun Part.spin(angularVelocity: Double) = graph().runSuspended {
        cellAs<FlywheelCell>().kinetic.node.angularVelocity = angularVelocity
    }

    private fun ConveyorBeltBlockEntity.put(item: Item, count: Int = 1, side: Direction = Direction.UP): ItemStack {
        val handler = getCapability(ForgeCapabilities.ITEM_HANDLER, side).resolve().get()

        return handler.insertItem(0, ItemStack(item, count), false)
    }

    private fun ConveyorBeltBlockEntity.speed() = cell.graph.runSuspended { cell.kinetic.node.angularVelocity }

    private fun List<ConveyorBeltBlockEntity>.countItems() = sumOf { belt -> belt.track.items.sumOf { it.stack.count } }

    private fun GameTestHelper.chestAt(position: BlockPos) = getBlockEntity(position) as ChestBlockEntity

    private fun GameTestHelper.droppedItems(item: Item): Int {
        val arena = AABB(absolutePos(BlockPos.ZERO), absolutePos(BlockPos(16, 8, 16)))

        return level.getEntitiesOfClass(ItemEntity::class.java, arena) { it.item.`is`(item) }.sumOf { it.item.count }
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun beltsCarryItemsIntoAChest(helper: GameTestHelper) {
        val chestPosition = arenaPosition(8, 7)

        helper.setBlock(chestPosition, Blocks.CHEST)

        val belts = helper.placeLine(5)
        val drive = helper.placeDrive(belts[2], 7, 10)

        checkThat(belts[0].put(Items.IRON_INGOT, 40).isEmpty) {
            "The belt did not accept the ingots"
        }

        drive.spin(SPEED)

        helper.startSequence()
            .thenExecuteAfter(20) {
                val speeds = belts.map { it.speed() }

                speeds.forEach { checkClose(SPEED, it, 0.05 * SPEED, "Belt speed") }

                val position = belts.withIndex()
                    .first { (_, belt) -> belt.track.items.isNotEmpty() }
                    .let { (index, belt) -> index + belt.track.items.first().position }

                checkClose(0.5 + 20 * TRAVEL_PER_TICK, position, 0.15, "Distance of the ingots")
            }
            .thenExecuteAfter(100) {
                checkThat(belts.countItems() == 0) {
                    "There are still ${belts.countItems()} ingots on the belts"
                }

                val count = helper.chestAt(chestPosition).countItem(Items.IRON_INGOT)

                checkThat(count == 40) {
                    "There are $count ingots in the chest"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun beltsRunBackwards(helper: GameTestHelper) {
        val chestPosition = arenaPosition(8, 13)

        helper.setBlock(chestPosition, Blocks.CHEST)

        val belts = helper.placeLine(3)
        val drive = helper.placeDrive(belts[1], 7, 11)

        belts[2].put(Items.GOLD_INGOT, 5)
        drive.spin(-SPEED)

        helper.startSequence()
            .thenExecuteAfter(100) {
                val count = helper.chestAt(chestPosition).countItem(Items.GOLD_INGOT)

                checkThat(count == 5) {
                    "There are $count ingots in the chest"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun itemsTurnCornersAndTheDriveDoesToo(helper: GameTestHelper) {
        val chestPosition = arenaPosition(12, 9)

        helper.setBlock(chestPosition, Blocks.CHEST)

        val first = List(3) { helper.placeBelt(arenaPosition(8, 12 - it)) }
        val second = List(4) { helper.placeBelt(arenaPosition(8 + it, 9), Direction.EAST) }
        val drive = helper.placeDrive(first[0], 7, 12)

        first[0].put(Items.COPPER_INGOT, 7)
        drive.spin(SPEED)

        helper.startSequence()
            .thenExecuteAfter(20) {
                (first + second).forEach {
                    checkClose(SPEED, it.speed(), 0.05 * SPEED, "Speed of a belt around the corner")
                }
            }
            .thenExecuteAfter(160) {
                val count = helper.chestAt(chestPosition).countItem(Items.COPPER_INGOT)

                checkThat(count == 7) {
                    "There are $count ingots in the chest and ${(first + second).countItems()} on the belts"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun ringOfBeltsKeepsItsItems(helper: GameTestHelper) {
        val belts = listOf(
            Triple(8, 10, Direction.NORTH), Triple(8, 9, Direction.NORTH),
            Triple(8, 8, Direction.EAST), Triple(9, 8, Direction.EAST),
            Triple(10, 8, Direction.SOUTH), Triple(10, 9, Direction.SOUTH),
            Triple(10, 10, Direction.WEST), Triple(9, 10, Direction.WEST)
        ).map { (x, z, facing) -> helper.placeBelt(arenaPosition(x, z), facing) }

        val drive = helper.placeDrive(belts[1], 7, 9)
        val items = listOf(Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT, Items.DIAMOND)

        items.forEachIndexed { index, item -> belts[index * 2].put(item, 10 + index) }
        drive.spin(SPEED)

        val total = belts.countItems()

        helper.startSequence()
            .thenExecuteFor(400) {
                checkThat(belts.countItems() == total) {
                    "The ring holds ${belts.countItems()} items instead of $total"
                }
            }
            .thenExecute {
                belts.forEach { belt ->
                    checkThat(belt.speed() > 0.5 * SPEED) {
                        "The ring slowed down to ${belt.speed()} rad/s"
                    }
                }

                checkThat(belts.sumOf { it.track.items.size } == items.size) {
                    "There are ${belts.sumOf { it.track.items.size }} stacks in the ring"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun blockedItemsQueueUpAndMoveOnLater(helper: GameTestHelper) {
        val wall = arenaPosition(8, 9)

        helper.setBlock(wall, Blocks.STONE)

        val belts = helper.placeLine(3)
        val drive = helper.placeDrive(belts[1], 7, 11)
        val items = listOf(Items.IRON_INGOT, Items.GOLD_INGOT, Items.COPPER_INGOT, Items.DIAMOND, Items.EMERALD)
        val remaining = ArrayDeque(items)

        drive.spin(SPEED)

        helper.startSequence()
            .thenExecuteFor(150) {
                if (remaining.isNotEmpty() && belts[0].put(remaining.first()).isEmpty) {
                    remaining.removeFirst()
                }

                drive.spin(SPEED)
            }
            .thenExecute {
                val positions = belts.flatMapIndexed { index, belt -> belt.track.items.map { index + it.position } }

                checkThat(remaining.isEmpty() && positions.size == items.size) {
                    "There are ${positions.size} stacks on the belts"
                }

                positions.zipWithNext().forEach { (first, second) ->
                    checkClose(ConveyorTrack.SPACING, second - first, 1e-3, "Distance in the queue")
                }

                checkClose(2.8, positions.last(), 1e-3, "Position of the first stack")
                helper.setBlock(wall, Blocks.AIR)
            }
            .thenExecuteAfter(100) {
                checkThat(belts.countItems() == 0) {
                    "There are still ${belts.countItems()} items on the belts"
                }

                items.forEach { item ->
                    checkThat(helper.droppedItems(item) == 1) {
                        "$item did not fall off the end"
                    }
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun itemsFallOntoALowerBelt(helper: GameTestHelper) {
        val upper = List(2) { helper.placeBelt(arenaPosition(8, 11 - it).above(2)) }
        val lower = List(3) { helper.placeBelt(arenaPosition(8, 9 - it)) }

        upper[0].put(Items.IRON_INGOT, 3)

        fun spin(belt: ConveyorBeltBlockEntity) = belt.cell.graph.runSuspended {
            belt.cell.kinetic.node.angularVelocity = SPEED
        }

        helper.startSequence()
            .thenExecuteFor(70) {
                spin(upper[0])
            }
            .thenExecute {
                checkThat(upper.countItems() == 0 && lower.countItems() == 3) {
                    "There are ${upper.countItems()} ingots above, ${lower.countItems()} below and " +
                        "${helper.droppedItems(Items.IRON_INGOT)} on the floor"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun hopperFillsAStandingBelt(helper: GameTestHelper) {
        val position = arenaPosition(8, 8)
        val belt = helper.placeBelt(position)

        helper.setBlock(position.above(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN))

        val hopper = helper.getBlockEntity(position.above()) as HopperBlockEntity

        hopper.setItem(0, ItemStack(Items.COAL, 12))

        helper.startSequence()
            .thenExecuteAfter(120) {
                val items = belt.track.items

                checkThat(items.size == 1 && items[0].stack.count == 12) {
                    "The belt holds ${items.map { it.stack }} and the hopper ${hopper.getItem(0)}"
                }

                checkThat(!belt.put(Items.DIAMOND).isEmpty) {
                    "A diamond was put in the same place as the coal"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun creaturesRideAtTheSpeedOfTheBelt(helper: GameTestHelper) {
        val belts = helper.placeLine(9, startZ = 13)
        val drive = helper.placeDrive(belts[4], 7, 9)
        val pig = helper.spawnWithNoFreeWill(EntityType.PIG, arenaPosition(8, 12).above())
        var start = 0.0

        helper.startSequence()
            .thenExecuteFor(30) {
                drive.spin(SPEED)
            }
            .thenExecute {
                start = pig.z
            }
            .thenExecuteFor(40) {
                drive.spin(SPEED)
            }
            .thenExecute {
                checkClose(-40 * TRAVEL_PER_TICK, pig.z - start, 0.25, "Distance the pig rode")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun loadedBeltsAreHarderToTurn(helper: GameTestHelper) {
        val belts = helper.placeLine(6)

        fun friction() = belts[0].cell.graph.runSuspended {
            belts.sumOf { it.cell.kinetic.node.coulombFriction }
        }

        var empty = 0.0

        helper.startSequence()
            .thenExecuteAfter(5) {
                empty = friction()
                belts.forEach { it.put(Items.IRON_INGOT, 64) }
            }
            .thenExecuteAfter(5) {
                val options = Eln2Kinetic.CONVEYOR_BELT_OPTIONS

                checkClose(empty + belts.size * !options.torquePerStack, friction(), 1e-6, "Friction of the loaded belts")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun beltContentsAreRestored(helper: GameTestHelper) {
        val belt = helper.placeBelt(arenaPosition(8, 8))

        belt.put(Items.IRON_INGOT, 21)
        belt.put(Items.DIAMOND, 3, Direction.SOUTH)

        val tag = belt.saveWithFullMetadata()
        val restored = ConveyorBeltBlockEntity(belt.blockPos, belt.blockState)

        restored.load(tag)

        val expected = belt.track.items.map { Triple(it.stack.item, it.stack.count, it.position) }
        val actual = restored.track.items.map { Triple(it.stack.item, it.stack.count, it.position) }

        checkThat(expected.size == 2 && expected == actual) {
            "Expected $expected, got $actual"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun brokenBeltDropsItsItems(helper: GameTestHelper) {
        val position = arenaPosition(8, 8)
        val belt = helper.placeBelt(position)

        belt.put(Items.IRON_INGOT, 21)
        helper.setBlock(position, Blocks.AIR)

        val count = helper.droppedItems(Items.IRON_INGOT)

        checkThat(count == 21) {
            "$count ingots were dropped"
        }

        helper.succeed()
    }

    private class SortingLine(helper: GameTestHelper) {
        val belts = listOf(
            helper.placeBelt(arenaPosition(8, 11)),
            helper.placeBelt(arenaPosition(8, 10), block = Eln2Kinetic.SORTING_BELT_BLOCK.block.get()),
            helper.placeBelt(arenaPosition(8, 9))
        )

        val sorter = belts[1] as SortingBeltBlockEntity
        val drive = helper.placeDrive(belts[0], 7, 11)
        val iron = ItemStack(Items.IRON_INGOT)
        val gold = ItemStack(Items.GOLD_INGOT)

        init {
            sorter.changeFilter(gold)
        }
    }

    private fun GameTestHelper.checkChest(position: BlockPos, item: Item, expected: Int) {
        val chest = chestAt(position)
        val total = (0 until chest.containerSize).sumOf { chest.getItem(it).count }

        checkThat(chest.countItem(item) == expected && total == expected) {
            "The chest at $position holds ${chest.countItem(item)} of $total items, expected $expected $item"
        }
    }

    private fun sortsInto(helper: GameTestHelper, sideX: Int, speed: Double, receiver: () -> Unit) {
        val line = SortingLine(helper)
        val end = arenaPosition(8, 8)
        val side = arenaPosition(sideX, 10)
        val remaining = ArrayDeque(List(8) { if (it % 2 == 0) line.gold else line.iron })

        helper.setBlock(end, Blocks.CHEST)
        receiver()

        helper.startSequence()
            .thenExecuteFor(250) {
                line.drive.spin(speed)

                if (remaining.isNotEmpty() && line.belts[0].put(remaining.first().item).isEmpty) {
                    remaining.removeFirst()
                }
            }
            .thenExecute {
                checkThat(line.belts.countItems() == 0) {
                    "There are still ${line.belts.countItems()} items on the belts"
                }

                helper.checkChest(end, Items.IRON_INGOT, 4)
                helper.checkChest(side, Items.GOLD_INGOT, 4)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun sortingBeltSortsToTheRight(helper: GameTestHelper) = sortsInto(helper, 9, SPEED) {
        helper.setBlock(arenaPosition(9, 10), Blocks.CHEST)
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun sortingBeltFindsTheChestOnTheLeft(helper: GameTestHelper) = sortsInto(helper, 7, SPEED) {
        helper.setBlock(arenaPosition(7, 10), Blocks.CHEST)
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun sortingBeltSortsOntoAnotherBelt(helper: GameTestHelper) = sortsInto(helper, 11, SPEED) {
        helper.placeBelt(arenaPosition(9, 10), Direction.EAST)
        helper.placeBelt(arenaPosition(10, 10), Direction.EAST)
        helper.setBlock(arenaPosition(11, 10), Blocks.CHEST)
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun sortingBeltWaitsForSpaceAtItsSide(helper: GameTestHelper) {
        val line = SortingLine(helper)
        val wall = arenaPosition(9, 10)

        helper.setBlock(wall, Blocks.STONE)
        line.sorter.put(Items.GOLD_INGOT, 3)

        helper.startSequence()
            .thenExecuteFor(60) {
                line.drive.spin(SPEED)
            }
            .thenExecute {
                val item = line.sorter.track.items.single()

                checkClose(0.5, item.position, 1e-3, "Position of the waiting stack")
                checkClose(0.3, item.offset, 1e-3, "Distance of the waiting stack from the middle")
                helper.setBlock(wall, Blocks.AIR)
            }
            .thenExecuteFor(40) {
                line.drive.spin(SPEED)
            }
            .thenExecute {
                checkThat(helper.droppedItems(Items.GOLD_INGOT) == 3) {
                    "${helper.droppedItems(Items.GOLD_INGOT)} ingots were dropped"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun sortingBeltRemembersItsFilter(helper: GameTestHelper) {
        val line = SortingLine(helper)
        val restored = SortingBeltBlockEntity(line.sorter.blockPos, line.sorter.blockState)

        restored.load(line.sorter.saveWithFullMetadata())

        checkThat(ItemStack.isSameItem(restored.filter, line.gold)) {
            "The filter is ${restored.filter}"
        }

        line.sorter.changeFilter(ItemStack.EMPTY)

        checkThat(line.sorter.filter.isEmpty) {
            "The filter was not cleared"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun shaftDoesNotTurnABeltFromItsEnd(helper: GameTestHelper) {
        val belt = helper.placeBelt(arenaPosition(8, 8))
        val flywheel = helper.placePart(8, 7, Eln2Kinetic.IRON_FLYWHEEL_PART)

        checkThat(!belt.cell.connections.contains(flywheel.cell())) {
            "The flywheel is connected to the end of the belt"
        }

        checkThat(abs(belt.speed()) < 1e-9) {
            "The belt moves"
        }

        helper.succeed()
    }
}
