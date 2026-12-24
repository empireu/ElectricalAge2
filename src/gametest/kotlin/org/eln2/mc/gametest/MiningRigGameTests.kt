package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.common.Tags
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.event.level.BlockEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.MiningRigBlockEntity
import org.eln2.mc.common.content.MiningRigStatus
import org.eln2.mc.common.content.MiningRigTask
import org.eln2.mc.common.content.PumpjackBlockEntity
import org.eln2.mc.common.content.PumpjackWell
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.modules.world.Eln2Ores
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object MiningRigGameTests {
    private val POSITION = BlockPos(8, 6, 8)
    private val WELL_TOP = POSITION.below()
    private const val PLENTY_OF_WORK = 1e7

    private val OPTIONS get() = Eln2Processing.MINING_RIG_OPTIONS
    private val CASING get() = Eln2Petroleum.WELL_CASING.get()
    private val CASING_ITEM get() = Eln2Petroleum.WELL_CASING.item.get()

    private class BlockGuard(private val position: BlockPos) {
        @SubscribeEvent
        fun onBreak(event: BlockEvent.BreakEvent) {
            if (event.pos == position) {
                event.isCanceled = true
            }
        }
    }

    private fun GameTestHelper.placeColumn(vararg blocks: Block) {
        blocks.forEachIndexed { index, block -> setBlock(WELL_TOP.below(index), block) }
    }

    private fun GameTestHelper.placeRig(casingCount: Int = 0): MiningRigBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2Processing.MINING_RIG_BLOCK_ITEM.get())

        val rig = getBlockEntity(POSITION) as? MiningRigBlockEntity
            ?: gameTestFail("Could not place a mining rig at $POSITION")

        if (casingCount > 0) {
            rig.casings.insertItem(0, ItemStack(CASING_ITEM, casingCount), false)
        }

        return rig
    }

    private fun MiningRigBlockEntity.work(updates: Int, work: Double = PLENTY_OF_WORK) {
        repeat(updates) {
            excavator.requestScan()
            excavator.update(work)
        }
    }

    private fun MiningRigBlockEntity.countProducts(item: Item) =
        (0 until products.slots).map { products.getStackInSlot(it) }.filter { it.`is`(item) }.sumOf { it.count }

    private fun MiningRigBlockEntity.checkStatus(expected: MiningRigStatus) {
        checkThat(status == expected) {
            "Expected the status $expected, got $status at depth ${excavator.depth}"
        }
    }

    private fun GameTestHelper.checkBackfilled(position: BlockPos) {
        val state = getBlockState(position)

        checkThat(state.`is`(Blocks.COBBLESTONE) || state.`is`(Blocks.COBBLED_DEEPSLATE)) {
            "The block at $position was not filled in, it is $state"
        }
    }

    private fun GameTestHelper.connectSource(rig: MiningRigBlockEntity, potential: Double): Part {
        val source = placePart(POSITION.offset(-2, 0, 0), VOLTAGE_SOURCE_ITEM, facing = FacingDirection.EAST)
        val positiveWire = placePart(POSITION.offset(-1, 0, 0), ELECTRICAL_WIRE_ITEM)
        val negativeWire = placePart(POSITION.offset(1, 0, 0), ELECTRICAL_WIRE_ITEM)

        placePart(POSITION.offset(2, 0, 0), GROUND_ITEM)

        listOf(positiveWire, negativeWire).forEach {
            checkThat(rig.cell.connections.contains(it.cell())) {
                "The rig is not connected to the wire at ${it.placement.position}"
            }
        }

        source.setSourcePotential(potential)

        return source
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun miningRigMinesTheOresWithinItsReach(helper: GameTestHelper) {
        val near = WELL_TOP.offset(-2, 0, 0)
        val corner = WELL_TOP.offset(OPTIONS.radius, 0, OPTIONS.radius)
        val outside = WELL_TOP.offset(OPTIONS.radius + 1, 0, 0)
        val below = WELL_TOP.offset(1, -1, 0)

        helper.placeColumn(Blocks.COAL_ORE, Blocks.STONE)
        helper.setBlock(near, Blocks.DIAMOND_ORE)
        helper.setBlock(corner, Eln2Ores.LEAD_ORE.get())
        helper.setBlock(outside, Blocks.IRON_ORE)
        helper.setBlock(below, Blocks.IRON_ORE)

        val rig = helper.placeRig(1)

        rig.work(3)

        helper.assertBlockPresent(CASING, WELL_TOP)
        helper.checkBackfilled(near)
        helper.checkBackfilled(corner)
        helper.assertBlockPresent(Blocks.IRON_ORE, outside)
        helper.assertBlockPresent(Blocks.IRON_ORE, below)
        rig.checkStatus(MiningRigStatus.NeedsCasing)

        listOf(Items.COAL, Items.DIAMOND, Eln2Ores.LEAD_ORE.rawOreItem.get()).forEach {
            checkThat(rig.countProducts(it) > 0) {
                "The rig did not collect any $it"
            }
        }

        checkThat(rig.countProducts(Items.RAW_IRON) == 0) {
            "The rig collected ores outside its reach"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun miningRigRecognizesTheOresOfTheMod(helper: GameTestHelper) {
        Eln2Ores.ORE_DROP_BLOCKS_FOR_DATAGEN.flatMap { listOf(it.oreBlock, it.deepslateOreBlock) }.forEach {
            checkThat(it.get().defaultBlockState().`is`(Tags.Blocks.ORES)) {
                "${it.id} is not tagged as an ore"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun miningRigNeedsTheEnergyOfEachBlock(helper: GameTestHelper) {
        helper.placeColumn(Blocks.STONE, Blocks.STONE)

        val rig = helper.placeRig(2)
        val energy = OPTIONS.excavationEnergy(1.5, 0.0)

        rig.work(3, work = 0.33 * energy)
        helper.assertBlockPresent(Blocks.STONE, WELL_TOP)
        rig.work(1, work = 0.33 * energy)
        helper.assertBlockPresent(CASING, WELL_TOP)
        helper.assertBlockPresent(Blocks.STONE, WELL_TOP.below())
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun miningRigGetsItsCasingsBackAtBedrock(helper: GameTestHelper) {
        helper.placeColumn(Blocks.STONE, Blocks.DIRT, Blocks.BEDROCK)

        val rig = helper.placeRig(5)

        rig.work(2)

        checkThat(rig.casings.getStackInSlot(0).count == 3 && rig.excavator.depth == 2) {
            "Expected a well of 2 blocks, got ${rig.excavator.depth}"
        }

        rig.work(10)

        rig.checkStatus(MiningRigStatus.Finished)
        helper.checkBackfilled(WELL_TOP)
        helper.checkBackfilled(WELL_TOP.below())
        helper.assertBlockPresent(Blocks.BEDROCK, WELL_TOP.below(2))

        checkThat(rig.casings.getStackInSlot(0).count == 5) {
            "Only ${rig.casings.getStackInSlot(0).count} of 5 casings came back"
        }

        rig.excavator.switchTask()
        rig.work(1)
        helper.assertBlockPresent(CASING, WELL_TOP)

        rig.excavator.switchTask()
        rig.work(2)
        rig.checkStatus(MiningRigStatus.Finished)
        helper.checkBackfilled(WELL_TOP)
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun miningRigKeepsWhatDoesNotFit(helper: GameTestHelper) {
        val ore = WELL_TOP.offset(1, 0, 0)

        helper.placeColumn(CASING, Blocks.STONE)
        helper.setBlock(ore, Blocks.DIAMOND_ORE)

        val rig = helper.placeRig()

        for (slot in 0 until rig.products.slots) {
            rig.products.setStackInSlot(slot, ItemStack(Items.STONE, 64))
        }

        rig.work(3)
        helper.checkBackfilled(ore)
        rig.checkStatus(MiningRigStatus.OutputFull)

        rig.products.setStackInSlot(4, ItemStack.EMPTY)
        rig.work(1)
        rig.checkStatus(MiningRigStatus.NeedsCasing)

        checkThat(rig.countProducts(Items.DIAMOND) == 1 && rig.excavator.overflow.isEmpty()) {
            "The diamond was lost, there are ${rig.countProducts(Items.DIAMOND)}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun miningRigLeavesAnOilWellForThePumpjack(helper: GameTestHelper) {
        val rock = Eln2Petroleum.OIL_BEARING_ROCK.get()

        helper.placeColumn(Blocks.STONE, rock)

        val rig = helper.placeRig(3)

        rig.work(5)
        rig.checkStatus(MiningRigStatus.OilStruck)
        helper.assertBlockPresent(CASING, WELL_TOP)
        helper.assertBlockPresent(rock, WELL_TOP.below())
        helper.level.destroyBlock(helper.absolutePos(POSITION), false)

        val pumpjackPosition = POSITION.offset(0, 0, 3)

        helper.placeBigBlockFacingNorth(pumpjackPosition, Eln2Petroleum.PUMPJACK_BLOCK_ITEM.get())

        val pumpjack = helper.getBlockEntity(pumpjackPosition) as? PumpjackBlockEntity
            ?: gameTestFail("Could not place a pumpjack over the well")

        pumpjack.well.update(0.05, 0.0, 0.0)

        checkThat(pumpjack.well.status == PumpjackWell.Status.Pumping && pumpjack.well.depth == 1) {
            "The pumpjack is ${pumpjack.well.status} at depth ${pumpjack.well.depth}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun miningRigRespectsProtectedBlocks(helper: GameTestHelper) {
        val protectedOre = WELL_TOP.offset(1, 0, 0)
        val freeOre = WELL_TOP.offset(3, 0, 0)

        helper.placeColumn(CASING, Blocks.STONE)
        helper.setBlock(protectedOre, Blocks.DIAMOND_ORE)
        helper.setBlock(freeOre, Blocks.DIAMOND_ORE)

        val rig = helper.placeRig()
        val guard = BlockGuard(helper.absolutePos(protectedOre))

        MinecraftForge.EVENT_BUS.register(guard)

        try {
            rig.work(4)
        } finally {
            MinecraftForge.EVENT_BUS.unregister(guard)
        }

        helper.assertBlockPresent(Blocks.DIAMOND_ORE, protectedOre)
        helper.checkBackfilled(freeOre)
        rig.checkStatus(MiningRigStatus.NeedsCasing)
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun miningRigFillsTheChestInFrontOfIt(helper: GameTestHelper) {
        val chestPosition = POSITION.north()

        helper.setBlock(chestPosition, Blocks.CHEST)

        val rig = helper.placeRig()

        rig.products.setStackInSlot(3, ItemStack(Items.RAW_IRON, 20))
        rig.work(1, work = 0.0)

        val chest = helper.getBlockEntity(chestPosition) as ChestBlockEntity

        checkThat(chest.countItem(Items.RAW_IRON) == 20 && rig.countProducts(Items.RAW_IRON) == 0) {
            "The chest has ${chest.countItem(Items.RAW_IRON)} of 20 items"
        }

        val handler = rig.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).resolve().get()

        rig.products.setStackInSlot(0, ItemStack(Items.RAW_IRON, 5))

        checkThat(handler.insertItem(0, ItemStack(CASING_ITEM, 10), false).isEmpty) {
            "Pipes cannot insert casings"
        }

        checkThat(handler.extractItem(0, 10, true).isEmpty) {
            "Pipes can take the casings back out"
        }

        checkThat((0 until handler.slots).all { handler.insertItem(it, ItemStack(Items.DIRT), true).count == 1 }) {
            "Pipes can insert other items"
        }

        checkThat(handler.extractItem(1, 64, false).count == 5) {
            "Pipes cannot take the products"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun miningRigDrillsWithItsRatedPower(helper: GameTestHelper) {
        helper.placeColumn(Blocks.OBSIDIAN)

        val rig = helper.placeRig(1)
        val source = helper.connectSource(rig, 240.0)
        val energy = OPTIONS.excavationEnergy(50.0, 0.0)
        var initialProgress = 0.0

        helper.startSequence()
            .thenExecuteAfter(20) {
                rig.checkStatus(MiningRigStatus.Drilling)
                checkClose(!OPTIONS.load.ratedPower, !rig.cell.inputPower, 50.0, "Power")
                initialProgress = rig.excavator.progress
            }
            .thenExecuteAfter(40) {
                val expected = !OPTIONS.load.ratedPower * 40.0 * SECONDS_PER_TICK

                checkClose(
                    expected,
                    (rig.excavator.progress - initialProgress) * energy,
                    0.03 * expected,
                    "Work done in 40 ticks"
                )

                source.setSourcePotential(-240.0)
            }
            .thenExecuteAfter(20) {
                rig.checkStatus(MiningRigStatus.ReversedPolarity)
                checkClose(0.0, !rig.cell.inputPower, 1.0, "Power with reversed polarity")
                source.setSourcePotential(0.0)
            }
            .thenExecuteAfter(20) {
                rig.checkStatus(MiningRigStatus.NoPower)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun signalControlsTheMiningRig(helper: GameTestHelper) {
        helper.placeColumn(Blocks.OBSIDIAN)

        val rig = helper.placeRig(1)
        val reference = helper.placePart(POSITION.south(), Eln2Signal.SIGNAL_REFERENCE_PART)
        val referenceCell = reference.cellAs<SignalReferenceCell>()

        helper.connectSource(rig, 240.0)

        val sequence = helper.startSequence()

        listOf(100.0 to 1.0, 50.0 to 0.5, 0.0 to 0.0).forEach { (signal, share) ->
            sequence
                .thenExecute {
                    rig.cell.graph.runSuspended { referenceCell.value = signal }
                }
                .thenExecuteAfter(20) {
                    checkClose(share * !OPTIONS.load.ratedPower, !rig.cell.inputPower, 100.0, "Power at a signal of $signal V")
                }
        }

        sequence
            .thenExecute {
                rig.checkStatus(MiningRigStatus.SwitchedOff)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun miningRigKeepsItsContentsWhenSaved(helper: GameTestHelper) {
        helper.placeColumn(CASING, Blocks.STONE)

        val rig = helper.placeRig(7)

        rig.products.setStackInSlot(2, ItemStack(Items.RAW_GOLD, 12))
        rig.excavator.overflow.add(ItemStack(Items.DIAMOND, 2))
        rig.excavator.switchTask()

        val tag = rig.saveWithoutMetadata()

        rig.excavator.switchTask()
        rig.excavator.overflow.clear()
        rig.products.setStackInSlot(2, ItemStack.EMPTY)
        rig.casings.extractItem(0, 7, false)
        rig.load(tag)

        checkThat(rig.casings.getStackInSlot(0).count == 7 && rig.countProducts(Items.RAW_GOLD) == 12) {
            "Items were lost when loading"
        }

        checkThat(rig.excavator.overflow.singleOrNull()?.count == 2 && rig.excavator.task == MiningRigTask.Retract) {
            "The excavator was not restored, its task is ${rig.excavator.task}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun breakingTheMiningRigDropsItsContents(helper: GameTestHelper) {
        helper.placeColumn(CASING, Blocks.STONE)

        val rig = helper.placeRig(3)

        rig.products.setStackInSlot(8, ItemStack(Items.RAW_GOLD, 12))
        helper.level.destroyBlock(helper.absolutePos(POSITION.above(2)), true)

        helper.runAfterDelay(2) {
            for (height in 0..2) {
                helper.assertBlockPresent(Blocks.AIR, POSITION.above(height))
            }

            helper.assertBlockPresent(CASING, WELL_TOP)
            helper.assertItemEntityCountIs(CASING_ITEM, POSITION, 6.0, 3)
            helper.assertItemEntityCountIs(Items.RAW_GOLD, POSITION, 6.0, 12)
            helper.assertItemEntityCountIs(Eln2Processing.MINING_RIG_BLOCK_ITEM.get(), POSITION, 6.0, 1)
            helper.succeed()
        }
    }
}
