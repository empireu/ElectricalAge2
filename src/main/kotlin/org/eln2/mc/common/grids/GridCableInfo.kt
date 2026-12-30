package org.eln2.mc.common.grids

import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraftforge.network.NetworkEvent
import org.eln2.mc.common.network.Networking
import org.eln2.mc.integration.CableAccessorHandler
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.integration.packComponentList
import java.util.function.Supplier

/**
 * Asks the server for the values of the cable that the player looks at.
 * */
data class GridCableInfoRequest(val id: Int) {
    companion object {
        fun encode(message: GridCableInfoRequest, buffer: FriendlyByteBuf) {
            buffer.writeInt(message.id)
        }

        fun decode(buffer: FriendlyByteBuf) = GridCableInfoRequest(buffer.readInt())

        fun handle(message: GridCableInfoRequest, context: Supplier<NetworkEvent.Context>) {
            context.get().enqueueWork {
                val player = context.get().sender ?: return@enqueueWork
                val handle = GridConnectionManagerServer.getHandle(player.serverLevel(), message.id)
                val display = handle?.takeIf { it.isVisibleTo(player) }?.owner as? ComponentDisplay
                    ?: return@enqueueWork
                val components = ArrayList<Component>()

                display.submitDisplay(ComponentDisplayList(components))
                Networking.send(GridCableInfoMessage(message.id, packComponentList(components)), player)
            }

            context.get().packetHandled = true
        }
    }
}

data class GridCableInfoMessage(val id: Int, val components: CompoundTag) {
    companion object {
        fun encode(message: GridCableInfoMessage, buffer: FriendlyByteBuf) {
            buffer.writeInt(message.id)
            buffer.writeNbt(message.components)
        }

        fun decode(buffer: FriendlyByteBuf) = GridCableInfoMessage(buffer.readInt(), buffer.readNbt()!!)

        fun handle(message: GridCableInfoMessage, context: Supplier<NetworkEvent.Context>) {
            context.get().enqueueWork {
                CableAccessorHandler.receive(message)
            }

            context.get().packetHandled = true
        }
    }
}
