package org.eln2.mc.client.overlays

import net.minecraftforge.client.event.RegisterGuiOverlaysEvent
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay
import org.eln2.mc.client.guns.GunOverlay
import org.eln2.mc.common.specs.foundation.SpecPlacementOverlayClient

object OverlayRegistry {
    fun register(event: RegisterGuiOverlaysEvent) {
        event.registerBelow(VanillaGuiOverlay.HOTBAR.id(), "gun", GunOverlay)
        event.registerAboveAll("spec_placement", SpecPlacementOverlayClient)
        event.registerAboveAll("hover_detail", HoverDetailOverlayClient)
    }
}
