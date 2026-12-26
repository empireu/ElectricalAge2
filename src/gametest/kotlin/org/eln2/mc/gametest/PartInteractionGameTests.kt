package org.eln2.mc.gametest

import io.netty.channel.embedded.EmbeddedChannel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.Connection
import net.minecraft.network.protocol.Packet
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.network.NetworkDirection
import net.minecraftforge.network.NetworkEvent
import org.eln2.mc.MODID
import org.eln2.mc.common.content.FlashlightItem
import org.eln2.mc.common.content.PlayerPowerManager
import org.eln2.mc.common.content.RelayCell
import org.eln2.mc.common.content.RelayPart
import org.eln2.mc.common.content.ScrewdriverItem
import org.eln2.mc.common.content.SwitchCell
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2InventoryPower
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.parts.foundation.PartUseInfo
import java.util.function.Supplier

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object PartInteractionGameTests {
    private const val COMPOUND_TAG = 10
    private const val FLASHLIGHT_MESSAGE_SIZE = 21

    private val POSITION = arenaPosition(8, 8)

    private fun ServerPlayer.sentPackets(): List<Packet<*>> {
        val channel = connection.connection.channel() as EmbeddedChannel

        return channel.outboundMessages().filterIsInstance<Packet<*>>()
    }

    private fun ServerPlayer.receivedPartStates(position: BlockPos) = sentPackets()
        .filterIsInstance<ClientboundBlockEntityDataPacket>()
        .filter { it.pos == position }
        .mapNotNull { it.tag }
        .flatMap { it.getList("PartUpdates", COMPOUND_TAG) }
        .map { (it as CompoundTag).getCompound("SyncTag") }

    private fun ServerPlayer.receivedFlashlightFractions() = sentPackets()
        .filterIsInstance<ClientboundCustomPayloadPacket>()
        .map { it.data }
        .filter { it.readableBytes() == FLASHLIGHT_MESSAGE_SIZE }
        .mapNotNull {
            it.readByte()

            if (it.readUUID() == uuid) {
                it.readFloat()
            }
            else {
                null
            }
        }

    private fun createContext(player: ServerPlayer): NetworkEvent.Context {
        val constructor = NetworkEvent.Context::class.java.getDeclaredConstructor(
            Connection::class.java, NetworkDirection::class.java, Integer.TYPE
        )

        constructor.isAccessible = true

        return constructor.newInstance(player.connection.connection, NetworkDirection.PLAY_TO_SERVER, 0)
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun switchSendsTheStateItSwitchedTo(helper: GameTestHelper) {
        val switch = helper.placePart(POSITION, Eln2BasicComponents.SWITCH_PART)
        val observer = helper.placeServerPlayer(POSITION.south(2))
        val position = switch.placement.position

        helper.level.chunkSource.move(observer)

        helper.startSequence()
            .thenExecuteAfter(5) {
                switch.onUsedBy(PartUseInfo(observer, InteractionHand.MAIN_HAND))
                helper.multipartAt(POSITION).updatePacket
            }
            .thenExecuteAfter(10) {
                val states = observer.receivedPartStates(position).map { it.getBoolean("isClosed") }

                observer.leave()

                checkThat(switch.cellAs<SwitchCell>().isClosed) {
                    "The switch did not close"
                }

                checkThat(states.lastOrNull() == true) {
                    "The switch is closed, but the client was told $states"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun relayIsOnlyInvertedWithAnEmptyHand(helper: GameTestHelper) {
        val relay = helper.placePart(POSITION, Eln2Signal.RELAY_PART)
        val cell = relay.cellAs<RelayCell>()
        val player = helper.makeMockPlayer()

        fun use(stack: ItemStack, hand: InteractionHand): InteractionResult {
            player.setItemInHand(InteractionHand.MAIN_HAND, stack)

            return relay.onUsedBy(PartUseInfo(player, hand))
        }

        InteractionHand.entries.forEach { hand ->
            val result = use(ItemStack(Items.STICK), hand)

            checkThat(!cell.inverted && !result.consumesAction()) {
                "Using a stick on the relay with the $hand gives $result, inverted is ${cell.inverted}"
            }
        }

        listOf(true, false).forEach { expected ->
            val result = use(ItemStack.EMPTY, InteractionHand.MAIN_HAND)

            checkThat(cell.inverted == expected && result.consumesAction()) {
                "Using the relay with an empty hand gives $result, inverted is ${cell.inverted}"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun colliderShrinksWhenAPartIsRemoved(helper: GameTestHelper) {
        val wire = helper.placePart(POSITION, ELECTRICAL_WIRE_ITEM)
        val multipart = helper.multipartAt(POSITION)

        helper.placePart(POSITION, ELECTRICAL_WIRE_ITEM, Direction.NORTH)

        checkThat(multipart.collisionShape.bounds() != wire.modelShape.bounds()) {
            "The collider does not contain both parts"
        }

        helper.breakPartAt(POSITION, Direction.NORTH)

        checkThat(multipart.collisionShape.bounds() == wire.modelShape.bounds()) {
            "The collider is ${multipart.collisionShape.bounds()} instead of ${wire.modelShape.bounds()}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun screwdriverPacketsAreHandled(helper: GameTestHelper) {
        val player = helper.placeServerPlayer(POSITION)
        val contexts = List(2) { createContext(player) }

        ScrewdriverItem.Scroll.handle(ScrewdriverItem.Scroll(1.0), Supplier { contexts[0] })
        ScrewdriverItem.SetConfigValue.handle(ScrewdriverItem.SetConfigValue(1.0), Supplier { contexts[1] })
        player.leave()

        checkThat(contexts.all { it.packetHandled }) {
            "The packets are handled: ${contexts.map { it.packetHandled }}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun knobsOnlyTurnWithAScrewdriver(helper: GameTestHelper) {
        val relay = helper.placePart(POSITION, Eln2Signal.RELAY_PART) as RelayPart
        val player = helper.placeServerPlayer(POSITION)
        val knob = relay.knobThreshold.computeOBB().transform.translation

        fun scroll(stack: ItemStack): Boolean {
            val previous = relay.cell.threshold

            player.setItemInHand(InteractionHand.MAIN_HAND, stack)
            ScrewdriverItem.Scroll.handle(ScrewdriverItem.Scroll(1.0), Supplier { createContext(player) })

            return relay.cell.threshold != previous
        }

        player.moveTo(knob.x, knob.y + 1.0 - player.eyeHeight, knob.z, 0.0f, 90.0f)

        val isTurned = scroll(ItemStack(Eln2Tools.SCREWDRIVER.get()))
        val isTurnedByHand = scroll(ItemStack.EMPTY)

        player.leave()

        checkThat(isTurned) {
            "The screwdriver does not turn the knob"
        }

        checkThat(!isTurnedByHand) {
            "The knob turns without a screwdriver"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun flashlightGoesDarkWhenItIsPutAway(helper: GameTestHelper) {
        val player = helper.placeServerPlayer(POSITION)

        fun live() {
            PlayerPowerManager.tick(player)
            FlashlightItem.onPlayerTickEnd(player)
        }

        player.inventory.setItem(5, Eln2InventoryPower.LEAD_ACID_POWER_CELL.get().createStack())
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Tools.FLASHLIGHT.get()))

        helper.startSequence()
            .thenExecuteFor(12) { live() }
            .thenExecute {
                val fractions = player.receivedFlashlightFractions()

                checkThat(fractions.lastOrNull() == 1.0f) {
                    "The powered flashlight sends $fractions"
                }

                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY)
            }
            .thenExecuteFor(12) { live() }
            .thenExecute {
                val fractions = player.receivedFlashlightFractions()

                player.leave()

                checkThat(fractions.last() == 0.0f) {
                    "The flashlight is gone, but the client was told $fractions"
                }
            }
            .thenSucceed()
    }
}
