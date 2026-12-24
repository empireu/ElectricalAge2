package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTestRegistry
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent
import net.minecraftforge.gametest.ForgeGameTestHooks
import org.eln2.mc.LOG
import org.eln2.mc.MODID

@Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
object GameTestShard {
    private const val PROPERTY = "eln2.gameTestShard"

    @SubscribeEvent @JvmStatic
    fun onLoadComplete(event: FMLLoadCompleteEvent) {
        val isLong = when (val shard = System.getProperty(PROPERTY, "all")) {
            "short" -> false
            "long" -> true
            "all" -> return
            else -> error("Unknown game test shard $shard")
        }

        event.enqueueWork {
            ForgeGameTestHooks.registerGametests()
            GameTestRegistry.getAllTestFunctions().removeIf { (it.batchName == LONG_BATCH) != isLong }
            LOG.info("Game test shard with ${GameTestRegistry.getAllTestFunctions().size} tests")
        }
    }
}
