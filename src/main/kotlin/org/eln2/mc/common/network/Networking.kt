@file:Suppress("INACCESSIBLE_TYPE")

package org.eln2.mc.common.network

import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.network.NetworkDirection
import net.minecraftforge.network.PacketDistributor
import net.minecraftforge.network.NetworkRegistry
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.*
import org.eln2.mc.common.content.DrillPowerMessage
import org.eln2.mc.common.content.FlashlightPowerMessage
import org.eln2.mc.common.content.ScrewdriverItem
import org.eln2.mc.common.content.battery.BatteryControllerSettingsMessage
import org.eln2.mc.common.content.battery.BatteryControllerUpdateMessage
import org.eln2.mc.common.content.guns.GunAimMessage
import org.eln2.mc.common.content.guns.GunImpactMessage
import org.eln2.mc.common.content.guns.GunReloadMessage
import org.eln2.mc.common.content.guns.GunReloadRequest
import org.eln2.mc.common.content.guns.GunSequenceMessage
import org.eln2.mc.common.content.guns.GunShotMessage
import org.eln2.mc.common.content.guns.GunSwitchMessage
import org.eln2.mc.common.content.guns.GunTriggerMessage
import org.eln2.mc.common.content.vehicles.VehicleImpactMessage
import org.eln2.mc.common.content.vehicles.VehicleSwitchMessage
import org.eln2.mc.common.grids.GridConnectionCreateMessage
import org.eln2.mc.common.grids.GridConnectionDeleteMessage
import org.eln2.mc.common.grids.GridCableInfoMessage
import org.eln2.mc.common.grids.GridCableInfoRequest
import org.eln2.mc.common.grids.GridConnectionUpdateRenderMessage
import org.eln2.mc.common.network.serverToClient.*
import org.eln2.mc.common.specs.foundation.SpecOverlayMessage
import java.util.*

object Networking {
    private const val PROTOCOL_VERSION = "1"
    private const val CHANNEL_NAME = "main"

    private val channel = NetworkRegistry.newSimpleChannel(
        ResourceLocation.fromNamespaceAndPath(MODID, CHANNEL_NAME),
        { PROTOCOL_VERSION },
        { it == PROTOCOL_VERSION },
        { it == PROTOCOL_VERSION })

    private var id = 0
    fun id() = id++

    @Suppress("INFERRED_INVISIBLE_RETURN_TYPE_WARNING") // what?
    fun setup() {
        channel.registerMessage(
            id(),
            BulkDimensionMessagePart::class.java,
            BulkDimensionMessagePart::encode,
            BulkDimensionMessagePart::decode,
            BulkDimensionMessagePart::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            BulkDimensionMessageBlockEntity::class.java,
            BulkDimensionMessageBlockEntity::encode,
            BulkDimensionMessageBlockEntity::decode,
            BulkDimensionMessageBlockEntity::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            DimensionMessageToServerPart::class.java,
            DimensionMessageToServerPart::encode,
            DimensionMessageToServerPart::decode,
            DimensionMessageToServerPart::handle,
            Optional.of(NetworkDirection.PLAY_TO_SERVER)
        )

        channel.registerMessage(
            id(),
            GhostLightCommandMessage::class.java,
            GhostLightCommandMessage::encode,
            GhostLightCommandMessage::decode,
            GhostLightCommandMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            GhostLightChunkDataMessage::class.java,
            GhostLightChunkDataMessage::encode,
            GhostLightChunkDataMessage::decode,
            GhostLightChunkDataMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            GridConnectionCreateMessage::class.java,
            GridConnectionCreateMessage::encode,
            GridConnectionCreateMessage::decode,
            GridConnectionCreateMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            GridConnectionDeleteMessage::class.java,
            GridConnectionDeleteMessage::encode,
            GridConnectionDeleteMessage::decode,
            GridConnectionDeleteMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            GridConnectionUpdateRenderMessage::class.java,
            GridConnectionUpdateRenderMessage::encode,
            GridConnectionUpdateRenderMessage::decode,
            GridConnectionUpdateRenderMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            GridCableInfoRequest::class.java,
            GridCableInfoRequest::encode,
            GridCableInfoRequest::decode,
            GridCableInfoRequest::handle,
            Optional.of(NetworkDirection.PLAY_TO_SERVER)
        )

        channel.registerMessage(
            id(),
            GridCableInfoMessage::class.java,
            GridCableInfoMessage::encode,
            GridCableInfoMessage::decode,
            GridCableInfoMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            SpecOverlayMessage::class.java,
            SpecOverlayMessage::encode,
            SpecOverlayMessage::decode,
            SpecOverlayMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_SERVER)
        )

