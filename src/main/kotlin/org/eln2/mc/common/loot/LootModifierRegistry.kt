package org.eln2.mc.common.loot

import com.mojang.serialization.Codec
import net.minecraft.core.registries.Registries
import net.minecraft.world.level.storage.loot.Serializer
import net.minecraft.world.level.storage.loot.functions.LootItemFunction
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType
import net.minecraftforge.common.loot.IGlobalLootModifier
import net.minecraftforge.eventbus.api.IEventBus
import net.minecraftforge.registries.DeferredRegister
import net.minecraftforge.registries.ForgeRegistries
import net.minecraftforge.registries.RegistryObject
import org.eln2.mc.MODID

object LootModifierRegistry {
    val LOOT_MODIFIERS: DeferredRegister<Codec<out IGlobalLootModifier>> =
        DeferredRegister.create(ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, MODID)

    val LOOT_FUNCTIONS: DeferredRegister<LootItemFunctionType> =
        DeferredRegister.create(Registries.LOOT_FUNCTION_TYPE, MODID)

    fun setup(bus: IEventBus) {
        LOOT_MODIFIERS.register(bus)
        LOOT_FUNCTIONS.register(bus)
    }

    fun lootFunction(
        id: String, supplier: () -> Serializer<out LootItemFunction>
    ): RegistryObject<LootItemFunctionType> = LOOT_FUNCTIONS.register(id) { LootItemFunctionType(supplier()) }

    fun <T : IGlobalLootModifier> lootModifier(id: String, supplier: () -> Codec<T>): RegistryObject<Codec<T>> =
        LOOT_MODIFIERS.register(id, supplier)
}
