package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.registries.ForgeRegistries
import org.ageseries.libage.data.*
import org.ageseries.libage.sim.ThermalMass
import org.apache.logging.log4j.LogManager
import org.apache.logging.log4j.core.LogEvent
import org.apache.logging.log4j.core.Logger
import org.apache.logging.log4j.core.appender.AbstractAppender
import org.apache.logging.log4j.core.config.Property
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.foundation.CellBlock
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.cells.foundation.Cell
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.addPre
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.HotGasPortBlockEntity
import org.eln2.mc.common.content.processing.SteamCrackerBlockEntity
import org.eln2.mc.common.content.processing.StirredReactorBlockEntity
import org.eln2.mc.mathematics.FacingDirection
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ForkJoinTask

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object CellLifecycleGameTests {
    private const val GRAPH_ID = "GraphID"

    private const val STEP_MILLISECONDS = 2L
    private const val SLOW_STEPS = 100

    private class ExceptionCapture(name: String) : AbstractAppender(name, null, null, true, Property.EMPTY_ARRAY) {
        private val rootLogger = LogManager.getRootLogger() as Logger
        private val messages = ConcurrentLinkedQueue<String>()

        override fun append(event: LogEvent) {
            if (event.thrown != null) {
                messages.add(event.message.formattedMessage)
            }
        }

        fun open() {
            start()
            rootLogger.addAppender(this)
        }

        fun close() {
            rootLogger.removeAppender(this)
            stop()
        }

        fun countReportsOf(solver: Any) = messages.count { it.contains(solver.toString()) }
    }

    private fun CellGraph.electricalSolvers() = electricalSubSolverSets.flatMap { it.solvers }

    private fun CellGraph.slowDown() {
        var remainingSteps = SLOW_STEPS

        runSuspended {
            simulationThreadSubscribers.addPre { _, _ ->
                if (remainingSteps > 0) {
                    remainingSteps--
                    Thread.sleep(STEP_MILLISECONDS)
                }
            }
        }
    }

    private fun CellGraph.runningFrame() = executionGraph.frame
        ?: gameTestFail("The graph is not in the middle of a frame")

    @Suppress("UNCHECKED_CAST")
    @GameTest(template = ARENA)
    @JvmStatic
    fun blocksWithoutTheirSavedGraphCanBeSavedTickedAndUnloaded(helper: GameTestHelper) {
        val level = helper.level
        val position = helper.absolutePos(arenaPosition(8, 8))
        val failures = ArrayList<String>()
        var checked = 0

        ForgeRegistries.BLOCKS.values.filterIsInstance<CellBlock<*>>().forEach { block ->
            val name = ForgeRegistries.BLOCKS.getKey(block)
            val state = block.defaultBlockState()
            val blockEntity = (block as EntityBlock).newBlockEntity(position, state) as? CellBlockEntity<*>
                ?: return@forEach
            val graphId = UUID.randomUUID().toString()

            fun guarded(stage: String, action: () -> Unit) {
                try {
                    action()
                } catch (exception: Exception) {
                    LOG.error("$name failed at $stage", exception)
                    failures.add("$name at $stage: $exception")
                }
            }

            guarded("loading") {
                blockEntity.load(CompoundTag().also { it.putString(GRAPH_ID, graphId) })
                blockEntity.setLevel(level)
            }

            guarded("saving") {
                val savedId = blockEntity.saveWithFullMetadata().getString(GRAPH_ID)

                checkThat(savedId == graphId) {
                    "The saved graph is '$savedId' instead of $graphId"
                }
            }

            guarded("synchronizing") {
                blockEntity.updateTag
            }

            guarded("ticking") {
                block.getTicker(level, state, blockEntity.type as BlockEntityType<BlockEntity>)
                    ?.tick(level, position, state, blockEntity)
            }

            guarded("unloading") {
                blockEntity.onChunkUnloaded()
            }

            checked++
        }

        checkThat(checked > 10) {
            "Only $checked blocks were checked"
        }

        checkThat(failures.isEmpty()) {
            "${failures.size} problems in $checked blocks: $failures"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun failingSolverIsLogged(helper: GameTestHelper) {
        val source = helper.placePart(4, 7, VOLTAGE_SOURCE_ITEM, FacingDirection.NORTH)
        val wire = helper.placePart(4, 6, ELECTRICAL_WIRE_ITEM)

        helper.placePart(4, 5, GROUND_ITEM)
        checkConnected(source, wire)

        val capture = ExceptionCapture("eln2-failing-solver")
        val graph = source.graph()
        val solver = graph.electricalSolvers().first()

        capture.open()

        graph.runSuspended {
            solver.destroy()
        }

        helper.startSequence()
            .thenExecuteAfter(10) {
                capture.close()

                graph.runSuspended {
                    graph.electricalSubSolverSets.clear()
                }

                val reports = capture.countReportsOf(solver)

                checkThat(reports == 1) {
                    "The failure of the solver was logged $reports times"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun graphRemovedDuringItsFrameEndsTheFrame(helper: GameTestHelper) {
        val graph = helper.placePart(4, 6, ELECTRICAL_WIRE_ITEM).graph()
        val frames = ArrayList<ForkJoinTask<*>>()

        graph.slowDown()

        helper.startSequence()
            .thenExecuteAfter(2) {
                frames.add(graph.runningFrame())
                helper.breakPartAt(4, 6)
            }
            .thenExecuteAfter(5) {
                checkThat(frames.single().isDone) {
                    "The frame of the removed graph still blocks a simulation thread"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun graphRebuiltDuringItsFrameDoesNotStepOldSolvers(helper: GameTestHelper) {
        val source = helper.placePart(4, 7, VOLTAGE_SOURCE_ITEM, FacingDirection.NORTH)

        helper.placePart(4, 6, ELECTRICAL_WIRE_ITEM)
        helper.placePart(4, 5, GROUND_ITEM)

        val capture = ExceptionCapture("eln2-rebuilt-graph")
        val graph = source.graph()
        val oldSolvers = graph.electricalSolvers()

        graph.slowDown()
        capture.open()

        helper.startSequence()
            .thenExecuteAfter(2) {
                graph.runningFrame()

                checkConnected(helper.partAt(4, 6), helper.placePart(5, 6, ELECTRICAL_WIRE_ITEM))
            }
            .thenExecuteAfter(5) {
                capture.close()

                checkThat(graph.electricalSolvers().none { oldSolvers.contains(it) }) {
                    "The graph was not rebuilt"
                }

                checkThat(oldSolvers.sumOf { capture.countReportsOf(it) } == 0) {
                    "The frame stepped solvers that were already destroyed"
                }
            }
            .thenSucceed()
    }

    private class HeatedCell(
        val blockEntity: CellBlockEntity<*>,
        val cell: Cell,
        val body: ThermalMass,
        val setPower: (Quantity<Power>) -> Unit
    )

    @GameTest(template = ARENA)
    @JvmStatic
    fun reactionsStopHeatingWhenTheirChunkUnloads(helper: GameTestHelper) {
        val reactor = helper.placeCellBlock(
            arenaPosition(4, 4), Eln2Processing.STIRRED_REACTOR_BLOCK.block.get()
        ) as StirredReactorBlockEntity

        val cracker = helper.placeCellBlock(
            arenaPosition(4, 10), Eln2Processing.STEAM_CRACKER_BLOCK.get()
        ) as SteamCrackerBlockEntity

        val port = helper.placeCellBlock(
            arenaPosition(10, 4), Eln2Chemistry.HOT_GAS_PORT_BLOCK.get()
        ) as HotGasPortBlockEntity

        val machines = listOf(
            HeatedCell(reactor, reactor.cell, reactor.cell.thermal.thermalBody) { reactor.cell.reactionPower = it },
            HeatedCell(cracker, cracker.cell, cracker.cell.thermal.thermalBody) { cracker.cell.reactionPower = it },
            HeatedCell(port, port.cell, port.cell.thermal.thermalBody) { port.cell.gasPower = it }
        )

        val initialTemperatures = machines.map { !it.body.temperature }

        machines.forEach {
            it.setPower(Quantity(50.0, KILO * WATT))
            it.blockEntity.onChunkUnloaded()
        }

        helper.startSequence()
            .thenIdle(20)
            .thenExecute {
                machines.zip(initialTemperatures).forEach { (machine, initialTemperature) ->
                    checkClose(
                        initialTemperature, !machine.body.temperature, 1.0,
                        "Temperature of ${machine.blockEntity.blockState.block}"
                    )

                    machine.cell.container = machine.blockEntity
                }
            }
            .thenSucceed()
    }
}
