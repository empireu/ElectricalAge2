package org.eln2.mc.gametest

import com.mojang.authlib.GameProfile
import io.netty.channel.embedded.EmbeddedChannel
import net.minecraft.advancements.Advancement
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.locale.Language
import net.minecraft.network.Connection
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.phys.Vec3
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.eln2.mc.Eln2AdvancementDatagen
import org.eln2.mc.MODID
import org.eln2.mc.common.content.DieselEngineBlockEntity
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.Milestone
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.parts.foundation.PartUseInfo
import org.eln2.mc.resource
import java.util.UUID
import kotlin.math.PI

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object MilestoneGameTests {
    private val CENTER = BlockPos(8, 2, 8)
    private val CORNER = BlockPos(2, 2, 2)

    private fun GameTestHelper.placeServerPlayer(position: BlockPos): ServerPlayer {
        val absolute = absoluteVec(Vec3.atBottomCenterOf(position))
        val connection = Connection(PacketFlow.SERVERBOUND)
        val player = ServerPlayer(level.server, level, GameProfile(UUID.randomUUID(), "milestone-player"))

        EmbeddedChannel(connection)
        level.server.playerList.placeNewPlayer(connection, player)
        player.setGameMode(GameType.CREATIVE)
        player.moveTo(absolute.x, absolute.y, absolute.z, 0.0f, 0.0f)

        return player
    }

    private fun ServerPlayer.leave() {
        server.playerList.remove(this)
    }

    private fun GameTestHelper.advancement(name: String): Advancement =
        level.server.advancements.getAdvancement(resource("${Eln2AdvancementDatagen.FOLDER}/$name"))
            ?: gameTestFail("There is no advancement $name")

    private fun GameTestHelper.isDone(player: ServerPlayer, name: String) =
        player.advancements.getOrStartProgress(advancement(name)).isDone

    private fun GameTestHelper.succeedOnceDone(player: ServerPlayer, name: String) {
        succeedWhen {
            checkThat(isDone(player, name)) {
                "The advancement $name is not done"
            }

            player.leave()
        }
    }

    private fun checkIsTranslated(component: Component) {
        val contents = component.contents as? TranslatableContents
            ?: gameTestFail("$component is not translatable")

        checkThat(Language.getInstance().has(contents.key)) {
            "There is no translation for ${contents.key}"
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun advancementsFormOneTranslatedTree(helper: GameTestHelper) {
        val root = helper.advancement("root")
        val prefix = "${Eln2AdvancementDatagen.FOLDER}/"

        val advancements = helper.level.server.advancements.allAdvancements.filter {
            it.id.namespace == MODID && it.id.path.startsWith(prefix)
        }

        checkThat(advancements.size > 30) {
            "Only ${advancements.size} advancements were loaded"
        }

        advancements.forEach { advancement ->
            checkThat(advancement.root == root) {
                "${advancement.id} is not part of the tree"
            }

            val display = advancement.display
                ?: gameTestFail("${advancement.id} is not displayed")

            checkIsTranslated(display.title)
            checkIsTranslated(display.description)
        }

        val milestones = advancements.flatMap { it.criteria.keys }.toSet()

        Milestone.entries.forEach {
            checkThat(milestones.contains(it.id)) {
                "No advancement uses the milestone $it"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun obtainingAnItemCompletesItsAdvancement(helper: GameTestHelper) {
        val player = helper.placeServerPlayer(CENTER)

        checkThat(!helper.isDone(player, "root")) {
            "A new player already has the first advancement"
        }

        player.inventory.add(ItemStack(Items.IRON_INGOT))
        player.inventoryMenu.broadcastChanges()
        helper.succeedOnceDone(player, "root")
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun milestonesOnlyReachPlayersNearby(helper: GameTestHelper) {
        val near = helper.placeServerPlayer(CENTER)
        val far = helper.placeServerPlayer(CENTER.above(100))

        Milestone.OilStruck.reachNear(helper.level, helper.absolutePos(CENTER).center)

        val nearIsDone = helper.isDone(near, "oil_struck")
        val farIsDone = helper.isDone(far, "oil_struck")

        near.leave()
        far.leave()

        checkThat(nearIsDone && !farIsDone) {
            "The near player has the advancement: $nearIsDone, the far player: $farIsDone"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun turningTheHandCrankIsAMilestone(helper: GameTestHelper) {
        val player = helper.placeServerPlayer(CENTER)
        val crank = helper.placePart(7, 7, Eln2Kinetic.HAND_CRANK_PART)

        crank.onUsedBy(PartUseInfo(player, InteractionHand.MAIN_HAND))
        helper.succeedOnceDone(player, "hand_crank")
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun burstingAFlywheelIsAMilestone(helper: GameTestHelper) {
        val player = helper.placeServerPlayer(CENTER)
        val flywheel = helper.placePart(7, 7, Eln2Kinetic.IRON_FLYWHEEL_PART)

        flywheel.graph().runSuspended {
            flywheel.cellAs<FlywheelCell>().kinetic.node.angularVelocity = 55.0 * 2.0 * PI
        }

        helper.succeedWhen {
            checkThat(helper.isDone(player, "flywheel_burst") && helper.isDone(player, "machine_destroyed")) {
                "The burst flywheel was not noticed"
            }

            player.leave()
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun runningTheDieselEngineIsAMilestone(helper: GameTestHelper) {
        val player = helper.placeServerPlayer(CORNER)

        helper.placeBigBlockFacingNorth(CENTER, Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get())

        val engine = helper.getBlockEntity(CENTER) as? DieselEngineBlockEntity
            ?: gameTestFail("Could not place a diesel engine")

        engine.tank.fill(FluidStack(Eln2ForgeFluids.DIESEL.get(), 100), IFluidHandler.FluidAction.EXECUTE)

        engine.cell.graph.runSuspended {
            engine.cell.kinetic.node.angularVelocity = 60.0
        }

        helper.startSequence()
            .thenExecuteFor(200) {
                checkThat(!helper.isDone(player, "oil_baron")) {
                    "The idling engine counts as loaded"
                }
            }
            .thenExecute {
                val isDone = helper.isDone(player, "diesel_engine")

                player.leave()

                checkThat(isDone) {
                    "The running engine was not noticed"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 1000)
    @JvmStatic
    fun loadedDieselEngineIsAMilestone(helper: GameTestHelper) {
        val player = helper.placeServerPlayer(CORNER)

        helper.placeBigBlockFacingNorth(CENTER, Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get())

        val engine = helper.getBlockEntity(CENTER) as? DieselEngineBlockEntity
            ?: gameTestFail("Could not place a diesel engine")

        engine.tank.fill(FluidStack(Eln2ForgeFluids.DIESEL.get(), 100), IFluidHandler.FluidAction.EXECUTE)

        helper.startSequence()
            .thenExecuteFor(620) {
                engine.cell.graph.runSuspended {
                    engine.cell.kinetic.node.angularVelocity = 90.0
                    engine.cell.thermal.thermalBody.temperature = STANDARD_TEMPERATURE
                }
            }
            .thenExecute {
                val isDone = helper.isDone(player, "oil_baron")

                player.leave()

                checkThat(isDone) {
                    "The loaded engine was not noticed"
                }
            }
            .thenSucceed()
    }
}
