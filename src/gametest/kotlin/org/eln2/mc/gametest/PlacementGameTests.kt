package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.blocks.foundation.CellBlock
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateUprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object PlacementGameTests {
    private val POSITION = arenaPosition(8, 8)
    private val POSITIONS = listOf(POSITION, POSITION.east())
    private const val SIMULATED_TICKS = 4

    private class Placement(private val helper: GameTestHelper, private val block: CellBlock<*>) {
        private val graphs = HashSet<CellGraph>()

        private fun guarded(failures: MutableList<String>, stage: String, action: () -> Unit) {
            try {
                action()
            }
            catch (exception: Exception) {
                LOG.error("PLACEMENT {} failed at {}", block, stage, exception)
                failures.add("$block failed at $stage: $exception")
            }
        }

        fun place(failures: MutableList<String>) = guarded(failures, "placing") {
            val server = helper.level.server
            val source = server.createCommandSourceStack().withLevel(helper.level).withSuppressedOutput()

            POSITIONS.map { helper.absolutePos(it) }.forEach {
                server.commands.performPrefixedCommand(
                    source, "setblock ${it.x} ${it.y} ${it.z} ${ForgeRegistries.BLOCKS.getKey(block)}"
                )
            }
        }

        fun check(failures: MutableList<String>) = guarded(failures, "checking") {
            POSITIONS.forEach { position ->
                val blockEntity = helper.getBlockEntity(position) as CellBlockEntity<*>
                val tag = blockEntity.saveWithFullMetadata()

                if (block is MultiblockDelegateUprightHorizontalDirectionCellBlock<*>) {
                    checkThat(!blockEntity.hasCell) {
                        "A port has a cell without its machine"
                    }

                    return@forEach
                }

                checkThat(blockEntity.hasCell) {
                    "There is no cell"
                }

                checkThat(tag.contains("GraphID")) {
                    "The graph is not saved"
                }

                graphs.add(blockEntity.cell.graph)
            }
        }

        fun remove(failures: MutableList<String>) = guarded(failures, "removing") {
            POSITIONS.forEach { helper.setBlock(it, Blocks.AIR) }

            checkThat(graphs.none { CellGraphManager.getFor(helper.level).contains(it.id) }) {
                "The graph is still there"
            }
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 1200)
    @JvmStatic
    fun machinesWorkAfterTheSetblockCommand(helper: GameTestHelper) {
        val blocks = BlockRegistry.BLOCKS.entries.mapNotNull { it.get() as? CellBlock<*> }
        val failures = ArrayList<String>()
        var sequence = helper.startSequence()

        blocks.map { Placement(helper, it) }.forEach { placement ->
            sequence = sequence
                .thenExecute { placement.place(failures) }
                .thenExecuteAfter(SIMULATED_TICKS) { placement.check(failures) }
                .thenExecuteAfter(1) { placement.remove(failures) }
                .thenIdle(1)
        }

        sequence
            .thenExecute {
                checkThat(blocks.size > 30 && failures.isEmpty()) {
                    "${failures.size} problems with ${blocks.size} machines, first: ${failures.take(3)}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun machineCanBeRemovedBeforeItsFirstTick(helper: GameTestHelper) {
        val block = BlockRegistry.BLOCKS.entries.firstNotNullOf { it.get() as? CellBlock<*> }

        helper.setBlock(POSITION, block)
        helper.getBlockEntity(POSITION)!!.saveWithFullMetadata()
        helper.setBlock(POSITION, Blocks.AIR)
        helper.runAfterDelay(5) { helper.succeed() }
    }
}
