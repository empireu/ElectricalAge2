package org.eln2.mc.common.content

import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.objects.ObjectArrayList
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerLevel
import net.minecraft.tags.StructureTags
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.saveddata.SavedData
import net.minecraft.world.level.storage.loot.LootContext
import net.minecraft.world.level.storage.loot.LootTable
import net.minecraft.world.level.storage.loot.parameters.LootContextParams
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition
import net.minecraftforge.common.loot.LootModifier

class SuppliedVillages : SavedData() {
    private val villages = LongOpenHashSet()

    fun add(village: ChunkPos): Boolean {
        if (!villages.add(village.toLong())) {
            return false
        }

        setDirty()

        return true
    }

    override fun save(tag: CompoundTag): CompoundTag {
        tag.putLongArray(VILLAGES, villages.toLongArray())

        return tag
    }

    companion object {
        private const val VILLAGES = "Villages"
        const val STORAGE_NAME = "eln2_supplied_villages"

        fun load(tag: CompoundTag): SuppliedVillages {
            val data = SuppliedVillages()
            tag.getLongArray(VILLAGES).forEach { data.villages.add(it) }

            return data
        }

        fun getFor(level: ServerLevel): SuppliedVillages = level.dataStorage.computeIfAbsent(
            { load(it) },
            { SuppliedVillages() },
            STORAGE_NAME
        )
    }
}

class VillageSuppliesModifier(
    conditions: Array<LootItemCondition>,
    val supplies: ResourceLocation
) : LootModifier(conditions) {
    override fun codec() = CODEC

    override fun doApply(generatedLoot: ObjectArrayList<ItemStack>, context: LootContext): ObjectArrayList<ItemStack> {
        if (!context.queriedLootTableId.path.startsWith(CHEST_TABLES)) {
            return generatedLoot
        }

        val origin = context.getParamOrNull(LootContextParams.ORIGIN)
            ?: return generatedLoot

        val level = context.level
        val village = level.structureManager().getStructureWithPieceAt(
            BlockPos.containing(origin), StructureTags.VILLAGE
        )

        if (!village.isValid || !SuppliedVillages.getFor(level).add(village.chunkPos)) {
            return generatedLoot
        }

        context.resolver.getLootTable(supplies).getRandomItemsRaw(
            context, LootTable.createStackSplitter(level) { generatedLoot.add(it) }
        )

        return generatedLoot
    }

    companion object {
        private const val CHEST_TABLES = "chests/"

        val CODEC: Codec<VillageSuppliesModifier> = RecordCodecBuilder.create { instance ->
            codecStart(instance).and(
                ResourceLocation.CODEC.fieldOf("supplies").forGetter { it.supplies }
            ).apply(instance, ::VillageSuppliesModifier)
        }
    }
}
