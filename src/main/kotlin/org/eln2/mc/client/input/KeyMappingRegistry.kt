package org.eln2.mc.client.input

import net.minecraftforge.client.event.RegisterKeyMappingsEvent
import org.eln2.mc.client.guns.GunClient
import org.eln2.mc.client.handbook.HandbookClient
import org.eln2.mc.common.specs.foundation.SpecPlacementOverlayClient

object KeyMappingRegistry {
    fun register(event: RegisterKeyMappingsEvent) {
        event.register(SpecPlacementOverlayClient.CYCLE_ORIENTATION)
        event.register(SpecPlacementOverlayClient.CYCLE_SNAP_MODE)
        event.register(GunClient.MENU)
        event.register(GunClient.RELOAD)
        event.register(HandbookClient.OPEN_HANDBOOK)
    }
}
