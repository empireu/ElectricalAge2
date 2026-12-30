@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import net.minecraft.client.renderer.ItemBlockRenderTypes
import net.minecraft.client.renderer.RenderType
import net.minecraft.client.renderer.entity.ThrownItemRenderer
import net.minecraft.tags.BlockTags
import net.minecraft.tags.ItemTags
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.MobCategory
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemNameBlockItem
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.ComposterBlock
import net.minecraftforge.client.event.EntityRenderersEvent
import net.minecraftforge.registries.RegistryObject
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.BlockRegistry.blockOnly
import org.eln2.mc.common.content.BrewedThermosItem
import org.eln2.mc.common.content.DynamiteEntity
import org.eln2.mc.common.content.DynamiteItem
import org.eln2.mc.common.content.Eln2CropBlock
import org.eln2.mc.common.content.Eln2WildPlantBlock
import org.eln2.mc.common.content.PressCakeItem
import org.eln2.mc.common.content.StimulantMobEffect
import org.eln2.mc.common.content.StimulantProfile
import org.eln2.mc.common.content.ThermosItem
import org.eln2.mc.common.content.UnbrewedThermosItem
import org.eln2.mc.common.content.WaterThermosItem
import org.eln2.mc.common.content.modules.ContentManager.withTagDatagen
import org.eln2.mc.common.effects.EffectRegistry.effect
import org.eln2.mc.common.entities.EntityRegistry
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.common.items.ItemRegistry.item
import org.eln2.mc.common.items.ItemRegistry.itemDefault
import org.eln2.mc.resource
import java.util.UUID
import java.util.function.Supplier

object Eln2Agriculture : ContentModule() {
    val THERMOS_INSULATION_TAG = ItemTags.create(resource("thermos_insulation"))
    val DYNAMITE_ABSORBENT_TAG = ItemTags.create(resource("dynamite_absorbent"))
    val DYNAMITE_FUSE_TAG = ItemTags.create(resource("dynamite_fuse"))

    val COFFEE_STIMULANT_PROFILE = StimulantProfile(
        speedBonus = 0.18,
        miningSpeedBonus = 0.25,
        attackDamageBonus = 0.0,
        hungerMultiplier = 0.70,
        durationTicks = 20 * 60 * 20,
        color = 0x7A4B2A,
        speedModifierUuid = UUID.fromString("4d28b5a2-8d5c-41c8-a671-54e90c83a101"),
        damageModifierUuid = null
    )

    val EPHEDRA_STIMULANT_PROFILE = StimulantProfile(
        speedBonus = 0.32,
        miningSpeedBonus = 0.40,
        attackDamageBonus = 2.5,
        hungerMultiplier = 1.60,
        durationTicks = 10 * 60 * 20,
        color = 0x628F55,
        speedModifierUuid = UUID.fromString("4d28b5a2-8d5c-41c8-a671-54e90c83a201"),
        damageModifierUuid = UUID.fromString("4d28b5a2-8d5c-41c8-a671-54e90c83a202")
    )

    val COFFEE_STIMULANT = effect("coffee_stimulant") { StimulantMobEffect(COFFEE_STIMULANT_PROFILE) }
    val EPHEDRA_STIMULANT = effect("ephedra_stimulant") { StimulantMobEffect(EPHEDRA_STIMULANT_PROFILE) }

    val COFFEE_CROP: RegistryObject<Eln2CropBlock> = blockOnly("coffee_crop") { Eln2CropBlock { COFFEE_BEANS.get() } }
    val EPHEDRA_CROP: RegistryObject<Eln2CropBlock> = blockOnly("ephedra_crop") { Eln2CropBlock { EPHEDRA_SEEDS.get() } }
    val FLAX_CROP: RegistryObject<Eln2CropBlock> = blockOnly("flax_crop") { Eln2CropBlock { FLAX_SEEDS.get() } }
    val RAPESEED_CROP: RegistryObject<Eln2CropBlock> = blockOnly("rapeseed_crop") { Eln2CropBlock { RAPESEED.get() } }
    val SOYBEAN_CROP: RegistryObject<Eln2CropBlock> = blockOnly("soybean_crop") { Eln2CropBlock { SOYBEAN.get() } }

    val WILD_COFFEE = blockOnly("wild_coffee") { Eln2WildPlantBlock(allowAridSoil = false) }
    val WILD_EPHEDRA = blockOnly("wild_ephedra") { Eln2WildPlantBlock(allowAridSoil = true) }
    val WILD_FLAX = blockOnly("wild_flax") { Eln2WildPlantBlock(allowAridSoil = false) }
    val WILD_RAPESEED = blockOnly("wild_rapeseed") { Eln2WildPlantBlock(allowAridSoil = false) }
    val WILD_SOYBEAN = blockOnly("wild_soybean") { Eln2WildPlantBlock(allowAridSoil = false) }

