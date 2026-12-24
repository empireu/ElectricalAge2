package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Kinetic

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object SimulationPauseGameTests {
    private const val FRAMES = 300
    private const val PAUSES_PER_FRAME = 4

    /**
     * A second pause must also work when it is requested before the simulation wakes up from the first one.
     * If it does not, this test freezes the server.
     * */
    @GameTest(template = ARENA)
    @JvmStatic
    fun simulationCanBePausedAgainRightAfterItResumes(helper: GameTestHelper) {
        val graph = helper.placePart(7, 7, Eln2Kinetic.IRON_FLYWHEEL_PART).graph()
        val simulation = graph.executionGraph

        simulation.awaitCompletion()

        repeat(FRAMES) {
            simulation.orchestrateFrame()

            repeat(PAUSES_PER_FRAME) {
                graph.runSuspended {
                    checkThat(simulation.isNotRunning) {
                        "The simulation runs while it is paused"
                    }
                }
            }

            simulation.awaitCompletion()
        }

        helper.succeed()
    }
}
