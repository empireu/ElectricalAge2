package org.eln2.mc.client.handbook

import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent
import net.minecraftforge.client.settings.KeyConflictContext
import net.minecraftforge.event.TickEvent
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.client.screens.HandbookScreen
import org.lwjgl.glfw.GLFW

@ClientOnly
object HandbookClient {
    val OPEN_HANDBOOK = KeyMapping(
        "key.$MODID.open_handbook",
        KeyConflictContext.IN_GAME,
        InputConstants.Type.KEYSYM,
        GLFW.GLFW_KEY_H,
        "key.$MODID.category"
    )

    fun registerReloadListener(event: RegisterClientReloadListenersEvent) {
        event.registerReloadListener(HandbookRepository)
    }

    fun onClientTick(event: TickEvent.ClientTickEvent) {
        if (event.phase != TickEvent.Phase.END) {
            return
        }

        val mc = Minecraft.getInstance()

        if (mc.screen != null) {
            return
        }

        while (OPEN_HANDBOOK.consumeClick()) {
            if (!HandbookScreen.openForHoveredOrTargeted()) {
                HandbookScreen.open()
            }
        }
    }
}
