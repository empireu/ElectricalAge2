package org.eln2.mc.gametest

import io.netty.buffer.Unpooled
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.world.SimpleContainer
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.containers.ContainerHelper
import org.eln2.mc.common.content.OscilloscopeParameters

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object MenuGameTests {
    private class MachineSlot(container: SimpleContainer, index: Int, val acceptsItems: Boolean) : Slot(container, index, 0, 0) {
        override fun mayPlace(pStack: ItemStack) = acceptsItems
    }

    private fun slotsOf(player: Player, vararg machineSlots: Slot): List<Slot> {
        val slots = ArrayList<Slot>()

        slots.addAll(machineSlots)
        ContainerHelper.addPlayerGrid(player.inventory) { slots.add(it) }

        return slots
    }

    private fun slotOfPlayer(slots: List<Slot>, player: Player, inventoryIndex: Int) =
        slots.indexOfFirst { it.container === player.inventory && it.containerSlot == inventoryIndex }

    private fun named(count: Int, name: String) = ItemStack(Items.IRON_INGOT, count).also {
        it.orCreateTag.putString("test", name)
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun shiftClickDoesNotFillOutputSlots(helper: GameTestHelper) {
        val player = helper.makeMockPlayer()
        val machine = SimpleContainer(1).also { it.setItem(0, ItemStack(Items.IRON_INGOT)) }
        val slots = slotsOf(player, MachineSlot(machine, 0, acceptsItems = false))

        player.inventory.setItem(3, ItemStack(Items.IRON_INGOT, 5))
        ContainerHelper.quickMove(slots, player, slotOfPlayer(slots, player, 3))

        checkThat(machine.getItem(0).count == 1 && player.inventory.getItem(3).count == 5) {
            "The output slot has ${machine.getItem(0)} and the player has ${player.inventory.getItem(3)}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun shiftClickKeepsTheDataOfItems(helper: GameTestHelper) {
        val player = helper.makeMockPlayer()
        val machine = SimpleContainer(1).also { it.setItem(0, named(5, "first")) }
        val slots = slotsOf(player, MachineSlot(machine, 0, acceptsItems = true))

        player.inventory.setItem(3, named(5, "second"))
        ContainerHelper.quickMove(slots, player, slotOfPlayer(slots, player, 3))

        checkThat(machine.getItem(0).count == 5 && player.inventory.getItem(3).count == 5) {
            "Different items merged into ${machine.getItem(0)}"
        }

        player.inventory.setItem(3, named(5, "first"))
        ContainerHelper.quickMove(slots, player, slotOfPlayer(slots, player, 3))

        checkThat(machine.getItem(0).count == 10 && player.inventory.getItem(3).isEmpty) {
            "Equal items did not merge, the machine has ${machine.getItem(0)}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun shiftClickOutOfAnOutputSlotCanSkipSlots(helper: GameTestHelper) {
        val player = helper.makeMockPlayer()
        val machine = SimpleContainer(1).also { it.setItem(0, ItemStack(Items.IRON_INGOT, 5)) }
        val slots = slotsOf(player, MachineSlot(machine, 0, acceptsItems = false))
        val lastSlot = slots.size - 1

        ContainerHelper.quickMove(slots, player, 0) { it == lastSlot }

        checkThat(machine.getItem(0).isEmpty && slots[lastSlot].item.isEmpty && slots[lastSlot - 1].item.count == 5) {
            "The machine has ${machine.getItem(0)} and the last slots have " +
                "${slots[lastSlot - 1].item} and ${slots[lastSlot].item}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun oscilloscopePacketsWithInvalidSizesAreRejected(helper: GameTestHelper) {
        for (channelCount in listOf(Int.MAX_VALUE, 1_000_000, -1)) {
            val buffer = FriendlyByteBuf(Unpooled.buffer())

            buffer.writeInt(100)
            buffer.writeVarInt(channelCount)

            val failure = try {
                OscilloscopeParameters.deserialize(buffer)
                null
            } catch (throwable: Throwable) {
                throwable
            }

            checkThat(failure is IllegalArgumentException) {
                "A packet with $channelCount channels ended with $failure"
            }
        }

        helper.succeed()
    }
}
