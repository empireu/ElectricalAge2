package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemHandlerHelper
import org.ageseries.libage.data.classify
import org.eln2.mc.MODID
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.processing.ArcFurnaceBlockEntity
import org.eln2.mc.common.content.processing.ArcFurnaceMenu
import org.eln2.mc.common.content.processing.AssemblerBlockEntity
import org.eln2.mc.common.content.processing.AssemblerInventory
import org.eln2.mc.common.content.processing.AssemblerMenu
import org.eln2.mc.common.content.processing.AssemblerStatus
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object AssemblerGameTests {
    private val POSITION = arenaPosition(8, 9)
    private val TABLE = POSITION.north()
    private val OUTPUT = AssemblerInventory.OUTPUT_SLOTS.first

    private val OPTIONS get() = Eln2Processing.ASSEMBLER_OPTIONS

    private fun GameTestHelper.placeAssembler(): AssemblerBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2Processing.ASSEMBLER_BLOCK_ITEM.get())

        return getBlockEntity(POSITION) as? AssemblerBlockEntity
            ?: gameTestFail("Could not place an assembler at $POSITION")
    }

    private fun GameTestHelper.connectSource(assembler: AssemblerBlockEntity) {
        val source = placePart(6, 9, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val wire = placePart(7, 9, ELECTRICAL_WIRE_ITEM)

        placePart(9, 9, ELECTRICAL_WIRE_ITEM)
        placePart(10, 9, GROUND_ITEM)

        checkThat(assembler.cell.connections.contains(wire.cell())) {
            "The assembler is not connected to the wire"
        }

        source.setSourcePotential(240.0)
    }

    private fun AssemblerBlockEntity.memorize(vararg parts: Item?) {
        parts.forEachIndexed { slot, item ->
            inventory.setStackInSlot(slot, item?.let { ItemStack(it) } ?: ItemStack.EMPTY)
        }

        togglePattern()

        checkThat(inventory.hasPattern) {
            "The recipe was not memorized"
        }

        repeat(AssemblerInventory.GRID_SIZE) { inventory.setStackInSlot(it, ItemStack.EMPTY) }
    }

    private fun AssemblerBlockEntity.memorizeTorches() = memorize(Items.COAL, null, null, Items.STICK)

    private fun GameTestHelper.handler(side: Direction): IItemHandler {
        val blockEntity = getBlockEntity(TABLE)
            ?: gameTestFail("There is no table at $TABLE")

        return blockEntity.getCapability(ForgeCapabilities.ITEM_HANDLER, side).resolve().get()
    }

    private fun GameTestHelper.insert(item: Item, count: Int, side: Direction = Direction.WEST) =
        ItemHandlerHelper.insertItemStacked(handler(side), ItemStack(item, count), false).count

    private fun AssemblerBlockEntity.partCounts() = List(AssemblerInventory.GRID_SIZE) {
        inventory.getStackInSlot(it).count
    }

    private fun AssemblerBlockEntity.outputs() = AssemblerInventory.OUTPUT_SLOTS
        .map { inventory.getStackInSlot(it) }
        .filter { !it.isEmpty }

    private fun AssemblerBlockEntity.checkStatus(expected: AssemblerStatus) {
        checkThat(status == expected) {
            "The status is $status instead of $expected, the grid holds ${partCounts()} and the output ${outputs()}"
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun assemblerCraftsAsLongAsThereAreParts(helper: GameTestHelper) {
        val assembler = helper.placeAssembler()

        helper.connectSource(assembler)
        assembler.memorizeTorches()

        checkThat(helper.insert(Items.COAL, 3) == 0 && helper.insert(Items.STICK, 5) == 0) {
            "The assembler did not take all parts"
        }

        val ticksPerProduct = !OPTIONS.energyPerProduct / !OPTIONS.load.ratedPower / SECONDS_PER_TICK

        helper.startSequence()
            .thenExecuteAfter(15) {
                assembler.checkStatus(AssemblerStatus.Working)
                checkClose(!OPTIONS.load.ratedPower, !assembler.cell.inputPower, 50.0, "Power while assembling")
            }
            .thenExecuteAfter((3.0 * ticksPerProduct).toInt() + 15) {
                val torches = assembler.inventory.getStackInSlot(OUTPUT)

                checkThat(torches.`is`(Items.TORCH) && torches.count == 12) {
                    "The output is $torches, power ${assembler.cell.inputPower.classify()}"
                }

                checkThat(assembler.partCounts().sum() == 2) {
                    "The parts left are ${assembler.partCounts()}"
                }

                assembler.checkStatus(AssemblerStatus.MissingParts)
                checkClose(0.0, !assembler.cell.inputPower, 10.0, "Power without parts")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun beltsFeedAndEmptyTheAssembler(helper: GameTestHelper) {
        val assembler = helper.placeAssembler()
        val chestPosition = arenaPosition(11, 8)
        val feed = List(3) { helper.placeBelt(arenaPosition(5 + it, 8), Direction.EAST) }
        val drain = List(2) { helper.placeBelt(arenaPosition(9 + it, 8), Direction.EAST) }

        helper.setBlock(chestPosition, Blocks.CHEST)
        helper.connectSource(assembler)
        assembler.memorizeTorches()

        feed[0].insert(0.5, 0.0, ItemStack(Items.COAL, 4), false)
        feed[1].insert(0.5, 0.0, ItemStack(Items.STICK, 4), false)

        helper.startSequence()
            .thenExecuteFor(250) {
                listOf(feed, drain).forEach { line ->
                    line[0].cell.graph.runSuspended {
                        line.forEach { it.cell.kinetic.node.angularVelocity = 60.0 }
                    }
                }
            }
            .thenExecute {
                val chest = helper.getBlockEntity(chestPosition) as ChestBlockEntity
                val count = chest.countItem(Items.TORCH)

                checkThat(count == 16) {
                    "There are $count torches in the chest, the assembler is ${assembler.status}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun partsAreSpreadEvenly(helper: GameTestHelper) {
        val assembler = helper.placeAssembler()
        val planks = Items.OAK_PLANKS

        assembler.memorize(planks, planks, planks, planks, null, planks, planks, planks, planks)

        checkThat(helper.insert(Items.OAK_PLANKS, 20) == 0) {
            "The planks were not taken"
        }

        val counts = assembler.partCounts()

        checkThat(counts[4] == 0 && counts.sum() == 20 && counts.filterIndexed { i, _ -> i != 4 }.all { it in 2..3 }) {
            "The planks are spread as $counts"
        }

        checkThat(helper.insert(Items.STONE, 5) == 5) {
            "The assembler took stone for a chest"
        }

        checkThat(helper.insert(Items.OAK_PLANKS, 64, Direction.EAST) == 64) {
            "The assembler took parts at the side of the products"
        }

        checkThat(helper.insert(Items.OAK_PLANKS, 64) == 0 && helper.insert(Items.OAK_PLANKS, 64) == 20) {
            "The assembler holds ${assembler.partCounts()}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun otherWoodWorksToo(helper: GameTestHelper) {
        val assembler = helper.placeAssembler()

        assembler.memorize(Items.OAK_PLANKS, null, null, Items.OAK_PLANKS)

        checkThat(helper.insert(Items.BIRCH_PLANKS, 2) == 0) {
            "The assembler did not take birch planks for sticks"
        }

        val products = assembler.inventory.evaluateProducts()

        checkThat(products?.single()?.`is`(Items.STICK) == true) {
            "The products are $products"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun emptyBucketsComeOutToo(helper: GameTestHelper) {
        val assembler = helper.placeAssembler()

        helper.connectSource(assembler)

        assembler.memorize(
            Items.MILK_BUCKET, Items.MILK_BUCKET, Items.MILK_BUCKET,
            Items.SUGAR, Items.EGG, Items.SUGAR,
            Items.WHEAT, Items.WHEAT, Items.WHEAT
        )

        repeat(3) { helper.insert(Items.MILK_BUCKET, 1) }
        helper.insert(Items.SUGAR, 2)
        helper.insert(Items.EGG, 1)
        helper.insert(Items.WHEAT, 3)

        helper.startSequence()
            .thenExecuteAfter(60) {
                val outputs = assembler.outputs()

                val cakes = outputs.filter { it.`is`(Items.CAKE) }.sumOf { it.count }
                val buckets = outputs.filter { it.`is`(Items.BUCKET) }.sumOf { it.count }

                checkThat(cakes == 1 && buckets == 3) {
                    "The outputs are $outputs, the status is ${assembler.status}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun fullOutputStopsTheAssembler(helper: GameTestHelper) {
        val assembler = helper.placeAssembler()

        helper.connectSource(assembler)
        assembler.memorizeTorches()

        AssemblerInventory.OUTPUT_SLOTS.forEach {
            assembler.inventory.setStackInSlot(it, ItemStack(Items.TORCH, 62))
        }

        helper.insert(Items.COAL, 8)
        helper.insert(Items.STICK, 8)

        helper.startSequence()
            .thenExecuteAfter(80) {
                checkThat(assembler.outputs().sumOf { it.count } == 190 && assembler.partCounts().sum() == 14) {
                    "The output holds ${assembler.outputs()} and the grid ${assembler.partCounts()}"
                }

                assembler.checkStatus(AssemblerStatus.OutputFull)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun signalStopsTheAssembler(helper: GameTestHelper) {
        val assembler = helper.placeAssembler()
        val reference = helper.placePart(8, 10, Eln2Signal.SIGNAL_REFERENCE_PART)
        val referenceCell = reference.cellAs<SignalReferenceCell>()

        helper.connectSource(assembler)
        assembler.memorizeTorches()
        helper.insert(Items.COAL, 8)
        helper.insert(Items.STICK, 8)

        helper.startSequence()
            .thenExecuteAfter(60) {
                assembler.checkStatus(AssemblerStatus.SwitchedOff)

                checkThat(assembler.outputs().isEmpty()) {
                    "The assembler made ${assembler.outputs()} while it was switched off"
                }

                reference.graph().runSuspended { referenceCell.value = 100.0 }
            }
            .thenExecuteAfter(50) {
                checkThat(assembler.outputs().isNotEmpty()) {
                    "The assembler made nothing, its status is ${assembler.status}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun assemblerContentsAreRestored(helper: GameTestHelper) {
        val assembler = helper.placeAssembler()

        assembler.memorizeTorches()
        helper.insert(Items.COAL, 7)
        assembler.inventory.setStackInSlot(OUTPUT, ItemStack(Items.TORCH, 9))

        val restored = AssemblerBlockEntity(assembler.blockPos, assembler.blockState)

        restored.load(assembler.saveWithFullMetadata())

        checkThat(restored.inventory.hasPattern && restored.partCounts() == assembler.partCounts()) {
            "The parts are ${restored.partCounts()}"
        }

        checkThat(restored.inventory.getStackInSlot(OUTPUT).count == 9) {
            "The output is ${restored.outputs()}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    @JvmStatic
    fun assemblerMenuMovesStacksWithoutTouchingTheRecipe(helper: GameTestHelper) {
        val assembler = helper.placeAssembler()
        val player = helper.makeMockPlayer()
        val menu = AssemblerMenu(assembler, 1, player.inventory)

        assembler.inventory.setStackInSlot(0, ItemStack(Items.COAL))
        assembler.inventory.setStackInSlot(3, ItemStack(Items.STICK))

        checkThat(menu.clickMenuButton(player, AssemblerMenu.TOGGLE_BUTTON) && assembler.inventory.hasPattern) {
            "The button did not memorize the recipe"
        }

        player.inventory.setItem(9, ItemStack(Items.COAL, 10))
        menu.quickMoveStack(player, AssemblerMenu.FIRST_PLAYER_SLOT)

        checkThat(assembler.partCounts()[0] == 11 && player.inventory.getItem(9).isEmpty) {
            "The grid holds ${assembler.partCounts()} and the player ${player.inventory.getItem(9)}"
        }

        checkThat(assembler.inventory.pattern.getStackInSlot(0).count == 1) {
            "The recipe changed to ${assembler.inventory.pattern.getStackInSlot(0)}"
        }

        assembler.inventory.setStackInSlot(OUTPUT, ItemStack(Items.TORCH, 12))
        menu.quickMoveStack(player, OUTPUT)

        checkThat(player.inventory.countItem(Items.TORCH) == 12 && assembler.outputs().isEmpty()) {
            "The player got ${player.inventory.countItem(Items.TORCH)} torches"
        }

        menu.clickMenuButton(player, AssemblerMenu.TOGGLE_BUTTON)

        checkThat(!assembler.inventory.hasPattern) {
            "The button did not clear the recipe"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun shiftClickRespectsTheLimitOfASlot(helper: GameTestHelper) {
        val assembler = helper.placeAssembler()
        val player = helper.makeMockPlayer()
        val menu = AssemblerMenu(assembler, 1, player.inventory)

        fun shiftClick(count: Int): List<Int> {
            player.inventory.setItem(9, ItemStack(Items.COAL, count))
            menu.quickMoveStack(player, AssemblerMenu.FIRST_PLAYER_SLOT)

            return assembler.partCounts().filter { it > 0 }
        }

        val spread = shiftClick(40)

        checkThat(spread == listOf(16, 16, 8) && player.inventory.getItem(9).isEmpty) {
            "40 pieces of coal went into the grid as $spread, the player keeps ${player.inventory.getItem(9)}"
        }

        repeat(AssemblerInventory.GRID_SIZE) {
            assembler.inventory.setStackInSlot(it, ItemStack.EMPTY)
        }

        assembler.inventory.setStackInSlot(0, ItemStack(Items.COAL))
        assembler.inventory.setStackInSlot(3, ItemStack(Items.STICK))
        menu.clickMenuButton(player, AssemblerMenu.TOGGLE_BUTTON)
        assembler.inventory.setStackInSlot(0, ItemStack.EMPTY)

        val memorized = shiftClick(40)

        checkThat(memorized == listOf(16, 1) && player.inventory.getItem(9).count == 24) {
            "The grid holds $memorized and the player keeps ${player.inventory.getItem(9)}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun toppingUpAStackByShiftClickIsNoticed(helper: GameTestHelper) {
        placeFurnaceWithPartialCharge(helper) { furnace, topUp ->
            helper.startSequence()
                .thenExecuteAfter(5) {
                    checkThat(!furnace.cell.isCharged) {
                        "Four ingots are already enough"
                    }

                    topUp()
                }
                .thenExecuteAfter(5) {
                    checkThat(furnace.cell.isCharged) {
                        "The furnace did not notice the new ingots, it holds ${furnace.inventory.inputs}"
                    }
                }
                .thenSucceed()
        }
    }

    private fun placeFurnaceWithPartialCharge(
        helper: GameTestHelper,
        action: (ArcFurnaceBlockEntity, () -> Unit) -> Unit
    ) {
        val position = arenaPosition(8, 10)

        helper.placeBigBlockFacingNorth(position, Eln2Processing.ARC_FURNACE_BLOCK_ITEM.get())

        val furnace = helper.getBlockEntity(position) as ArcFurnaceBlockEntity
        val player = helper.makeMockPlayer()
        val menu = ArcFurnaceMenu(furnace, 1, player.inventory)

        furnace.inventory.setStackInSlot(0, ItemStack(Items.IRON_INGOT, 4))
        furnace.inventory.setStackInSlot(1, ItemStack(Eln2Ingredients.COKE.get()))

        repeat(3) {
            furnace.inventory.setStackInSlot(4 + it, ItemStack(Eln2Processing.GRAPHITE_ELECTRODE.get()))
        }

        action(furnace) {
            player.inventory.setItem(9, ItemStack(Items.IRON_INGOT, 4))
            menu.quickMoveStack(player, furnace.inventory.slots)
        }
    }
}
