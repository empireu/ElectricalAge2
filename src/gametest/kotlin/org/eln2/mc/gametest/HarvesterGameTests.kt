package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.CropBlock
import net.minecraft.world.level.block.FarmBlock
import net.minecraft.world.level.block.NetherWartBlock
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.HarvesterBlockEntity
import org.eln2.mc.common.content.HarvesterCell
import org.eln2.mc.common.content.HarvesterField
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.parts.foundation.Part
import kotlin.math.PI

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object HarvesterGameTests {
    private val POSITION = arenaPosition(8, 8)
    private const val SPEED = 104.72

    private val OPTIONS get() = Eln2Kinetic.HARVESTER_OPTIONS

    private fun GameTestHelper.placeHarvester(): HarvesterBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2Kinetic.HARVESTER_BLOCK_ITEM.get())

        return getBlockEntity(POSITION) as? HarvesterBlockEntity
            ?: gameTestFail("Could not place a harvester at $POSITION")
    }

    private fun GameTestHelper.placeFlywheel(harvester: HarvesterBlockEntity): Part {
        val flywheel = placePart(POSITION.north(), Eln2Kinetic.IRON_FLYWHEEL_PART)

        checkThat(harvester.cell.connections.contains(flywheel.cell())) {
            "The flywheel is not connected to the harvester"
        }

        return flywheel
    }

    private fun HarvesterBlockEntity.spin(flywheel: Part, speed: Double) = cell.graph.runSuspended {
        flywheel.cellAs<FlywheelCell>().kinetic.node.angularVelocity = speed
    }

    private fun GameTestHelper.plant(position: BlockPos, crop: BlockState, soil: Block = Blocks.FARMLAND) {
        val soilState = soil.defaultBlockState()

        setBlock(position.below(), if (soil == Blocks.FARMLAND) soilState.setValue(FarmBlock.MOISTURE, 7) else soilState)
        setBlock(position, crop)
    }

    private fun wheat(age: Int) = Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, age)

    private fun HarvesterBlockEntity.count(stack: ItemStack) = container.countItem(stack.item)

    @GameTest(template = ARENA)
    @JvmStatic
    fun boomPassesEveryPlaceOncePerHalfTurn(helper: GameTestHelper) {
        val field = HarvesterField(OPTIONS.radius)

        for (direction in arrayOf(1.0, -1.0)) {
            val steps = 200
            val displacement = direction * PI / steps
            val counts = HashMap<BlockPos, Int>()

            repeat(steps) { step ->
                field.findPassed((0.3 + step * displacement).mod(2.0 * PI), displacement).forEach {
                    counts.merge(it, 1, Int::plus)
                }
            }

            checkThat(counts.size == field.spots.size && counts.values.all { it == 1 }) {
                "In half a turn, the boom passed ${counts.size} of ${field.spots.size} places, " +
                    "some of them ${counts.values.max()} times"
            }
        }

        checkThat(field.findPassed(1.0, 4.0).size == field.spots.size) {
            "A fast boom skips places"
        }

        checkThat(field.findPassed(-0.01, 0.02).all { it.z == 0 } && field.findPassed(-0.01, 0.02).size == 10) {
            "The boom passes ${field.findPassed(-0.01, 0.02)} when it points east"
        }

        checkThat(field.findPassed(0.5 * PI - 0.01, 0.02).all { it.x == 0 }) {
            "The boom passes ${field.findPassed(0.5 * PI - 0.01, 0.02)} when it points north"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun harvesterCutsAndReplantsRipeCrops(helper: GameTestHelper) {
        val ripe = listOf(POSITION.offset(2, 0, 1), POSITION.offset(-3, 0, 2), POSITION.offset(5, 0, 1))
        val young = POSITION.offset(-2, 0, -2)
        val outside = POSITION.offset(5, 0, 5)
        val wart = POSITION.offset(3, 0, -3)
        val melon = POSITION.offset(-4, 0, -1)
        val carrots = POSITION.offset(1, 0, 4)

        ripe.forEach { helper.plant(it, wheat(7)) }
        helper.plant(young, wheat(3))
        helper.plant(outside, wheat(7))
        helper.plant(carrots, Blocks.CARROTS.defaultBlockState().setValue(CropBlock.AGE, 7))
        helper.plant(wart, Blocks.NETHER_WART.defaultBlockState().setValue(NetherWartBlock.AGE, 3), Blocks.SOUL_SAND)
        helper.setBlock(melon, Blocks.MELON)

        val harvester = helper.placeHarvester()
        val flywheel = helper.placeFlywheel(harvester)

        fun age(position: BlockPos) = helper.getBlockState(position).getValue(CropBlock.AGE)

        helper.startSequence()
            .thenExecuteAfter(20) {
                checkThat(ripe.all { age(it) == 7 }) {
                    "The harvester works without power"
                }

                harvester.spin(flywheel, SPEED)
            }
            .thenExecuteAfter(60) {
                checkThat(ripe.all { age(it) < 7 }) {
                    "Ripe wheat was not harvested, the ages are ${ripe.map { age(it) }}"
                }

                checkThat(age(young) >= 3 && age(outside) == 7) {
                    "The harvester cut wheat that is young or out of its reach"
                }

                checkThat(age(carrots) < 7 && harvester.count(ItemStack(Items.CARROT)) > 0) {
                    "The carrots were not harvested"
                }

                checkThat(helper.getBlockState(wart).getValue(NetherWartBlock.AGE) < 3) {
                    "The nether wart was not harvested"
                }

                checkThat(harvester.count(ItemStack(Items.NETHER_WART)) in 1..3) {
                    "There are ${harvester.count(ItemStack(Items.NETHER_WART))} nether warts, one should be planted again"
                }

                checkThat(helper.getBlockState(melon).isAir && harvester.count(ItemStack(Items.MELON_SLICE)) >= 3) {
                    "The melon was not harvested"
                }

                checkThat(harvester.count(ItemStack(Items.WHEAT)) == ripe.size) {
                    "The harvester has ${harvester.count(ItemStack(Items.WHEAT))} wheat"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun harvestGoesToTheRightOrWaits(helper: GameTestHelper) {
        val harvester = helper.placeHarvester()
        val flywheel = helper.placeFlywheel(harvester)
        val chestPosition = POSITION.relative(Direction.EAST)
        val crop = POSITION.offset(-2, 0, 1)

        for (slot in 0 until HarvesterBlockEntity.SLOT_COUNT) {
            harvester.container.setItem(slot, ItemStack(Items.STICK, 64))
        }

        helper.plant(crop, wheat(7))
        harvester.spin(flywheel, -SPEED)

        helper.startSequence()
            .thenExecuteAfter(60) {
                checkThat(helper.getBlockState(crop).getValue(CropBlock.AGE) == 7 && harvester.isFull) {
                    "The full harvester cut something"
                }

                helper.setBlock(chestPosition, Blocks.CHEST)
            }
            .thenExecuteAfter(60) {
                val chest = helper.getBlockEntity(chestPosition) as ChestBlockEntity

                checkThat(chest.countItem(Items.STICK) == HarvesterBlockEntity.SLOT_COUNT * 64) {
                    "The chest got ${chest.countItem(Items.STICK)} sticks"
                }

                checkThat(chest.countItem(Items.WHEAT) == 1) {
                    "The chest got ${chest.countItem(Items.WHEAT)} wheat, the harvester has ${harvester.container}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    @JvmStatic
    fun harvesterRestoresItsContentsAndDropsThemWhenBroken(helper: GameTestHelper) {
        val harvester = helper.placeHarvester()
        val flywheel = helper.placeFlywheel(harvester)

        harvester.container.setItem(4, ItemStack(Items.WHEAT, 20))
        harvester.spin(flywheel, SPEED)

        helper.startSequence()
            .thenExecuteAfter(10) {
                val restoredEntity = HarvesterBlockEntity(harvester.blockPos, harvester.blockState)

                restoredEntity.load(harvester.saveWithFullMetadata())

                checkThat(restoredEntity.container.countItem(Items.WHEAT) == 20) {
                    "The harvester lost its contents"
                }

                val (angle, tag) = harvester.cell.graph.runSuspended {
                    harvester.cell.boomAngle to harvester.cell.graph.toNbt()
                }

                val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
                val cell = restored.getCellByLocator(harvester.cell.locator) as HarvesterCell

                checkThat(angle > 0.0) {
                    "The boom did not turn"
                }

                checkClose(angle, cell.boomAngle, 1e-9, "Restored angle of the boom")

                helper.destroyBlock(POSITION)
            }
            .thenExecuteAfter(2) {
                helper.assertItemEntityCountIs(Items.WHEAT, POSITION, 4.0, 20)

                checkThat(helper.getBlockState(POSITION.above()).isAir) {
                    "The head of the harvester is still there"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun hoppersOnlyEmptyTheHarvester(helper: GameTestHelper) {
        val harvester = helper.placeHarvester()
        val items = harvester.getCapability(ForgeCapabilities.ITEM_HANDLER, null).resolve().get()

        harvester.container.setItem(0, ItemStack(Items.WHEAT, 3))

        checkThat((0 until items.slots).all { items.insertItem(it, ItemStack(Items.WHEAT), true).count == 1 }) {
            "The harvester accepts items from outside"
        }

        checkThat(items.extractItem(0, 3, true).count == 3) {
            "The harvest can't be taken out"
        }

        helper.succeed()
    }
}
