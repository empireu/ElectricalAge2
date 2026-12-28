package org.eln2.mc.common.loot

import com.mojang.serialization.Codec
import net.minecraftforge.common.loot.IGlobalLootModifier
import net.minecraftforge.eventbus.api.IEventBus
import net.minecraftforge.registries.DeferredRegister
import net.minecraftforge.registries.ForgeRegistries
import net.minecraftforge.registries.RegistryObject
import org.eln2.mc.MODID

object LootModifierRegistry {
    val LOOT_MODIFIERS: DeferredRegister<Codec<out IGlobalLootModifier>> =
        DeferredRegister.create(ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, MODID)

    fun setup(bus: IEventBus) {
        LOOT_MODIFIERS.register(bus)
    }

    fun <T : IGlobalLootModifier> lootModifier(id: String, supplier: () -> Codec<T>): RegistryObject<Codec<T>> =
        LOOT_MODIFIERS.register(id, supplier)
}
