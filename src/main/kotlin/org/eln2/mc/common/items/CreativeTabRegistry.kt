@file:Suppress("unused")

package org.eln2.mc.common.items

import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.world.item.CreativeModeTab
import net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraftforge.eventbus.api.IEventBus
import net.minecraftforge.registries.DeferredRegister
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.MutableSetMapMultiMap
import org.ageseries.libage.utils.putUnique
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.fluids.ForgeFluidRegistry
import org.eln2.mc.common.parts.PartRegistry
import org.eln2.mc.common.specs.SpecRegistry
import org.eln2.mc.resource
import java.util.function.Supplier

object CreativeTabRegistry {
    @Suppress("MemberVisibilityCanBePrivate") // Used for item registration and fetching
    val REGISTRY = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID)!! // Yeah, if this fails blow up the game

    fun setup(bus: IEventBus) {
        REGISTRY.register(bus)
        LOG.info("Prepared creative tab registry.")
    }

    private val BLACKLIST = mutableSetOf<Supplier<Item>>()

    fun<T : Item> blacklistTab(supplier: Supplier<T>) {
        check(!realized)

        BLACKLIST.add {
            supplier.get()
        }
    }

    private var realized = false

    private val VARIANTS = ArrayList<Supplier<ItemStack>>()

    fun creativeTabVariant(variant: Supplier<ItemStack>) {
        check(!realized) {
            "Tried to add variant after realized"
        }

        VARIANTS.add(variant)
    }

    private val CATEGORIES = LinkedHashMap<Supplier<out Item>, ItemCategory>()

    /**
     * Shows the [items] in the tab of the [category], instead of the usual tab of their registry.
     * */
    fun assignCategory(category: ItemCategory, items: Iterable<Supplier<out Item>>) {
        check(!realized) {
            "Tried to assign a category after realized"
        }

        items.forEach {
            CATEGORIES.putUnique(it, category)
        }
    }

    class Entry(val category: ItemCategory, val stacks: Collection<ItemStack>)

    fun createEntries(): List<Entry> {
        realized = true

        val variantLookup = MutableSetMapMultiMap<Item, ItemStack>()

        VARIANTS.forEach {
            val stack = it.get()
            variantLookup[stack.item].add(stack)
        }

        val blacklisted = BLACKLIST.mapTo (HashSet()) { it.get() }
        val categories = CATEGORIES.entries.associate { (supplier, category) -> supplier.get() to category }
        val results = ArrayList<Entry>()

        fun map(registry: DeferredRegister<Item>, defaultCategory: ItemCategory) {
            registry.entries
                .map { it.get() }
                .filter { !blacklisted.contains(it) }
                .mapTo(results) {
                    Entry(categories[it] ?: defaultCategory, variantLookup.map.remove(it) ?: listOf(ItemStack(it)))
                }
        }

        map(ItemRegistry.ITEMS, ItemCategory.Materials)
        map(BlockRegistry.BLOCK_ITEMS, ItemCategory.Machines)
        map(PartRegistry.PART_ITEMS, ItemCategory.Electrical)
        map(SpecRegistry.SPEC_ITEMS, ItemCategory.Electrical)
        map(ForgeFluidRegistry.FORGE_FLUID_BUCKETS, ItemCategory.Chemicals)

        if(variantLookup.map.isNotEmpty()) {
            LOG.error("Did not map variants $variantLookup")
        }

        return results
    }

    val ELN2_ALL: RegistryObject<CreativeModeTab> = REGISTRY.register("eln2") {
        CreativeModeTab.builder()
            .title(Component.translatable("item_group.${MODID}.all"))
            .icon { ItemStack(Eln2BasicComponents.VOLTAGE_SOURCE_PART.item.get()) }
            .displayItems { _: ItemDisplayParameters?, output: CreativeModeTab.Output ->
                createEntries().forEach { output.acceptAll(it.stacks) }
            }.build()
    }

    val CATEGORY_TABS: Map<ItemCategory, RegistryObject<CreativeModeTab>> = ItemCategory.entries.associateWith { category ->
        REGISTRY.register(category.id) {
            val previousTab = ItemCategory.entries.getOrNull(category.ordinal - 1)?.id
                ?: ELN2_ALL.id.path

            CreativeModeTab.builder()
                .title(Component.translatable("item_group.${MODID}.${category.id}"))
                .icon { ItemStack(category.icon.get()) }
                .withTabsBefore(resource(previousTab))
                .displayItems { _: ItemDisplayParameters?, output: CreativeModeTab.Output ->
                    createEntries()
                        .filter { it.category == category }
                        .forEach { output.acceptAll(it.stacks) }
                }.build()
        }
    }
}

/**
 * The creative tabs. An item is in exactly one of them.
 * */
enum class ItemCategory(val id: String, val icon: Supplier<out Item>) {
    Machines("machines", { Eln2Processing.ASSEMBLER_BLOCK_ITEM.get() }),
    Electrical("electrical", { Eln2Signal.FLAT_OSCILLOSCOPE_PART.item.get() }),
    Gear("gear", { Eln2Tools.COILGUN.get() }),
    Materials("materials", { Eln2Ingredients.PRIMITIVE_CIRCUIT.get() }),
    Chemicals("chemicals", { Eln2ForgeFluids.DIESEL.bucket.get() })
}

fun<T : Block> BlockRegistry.BlockRegistryItem<T>.blacklistCreativeTab() : BlockRegistry.BlockRegistryItem<T> {
    CreativeTabRegistry.blacklistTab(this.item)
    return this
}

fun SpecRegistry.SpecRegistryItem.blacklistCreativeTab() : SpecRegistry.SpecRegistryItem {
    CreativeTabRegistry.blacklistTab(this.item)
    return this
}

fun PartRegistry.PartRegistryItem.blacklistCreativeTab() : PartRegistry.PartRegistryItem {
    CreativeTabRegistry.blacklistTab(this.item)
    return this
}
