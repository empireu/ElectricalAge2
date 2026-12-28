package org.eln2.mc.common.content

import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.storage.loot.BuiltInLootTables
import net.minecraft.world.level.storage.loot.LootPool
import net.minecraft.world.level.storage.loot.entries.LootTableReference
import net.minecraftforge.event.LootTableLoadEvent
import org.eln2.mc.MODID
import org.eln2.mc.resource

object VillageLoot {
    val PROSPECTOR_SUPPLIES: ResourceLocation = resource("chests/prospector_supplies")

    private val VILLAGE_CHESTS = setOf(
        BuiltInLootTables.VILLAGE_TOOLSMITH,
        BuiltInLootTables.VILLAGE_WEAPONSMITH,
        BuiltInLootTables.VILLAGE_CARTOGRAPHER
    )

    fun onTableLoaded(event: LootTableLoadEvent) {
        if (event.name !in VILLAGE_CHESTS) {
            return
        }

        event.table.addPool(
            LootPool.lootPool()
                .name("$MODID:prospector_supplies")
                .add(LootTableReference.lootTableReference(PROSPECTOR_SUPPLIES))
                .build()
        )
    }
}
