package org.eln2.mc.common

import net.minecraft.client.Minecraft
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.world.entity.player.Player
import net.minecraftforge.client.event.ClientPlayerNetworkEvent
import net.minecraftforge.network.NetworkEvent
import org.ageseries.libage.data.DIMENSION_TYPES
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.QuantityScale
import org.ageseries.libage.data.ScaleRef
import org.ageseries.libage.data.classify
import org.ageseries.libage.data.classifyAuxiliary
import org.eln2.mc.ClientOnly
import org.eln2.mc.Eln2Config
import org.eln2.mc.ServerOnly
import org.eln2.mc.common.network.Networking
import org.eln2.mc.findScale
import java.util.UUID
import java.util.function.Supplier

interface ScrewdriverUnit {
    fun interpret(player: Player, typedValue: Double): Double

    fun format(player: Player, value: Double): String

    object Number : ScrewdriverUnit {
        override fun interpret(player: Player, typedValue: Double) = typedValue

        override fun format(player: Player, value: Double): String = String.format("%.3f", value)
    }

    companion object {
        inline fun <reified T> of(scale: QuantityScale<T>) = object : ScrewdriverUnit {
            override fun interpret(player: Player, typedValue: Double) =
                UnitPreferences.interpret<T>(player, typedValue) .. scale

            override fun format(player: Player, value: Double) =
                UnitPreferences.classify(player, Quantity(value, scale))
        }
    }
}

object UnitPreferences {
    private val scalesByPlayer = HashMap<UUID, Map<Class<*>, ScaleRef<*>>>()

    @ServerOnly
    fun setPlayer(uuid: UUID, overrides: Map<String, String>) {
        val scales = HashMap<Class<*>, ScaleRef<*>>()

        overrides.forEach { (dimensionName, identifier) ->
            val dimensionType = DIMENSION_TYPES.backward[dimensionName]
                ?: return@forEach

            scales[dimensionType] = findScale(dimensionType, identifier)
                ?: return@forEach
        }

        scalesByPlayer[uuid] = scales
    }

    @ServerOnly
    fun clearPlayer(uuid: UUID) {
        scalesByPlayer.remove(uuid)
    }

    @ServerOnly
    fun getScale(player: Player, dimensionType: Class<*>): ScaleRef<*>? = scalesByPlayer[player.uuid]?.get(dimensionType)

    @ServerOnly
    inline fun <reified T> interpret(player: Player, value: Double): Quantity<T> {
        val scale = getScale(player, T::class.java)
            ?: return Quantity(value)

        return Quantity(scale.call().scale.unmap(value))
    }

    @ServerOnly
    inline fun <reified T> classify(player: Player, quantity: Quantity<T>): String {
        val scale = getScale(player, T::class.java)
            ?: return quantity.classify()

        return classifyAuxiliary(scale, !quantity)
    }

    @ClientOnly
    fun sendToServer() {
        if (Minecraft.getInstance().connection != null) {
            Networking.sendToServer(Message(Eln2Config.clientConfig.getScaleOverrides()))
        }
    }

    @ClientOnly
    fun onClientLogin(event: ClientPlayerNetworkEvent.LoggingIn) {
        sendToServer()
    }

    data class Message(val overrides: Map<String, String>) {
        companion object {
            private const val MAX_NAME_LENGTH = 64

            fun encode(message: Message, buffer: FriendlyByteBuf) {
                buffer.writeMap(
                    message.overrides,
                    { writer, name -> writer.writeUtf(name, MAX_NAME_LENGTH) },
                    { writer, identifier -> writer.writeUtf(identifier, MAX_NAME_LENGTH) }
                )
            }

            fun decode(buffer: FriendlyByteBuf) = Message(
                buffer.readMap(
                    { reader -> reader.readUtf(MAX_NAME_LENGTH) },
                    { reader -> reader.readUtf(MAX_NAME_LENGTH) }
                )
            )

            fun handle(message: Message, context: Supplier<NetworkEvent.Context>) {
                context.get().enqueueWork {
                    val sender = context.get().sender
                        ?: return@enqueueWork

                    setPlayer(sender.uuid, message.overrides)
                }

                context.get().packetHandled = true
            }
        }
    }
}
