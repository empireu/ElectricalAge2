package org.eln2.mc.common.content

import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonObject
import com.google.gson.JsonSerializationContext
import com.mojang.datafixers.util.Pair
import net.minecraft.core.RegistryAccess
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.GsonHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool
import net.minecraft.world.level.storage.loot.LootContext
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition
import net.minecraft.world.level.storage.loot.providers.number.NumberProvider
import org.eln2.mc.LOG
import org.eln2.mc.common.content.modules.world.Eln2Villages
import org.eln2.mc.resource

object VillageWorkshops {
    val VILLAGES = listOf("plains", "desert", "savanna", "snowy", "taiga")

    private val TEMPLATES = VILLAGES.associateWith { resource("village/$it/workshop") }
    private val TEMPLATE_LOCATIONS = TEMPLATES.values.toSet()

    fun templateOf(village: String) = TEMPLATES.getValue(village)

    fun isWorkshop(element: StructurePoolElement) = element is SinglePoolElement &&
        element.template.left().filter { it in TEMPLATE_LOCATIONS }.isPresent

    fun addToVillages(registries: RegistryAccess) {
        val pools = registries.registryOrThrow(Registries.TEMPLATE_POOL)

        TEMPLATES.forEach { (village, template) ->
            listOf("village/$village/houses", "village/$village/zombie/houses").forEach { path ->
                val pool = pools.get(ResourceLocation("minecraft", path))

                if (pool == null) {
                    LOG.warn("There is no village pool {}, so it gets no workshop", path)
                }
                else if (pool.templates.none { isWorkshop(it) }) {
                    addToPool(pool, template)
                }
            }
        }
    }

    private fun addToPool(pool: StructureTemplatePool, template: ResourceLocation) {
        val element = StructurePoolElement.single(template.toString()).apply(StructureTemplatePool.Projection.RIGID)

        pool.templates.add(element)
        pool.rawTemplates = pool.rawTemplates + Pair.of(element, 1)
    }

    @JvmStatic
    fun arrangeCandidates(candidates: MutableList<StructurePoolElement>, pieces: List<*>) {
        val workshop = candidates.firstOrNull { isWorkshop(it) }
            ?: return

        candidates.removeIf { isWorkshop(it) }

        if (pieces.none { it is PoolElementStructurePiece && isWorkshop(it.element) }) {
            candidates.add(0, workshop)
        }
    }

    @JvmStatic
    fun arrangedCandidates(candidates: List<StructurePoolElement>, pieces: List<*>): List<StructurePoolElement> {
        if (candidates.none { isWorkshop(it) }) {
            return candidates
        }

        val arranged = ArrayList(candidates)

        arrangeCandidates(arranged, pieces)

        return arranged
    }
}

class SetPowerCellChargeFunction(
    conditions: Array<LootItemCondition>, private val charge: NumberProvider
) : LootItemConditionalFunction(conditions) {
    override fun getType() = Eln2Villages.SET_POWER_CELL_CHARGE.get()

    override fun getReferencedContextParams() = charge.referencedContextParams

    override fun run(pStack: ItemStack, pContext: LootContext): ItemStack {
        val item = pStack.item

        if (item is PowerCellItem) {
            item.setEnergy(pStack, item.powerCellModel.energyCapacity * charge.getFloat(pContext).toDouble())
        }
        else {
            LOG.warn("Loot item {} is not a power cell", pStack)
        }

        return pStack
    }

    class Serializer : LootItemConditionalFunction.Serializer<SetPowerCellChargeFunction>() {
        override fun serialize(
            pJson: JsonObject, pFunction: SetPowerCellChargeFunction, pSerializationContext: JsonSerializationContext
        ) {
            super.serialize(pJson, pFunction, pSerializationContext)
            pJson.add(CHARGE, pSerializationContext.serialize(pFunction.charge))
        }

        override fun deserialize(
            pObject: JsonObject,
            pDeserializationContext: JsonDeserializationContext,
            pConditions: Array<LootItemCondition>
        ) = SetPowerCellChargeFunction(
            pConditions,
            GsonHelper.getAsObject(pObject, CHARGE, pDeserializationContext, NumberProvider::class.java)
        )
    }

    companion object {
        private const val CHARGE = "charge"
    }
}