        channel.registerMessage(
            id(),
            ScrewdriverItem.Scroll::class.java,
            ScrewdriverItem.Scroll::encode,
            ScrewdriverItem.Scroll::decode,
            ScrewdriverItem.Scroll::handle,
            Optional.of(NetworkDirection.PLAY_TO_SERVER)
        )

        channel.registerMessage(
            id(),
            ScrewdriverItem.SetConfigValue::class.java,
            ScrewdriverItem.SetConfigValue::encode,
            ScrewdriverItem.SetConfigValue::decode,
            ScrewdriverItem.SetConfigValue::handle,
            Optional.of(NetworkDirection.PLAY_TO_SERVER)
        )

        channel.registerMessage(
            id(),
            UnitPreferences.Message::class.java,
            UnitPreferences.Message::encode,
            UnitPreferences.Message::decode,
            UnitPreferences.Message::handle,
            Optional.of(NetworkDirection.PLAY_TO_SERVER)
        )

        channel.registerMessage(
            id(),
            DrillPowerMessage::class.java,
            DrillPowerMessage::encode,
            DrillPowerMessage::decode,
            DrillPowerMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            FlashlightPowerMessage::class.java,
            FlashlightPowerMessage::encode,
            FlashlightPowerMessage::decode,
            FlashlightPowerMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            GunTriggerMessage::class.java,
            GunTriggerMessage::encode,
            GunTriggerMessage::decode,
            GunTriggerMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_SERVER)
        )

        channel.registerMessage(
            id(),
            GunSwitchMessage::class.java,
            GunSwitchMessage::encode,
            GunSwitchMessage::decode,
            GunSwitchMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_SERVER)
        )

        channel.registerMessage(
            id(),
            GunReloadRequest::class.java,
            GunReloadRequest::encode,
            { GunReloadRequest.decode(it) },
            GunReloadRequest::handle,
            Optional.of(NetworkDirection.PLAY_TO_SERVER)
        )

        channel.registerMessage(
            id(),
            GunReloadMessage::class.java,
            GunReloadMessage::encode,
            GunReloadMessage::decode,
            GunReloadMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            GunSequenceMessage::class.java,
            GunSequenceMessage::encode,
            GunSequenceMessage::decode,
            GunSequenceMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            GunAimMessage::class.java,
            GunAimMessage::encode,
            GunAimMessage::decode,
            GunAimMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            GunShotMessage::class.java,
            GunShotMessage::encode,
            GunShotMessage::decode,
            GunShotMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            GunImpactMessage::class.java,
            GunImpactMessage::encode,
            GunImpactMessage::decode,
            GunImpactMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            VehicleSwitchMessage::class.java,
            VehicleSwitchMessage::encode,
            VehicleSwitchMessage::decode,
            VehicleSwitchMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_SERVER)
        )

        channel.registerMessage(
            id(),
            VehicleImpactMessage::class.java,
            VehicleImpactMessage::encode,
            VehicleImpactMessage::decode,
            VehicleImpactMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_SERVER)
        )

        channel.registerMessage(
            id(),
            BatteryControllerUpdateMessage::class.java,
            BatteryControllerUpdateMessage::encode,
            BatteryControllerUpdateMessage::decode,
            BatteryControllerUpdateMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_CLIENT)
        )

        channel.registerMessage(
            id(),
            BatteryControllerSettingsMessage::class.java,
            BatteryControllerSettingsMessage::encode,
            BatteryControllerSettingsMessage::decode,
            BatteryControllerSettingsMessage::handle,
            Optional.of(NetworkDirection.PLAY_TO_SERVER)
        )

        LOG.info("Network packets registered")
    }

    /**
     * Sends a message from the server to the client.
     * @param player The player to send the message to.
     */
    fun send(message: Any?, player: ServerPlayer) {
        channel.sendTo(message, player.connection.connection, NetworkDirection.PLAY_TO_CLIENT)
    }

    /**
     * Sends a message from the server to all players tracking [entity] (and [entity] itself if it is a player).
     * */
    fun sendToTrackingAndSelf(message: Any?, entity: net.minecraft.world.entity.Entity) {
        channel.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with { entity }, message)
    }

    /**
     * Sends the message from the client to the server.
     */
    fun sendToServer(message: Any?) {
        channel.sendToServer(message)
    }
}