    val COFFEE_BEANS: RegistryObject<ItemNameBlockItem> = item("coffee_beans") { ItemNameBlockItem(COFFEE_CROP.get(), Item.Properties()) }
    val EPHEDRA_SEEDS: RegistryObject<ItemNameBlockItem> = item("ephedra_seeds") { ItemNameBlockItem(EPHEDRA_CROP.get(), Item.Properties()) }
    val EPHEDRA_HERB = itemDefault("ephedra_herb")
    val FLAX_SEEDS: RegistryObject<ItemNameBlockItem> = item("flax_seeds") { ItemNameBlockItem(FLAX_CROP.get(), Item.Properties()) }
    val FLAX_FIBER = itemDefault("flax_fiber")
    val FLAX_CLOTH = itemDefault("flax_cloth")
    val RAPESEED: RegistryObject<ItemNameBlockItem> = item("rapeseed") { ItemNameBlockItem(RAPESEED_CROP.get(), Item.Properties()) }
    val SOYBEAN: RegistryObject<ItemNameBlockItem> = item("soybean") { ItemNameBlockItem(SOYBEAN_CROP.get(), Item.Properties()) }
    val PRESS_CAKE = item("press_cake", ::PressCakeItem)

    val THERMOS = item("thermos", ::ThermosItem)
    val WATER_THERMOS = item("water_thermos", ::WaterThermosItem)
    val UNBREWED_COFFEE_THERMOS = item("unbrewed_coffee_thermos") {
        UnbrewedThermosItem("tooltip.$MODID.thermos.unbrewed_coffee")
    }
    val UNBREWED_EPHEDRA_THERMOS = item("unbrewed_ephedra_thermos") {
        UnbrewedThermosItem("tooltip.$MODID.thermos.unbrewed_ephedra")
    }
    val COFFEE_THERMOS = item("coffee_thermos") {
        BrewedThermosItem(
            effectSupplier = { COFFEE_STIMULANT.get() },
            maxSips = THERMOS_SIPS,
            barColor = 0x8F5B34,
            effectTooltipKey = "tooltip.$MODID.thermos.coffee_effects"
        )
    }
    val EPHEDRA_THERMOS = item("ephedra_thermos") {
        BrewedThermosItem(
            effectSupplier = { EPHEDRA_STIMULANT.get() },
            maxSips = THERMOS_SIPS,
            barColor = 0x629654,
            effectTooltipKey = "tooltip.$MODID.thermos.ephedra_effects"
        )
    }

    val DYNAMITE = item("dynamite", ::DynamiteItem)

    val DYNAMITE_ENTITY: RegistryObject<EntityType<DynamiteEntity>> = EntityRegistry.entity(
        "dynamite",
        MobCategory.MISC,
        { type, level -> DynamiteEntity(type, level) }
    ) { builder ->
        builder.sized(0.25f, 0.25f)
            .clientTrackingRange(4)
            .updateInterval(10)
    }

    val ALL_CROPS get() = listOf(COFFEE_CROP, EPHEDRA_CROP, FLAX_CROP, RAPESEED_CROP, SOYBEAN_CROP)
    val ALL_WILD_PLANTS get() = listOf(WILD_COFFEE, WILD_EPHEDRA, WILD_FLAX, WILD_RAPESEED, WILD_SOYBEAN)

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerEntityRenderer(DYNAMITE_ENTITY.get()) { ThrownItemRenderer(it) }
    }

    override fun setRenderLayers() {
        @Suppress("DEPRECATION")
        (ALL_CROPS + ALL_WILD_PLANTS).forEach { block ->
            ItemBlockRenderTypes.setRenderLayer(block.get(), RenderType.cutout())
        }
    }

    fun registerCompostables() {
        ComposterBlock.COMPOSTABLES.put(COFFEE_BEANS.get(), 0.5f)
        ComposterBlock.COMPOSTABLES.put(EPHEDRA_SEEDS.get(), 0.3f)
        ComposterBlock.COMPOSTABLES.put(EPHEDRA_HERB.get(), 0.65f)
        ComposterBlock.COMPOSTABLES.put(FLAX_SEEDS.get(), 0.3f)
        ComposterBlock.COMPOSTABLES.put(FLAX_FIBER.get(), 0.65f)
        ComposterBlock.COMPOSTABLES.put(RAPESEED.get(), 0.3f)
        ComposterBlock.COMPOSTABLES.put(SOYBEAN.get(), 0.5f)
        ComposterBlock.COMPOSTABLES.put(PRESS_CAKE.get(), 0.85f)
    }

    init {
        ALL_CROPS.forEach { crop ->
            Supplier<Block> { crop.get() }.withTagDatagen(BlockTags.CROPS)
        }

        assignCategory(
            ItemCategory.Materials,
            COFFEE_BEANS, EPHEDRA_SEEDS, EPHEDRA_HERB, FLAX_SEEDS, FLAX_FIBER, FLAX_CLOTH,
            RAPESEED, SOYBEAN, PRESS_CAKE
        )

        assignCategory(
            ItemCategory.Gear,
            THERMOS, WATER_THERMOS, UNBREWED_COFFEE_THERMOS, UNBREWED_EPHEDRA_THERMOS,
            COFFEE_THERMOS, EPHEDRA_THERMOS, DYNAMITE
        )
    }

    private const val THERMOS_SIPS = 4
}
