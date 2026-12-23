package org.eln2.mc.common.worldgen

import net.minecraft.world.level.levelgen.feature.Feature
import net.minecraftforge.eventbus.api.IEventBus
import net.minecraftforge.registries.DeferredRegister
import net.minecraftforge.registries.ForgeRegistries
import net.minecraftforge.registries.RegistryObject
import org.eln2.mc.MODID

object FeatureRegistry {
    val FEATURES = DeferredRegister.create(ForgeRegistries.FEATURES, MODID)!!

    fun setup(bus: IEventBus) {
        FEATURES.register(bus)
    }

    fun <F : Feature<*>> feature(name: String, supplier: () -> F): RegistryObject<F> = FEATURES.register(name) { supplier() }
}
