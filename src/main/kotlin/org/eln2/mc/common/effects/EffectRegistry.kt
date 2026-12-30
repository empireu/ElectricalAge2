package org.eln2.mc.common.effects

import net.minecraft.world.effect.MobEffect
import net.minecraftforge.eventbus.api.IEventBus
import net.minecraftforge.registries.DeferredRegister
import net.minecraftforge.registries.ForgeRegistries
import net.minecraftforge.registries.RegistryObject
import org.eln2.mc.MODID

object EffectRegistry {
    val MOB_EFFECTS: DeferredRegister<MobEffect> = DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, MODID)

    fun setup(bus: IEventBus) {
        MOB_EFFECTS.register(bus)
    }

    fun <T : MobEffect> effect(name: String, supplier: () -> T): RegistryObject<T> =
        MOB_EFFECTS.register(name, supplier)
}
