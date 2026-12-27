package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTestRegistry
import net.minecraft.gametest.framework.TestFunction
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent
import net.minecraftforge.gametest.ForgeGameTestHooks
import org.eln2.mc.LOG
import org.eln2.mc.MODID

@Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
object GameTestShard {
    private const val PROPERTY = "eln2.gameTestShard"
    private const val NAMES_PROPERTY = "eln2.gameTestNames"

    @SubscribeEvent @JvmStatic
    fun onLoadComplete(event: FMLLoadCompleteEvent) {
        val isIncluded: (TestFunction) -> Boolean = when (val shard = System.getProperty(PROPERTY, "all")) {
            "short" -> { test -> !isLong(test) }
            "short_1" -> { test -> !isLong(test) && isInFirstHalf(test) }
            "short_2" -> { test -> !isLong(test) && !isInFirstHalf(test) }
            "long" -> ::isLong
            "only" -> ::isNamed
            "all" -> return
            else -> error("Unknown game test shard $shard")
        }

        event.enqueueWork {
            ForgeGameTestHooks.registerGametests()
            GameTestRegistry.getAllTestFunctions().removeIf { !isIncluded(it) }
            LOG.info("Game test shard with ${GameTestRegistry.getAllTestFunctions().size} tests")
        }
    }

    private fun isLong(test: TestFunction) = test.batchName == LONG_BATCH

    private fun isNamed(test: TestFunction) =
        System.getProperty(NAMES_PROPERTY, "").split(',').any { it.equals(test.testName, ignoreCase = true) }

    private fun isInFirstHalf(test: TestFunction) = test.testName.hashCode() % 2 == 0
}
