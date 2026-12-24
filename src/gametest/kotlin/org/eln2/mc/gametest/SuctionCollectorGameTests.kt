package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.SuctionCollectorBlockEntity
import org.eln2.mc.common.content.SuctionCollectorStatus
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object SuctionCollectorGameTests {
    private val POSITION = arenaPosition(8, 8)
    private val CHEST = POSITION.north()

    private fun GameTestHelper.placeCollector(isPowered: Boolean = true): SuctionCollectorBlockEntity {
        BlockPos.betweenClosed(POSITION.offset(-7, -1, -7), POSITION.offset(7, -1, 7)).forEach {
            setBlock(it.immutable(), Blocks.STONE)
        }

        val collector = placeCellBlock(
            POSITION, Eln2PowerDevices.SUCTION_COLLECTOR_BLOCK.block.get()
        ) as SuctionCollectorBlockEntity

        if (isPowered) {
            val source = placePart(6, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

            placePart(7, 8, ELECTRICAL_WIRE_ITEM)
            placePart(9, 8, ELECTRICAL_WIRE_ITEM)
            placePart(10, 8, GROUND_ITEM)
            source.setSourcePotential(240.0)
        }

        return collector
    }

    private fun GameTestHelper.placeChest(): ChestBlockEntity {
        setBlock(CHEST, Blocks.CHEST)

        return getBlockEntity(CHEST) as ChestBlockEntity
    }

    private fun GameTestHelper.drop(item: Item, x: Int, z: Int, count: Int = 1): ItemEntity {
        val position = absolutePos(POSITION.offset(x, 0, z))

        val entity = ItemEntity(
            level,
            position.x + 0.5, position.y + 0.1, position.z + 0.5,
            ItemStack(item, count),
            0.0, 0.0, 0.0
        )

        level.addFreshEntity(entity)

        return entity
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun suctionCollectorFillsTheChestBehindIt(helper: GameTestHelper) {
        val collector = helper.placeCollector()
        val chest = helper.placeChest()

        helper.drop(Items.OAK_LOG, 3, 3, 40)
        helper.drop(Items.OAK_LOG, -5, 2, 40)
        helper.drop(Items.WHEAT, 4, -4, 7)
        helper.drop(Items.IRON_INGOT, 0, 6, 3)
        helper.drop(Items.STICK, -4, -5, 1)

        helper.succeedWhen {
            val counts = listOf(Items.OAK_LOG, Items.WHEAT, Items.IRON_INGOT, Items.STICK).map { chest.countItem(it) }

            checkThat(counts == listOf(80, 7, 3, 1)) {
                "The chest contains $counts, the airflow is ${collector.cell.airflow}, the status is ${collector.status}"
            }
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun suctionCollectorLeavesItemsItShouldNotTake(helper: GameTestHelper) {
        val collector = helper.placeCollector()
        val hidden = helper.drop(Items.OAK_LOG, 0, 5)
        val marked = helper.drop(Items.WHEAT, 4, 2)
        val exposed = helper.drop(Items.STICK, -4, 2)

        for (x in -2..2) {
            for (y in 0..3) {
                helper.setBlock(POSITION.offset(x, y, 3), Blocks.GLASS)
            }
        }

        marked.persistentData.putBoolean("PreventRemoteMovement", true)

        helper.startSequence()
            .thenExecuteAfter(120) {
                checkThat(!exposed.isAlive) { "The exposed item was not collected" }
                checkThat(hidden.isAlive) { "The item behind the wall was collected" }
                checkThat(marked.isAlive) { "The marked item was collected" }

                checkThat(collector.inventory.getStackInSlot(0).`is`(Items.STICK)) {
                    "The collector contains ${collector.inventory.getStackInSlot(0)}"
                }

                val handler = collector.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP)
                    .orElseThrow { AssertionError("The collector has no item handler") }

                checkThat(!handler.insertItem(1, ItemStack(Items.STONE), true).isEmpty) {
                    "Pipes can fill the collector"
                }

                checkThat(handler.extractItem(0, 1, true).`is`(Items.STICK)) { "Pipes can't empty the collector" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun suctionCollectorKeepsWhatDoesNotFitOnTheGround(helper: GameTestHelper) {
        val collector = helper.placeCollector()

        for (slot in 0 until SuctionCollectorBlockEntity.SLOT_COUNT) {
            collector.inventory.setStackInSlot(slot, ItemStack(Items.COBBLESTONE, 60))
        }

        val logs = helper.drop(Items.OAK_LOG, 2, 2)
        val cobblestone = helper.drop(Items.COBBLESTONE, 2, 0, 50)

        helper.startSequence()
            .thenExecuteAfter(120) {
                val stored = (0 until SuctionCollectorBlockEntity.SLOT_COUNT).sumOf {
                    collector.inventory.getStackInSlot(it).count
                }

                checkThat(logs.isAlive) { "The log vanished" }

                checkThat(cobblestone.isAlive && cobblestone.item.count + stored == 60 * 9 + 50 && stored == 64 * 9) {
                    "$stored are stored and ${cobblestone.item.count} are left"
                }

                checkThat(collector.status == SuctionCollectorStatus.Full) { "The status is ${collector.status}" }

                val tag = collector.saveWithoutMetadata()

                collector.inventory.setStackInSlot(0, ItemStack.EMPTY)
                collector.load(tag)

                checkThat(collector.inventory.getStackInSlot(0).count == 64) { "The contents were not saved" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    @JvmStatic
    fun suctionCollectorDoesNothingWithoutPower(helper: GameTestHelper) {
        val collector = helper.placeCollector(isPowered = false)
        val item = helper.drop(Items.STICK, 2, 2)
        val position = item.position()

        helper.startSequence()
            .thenExecuteAfter(40) {
                checkThat(item.isAlive && item.position().closerThan(position, 0.3)) {
                    "The item moved to ${item.position()}"
                }

                checkThat(collector.status == SuctionCollectorStatus.NoPower) { "The status is ${collector.status}" }
            }
            .thenSucceed()
    }
}
