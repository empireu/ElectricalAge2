package org.eln2.mc

import net.minecraft.advancements.critereon.StatePropertiesPredicate
import net.minecraft.client.renderer.block.model.BlockModel.GuiLight
import net.minecraft.core.HolderLookup
import net.minecraft.core.registries.Registries
import net.minecraft.data.PackOutput
import net.minecraft.data.loot.BlockLootSubProvider
import net.minecraft.data.recipes.*
import net.minecraft.data.tags.TagsProvider
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.ItemTags
import net.minecraft.tags.TagKey
import net.minecraft.world.flag.FeatureFlags
import net.minecraft.world.item.*
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.CropBlock
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.level.storage.loot.LootPool
import net.minecraft.world.level.storage.loot.LootTable
import net.minecraft.world.level.storage.loot.entries.LootItem
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction
import net.minecraft.world.level.storage.loot.predicates.LootItemBlockStatePropertyCondition
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator
import net.minecraftforge.client.model.generators.BlockStateProvider
import net.minecraftforge.client.model.generators.ItemModelBuilder
import net.minecraftforge.client.model.generators.ItemModelProvider
import net.minecraftforge.client.model.generators.loaders.DynamicFluidContainerModelBuilder
import net.minecraftforge.client.model.generators.loaders.ItemLayerModelBuilder
import net.minecraftforge.common.Tags
import net.minecraftforge.common.data.BlockTagsProvider
import net.minecraftforge.common.data.ExistingFileHelper
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.registries.ForgeRegistries
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.COULOMB
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.KILO
import org.ageseries.libage.data.MEGA
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.SECOND
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.content.MetalEquipment
import org.eln2.mc.common.content.modules.*
import org.eln2.mc.common.content.modules.Eln2ForgeFluids.requireBottle
import org.eln2.mc.common.content.modules.world.Eln2Ores
import org.eln2.mc.common.content.processing.AlloyingRecipe
import org.eln2.mc.common.content.processing.MoltenElectrolysisRecipe
import org.eln2.mc.common.content.processing.OilPressingRecipe
import org.eln2.mc.common.content.processing.ReactingRecipe
import org.eln2.mc.common.content.processing.ReactionConditions
import org.eln2.mc.common.content.processing.BurningRecipe
import org.eln2.mc.common.content.processing.HydrogenReductionRecipe
import org.eln2.mc.common.content.processing.NonSeparatedAqueousElectrolysisRecipe
import org.eln2.mc.common.content.processing.SeparatedAqueousElectrolysisRecipe
import org.eln2.mc.common.fluids.ForgeFluidRegistry
import org.eln2.mc.common.recipes.foundation.CatalyzedSimpleProcessingRecipeBuilder
import org.eln2.mc.common.recipes.foundation.DirectSimpleProcessingRecipeBuilder
import org.eln2.mc.common.recipes.foundation.Eln2WeightedItemIngredient
import org.eln2.mc.extensions.blockID
import org.eln2.mc.extensions.itemID
import java.util.concurrent.CompletableFuture
import java.util.function.Consumer
import java.util.function.Supplier

/**
 * Registers blocks dropping their block item when broken, from [ContentManager.SELF_DROP_BLOCKS_FOR_DATAGEN].
 * */
class Eln2BlockSelfDropLootDatagen : BlockLootSubProvider(emptySet(), FeatureFlags.REGISTRY.allFlags()) {
    override fun generate() {
        ContentManager.SELF_DROP_BLOCKS_FOR_DATAGEN.forEach { blockSupplier ->
            val block = blockSupplier.get()

            this.dropSelf(block)

            LOG.info("Registered self drop for {} ({})", block, block.blockID)
        }
    }

    override fun getKnownBlocks() = ContentManager.SELF_DROP_BLOCKS_FOR_DATAGEN.map {
        it.get()
    }
}

/**
 * Registers ore blocks dropping raw ore with default enchant configs, from [Eln2Ores.ORE_DROP_BLOCKS_FOR_DATAGEN].
 * */
class Eln2BlockOreDropLootDatagen : BlockLootSubProvider(emptySet(), FeatureFlags.REGISTRY.allFlags()) {
    override fun generate() {
        Eln2Ores.ORE_DROP_BLOCKS_FOR_DATAGEN.forEach { obj ->
            val raw = obj.rawOreItem.get()

            listOf(obj.oreBlock.get(), obj.deepslateOreBlock.get()).forEach { block ->
                this.add(block) {
                    createOreDrop(block, raw)
                }

                LOG.info("Registered ore drop for {} ({})", block, block.blockID)
            }
        }
    }

    override fun getKnownBlocks() = Eln2Ores.ORE_DROP_BLOCKS_FOR_DATAGEN.flatMap {
        listOf(it.oreBlock.get(), it.deepslateOreBlock.get())
    }
}

class Eln2CropLootDatagen : BlockLootSubProvider(emptySet(), FeatureFlags.REGISTRY.allFlags()) {
    override fun generate() {
        registerCrop(
            Eln2Agriculture.COFFEE_CROP.get(),
            Eln2Agriculture.COFFEE_BEANS.get(),
            2f, 4f,
            null, 0f, 0f
        )

        registerCrop(
            Eln2Agriculture.EPHEDRA_CROP.get(),
            Eln2Agriculture.EPHEDRA_SEEDS.get(),
            1f, 3f,
            Eln2Agriculture.EPHEDRA_HERB.get(), 1f, 2f
        )

        registerCrop(
            Eln2Agriculture.FLAX_CROP.get(),
            Eln2Agriculture.FLAX_SEEDS.get(),
            1f, 3f,
            Eln2Agriculture.FLAX_FIBER.get(), 2f, 3f
        )

        registerCrop(
            Eln2Agriculture.RAPESEED_CROP.get(),
            Eln2Agriculture.RAPESEED.get(),
            2f, 4f,
            null, 0f, 0f
        )

        registerCrop(
            Eln2Agriculture.SOYBEAN_CROP.get(),
            Eln2Agriculture.SOYBEAN.get(),
            2f, 4f,
            null, 0f, 0f
        )

        registerWild(Eln2Agriculture.WILD_COFFEE.get(), Eln2Agriculture.COFFEE_BEANS.get(), 1f, 2f, null, 0f, 0f)
        registerWild(
            Eln2Agriculture.WILD_EPHEDRA.get(),
            Eln2Agriculture.EPHEDRA_SEEDS.get(),
            1f, 2f,
            Eln2Agriculture.EPHEDRA_HERB.get(), 1f, 1f
        )
        registerWild(
            Eln2Agriculture.WILD_FLAX.get(),
            Eln2Agriculture.FLAX_SEEDS.get(),
            1f, 2f,
            Eln2Agriculture.FLAX_FIBER.get(), 1f, 2f
        )
        registerWild(Eln2Agriculture.WILD_RAPESEED.get(), Eln2Agriculture.RAPESEED.get(), 1f, 2f, null, 0f, 0f)
        registerWild(Eln2Agriculture.WILD_SOYBEAN.get(), Eln2Agriculture.SOYBEAN.get(), 1f, 2f, null, 0f, 0f)
    }

    private fun registerCrop(
        crop: CropBlock,
        seed: Item,
        minSeeds: Float,
        maxSeeds: Float,
        produce: Item?,
        minProduce: Float,
        maxProduce: Float
    ) {
        val matureCondition = LootItemBlockStatePropertyCondition.hasBlockStateProperties(crop)
            .setProperties(StatePropertiesPredicate.Builder.properties().hasProperty(CropBlock.AGE, crop.maxAge))

        val table = LootTable.lootTable()
            .withPool(
                LootPool.lootPool()
                    .setRolls(ConstantValue.exactly(1f))
                    .add(
                        LootItem.lootTableItem(seed)
                            .apply(SetItemCountFunction.setCount(UniformGenerator.between(minSeeds, maxSeeds)))
                            .`when`(matureCondition)
                            .otherwise(LootItem.lootTableItem(seed))
                    )
            )

        if (produce != null) {
            table.withPool(
                LootPool.lootPool()
                    .setRolls(ConstantValue.exactly(1f))
                    .`when`(matureCondition)
                    .add(
                        LootItem.lootTableItem(produce)
                            .apply(SetItemCountFunction.setCount(UniformGenerator.between(minProduce, maxProduce)))
                    )
            )
        }

        add(crop, applyExplosionDecay(crop, table))
    }

    private fun registerWild(
        wildBlock: Block,
        primary: Item,
        minPrimary: Float,
        maxPrimary: Float,
        secondary: Item?,
        minSecondary: Float,
        maxSecondary: Float
    ) {
        val table = LootTable.lootTable()
            .withPool(
                LootPool.lootPool()
                    .setRolls(ConstantValue.exactly(1f))
                    .add(
                        LootItem.lootTableItem(primary)
                            .apply(SetItemCountFunction.setCount(UniformGenerator.between(minPrimary, maxPrimary)))
                    )
            )

        if (secondary != null) {
            table.withPool(
                LootPool.lootPool()
                    .setRolls(ConstantValue.exactly(1f))
                    .add(
                        LootItem.lootTableItem(secondary)
                            .apply(SetItemCountFunction.setCount(UniformGenerator.between(minSecondary, maxSecondary)))
                    )
            )
        }

        add(wildBlock, applyExplosionDecay(wildBlock, table))
    }

    override fun getKnownBlocks(): List<Block> =
        Eln2Agriculture.ALL_CROPS.map { it.get() } + Eln2Agriculture.ALL_WILD_PLANTS.map { it.get() }
}

/**
 * Registers tags for blocks, from [ContentManager.BLOCK_TAGS_FOR_DATAGEN].
 * */
class Eln2BlockTagsDatagen(output: PackOutput, lookupProvider: CompletableFuture<HolderLookup.Provider>, existingFileHelper: ExistingFileHelper) : BlockTagsProvider(output, lookupProvider, MODID, existingFileHelper) {
    override fun addTags(provider: HolderLookup.Provider) {
        ContentManager.BLOCK_TAGS_FOR_DATAGEN.forEach { (blockSupplier, tagKey) ->
            val block = blockSupplier.get()

            tag(tagKey).add(block)

            LOG.info(
                "Registered block tag {} for {}",
                tagKey,
                block
            )
        }

        val unmovableBlocks = tag(TagKey.create(Registries.BLOCK, ResourceLocation("forge", "relocation_not_supported")))

        BlockRegistry.BLOCKS.entries.map { it.get() }.filter { it is EntityBlock }.forEach { unmovableBlocks.add(it) }
    }
}

/**
 * Generates item tag JSON files from [ContentManager.ITEM_TAGS_FOR_DATAGEN].
 * Tags our items with forge convention tags (e.g. `forge:ingots/tin`) so other mods' recipes that accept those tags can consume our items, and our recipes can accept their items.
 * */
class Eln2ItemTagsDatagen(output: PackOutput, lookupProvider: CompletableFuture<HolderLookup.Provider>, existingFileHelper: ExistingFileHelper) : TagsProvider<Item>(output, Registries.ITEM, lookupProvider, MODID, existingFileHelper) {
    override fun addTags(provider: HolderLookup.Provider) {
        ContentManager.ITEM_TAGS_FOR_DATAGEN.forEach { (itemSupplier, tagKey) ->
            val item = itemSupplier.get()
            val itemKey = ForgeRegistries.ITEMS.getResourceKey(item).orElseThrow()

            tag(tagKey).add(itemKey)

            LOG.info("Registered item tag {} for {} ({})", tagKey, item, item.itemID)
        }

        Eln2Tools.METAL_EQUIPMENT.forEach { equipment ->
            equipment.tags.forEach { (tagKey, item) ->
                tag(tagKey).add(ForgeRegistries.ITEMS.getResourceKey(item.get()).orElseThrow())
            }
        }

        tag(Eln2Agriculture.THERMOS_INSULATION_TAG)
            .addTag(ItemTags.WOOL)
            .add(ForgeRegistries.ITEMS.getResourceKey(Eln2Agriculture.FLAX_CLOTH.get()).orElseThrow())

        tag(Eln2Agriculture.DYNAMITE_ABSORBENT_TAG)
            .add(ForgeRegistries.ITEMS.getResourceKey(Eln2Agriculture.PRESS_CAKE.get()).orElseThrow())
            .add(ForgeRegistries.ITEMS.getResourceKey(Items.CLAY_BALL).orElseThrow())
            .add(ForgeRegistries.ITEMS.getResourceKey(Items.SAND).orElseThrow())
            .add(ForgeRegistries.ITEMS.getResourceKey(Items.RED_SAND).orElseThrow())

        tag(Eln2Agriculture.DYNAMITE_FUSE_TAG)
            .add(ForgeRegistries.ITEMS.getResourceKey(Items.STRING).orElseThrow())
            .add(ForgeRegistries.ITEMS.getResourceKey(Eln2Agriculture.FLAX_FIBER.get()).orElseThrow())
    }
}

/**
 * Generates the block model from [Eln2Ores.ORE_FOR_MODEL_DATAGEN], which is built by [Eln2Ores.withModelDatagen] which registers tints on indices we use in the models.
 * */
class Eln2BlockStateProviderDatagen(output: PackOutput, existingFileHelper: ExistingFileHelper) : BlockStateProvider(output, MODID, existingFileHelper) {
    override fun registerStatesAndModels() {
        Eln2Ores.ORE_FOR_MODEL_DATAGEN.forEach { obj ->
            oreBlockModel(obj.oreBlock.get(), "block/stone")
            oreBlockModel(obj.deepslateOreBlock.get(), "block/deepslate")
        }
    }

    private fun oreBlockModel(oreBlock: Block, baseTexture: String) {
        /**
         * Creates a model using two overlay textures:
         * - Stone or deepslate base
         * - Overlay texture we prepared (see the markdown file), with tint index `1` (which we register into)
         * */
        val model = models().getBuilder(oreBlock.blockID.path)
            .renderType("minecraft:cutout")
            .parent(models().getExistingFile(mcLoc("block/block")))
            .texture("particle", mcLoc(baseTexture))
            .element()
                .from(0f, 0f, 0f)
                .to(16f, 16f, 16f)
                .allFaces { face, builder ->
                    builder
                        .texture("#base")
                        .cullface(face)
                }
                .end()
            .element()
                .from(0f, 0f, 0f)
                .to(16f, 16f, 16f)
                .allFaces { face, builder ->
                    builder
                        .texture("#overlay")
                        .cullface(face)
                        .tintindex(1)
                }
                .end()
            .texture("base", mcLoc(baseTexture))
            .texture("overlay", modLoc("block/ore_overlay"))

        simpleBlock(oreBlock, model)
    }
}

/**
 * - Registers raw ore smelting, ore item smelting, raw ore blasting, from [Eln2Ores.ORE_SMELTING_FOR_DATAGEN].
 * - Registers assembly and disassembly recipes, from [Eln2Processing.PROCESSING_MACHINES_FOR_VISUAL_REGISTRATION_AND_DATAGEN].
 * - Registers recipes from all repositories in [Eln2Ingredients].
 * - Builds manual recipes.
 * */
class Eln2RecipeProviderDatagen(output: PackOutput) : RecipeProvider(output) {
    /**
     * Returns an [Ingredient] that prefers the forge convention tag for [item] if one exists, falling back to a concrete item ingredient. This lets our recipes accept items from other mods that are registered to the same forge convention tag.
     */
    private fun taggedIngredient(item: Item): Ingredient {
        val tag = ContentManager.tagForItem(item)

        return if (tag != null && tag.location.namespace != MODID) {
            Ingredient.of(tag)
        }
        else {
            Ingredient.of(item)
        }
    }

    private fun buildManualRecipes(pWriter: Consumer<FinishedRecipe?>) {
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2ForgeFluids.INSULATING_VARNISH.requireBottle().bottleItem.get())
            .requires(Eln2ForgeFluids.NAPHTHA.requireBottle().bottleItem.get())
            .requires(Eln2Ingredients.RAW_RESIN.get())
            .requires(Items::GLASS_BOTTLE)
            .unlockedBy("has_raw_resin", has(Eln2Ingredients.RAW_RESIN.get()))
            .save(pWriter, resource("crafting/insulating_varnish_bottle_from_resin"))
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Items.WHITE_DYE)
            .requires(Eln2Ingredients.GYPSUM.get())
            .unlockedBy("has_gypsum", has(Eln2Ingredients.GYPSUM.get()))
            .save(pWriter, resource("crafting/white_dye_from_gypsum"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Ingredients.CREOSOTE_BRUSH.get())
            .requires(Eln2ForgeFluids.CREOSOTE.requireBottle().bottleItem.get())
            .requires(Items.BRUSH)
            .unlockedBy("has_creosote_bottle", has(Eln2ForgeFluids.CREOSOTE.requireBottle().bottleItem.get()))
            .save(pWriter, resource("crafting/creosote_brush"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Ingredients.ENAMEL_BRUSH.get())
            .requires(Eln2ForgeFluids.INSULATING_VARNISH.requireBottle().bottleItem.get())
            .requires(Items.BRUSH)
            .unlockedBy("has_insulating_varnish_bottle", has(Eln2ForgeFluids.INSULATING_VARNISH.requireBottle().bottleItem.get()))
            .save(pWriter, resource("crafting/enamel_brush"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.ENAMELED_COPPER_WIRE.get(), 8)
            .pattern("WWW")
            .pattern("WBW")
            .pattern("WWW")
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('B', Eln2Ingredients.ENAMEL_BRUSH.get())
            .unlockedBy("has_enamel_brush", has(Eln2Ingredients.ENAMEL_BRUSH.get()))
            .save(pWriter, resource("crafting/enameled_copper_wire"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.CARBON_PUTTY.get(), 8)
            .pattern("CCC")
            .pattern("CBC")
            .pattern("CCC")
            .define('C', Eln2Ingredients.COKE_DUST.get())
            .define('B', Eln2ForgeFluids.PITCH.requireBottle().bottleItem.get())
            .unlockedBy("has_coke_dust", has(Eln2Ingredients.COKE_DUST.get()))
            .save(pWriter, resource("crafting/carbon_putty"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.TUNGSTEN_TRIOXIDE_PASTE.get(), 8)
            .pattern("TTT")
            .pattern("TBT")
            .pattern("TTT")
            .define('T', Eln2Ingredients.TUNGSTEN_TRIOXIDE_DUST.get())
            .define('B', Eln2ForgeFluids.PITCH.requireBottle().bottleItem.get())
            .unlockedBy("has_tungsten_trioxide_dust", has(Eln2Ingredients.TUNGSTEN_TRIOXIDE_DUST.get()))
            .save(pWriter, resource("crafting/tungsten_trioxide_paste"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.RAW_CARBON_BRUSH.get())
            .pattern("CCW")
            .define('C', Eln2Ingredients.CARBON_PUTTY.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_putty", has(Eln2Ingredients.CARBON_PUTTY.get()))
            .save(pWriter, resource("crafting/raw_carbon_brush"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.RAW_CARBON_ANODE.get(), 2)
            .pattern(" W ")
            .pattern("CCC")
            .pattern("CCC")
            .define('C', Eln2Ingredients.CARBON_PUTTY.get())
            .define('W', Eln2Ingredients.STEEL_WIRE.get())
            .unlockedBy("has_putty", has(Eln2Ingredients.CARBON_PUTTY.get()))
            .save(pWriter, resource("crafting/raw_carbon_anode"))

        SimpleCookingRecipeBuilder.smelting(
            Ingredient.of(Eln2Ingredients.RAW_CARBON_ANODE.get()),
            RecipeCategory.MISC,
            Eln2Ingredients.CARBON_ANODE.get(),
            0.5f,
            200
        )
            .unlockedBy("has_raw_carbon_anode", has(Eln2Ingredients.RAW_CARBON_ANODE.get()))
            .save(pWriter, resource("smelting/carbon_anode"))

        SimpleCookingRecipeBuilder.smelting(Ingredient.of(Eln2Ingredients.RAW_CARBON_BRUSH.get()), RecipeCategory.MISC, Eln2Ingredients.CARBON_BRUSH.get(), 0.5f, 200)
            .unlockedBy("has_raw_carbon_brush", has(Eln2Ingredients.RAW_CARBON_BRUSH.get()))
            .save(pWriter, resource("smelting/raw_carbon_brush_to_carbon_brush_smelting"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.IRON_AXLE_MOUNT.get(), 4)
            .pattern(" I ")
            .pattern("P P")
            .pattern(" I ")
            .define('I', Items::IRON_INGOT)
            .define('P', Eln2Ingredients.IRON_PLATE.get())
            .unlockedBy("has_iron_plate", has(Eln2Ingredients.IRON_PLATE.get()))
            .save(pWriter, resource("crafting/iron_axle_mount"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.IRON_GEAR.get(), 4)
            .pattern(" I ")
            .pattern("IPI")
            .pattern(" I ")
            .define('I', Items::IRON_INGOT)
            .define('P', Eln2Ingredients.IRON_PLATE.get())
            .unlockedBy("has_iron_plate", has(Eln2Ingredients.IRON_PLATE.get()))
            .save(pWriter, resource("crafting/iron_gear"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.HARDWOOD_GEAR.get(), 2)
            .pattern(" P ")
            .pattern("PSP")
            .pattern(" P ")
            .define('P', Eln2ConventionTags.HARDWOOD_PLANKS)
            .define('S', Tags.Items.RODS_WOODEN)
            .unlockedBy("has_planks", has(Eln2ConventionTags.HARDWOOD_PLANKS))
            .save(pWriter, resource("crafting/hardwood_gear"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.WOODEN_STRAIGHT_JOINT.partInfo.item.get(), 4)
            .pattern(" P ")
            .pattern("SLS")
            .pattern(" P ")
            .define('P', Eln2ConventionTags.HARDWOOD_PLANKS)
            .define('S', Tags.Items.RODS_WOODEN)
            .define('L', ItemTags.LOGS)
            .unlockedBy("has_planks", has(Eln2ConventionTags.HARDWOOD_PLANKS))
            .save(pWriter, resource("crafting/wooden_straight_joint"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.WOODEN_HUB_JOINT.partInfo.item.get(), 2)
            .pattern(" G ")
            .pattern("SLS")
            .pattern(" G ")
            .define('G', Eln2Ingredients.HARDWOOD_GEAR.get())
            .define('S', Tags.Items.RODS_WOODEN)
            .define('L', ItemTags.LOGS)
            .unlockedBy("has_gear", has(Eln2Ingredients.HARDWOOD_GEAR.get()))
            .save(pWriter, resource("crafting/wooden_hub_joint"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.WOODEN_GEARBOX_2.partInfo.item.get())
            .pattern("PPP")
            .pattern("LGG")
            .pattern("P L")
            .define('P', Eln2ConventionTags.HARDWOOD_PLANKS)
            .define('L', ItemTags.LOGS)
            .define('G', Eln2Ingredients.HARDWOOD_GEAR.get())
            .unlockedBy("has_gear", has(Eln2Ingredients.HARDWOOD_GEAR.get()))
            .save(pWriter, resource("crafting/wooden_gearbox_2"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.WOODEN_GEARBOX_4.partInfo.item.get())
            .pattern("GPG")
            .pattern("LBG")
            .pattern("P P")
            .define('G', Eln2Ingredients.HARDWOOD_GEAR.get())
            .define('L', ItemTags.LOGS)
            .define('B', Eln2Kinetic.WOODEN_GEARBOX_2.partInfo.item.get())
            .define('P', Eln2ConventionTags.HARDWOOD_PLANKS)
            .unlockedBy("has_gearbox", has(Eln2Kinetic.WOODEN_GEARBOX_2.partInfo.item.get()))
            .save(pWriter, resource("crafting/wooden_gearbox_4"))

        CatalyzedSimpleProcessingRecipeBuilder(Eln2Processing.EXTRUDING_RECIPE)
            .withInput(Eln2Ingredients.HOT_IRON_INGOT.get())
            .withCatalyst(Eln2Processing.EXTRUDER_SHAFT_DIE.get())
            .withOutput(Eln2Ingredients.IRON_SHAFT.get())
            .withDuration(20.0)
            .unlockedBy("has_shaft_die", has(Eln2Processing.EXTRUDER_SHAFT_DIE.get()))
            .save(pWriter, resource("extruding/iron_shaft"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.PRIMITIVE_STANDARD_IRON_STRAIGHT_JOINT.partInfo.item.get(), 4)
            .pattern(" L ")
            .pattern("BSB")
            .pattern(" P ")
            .define('L', Eln2Ingredients.CREOSOTE_BRUSH.get())
            .define('B', Eln2Ingredients.IRON_AXLE_MOUNT.get())
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .define('P', Eln2Ingredients.IRON_PLATE.get())
            .unlockedBy("has_mount", has(Eln2Ingredients.IRON_AXLE_MOUNT.get()))
            .save(pWriter, resource("crafting/primitive_standard_iron_straight_joint"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.PRIMITIVE_STANDARD_IRON_HUB_JOINT.partInfo.item.get(), 4)
            .pattern("LM ")
            .pattern("RGR")
            .pattern(" M ")
            .define('L', Eln2Ingredients.CREOSOTE_BRUSH.get())
            .define('M', Eln2Ingredients.IRON_AXLE_MOUNT.get())
            .define('R', Eln2Ingredients.IRON_SHAFT.get())
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .unlockedBy("has_gear", has(Eln2Ingredients.IRON_GEAR.get()))
            .save(pWriter, resource("crafting/primitive_standard_iron_hub_joint"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.HAND_CRANK_PART.item.get())
            .pattern("SI ")
            .pattern("PIP")
            .pattern("WWW")
            .define('S', Tags.Items.RODS_WOODEN)
            .define('I', Items.IRON_INGOT)
            .define('P', ItemTags.PLANKS)
            .define('W', ItemTags.WOODEN_SLABS)
            .unlockedBy("has_iron_ingot", has(Items.IRON_INGOT))
            .save(pWriter, resource("crafting/hand_crank"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.WATER_WHEEL_BLOCK_ITEM.get())
            .pattern("PLP")
            .pattern("LSL")
            .pattern("PLP")
            .define('P', ItemTags.PLANKS)
            .define('L', ItemTags.LOGS)
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .unlockedBy("has_shaft", has(Eln2Ingredients.IRON_SHAFT.get()))
            .save(pWriter, resource("crafting/water_wheel"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.HARVESTER_BLOCK_ITEM.get())
            .pattern("BBB")
            .pattern("PGP")
            .pattern("SFP")
            .define('B', Eln2Ingredients.STEEL_BLADE.get())
            .define('S', Eln2Ingredients.STEEL_SHAFT.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('G', Eln2Ingredients.STEEL_GEAR.get())
            .define('F', Eln2Ingredients.MACHINE_FRAME.get())
            .unlockedBy("has_steel_blade", has(Eln2Ingredients.STEEL_BLADE.get()))
            .save(pWriter, resource("crafting/harvester"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.IRON_GEARBOX_2.partInfo.item.get())
            .pattern("PLP")
            .pattern("SGG")
            .pattern("PMS")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('L', Eln2Ingredients.CREOSOTE_BRUSH.get())
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .unlockedBy("has_gear", has(Eln2Ingredients.IRON_GEAR.get()))
            .save(pWriter, resource("crafting/iron_gearbox_2"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.IRON_GEARBOX_4.partInfo.item.get())
            .pattern("GLG")
            .pattern("SBG")
            .pattern("P P")
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .define('L', Eln2Ingredients.CREOSOTE_BRUSH.get())
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .define('B', Eln2Kinetic.IRON_GEARBOX_2.partInfo.item.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_gearbox", has(Eln2Kinetic.IRON_GEARBOX_2.partInfo.item.get()))
            .save(pWriter, resource("crafting/iron_gearbox_4"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.STEEL_STRAIGHT_JOINT.partInfo.item.get(), 4)
            .pattern("BSB")
            .pattern("PPP")
            .define('B', Eln2Ingredients.BALL_BEARING.get())
            .define('S', Eln2Ingredients.STEEL_SHAFT.get())
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .unlockedBy("has_ball_bearing", has(Eln2Ingredients.BALL_BEARING.get()))
            .save(pWriter, resource("crafting/steel_straight_joint"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.STEEL_HUB_JOINT.partInfo.item.get(), 4)
            .pattern("BSB")
            .pattern("SGS")
            .pattern("BPB")
            .define('B', Eln2Ingredients.BALL_BEARING.get())
            .define('S', Eln2Ingredients.STEEL_SHAFT.get())
            .define('G', Eln2Ingredients.STEEL_GEAR.get())
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .unlockedBy("has_ball_bearing", has(Eln2Ingredients.BALL_BEARING.get()))
            .save(pWriter, resource("crafting/steel_hub_joint"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.STEEL_GEARBOX_2.partInfo.item.get())
            .pattern("PPP")
            .pattern("SGG")
            .pattern("BMB")
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('S', Eln2Ingredients.STEEL_SHAFT.get())
            .define('G', Eln2Ingredients.STEEL_GEAR.get())
            .define('B', Eln2Ingredients.BALL_BEARING.get())
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .unlockedBy("has_ball_bearing", has(Eln2Ingredients.BALL_BEARING.get()))
            .save(pWriter, resource("crafting/steel_gearbox_2"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.STEEL_GEARBOX_4.partInfo.item.get())
            .pattern("G G")
            .pattern("SXG")
            .pattern("P P")
            .define('G', Eln2Ingredients.STEEL_GEAR.get())
            .define('S', Eln2Ingredients.STEEL_SHAFT.get())
            .define('X', Eln2Kinetic.STEEL_GEARBOX_2.partInfo.item.get())
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .unlockedBy("has_gearbox", has(Eln2Kinetic.STEEL_GEARBOX_2.partInfo.item.get()))
            .save(pWriter, resource("crafting/steel_gearbox_4"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.IRON_FLYWHEEL_PART.item.get())
            .pattern("BPB")
            .pattern("ASA")
            .pattern("BPB")
            .define('B', Items.IRON_BLOCK)
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('A', Eln2Ingredients.IRON_AXLE_MOUNT.get())
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .unlockedBy("has_shaft", has(Eln2Ingredients.IRON_SHAFT.get()))
            .save(pWriter, resource("crafting/iron_flywheel"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.STIRLING_ENGINE_BLOCK.item.get())
            .pattern("CBC")
            .pattern("EKE")
            .pattern("CPC")
            .define('C', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('B', Eln2Ingredients.BALL_BEARING.get())
            .define('E', Eln2Ingredients.ENGINE_CYLINDER.get())
            .define('K', Eln2Ingredients.CRANKSHAFT.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_engine_cylinder", has(Eln2Ingredients.ENGINE_CYLINDER.get()))
            .save(pWriter, resource("crafting/stirling_engine"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.STEEL_FLYWHEEL_PART.item.get())
            .pattern("SSS")
            .pattern("BFB")
            .pattern("SSS")
            .define('S', taggedIngredient(Eln2Ingredients.STEEL_INGOT.get()))
            .define('B', Eln2Ingredients.BALL_BEARING.get())
            .define('F', Eln2Kinetic.IRON_FLYWHEEL_PART.item.get())
            .unlockedBy("has_steel_ingot", has(Eln2Ingredients.STEEL_INGOT.get()))
            .save(pWriter, resource("crafting/steel_flywheel"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.FRICTION_CLUTCH_PART.item.get())
            .pattern("ACA")
            .pattern("SFS")
            .pattern("PRP")
            .define('A', Eln2Ingredients.ASBESTOS_FIBER.get())
            .define('C', Eln2Ingredients.COPPER_COIL.get())
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .define('F', Eln2Ingredients.IRON_AXLE_MOUNT.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('R', Items.REDSTONE)
            .unlockedBy("has_shaft", has(Eln2Ingredients.IRON_SHAFT.get()))
            .save(pWriter, resource("crafting/friction_clutch"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.SHAFT_BRAKE_PART.item.get())
            .pattern("APA")
            .pattern("SMS")
            .pattern("UCU")
            .define('A', Eln2Ingredients.ASBESTOS_FIBER.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .define('M', Eln2Ingredients.IRON_AXLE_MOUNT.get())
            .define('U', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('C', Eln2Ingredients.COPPER_COIL.get())
            .unlockedBy("has_shaft", has(Eln2Ingredients.IRON_SHAFT.get()))
            .save(pWriter, resource("crafting/shaft_brake"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Petroleum.WELL_CASING.item.get(), 6)
            .pattern("T")
            .pattern("T")
            .pattern("T")
            .define('T', Eln2Ingredients.STEEL_TUBE.get())
            .unlockedBy("has_steel_tube", has(Eln2Ingredients.STEEL_TUBE.get()))
            .save(pWriter, resource("crafting/well_casing"))

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, Eln2Petroleum.ASPHALT.item.get(), 16)
            .pattern("GSG")
            .pattern("SBS")
            .pattern("GSG")
            .define('G', Items.GRAVEL)
            .define('S', Items.SAND)
            .define('B', Eln2ForgeFluids.BITUMEN.bucket.get())
            .unlockedBy("has_bitumen", has(Eln2ForgeFluids.BITUMEN.bucket.get()))
            .save(pWriter, resource("crafting/asphalt"))

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, Eln2Petroleum.MARKED_ASPHALT.item.get(), 8)
            .pattern("AAA")
            .pattern("AWA")
            .pattern("AAA")
            .define('A', Eln2Petroleum.ASPHALT.item.get())
            .define('W', Items.WHITE_DYE)
            .unlockedBy("has_asphalt", has(Eln2Petroleum.ASPHALT.item.get()))
            .save(pWriter, resource("crafting/marked_asphalt"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2PowerDevices.TESLA_COIL_BLOCK_ITEM.get())
            .pattern("PVP")
            .pattern("HFH")
            .pattern("KCK")
            .define('P', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('V', Eln2Ingredients.VACUUM_TUBE.get())
            .define('H', Eln2Ingredients.HIGH_VOLTAGE_COIL.get())
            .define('F', Eln2Ingredients.MACHINE_FRAME.get())
            .define('K', Eln2Ingredients.CAPACITOR.get())
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .unlockedBy("has_high_voltage_coil", has(Eln2Ingredients.HIGH_VOLTAGE_COIL.get()))
            .save(pWriter, resource("crafting/tesla_coil"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2PowerDevices.COOLING_FAN_BLOCK.item.get())
            .pattern("BPB")
            .pattern("PMP")
            .pattern("BUB")
            .define('B', Items.IRON_BARS)
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('M', Eln2Ingredients.BRUSHED_DC_MOTOR.get())
            .define('U', Eln2Ingredients.BLOWER.get())
            .unlockedBy("has_blower", has(Eln2Ingredients.BLOWER.get()))
            .save(pWriter, resource("crafting/cooling_fan"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2PowerDevices.KINETIC_COOLING_FAN_BLOCK.item.get())
            .pattern("BPB")
            .pattern("GSG")
            .pattern("BUB")
            .define('B', Items.IRON_BARS)
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .define('U', Eln2Ingredients.BLOWER.get())
            .unlockedBy("has_blower", has(Eln2Ingredients.BLOWER.get()))
            .save(pWriter, resource("crafting/kinetic_cooling_fan"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2PowerDevices.SUCTION_COLLECTOR_BLOCK.item.get())
            .pattern("BBB")
            .pattern("PMP")
            .pattern("UHP")
            .define('B', Items.IRON_BARS)
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('M', Eln2Ingredients.BRUSHED_DC_MOTOR.get())
            .define('H', Items.HOPPER)
            .define('U', Eln2Ingredients.BLOWER.get())
            .unlockedBy("has_blower", has(Eln2Ingredients.BLOWER.get()))
            .save(pWriter, resource("crafting/suction_collector"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Storage.BRONZE_CRATE_ITEM.get())
            .pattern("PBP")
            .pattern("BCB")
            .pattern("PBP")
            .define('P', taggedIngredient(Eln2Ingredients.BRONZE_PLATE.get()))
            .define('B', taggedIngredient(Eln2Ingredients.BRONZE_INGOT.get()))
            .define('C', Tags.Items.CHESTS_WOODEN)
            .unlockedBy("has_bronze_ingot", has(Eln2Ingredients.BRONZE_INGOT.get()))
            .save(pWriter, resource("crafting/bronze_crate"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Storage.STEEL_CABINET_ITEM.get())
            .pattern("PSP")
            .pattern("SCS")
            .pattern("PSP")
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('S', taggedIngredient(Eln2Ingredients.STEEL_INGOT.get()))
            .define('C', Tags.Items.CHESTS_WOODEN)
            .unlockedBy("has_steel_plate", has(Eln2Ingredients.STEEL_PLATE.get()))
            .save(pWriter, resource("crafting/steel_cabinet"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2PowerDevices.PRIMITIVE_RF_EXPORTER_BLOCK.item.get())
            .pattern("CRC")
            .pattern("RBR")
            .pattern("PMP")
            .define('C', Eln2Ingredients.COPPER_COIL.get())
            .define('R', Items.REDSTONE)
            .define('B', Eln2Ingredients.BRUSHED_DC_MOTOR.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .unlockedBy("has_brushed_dc_motor", has(Eln2Ingredients.BRUSHED_DC_MOTOR.get()))
            .save(pWriter, resource("crafting/primitive_rf_exporter"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2PowerDevices.RF_EXPORTER_BLOCK.item.get())
            .pattern("CTC")
            .pattern("RBR")
            .pattern("PMP")
            .define('C', Eln2Ingredients.COPPER_COIL.get())
            .define('T', Eln2Ingredients.TUBE_INVERTER.get())
            .define('R', Items.REDSTONE)
            .define('B', Items.REDSTONE_BLOCK)
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .unlockedBy("has_tube_inverter", has(Eln2Ingredients.TUBE_INVERTER.get()))
            .save(pWriter, resource("crafting/rf_exporter"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.SPRINKLER_BLOCK.item.get(), 2)
            .pattern("BBB")
            .pattern(" P ")
            .pattern(" I ")
            .define('B', taggedIngredient(Eln2Ingredients.BRONZE_INGOT.get()))
            .define('P', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .define('I', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_fluid_pipe", has(Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get()))
            .save(pWriter, resource("crafting/sprinkler"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2PowerDevices.TRANSPORTER_CARD.get())
            .requires(Eln2Ingredients.SOLID_STATE_CIRCUIT.get())
            .requires(Eln2Ingredients.BAKELITE.get())
            .requires(Items.ENDER_PEARL)
            .unlockedBy("has_solid_state_circuit", has(Eln2Ingredients.SOLID_STATE_CIRCUIT.get()))
            .save(pWriter, resource("crafting/transporter_card"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.COKE_OVEN_BLOCK_ITEM.get())
            .pattern("PBP")
            .pattern("B B")
            .pattern("BFB")
            .define('P', Eln2Ingredients.IRON_PLATE.get())
            .define('B', Items.BRICKS)
            .define('F', Items.FURNACE)
            .unlockedBy("has_bricks", has(Items.BRICKS))
            .save(pWriter, resource("crafting/coke_oven"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get(), 8)
            .pattern("PPP")
            .define('P', Eln2Ingredients.IRON_PLATE.get())
            .unlockedBy("has_iron_plate", has(Eln2Ingredients.IRON_PLATE.get()))
            .save(pWriter, resource("crafting/fluid_pipe"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.CENTRIFUGAL_PUMP_BLOCK.item.get())
            .pattern("PFP")
            .pattern("SIF")
            .pattern("RFB")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('F', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .define('S', Eln2Ingredients.STEEL_SHAFT.get())
            .define('I', Eln2Ingredients.IMPELLER.get())
            .define('R', Eln2Ingredients.RUBBER.get())
            .define('B', Eln2Ingredients.BALL_BEARING.get())
            .unlockedBy("has_impeller", has(Eln2Ingredients.IMPELLER.get()))
            .save(pWriter, resource("crafting/centrifugal_pump"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.CONVEYOR_BELT_BLOCK.item.get(), 4)
            .pattern("RRR")
            .pattern("PSP")
            .define('R', Ingredient.of(Eln2Ingredients.RUBBER.get(), Items.LEATHER))
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .unlockedBy("has_shaft", has(Eln2Ingredients.IRON_SHAFT.get()))
            .save(pWriter, resource("crafting/conveyor_belt"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.CONVEYOR_BELT_BLOCK.item.get(), 8)
            .pattern("NNN")
            .pattern("PSP")
            .define('N', Eln2Ingredients.NYLON.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .unlockedBy("has_nylon", has(Eln2Ingredients.NYLON.get()))
            .save(pWriter, resource("crafting/conveyor_belt_from_nylon"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.BUCKET_ELEVATOR_BLOCK.item.get())
            .pattern("PBP")
            .pattern("PSP")
            .pattern("PGP")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('B', Items.BUCKET)
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .unlockedBy("has_shaft", has(Eln2Ingredients.IRON_SHAFT.get()))
            .save(pWriter, resource("crafting/bucket_elevator"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.BUCKET_ELEVATOR_FRAME_BLOCK.item.get(), 4)
            .pattern("BPB")
            .pattern("B B")
            .pattern("BPB")
            .define('B', Items.IRON_BARS)
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_bucket_elevator", has(Eln2Kinetic.BUCKET_ELEVATOR_BLOCK.item.get()))
            .save(pWriter, resource("crafting/bucket_elevator_frame"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.SORTING_BELT_BLOCK.item.get())
            .pattern("PCP")
            .pattern("P P")
            .pattern(" B ")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('B', Eln2Kinetic.CONVEYOR_BELT_BLOCK.item.get())
            .unlockedBy("has_conveyor_belt", has(Eln2Kinetic.CONVEYOR_BELT_BLOCK.item.get()))
            .save(pWriter, resource("crafting/sorting_belt"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2ForgeFluids.GAS_RELEASE_BLOCK.item.get())
            .pattern("PG")
            .define('P', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .define('G', Items.IRON_TRAPDOOR)
            .unlockedBy("has_fluid_pipe", has(Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get()))
            .save(pWriter, resource("crafting/gas_release"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2ForgeFluids.DRAIN_BLOCK.item.get())
            .pattern(" B ")
            .pattern("SPS")
            .pattern("SSS")
            .define('B', Items.IRON_BARS)
            .define('P', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .define('S', Items.SMOOTH_STONE)
            .unlockedBy("has_fluid_pipe", has(Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get()))
            .save(pWriter, resource("crafting/drain"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2ForgeFluids.FLUID_PIPE_INSERTION_VALVE.get())
            .pattern(" G ")
            .pattern("IPI")
            .define('I', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('G', Items.GLASS_PANE)
            .define('P', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .unlockedBy("has_fluid_pipe", has(Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get()))
            .save(pWriter, resource("crafting/fluid_pipe_insertion_valve"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2ForgeFluids.FLUID_PIPE_EXTRACTION_VALVE.get())
            .pattern(" R ")
            .pattern("PGP")
            .pattern(" S ")
            .define('R', Items.REDSTONE)
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .define('S', Items.PISTON)
            .unlockedBy("has_iron_gear", has(Eln2Ingredients.IRON_GEAR.get()))
            .save(pWriter, resource("crafting/fluid_pipe_extraction_valve"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get())
            .pattern("CPC")
            .pattern("CPC")
            .pattern("CPC")
            .define('C', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('P', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .unlockedBy("has_copper_plate", has(Eln2Ingredients.COPPER_PLATE.get()))
            .save(pWriter, resource("crafting/pipe_heat_exchange_assembly"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK.get())
            .pattern(" P ")
            .pattern("PAP")
            .pattern(" P ")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('A', Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get())
            .unlockedBy("has_pipe_heat_exchange_assembly", has(Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get()))
            .save(pWriter, resource("crafting/condenser_distillation_module"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.INSULATED_DISTILLATION_MODULE_BLOCK.get())
            .pattern(" F ")
            .pattern("FAF")
            .pattern(" F ")
            .define('F', Eln2Ingredients.ASBESTOS_FIBER.get())
            .define('A', Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get())
            .unlockedBy("has_asbestos_fiber", has(Eln2Ingredients.ASBESTOS_FIBER.get()))
            .save(pWriter, resource("crafting/insulated_distillation_module"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.DISTILLATION_COLUMN_BLOCK.item.get())
            .pattern("AIA")
            .pattern("IPI")
            .pattern("AIA")
            .define('A', Eln2Ingredients.ASBESTOS_FIBER.get())
            .define('I', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('P', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .unlockedBy("has_asbestos_fiber", has(Eln2Ingredients.ASBESTOS_FIBER.get()))
            .save(pWriter, resource("crafting/distillation_column"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.FRACTIONATING_BASE_BLOCK.item.get())
            .pattern("BTB")
            .pattern("HCH")
            .pattern("B B")
            .define('B', taggedIngredient(Eln2Ingredients.BRONZE_PLATE.get()))
            .define('T', Eln2ForgeFluids.IRON_TANK.blockAndItem.item.get())
            .define('H', Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get())
            .define('C', Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get())
            .unlockedBy("has_pipe_heat_exchange_assembly", has(Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get()))
            .save(pWriter, resource("crafting/fractionating_base"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.FRACTIONATING_TRAY_BLOCK.item.get())
            .pattern("BIB")
            .pattern("AGA")
            .pattern("BIB")
            .define('B', Eln2Ingredients.BUBBLE_CAP.get())
            .define('A', Eln2Ingredients.ASBESTOS_FIBER.get())
            .define('I', taggedIngredient(Eln2Ingredients.BRONZE_PLATE.get()))
            .define('G', Items.GLASS)
            .unlockedBy("has_bubble_cap", has(Eln2Ingredients.BUBBLE_CAP.get()))
            .save(pWriter, resource("crafting/fractionating_tray"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.BUBBLE_CAP.get(), 4)
            .pattern(" P ")
            .pattern("P P")
            .define('P', taggedIngredient(Eln2Ingredients.BRONZE_PLATE.get()))
            .unlockedBy("has_bronze_plate", has(Eln2Ingredients.BRONZE_PLATE.get()))
            .save(pWriter, resource("crafting/bubble_cap"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.FRACTIONATING_CONDENSER_BLOCK.item.get())
            .pattern("CHC")
            .pattern("CHC")
            .pattern("IGI")
            .define('C', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('H', Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get())
            .define('I', taggedIngredient(Eln2Ingredients.BRONZE_PLATE.get()))
            .define('G', Items.GLASS)
            .unlockedBy("has_pipe_heat_exchange_assembly", has(Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get()))
            .save(pWriter, resource("crafting/fractionating_condenser"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2ForgeFluids.IRON_TANK.blockAndItem.item.get())
            .pattern("PPP")
            .pattern("P P")
            .pattern("PPP")
            .define('P', Eln2Ingredients.IRON_PLATE.get())
            .unlockedBy("has_iron_plate", has(Eln2Ingredients.IRON_PLATE.get()))
            .save(pWriter, resource("crafting/iron_tank"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get())
            .requires(Eln2Ingredients.COPPER_WIRE.get())
            .requires(Eln2Ingredients.RUBBER.get())
            .unlockedBy("has_rubber", has(Eln2Ingredients.RUBBER.get()))
            .save(pWriter, resource("crafting/standard_insulated_copper_wire"))

        ShapelessRecipeBuilder.shapeless(
            RecipeCategory.MISC, Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get(), 4
        )
            .requires(Eln2Ingredients.COPPER_WIRE.get(), 4)
            .requires(Eln2Ingredients.POLYETHYLENE.get())
            .unlockedBy("has_polyethylene", has(Eln2Ingredients.POLYETHYLENE.get()))
            .save(pWriter, resource("crafting/standard_insulated_copper_wire_from_polyethylene"))

        ShapelessRecipeBuilder.shapeless(
            RecipeCategory.MISC, Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get(), 4
        )
            .requires(Eln2Ingredients.COPPER_WIRE.get(), 4)
            .requires(Eln2Ingredients.PVC.get())
            .unlockedBy("has_pvc", has(Eln2Ingredients.PVC.get()))
            .save(pWriter, resource("crafting/standard_insulated_copper_wire_from_pvc"))

        ShapelessRecipeBuilder.shapeless(
            RecipeCategory.MISC, Eln2Wires.SILICONE_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get(), 4
        )
            .requires(Eln2Ingredients.COPPER_WIRE.get(), 4)
            .requires(Eln2Ingredients.SILICONE_RUBBER.get())
            .unlockedBy("has_silicone_rubber", has(Eln2Ingredients.SILICONE_RUBBER.get()))
            .save(pWriter, resource("crafting/silicone_insulated_copper_wire"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Wires.SIGNAL_WIRE.part.item.get(), 8)
            .requires(Eln2Ingredients.COPPER_WIRE.get())
            .requires(Eln2Ingredients.RUBBER.get())
            .requires(Items.REDSTONE)
            .unlockedBy("has_rubber", has(Eln2Ingredients.RUBBER.get()))
            .save(pWriter, resource("crafting/signal_wire"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part.item.get(), 4)
            .pattern("P")
            .pattern("P")
            .pattern("P")
            .define('P', Eln2Ingredients.COPPER_PLATE.get())
            .unlockedBy("has_copper_plate", has(Eln2Ingredients.COPPER_PLATE.get()))
            .save(pWriter, resource("crafting/standard_uninsulated_copper_thermal_wire"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Wires.STANDARD_INSULATED_COPPER_THERMAL_WIRE.part.item.get(), 4)
            .pattern("APA")
            .pattern("APA")
            .pattern("APA")
            .define('A', Eln2Ingredients.ASBESTOS_FIBER.get())
            .define('P', Eln2Ingredients.COPPER_PLATE.get())
            .unlockedBy("has_asbestos_fiber", has(Eln2Ingredients.ASBESTOS_FIBER.get()))
            .save(pWriter, resource("crafting/standard_insulated_copper_thermal_wire"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Wires.THERMAL_RADIATOR_PART.item.get())
            .pattern("PPP")
            .pattern("WWW")
            .define('P', Eln2Ingredients.COPPER_PLATE.get())
            .define('W', Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part.item.get())
            .unlockedBy("has_uninsulated_thermal_wire", has(Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part.item.get()))
            .save(pWriter, resource("crafting/thermal_radiator"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Wires.THERMAL_CONDUIT_BLOCK.item.get(), 4)
            .pattern(" W ")
            .pattern("WPW")
            .pattern(" W ")
            .define('W', Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part.item.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_uninsulated_thermal_wire", has(Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part.item.get()))
            .save(pWriter, resource("crafting/thermal_conduit_block"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Wires.THERMAL_RADIATOR_BLOCK.item.get())
            .pattern(" R ")
            .pattern("RCR")
            .pattern(" R ")
            .define('R', Eln2Wires.THERMAL_RADIATOR_PART.item.get())
            .define('C', Eln2Wires.THERMAL_CONDUIT_BLOCK.item.get())
            .unlockedBy("has_thermal_radiator", has(Eln2Wires.THERMAL_RADIATOR_PART.item.get()))
            .save(pWriter, resource("crafting/thermal_radiator_block"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.AUTOCLAVE_TRAY.get())
            .pattern("IGI")
            .define('I', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('G', Items.GLASS_PANE)
            .unlockedBy("has_iron_plate", has(Eln2Ingredients.IRON_PLATE.get()))
            .save(pWriter, resource("crafting/autoclave_tray"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.AUTOCLAVE_RADIATOR.get())
            .pattern("   ")
            .pattern(" W ")
            .pattern("WWW")
            .define('W', Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part.item.get())
            .unlockedBy("has_uninsulated_thermal_wire", has(Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part.item.get()))
            .save(pWriter, resource("crafting/autoclave_radiator"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.AUTOCLAVE_SHELL.get())
            .pattern(" I ")
            .pattern("IWI")
            .pattern(" I ")
            .define('I', Items.IRON_BLOCK)
            .define('W', Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part.item.get())
            .unlockedBy("has_uninsulated_thermal_wire", has(Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part.item.get()))
            .save(pWriter, resource("crafting/autoclave_shell"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.AUTOCLAVE_DOOR.get())
            .pattern("   ")
            .pattern(" IP")
            .pattern("   ")
            .define('I', Items.IRON_BLOCK)
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_iron_block", has(Items.IRON_BLOCK))
            .save(pWriter, resource("crafting/autoclave_door"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Processing.VULCANIZING_AUTOCLAVE_BLOCK_ITEM.get())
            .requires(Eln2Ingredients.AUTOCLAVE_SHELL.get())
            .requires(Eln2Ingredients.AUTOCLAVE_RADIATOR.get())
            .requires(Eln2Ingredients.AUTOCLAVE_TRAY.get())
            .requires(Eln2Ingredients.AUTOCLAVE_DOOR.get())
            .unlockedBy("has_autoclave_shell", has(Eln2Ingredients.AUTOCLAVE_SHELL.get()))
            .save(pWriter, resource("crafting/vulcanizing_autoclave"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.WIND_TURBINE_BLADE.get(), 4)
            .pattern("WS")
            .pattern("W ")
            .pattern("WS")
            .define('W', Ingredient.of(Eln2ConventionTags.WOODEN_SLABS))
            .define('S', Items.STICK)
            .unlockedBy("has_wooden_slabs", has(Eln2ConventionTags.WOODEN_SLABS))
            .save(pWriter, resource("crafting/wind_turbine_blade"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.WIND_TURBINE_BLADE.get(), 8)
            .pattern("GE")
            .pattern("G ")
            .pattern("GE")
            .define('G', Eln2Ingredients.GLASS_FIBER.get())
            .define('E', Eln2Ingredients.EPOXY_RESIN.get())
            .unlockedBy("has_glass_fiber", has(Eln2Ingredients.GLASS_FIBER.get()))
            .save(pWriter, resource("crafting/wind_turbine_blade_from_glass_fiber"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.WIND_TURBINE_CORE.get())
            .pattern(" W ")
            .pattern(" W ")
            .pattern("PWP")
            .define('W', Ingredient.of(ItemTags.PLANKS))
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_iron_plate", has(Eln2Ingredients.IRON_PLATE.get()))
            .save(pWriter, resource("crafting/wind_turbine_core"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.BASIC_WIND_TURBINE_BLOCK_ITEM.get())
            .pattern(" B ")
            .pattern("BCB")
            .pattern(" B ")
            .define('B', Eln2Ingredients.WIND_TURBINE_BLADE.get())
            .define('C', Eln2Ingredients.WIND_TURBINE_CORE.get())
            .unlockedBy("has_wind_turbine_core", has(Eln2Ingredients.WIND_TURBINE_CORE.get()))
            .save(pWriter, resource("crafting/basic_wind_turbine"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Ingredients.CRUDE_MAGNET.get())
            .requires(Eln2Ingredients.MAGNETITE_DUST.get())
            .requires(Ingredient.of(Eln2ConventionTags.GLUE))
            .unlockedBy("has_magnetite_dust", has(Eln2Ingredients.MAGNETITE_DUST.get()))
            .save(pWriter, resource("crafting/crude_magnet"))

        //#region Motor

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.COPPER_COIL.get(), 4)
            .pattern("WWW")
            .pattern("W W")
            .pattern("WWW")
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_copper_wire", has(Eln2Ingredients.COPPER_WIRE.get()))
            .save(pWriter, resource("crafting/copper_coil"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.CRUDE_MOTOR_STATOR.get())
            .pattern("PMP")
            .pattern("M M")
            .pattern("PMP")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('M', Eln2Ingredients.CRUDE_MAGNET.get())
            .unlockedBy("has_crude_magnet", has(Eln2Ingredients.CRUDE_MAGNET.get()))
            .save(pWriter, resource("crafting/crude_motor_stator"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.ROTOR_COIL_ASSEMBLY.get())
            .pattern("PCP")
            .pattern("CSC")
            .pattern("PCP")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('C', Eln2Ingredients.COPPER_COIL.get())
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .unlockedBy("has_copper_coil", has(Eln2Ingredients.COPPER_COIL.get()))
            .save(pWriter, resource("crafting/rotor_coil_assembly"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.ROTOR_COMMUTATOR.get())
            .pattern("VC ")
            .pattern(" S ")
            .pattern("WWW")
            .define('V', Eln2ForgeFluids.INSULATING_VARNISH.requireBottle().bottleItem.get())
            .define('C', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_iron_shaft", has(Eln2Ingredients.IRON_SHAFT.get()))
            .save(pWriter, resource("crafting/rotor_commutator"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Ingredients.COPPER_ROTOR.get())
            .requires(Eln2Ingredients.ROTOR_COIL_ASSEMBLY.get())
            .requires(Eln2Ingredients.ROTOR_COMMUTATOR.get())
            .requires(Eln2Ingredients.IRON_GEAR.get())
            .unlockedBy("has_rotor_coil_assembly", has(Eln2Ingredients.ROTOR_COIL_ASSEMBLY.get()))
            .save(pWriter, resource("crafting/copper_rotor"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.BRUSHED_DC_MOTOR.get())
            .pattern("BCB")
            .pattern(" S ")
            .pattern(" G ")
            .define('B', Eln2Ingredients.CARBON_BRUSH.get())
            .define('C', Eln2Ingredients.COPPER_ROTOR.get())
            .define('S', Eln2Ingredients.CRUDE_MOTOR_STATOR.get())
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .unlockedBy("has_copper_rotor", has(Eln2Ingredients.COPPER_ROTOR.get()))
            .save(pWriter, resource("crafting/brushed_dc_motor"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.BRUSHED_DC_MOTOR_WORK_BOX.item.get())
            .pattern("P P")
            .pattern("M  ")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('M', Eln2Ingredients.BRUSHED_DC_MOTOR.get())
            .unlockedBy("has_brushed_dc_motor", has(Eln2Ingredients.BRUSHED_DC_MOTOR.get()))
            .save(pWriter, resource("crafting/brushed_dc_motor_work_box"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Kinetic.BASIC_DC_MOTOR_PART.item.get())
            .pattern("MRW")
            .pattern("G  ")
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .define('R', Eln2Ingredients.BRUSHED_DC_MOTOR.get())
            .define('W', Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get())
            .define('G', Ingredient.of(Eln2ConventionTags.GLUE))
            .unlockedBy("has_brushed_dc_motor", has(Eln2Ingredients.BRUSHED_DC_MOTOR.get()))
            .save(pWriter, resource("crafting/basic_dc_motor_part"))

        //#endregion

        //#region Tools

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Tools.HANDBOOK.get())
            .requires(Items.BOOK)
            .requires(Items.COPPER_INGOT)
            .unlockedBy("has_book", has(Items.BOOK))
            .save(pWriter, resource("crafting/handbook"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Tools.WRENCH.get())
            .pattern("I I")
            .pattern(" I ")
            .pattern(" I ")
            .define('I', Items.IRON_INGOT)
            .unlockedBy("has_iron_ingot", has(Items.IRON_INGOT))
            .save(pWriter, resource("crafting/wrench"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Tools.SCREWDRIVER.get())
            .pattern(" I ")
            .pattern("III")
            .define('I', Items.IRON_INGOT)
            .unlockedBy("has_iron_ingot", has(Items.IRON_INGOT))
            .save(pWriter, resource("crafting/screwdriver"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Grid.GRID_CABLE_PLIERS.get())
            .pattern("I I")
            .pattern("I I")
            .pattern(" I ")
            .define('I', Items.IRON_INGOT)
            .unlockedBy("has_iron_ingot", has(Items.IRON_INGOT))
            .save(pWriter, resource("crafting/grid_cable_pliers"))

        //#endregion

        //#region Grid Cables

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Grid.POWER_GRID_CONNECT_COPPER.item.get(), 4)
            .pattern("W W")
            .pattern(" W ")
            .define('W', Eln2Ingredients.ENAMELED_COPPER_WIRE.get())
            .unlockedBy("has_enameled_copper_wire", has(Eln2Ingredients.ENAMELED_COPPER_WIRE.get()))
            .save(pWriter, resource("crafting/power_grid_copper_cable"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get(), 4)
            .pattern(" R ")
            .pattern(" R ")
            .define('R', Eln2Ingredients.COPPER_ROD.get())
            .unlockedBy("has_copper_rod", has(Eln2Ingredients.COPPER_ROD.get()))
            .save(pWriter, resource("crafting/micro_grid_copper_cable"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Grid.POWER_GRID_CONNECT_IRON.item.get(), 4)
            .pattern("W W")
            .pattern(" W ")
            .define('W', Eln2Ingredients.IRON_WIRE.get())
            .unlockedBy("has_iron_wire", has(Eln2Ingredients.IRON_WIRE.get()))
            .save(pWriter, resource("crafting/power_grid_iron_cable"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Grid.POWER_GRID_CONNECT_ALUMINIUM.item.get(), 8)
            .pattern("AAA")
            .pattern("ASA")
            .pattern("AAA")
            .define('A', Eln2Ingredients.ALUMINIUM_WIRE.get())
            .define('S', Eln2Ingredients.STEEL_WIRE.get())
            .unlockedBy("has_aluminium_wire", has(Eln2Ingredients.ALUMINIUM_WIRE.get()))
            .save(pWriter, resource("crafting/power_grid_aluminium_cable"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Grid.MICRO_GRID_CONNECT_IRON.item.get(), 4)
            .pattern(" W ")
            .pattern(" W ")
            .define('W', Eln2Ingredients.IRON_WIRE.get())
            .unlockedBy("has_iron_wire", has(Eln2Ingredients.IRON_WIRE.get()))
            .save(pWriter, resource("crafting/micro_grid_iron_cable"))

        //#endregion

        //#region Grid Interfaces

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Grid.POWER_GRID_INTERFACE_PART.item.get(), 4)
            .pattern(" I ")
            .pattern("CCC")
            .define('I', Items.COPPER_INGOT)
            .define('C', Eln2Grid.POWER_GRID_CONNECT_COPPER.item.get())
            .unlockedBy("has_power_grid_cable", has(Eln2Grid.POWER_GRID_CONNECT_COPPER.item.get()))
            .save(pWriter, resource("crafting/power_grid_interface"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Grid.MICRO_GRID_INTERFACE_PART.item.get(), 4)
            .pattern(" R ")
            .pattern(" C ")
            .define('R', Eln2Ingredients.COPPER_ROD.get())
            .define('C', Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get())
            .unlockedBy("has_micro_grid_cable", has(Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get()))
            .save(pWriter, resource("crafting/micro_grid_interface"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Grid.GRID_PASS_POLE_BLOCK_ITEM.get())
            .pattern("IPI")
            .pattern(" P ")
            .pattern(" S ")
            .define('I', Eln2Grid.POWER_GRID_INTERFACE_PART.item.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('S', Items.SMOOTH_STONE)
            .unlockedBy("has_power_grid_interface", has(Eln2Grid.POWER_GRID_INTERFACE_PART.item.get()))
            .save(pWriter, resource("crafting/grid_pass_pole"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Grid.DOUBLE_GRID_POLE_BLOCK_ITEM.get())
            .pattern("I I")
            .pattern("PPP")
            .pattern("SPS")
            .define('I', Eln2Grid.POWER_GRID_INTERFACE_PART.item.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('S', Items.SMOOTH_STONE)
            .unlockedBy("has_power_grid_interface", has(Eln2Grid.POWER_GRID_INTERFACE_PART.item.get()))
            .save(pWriter, resource("crafting/double_grid_pole"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Grid.LATTICE_TOWER_BLOCK_ITEM.get())
            .pattern("IFI")
            .pattern("IFI")
            .pattern("SFS")
            .define('I', Eln2Grid.POWER_GRID_INTERFACE_PART.item.get())
            .define('F', Eln2Ingredients.STEEL_FRAME.get())
            .define('S', Items.SMOOTH_STONE)
            .unlockedBy("has_steel_frame", has(Eln2Ingredients.STEEL_FRAME.get()))
            .save(pWriter, resource("crafting/lattice_tower"))

        //#endregion

        //#region Simple Plate Recipes

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.LEAD_PLATE.get(), 2)
            .pattern("I  ")
            .pattern("I  ")
            .pattern("   ")
            .define('I', taggedIngredient(Eln2Ingredients.LEAD_INGOT.get()))
            .unlockedBy("has_lead_ingot", has(Eln2ConventionTags.INGOT_LEAD))
            .save(pWriter, resource("crafting/lead_plate_from_ingots"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.TIN_PLATE.get(), 2)
            .pattern("I  ")
            .pattern("I  ")
            .pattern("   ")
            .define('I', taggedIngredient(Eln2Ingredients.TIN_INGOT.get()))
            .unlockedBy("has_tin_ingot", has(Eln2ConventionTags.INGOT_TIN))
            .save(pWriter, resource("crafting/tin_plate_from_ingots"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.IRON_PLATE.get(), 2)
            .pattern("I  ")
            .pattern("I  ")
            .pattern("   ")
            .define('I', taggedIngredient(Items.IRON_INGOT))
            .unlockedBy("has_iron_ingot", has(Eln2ConventionTags.INGOT_IRON))
            .save(pWriter, resource("crafting/iron_plate_from_ingots"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.COPPER_PLATE.get(), 2)
            .pattern("I  ")
            .pattern("I  ")
            .pattern("   ")
            .define('I', taggedIngredient(Items.COPPER_INGOT))
            .unlockedBy("has_copper_ingot", has(Eln2ConventionTags.INGOT_COPPER))
            .save(pWriter, resource("crafting/copper_plate_from_ingots"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.BRONZE_PLATE.get(), 2)
            .pattern("I  ")
            .pattern("I  ")
            .pattern("   ")
            .define('I', taggedIngredient(Eln2Ingredients.BRONZE_INGOT.get()))
            .unlockedBy("has_bronze_ingot", has(Eln2ConventionTags.INGOT_BRONZE))
            .save(pWriter, resource("crafting/bronze_plate_from_ingots"))

        //#endregion

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.IRON_SHAFT.get())
            .pattern("   ")
            .pattern("III")
            .pattern("   ")
            .define('I', taggedIngredient(Items.IRON_INGOT))
            .unlockedBy("has_iron_ingot", has(Eln2ConventionTags.INGOT_IRON))
            .save(pWriter, resource("crafting/iron_shaft_from_ingots"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.COPPER_ROD.get())
            .pattern("   ")
            .pattern("II ")
            .pattern("   ")
            .define('I', taggedIngredient(Items.COPPER_INGOT))
            .unlockedBy("has_copper_ingot", has(Eln2ConventionTags.INGOT_COPPER))
            .save(pWriter, resource("crafting/copper_rod_from_ingots"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.IRON_GEAR.get())
            .pattern(" N ")
            .pattern("NIN")
            .pattern(" N ")
            .define('I', taggedIngredient(Items.IRON_INGOT))
            .define('N', Items.IRON_NUGGET)
            .unlockedBy("has_iron_ingot", has(Eln2ConventionTags.INGOT_IRON))
            .save(pWriter, resource("crafting/iron_gear_simple"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.PRIMITIVE_KINETIC_WORK_BOX.item.get())
            .pattern("P P")
            .pattern("S G")
            .pattern("   ")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .unlockedBy("has_iron_plate", has(Eln2Ingredients.IRON_PLATE.get()))
            .save(pWriter, resource("crafting/primitive_kinetic_work_box"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.STEEL_KINETIC_WORK_BOX.item.get())
            .pattern("P P")
            .pattern("SGB")
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('S', Eln2Ingredients.STEEL_SHAFT.get())
            .define('G', Eln2Ingredients.STEEL_GEAR.get())
            .define('B', Eln2Ingredients.BALL_BEARING.get())
            .unlockedBy("has_ball_bearing", has(Eln2Ingredients.BALL_BEARING.get()))
            .save(pWriter, resource("crafting/steel_kinetic_work_box"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.INDUSTRIAL_DC_MOTOR_WORK_BOX.item.get())
            .pattern("P P")
            .pattern("MN ")
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('M', Eln2Kinetic.INDUSTRIAL_DC_MOTOR_PART.item.get())
            .define('N', Eln2Ingredients.IRON_WIRE.get())
            .unlockedBy("has_industrial_dc_motor", has(Eln2Kinetic.INDUSTRIAL_DC_MOTOR_PART.item.get()))
            .save(pWriter, resource("crafting/industrial_dc_motor_work_box"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.MACHINE_FRAME.get(), 4)
            .pattern(" P ")
            .pattern("P P")
            .pattern(" P ")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_iron_plate", has(Eln2Ingredients.IRON_PLATE.get()))
            .save(pWriter, resource("crafting/machine_frame"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.CRUSHER_DRUM.get(), 2)
            .pattern("POP")
            .pattern("OSO")
            .pattern("POP")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('O', Items.OBSIDIAN)
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .unlockedBy("has_obsidian", has(Items.OBSIDIAN))
            .save(pWriter, resource("crafting/crusher_drum"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.CRUSHER_ASSEMBLY.get())
            .pattern("GPG")
            .pattern("D D")
            .pattern("GPG")
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('D', Eln2Ingredients.CRUSHER_DRUM.get())
            .unlockedBy("has_crusher_drum", has(Eln2Ingredients.CRUSHER_DRUM.get()))
            .save(pWriter, resource("crafting/crusher_assembly"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.CRUSHER_HULL.hullItem.get())
            .pattern("MAG")
            .pattern("B  ")
            .pattern("   ")
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .define('A', Eln2Ingredients.CRUSHER_ASSEMBLY.get())
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .define('B', Ingredient.of(Eln2ConventionTags.GLUE))
            .unlockedBy("has_machine_frame", has(Eln2Ingredients.MACHINE_FRAME.get()))
            .save(pWriter, resource("crafting/crusher_hull"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.COBBLESTONE_GENERATOR_HULL.hullItem.get())
            .pattern("LPW")
            .pattern("GMB")
            .define('L', Items.LAVA_BUCKET)
            .define('P', Items.DIAMOND_PICKAXE)
            .define('W', Items.WATER_BUCKET)
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .define('B', Ingredient.of(Eln2ConventionTags.GLUE))
            .unlockedBy("has_machine_frame", has(Eln2Ingredients.MACHINE_FRAME.get()))
            .save(pWriter, resource("crafting/cobblestone_generator_hull"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.GAS_COMPRESSOR_HULL.hullItem.get())
            .pattern("FBF")
            .pattern("GMG")
            .define('F', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .define('B', taggedIngredient(Eln2Ingredients.BRONZE_PLATE.get()))
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .unlockedBy("has_fluid_pipe", has(Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get()))
            .save(pWriter, resource("crafting/gas_compressor_hull"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.OIL_PRESS_HULL.hullItem.get())
            .pattern("PBP")
            .pattern("GMG")
            .pattern(" F ")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('B', taggedIngredient(Eln2Ingredients.BRONZE_PLATE.get()))
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .define('F', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .unlockedBy("has_fluid_pipe", has(Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get()))
            .save(pWriter, resource("crafting/oil_press_hull"))

        fun oilPressing(name: String, input: Item, inputCount: Int, oilAmount: Int, duration: Double = 4.0) {
            OilPressingRecipe.Builder(Eln2Processing.OIL_PRESSING_RECIPE)
                .withInput(Ingredient.of(input), inputCount)
                .withOutputFluid(FluidStack(Eln2ForgeFluids.PLANT_OIL.get(), oilAmount))
                .withOutputItem(ItemStack(Eln2Agriculture.PRESS_CAKE.get(), 1))
                .withDuration(duration)
                .unlockedBy("has_oil_press", has(Eln2Processing.OIL_PRESS_HULL.hullItem.get()))
                .save(pWriter, resource("oil_pressing/$name"))
        }

        oilPressing("rapeseed", Eln2Agriculture.RAPESEED.get(), 2, 240)
        oilPressing("soybean", Eln2Agriculture.SOYBEAN.get(), 2, 160)
        oilPressing("flax_seeds", Eln2Agriculture.FLAX_SEEDS.get(), 2, 120)
        oilPressing("pumpkin_seeds", Items.PUMPKIN_SEEDS, 4, 120)
        oilPressing("melon_seeds", Items.MELON_SEEDS, 4, 120)
        oilPressing("wheat_seeds", Items.WHEAT_SEEDS, 8, 80)

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Items.STRING, 2)
            .pattern("FFF")
            .define('F', Eln2Agriculture.FLAX_FIBER.get())
            .unlockedBy("has_flax_fiber", has(Eln2Agriculture.FLAX_FIBER.get()))
            .save(pWriter, resource("crafting/string_from_flax_fiber"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Items.PAPER, 3)
            .pattern("FF")
            .pattern("F ")
            .define('F', Eln2Agriculture.FLAX_FIBER.get())
            .unlockedBy("has_flax_fiber", has(Eln2Agriculture.FLAX_FIBER.get()))
            .save(pWriter, resource("crafting/paper_from_flax_fiber"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Agriculture.FLAX_CLOTH.get())
            .pattern("FF")
            .pattern("FF")
            .define('F', Eln2Agriculture.FLAX_FIBER.get())
            .unlockedBy("has_flax_fiber", has(Eln2Agriculture.FLAX_FIBER.get()))
            .save(pWriter, resource("crafting/flax_cloth"))

        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, Items.WHITE_BED)
            .pattern("CCC")
            .pattern("PPP")
            .define('C', Eln2Agriculture.FLAX_CLOTH.get())
            .define('P', ItemTags.PLANKS)
            .unlockedBy("has_flax_cloth", has(Eln2Agriculture.FLAX_CLOTH.get()))
            .save(pWriter, resource("crafting/bed_from_flax_cloth"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Agriculture.THERMOS.get())
            .pattern(" P ")
            .pattern("WGW")
            .pattern(" P ")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('W', Eln2Agriculture.THERMOS_INSULATION_TAG)
            .define('G', Tags.Items.GLASS)
            .unlockedBy("has_iron_plate", has(Eln2Ingredients.IRON_PLATE.get()))
            .save(pWriter, resource("crafting/thermos"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Agriculture.WATER_THERMOS.get())
            .requires(Eln2Agriculture.THERMOS.get())
            .requires(Items.WATER_BUCKET)
            .unlockedBy("has_thermos", has(Eln2Agriculture.THERMOS.get()))
            .save(pWriter, resource("crafting/water_thermos"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Agriculture.UNBREWED_COFFEE_THERMOS.get())
            .requires(Eln2Agriculture.WATER_THERMOS.get())
            .requires(Eln2Agriculture.COFFEE_BEANS.get(), 2)
            .unlockedBy("has_coffee_beans", has(Eln2Agriculture.COFFEE_BEANS.get()))
            .save(pWriter, resource("crafting/unbrewed_coffee_thermos"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Agriculture.UNBREWED_EPHEDRA_THERMOS.get())
            .requires(Eln2Agriculture.WATER_THERMOS.get())
            .requires(Eln2Agriculture.EPHEDRA_HERB.get(), 2)
            .unlockedBy("has_ephedra_herb", has(Eln2Agriculture.EPHEDRA_HERB.get()))
            .save(pWriter, resource("crafting/unbrewed_ephedra_thermos"))

        fun brewThermos(name: String, input: Item, output: Item) {
            SimpleCookingRecipeBuilder.smelting(
                Ingredient.of(input), RecipeCategory.FOOD, output, 0.35f, 200
            )
                .unlockedBy("has_$name", has(input))
                .save(pWriter, resource("smelting/$name"))

            SimpleCookingRecipeBuilder.smoking(
                Ingredient.of(input), RecipeCategory.FOOD, output, 0.35f, 100
            )
                .unlockedBy("has_$name", has(input))
                .save(pWriter, resource("smoking/$name"))

            SimpleCookingRecipeBuilder.campfireCooking(
                Ingredient.of(input), RecipeCategory.FOOD, output, 0.35f, 400
            )
                .unlockedBy("has_$name", has(input))
                .save(pWriter, resource("campfire/$name"))
        }

        brewThermos(
            "coffee_thermos",
            Eln2Agriculture.UNBREWED_COFFEE_THERMOS.get(),
            Eln2Agriculture.COFFEE_THERMOS.get()
        )

        brewThermos(
            "ephedra_thermos",
            Eln2Agriculture.UNBREWED_EPHEDRA_THERMOS.get(),
            Eln2Agriculture.EPHEDRA_THERMOS.get()
        )

        ShapedRecipeBuilder.shaped(RecipeCategory.COMBAT, Eln2Agriculture.DYNAMITE.get(), 4)
            .pattern(" F ")
            .pattern("PBP")
            .pattern("PAP")
            .define('F', Eln2Agriculture.DYNAMITE_FUSE_TAG)
            .define('P', Items.PAPER)
            .define('B', Eln2ForgeFluids.NITROGLYCERINE.requireBottle().bottleItem.get())
            .define('A', Eln2Agriculture.DYNAMITE_ABSORBENT_TAG)
            .unlockedBy("has_nitroglycerine", has(Eln2ForgeFluids.NITROGLYCERINE.requireBottle().bottleItem.get()))
            .save(pWriter, resource("crafting/dynamite"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.FILLING_STATION_HULL.hullItem.get())
            .pattern("FRF")
            .pattern("GMG")
            .define('F', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .define('R', Eln2Ingredients.RUBBER.get())
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .unlockedBy("has_fluid_pipe", has(Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get()))
            .save(pWriter, resource("crafting/filling_station_hull"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2ForgeFluids.STEEL_BARREL_BLOCK.item.get(), 2)
            .pattern("P P")
            .pattern("P P")
            .pattern("PPP")
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .unlockedBy("has_steel_plate", has(Eln2Ingredients.STEEL_PLATE.get()))
            .save(pWriter, resource("crafting/steel_barrel"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2ForgeFluids.BRONZE_PRESSURE_TANK_BLOCK_ITEM.get())
            .pattern("PFP")
            .pattern("PGP")
            .pattern("PPP")
            .define('P', taggedIngredient(Eln2Ingredients.BRONZE_PLATE.get()))
            .define('F', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .define('G', Items.GLASS_PANE)
            .unlockedBy("has_fluid_pipe", has(Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get()))
            .save(pWriter, resource("crafting/bronze_pressure_tank"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.EXTRUDING_PORT.get(), 2)
            .pattern("GSG")
            .pattern("GSG")
            .pattern("   ")
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .unlockedBy("has_iron_gear", has(Eln2Ingredients.IRON_GEAR.get()))
            .save(pWriter, resource("crafting/extruding_port"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.EXTRUDING_ASSEMBLY.get())
            .pattern("EPE")
            .define('E', Eln2Ingredients.EXTRUDING_PORT.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_extruding_port", has(Eln2Ingredients.EXTRUDING_PORT.get()))
            .save(pWriter, resource("crafting/extruding_assembly"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.EXTRUDER_HULL.hullItem.get())
            .pattern("MAB")
            .pattern("   ")
            .pattern("   ")
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .define('A', Eln2Ingredients.EXTRUDING_ASSEMBLY.get())
            .define('B', Ingredient.of(Eln2ConventionTags.GLUE))
            .unlockedBy("has_machine_frame", has(Eln2Ingredients.MACHINE_FRAME.get()))
            .save(pWriter, resource("crafting/extruder_hull"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.ROLLING_ASSEMBLY.get())
            .pattern("E E")
            .define('E', Eln2Ingredients.EXTRUDING_PORT.get())
            .unlockedBy("has_extruding_port", has(Eln2Ingredients.EXTRUDING_PORT.get()))
            .save(pWriter, resource("crafting/rolling_assembly"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.ROLLING_MACHINE_HULL.hullItem.get())
            .pattern("MAB")
            .pattern("   ")
            .pattern("   ")
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .define('A', Eln2Ingredients.ROLLING_ASSEMBLY.get())
            .define('B', Ingredient.of(Eln2ConventionTags.GLUE))
            .unlockedBy("has_machine_frame", has(Eln2Ingredients.MACHINE_FRAME.get()))
            .save(pWriter, resource("crafting/rolling_machine_hull"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.VACUUM_SEALING_HULL.hullItem.get())
            .pattern("MPB")
            .pattern("G  ")
            .pattern("   ")
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .define('P', Eln2Ingredients.EXTRUDING_PORT.get())
            .define('G', Items.GLASS)
            .define('B', Ingredient.of(Eln2ConventionTags.GLUE))
            .unlockedBy("has_machine_frame", has(Eln2Ingredients.MACHINE_FRAME.get()))
            .save(pWriter, resource("crafting/vacuum_sealing_hull"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2HeatGenerators.PRIMITIVE_BURNER_BLOCK.get())
            .pattern("SCS")
            .pattern("S S")
            .pattern("SCS")
            .define('S', Items.STONE)
            .define('C', Eln2Ingredients.COPPER_PLATE.get())
            .unlockedBy("has_copper_plate", has(Eln2Ingredients.COPPER_PLATE.get()))
            .save(pWriter, resource("crafting/primitive_burner"))

        //#region Advanced Coal Burner

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get())
            .pattern("AIA")
            .pattern("I I")
            .pattern("AIA")
            .define('A', Eln2Ingredients.ASBESTOS_FIBER.get())
            .define('I', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_asbestos_fiber", has(Eln2Ingredients.ASBESTOS_FIBER.get()))
            .save(pWriter, resource("crafting/insulated_combustion_chamber"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.BURNER_CONTROLLER_UNIT.get())
            .pattern(" C ")
            .pattern("RWR")
            .pattern(" W ")
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('R', Eln2Ingredients.RESISTOR.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_primitive_circuit", has(Eln2Ingredients.PRIMITIVE_CIRCUIT.get()))
            .save(pWriter, resource("crafting/burner_controller_unit"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.BURNER_FUEL_HOPPER.get())
            .pattern("P P")
            .pattern("PGP")
            .pattern(" P ")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .unlockedBy("has_iron_gear", has(Eln2Ingredients.IRON_GEAR.get()))
            .save(pWriter, resource("crafting/burner_fuel_hopper"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2HeatGenerators.ADVANCED_COAL_BURNER_BLOCK_ITEM.get())
            .pattern("WCW")
            .pattern("HMU")
            .pattern("WCW")
            .define('C', Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get())
            .define('H', Eln2Ingredients.BURNER_FUEL_HOPPER.get())
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .define('U', Eln2Ingredients.BURNER_CONTROLLER_UNIT.get())
            .define('W', Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part.item.get())
            .unlockedBy("has_insulated_combustion_chamber", has(Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get()))
            .save(pWriter, resource("crafting/advanced_coal_burner"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2HeatGenerators.BASIC_FUEL_BURNER_BLOCK.item.get())
            .pattern("PPP")
            .pattern("CBC")
            .pattern("VSG")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('C', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('B', Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get())
            .define('V', Eln2ForgeFluids.FLUID_PIPE_INSERTION_VALVE.get())
            .define('S', Items.FLINT_AND_STEEL)
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .unlockedBy("has_insulated_combustion_chamber", has(Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get()))
            .save(pWriter, resource("crafting/basic_fuel_burner"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2HeatGenerators.FUEL_BURNER_BLOCK.item.get())
            .pattern("PUP")
            .pattern("CBC")
            .pattern("PPP")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('U', Eln2Ingredients.BURNER_CONTROLLER_UNIT.get())
            .define('C', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('B', Eln2HeatGenerators.BASIC_FUEL_BURNER_BLOCK.item.get())
            .unlockedBy("has_basic_fuel_burner", has(Eln2HeatGenerators.BASIC_FUEL_BURNER_BLOCK.item.get()))
            .save(pWriter, resource("crafting/fuel_burner"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2HeatGenerators.RHEOSTAT_BLOCK.item.get())
            .pattern("WBW")
            .pattern("RRR")
            .pattern("PTP")
            .define('W', Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get())
            .define('B', Eln2Ingredients.CARBON_BRUSH.get())
            .define('R', Eln2Ingredients.RESISTOR.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('T', Eln2Wires.THERMAL_RADIATOR_PART.item.get())
            .unlockedBy("has_resistor", has(Eln2Ingredients.RESISTOR.get()))
            .save(pWriter, resource("crafting/rheostat"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2HeatGenerators.RESISTANCE_HEATER_BLOCK.item.get())
            .pattern("PWP")
            .pattern("HBH")
            .pattern("PCP")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('W', Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get())
            .define('H', Eln2HeatingElements.LOW_VOLTAGE_IRON_HEATING_ELEMENT.get())
            .define('B', Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get())
            .define('C', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .unlockedBy("has_heating_element", has(Eln2HeatingElements.LOW_VOLTAGE_IRON_HEATING_ELEMENT.get()))
            .save(pWriter, resource("crafting/resistance_heater"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2HeatGenerators.ELECTRIC_HEATER_BLOCK.item.get())
            .pattern("PUP")
            .pattern("EHE")
            .pattern("PPP")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('U', Eln2Ingredients.CONTROL_UNIT.get())
            .define('E', Eln2HeatingElements.LOW_VOLTAGE_IRON_HEATING_ELEMENT.get())
            .define('H', Eln2HeatGenerators.RESISTANCE_HEATER_BLOCK.item.get())
            .unlockedBy("has_resistance_heater", has(Eln2HeatGenerators.RESISTANCE_HEATER_BLOCK.item.get()))
            .save(pWriter, resource("crafting/electric_heater"))

        //#endregion

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Processing.EXTRUDER_WIRE_DIE.get())
            .requires(Items.STONE_SLAB)
            .requires(Items.IRON_NUGGET)
            .unlockedBy("has_stone_slab", has(Items.STONE_SLAB))
            .save(pWriter, resource("crafting/extruder_wire_die"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Processing.EXTRUDER_ROD_DIE.get())
            .requires(Eln2Processing.EXTRUDER_WIRE_DIE.get())
            .requires(Items.IRON_NUGGET)
            .unlockedBy("has_extruder_wire_die", has(Eln2Processing.EXTRUDER_WIRE_DIE.get()))
            .save(pWriter, resource("crafting/extruder_rod_die"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Processing.EXTRUDER_SHAFT_DIE.get())
            .requires(Eln2Processing.EXTRUDER_ROD_DIE.get())
            .requires(Items.IRON_NUGGET)
            .unlockedBy("has_extruder_rod_die", has(Eln2Processing.EXTRUDER_ROD_DIE.get()))
            .save(pWriter, resource("crafting/extruder_shaft_die"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.TREE_TAP_PART.item.get())
            .pattern("S S")
            .pattern("SPS")
            .pattern("SSS")
            .define('S', Ingredient.of(Eln2ConventionTags.WOODEN_SLABS))
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_iron_plate", has(Eln2Ingredients.IRON_PLATE.get()))
            .save(pWriter, resource("crafting/tree_tap"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Ingredients.RUBBER_COMPOUND.get(), 4)
            .requires(Eln2Ingredients.RAW_LATEX.get())
            .requires(Eln2Ingredients.SULFUR_DUST.get())
            .unlockedBy("has_sulfur_dust", has(Eln2Ingredients.SULFUR_DUST.get()))
            .save(pWriter, resource("crafting/rubber_compound"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Ingredients.RUBBER_COMPOUND.get(), 4)
            .requires(Eln2Ingredients.SYNTHETIC_RUBBER.get())
            .requires(Eln2Ingredients.SULFUR_DUST.get())
            .unlockedBy("has_synthetic_rubber", has(Eln2Ingredients.SYNTHETIC_RUBBER.get()))
            .save(pWriter, resource("crafting/rubber_compound_from_synthetic_rubber"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.RAW_TIRE.get())
            .pattern("RRR")
            .pattern("W W")
            .pattern("RRR")
            .define('R', Eln2Ingredients.RUBBER_COMPOUND.get())
            .define('W', Eln2Ingredients.STEEL_WIRE.get())
            .unlockedBy("has_rubber_compound", has(Eln2Ingredients.RUBBER_COMPOUND.get()))
            .save(pWriter, resource("crafting/raw_tire"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.RAW_TIRE.get(), 2)
            .pattern("RRR")
            .pattern("N N")
            .pattern("RRR")
            .define('R', Eln2Ingredients.RUBBER_COMPOUND.get())
            .define('N', Eln2Ingredients.NYLON.get())
            .unlockedBy("has_nylon", has(Eln2Ingredients.NYLON.get()))
            .save(pWriter, resource("crafting/raw_tire_from_nylon"))

        ShapedRecipeBuilder.shaped(RecipeCategory.TRANSPORTATION, Eln2Vehicles.MOTORBIKE_ITEM.get())
            .pattern("PLS")
            .pattern("KCG")
            .pattern("TST")
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('L', Items.LEATHER)
            .define('S', Eln2Ingredients.STEEL_TUBE.get())
            .define('K', Eln2Ingredients.CRANKSHAFT.get())
            .define('C', Eln2Ingredients.ENGINE_CYLINDER.get())
            .define('G', Eln2Ingredients.STEEL_GEAR.get())
            .define('T', Eln2Ingredients.TIRE.get())
            .unlockedBy("has_tire", has(Eln2Ingredients.TIRE.get()))
            .save(pWriter, resource("crafting/motorbike"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.FUEL_INJECTOR.get(), 2)
            .pattern("W")
            .pattern("T")
            .pattern("B")
            .define('W', Eln2Ingredients.STEEL_WIRE.get())
            .define('T', Eln2Ingredients.STEEL_TUBE.get())
            .define('B', taggedIngredient(Eln2Ingredients.BRONZE_INGOT.get()))
            .unlockedBy("has_steel_tube", has(Eln2Ingredients.STEEL_TUBE.get()))
            .save(pWriter, resource("crafting/fuel_injector"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Ingredients.ASBESTOS_FIBER.get(), 4)
            .requires(Eln2Ores.ASBESTOS_ORE.rawOreItem.get())
            .unlockedBy("has_raw_asbestos", has(Eln2Ores.ASBESTOS_ORE.rawOreItem.get()))
            .save(pWriter, resource("crafting/asbestos_fiber_from_raw"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.LEAD_ACID_BATTERY_CELL.get())
            .pattern("W W")
            .pattern("PAP")
            .define('W', Eln2Ingredients.ENAMELED_COPPER_WIRE.get())
            .define('P', taggedIngredient(Eln2Ingredients.LEAD_PLATE.get()))
            .define('A', Ingredient.of(Eln2Ingredients.ASBESTOS_FIBER.get(), Eln2Ingredients.PVC.get()))
            .unlockedBy("has_lead_plate", has(Eln2ConventionTags.PLATE_LEAD))
            .save(pWriter, resource("crafting/lead_acid_battery_cell"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.RUBBER_WOOD_PANEL.get())
            .pattern(" R ")
            .pattern(" LG")
            .pattern(" R ")
            .define('R', Eln2Ingredients.RUBBER.get())
            .define('L', Ingredient.of(ItemTags.LOGS))
            .define('G', Ingredient.of(Eln2ConventionTags.GLUE))
            .unlockedBy("has_rubber", has(Eln2Ingredients.RUBBER.get()))
            .save(pWriter, resource("crafting/rubber_wood_panel"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.LEAD_ACID_BATTERY_CHASSIS.get())
            .pattern("P P")
            .pattern("P P")
            .pattern("PPP")
            .define('P', Eln2Ingredients.RUBBER_WOOD_PANEL.get())
            .unlockedBy("has_rubber_wood_panel", has(Eln2Ingredients.RUBBER_WOOD_PANEL.get()))
            .save(pWriter, resource("crafting/lead_acid_battery_chassis"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.LEAD_ACID_BATTERY_CHASSIS.get(), 2)
            .pattern("P P")
            .pattern("P P")
            .pattern("PPP")
            .define('P', Eln2Ingredients.PVC.get())
            .unlockedBy("has_pvc", has(Eln2Ingredients.PVC.get()))
            .save(pWriter, resource("crafting/lead_acid_battery_chassis_from_pvc"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Ingredients.LEAD_ACID_BATTERY_BASE_12V.get())
            .requires(Eln2Ingredients.LEAD_ACID_BATTERY_CHASSIS.get())
            .requires(Eln2Ingredients.LEAD_ACID_BATTERY_CELL.get(), 6)
            .unlockedBy("has_chassis", has(Eln2Ingredients.LEAD_ACID_BATTERY_CHASSIS.get()))
            .save(pWriter, resource("crafting/lead_acid_battery_base_12v"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Batteries.BATTERY_PART_12V.item.get())
            .pattern("   ")
            .pattern("GRA")
            .pattern("PBP")
            .define('G', Ingredient.of(Eln2ConventionTags.GLUE))
            .define('R', Ingredient.of(Eln2Ingredients.RUBBER_WOOD_PANEL.get()))
            .define('A', Eln2ForgeFluids.DILUTE_SULFURIC_ACID.bucket.get())
            .define('P', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('B', Eln2Ingredients.LEAD_ACID_BATTERY_BASE_12V.get())
            .unlockedBy("has_battery_base", has(Eln2Ingredients.LEAD_ACID_BATTERY_BASE_12V.get()))
            .save(pWriter, resource("crafting/lead_acid_battery_12v"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Batteries.BATTERY_SPEC_12V.item.get())
            .pattern("NAN")
            .pattern("GCG")
            .define('N', Eln2Grid.MICRO_GRID_INTERFACE_PART.item.get())
            .define('A', Eln2ForgeFluids.DILUTE_SULFURIC_ACID.bucket.get())
            .define('G', Ingredient.of(Eln2ConventionTags.GLUE))
            .define('C', Eln2Ingredients.LEAD_ACID_BATTERY_CELL.get())
            .unlockedBy("has_battery_cell", has(Eln2Ingredients.LEAD_ACID_BATTERY_CELL.get()))
            .save(pWriter, resource("crafting/micro_grid_lead_acid_battery_12v"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2InventoryPower.LEAD_ACID_POWER_CELL.get())
            .pattern("PBP")
            .pattern("BAB")
            .pattern("PBP")
            .define('P', taggedIngredient(Eln2Ingredients.LEAD_PLATE.get()))
            .define('B', Eln2Ingredients.LEAD_ACID_BATTERY_CELL.get())
            .define('A', Eln2ForgeFluids.DILUTE_SULFURIC_ACID.bucket.get())
            .unlockedBy("has_lead_acid_battery_cell", has(Eln2Ingredients.LEAD_ACID_BATTERY_CELL.get()))
            .save(pWriter, resource("crafting/lead_acid_power_cell"))

        fun lithiumBatteryCell(cell: Item, cathode: Item) =
            ShapedRecipeBuilder.shaped(RecipeCategory.MISC, cell)
                .pattern("ALS")
                .pattern("EGC")
                .define('A', taggedIngredient(Eln2Ingredients.ALUMINIUM_PLATE.get()))
                .define('L', cathode)
                .define('S', Eln2Ingredients.BATTERY_SEPARATOR.get())
                .define('E', Eln2ForgeFluids.LITHIUM_ELECTROLYTE.requireBottle().bottleItem.get())
                .define('G', Eln2Ingredients.SYNTHETIC_GRAPHITE.get())
                .define('C', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
                .unlockedBy("has_cathode", has(cathode))

        lithiumBatteryCell(
            Eln2Ingredients.LITHIUM_COBALT_BATTERY_CELL.get(),
            Eln2Ingredients.LITHIUM_COBALT_OXIDE.get()
        ).save(pWriter, resource("crafting/lithium_cobalt_battery_cell"))

        lithiumBatteryCell(
            Eln2Ingredients.LITHIUM_IRON_PHOSPHATE_BATTERY_CELL.get(),
            Eln2Ingredients.LITHIUM_IRON_PHOSPHATE.get()
        ).save(pWriter, resource("crafting/lithium_iron_phosphate_battery_cell"))

        fun lithiumPowerCell(powerCell: Item, cell: Item) =
            ShapedRecipeBuilder.shaped(RecipeCategory.MISC, powerCell)
                .pattern("PBP")
                .pattern("BCB")
                .pattern("PBP")
                .define('P', taggedIngredient(Eln2Ingredients.ALUMINIUM_PLATE.get()))
                .define('B', cell)
                .define('C', Eln2Ingredients.CONTROL_UNIT.get())
                .unlockedBy("has_battery_cell", has(cell))

        lithiumPowerCell(
            Eln2InventoryPower.LITHIUM_COBALT_POWER_CELL.get(),
            Eln2Ingredients.LITHIUM_COBALT_BATTERY_CELL.get()
        ).save(pWriter, resource("crafting/lithium_cobalt_power_cell"))

        lithiumPowerCell(
            Eln2InventoryPower.LITHIUM_IRON_PHOSPHATE_POWER_CELL.get(),
            Eln2Ingredients.LITHIUM_IRON_PHOSPHATE_BATTERY_CELL.get()
        ).save(pWriter, resource("crafting/lithium_iron_phosphate_power_cell"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2InventoryPower.VOLTAIC_PILE.get())
            .requires(taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .requires(taggedIngredient(Eln2Ingredients.TIN_PLATE.get()))
            .requires(Items.PAPER)
            .requires(taggedIngredient(Eln2Ingredients.ROCK_SALT_DUST.get()))
            .unlockedBy("has_tin_plate", has(Eln2Ingredients.TIN_PLATE.get()))
            .save(pWriter, resource("crafting/voltaic_pile"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Items.GUNPOWDER, 4)
            .requires(taggedIngredient(Eln2Ingredients.POTASSIUM_NITRATE_DUST.get()), 3)
            .requires(taggedIngredient(Eln2Ingredients.SULFUR_DUST.get()))
            .requires(Items.CHARCOAL)
            .unlockedBy("has_potassium_nitrate_dust", has(Eln2Ingredients.POTASSIUM_NITRATE_DUST.get()))
            .save(pWriter, resource("crafting/gunpowder"))

        //#region Tungsten Filament

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Ingredients.SCHEELITE_FUSION_MIX.get())
            .requires(Eln2Ingredients.SCHEELITE_DUST.get())
            .requires(Eln2Ingredients.SODIUM_CARBONATE_DUST.get())
            .unlockedBy("has_scheelite_dust", has(Eln2Ingredients.SCHEELITE_DUST.get()))
            .save(pWriter, resource("crafting/scheelite_fusion_mix"))

        SimpleCookingRecipeBuilder.smelting(
            Ingredient.of(Eln2Ingredients.SCHEELITE_FUSION_MIX.get()),
            RecipeCategory.MISC,
            Eln2Ingredients.SODIUM_TUNGSTENATE_MELT.get(),
            0.7f,
            200
        ).apply {
            unlockedBy("has_scheelite_fusion_mix", has(Eln2Ingredients.SCHEELITE_FUSION_MIX.get()))
            save(pWriter, resource("smelting/scheelite_fusion_mix_to_sodium_tungstenate_melt"))
        }

        SimpleCookingRecipeBuilder.blasting(
            Ingredient.of(Eln2Ingredients.SCHEELITE_FUSION_MIX.get()),
            RecipeCategory.MISC,
            Eln2Ingredients.SODIUM_TUNGSTENATE_MELT.get(),
            0.7f,
            100
        ).apply {
            unlockedBy("has_scheelite_fusion_mix", has(Eln2Ingredients.SCHEELITE_FUSION_MIX.get()))
            save(pWriter, resource("blasting/scheelite_fusion_mix_to_sodium_tungstenate_melt"))
        }

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2ForgeFluids.SODIUM_TUNGSTATE_SOLUTION.bucket.get())
            .requires(Eln2Ingredients.SODIUM_TUNGSTENATE_MELT.get())
            .requires(Items.WATER_BUCKET)
            .requires(Items.BUCKET)
            .unlockedBy("has_sodium_tungstenate_melt", has(Eln2Ingredients.SODIUM_TUNGSTENATE_MELT.get()))
            .save(pWriter, resource("crafting/sodium_tungstate_solution_bucket"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2ForgeFluids.BRINE.bucket.get())
            .requires(Eln2Ingredients.ROCK_SALT_DUST.get(), 2)
            .requires(Items.WATER_BUCKET)
            .requires(Items.BUCKET)
            .unlockedBy("has_rock_salt_dust", has(Eln2Ingredients.ROCK_SALT_DUST.get()))
            .save(pWriter, resource("crafting/brine_bucket"))

        SimpleCookingRecipeBuilder.smelting(
            Ingredient.of(Eln2Ingredients.HOT_COPPER_PLATE.get()),
            RecipeCategory.MISC,
            Eln2Ingredients.COPPER_OXIDE_PLATE.get(),
            0.2f,
            200
        ).apply {
            unlockedBy("has_hot_copper_plate", has(Eln2Ingredients.HOT_COPPER_PLATE.get()))
            save(pWriter, resource("smelting/hot_copper_plate_to_copper_oxide_plate"))
        }

        SimpleCookingRecipeBuilder.smelting(
            Ingredient.of(Eln2Ingredients.TUNGSTIC_ACID.get()),
            RecipeCategory.MISC,
            Eln2Ingredients.TUNGSTEN_TRIOXIDE_DUST.get(),
            0.7f,
            200
        ).apply {
            unlockedBy("has_tungstic_acid", has(Eln2Ingredients.TUNGSTIC_ACID.get()))
            save(pWriter, resource("smelting/tungstic_acid_to_tungsten_trioxide_dust"))
        }

        SimpleCookingRecipeBuilder.blasting(
            Ingredient.of(Eln2Ingredients.TUNGSTIC_ACID.get()),
            RecipeCategory.MISC,
            Eln2Ingredients.TUNGSTEN_TRIOXIDE_DUST.get(),
            0.7f,
            100
        ).apply {
            unlockedBy("has_tungstic_acid", has(Eln2Ingredients.TUNGSTIC_ACID.get()))
            save(pWriter, resource("blasting/tungstic_acid_to_tungsten_trioxide_dust"))
        }

        //#endregion

        //#region Vacuum Tubes

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.GLASS_ENVELOPE.get(), 1)
            .pattern("G G")
            .pattern(" G ")
            .define('G', Items::GLASS_PANE)
            .unlockedBy("has_glass_pane", has(Items.GLASS_PANE))
            .save(pWriter, resource("crafting/glass_envelope"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.UNSEALED_VACUUM_TUBE.get(), 1)
            .pattern("FWW")
            .pattern("PG ")
            .define('F', Eln2Ingredients.TUNGSTEN_FILAMENT.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('P', Eln2Ingredients.IRON_PLATE.get())
            .define('G', Eln2Ingredients.GLASS_ENVELOPE.get())
            .unlockedBy("has_tungsten_filament", has(Eln2Ingredients.TUNGSTEN_FILAMENT.get()))
            .save(pWriter, resource("crafting/unsealed_vacuum_tube"))

        DirectSimpleProcessingRecipeBuilder(Eln2Processing.VACUUM_SEALING_RECIPE)
            .withInput(Eln2Ingredients.UNSEALED_VACUUM_TUBE.get())
            .withOutput(Eln2Ingredients.VACUUM_TUBE.get())
            .withDuration(60.0)
            .unlockedBy("has_unsealed_tube", has(Eln2Ingredients.UNSEALED_VACUUM_TUBE.get()))
            .save(pWriter, resource("vacuum_sealing/vacuum_tube"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.UNSEALED_THYRATRON.get(), 2)
            .pattern("GPG")
            .pattern("FHF")
            .pattern("WPW")
            .define('G', Eln2Ingredients.GLASS_ENVELOPE.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('F', Eln2Ingredients.TUNGSTEN_FILAMENT.get())
            .define('H', Eln2ForgeFluids.HYDROGEN.bucket.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_hydrogen", has(Eln2ForgeFluids.HYDROGEN.bucket.get()))
            .save(pWriter, resource("crafting/unsealed_thyratron"))

        DirectSimpleProcessingRecipeBuilder(Eln2Processing.VACUUM_SEALING_RECIPE)
            .withInput(Eln2Ingredients.UNSEALED_THYRATRON.get())
            .withOutput(Eln2Ingredients.THYRATRON.get())
            .withDuration(30.0)
            .unlockedBy("has_unsealed_thyratron", has(Eln2Ingredients.UNSEALED_THYRATRON.get()))
            .save(pWriter, resource("vacuum_sealing/thyratron"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.TUBE_INVERTER.get())
            .pattern("TCT")
            .pattern("ILI")
            .pattern("TKT")
            .define('T', Eln2Ingredients.THYRATRON.get())
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('I', Eln2Ingredients.INDUCTOR.get())
            .define('L', Eln2Ingredients.LAMINATED_CORE.get())
            .define('K', Eln2Ingredients.CAPACITOR.get())
            .unlockedBy("has_thyratron", has(Eln2Ingredients.THYRATRON.get()))
            .save(pWriter, resource("crafting/tube_inverter"))

        //#endregion

        //#region Light Bulb

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.UNSEALED_240V_100W_LIGHT_BULB.get(), 1)
            .pattern(" E ")
            .pattern(" F ")
            .pattern("NIN")
            .define('E', Eln2Ingredients.GLASS_ENVELOPE.get())
            .define('F', Eln2Ingredients.TUNGSTEN_FILAMENT.get())
            .define('N', Items.IRON_NUGGET)
            .define('I', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_tungsten_filament", has(Eln2Ingredients.TUNGSTEN_FILAMENT.get()))
            .save(pWriter, resource("crafting/unsealed_240v_100w_light_bulb"))

        DirectSimpleProcessingRecipeBuilder(Eln2Processing.VACUUM_SEALING_RECIPE)
            .withInput(Eln2Ingredients.UNSEALED_240V_100W_LIGHT_BULB.get())
            .withOutput(Eln2Lights.LIGHT_BULB_240V_100W.get())
            .withDuration(60.0)
            .unlockedBy("has_unsealed_bulb", has(Eln2Ingredients.UNSEALED_240V_100W_LIGHT_BULB.get()))
            .save(pWriter, resource("vacuum_sealing/light_bulb_240v_100w"))

        //#endregion

        //#region Light Fixtures

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Lights.LIGHT_PART.item.get(), 4)
            .pattern(" G ")
            .pattern("W W")
            .pattern(" P ")
            .define('G', Items.GLASS_PANE)
            .define('W', Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_insulated_wire", has(Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get()))
            .save(pWriter, resource("crafting/small_wall_lamp"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Lights.LIGHT_PART_MICRO_GRID.item.get(), 4)
            .pattern(" G ")
            .pattern("W W")
            .pattern(" P ")
            .define('G', Items.GLASS_PANE)
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_copper_wire", has(Eln2Ingredients.COPPER_WIRE.get()))
            .save(pWriter, resource("crafting/small_wall_lamp_micro_grid"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Lights.LAMP_POLE_BLOCK_ITEM.get())
            .pattern(" G ")
            .pattern(" W ")
            .pattern("CWC")
            .define('G', Items.GLASS)
            .define('W', Ingredient.of(ItemTags.PLANKS))
            .define('C', Eln2Grid.POWER_GRID_CONNECT_COPPER.item.get())
            .unlockedBy("has_grid_cable", has(Eln2Grid.POWER_GRID_CONNECT_COPPER.item.get()))
            .save(pWriter, resource("crafting/lamp_pole"))

        //#endregion

        //#region Inductor

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.INDUCTOR.get(), 4)
            .pattern(" W ")
            .pattern(" I ")
            .pattern(" W ")
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('I', Items::IRON_NUGGET)
            .unlockedBy("has_copper_wire", has(Eln2Ingredients.COPPER_WIRE.get()))
            .save(pWriter, resource("crafting/inductor"))

        //#endregion

        //#region Resistor

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.UNFIRED_RESISTOR.get(), 4)
            .pattern(" C ")
            .pattern("WPW")
            .pattern(" C ")
            .define('C', Items::CLAY_BALL)
            .define('P', Eln2Ingredients.CARBON_PUTTY.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_carbon_putty", has(Eln2Ingredients.CARBON_PUTTY.get()))
            .save(pWriter, resource("crafting/unfired_resistor"))

        SimpleCookingRecipeBuilder.smelting(
            Ingredient.of(Eln2Ingredients.UNFIRED_RESISTOR.get()),
            RecipeCategory.MISC,
            Eln2Ingredients.RESISTOR.get(),
            0.3f,
            200
        ).apply {
            unlockedBy("has_unfired_resistor", has(Eln2Ingredients.UNFIRED_RESISTOR.get()))
            save(pWriter, resource("smelting/unfired_resistor_to_resistor"))
        }

        //#endregion

        //#region Capacitor

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.CAPACITOR_SEPARATOR.get(), 8)
            .pattern("PPP")
            .pattern("PBP")
            .pattern("PPP")
            .define('P', Items::PAPER)
            .define('B', Eln2ForgeFluids.PITCH.requireBottle().bottleItem.get())
            .unlockedBy("has_pitch_bottle", has(Eln2ForgeFluids.PITCH.requireBottle().bottleItem.get()))
            .save(pWriter, resource("crafting/capacitor_separator"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.CAPACITOR.get(), 4)
            .pattern("PP")
            .pattern("WS")
            .define('P', Eln2Ingredients.COPPER_PLATE.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('S', Eln2Ingredients.CAPACITOR_SEPARATOR.get())
            .unlockedBy("has_capacitor_separator", has(Eln2Ingredients.CAPACITOR_SEPARATOR.get()))
            .save(pWriter, resource("crafting/capacitor"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.CAPACITOR.get(), 4)
            .pattern("PEP")
            .pattern(" W ")
            .define('P', taggedIngredient(Eln2Ingredients.TIN_PLATE.get()))
            .define('E', Eln2Ingredients.POLYETHYLENE.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_polyethylene", has(Eln2Ingredients.POLYETHYLENE.get()))
            .save(pWriter, resource("crafting/capacitor_from_polyethylene"))

        //#endregion

        //#region Circuit Board

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.UNCURED_CIRCUIT_BOARD.get(), 4)
            .pattern("PCP")
            .pattern("R R")
            .pattern("PCP")
            .define('P', Items.PAPER)
            .define('C', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('R', Eln2Ingredients.PHENOLIC_RESIN.get())
            .unlockedBy("has_phenolic_resin", has(Eln2Ingredients.PHENOLIC_RESIN.get()))
            .save(pWriter, resource("crafting/uncured_circuit_board"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.UNCURED_EPOXY_CIRCUIT_BOARD.get(), 4)
            .pattern("GCG")
            .pattern("E E")
            .pattern("GCG")
            .define('G', Eln2Ingredients.GLASS_FIBER.get())
            .define('C', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('E', Eln2Ingredients.EPOXY_RESIN.get())
            .unlockedBy("has_epoxy_resin", has(Eln2Ingredients.EPOXY_RESIN.get()))
            .save(pWriter, resource("crafting/uncured_epoxy_circuit_board"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.PLATINUM_BUSHING.get())
            .pattern("P P")
            .pattern("PPP")
            .define('P', Ingredient.of(Eln2ConventionTags.INGOT_PLATINUM))
            .unlockedBy("has_platinum_ingot", has(Eln2ConventionTags.INGOT_PLATINUM))
            .save(pWriter, resource("crafting/platinum_bushing"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .pattern("TRC")
            .pattern("WIS")
            .pattern(" B ")
            .define('T', Eln2Ingredients.VACUUM_TUBE.get())
            .define('R', Eln2Ingredients.RESISTOR.get())
            .define('C', Eln2Ingredients.CAPACITOR.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('I', Eln2Ingredients.INDUCTOR.get())
            .define('S', Eln2Ingredients.SOLDER.get())
            .define('B', Eln2Ingredients.RAW_CIRCUIT_BOARD.get())
            .unlockedBy("has_vacuum_tube", has(Eln2Ingredients.VACUUM_TUBE.get()))
            .save(pWriter, resource("crafting/primitive_circuit"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2PowerDevices.PRIMITIVE_DC_TO_DC_CONVERTER_BLOCK.get())
            .pattern("ICI")
            .pattern("PMP")
            .pattern("ICI")
            .define('I', Eln2Ingredients.INDUCTOR.get())
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .unlockedBy("has_primitive_circuit", has(Eln2Ingredients.PRIMITIVE_CIRCUIT.get()))
            .save(pWriter, resource("crafting/primitive_dc_to_dc_converter"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Batteries.PRIMITIVE_BATTERY_CONTROLLER_BLOCK.item.get())
            .pattern("TCT")
            .pattern("IMI")
            .pattern("CIC")
            .define('T', Eln2Ingredients.VACUUM_TUBE.get())
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('I', Eln2Ingredients.INDUCTOR.get())
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .unlockedBy("has_primitive_circuit", has(Eln2Ingredients.PRIMITIVE_CIRCUIT.get()))
            .save(pWriter, resource("crafting/primitive_battery_controller"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2PowerDevices.DC_TO_DC_CONVERTER_SPEC.item.get())
            .pattern("NMN")
            .pattern("IBI")
            .define('N', Eln2Grid.MICRO_GRID_INTERFACE_PART.item.get())
            .define('M', Eln2Ingredients.POWER_MODULE.get())
            .define('I', Eln2Ingredients.INDUCTOR.get())
            .define('B', Eln2Ingredients.BAKELITE.get())
            .unlockedBy("has_power_module", has(Eln2Ingredients.POWER_MODULE.get()))
            .save(pWriter, resource("crafting/micro_grid_dc_to_dc_converter_800w"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2BasicComponents.DIODE_PART.item.get(), 2)
            .pattern("CLC")
            .pattern("WBW")
            .define('C', Eln2Ingredients.COPPER_OXIDE_PLATE.get())
            .define('L', taggedIngredient(Eln2Ingredients.LEAD_PLATE.get()))
            .define('W', Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get())
            .define('B', Eln2Ingredients.BAKELITE.get())
            .unlockedBy("has_copper_oxide_plate", has(Eln2Ingredients.COPPER_OXIDE_PLATE.get()))
            .save(pWriter, resource("crafting/diode"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.FURNACE_BLOCK.item.get())
            .pattern("AWA")
            .pattern("PFP")
            .pattern("PMP")
            .define('A', Eln2Ingredients.ASBESTOS_FIBER.get())
            .define('W', Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('F', Items.FURNACE)
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .unlockedBy("has_machine_frame", has(Eln2Ingredients.MACHINE_FRAME.get()))
            .save(pWriter, resource("crafting/furnace"))

        //#endregion

        //#region Small Generators

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Thermal.ELECTRICAL_HEAT_ENGINE_PART.item.get())
            .pattern("PMP")
            .pattern("WSW")
            .pattern("IGI")
            .define('P', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('M', Eln2Ingredients.CRUDE_MAGNET.get())
            .define('W', Eln2Ingredients.COPPER_COIL.get())
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .define('I', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .unlockedBy("has_copper_coil", has(Eln2Ingredients.COPPER_COIL.get()))
            .save(pWriter, resource("crafting/electrical_heat_engine"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Solar.PHOTOVOLTAIC_PANEL_PART.item.get())
            .pattern("GGG")
            .pattern("CCC")
            .pattern("WCP")
            .define('G', Items.GLASS_PANE)
            .define('C', Eln2Ingredients.PHOTOVOLTAIC_CELL.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_photovoltaic_cell", has(Eln2Ingredients.PHOTOVOLTAIC_CELL.get()))
            .save(pWriter, resource("crafting/photovoltaic_panel"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Solar.COATED_PHOTOVOLTAIC_PANEL_PART.item.get())
            .pattern("GGG")
            .pattern("CCC")
            .pattern("WCP")
            .define('G', Items.GLASS_PANE)
            .define('C', Eln2Ingredients.COATED_PHOTOVOLTAIC_CELL.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('P', taggedIngredient(Eln2Ingredients.ALUMINIUM_PLATE.get()))
            .unlockedBy("has_coated_photovoltaic_cell", has(Eln2Ingredients.COATED_PHOTOVOLTAIC_CELL.get()))
            .save(pWriter, resource("crafting/coated_photovoltaic_panel"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Solar.PASSIVATED_PHOTOVOLTAIC_PANEL_PART.item.get())
            .pattern("GGG")
            .pattern("CCC")
            .pattern("WCP")
            .define('G', Eln2Ingredients.PTFE_SHEET.get())
            .define('C', Eln2Ingredients.PASSIVATED_PHOTOVOLTAIC_CELL.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('P', taggedIngredient(Eln2Ingredients.ALUMINIUM_PLATE.get()))
            .unlockedBy("has_passivated_photovoltaic_cell", has(Eln2Ingredients.PASSIVATED_PHOTOVOLTAIC_CELL.get()))
            .save(pWriter, resource("crafting/passivated_photovoltaic_panel"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Lights.SMALL_GARDEN_LIGHT.item.get(), 4)
            .pattern(" Q ")
            .pattern("WGW")
            .pattern(" P ")
            .define('Q', Items.QUARTZ)
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('G', Items.GLASS)
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_quartz", has(Items.QUARTZ))
            .save(pWriter, resource("crafting/small_garden_light"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Lights.TALL_GARDEN_LIGHT.item.get(), 2)
            .pattern("LL")
            .pattern("II")
            .define('L', Eln2Lights.SMALL_GARDEN_LIGHT.item.get())
            .define('I', Items.IRON_INGOT)
            .unlockedBy("has_small_garden_light", has(Eln2Lights.SMALL_GARDEN_LIGHT.item.get()))
            .save(pWriter, resource("crafting/tall_garden_light"))

        //#endregion

        //#region Oscilloscopes

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.ANALOG_OSCILLOSCOPE_PART.item.get())
            .pattern("BTB")
            .pattern("VCV")
            .pattern("XPX")
            .define('B', Eln2Ingredients.BAKELITE.get())
            .define('T', Eln2Ingredients.CATHODE_RAY_TUBE.get())
            .define('V', Eln2Ingredients.VACUUM_TUBE.get())
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('X', Eln2Ingredients.PROBE_BODY.get())
            .unlockedBy("has_cathode_ray_tube", has(Eln2Ingredients.CATHODE_RAY_TUBE.get()))
            .save(pWriter, resource("crafting/analog_oscilloscope"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.FLAT_OSCILLOSCOPE_PART.item.get())
            .pattern("BGB")
            .pattern("TCT")
            .pattern("XPX")
            .define('B', Eln2Ingredients.BAKELITE.get())
            .define('G', Items.GLASS_PANE)
            .define('T', Eln2Ingredients.TRANSISTOR.get())
            .define('C', Eln2Ingredients.SOLID_STATE_CIRCUIT.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('X', Eln2Ingredients.PROBE_BODY.get())
            .unlockedBy("has_transistor", has(Eln2Ingredients.TRANSISTOR.get()))
            .save(pWriter, resource("crafting/basic_two_channel_oscilloscope"))

        //#endregion

        //#region Switch

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2BasicComponents.SWITCH_PART.item.get(), 4)
            .pattern(" R ")
            .pattern(" P ")
            .pattern("WIW")
            .define('R', Eln2Ingredients.RUBBER.get())
            .define('P', Ingredient.of(ItemTags.PLANKS))
            .define('W', Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get())
            .define('I', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_insulated_wire", has(Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get()))
            .save(pWriter, resource("crafting/switch"))

        //#endregion

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2BasicComponents.CIRCUIT_BREAKER_PART.item.get())
            .pattern("BSB")
            .pattern("UCU")
            .pattern("PPP")
            .define('B', Eln2Ingredients.BAKELITE.get())
            .define('S', Eln2BasicComponents.SWITCH_PART.item.get())
            .define('U', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('C', Eln2Ingredients.COPPER_COIL.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_bakelite", has(Eln2Ingredients.BAKELITE.get()))
            .save(pWriter, resource("crafting/circuit_breaker"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Wires.HEAT_VALVE_PART.item.get())
            .pattern("PCP")
            .pattern("TUT")
            .pattern("PAP")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('C', Eln2Ingredients.COPPER_COIL.get())
            .define('T', Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part.item.get())
            .define('U', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('A', Eln2Ingredients.ASBESTOS_FIBER.get())
            .unlockedBy(
                "has_thermal_wire",
                has(Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part.item.get())
            )
            .save(pWriter, resource("crafting/heat_valve"))

        //#region Asbestos Separator

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.ASBESTOS_SEPARATOR.get())
            .pattern("RAR")
            .pattern("AAA")
            .pattern("RAR")
            .define('A', Eln2Ingredients.ASBESTOS_FIBER.get())
            .define('R', Eln2Ingredients.RUBBER.get())
            .unlockedBy("has_asbestos_fiber", has(Eln2Ingredients.ASBESTOS_FIBER.get()))
            .save(pWriter, resource("crafting/asbestos_separator"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.PTFE_SEPARATOR.get())
            .pattern("PPP")
            .pattern("PMP")
            .pattern("PPP")
            .define('P', Eln2Ingredients.PTFE_SHEET.get())
            .define('M', Eln2Ingredients.ION_EXCHANGE_MEMBRANE.get())
            .unlockedBy("has_ion_exchange_membrane", has(Eln2Ingredients.ION_EXCHANGE_MEMBRANE.get()))
            .save(pWriter, resource("crafting/ptfe_separator"))

        SimpleCookingRecipeBuilder.smelting(
            Ingredient.of(Eln2Ingredients.PTFE_POWDER.get()),
            RecipeCategory.MISC, Eln2Ingredients.PTFE_BILLET.get(), 0.2f, 200
        )
            .unlockedBy("has_ptfe_powder", has(Eln2Ingredients.PTFE_POWDER.get()))
            .save(pWriter, resource("smelting/ptfe_powder_to_ptfe_billet"))

        //#endregion

        //#region Fuses

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2BasicComponents.TIN_FUSE_1A.get(), 4)
            .pattern(" C ")
            .pattern(" T ")
            .pattern(" C ")
            .define('C', Eln2Ingredients.COPPER_WIRE.get())
            .define('T', Eln2Ingredients.TIN_WIRE.get())
            .unlockedBy("has_tin_wire", has(Eln2Ingredients.TIN_WIRE.get()))
            .save(pWriter, resource("crafting/tin_fuse_1a"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2BasicComponents.TIN_FUSE_5A.get(), 2)
            .pattern("CC ")
            .pattern("TT ")
            .pattern("CC ")
            .define('C', Eln2Ingredients.COPPER_WIRE.get())
            .define('T', Eln2Ingredients.TIN_WIRE.get())
            .unlockedBy("has_tin_wire", has(Eln2Ingredients.TIN_WIRE.get()))
            .save(pWriter, resource("crafting/tin_fuse_5a"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2BasicComponents.LEAD_FUSE_10A.get(), 2)
            .pattern(" C ")
            .pattern(" L ")
            .pattern(" C ")
            .define('C', Eln2Ingredients.COPPER_WIRE.get())
            .define('L', Eln2Ingredients.LEAD_WIRE.get())
            .unlockedBy("has_lead_wire", has(Eln2Ingredients.LEAD_WIRE.get()))
            .save(pWriter, resource("crafting/lead_fuse_10a"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2BasicComponents.LEAD_FUSE_25A.get())
            .pattern("CC ")
            .pattern("LL ")
            .pattern("CC ")
            .define('C', Eln2Ingredients.COPPER_WIRE.get())
            .define('L', Eln2Ingredients.LEAD_WIRE.get())
            .unlockedBy("has_lead_wire", has(Eln2Ingredients.LEAD_WIRE.get()))
            .save(pWriter, resource("crafting/lead_fuse_25a"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2BasicComponents.BRONZE_FUSE_50A.get())
            .pattern(" C ")
            .pattern(" B ")
            .pattern(" C ")
            .define('C', Eln2Ingredients.COPPER_WIRE.get())
            .define('B', Eln2Ingredients.BRONZE_PLATE.get())
            .unlockedBy("has_bronze_plate", has(Eln2Ingredients.BRONZE_PLATE.get()))
            .save(pWriter, resource("crafting/bronze_fuse_50a"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2BasicComponents.COPPER_FUSE_100A.get())
            .pattern(" C ")
            .pattern(" W ")
            .pattern(" C ")
            .define('C', Eln2Ingredients.COPPER_WIRE.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_copper_wire", has(Eln2Ingredients.COPPER_WIRE.get()))
            .save(pWriter, resource("crafting/copper_fuse_100a"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2BasicComponents.COPPER_FUSE_150A.get())
            .pattern("CC ")
            .pattern("WW ")
            .pattern("CC ")
            .define('C', Eln2Ingredients.COPPER_WIRE.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_copper_wire", has(Eln2Ingredients.COPPER_WIRE.get()))
            .save(pWriter, resource("crafting/copper_fuse_150a"))

        //#endregion

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2BasicComponents.FUSE_PANEL_PART.item.get())
            .pattern(" C ")
            .pattern(" P ")
            .pattern(" C ")
            .define('C', Eln2Ingredients.COPPER_WIRE.get())
            .define('P', Eln2Ingredients.RUBBER_WOOD_PANEL.get())
            .unlockedBy("has_rubber_wood_panel", has(Eln2Ingredients.RUBBER_WOOD_PANEL.get()))
            .save(pWriter, resource("crafting/fuse_panel"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.BURNER_BLOCK.item.get())
            .pattern("PIP")
            .pattern("BVB")
            .pattern("PPP")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('I', Items.FURNACE)
            .define('B', Items.BRICKS)
            .define('V', Eln2ForgeFluids.FLUID_PIPE_EXTRACTION_VALVE.get())
            .unlockedBy("has_fluid_extraction_valve", has(Eln2ForgeFluids.FLUID_PIPE_EXTRACTION_VALVE.get()))
            .save(pWriter, resource("crafting/burner_reactor"))

        //#region Probes

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.PROBE_BODY.get(), 4)
            .pattern("WR")
            .pattern("CP")
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('R', Items.REDSTONE)
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_primitive_circuit", has(Eln2Ingredients.PRIMITIVE_CIRCUIT.get()))
            .save(pWriter, resource("crafting/probe_body"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.POTENTIAL_PROBE_PART.item.get())
            .pattern(" B ")
            .pattern(" R ")
            .pattern(" W ")
            .define('B', Eln2Ingredients.PROBE_BODY.get())
            .define('R', Eln2Ingredients.RESISTOR.get())
            .define('W', Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get())
            .unlockedBy("has_probe_body", has(Eln2Ingredients.PROBE_BODY.get()))
            .save(pWriter, resource("crafting/potential_probe"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.CURRENT_PROBE_PART.item.get())
            .pattern(" B ")
            .pattern(" C ")
            .pattern(" W ")
            .define('B', Eln2Ingredients.PROBE_BODY.get())
            .define('C', Eln2Ingredients.COPPER_WIRE.get())
            .define('W', Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get())
            .unlockedBy("has_probe_body", has(Eln2Ingredients.PROBE_BODY.get()))
            .save(pWriter, resource("crafting/current_probe"))

        //#endregion

        //#region Signal Grid

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Grid.SIGNAL_GRID_CONNECT.item.get(), 8)
            .pattern(" W ")
            .pattern(" R ")
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('R', Items.REDSTONE)
            .unlockedBy("has_redstone", has(Items.REDSTONE))
            .save(pWriter, resource("crafting/signal_grid_cable"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Grid.SIGNAL_GRID_INTERFACE_PART.item.get(), 4)
            .pattern(" R ")
            .pattern(" C ")
            .define('R', Items.REDSTONE)
            .define('C', Eln2Grid.SIGNAL_GRID_CONNECT.item.get())
            .unlockedBy("has_signal_grid_cable", has(Eln2Grid.SIGNAL_GRID_CONNECT.item.get()))
            .save(pWriter, resource("crafting/signal_grid_interface"))

        //#endregion

        //#region Signal Components

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.SIGNAL_REFERENCE_PART.item.get())
            .pattern(" W ")
            .pattern(" R ")
            .pattern(" C ")
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('R', Items.REDSTONE)
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .unlockedBy("has_primitive_circuit", has(Eln2Ingredients.PRIMITIVE_CIRCUIT.get()))
            .save(pWriter, resource("crafting/signal_reference"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.SIGNAL_CAPACITOR_PART.item.get())
            .pattern("CCC")
            .pattern("WRW")
            .define('C', Eln2Ingredients.CAPACITOR.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('R', Items.REDSTONE)
            .unlockedBy("has_capacitor", has(Eln2Ingredients.CAPACITOR.get()))
            .save(pWriter, resource("crafting/signal_capacitor"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.SIGNAL_CLAMPER_PART.item.get())
            .pattern("RC")
            .pattern("RW")
            .define('R', Items.REDSTONE)
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_primitive_circuit", has(Eln2Ingredients.PRIMITIVE_CIRCUIT.get()))
            .save(pWriter, resource("crafting/signal_clamper"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.SIGNAL_OPAMP_PART.item.get())
            .pattern("RC")
            .pattern("WC")
            .define('R', Items.REDSTONE)
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_primitive_circuit", has(Eln2Ingredients.PRIMITIVE_CIRCUIT.get()))
            .save(pWriter, resource("crafting/signal_opamp"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.SIGNAL_PID_PART.item.get())
            .pattern("CC")
            .pattern("CW")
            .pattern("RR")
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('R', Items.REDSTONE)
            .unlockedBy("has_primitive_circuit", has(Eln2Ingredients.PRIMITIVE_CIRCUIT.get()))
            .save(pWriter, resource("crafting/signal_pid"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.RELAY_PART.item.get())
            .pattern("WGW")
            .pattern("RBP")
            .define('W', Eln2Ingredients.COPPER_COIL.get())
            .define('G', Items.GOLD_NUGGET)
            .define('R', Items.REDSTONE)
            .define('B', Eln2Ingredients.BAKELITE.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_bakelite", has(Eln2Ingredients.BAKELITE.get()))
            .save(pWriter, resource("crafting/relay"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.SIGNAL_RELAY_PART.item.get())
            .pattern("GCG")
            .pattern("RBR")
            .define('C', Eln2Ingredients.COPPER_COIL.get())
            .define('G', Items.GOLD_NUGGET)
            .define('R', Items.REDSTONE)
            .define('B', Eln2Ingredients.BAKELITE.get())
            .unlockedBy("has_bakelite", has(Eln2Ingredients.BAKELITE.get()))
            .save(pWriter, resource("crafting/signal_relay"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2FlowControl.SIGNAL_VALVE_BLOCK.item.get())
            .pattern(" R ")
            .pattern("FGF")
            .define('R', Eln2Signal.RELAY_PART.item.get())
            .define('F', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .unlockedBy("has_relay", has(Eln2Signal.RELAY_PART.item.get()))
            .save(pWriter, resource("crafting/signal_valve"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2FlowControl.FLOW_METER_BLOCK.item.get())
            .pattern(" B ")
            .pattern("FCF")
            .pattern("FFF")
            .define('B', Eln2Ingredients.PROBE_BODY.get())
            .define('F', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .define('C', Eln2Ingredients.COPPER_COIL.get())
            .unlockedBy("has_probe_body", has(Eln2Ingredients.PROBE_BODY.get()))
            .save(pWriter, resource("crafting/flow_meter"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2FlowControl.FLOW_CONTROLLER_BLOCK.item.get())
            .requires(Eln2FlowControl.FLOW_METER_BLOCK.item.get())
            .requires(Eln2FlowControl.SIGNAL_VALVE_BLOCK.item.get())
            .requires(Eln2Signal.SIGNAL_PID_PART.item.get())
            .unlockedBy("has_flow_meter", has(Eln2FlowControl.FLOW_METER_BLOCK.item.get()))
            .save(pWriter, resource("crafting/flow_controller"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.PYROMETER_PART.item.get())
            .pattern("G")
            .pattern("N")
            .pattern("B")
            .define('G', Eln2Ingredients.LENS.get())
            .define('N', Items.GOLD_NUGGET)
            .define('B', Eln2Ingredients.PROBE_BODY.get())
            .unlockedBy("has_probe_body", has(Eln2Ingredients.PROBE_BODY.get()))
            .save(pWriter, resource("crafting/pyrometer"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.TACHOMETER_PART.item.get())
            .pattern("BC")
            .pattern("SM")
            .define('B', Eln2Ingredients.PROBE_BODY.get())
            .define('C', Eln2Ingredients.COPPER_COIL.get())
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .define('M', Eln2Ingredients.IRON_AXLE_MOUNT.get())
            .unlockedBy("has_probe_body", has(Eln2Ingredients.PROBE_BODY.get()))
            .save(pWriter, resource("crafting/tachometer"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Signal.REDSTONE_RECEIVER_PART.item.get())
            .requires(Eln2Ingredients.PROBE_BODY.get())
            .requires(Items.REPEATER)
            .unlockedBy("has_probe_body", has(Eln2Ingredients.PROBE_BODY.get()))
            .save(pWriter, resource("crafting/redstone_receiver"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Signal.REDSTONE_EMITTER_PART.item.get())
            .requires(Eln2Ingredients.PROBE_BODY.get())
            .requires(Items.REDSTONE_TORCH)
            .unlockedBy("has_probe_body", has(Eln2Ingredients.PROBE_BODY.get()))
            .save(pWriter, resource("crafting/redstone_emitter"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.NIXIE_DISPLAY_PART.item.get())
            .pattern("TTT")
            .pattern(" B ")
            .define('T', Eln2Ingredients.NIXIE_TUBE.get())
            .define('B', Eln2Ingredients.PROBE_BODY.get())
            .unlockedBy("has_probe_body", has(Eln2Ingredients.PROBE_BODY.get()))
            .save(pWriter, resource("crafting/nixie_display"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.SIREN_PART.item.get())
            .pattern("R")
            .pattern("N")
            .pattern("B")
            .define('R', Items.RED_DYE)
            .define('N', Items.NOTE_BLOCK)
            .define('B', Eln2Ingredients.PROBE_BODY.get())
            .unlockedBy("has_probe_body", has(Eln2Ingredients.PROBE_BODY.get()))
            .save(pWriter, resource("crafting/siren"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.LEVEL_SENSOR_PART.item.get())
            .pattern("R")
            .pattern("C")
            .pattern("B")
            .define('R', Eln2Ingredients.RUBBER.get())
            .define('C', Eln2Ingredients.COPPER_ROD.get())
            .define('B', Eln2Ingredients.PROBE_BODY.get())
            .unlockedBy("has_probe_body", has(Eln2Ingredients.PROBE_BODY.get()))
            .save(pWriter, resource("crafting/level_sensor"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.RADIO_TRANSMITTER_PART.item.get())
            .pattern("R")
            .pattern("T")
            .pattern("B")
            .define('R', Eln2Ingredients.COPPER_ROD.get())
            .define('T', Eln2Ingredients.VACUUM_TUBE.get())
            .define('B', Eln2Ingredients.PROBE_BODY.get())
            .unlockedBy("has_probe_body", has(Eln2Ingredients.PROBE_BODY.get()))
            .save(pWriter, resource("crafting/radio_transmitter"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Signal.RADIO_RECEIVER_PART.item.get())
            .pattern(" L ")
            .pattern("CTC")
            .pattern(" B ")
            .define('L', Eln2Ingredients.INDUCTOR.get())
            .define('C', Eln2Ingredients.CAPACITOR.get())
            .define('T', Eln2Ingredients.VACUUM_TUBE.get())
            .define('B', Eln2Ingredients.PROBE_BODY.get())
            .unlockedBy("has_probe_body", has(Eln2Ingredients.PROBE_BODY.get()))
            .save(pWriter, resource("crafting/radio_receiver"))

        //#endregion

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2BasicComponents.GROUND_PART.item.get())
            .pattern(" I ")
            .pattern(" W ")
            .pattern(" P ")
            .define('I', Items.IRON_INGOT)
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('P', Ingredient.of(ItemTags.PLANKS))
            .unlockedBy("has_iron_ingot", has(Items.IRON_INGOT))
            .save(pWriter, resource("crafting/ground"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2BasicComponents.GROUND_SPEC.item.get())
            .pattern(" R ")
            .pattern(" N ")
            .pattern(" P ")
            .define('R', Eln2Ingredients.COPPER_ROD.get())
            .define('N', Items.IRON_NUGGET)
            .define('P', Ingredient.of(ItemTags.PLANKS))
            .unlockedBy("has_copper_rod", has(Eln2Ingredients.COPPER_ROD.get()))
            .save(pWriter, resource("crafting/ground_micro_grid"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2HeatingElements.LOW_VOLTAGE_IRON_HEATING_ELEMENT.get())
            .pattern("WW")
            .pattern("WW")
            .define('W', Eln2Ingredients.IRON_WIRE.get())
            .unlockedBy("has_iron_wire", has(Eln2Ingredients.IRON_WIRE.get()))
            .save(pWriter, resource("crafting/low_voltage_iron_heating_element"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2HeatingElements.NICHROME_HEATING_ELEMENT.get())
            .pattern("WWW")
            .pattern("WAW")
            .pattern("WWW")
            .define('W', Eln2Ingredients.NICHROME_WIRE.get())
            .define('A', Eln2Ingredients.ALUMINA.get())
            .unlockedBy("has_nichrome_wire", has(Eln2Ingredients.NICHROME_WIRE.get()))
            .save(pWriter, resource("crafting/nichrome_heating_element"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.PLATINUM_GAUZE.get())
            .pattern("WW")
            .pattern("WW")
            .define('W', Eln2Ingredients.PLATINUM_WIRE.get())
            .unlockedBy("has_platinum_wire", has(Eln2Ingredients.PLATINUM_WIRE.get()))
            .save(pWriter, resource("crafting/platinum_gauze"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.RAW_METAL_OXIDE_ELECTRODE.get())
            .pattern("C")
            .pattern("P")
            .pattern("P")
            .define('C', Eln2Ingredients.RUTHENIUM_IRIDIUM_CHLORIDE.get())
            .define('P', taggedIngredient(Eln2Ingredients.TITANIUM_PLATE.get()))
            .unlockedBy("has_ruthenium_iridium_chloride", has(Eln2Ingredients.RUTHENIUM_IRIDIUM_CHLORIDE.get()))
            .save(pWriter, resource("crafting/raw_metal_oxide_electrode"))

        SimpleCookingRecipeBuilder.smelting(
            Ingredient.of(Eln2Ingredients.RAW_METAL_OXIDE_ELECTRODE.get()),
            RecipeCategory.MISC,
            Eln2Processing.METAL_OXIDE_ELECTRODE.get(),
            0.5f,
            200
        )
            .unlockedBy("has_raw_metal_oxide_electrode", has(Eln2Ingredients.RAW_METAL_OXIDE_ELECTRODE.get()))
            .save(pWriter, resource("smelting/metal_oxide_electrode"))

        SimpleCookingRecipeBuilder.smelting(
            Ingredient.of(Eln2Ingredients.AMMONIUM_CHLOROPLATINATE.get()),
            RecipeCategory.MISC,
            Eln2Ingredients.PLATINUM_SPONGE.get(),
            0.5f,
            200
        )
            .unlockedBy("has_ammonium_chloroplatinate", has(Eln2Ingredients.AMMONIUM_CHLOROPLATINATE.get()))
            .save(pWriter, resource("smelting/platinum_sponge"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Ingredients.CARBIDE_BLEND.get(), 8)
            .requires(Eln2Ingredients.TUNGSTEN_CARBIDE.get(), 7)
            .requires(Ingredient.of(Eln2ConventionTags.INGOT_COBALT))
            .unlockedBy("has_cobalt_ingot", has(Eln2Ingredients.COBALT_INGOT.get()))
            .save(pWriter, resource("crafting/carbide_blend"))

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, Eln2Processing.CEMENTED_CARBIDE_CUTTING_TOOL.get())
            .pattern("T")
            .pattern("S")
            .define('T', Eln2Ingredients.CEMENTED_CARBIDE.get())
            .define('S', Eln2Processing.STEEL_CUTTING_TOOL.get())
            .unlockedBy("has_cemented_carbide", has(Eln2Ingredients.CEMENTED_CARBIDE.get()))
            .save(pWriter, resource("crafting/cemented_carbide_cutting_tool"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.HYDROGEN_REDUCTION_FURNACE_BLOCK.item.get())
            .pattern("AAA")
            .pattern("WBW")
            .pattern("PPP")
            .define('A', Eln2Ingredients.ASBESTOS_FIBER.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('B', Items.BRICKS)
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_asbestos_fiber", has(Eln2Ingredients.ASBESTOS_FIBER.get()))
            .save(pWriter, resource("crafting/hydrogen_reduction_furnace"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.RAW_GRAPHITE_ELECTRODE.get())
            .pattern("CCC")
            .pattern(" W ")
            .define('C', Eln2Ingredients.CARBON_PUTTY.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_carbon_putty", has(Eln2Ingredients.CARBON_PUTTY.get()))
            .save(pWriter, resource("crafting/raw_graphite_electrode"))

        SimpleCookingRecipeBuilder.smelting(
            Ingredient.of(Eln2Processing.RAW_GRAPHITE_ELECTRODE.get()),
            RecipeCategory.MISC,
            Eln2Processing.GRAPHITE_ELECTRODE.get(),
            0.5f,
            200
        ).apply {
            unlockedBy("has_raw_graphite_electrode", has(Eln2Processing.RAW_GRAPHITE_ELECTRODE.get()))
            save(pWriter, resource("smelting/raw_graphite_electrode_to_graphite_electrode"))
        }

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.ELECTROLYSIS_BLOCK_ITEM.get())
            .pattern("WPW")
            .pattern("FRF")
            .pattern("PPP")
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('F', Eln2Ingredients.MACHINE_FRAME.get())
            .define('R', Eln2Ingredients.RUBBER.get())
            .unlockedBy("has_machine_frame", has(Eln2Ingredients.MACHINE_FRAME.get()))
            .save(pWriter, resource("crafting/electrolysis"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.LEAD_CHAMBER_BLOCK.item.get(), 2)
            .pattern("P P")
            .pattern("   ")
            .pattern("P P")
            .define('P', taggedIngredient(Eln2Ingredients.LEAD_PLATE.get()))
            .unlockedBy("has_lead_plate", has(Eln2ConventionTags.PLATE_LEAD))
            .save(pWriter, resource("crafting/lead_chamber"))

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, Eln2Tools.DRILL.get())
            .pattern("TGM")
            .pattern("BCB")
            .pattern(" L ")
            .define('T', Eln2Ingredients.DRILL_BIT.get())
            .define('G', Eln2Ingredients.STEEL_GEAR.get())
            .define('M', Eln2Ingredients.BRUSHED_DC_MOTOR.get())
            .define('B', Eln2Ingredients.BAKELITE.get())
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('L', Eln2InventoryPower.LEAD_ACID_POWER_CELL.get())
            .unlockedBy("has_drill_bit", has(Eln2Ingredients.DRILL_BIT.get()))
            .save(pWriter, resource("crafting/drill"))

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, Eln2Tools.CHAINSAW.get())
            .pattern("SSS")
            .pattern("PGM")
            .pattern("RCR")
            .define('S', Eln2Ingredients.STEEL_BLADE.get())
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('M', Eln2Ingredients.BRUSHED_DC_MOTOR.get())
            .define('G', Eln2Ingredients.STEEL_GEAR.get())
            .define('C', Eln2InventoryPower.LEAD_ACID_POWER_CELL.get())
            .define('R', Eln2Ingredients.RUBBER.get())
            .unlockedBy("has_brushed_dc_motor", has(Eln2Ingredients.BRUSHED_DC_MOTOR.get()))
            .save(pWriter, resource("crafting/chainsaw"))

        ShapedRecipeBuilder.shaped(RecipeCategory.COMBAT, Eln2Tools.COILGUN.get())
            .pattern("KKC")
            .pattern("BGM")
            .pattern("KKC")
            .define('K', Eln2Ingredients.COPPER_COIL.get())
            .define('C', Eln2Ingredients.PULSE_CAPACITOR.get())
            .define('B', Eln2Ingredients.GUN_BARREL.get())
            .define('G', Eln2Ingredients.GUN_RECEIVER.get())
            .define('M', Eln2Ingredients.POWER_MODULE.get())
            .unlockedBy("has_power_module", has(Eln2Ingredients.POWER_MODULE.get()))
            .save(pWriter, resource("crafting/coilgun"))

        ShapedRecipeBuilder.shaped(RecipeCategory.COMBAT, Eln2Tools.TUNGSTEN_SABOT.get(), 4)
            .pattern(" T ")
            .pattern("BPB")
            .define('T', Eln2Ingredients.TUNGSTEN_CARBIDE.get())
            .define('B', taggedIngredient(Eln2Ingredients.BRONZE_PLATE.get()))
            .define('P', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .unlockedBy("has_tungsten_carbide", has(Eln2Ingredients.TUNGSTEN_CARBIDE.get()))
            .save(pWriter, resource("crafting/tungsten_sabot"))

        ShapedRecipeBuilder.shaped(RecipeCategory.COMBAT, Eln2Firearms.AUTOMATIC_RIFLE.get())
            .pattern("WPP")
            .pattern("BGR")
            .pattern(" PW")
            .define('W', ItemTags.PLANKS)
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('B', Eln2Ingredients.GUN_BARREL.get())
            .define('G', Eln2Ingredients.GUN_RECEIVER.get())
            .define('R', Eln2Ingredients.STEEL_SHAFT.get())
            .unlockedBy("has_gun_receiver", has(Eln2Ingredients.GUN_RECEIVER.get()))
            .save(pWriter, resource("crafting/automatic_rifle"))

        ShapedRecipeBuilder.shaped(RecipeCategory.COMBAT, Eln2Firearms.SNIPER_RIFLE.get())
            .pattern(" SR")
            .pattern("BBG")
            .pattern("KPK")
            .define('S', Eln2Tools.SCOPE.get())
            .define('R', Eln2Ingredients.STEEL_SHAFT.get())
            .define('B', Eln2Ingredients.GUN_BARREL.get())
            .define('G', Eln2Ingredients.GUN_RECEIVER.get())
            .define('K', Eln2Ingredients.BAKELITE.get())
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .unlockedBy("has_gun_receiver", has(Eln2Ingredients.GUN_RECEIVER.get()))
            .save(pWriter, resource("crafting/sniper_rifle"))

        ShapedRecipeBuilder.shaped(RecipeCategory.COMBAT, Eln2Firearms.SUPPRESSOR.get())
            .pattern("PPP")
            .pattern("TTT")
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('T', Eln2Ingredients.STEEL_TUBE.get())
            .unlockedBy("has_gun_receiver", has(Eln2Ingredients.GUN_RECEIVER.get()))
            .save(pWriter, resource("crafting/suppressor"))

        fun cartridge(output: Item, count: Int, powder: Int, vararg bullet: Pair<Ingredient, Int>) {
            val builder = ShapelessRecipeBuilder.shapeless(RecipeCategory.COMBAT, output, count)
                .requires(Eln2Firearms.CARTRIDGE_CASE.get(), count)
                .requires(Eln2Firearms.SMOKELESS_POWDER.get(), powder)

            bullet.forEach { (ingredient, amount) ->
                builder.requires(ingredient, amount)
            }

            builder
                .unlockedBy("has_smokeless_powder", has(Eln2Firearms.SMOKELESS_POWDER.get()))
                .save(pWriter, resource("crafting/${output.itemID.path}"))
        }

        val lead = taggedIngredient(Eln2Ingredients.LEAD_INGOT.get())
        val jacket = taggedIngredient(Eln2Ingredients.COPPER_PLATE.get())
        val core = Ingredient.of(Eln2Ingredients.CEMENTED_CARBIDE.get())

        cartridge(Eln2Firearms.RIFLE_CARTRIDGE.get(), 6, 1, lead to 1, jacket to 1)
        cartridge(Eln2Firearms.SUBSONIC_RIFLE_CARTRIDGE.get(), 6, 1, lead to 2)
        cartridge(Eln2Firearms.ARMOR_PIERCING_RIFLE_CARTRIDGE.get(), 6, 1, core to 1, jacket to 1)
        cartridge(Eln2Firearms.HEAVY_CARTRIDGE.get(), 4, 2, lead to 1, jacket to 1)
        cartridge(Eln2Firearms.ARMOR_PIERCING_HEAVY_CARTRIDGE.get(), 4, 2, core to 1, jacket to 1)

        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, Eln2Tools.GUN_TABLE.item.get())
            .pattern("PPS")
            .pattern("WCW")
            .pattern("W W")
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('S', Eln2Tools.SCREWDRIVER.get())
            .define('W', ItemTags.PLANKS)
            .define('C', Items.CHEST)
            .unlockedBy("has_coilgun", has(Eln2Tools.COILGUN.get()))
            .save(pWriter, resource("crafting/gun_table"))

        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, Eln2Tools.BALLISTIC_TEST_TARGET.item.get())
            .pattern("ICI")
            .pattern("IPI")
            .pattern("S S")
            .define('I', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('C', Eln2Ingredients.CONTROL_UNIT.get())
            .define('P', Items.PAPER)
            .define('S', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .unlockedBy("has_coilgun", has(Eln2Tools.COILGUN.get()))
            .save(pWriter, resource("crafting/ballistic_test_target"))

        ShapedRecipeBuilder.shaped(RecipeCategory.COMBAT, Eln2Tools.IRON_SIGHTS.get())
            .pattern("N N")
            .pattern(" P ")
            .define('N', Items.IRON_NUGGET)
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .unlockedBy("has_steel_plate", has(Eln2Ingredients.STEEL_PLATE.get()))
            .save(pWriter, resource("crafting/iron_sights"))

        ShapedRecipeBuilder.shaped(RecipeCategory.COMBAT, Eln2Tools.SCOPE.get())
            .pattern("TAT")
            .pattern("LPL")
            .define('T', Eln2Ingredients.STEEL_TUBE.get())
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('L', Eln2Ingredients.LENS.get())
            .define('A', Items.AMETHYST_SHARD)
            .unlockedBy("has_lens", has(Eln2Ingredients.LENS.get()))
            .save(pWriter, resource("crafting/scope"))

        ShapedRecipeBuilder.shaped(RecipeCategory.COMBAT, Eln2Tools.GUN_FLASHLIGHT.get())
            .pattern("PPP")
            .pattern("GLC")
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('G', Items.GLASS_PANE)
            .define('L', Eln2Lights.LIGHT_BULB_240V_100W.get())
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .unlockedBy("has_light_bulb", has(Eln2Lights.LIGHT_BULB_240V_100W.get()))
            .save(pWriter, resource("crafting/gun_flashlight"))

        ShapedRecipeBuilder.shaped(RecipeCategory.COMBAT, Eln2Tools.LASER_SIGHT.get())
            .pattern("PCP")
            .pattern("LD ")
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('L', Eln2Ingredients.LENS.get())
            .define('D', Eln2Ingredients.LASER_DIODE.get())
            .unlockedBy("has_laser_diode", has(Eln2Ingredients.LASER_DIODE.get()))
            .save(pWriter, resource("crafting/laser_sight"))

        ShapedRecipeBuilder.shaped(RecipeCategory.COMBAT, Eln2Tools.RANGEFINDER.get())
            .pattern("PCP")
            .pattern("LDL")
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('C', Eln2Ingredients.CONTROL_UNIT.get())
            .define('L', Eln2Ingredients.LENS.get())
            .define('D', Eln2Ingredients.LASER_DIODE.get())
            .unlockedBy("has_laser_diode", has(Eln2Ingredients.LASER_DIODE.get()))
            .save(pWriter, resource("crafting/rangefinder"))

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, Eln2Tools.MINERS_HELMET.get())
            .pattern("L")
            .pattern("P")
            .pattern("H")
            .define('L', Eln2Ingredients.CARBIDE_LAMP.get())
            .define('P', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('H', Items.IRON_HELMET)
            .unlockedBy("has_carbide_lamp", has(Eln2Ingredients.CARBIDE_LAMP.get()))
            .save(pWriter, resource("crafting/miners_helmet"))

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, Eln2Ingredients.CARBIDE_LAMP.get())
            .pattern("GF")
            .pattern("BB")
            .define('G', Items.GLASS_PANE)
            .define('F', Items.FLINT_AND_STEEL)
            .define('B', taggedIngredient(Eln2Ingredients.BRONZE_PLATE.get()))
            .unlockedBy("has_bronze_plate", has(Eln2Ingredients.BRONZE_PLATE.get()))
            .save(pWriter, resource("crafting/carbide_lamp"))

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, Eln2Tools.DIVING_HELMET.get())
            .pattern("PPP")
            .pattern("PGP")
            .pattern("RRR")
            .define('P', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('G', Items.GLASS_PANE)
            .define('R', Eln2Ingredients.RUBBER.get())
            .unlockedBy("has_rubber", has(Eln2Ingredients.RUBBER.get()))
            .save(pWriter, resource("crafting/diving_helmet"))

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, Eln2Tools.OXYGEN_TANK.get())
            .pattern("RCR")
            .pattern(" V ")
            .pattern(" C ")
            .define('C', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('V', Eln2Ingredients.PRESSURE_VESSEL.get())
            .define('R', Eln2Ingredients.RUBBER.get())
            .unlockedBy("has_pressure_vessel", has(Eln2Ingredients.PRESSURE_VESSEL.get()))
            .save(pWriter, resource("crafting/oxygen_tank"))

        ShapedRecipeBuilder.shaped(RecipeCategory.COMBAT, Eln2Tools.PLATE_CARRIER.get())
            .pattern("L L")
            .pattern("LPL")
            .pattern("RLR")
            .define('L', Items.LEATHER)
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('R', Eln2Ingredients.RUBBER.get())
            .unlockedBy("has_steel_plate", has(Eln2Ingredients.STEEL_PLATE.get()))
            .save(pWriter, resource("crafting/plate_carrier"))

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, Eln2Tools.FLASHLIGHT.get())
            .pattern("GLG")
            .pattern("ISP")
            .pattern(" R ")
            .define('G', Items.GLASS_PANE)
            .define('L', Eln2Lights.LIGHT_BULB_240V_100W.get())
            .define('I', Items.IRON_INGOT)
            .define('S', Eln2BasicComponents.SWITCH_PART.item.get())
            .define('P', Eln2Grid.POWER_GRID_CONNECT_COPPER.item.get())
            .define('R', Eln2Ingredients.RUBBER.get())
            .unlockedBy("has_light_bulb", has(Eln2Lights.LIGHT_BULB_240V_100W.get()))
            .save(pWriter, resource("crafting/flashlight"))

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, Eln2Tools.MINERS_COMPASS.get())
            .pattern(" G ")
            .pattern("CMC")
            .pattern(" C ")
            .define('G', Items.GLASS_PANE)
            .define('C', Tags.Items.INGOTS_COPPER)
            .define('M', Eln2Ores.MAGNETITE_ORE.rawOreItem.get())
            .unlockedBy("has_raw_magnetite", has(Eln2Ores.MAGNETITE_ORE.rawOreItem.get()))
            .save(pWriter, resource("crafting/miners_compass"))

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, Eln2Tools.METAL_DETECTOR.get())
            .pattern(" VS")
            .pattern(" IR")
            .pattern("LC ")
            .define('V', Eln2Ingredients.VACUUM_TUBE.get())
            .define('S', Eln2BasicComponents.SWITCH_PART.item.get())
            .define('I', Items.IRON_INGOT)
            .define('R', Eln2Ingredients.RESISTOR.get())
            .define('L', Eln2Ingredients.COPPER_COIL.get())
            .define('C', Eln2Ingredients.CAPACITOR.get())
            .unlockedBy("has_vacuum_tube", has(Eln2Ingredients.VACUUM_TUBE.get()))
            .save(pWriter, resource("crafting/metal_detector"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2InventoryPower.POWER_CELL_CHARGER_BLOCK.item.get())
            .pattern("WHW")
            .pattern("DCD")
            .pattern("PMP")
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('H', Items.CHEST)
            .define('D', Eln2BasicComponents.DIODE_PART.item.get())
            .define('C', Eln2Ingredients.CONTROL_UNIT.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .unlockedBy("has_control_unit", has(Eln2Ingredients.CONTROL_UNIT.get()))
            .save(pWriter, resource("crafting/power_cell_charger"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Vehicles.JUMPER_PEDESTAL_BLOCK.item.get())
            .pattern("C C")
            .pattern("WPW")
            .pattern("PPP")
            .define('C', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('W', Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_buggy", has(Eln2Vehicles.BUGGY_ITEM.get()))
            .unlockedBy("has_armored_car", has(Eln2Vehicles.ARMORED_CAR_ITEM.get()))
            .save(pWriter, resource("crafting/jumper_pedestal"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Vehicles.VEHICLE_INTERFACE_BLOCK.item.get())
            .pattern("PHP")
            .pattern("PCP")
            .pattern("RFP")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('H', Items.HOPPER)
            .define('C', Items.CHEST)
            .define('R', Eln2Ingredients.RUBBER.get())
            .define('F', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .unlockedBy("has_buggy", has(Eln2Vehicles.BUGGY_ITEM.get()))
            .unlockedBy("has_armored_car", has(Eln2Vehicles.ARMORED_CAR_ITEM.get()))
            .save(pWriter, resource("crafting/vehicle_interface"))

        //#region Steam Turbine

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.TURBINE_ROTOR.get())
            .pattern(" B ")
            .pattern("BSB")
            .pattern(" B ")
            .define('B', taggedIngredient(Eln2Ingredients.BRONZE_PLATE.get()))
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .unlockedBy("has_bronze_plate", has(Eln2Ingredients.BRONZE_PLATE.get()))
            .save(pWriter, resource("crafting/turbine_rotor"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.GAS_TURBINE_WHEEL.get())
            .pattern("BBB")
            .pattern("BSB")
            .pattern("BBB")
            .define('B', Eln2Ingredients.SUPERALLOY_BLADE.get())
            .define('S', Eln2Ingredients.STEEL_SHAFT.get())
            .unlockedBy("has_superalloy_blade", has(Eln2Ingredients.SUPERALLOY_BLADE.get()))
            .save(pWriter, resource("crafting/gas_turbine_wheel"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.COMPRESSOR_ROTOR.get())
            .pattern("PPP")
            .pattern("PSP")
            .pattern("PPP")
            .define('P', taggedIngredient(Eln2Ingredients.TITANIUM_PLATE.get()))
            .define('S', Eln2Ingredients.STEEL_SHAFT.get())
            .unlockedBy("has_titanium_plate", has(Eln2Ingredients.TITANIUM_PLATE.get()))
            .save(pWriter, resource("crafting/compressor_rotor"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.STEAM_INJECTOR.get())
            .pattern(" P ")
            .pattern("THT")
            .pattern(" P ")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('T', Eln2ForgeFluids.IRON_TANK.blockAndItem.item.get())
            .define('H', Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get())
            .unlockedBy("has_pipe_heat_exchange_assembly", has(Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get()))
            .save(pWriter, resource("crafting/steam_injector"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.CONDENSER_UNIT.get())
            .pattern("PPP")
            .pattern("CDC")
            .pattern("PPP")
            .define('P', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .define('D', Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK.item.get())
            .define('C', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .unlockedBy("has_condenser_distillation_module", has(Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK.item.get()))
            .save(pWriter, resource("crafting/condenser_unit"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.BEARING_ASSEMBLY.get())
            .pattern("I I")
            .pattern("S S")
            .pattern("A A")
            .define('I', Items.IRON_BLOCK)
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .define('A', Eln2Ingredients.IRON_AXLE_MOUNT.get())
            .unlockedBy("has_iron_axle_mount", has(Eln2Ingredients.IRON_AXLE_MOUNT.get()))
            .save(pWriter, resource("crafting/bearing_assembly"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.TURBINE_CASING.get())
            .pattern("III")
            .pattern("IMI")
            .pattern("IAI")
            .define('I', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .define('A', Eln2Ingredients.ASBESTOS_FIBER.get())
            .unlockedBy("has_machine_frame", has(Eln2Ingredients.MACHINE_FRAME.get()))
            .save(pWriter, resource("crafting/turbine_casing"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.TURBINE_CONTROLLER.get())
            .pattern("CC ")
            .pattern("RG ")
            .pattern("WW ")
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('R', Items.REDSTONE)
            .define('G', Items.GOLD_NUGGET)
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_primitive_circuit", has(Eln2Ingredients.PRIMITIVE_CIRCUIT.get()))
            .save(pWriter, resource("crafting/turbine_controller"))

        //#endregion

        //#region Alloying Smelter

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.ALLOYING_SMELTER_BLOCK.item.get())
            .pattern("BAB")
            .pattern("BFB")
            .pattern("BPB")
            .define('B', Items.BRICKS)
            .define('A', Eln2Ingredients.ASBESTOS_FIBER.get())
            .define('F', Items.FURNACE)
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_bricks", has(Items.BRICKS))
            .save(pWriter, resource("crafting/alloying_smelter"))

        //#endregion

        LOG.info("Generated manual recipes.")
    }

    private fun buildReactingRecipes(pWriter: Consumer<FinishedRecipe?>) {
        fun conditions(minTemperature: Double, maxTemperature: Double, releasedHeat: Double, duration: Double) =
            ReactionConditions(
                Quantity(minTemperature, KELVIN),
                Quantity(maxTemperature, KELVIN),
                Quantity(releasedHeat, KILO * JOULE),
                Quantity(duration, SECOND)
            )

        fun reacting(minTemperature: Double, maxTemperature: Double, releasedHeat: Double, duration: Double) =
            ReactingRecipe.Builder(Eln2Processing.REACTING_RECIPE)
                .withConditions(conditions(minTemperature, maxTemperature, releasedHeat, duration))
                .unlockedBy("has_stirred_reactor", has(Eln2Processing.STIRRED_REACTOR_BLOCK.item.get()))

        fun cracking(
            absorbedHeat: Double,
            duration: Double,
            minTemperature: Double = 1070.0,
            maxTemperature: Double = 1130.0
        ) =
            ReactingRecipe.Builder(Eln2Processing.CRACKING_RECIPE)
                .withConditions(conditions(minTemperature, maxTemperature, -absorbedHeat, duration))
                .unlockedBy("has_steam_cracker", has(Eln2Processing.STEAM_CRACKER_BLOCK_ITEM.get()))

        cracking(60.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.NAPHTHA.get(), 100))
            .withInput(FluidStack(Eln2ForgeFluids.STEAM.get(), 5000))
            .withOutput(FluidStack(Eln2ForgeFluids.BUTADIENE.get(), 4000))
            .withOutput(FluidStack(Eln2ForgeFluids.METHANE.get(), 3000))
            .save(pWriter, resource("cracking/naphtha"))

        cracking(25.0, 5.0)
            .withInput(FluidStack(Eln2ForgeFluids.PETROLEUM_GAS.get(), 1000))
            .withInput(FluidStack(Eln2ForgeFluids.STEAM.get(), 500))
            .withOutput(FluidStack(Eln2ForgeFluids.ETHYLENE.get(), 700))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 300))
            .save(pWriter, resource("cracking/petroleum_gas"))

        cracking(120.0, 6.0)
            .withInput(FluidStack(Eln2ForgeFluids.METHANE.get(), 1000))
            .withInput(FluidStack(Eln2ForgeFluids.STEAM.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 3000))
            .withOutput(FluidStack(Eln2ForgeFluids.CARBON_MONOXIDE.get(), 1000))
            .save(pWriter, resource("cracking/methane"))

        cracking(60.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.CHLORODIFLUOROMETHANE.get(), 2000))
            .withInput(FluidStack(Eln2ForgeFluids.STEAM.get(), 2000))
            .withOutput(FluidStack(Eln2ForgeFluids.TETRAFLUOROETHYLENE.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 2000))
            .save(pWriter, resource("cracking/chlorodifluoromethane"))

        cracking(60.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.KEROSENE.get(), 100))
            .withInput(FluidStack(Eln2ForgeFluids.STEAM.get(), 5000))
            .withOutput(FluidStack(Eln2ForgeFluids.PROPYLENE.get(), 4000))
            .withOutput(FluidStack(Eln2ForgeFluids.ETHYLENE.get(), 3000))
            .save(pWriter, resource("cracking/kerosene"))

        cracking(40.0, 5.0, minTemperature = 750.0, maxTemperature = 830.0)
            .withInput(FluidStack(Eln2ForgeFluids.DICHLOROETHANE.get(), 10))
            .withOutput(FluidStack(Eln2ForgeFluids.VINYL_CHLORIDE.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 1000))
            .save(pWriter, resource("cracking/dichloroethane"))

        reacting(500.0, 570.0, 25.0, 6.0)
            .withInput(FluidStack(Eln2ForgeFluids.CARBON_MONOXIDE.get(), 1000))
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 2000))
            .withOutput(FluidStack(Eln2ForgeFluids.METHANOL.get(), 10))
            .save(pWriter, resource("reacting/methanol"))

        reacting(420.0, 500.0, 15.0, 6.0)
            .withInput(FluidStack(Eln2ForgeFluids.ETHYLENE.get(), 1000))
            .withInput(FluidStack(Eln2ForgeFluids.OXYGEN.get(), 10))
            .withOutput(ItemStack(Eln2Ingredients.POLYETHYLENE.get(), 4))
            .save(pWriter, resource("reacting/polyethylene"))

        reacting(420.0, 480.0, 0.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.LUBRICATING_OIL.get(), 40))
            .withInput(Ingredient.of(Eln2Ingredients.POLYETHYLENE.get()), 4)
            .withOutput(ItemStack(Eln2Ingredients.OIL_FILLED_POLYETHYLENE.get(), 4))
            .save(pWriter, resource("reacting/oil_filled_polyethylene"))

        reacting(290.0, 340.0, 0.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.NAPHTHA.get(), 40))
            .withInput(Ingredient.of(Eln2Ingredients.POLYETHYLENE_FILM.get()), 4)
            .withOutput(ItemStack(Eln2Ingredients.BATTERY_SEPARATOR.get(), 4))
            .save(pWriter, resource("reacting/battery_separator"))

        reacting(320.0, 380.0, 10.0, 8.0)
            .withInput(FluidStack(Eln2ForgeFluids.BUTADIENE.get(), 1000))
            .withCatalyst(Ingredient.of(Eln2Ingredients.ROCK_SALT_DUST.get()))
            .withOutput(ItemStack(Eln2Ingredients.SYNTHETIC_RUBBER.get(), 4))
            .save(pWriter, resource("reacting/synthetic_rubber"))

        reacting(570.0, 720.0, 6.0, 5.0)
            .withInput(FluidStack(Eln2ForgeFluids.METHANOL.get(), 10))
            .withCatalyst(Ingredient.of(Eln2Ingredients.COPPER_COIL.get()))
            .withOutput(FluidStack(Eln2ForgeFluids.FORMALDEHYDE.get(), 10))
            .save(pWriter, resource("reacting/formaldehyde"))

        reacting(330.0, 380.0, 1.0, 5.0)
            .withInput(FluidStack(Eln2ForgeFluids.CREOSOTE.get(), 10))
            .withInput(FluidStack(Eln2ForgeFluids.SODIUM_HYDROXIDE_SOLUTION.get(), 5))
            .withOutput(FluidStack(Eln2ForgeFluids.PHENOL.get(), 5))
            .save(pWriter, resource("reacting/phenol"))

        reacting(350.0, 400.0, 1.5, 6.0)
            .withInput(FluidStack(Eln2ForgeFluids.PHENOL.get(), 5))
            .withInput(FluidStack(Eln2ForgeFluids.FORMALDEHYDE.get(), 5))
            .withOutput(ItemStack(Eln2Ingredients.PHENOLIC_RESIN.get(), 4))
            .save(pWriter, resource("reacting/phenolic_resin"))

        reacting(330.0, 390.0, 30.0, 5.0)
            .withInput(FluidStack(Eln2ForgeFluids.ETHYLENE.get(), 1000))
            .withInput(FluidStack(Eln2ForgeFluids.CHLORINE.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.DICHLOROETHANE.get(), 10))
            .save(pWriter, resource("reacting/dichloroethane"))

        reacting(320.0, 350.0, 15.0, 6.0)
            .withInput(FluidStack(Eln2ForgeFluids.VINYL_CHLORIDE.get(), 1000))
            .withInput(FluidStack(Fluids.WATER, 10))
            .withOutput(ItemStack(Eln2Ingredients.PVC.get(), 8))
            .save(pWriter, resource("reacting/pvc"))

        reacting(340.0, 370.0, 10.0, 15.0)
            .withInput(FluidStack(Eln2ForgeFluids.SODIUM_HYDROXIDE_SOLUTION.get(), 100))
            .withInput(Ingredient.of(Eln2ConventionTags.INGOT_NICKEL), 1)
            .withAdditive(Ingredient.of(Eln2ConventionTags.INGOT_ALUMINIUM))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 1500))
            .withOutput(ItemStack(Eln2Ingredients.NICKEL_CATALYST.get(), 2))
            .save(pWriter, resource("reacting/nickel_catalyst"))

        reacting(330.0, 380.0, 20.0, 6.0)
            .withInput(FluidStack(Eln2ForgeFluids.CYCLOHEXANE.get(), 10))
            .withInput(FluidStack(Eln2ForgeFluids.NITRIC_ACID.get(), 20))
            .withOutput(FluidStack(Eln2ForgeFluids.NITROGEN_DIOXIDE.get(), 500))
            .withOutput(ItemStack(Eln2Ingredients.ADIPIC_ACID.get(), 2))
            .save(pWriter, resource("reacting/adipic_acid"))

        reacting(420.0, 490.0, 20.0, 8.0)
            .withInput(FluidStack(Eln2ForgeFluids.AMMONIA.get(), 2000))
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 4000))
            .withInput(Ingredient.of(Eln2Ingredients.ADIPIC_ACID.get()), 1)
            .withCatalyst(Ingredient.of(Eln2Ingredients.NICKEL_CATALYST.get()))
            .withOutput(FluidStack(Eln2ForgeFluids.HEXAMETHYLENEDIAMINE.get(), 10))
            .save(pWriter, resource("reacting/hexamethylenediamine"))

        reacting(520.0, 560.0, 5.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.HEXAMETHYLENEDIAMINE.get(), 10))
            .withInput(Ingredient.of(Eln2Ingredients.ADIPIC_ACID.get()), 1)
            .withOutput(ItemStack(Eln2Ingredients.NYLON.get(), 4))
            .save(pWriter, resource("reacting/nylon"))

        reacting(360.0, 400.0, 30.0, 6.0)
            .withInput(FluidStack(Eln2ForgeFluids.CUMENE.get(), 10))
            .withInput(FluidStack(Eln2ForgeFluids.OXYGEN.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.PHENOL.get(), 10))
            .withOutput(FluidStack(Eln2ForgeFluids.ACETONE.get(), 10))
            .save(pWriter, resource("reacting/phenol_from_cumene"))

        reacting(320.0, 350.0, 5.0, 8.0)
            .withInput(FluidStack(Eln2ForgeFluids.PHENOL.get(), 20))
            .withInput(FluidStack(Eln2ForgeFluids.ACETONE.get(), 10))
            .withOutput(ItemStack(Eln2Ingredients.BISPHENOL_A.get(), 2))
            .save(pWriter, resource("reacting/bisphenol_a"))

        reacting(720.0, 800.0, 20.0, 5.0)
            .withInput(FluidStack(Eln2ForgeFluids.PROPYLENE.get(), 1000))
            .withInput(FluidStack(Eln2ForgeFluids.CHLORINE.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.ALLYL_CHLORIDE.get(), 10))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 1000))
            .save(pWriter, resource("reacting/allyl_chloride"))

        reacting(280.0, 340.0, 10.0, 6.0)
            .withInput(FluidStack(Eln2ForgeFluids.ALLYL_CHLORIDE.get(), 10))
            .withInput(FluidStack(Eln2ForgeFluids.CHLORINE.get(), 1000))
            .withAdditive(Ingredient.of(Eln2Ingredients.SODIUM_CARBONATE_DUST.get()))
            .withOutput(FluidStack(Eln2ForgeFluids.EPICHLOROHYDRIN.get(), 10))
            .withOutput(FluidStack(Eln2ForgeFluids.BRINE.get(), 10))
            .save(pWriter, resource("reacting/epichlorohydrin"))

        reacting(340.0, 380.0, 10.0, 8.0)
            .withInput(FluidStack(Eln2ForgeFluids.EPICHLOROHYDRIN.get(), 10))
            .withInput(FluidStack(Eln2ForgeFluids.SODIUM_HYDROXIDE_SOLUTION.get(), 10))
            .withInput(Ingredient.of(Eln2Ingredients.BISPHENOL_A.get()), 1)
            .withOutput(FluidStack(Eln2ForgeFluids.BRINE.get(), 10))
            .withOutput(ItemStack(Eln2Ingredients.EPOXY_RESIN.get(), 4))
            .save(pWriter, resource("reacting/epoxy_resin"))

        reacting(550.0, 620.0, 10.0, 8.0)
            .withInput(FluidStack(Eln2ForgeFluids.CHLOROMETHANE.get(), 2000))
            .withInput(Ingredient.of(Eln2Ingredients.SILICON.get()), 1)
            .withCatalyst(Ingredient.of(Eln2Ingredients.COPPER_DUST.get()))
            .withOutput(FluidStack(Eln2ForgeFluids.DIMETHYLDICHLOROSILANE.get(), 10))
            .save(pWriter, resource("reacting/dimethyldichlorosilane"))

        reacting(310.0, 360.0, 10.0, 6.0)
            .withInput(FluidStack(Eln2ForgeFluids.DIMETHYLDICHLOROSILANE.get(), 10))
            .withInput(FluidStack(Fluids.WATER, 10))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 2000))
            .withOutput(ItemStack(Eln2Ingredients.SILICONE_RUBBER.get(), 4))
            .save(pWriter, resource("reacting/silicone_rubber"))

        fun gasTreating(minTemperature: Double, maxTemperature: Double, duration: Double) =
            ReactingRecipe.Builder(Eln2Processing.GAS_TREATING_RECIPE)
                .withConditions(conditions(minTemperature, maxTemperature, 0.0, duration))
                .unlockedBy(
                    "has_controlled_atmosphere_furnace",
                    has(Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_BLOCK.item.get())
                )

        gasTreating(1300.0, 1450.0, 15.0)
            .withInput(FluidStack(Eln2ForgeFluids.TRICHLOROSILANE_GAS.get(), 900))
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 900))
            .withInput(Ingredient.of(Eln2Ingredients.SILICON.get()), 1)
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 2700))
            .withOutput(ItemStack(Eln2Ingredients.POLYSILICON.get(), 2))
            .save(pWriter, resource("gas_treating/polysilicon"))

        gasTreating(1270.0, 1420.0, 20.0)
            .withInput(FluidStack(Eln2ForgeFluids.OXYGEN.get(), 2000))
            .withInput(Ingredient.of(Eln2Ingredients.SILICON_WAFER.get()), 4)
            .withAdditive(Ingredient.of(Eln2Ingredients.BORAX_DUST.get()))
            .withOutput(ItemStack(Eln2Ingredients.JUNCTION_WAFER.get(), 4))
            .save(pWriter, resource("gas_treating/junction_wafer"))

        gasTreating(1270.0, 1420.0, 20.0)
            .withInput(FluidStack(Eln2ForgeFluids.OXYGEN.get(), 2000))
            .withInput(Ingredient.of(Eln2Ingredients.TEXTURED_WAFER.get()), 4)
            .withAdditive(Ingredient.of(Eln2Ingredients.BORAX_DUST.get()))
            .withOutput(ItemStack(Eln2Ingredients.TEXTURED_JUNCTION_WAFER.get(), 4))
            .save(pWriter, resource("gas_treating/textured_junction_wafer"))

        gasTreating(1000.0, 1100.0, 15.0)
            .withInput(FluidStack(Eln2ForgeFluids.SILANE.get(), 300))
            .withInput(FluidStack(Eln2ForgeFluids.AMMONIA.get(), 400))
            .withInput(Ingredient.of(Eln2Ingredients.JUNCTION_WAFER.get()), 4)
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 1200))
            .withOutput(ItemStack(Eln2Ingredients.COATED_WAFER.get(), 4))
            .save(pWriter, resource("gas_treating/coated_wafer"))

        gasTreating(1000.0, 1100.0, 30.0)
            .withInput(FluidStack(Eln2ForgeFluids.SILANE.get(), 600))
            .withInput(FluidStack(Eln2ForgeFluids.AMMONIA.get(), 800))
            .withInput(Ingredient.of(Eln2Ingredients.TEXTURED_JUNCTION_WAFER.get()), 4)
            .withAdditive(Ingredient.of(Eln2Ingredients.ALUMINA.get()))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 2400))
            .withOutput(ItemStack(Eln2Ingredients.PASSIVATED_WAFER.get(), 4))
            .save(pWriter, resource("gas_treating/passivated_wafer"))

        gasTreating(1270.0, 1420.0, 20.0)
            .withInput(FluidStack(Eln2ForgeFluids.OXYGEN.get(), 4000))
            .withInput(Ingredient.of(Eln2Ingredients.SILICON_WAFER.get()), 4)
            .withOutput(ItemStack(Eln2Ingredients.OXIDIZED_WAFER.get(), 4))
            .save(pWriter, resource("gas_treating/oxidized_wafer"))

        gasTreating(1270.0, 1420.0, 20.0)
            .withInput(FluidStack(Eln2ForgeFluids.OXYGEN.get(), 2000))
            .withInput(Ingredient.of(Eln2Ingredients.ETCHED_WAFER.get()), 4)
            .withAdditive(Ingredient.of(Eln2Ingredients.BORAX_DUST.get()))
            .withOutput(ItemStack(Eln2Ingredients.DOPED_WAFER.get(), 4))
            .save(pWriter, resource("gas_treating/doped_wafer"))

        gasTreating(600.0, 750.0, 15.0)
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 2000))
            .withInput(Ingredient.of(Eln2Ingredients.CRUDE_NICKEL_OXIDE.get()), 4)
            .withOutput(ItemStack(Eln2Ingredients.CRUDE_NICKEL.get(), 4))
            .save(pWriter, resource("gas_treating/crude_nickel"))

        gasTreating(320.0, 350.0, 15.0)
            .withInput(FluidStack(Eln2ForgeFluids.CARBON_MONOXIDE.get(), 4000))
            .withInput(Ingredient.of(Eln2Ingredients.CRUDE_NICKEL.get()), 4)
            .withOutput(FluidStack(Eln2ForgeFluids.NICKEL_CARBONYL.get(), 1000))
            .withOutput(ItemStack(Eln2Ingredients.NICKEL_RESIDUE.get()))
            .save(pWriter, resource("gas_treating/nickel_carbonyl"))

        gasTreating(470.0, 530.0, 15.0)
            .withInput(FluidStack(Eln2ForgeFluids.NICKEL_CARBONYL.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.CARBON_MONOXIDE.get(), 4000))
            .withOutput(ItemStack(Eln2Ingredients.NICKEL_INGOT.get(), 4))
            .save(pWriter, resource("gas_treating/nickel_ingot"))

        gasTreating(850.0, 950.0, 20.0)
            .withInput(FluidStack(Eln2ForgeFluids.CHLORINE.get(), 1000))
            .withInput(Ingredient.of(Eln2Ingredients.RUTHENIUM_IRIDIUM_RESIDUE.get()), 1)
            .withAdditive(Ingredient.of(Eln2Ingredients.ROCK_SALT_DUST.get()), 2)
            .withOutput(ItemStack(Eln2Ingredients.RUTHENIUM_IRIDIUM_CHLORIDE.get()))
            .save(pWriter, resource("gas_treating/ruthenium_iridium_chloride"))

        gasTreating(1100.0, 1250.0, 20.0)
            .withInput(FluidStack(Eln2ForgeFluids.CHLORINE.get(), 2000))
            .withInput(Ingredient.of(Eln2Ingredients.RUTILE_DUST.get()), 1)
            .withAdditive(Ingredient.of(Eln2Ingredients.COKE.get()), 2)
            .withOutput(FluidStack(Eln2ForgeFluids.TITANIUM_TETRACHLORIDE.get(), 20))
            .withOutput(FluidStack(Eln2ForgeFluids.CARBON_MONOXIDE.get(), 2000))
            .save(pWriter, resource("gas_treating/titanium_tetrachloride"))

        gasTreating(1000.0, 1150.0, 30.0)
            .withInput(FluidStack(Eln2ForgeFluids.TITANIUM_TETRACHLORIDE.get(), 20))
            .withInput(FluidStack(Eln2ForgeFluids.ARGON.get(), 100))
            .withInput(Ingredient.of(Eln2Ingredients.SODIUM_INGOT.get()), 4)
            .withOutput(ItemStack(Eln2Ingredients.CRUDE_TITANIUM_SPONGE.get()))
            .save(pWriter, resource("gas_treating/crude_titanium_sponge"))

        gasTreating(920.0, 1050.0, 20.0)
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 1000))
            .withInput(Ingredient.of(Eln2Ingredients.IRON_PHOSPHATE.get()), 2)
            .withAdditive(Ingredient.of(Eln2Ingredients.LITHIUM_CARBONATE.get()))
            .withOutput(ItemStack(Eln2Ingredients.LITHIUM_IRON_PHOSPHATE.get(), 2))
            .save(pWriter, resource("gas_treating/lithium_iron_phosphate"))

        ReactingRecipe.Builder(Eln2Processing.CRYSTAL_PULLING_RECIPE)
            .withConditions(conditions(1687.0, 1737.0, 0.0, 120.0))
            .withInput(Ingredient.of(Eln2Ingredients.POLYSILICON.get()), 8)
            .withAdditive(Ingredient.of(Eln2Ingredients.PHOSPHORUS_DUST.get()))
            .withOutput(ItemStack(Eln2Ingredients.SILICON_BOULE.get()))
            .unlockedBy("has_polysilicon", has(Eln2Ingredients.POLYSILICON.get()))
            .save(pWriter, resource("crystal_pulling/silicon_boule"))

        reacting(420.0, 560.0, 90.0, 6.0)
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 1000))
            .withInput(FluidStack(Eln2ForgeFluids.CHLORINE.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 2000))
            .save(pWriter, resource("reacting/hydrogen_chloride"))

        reacting(550.0, 650.0, 40.0, 8.0)
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 3000))
            .withInput(Ingredient.of(Eln2Ingredients.SILICON.get()), 1)
            .withOutput(FluidStack(Eln2ForgeFluids.CRUDE_TRICHLOROSILANE.get(), 10))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 1000))
            .save(pWriter, resource("reacting/crude_trichlorosilane"))

        reacting(750.0, 870.0, 2.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.SILICON_TETRACHLORIDE.get(), 30))
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 2000))
            .withInput(Ingredient.of(Eln2Ingredients.SILICON.get()), 1)
            .withOutput(FluidStack(Eln2ForgeFluids.CRUDE_TRICHLOROSILANE.get(), 40))
            .save(pWriter, resource("reacting/crude_trichlorosilane_from_silicon_tetrachloride"))

        reacting(330.0, 380.0, 1.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.SODIUM_HYDROXIDE_SOLUTION.get(), 20))
            .withInput(Ingredient.of(Eln2Ingredients.ROUGH_SILICON_WAFER.get()), 4)
            .withOutput(ItemStack(Eln2Ingredients.SILICON_WAFER.get(), 4))
            .save(pWriter, resource("reacting/silicon_wafer"))

        reacting(340.0, 380.0, 1.0, 20.0)
            .withInput(FluidStack(Eln2ForgeFluids.SODIUM_HYDROXIDE_SOLUTION.get(), 40))
            .withInput(Ingredient.of(Eln2Ingredients.SILICON_WAFER.get()), 4)
            .withOutput(ItemStack(Eln2Ingredients.TEXTURED_WAFER.get(), 4))
            .save(pWriter, resource("reacting/textured_wafer"))

        reacting(330.0, 380.0, 1.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get(), 50))
            .withInput(Ingredient.of(Eln2Ingredients.BORAX_DUST.get()), 2)
            .withOutput(ItemStack(Eln2Ingredients.BORIC_ACID.get(), 4))
            .save(pWriter, resource("reacting/boric_acid"))

        reacting(280.0, 330.0, 0.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.HYDROFLUORIC_ACID.get(), 5))
            .withInput(Ingredient.of(Eln2Ingredients.PATTERNED_WAFER.get()), 4)
            .withOutput(ItemStack(Eln2Ingredients.ETCHED_WAFER.get(), 4))
            .save(pWriter, resource("reacting/etched_wafer"))

        reacting(330.0, 380.0, 10.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get(), 80))
            .withInput(Ingredient.of(Eln2Ingredients.NICKEL_RESIDUE.get()), 4)
            .withOutput(FluidStack(Eln2ForgeFluids.COBALT_SULFATE_SOLUTION.get(), 80))
            .withOutput(ItemStack(Eln2Ingredients.PRECIOUS_METAL_CONCENTRATE.get()))
            .save(pWriter, resource("reacting/cobalt_sulfate_solution"))

        reacting(330.0, 380.0, 5.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.COBALT_SULFATE_SOLUTION.get(), 40))
            .withInput(FluidStack(Eln2ForgeFluids.SODIUM_HYDROXIDE_SOLUTION.get(), 20))
            .withOutput(ItemStack(Eln2Ingredients.COBALT_HYDROXIDE.get(), 2))
            .save(pWriter, resource("reacting/cobalt_hydroxide"))

        reacting(360.0, 400.0, 10.0, 15.0)
            .withInput(FluidStack(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get(), 40))
            .withInput(Ingredient.of(Eln2Ingredients.ROASTED_SPODUMENE.get()), 4)
            .withOutput(FluidStack(Eln2ForgeFluids.LITHIUM_SULFATE_SOLUTION.get(), 40))
            .save(pWriter, resource("reacting/lithium_sulfate_solution"))

        reacting(340.0, 390.0, 2.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.LITHIUM_SULFATE_SOLUTION.get(), 40))
            .withInput(Ingredient.of(Eln2Ingredients.SODIUM_CARBONATE_DUST.get()), 2)
            .withOutput(ItemStack(Eln2Ingredients.LITHIUM_CARBONATE.get(), 2))
            .save(pWriter, resource("reacting/lithium_carbonate"))

        reacting(450.0, 600.0, 60.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.OXYGEN.get(), 2000))
            .withInput(Ingredient.of(Eln2Ingredients.IRON_DUST.get()), 1)
            .withAdditive(Ingredient.of(Eln2Ingredients.PHOSPHORUS_DUST.get()))
            .withOutput(ItemStack(Eln2Ingredients.IRON_PHOSPHATE.get()))
            .save(pWriter, resource("reacting/iron_phosphate"))

        reacting(280.0, 320.0, 20.0, 15.0)
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN_FLUORIDE.get(), 3000))
            .withInput(FluidStack(Eln2ForgeFluids.METHANOL.get(), 80))
            .withInput(Ingredient.of(Eln2Ingredients.LITHIUM_CARBONATE.get()), 1)
            .withAdditive(Ingredient.of(Eln2Ingredients.PHOSPHORUS_DUST.get()))
            .withOutput(FluidStack(Eln2ForgeFluids.LITHIUM_ELECTROLYTE.get(), 100))
            .save(pWriter, resource("reacting/lithium_electrolyte"))

        reacting(275.0, 320.0, 5.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.NITRIC_ACID.get(), 40))
            .withInput(FluidStack(Eln2ForgeFluids.CONCENTRATED_SULFURIC_ACID.get(), 20))
            .withInput(Ingredient.of(Items.PAPER), 4)
            .withOutput(FluidStack(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get(), 40))
            .withOutput(ItemStack(Eln2Firearms.SMOKELESS_POWDER.get(), 4))
            .save(pWriter, resource("reacting/smokeless_powder"))

        reacting(275.0, 320.0, 5.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.NITRIC_ACID.get(), 40))
            .withInput(FluidStack(Eln2ForgeFluids.CONCENTRATED_SULFURIC_ACID.get(), 20))
            .withInput(Ingredient.of(Eln2Agriculture.FLAX_FIBER.get()), 4)
            .withOutput(FluidStack(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get(), 40))
            .withOutput(ItemStack(Eln2Firearms.SMOKELESS_POWDER.get(), 6))
            .save(pWriter, resource("reacting/smokeless_powder_from_flax"))

        reacting(325.0, 350.0, 0.0, 4.0)
            .withInput(FluidStack(Eln2ForgeFluids.PLANT_OIL.get(), 100))
            .withInput(FluidStack(Eln2ForgeFluids.METHANOL.get(), 20))
            .withCatalyst(Ingredient.of(Eln2Ingredients.QUICKLIME.get()))
            .withOutput(FluidStack(Eln2ForgeFluids.BIODIESEL.get(), 100))
            .withOutput(FluidStack(Eln2ForgeFluids.GLYCERINE.get(), 15))
            .save(pWriter, resource("reacting/biodiesel"))

        reacting(480.0, 530.0, 0.0, 6.0)
            .withInput(FluidStack(Eln2ForgeFluids.PLANT_OIL.get(), 100))
            .withInput(FluidStack(Eln2ForgeFluids.STEAM.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.FATTY_ACIDS.get(), 90))
            .withOutput(FluidStack(Eln2ForgeFluids.GLYCERINE.get(), 15))
            .save(pWriter, resource("reacting/fat_splitting"))

        reacting(275.0, 305.0, 2.0, 4.0)
            .withInput(FluidStack(Eln2ForgeFluids.NITRIC_ACID.get(), 20))
            .withInput(FluidStack(Eln2ForgeFluids.CONCENTRATED_SULFURIC_ACID.get(), 20))
            .withOutput(FluidStack(Eln2ForgeFluids.NITRATING_ACID.get(), 40))
            .save(pWriter, resource("reacting/nitrating_acid"))

        reacting(275.0, 300.0, 5.0, 6.0)
            .withInput(FluidStack(Eln2ForgeFluids.GLYCERINE.get(), 15))
            .withInput(FluidStack(Eln2ForgeFluids.NITRATING_ACID.get(), 40))
            .withOutput(FluidStack(Eln2ForgeFluids.NITROGLYCERINE.get(), 25))
            .withOutput(FluidStack(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get(), 25))
            .save(pWriter, resource("reacting/nitroglycerine"))

        reacting(275.0, 330.0, 2.0, 4.0)
            .withInput(FluidStack(Eln2ForgeFluids.NITRIC_ACID.get(), 10))
            .withInput(FluidStack(Eln2ForgeFluids.HYDROCHLORIC_ACID.get(), 30))
            .withOutput(FluidStack(Eln2ForgeFluids.AQUA_REGIA.get(), 40))
            .save(pWriter, resource("reacting/aqua_regia"))

        reacting(330.0, 380.0, 5.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.AQUA_REGIA.get(), 20))
            .withInput(Ingredient.of(Items.CHARCOAL), 1)
            .withAdditive(Ingredient.of(Tags.Items.INGOTS_GOLD))
            .withOutput(ItemStack(Eln2Ingredients.GOLD_CATALYST.get()))
            .save(pWriter, resource("reacting/gold_catalyst"))

        reacting(330.0, 370.0, 5.0, 15.0)
            .withInput(FluidStack(Eln2ForgeFluids.CHLOROPLATINIC_ACID.get(), 20))
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 1000))
            .withInput(Ingredient.of(Items.CHARCOAL), 2)
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROCHLORIC_ACID.get(), 20))
            .withOutput(ItemStack(Eln2Ingredients.PLATINUM_CATALYST.get(), 2))
            .save(pWriter, resource("reacting/platinum_catalyst"))

        reacting(330.0, 370.0, 5.0, 15.0)
            .withInput(FluidStack(Eln2ForgeFluids.CHLOROPLATINIC_ACID.get(), 20))
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 1500))
            .withInput(Ingredient.of(Items.CHARCOAL), 2)
            .withAdditive(Ingredient.of(Eln2Ingredients.RUTHENIUM_IRIDIUM_CHLORIDE.get()))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROCHLORIC_ACID.get(), 20))
            .withOutput(ItemStack(Eln2Ingredients.PLATINUM_RUTHENIUM_CATALYST.get(), 2))
            .save(pWriter, resource("reacting/platinum_ruthenium_catalyst"))

        reacting(275.0, 360.0, 15.0, 5.0)
            .withInput(FluidStack(Fluids.WATER, 20))
            .withInput(Ingredient.of(Eln2Ingredients.CALCIUM_CARBIDE.get()), 2)
            .withOutput(FluidStack(Eln2ForgeFluids.ACETYLENE.get(), 1000))
            .save(pWriter, resource("reacting/acetylene"))

        reacting(340.0, 390.0, 10.0, 15.0)
            .withInput(FluidStack(Eln2ForgeFluids.AQUA_REGIA.get(), 40))
            .withInput(Ingredient.of(Eln2Ingredients.PRECIOUS_METAL_CONCENTRATE.get()), 1)
            .withOutput(FluidStack(Eln2ForgeFluids.CHLOROPLATINIC_ACID.get(), 20))
            .withOutput(ItemStack(Eln2Ingredients.RUTHENIUM_IRIDIUM_RESIDUE.get()))
            .save(pWriter, resource("reacting/chloroplatinic_acid"))

        reacting(280.0, 340.0, 5.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.CHLOROPLATINIC_ACID.get(), 20))
            .withInput(FluidStack(Eln2ForgeFluids.AMMONIA.get(), 500))
            .withOutput(ItemStack(Eln2Ingredients.AMMONIUM_CHLOROPLATINATE.get()))
            .save(pWriter, resource("reacting/ammonium_chloroplatinate"))

        reacting(400.0, 470.0, 2.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.SODIUM_HYDROXIDE_SOLUTION.get(), 10))
            .withInput(Ingredient.of(Eln2Ingredients.BAUXITE_DUST.get()), 4)
            .withOutput(ItemStack(Eln2Ingredients.ALUMINIUM_HYDROXIDE.get(), 4))
            .save(pWriter, resource("reacting/aluminium_hydroxide"))

        reacting(330.0, 380.0, 20.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.HYDROFLUORIC_ACID.get(), 60))
            .withInput(FluidStack(Eln2ForgeFluids.SODIUM_HYDROXIDE_SOLUTION.get(), 30))
            .withInput(Ingredient.of(Eln2Ingredients.ALUMINIUM_HYDROXIDE.get()), 1)
            .withOutput(ItemStack(Eln2Ingredients.CRYOLITE.get(), 2))
            .save(pWriter, resource("reacting/cryolite"))

        reacting(280.0, 350.0, 5.0, 12.0)
            .withInput(FluidStack(Eln2ForgeFluids.HYDROCHLORIC_ACID.get(), 10))
            .withInput(FluidStack(Fluids.WATER, 40))
            .withInput(Ingredient.of(Eln2Ingredients.CRUDE_TITANIUM_SPONGE.get()), 4)
            .withOutput(FluidStack(Eln2ForgeFluids.BRINE.get(), 50))
            .withOutput(ItemStack(Eln2Ingredients.TITANIUM_SPONGE.get(), 4))
            .save(pWriter, resource("reacting/titanium_sponge"))

        reacting(310.0, 360.0, 40.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.TETRAFLUOROETHYLENE.get(), 1000))
            .withInput(FluidStack(Fluids.WATER, 10))
            .withOutput(ItemStack(Eln2Ingredients.PTFE_POWDER.get(), 4))
            .save(pWriter, resource("reacting/ptfe_powder"))

        reacting(330.0, 390.0, 10.0, 15.0)
            .withInput(FluidStack(Eln2ForgeFluids.SULFUR_TRIOXIDE.get(), 500))
            .withInput(Ingredient.of(Eln2Ingredients.PTFE_SHEET.get()), 2)
            .withOutput(ItemStack(Eln2Ingredients.ION_EXCHANGE_MEMBRANE.get(), 2))
            .save(pWriter, resource("reacting/ion_exchange_membrane"))

        fun uncontrolled(type: RecipeType<ReactingRecipe>, duration: Double, machine: BlockItem) =
            ReactingRecipe.Builder(type)
                .withConditions(ReactionConditions.atAnyTemperature(Quantity(duration, SECOND)))
                .unlockedBy("has_machine", has(machine))

        fun absorbing(duration: Double) = uncontrolled(
            Eln2Chemistry.ABSORBING_RECIPE, duration, Eln2Chemistry.ABSORPTION_COLUMN_BLOCK_ITEM.get()
        )

        absorbing(1.0)
            .withInput(FluidStack(Eln2ForgeFluids.NITROGEN_DIOXIDE.get(), 1000))
            .withInput(FluidStack(Fluids.WATER, 10))
            .withOutput(FluidStack(Eln2ForgeFluids.NITRIC_ACID.get(), 20))
            .save(pWriter, resource("absorbing/nitric_acid"))

        absorbing(1.0)
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 1000))
            .withInput(FluidStack(Fluids.WATER, 20))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROCHLORIC_ACID.get(), 30))
            .save(pWriter, resource("absorbing/hydrochloric_acid"))

        absorbing(1.0)
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN_FLUORIDE.get(), 1000))
            .withInput(FluidStack(Fluids.WATER, 20))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROFLUORIC_ACID.get(), 30))
            .save(pWriter, resource("absorbing/hydrofluoric_acid"))

        absorbing(1.0)
            .withInput(FluidStack(Eln2ForgeFluids.SULFUR_TRIOXIDE.get(), 1000))
            .withInput(FluidStack(Fluids.WATER, 5))
            .withOutput(FluidStack(Eln2ForgeFluids.CONCENTRATED_SULFURIC_ACID.get(), 13))
            .save(pWriter, resource("absorbing/concentrated_sulfuric_acid"))

        uncontrolled(
            Eln2Chemistry.GAS_BURNING_RECIPE, 1.0, Eln2Chemistry.HYDROGEN_CHLORIDE_OVEN_BLOCK_ITEM.get()
        )
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 1000))
            .withInput(FluidStack(Eln2ForgeFluids.CHLORINE.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 2000))
            .save(pWriter, resource("gas_burning/hydrogen_chloride"))

        reacting(280.0, 370.0, 4.0, 4.0)
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 1000))
            .withInput(FluidStack(Fluids.WATER, 20))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROCHLORIC_ACID.get(), 30))
            .save(pWriter, resource("reacting/hydrochloric_acid"))

        reacting(280.0, 370.0, 40.0, 4.0)
            .withInput(FluidStack(Eln2ForgeFluids.CONCENTRATED_SULFURIC_ACID.get(), 100))
            .withInput(FluidStack(Fluids.WATER, 100))
            .withOutput(FluidStack(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get(), 200))
            .save(pWriter, resource("reacting/dilute_sulfuric_acid"))

        reacting(380.0, 480.0, -20.0, 10.0)
            .withInput(FluidStack(Eln2ForgeFluids.CONCENTRATED_SULFURIC_ACID.get(), 50))
            .withInput(Ingredient.of(Eln2Ingredients.POTASSIUM_NITRATE_DUST.get()), 1)
            .withOutput(FluidStack(Eln2ForgeFluids.NITRIC_ACID.get(), 200))
            .save(pWriter, resource("reacting/nitric_acid_from_saltpeter"))

        fun calcining(minTemperature: Double, maxTemperature: Double, duration: Double) =
            ReactingRecipe.Builder(Eln2Chemistry.CALCINING_RECIPE)
                .withConditions(conditions(minTemperature, maxTemperature, 0.0, duration))
                .unlockedBy("has_rotary_kiln", has(Eln2Chemistry.ROTARY_KILN_BLOCK_ITEM.get()))

        calcining(1050.0, 1250.0, 60.0)
            .withInput(Ingredient.of(Eln2Ingredients.MAGNETITE_DUST.get()), 8)
            .withAdditive(Ingredient.of(Eln2Ingredients.SODIUM_CARBONATE_DUST.get()))
            .withOutput(ItemStack(Eln2Ingredients.VANADIUM_PENTOXIDE.get()))
            .save(pWriter, resource("calcining/vanadium_pentoxide"))

        calcining(1100.0, 1300.0, 40.0)
            .withInput(Ingredient.of(Eln2Ingredients.CHROMITE_DUST.get()), 4)
            .withAdditive(Ingredient.of(Eln2Ingredients.SODIUM_CARBONATE_DUST.get()))
            .withOutput(ItemStack(Eln2Ingredients.SODIUM_CHROMATE.get(), 4))
            .save(pWriter, resource("calcining/sodium_chromate"))

        calcining(900.0, 1100.0, 30.0)
            .withInput(Ingredient.of(Eln2Ingredients.SODIUM_CHROMATE.get()), 4)
            .withAdditive(Ingredient.of(Eln2Ingredients.SULFUR_DUST.get()))
            .withOutput(ItemStack(Eln2Ingredients.CHROMIUM_OXIDE.get(), 2))
            .save(pWriter, resource("calcining/chromium_oxide"))

        calcining(450.0, 600.0, 15.0)
            .withInput(FluidStack(Eln2ForgeFluids.CONCENTRATED_SULFURIC_ACID.get(), 26))
            .withInput(Ingredient.of(Eln2Ingredients.FLUORITE_DUST.get()), 2)
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN_FLUORIDE.get(), 4000))
            .withOutput(ItemStack(Eln2Ingredients.GYPSUM.get(), 2))
            .save(pWriter, resource("calcining/hydrogen_fluoride"))

        calcining(1000.0, 1200.0, 20.0)
            .withInput(Ingredient.of(Eln2Ingredients.PENTLANDITE_DUST.get()), 4)
            .withOutput(FluidStack(Eln2ForgeFluids.SULFUR_DIOXIDE.get(), 1000))
            .withOutput(ItemStack(Eln2Ingredients.CRUDE_NICKEL_OXIDE.get(), 4))
            .save(pWriter, resource("calcining/crude_nickel_oxide"))

        calcining(1150.0, 1350.0, 20.0)
            .withInput(Ingredient.of(Eln2Ingredients.ALUMINIUM_HYDROXIDE.get()), 4)
            .withOutput(ItemStack(Eln2Ingredients.ALUMINA.get(), 4))
            .save(pWriter, resource("calcining/alumina"))

        calcining(1200.0, 1350.0, 30.0)
            .withInput(Ingredient.of(Eln2Ingredients.SPODUMENE_DUST.get()), 4)
            .withOutput(ItemStack(Eln2Ingredients.ROASTED_SPODUMENE.get(), 4))
            .save(pWriter, resource("calcining/roasted_spodumene"))

        calcining(1050.0, 1200.0, 30.0)
            .withInput(Ingredient.of(Eln2Ingredients.COBALT_HYDROXIDE.get()), 2)
            .withAdditive(Ingredient.of(Eln2Ingredients.LITHIUM_CARBONATE.get()))
            .withOutput(ItemStack(Eln2Ingredients.LITHIUM_COBALT_OXIDE.get(), 2))
            .save(pWriter, resource("calcining/lithium_cobalt_oxide"))

        calcining(1100.0, 1300.0, 20.0)
            .withInput(Ingredient.of(Items.CALCITE, Items.DRIPSTONE_BLOCK), 4)
            .withOutput(ItemStack(Eln2Ingredients.QUICKLIME.get(), 4))
            .save(pWriter, resource("calcining/quicklime"))

        fun moltenElectrolysis() = MoltenElectrolysisRecipe.Builder(Eln2Metallurgy.MOLTEN_ELECTROLYSIS_RECIPE)
            .unlockedBy("has_molten_salt_pot", has(Eln2Metallurgy.MOLTEN_SALT_POT_BLOCK_ITEM.get()))

        moltenElectrolysis()
            .withSalt(Ingredient.of(Eln2Ingredients.CRYOLITE.get()), 4, Quantity(1233.0, KELVIN))
            .withFeed(Ingredient.of(Eln2Ingredients.ALUMINA.get()), 2)
            .withAnode(Ingredient.of(Eln2Ingredients.CARBON_ANODE.get()), 8)
            .withCharge(Quantity(25000.0, COULOMB))
            .withOutput(ItemStack(Eln2Ingredients.ALUMINIUM_INGOT.get()))
            .save(pWriter, resource("molten_electrolysis/aluminium"))

        moltenElectrolysis()
            .withSalt(Ingredient.of(Eln2Ingredients.ROCK_SALT_DUST.get()), 4, Quantity(1074.0, KELVIN))
            .withFeed(Ingredient.of(Eln2Ingredients.ROCK_SALT_DUST.get()), 1)
            .withAnode(Ingredient.of(Eln2Processing.GRAPHITE_ELECTRODE.get()))
            .withCharge(Quantity(10000.0, COULOMB))
            .withOutput(ItemStack(Eln2Ingredients.SODIUM_INGOT.get()))
            .withOutput(FluidStack(Eln2ForgeFluids.CHLORINE.get(), 500))
            .save(pWriter, resource("molten_electrolysis/sodium"))

        fun absorbingHeat(minTemperature: Double, maxTemperature: Double, energy: Double, duration: Double) =
            ReactionConditions(
                Quantity(minTemperature, KELVIN),
                Quantity(maxTemperature, KELVIN),
                Quantity(-energy, MEGA * JOULE),
                Quantity(duration, SECOND)
            )

        fun achesonProcess(minTemperature: Double, maxTemperature: Double, energy: Double, duration: Double) =
            ReactingRecipe.Builder(Eln2Chemistry.ACHESON_PROCESS_RECIPE)
                .withConditions(absorbingHeat(minTemperature, maxTemperature, energy, duration))
                .unlockedBy("has_acheson_furnace", has(Eln2Chemistry.ACHESON_FURNACE_BLOCK_ITEM.get()))

        achesonProcess(2200.0, 2500.0, 11.0, 200.0)
            .withInput(Ingredient.of(Items.SAND, Items.QUARTZ), 16)
            .withAdditive(Ingredient.of(Eln2Ingredients.COKE.get()), 12)
            .withOutput(ItemStack(Eln2Ingredients.SILICON_CARBIDE.get(), 16))
            .save(pWriter, resource("acheson_process/silicon_carbide"))

        achesonProcess(2450.0, 2700.0, 7.5, 150.0)
            .withInput(Ingredient.of(Eln2Ingredients.BORON_OXIDE.get()), 8)
            .withAdditive(Ingredient.of(Eln2Ingredients.COKE.get()), 7)
            .withOutput(ItemStack(Eln2Ingredients.BORON_CARBIDE.get(), 4))
            .save(pWriter, resource("acheson_process/boron_carbide"))

        achesonProcess(2900.0, 3100.0, 6.0, 130.0)
            .withInput(Ingredient.of(Eln2Ingredients.CARBON_PUTTY.get()), 16)
            .withOutput(ItemStack(Eln2Ingredients.SYNTHETIC_GRAPHITE.get(), 16))
            .save(pWriter, resource("acheson_process/synthetic_graphite"))

        fun hotPressing(powder: Item, count: Int, plate: Item, minTemperature: Double, maxTemperature: Double) =
            ReactingRecipe.Builder(Eln2Chemistry.HOT_PRESSING_RECIPE)
                .withConditions(absorbingHeat(minTemperature, maxTemperature, 1.0, 60.0))
                .withInput(Ingredient.of(powder), count)
                .withCatalyst(Ingredient.of(Eln2Ingredients.GRAPHITE_MOLD.get()))
                .withOutput(ItemStack(plate))
                .unlockedBy("has_hot_press", has(Eln2Chemistry.HOT_PRESS_BLOCK_ITEM.get()))
                .save(pWriter, resource("hot_pressing/${plate.itemID.path}"))

        fun cellMembrane(catalyst: Item, membrane: Item) = ReactingRecipe.Builder(Eln2Chemistry.HOT_PRESSING_RECIPE)
            .withConditions(absorbingHeat(395.0, 430.0, 1.0, 20.0))
            .withInput(Ingredient.of(Eln2Ingredients.ION_EXCHANGE_MEMBRANE.get()), 1)
            .withAdditive(Ingredient.of(catalyst))
            .withOutput(ItemStack(membrane))
            .unlockedBy("has_catalyst", has(catalyst))
            .save(pWriter, resource("hot_pressing/${membrane.itemID.path}"))

        cellMembrane(Eln2Ingredients.PLATINUM_CATALYST.get(), Eln2Ingredients.HYDROGEN_CELL_MEMBRANE.get())
        cellMembrane(Eln2Ingredients.PLATINUM_RUTHENIUM_CATALYST.get(), Eln2Ingredients.METHANOL_CELL_MEMBRANE.get())

        hotPressing(Eln2Ingredients.BORON_CARBIDE.get(), 2, Eln2Ingredients.BORON_CARBIDE_PLATE.get(), 2250.0, 2450.0)
        hotPressing(Eln2Ingredients.ALUMINA.get(), 3, Eln2Ingredients.ALUMINA_PLATE.get(), 1850.0, 2050.0)
        hotPressing(Eln2Ingredients.CARBIDE_BLEND.get(), 2, Eln2Ingredients.CEMENTED_CARBIDE.get(), 1650.0, 1800.0)

        ReactingRecipe.Builder(Eln2Metallurgy.VACUUM_ARC_REMELTING_RECIPE)
            .withConditions(absorbingHeat(1950.0, 2250.0, 4.0, 80.0))
            .withInput(Ingredient.of(Eln2Ingredients.TITANIUM_SPONGE.get()), 4)
            .withOutput(ItemStack(Eln2Ingredients.TITANIUM_INGOT.get(), 4))
            .unlockedBy("has_vacuum_arc_furnace", has(Eln2Metallurgy.VACUUM_ARC_FURNACE_BLOCK_ITEM.get()))
            .save(pWriter, resource("vacuum_arc_remelting/titanium_ingot"))

        ReactingRecipe.Builder(Eln2Metallurgy.VACUUM_ARC_REMELTING_RECIPE)
            .withConditions(absorbingHeat(1680.0, 1900.0, 4.0, 80.0))
            .withInput(Ingredient.of(Eln2Ingredients.CRUDE_SUPERALLOY_INGOT.get()), 4)
            .withOutput(ItemStack(Eln2Ingredients.SUPERALLOY_INGOT.get(), 4))
            .unlockedBy("has_vacuum_arc_furnace", has(Eln2Metallurgy.VACUUM_ARC_FURNACE_BLOCK_ITEM.get()))
            .save(pWriter, resource("vacuum_arc_remelting/superalloy_ingot"))

        ReactingRecipe.Builder(Eln2Metallurgy.VACUUM_ARC_REMELTING_RECIPE)
            .withConditions(absorbingHeat(1680.0, 1900.0, 4.0, 60.0))
            .withInput(Ingredient.of(Eln2Ingredients.SUPERALLOY_INGOT.get()), 4)
            .withOutput(ItemStack(Eln2Ingredients.SUPERALLOY_BLADE.get(), 8))
            .unlockedBy("has_superalloy_ingot", has(Eln2Ingredients.SUPERALLOY_INGOT.get()))
            .save(pWriter, resource("vacuum_arc_remelting/superalloy_blade"))

        hotPressing(
            Eln2Ingredients.SILICON_CARBIDE.get(), 4, Eln2Ingredients.SILICON_CARBIDE_PLATE.get(), 2100.0, 2300.0
        )

        SimpleCookingRecipeBuilder.smelting(
            Ingredient.of(Eln2Ingredients.BORIC_ACID.get()),
            RecipeCategory.MISC,
            Eln2Ingredients.BORON_OXIDE.get(),
            0.1f,
            200
        ).apply {
            unlockedBy("has_boric_acid", has(Eln2Ingredients.BORIC_ACID.get()))
            save(pWriter, resource("smelting/boron_oxide"))
        }

        fun vacuumCoating(minTemperature: Double, maxTemperature: Double, energy: Double, duration: Double) =
            ReactingRecipe.Builder(Eln2ThinFilms.VACUUM_COATING_RECIPE)
                .withConditions(absorbingHeat(minTemperature, maxTemperature, energy, duration))
                .unlockedBy("has_coating_chamber", has(Eln2ThinFilms.COATING_CHAMBER_BLOCK_ITEM.get()))

        listOf(
            Eln2Ingredients.DOPED_WAFER.get() to Eln2Ingredients.MOSFET_WAFER.get(),
            Eln2Ingredients.COATED_WAFER.get() to Eln2Ingredients.COATED_PHOTOVOLTAIC_CELL.get()
        ).forEach { (wafer, product) ->
            vacuumCoating(1350.0, 1550.0, 0.2, 30.0)
                .withInput(Ingredient.of(wafer), 4)
                .withAdditive(Ingredient.of(Eln2ConventionTags.INGOT_ALUMINIUM))
                .withOutput(ItemStack(product, 4))
                .save(pWriter, resource("vacuum_coating/${product.itemID.path}"))
        }

        vacuumCoating(450.0, 700.0, 0.5, 40.0)
            .withInput(FluidStack(Eln2ForgeFluids.ARGON.get(), 200))
            .withInput(Ingredient.of(Eln2Ingredients.PASSIVATED_WAFER.get()), 4)
            .withAdditive(Ingredient.of(Eln2ConventionTags.INGOT_TITANIUM))
            .withOutput(ItemStack(Eln2Ingredients.PASSIVATED_PHOTOVOLTAIC_CELL.get(), 4))
            .save(pWriter, resource("vacuum_coating/passivated_photovoltaic_cell"))

        vacuumCoating(650.0, 850.0, 0.8, 60.0)
            .withInput(FluidStack(Eln2ForgeFluids.ARGON.get(), 200))
            .withInput(FluidStack(Eln2ForgeFluids.NITROGEN.get(), 1000))
            .withInput(Ingredient.of(Eln2Processing.CEMENTED_CARBIDE_CUTTING_TOOL.get()), 1)
            .withAdditive(Ingredient.of(Eln2ConventionTags.INGOT_TITANIUM))
            .withOutput(ItemStack(Eln2Processing.COATED_CUTTING_TOOL.get()))
            .save(pWriter, resource("vacuum_coating/coated_cutting_tool"))

        fun catalysis(minTemperature: Double, maxTemperature: Double, duration: Double, catalyst: Item) =
            ReactingRecipe.Builder(Eln2Chemistry.CATALYSIS_RECIPE)
                .withConditions(conditions(minTemperature, maxTemperature, 0.0, duration))
                .withCatalyst(Ingredient.of(catalyst))
                .unlockedBy("has_catalytic_reactor", has(Eln2Chemistry.CATALYTIC_REACTOR_BLOCK_ITEM.get()))

        catalysis(690.0, 760.0, 2.0, Eln2Ingredients.VANADIUM_PENTOXIDE.get())
            .withInput(FluidStack(Eln2ForgeFluids.SULFUR_DIOXIDE.get(), 1000))
            .withInput(FluidStack(Eln2ForgeFluids.OXYGEN.get(), 500))
            .withOutput(FluidStack(Eln2ForgeFluids.SULFUR_TRIOXIDE.get(), 1000))
            .save(pWriter, resource("catalysis/sulfur_trioxide"))

        catalysis(690.0, 770.0, 4.0, Eln2Ingredients.IRON_CATALYST.get())
            .withInput(FluidStack(Eln2ForgeFluids.NITROGEN.get(), 500))
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 1500))
            .withOutput(FluidStack(Eln2ForgeFluids.AMMONIA.get(), 1000))
            .save(pWriter, resource("catalysis/ammonia"))

        catalysis(600.0, 700.0, 2.0, Eln2Ingredients.IRON_CATALYST.get())
            .withInput(FluidStack(Eln2ForgeFluids.CARBON_MONOXIDE.get(), 1000))
            .withInput(FluidStack(Eln2ForgeFluids.STEAM.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 1000))
            .save(pWriter, resource("catalysis/hydrogen"))

        catalysis(1050.0, 1200.0, 2.0, Eln2Ingredients.PLATINUM_GAUZE.get())
            .withInput(FluidStack(Eln2ForgeFluids.AMMONIA.get(), 1000))
            .withInput(FluidStack(Eln2ForgeFluids.OXYGEN.get(), 1750))
            .withOutput(FluidStack(Eln2ForgeFluids.NITROGEN_DIOXIDE.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.STEAM.get(), 1500))
            .save(pWriter, resource("catalysis/nitrogen_dioxide"))

        catalysis(620.0, 700.0, 6.0, Items.CHARCOAL)
            .withInput(FluidStack(Eln2ForgeFluids.METHANE.get(), 1000))
            .withInput(FluidStack(Eln2ForgeFluids.CHLORINE.get(), 3000))
            .withOutput(FluidStack(Eln2ForgeFluids.CHLOROFORM.get(), 10))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 3000))
            .save(pWriter, resource("catalysis/chloroform"))

        catalysis(520.0, 600.0, 4.0, Eln2Ingredients.CHROMIUM_OXIDE.get())
            .withInput(FluidStack(Eln2ForgeFluids.CHLOROFORM.get(), 10))
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN_FLUORIDE.get(), 2000))
            .withOutput(FluidStack(Eln2ForgeFluids.CHLORODIFLUOROMETHANE.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 2000))
            .save(pWriter, resource("catalysis/chlorodifluoromethane"))

        catalysis(680.0, 750.0, 4.0, Eln2Ingredients.COPPER_DUST.get())
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 2000))
            .withInput(FluidStack(Eln2ForgeFluids.OXYGEN.get(), 500))
            .withOutput(FluidStack(Eln2ForgeFluids.CHLORINE.get(), 1000))
            .withOutput(FluidStack(Fluids.WATER, 10))
            .save(pWriter, resource("catalysis/chlorine"))

        catalysis(330.0, 400.0, 4.0, Eln2Ingredients.ALUMINA.get())
            .withInput(FluidStack(Eln2ForgeFluids.TRICHLOROSILANE_GAS.get(), 2000))
            .withOutput(FluidStack(Eln2ForgeFluids.SILANE.get(), 500))
            .withOutput(FluidStack(Eln2ForgeFluids.SILICON_TETRACHLORIDE.get(), 15))
            .save(pWriter, resource("catalysis/silane"))

        catalysis(750.0, 830.0, 6.0, Eln2Ingredients.PLATINUM_GAUZE.get())
            .withInput(FluidStack(Eln2ForgeFluids.NAPHTHA.get(), 50))
            .withOutput(FluidStack(Eln2ForgeFluids.BENZENE.get(), 40))
            .withOutput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 3000))
            .save(pWriter, resource("catalysis/benzene"))

        catalysis(850.0, 920.0, 8.0, Items.CHARCOAL)
            .withInput(FluidStack(Eln2ForgeFluids.ACETYLENE.get(), 3000))
            .withOutput(FluidStack(Eln2ForgeFluids.BENZENE.get(), 10))
            .save(pWriter, resource("catalysis/benzene_from_acetylene"))

        catalysis(420.0, 480.0, 4.0, Eln2Ingredients.GOLD_CATALYST.get())
            .withInput(FluidStack(Eln2ForgeFluids.ACETYLENE.get(), 1000))
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.VINYL_CHLORIDE.get(), 1000))
            .save(pWriter, resource("catalysis/vinyl_chloride"))

        catalysis(450.0, 510.0, 4.0, Eln2Ingredients.NICKEL_CATALYST.get())
            .withInput(FluidStack(Eln2ForgeFluids.BENZENE.get(), 10))
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 3000))
            .withOutput(FluidStack(Eln2ForgeFluids.CYCLOHEXANE.get(), 10))
            .save(pWriter, resource("catalysis/cyclohexane"))

        catalysis(470.0, 530.0, 4.0, Eln2Ingredients.ALUMINA.get())
            .withInput(FluidStack(Eln2ForgeFluids.BENZENE.get(), 10))
            .withInput(FluidStack(Eln2ForgeFluids.PROPYLENE.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.CUMENE.get(), 10))
            .save(pWriter, resource("catalysis/cumene"))

        catalysis(560.0, 640.0, 4.0, Eln2Ingredients.ALUMINA.get())
            .withInput(FluidStack(Eln2ForgeFluids.METHANOL.get(), 10))
            .withInput(FluidStack(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.CHLOROMETHANE.get(), 1000))
            .withOutput(FluidStack(Eln2ForgeFluids.STEAM.get(), 1000))
            .save(pWriter, resource("catalysis/chloromethane"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.STIRRED_REACTOR_BLOCK.item.get())
            .pattern("BSH")
            .pattern("PTP")
            .pattern("LIL")
            .define('B', Eln2Ingredients.BALL_BEARING.get())
            .define('S', Eln2Ingredients.STEEL_SHAFT.get())
            .define('H', Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get())
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('T', Eln2ForgeFluids.IRON_TANK.blockAndItem.item.get())
            .define('L', taggedIngredient(Eln2Ingredients.LEAD_PLATE.get()))
            .define('I', Eln2Ingredients.IMPELLER.get())
            .unlockedBy("has_impeller", has(Eln2Ingredients.IMPELLER.get()))
            .save(pWriter, resource("crafting/stirred_reactor"))
    }

    private fun buildWeldingRecipes(pWriter: Consumer<FinishedRecipe?>) {
        fun welding(output: Item, count: Int, seconds: Int, vararg inputs: Pair<Item, Int>) {
            val builder = AlloyingRecipe.Builder(Eln2Processing.WELDING_RECIPE)

            inputs.forEach { (item, itemCount) ->
                builder.withInput(Eln2WeightedItemIngredient(taggedIngredient(item)), itemCount)
            }

            builder
                .withOutput(ItemStack(output, count))
                .withDuration(seconds * 20)
                .unlockedBy("has_welding_rod", has(Eln2Processing.WELDING_ROD.get()))
                .save(pWriter, resource("welding/${output.itemID.path}"))
        }

        val steelPlate = Eln2Ingredients.STEEL_PLATE.get()
        val steelTube = Eln2Ingredients.STEEL_TUBE.get()

        welding(Eln2Ingredients.STEEL_FRAME.get(), 2, 30, steelTube to 8, steelPlate to 4)
        welding(Eln2Ingredients.PRESSURE_VESSEL.get(), 1, 30, steelPlate to 6, steelTube to 1)

        welding(
            Eln2Kinetic.ALTERNATOR_PART.item.get(), 1, 20,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.STATOR_WINDING.get() to 1,
            Eln2Ingredients.ROTOR_COIL_ASSEMBLY.get() to 1,
            Eln2Ingredients.BALL_BEARING.get() to 2,
            Eln2BasicComponents.DIODE_PART.item.get() to 4,
            Eln2Signal.RELAY_PART.item.get() to 1
        )

        welding(
            Eln2Kinetic.INDUSTRIAL_DC_MOTOR_PART.item.get(), 1, 20,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.STATOR_WINDING.get() to 1,
            Eln2Ingredients.COPPER_ROTOR.get() to 1,
            Eln2Ingredients.BALL_BEARING.get() to 2,
            Eln2Ingredients.CARBON_BRUSH.get() to 2
        )

        welding(
            Eln2Batteries.INDUSTRIAL_BATTERY_BLOCK.item.get(), 1, 40,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.LEAD_ACID_BATTERY_CELL.get() to 12,
            Eln2Ingredients.LEAD_PLATE.get() to 8,
            Eln2Ingredients.COPPER_PLATE.get() to 2,
            Eln2ForgeFluids.DILUTE_SULFURIC_ACID.bucket.get() to 1
        )

        welding(
            Eln2Batteries.BATTERY_CONTROLLER_BLOCK.item.get(), 1, 40,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.POWER_MODULE.get() to 3,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.INDUCTOR.get() to 4,
            Eln2Ingredients.COPPER_PLATE.get() to 2
        )

        welding(
            Eln2Petroleum.GAS_WELLHEAD_BLOCK_ITEM.get(), 1, 40,
            steelTube to 4,
            steelPlate to 4,
            Eln2ForgeFluids.FLUID_PIPE_EXTRACTION_VALVE.get() to 2,
            Eln2Ingredients.PRESSURE_VESSEL.get() to 1,
            Eln2Ingredients.STEEL_GEAR.get() to 1
        )

        welding(
            Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_BLOCK.item.get(), 1, 40,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.PRESSURE_VESSEL.get() to 1,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get() to 2,
            Eln2ForgeFluids.FLUID_PIPE_INSERTION_VALVE.get() to 2
        )

        welding(
            Eln2Processing.CRYSTAL_PULLER_BLOCK_ITEM.get(), 1, 60,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.PRESSURE_VESSEL.get() to 1,
            Eln2Processing.GRAPHITE_ELECTRODE.get() to 2,
            Eln2Ingredients.SERVO_ACTUATOR.get() to 1,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.BALL_BEARING.get() to 2,
            Eln2Ingredients.COPPER_COIL.get() to 4
        )

        welding(
            Eln2Kinetic.VARIABLE_SPEED_MOTOR_PART.item.get(), 1, 40,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.STATOR_WINDING.get() to 1,
            Eln2Ingredients.ROTOR_COIL_ASSEMBLY.get() to 1,
            Eln2Ingredients.POWER_MODULE.get() to 1,
            Eln2Ingredients.BALL_BEARING.get() to 2,
            Eln2Ingredients.CONTROL_UNIT.get() to 1
        )

        welding(
            Eln2Tools.RAILGUN.get(), 1, 60,
            Eln2Ingredients.GUN_RECEIVER.get() to 1,
            Eln2Ingredients.RAILGUN_RAIL.get() to 2,
            Eln2Ingredients.PULSE_CAPACITOR.get() to 4,
            Eln2Ingredients.POWER_MODULE.get() to 2,
            Eln2Ingredients.RUBBER.get() to 2,
            Eln2InventoryPower.LEAD_ACID_POWER_CELL.get() to 1
        )

        welding(
            Eln2Ingredients.EXOSKELETON_FRAME.get(), 1, 40,
            steelTube to 6,
            Eln2Ingredients.BALL_BEARING.get() to 4,
            Items.LEATHER to 2
        )

        welding(
            Eln2Tools.EXOSKELETON.get(), 1, 60,
            Eln2Ingredients.EXOSKELETON_FRAME.get() to 1,
            Eln2Ingredients.SERVO_ACTUATOR.get() to 4,
            Eln2Ingredients.SOLID_STATE_CIRCUIT.get() to 2,
            Eln2Ingredients.POWER_MODULE.get() to 1,
            Eln2InventoryPower.LEAD_ACID_POWER_CELL.get() to 1
        )

        welding(
            Eln2PowerDevices.TRANSPORTER_BLOCK_ITEM.get(), 1, 90,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.POWER_MODULE.get() to 4,
            Eln2Ingredients.PULSE_CAPACITOR.get() to 4,
            Eln2Ingredients.SOLID_STATE_CIRCUIT.get() to 4,
            Eln2Ingredients.HIGH_VOLTAGE_COIL.get() to 2,
            Items.ENDER_EYE to 4,
            Items.DIAMOND to 2
        )

        welding(
            Eln2Processing.STEAM_CRACKER_BLOCK_ITEM.get(), 1, 50,
            steelTube to 4,
            Eln2Ingredients.PRESSURE_VESSEL.get() to 2,
            Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get() to 2,
            Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get() to 2,
            Eln2Ingredients.STEEL_FRAME.get() to 1
        )

        welding(
            Eln2Petroleum.PUMPJACK_BLOCK_ITEM.get(), 1, 50,
            Eln2Ingredients.STEEL_FRAME.get() to 2,
            steelTube to 4,
            steelPlate to 4,
            Eln2Ingredients.BALL_BEARING.get() to 2,
            Eln2Ingredients.CRANKSHAFT.get() to 1,
            Eln2Kinetic.IRON_GEARBOX_4.partInfo.item.get() to 1
        )

        welding(
            Eln2Ingredients.ENGINE_BLOCK.get(), 1, 40,
            Eln2Ingredients.STEEL_INGOT.get() to 8,
            Eln2Ingredients.ENGINE_CYLINDER.get() to 4
        )

        welding(
            Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get(), 1, 60,
            Eln2Ingredients.ENGINE_BLOCK.get() to 1,
            Eln2Ingredients.CRANKSHAFT.get() to 1,
            Eln2Ingredients.FUEL_INJECTOR.get() to 4,
            Eln2Ingredients.BALL_BEARING.get() to 2,
            Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get() to 1,
            Eln2Kinetic.IRON_FLYWHEEL_PART.item.get() to 1,
            Eln2ForgeFluids.LUBRICATING_OIL.bucket.get() to 1
        )

        welding(
            Eln2Ingredients.VEHICLE_CHASSIS.get(), 1, 40,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            steelTube to 8,
            steelPlate to 4,
            Eln2Ingredients.BALL_BEARING.get() to 4
        )

        welding(
            Eln2Ingredients.ARMOR_PLATE.get(), 2, 20,
            steelPlate to 6,
            Eln2Ingredients.RUBBER.get() to 2
        )

        welding(
            Eln2Vehicles.BUGGY_ITEM.get(), 1, 60,
            Eln2Ingredients.VEHICLE_CHASSIS.get() to 1,
            Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get() to 1,
            Eln2Kinetic.IRON_GEARBOX_2.partInfo.item.get() to 1,
            Eln2Ingredients.TIRE.get() to 4,
            Items.LEATHER to 2,
            Eln2InventoryPower.LEAD_ACID_POWER_CELL.get() to 1
        )

        welding(
            Eln2Vehicles.ARMORED_CAR_ITEM.get(), 1, 90,
            Eln2Ingredients.VEHICLE_CHASSIS.get() to 1,
            Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get() to 1,
            Eln2Kinetic.IRON_GEARBOX_4.partInfo.item.get() to 1,
            Eln2Ingredients.TIRE.get() to 6,
            Eln2Ingredients.ARMOR_PLATE.get() to 8,
            Items.TINTED_GLASS to 2,
            Items.LEATHER to 2,
            Eln2InventoryPower.LEAD_ACID_POWER_CELL.get() to 1
        )

        welding(
            Eln2Vehicles.HELICOPTER_ITEM.get(), 1, 120,
            Eln2Ingredients.VEHICLE_CHASSIS.get() to 1,
            Eln2Petroleum.GAS_TURBINE_BLOCK_ITEM.get() to 1,
            Eln2Kinetic.IRON_GEARBOX_4.partInfo.item.get() to 1,
            Eln2Ingredients.ALUMINIUM_PLATE.get() to 24,
            Eln2Ingredients.TITANIUM_PLATE.get() to 8,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Items.GLASS to 4,
            Eln2InventoryPower.LEAD_ACID_POWER_CELL.get() to 1
        )

        welding(
            Eln2PowerDevices.HIGH_POWER_CONVERTER_BLOCK_ITEM.get(), 1, 40,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.TUBE_INVERTER.get() to 1,
            Eln2Ingredients.LAMINATED_CORE.get() to 2,
            Eln2Ingredients.COPPER_PLATE.get() to 4,
            Eln2Grid.POWER_GRID_INTERFACE_PART.item.get() to 4
        )

        welding(
            Eln2PowerDevices.GRID_CONVERTER_BLOCK_ITEM.get(), 1, 90,
            Eln2Ingredients.STEEL_FRAME.get() to 2,
            Eln2Ingredients.TUBE_INVERTER.get() to 3,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.LAMINATED_CORE.get() to 6,
            Eln2Ingredients.COPPER_COIL.get() to 12,
            Eln2Grid.POWER_GRID_INTERFACE_PART.item.get() to 4,
            steelPlate to 8,
            Items.BRICK to 16
        )

        welding(
            Eln2PowerDevices.GRID_SWITCH_BLOCK_ITEM.get(), 1, 40,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Kinetic.BASIC_DC_MOTOR_PART.item.get() to 1,
            Eln2Ingredients.PRIMITIVE_CIRCUIT.get() to 1,
            Eln2Ingredients.COPPER_PLATE.get() to 4,
            Eln2Grid.POWER_GRID_INTERFACE_PART.item.get() to 2,
            Items.BRICK to 12
        )

        welding(
            Eln2ForgeFluids.LARGE_TANK_BLOCK_ITEM.get(), 1, 60,
            steelPlate to 24,
            Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get() to 5,
            Items.SMOOTH_STONE to 9
        )

        welding(
            Eln2ForgeFluids.STEEL_PRESSURE_TANK_BLOCK_ITEM.get(), 1, 30,
            steelPlate to 10,
            Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get() to 2
        )

        welding(
            Eln2ForgeFluids.ALUMINIUM_PRESSURE_TANK_BLOCK_ITEM.get(), 1, 30,
            Eln2Ingredients.ALUMINIUM_PLATE.get() to 10,
            Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get() to 2
        )

        welding(
            Eln2ForgeFluids.STEEL_GAS_CYLINDER_BLOCK.item.get(), 1, 10,
            steelPlate to 3,
            Eln2Ingredients.BRONZE_PLATE.get() to 1
        )

        welding(
            Eln2ForgeFluids.ALUMINIUM_GAS_CYLINDER_BLOCK.item.get(), 1, 10,
            Eln2Ingredients.ALUMINIUM_PLATE.get() to 3,
            Eln2Ingredients.BRONZE_PLATE.get() to 1
        )

        welding(
            Eln2ForgeFluids.LARGE_PRESSURE_TANK_BLOCK_ITEM.get(), 1, 60,
            steelPlate to 40,
            Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get() to 4,
            Items.SMOOTH_STONE to 4
        )

        welding(
            Eln2ForgeFluids.LARGE_LINED_PRESSURE_TANK_BLOCK_ITEM.get(), 1, 60,
            Eln2ForgeFluids.LARGE_PRESSURE_TANK_BLOCK_ITEM.get() to 1,
            Eln2Ingredients.ALUMINIUM_PLATE.get() to 24
        )

        welding(
            Eln2Hydrogen.PRESSURE_ELECTROLYZER_BLOCK.item.get(), 1, 40,
            Eln2Ingredients.ION_EXCHANGE_MEMBRANE.get() to 6,
            Eln2Processing.METAL_OXIDE_ELECTRODE.get() to 2,
            Eln2Ingredients.TITANIUM_PLATE.get() to 6,
            steelPlate to 8,
            Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get() to 3
        )

        fun fuelCell(output: Item, membrane: Item) = welding(
            output, 1, 30,
            membrane to 8,
            Eln2Ingredients.GRAPHITE_FLOW_PLATE.get() to 9,
            steelPlate to 2,
            Eln2Ingredients.COPPER_PLATE.get() to 2,
            Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get() to 2
        )

        fuelCell(Eln2Hydrogen.HYDROGEN_FUEL_CELL_BLOCK.item.get(), Eln2Ingredients.HYDROGEN_CELL_MEMBRANE.get())
        fuelCell(Eln2Hydrogen.METHANOL_FUEL_CELL_BLOCK.item.get(), Eln2Ingredients.METHANOL_CELL_MEMBRANE.get())

        welding(
            Eln2Processing.ARC_FURNACE_BLOCK_ITEM.get(), 1, 60,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.TUBE_INVERTER.get() to 1,
            Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get() to 2,
            Eln2Processing.GRAPHITE_ELECTRODE.get() to 3,
            Eln2Ingredients.LAMINATED_CORE.get() to 2,
            Eln2Ingredients.COPPER_COIL.get() to 4
        )

        welding(
            Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_BLOCK_ITEM.get(), 1, 50,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.TUBE_INVERTER.get() to 1,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.BLOWER.get() to 1,
            Eln2Ingredients.COPPER_ROD.get() to 4,
            Items.GLASS to 8
        )

        welding(
            Eln2Chemistry.BIRKELAND_EYDE_BLOCK_ITEM.get(), 1, 90,
            Eln2Ingredients.STEEL_FRAME.get() to 3,
            Eln2Ingredients.TUBE_INVERTER.get() to 4,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.LAMINATED_CORE.get() to 4,
            Eln2Ingredients.COPPER_COIL.get() to 16,
            Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get() to 4,
            Eln2Ingredients.BLOWER.get() to 2,
            Items.QUARTZ_BLOCK to 4
        )

        welding(
            Eln2Chemistry.AIR_SEPARATOR_BLOCK_ITEM.get(), 1, 60,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.TUBE_INVERTER.get() to 1,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.BRUSHED_DC_MOTOR.get() to 2,
            Eln2Ingredients.ENGINE_CYLINDER.get() to 2,
            Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get() to 4,
            Eln2Ingredients.PRESSURE_VESSEL.get() to 2,
            Eln2Ingredients.BUBBLE_CAP.get() to 4
        )

        welding(
            Eln2Chemistry.CATALYTIC_REACTOR_BLOCK_ITEM.get(), 1, 60,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.TUBE_INVERTER.get() to 1,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.PRESSURE_VESSEL.get() to 2,
            Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get() to 2,
            Eln2Ingredients.ENGINE_CYLINDER.get() to 1,
            Eln2Ingredients.COPPER_COIL.get() to 4,
            Items.QUARTZ_BLOCK to 1
        )

        welding(
            Eln2Chemistry.ACHESON_FURNACE_BLOCK_ITEM.get(), 1, 60,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.TUBE_INVERTER.get() to 2,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.COPPER_COIL.get() to 3,
            Eln2Ingredients.COPPER_PLATE.get() to 8,
            Eln2Processing.GRAPHITE_ELECTRODE.get() to 8,
            Items.BRICKS to 24
        )

        welding(
            Eln2Chemistry.HOT_PRESS_BLOCK_ITEM.get(), 1, 60,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.TUBE_INVERTER.get() to 1,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.STEEL_SHAFT.get() to 4,
            Eln2Ingredients.ENGINE_CYLINDER.get() to 2,
            Eln2Kinetic.CENTRIFUGAL_PUMP_BLOCK.item.get() to 1,
            Eln2Ingredients.COPPER_COIL.get() to 4,
            steelPlate to 6
        )

        welding(
            Eln2ThinFilms.COATING_CHAMBER_BLOCK_ITEM.get(), 1, 60,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.TUBE_INVERTER.get() to 1,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Kinetic.CENTRIFUGAL_PUMP_BLOCK.item.get() to 1,
            Eln2Ingredients.TUNGSTEN_FILAMENT.get() to 4,
            Eln2Ingredients.CRUDE_MAGNET.get() to 2,
            steelPlate to 4,
            Items.GLASS to 4
        )

        welding(
            Eln2Metallurgy.MOLTEN_SALT_POT_BLOCK_ITEM.get(), 1, 60,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.SYNTHETIC_GRAPHITE.get() to 8,
            Eln2Ingredients.SILICON_CARBIDE.get() to 4,
            Eln2Ingredients.COPPER_PLATE.get() to 4,
            steelPlate to 6,
            Items.BRICKS to 8
        )

        welding(
            Eln2Metallurgy.VACUUM_ARC_FURNACE_BLOCK_ITEM.get(), 1, 60,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.TUBE_INVERTER.get() to 2,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.PRESSURE_VESSEL.get() to 2,
            Eln2Kinetic.CENTRIFUGAL_PUMP_BLOCK.item.get() to 1,
            Eln2Ingredients.COPPER_PLATE.get() to 8,
            Eln2Ingredients.STEEL_SHAFT.get() to 2,
            Items.QUARTZ_BLOCK to 1
        )

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Chemistry.ABSORPTION_COLUMN_BLOCK_ITEM.get())
            .pattern("TPT")
            .pattern("TBT")
            .pattern("LIL")
            .define('T', Items.TERRACOTTA)
            .define('P', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .define('B', Items.BRICKS)
            .define('L', taggedIngredient(Eln2Ingredients.LEAD_PLATE.get()))
            .define('I', Eln2ForgeFluids.IRON_TANK.blockAndItem.item.get())
            .unlockedBy("has_nitrogen_dioxide", has(Eln2ForgeFluids.NITROGEN_DIOXIDE.bucket.get()))
            .unlockedBy("has_iron_tank", has(Eln2ForgeFluids.IRON_TANK.blockAndItem.item.get()))
            .save(pWriter, resource("crafting/absorption_column"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Chemistry.HYDROGEN_CHLORIDE_OVEN_BLOCK_ITEM.get())
            .pattern("SPS")
            .pattern("QCQ")
            .pattern("SHS")
            .define('S', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('P', Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get())
            .define('Q', Items.QUARTZ_BLOCK)
            .define('C', Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get())
            .define('H', Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get())
            .unlockedBy("has_combustion_chamber", has(Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get()))
            .save(pWriter, resource("crafting/hydrogen_chloride_oven"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Chemistry.ROTARY_KILN_BLOCK_ITEM.get())
            .pattern("PGP")
            .pattern("BSB")
            .pattern("RCR")
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('G', Eln2Ingredients.STEEL_GEAR.get())
            .define('B', Eln2Ingredients.BALL_BEARING.get())
            .define('S', Eln2Ingredients.STEEL_SHAFT.get())
            .define('R', Items.BRICKS)
            .define('C', Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get())
            .unlockedBy("has_ball_bearing", has(Eln2Ingredients.BALL_BEARING.get()))
            .save(pWriter, resource("crafting/rotary_kiln"))

        welding(
            Eln2Processing.MINING_RIG_BLOCK_ITEM.get(), 1, 60,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.DRILL_HEAD.get() to 1,
            Eln2Ingredients.BRUSHED_DC_MOTOR.get() to 2,
            Items.HOPPER to 1,
            Eln2Petroleum.WELL_CASING.item.get() to 4
        )

        welding(
            Eln2Processing.ASSEMBLER_BLOCK_ITEM.get(), 1, 50,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.SERVO_ACTUATOR.get() to 2,
            Items.CRAFTING_TABLE to 1,
            Eln2Kinetic.CONVEYOR_BELT_BLOCK.item.get() to 2
        )

        welding(
            Eln2Processing.FERTILIZER_PLANT_BLOCK_ITEM.get(), 1, 50,
            Eln2Ingredients.PRESSURE_VESSEL.get() to 2,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.CONTROL_UNIT.get() to 1,
            Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get() to 1,
            Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get() to 4,
            Eln2ForgeFluids.IRON_TANK.blockAndItem.item.get() to 1
        )

        welding(
            Eln2Processing.DIAMOND_PRESS_BLOCK_ITEM.get(), 1, 60,
            Eln2Ingredients.PRESSURE_VESSEL.get() to 1,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.TUNGSTEN_CARBIDE.get() to 2,
            Eln2Kinetic.CENTRIFUGAL_PUMP_BLOCK.item.get() to 1,
            Eln2Ingredients.COPPER_COIL.get() to 4,
            Eln2Ingredients.CONTROL_UNIT.get() to 1
        )

        welding(
            Eln2SteamTurbine.PRESSURE_BOILER_BLOCK_ITEM.get(), 1, 60,
            Eln2Ingredients.PRESSURE_VESSEL.get() to 3,
            steelTube to 8,
            steelPlate to 6,
            Items.BRICKS to 16,
            Eln2ForgeFluids.FLUID_PIPE_INSERTION_VALVE.get() to 1
        )

        welding(
            Eln2SteamTurbine.STEAM_TURBINE_BLOCK_ITEM.get(), 1, 90,
            Eln2Ingredients.BEARING_ASSEMBLY.get() to 2,
            Eln2Ingredients.TURBINE_CASING.get() to 2,
            Eln2Ingredients.TURBINE_ROTOR.get() to 1,
            Eln2Ingredients.STEAM_INJECTOR.get() to 1,
            Eln2Ingredients.CONDENSER_UNIT.get() to 2,
            Eln2Ingredients.TURBINE_CONTROLLER.get() to 1
        )

        welding(
            Eln2Petroleum.GAS_TURBINE_BLOCK_ITEM.get(), 1, 90,
            Eln2Ingredients.STEEL_FRAME.get() to 1,
            Eln2Ingredients.COMPRESSOR_ROTOR.get() to 1,
            Eln2Ingredients.GAS_TURBINE_WHEEL.get() to 1,
            Eln2Ingredients.SUPERALLOY_INGOT.get() to 4,
            Eln2Ingredients.BEARING_ASSEMBLY.get() to 2,
            Eln2Ingredients.FUEL_INJECTOR.get() to 4,
            Eln2Ingredients.PIPE_HEAT_EXCHANGE_ASSEMBLY.get() to 1,
            Eln2Ingredients.CONTROL_UNIT.get() to 1
        )

        welding(
            Eln2Petroleum.FLARE_STACK_BLOCK_ITEM.get(), 1, 30,
            steelTube to 6,
            Items.IRON_BARS to 2,
            Eln2ForgeFluids.FLUID_PIPE_INSERTION_VALVE.get() to 1,
            Items.FLINT_AND_STEEL to 1
        )

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.LAMINATED_CORE.get(), 4)
            .pattern("PPP")
            .pattern("PVP")
            .pattern("PPP")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('V', Eln2ForgeFluids.INSULATING_VARNISH.requireBottle().bottleItem.get())
            .unlockedBy("has_iron_plate", has(Eln2Ingredients.IRON_PLATE.get()))
            .save(pWriter, resource("crafting/laminated_core"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.STATOR_WINDING.get())
            .pattern("LWL")
            .pattern("W W")
            .pattern("LWL")
            .define('L', Eln2Ingredients.LAMINATED_CORE.get())
            .define('W', Eln2Ingredients.ENAMELED_COPPER_WIRE.get())
            .unlockedBy("has_laminated_core", has(Eln2Ingredients.LAMINATED_CORE.get()))
            .save(pWriter, resource("crafting/stator_winding"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.WELDING_ROD.get(), 8)
            .pattern(" W ")
            .pattern("WCW")
            .pattern("RW ")
            .define('W', Eln2Ingredients.STEEL_WIRE.get())
            .define('C', Ingredient.of(Items.CALCITE, Items.DRIPSTONE_BLOCK))
            .define('R', Eln2Ingredients.RAW_RESIN.get())
            .unlockedBy("has_steel_wire", has(Eln2Ingredients.STEEL_WIRE.get()))
            .save(pWriter, resource("crafting/welding_rod"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.WELDING_HEAD.get())
            .pattern("PU")
            .pattern("KK")
            .pattern("RL")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('U', Eln2Ingredients.RUBBER.get())
            .define('K', Eln2Ingredients.COPPER_COIL.get())
            .define('R', Eln2Ingredients.COPPER_ROD.get())
            .define('L', Eln2Ingredients.LAMINATED_CORE.get())
            .unlockedBy("has_laminated_core", has(Eln2Ingredients.LAMINATED_CORE.get()))
            .save(pWriter, resource("crafting/welding_head"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.HEAVY_ASSEMBLY_STATION_BLOCK_ITEM.get())
            .pattern("PHP")
            .pattern("PTP")
            .pattern("FWF")
            .define('P', taggedIngredient(steelPlate))
            .define('H', Eln2Ingredients.WELDING_HEAD.get())
            .define('T', Items.SMITHING_TABLE)
            .define('F', Eln2Ingredients.MACHINE_FRAME.get())
            .define('W', Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get())
            .unlockedBy("has_welding_head", has(Eln2Ingredients.WELDING_HEAD.get()))
            .save(pWriter, resource("crafting/heavy_assembly_station"))
    }

    private fun buildSteelPartRecipes(pWriter: Consumer<FinishedRecipe?>) {
        fun extruding(die: Item, output: Item, count: Int, duration: Double) {
            CatalyzedSimpleProcessingRecipeBuilder(Eln2Processing.EXTRUDING_RECIPE)
                .withInput(Eln2Ingredients.HOT_STEEL_INGOT.get())
                .withCatalyst(die)
                .withOutput(output, count)
                .withDuration(duration)
                .unlockedBy("has_hot_steel_ingot", has(Eln2Ingredients.HOT_STEEL_INGOT.get()))
                .save(pWriter, resource("extruding/${output.itemID.path}"))
        }

        fun turning(input: Item, output: Item, count: Int, duration: Double) {
            CatalyzedSimpleProcessingRecipeBuilder(Eln2Processing.TURNING_RECIPE)
                .withInput(taggedIngredient(input))
                .withCatalyst(Ingredient.of(Eln2ConventionTags.CUTTING_TOOLS))
                .withOutput(output, count)
                .withDuration(duration)
                .unlockedBy("has_item_to_turn", has(input))
                .save(pWriter, resource("turning/${output.itemID.path}"))
        }

        turning(Eln2Ingredients.PTFE_BILLET.get(), Eln2Ingredients.PTFE_SHEET.get(), 2, 10.0)

        extruding(Eln2Processing.EXTRUDER_SHAFT_DIE.get(), Eln2Ingredients.STEEL_SHAFT.get(), 1, 20.0)
        extruding(Eln2Processing.EXTRUDER_TUBE_DIE.get(), Eln2Ingredients.STEEL_TUBE.get(), 2, 20.0)

        turning(Eln2Ingredients.STEEL_INGOT.get(), Eln2Ingredients.STEEL_GEAR.get(), 2, 20.0)
        turning(Eln2Ingredients.STEEL_PLATE.get(), Eln2Ingredients.STEEL_BLADE.get(), 2, 12.0)
        turning(Eln2Ingredients.STEEL_SHAFT.get(), Eln2Ingredients.CRANKSHAFT.get(), 1, 30.0)
        turning(Eln2Ingredients.STEEL_TUBE.get(), Eln2Ingredients.BEARING_RACE.get(), 2, 12.0)
        turning(Items.IRON_INGOT, Eln2Ingredients.ENGINE_CYLINDER.get(), 1, 25.0)
        turning(Eln2Ingredients.BRONZE_INGOT.get(), Eln2Ingredients.IMPELLER.get(), 1, 20.0)
        turning(Items.GLASS, Eln2Ingredients.LENS.get(), 2, 15.0)
        turning(Items.COPPER_INGOT, Eln2Ingredients.HEAT_SINK.get(), 1, 15.0)
        turning(Eln2Ingredients.SYNTHETIC_GRAPHITE.get(), Eln2Processing.GRAPHITE_ELECTRODE.get(), 2, 15.0)

        CatalyzedSimpleProcessingRecipeBuilder(Eln2Processing.TURNING_RECIPE)
            .withInput(Ingredient.of(Eln2ConventionTags.INGOT_ALUMINIUM))
            .withCatalyst(Ingredient.of(Eln2ConventionTags.CUTTING_TOOLS))
            .withOutput(Eln2Ingredients.HEAT_SINK.get(), 2)
            .withDuration(8.0)
            .unlockedBy("has_aluminium_ingot", has(Eln2Ingredients.ALUMINIUM_INGOT.get()))
            .save(pWriter, resource("turning/heat_sink_from_aluminium"))

        AlloyingRecipe.Builder(Eln2Processing.CRUCIBLE_RECIPE)
            .withInput(Eln2WeightedItemIngredient(Ingredient.of(Eln2ConventionTags.INGOT_IRON)), 4)
            .withInput(Eln2WeightedItemIngredient(Ingredient.of(Eln2Ingredients.COKE.get())), 2)
            .withOutput(ItemStack(Eln2Ingredients.STEEL_INGOT.get(), 2))
            .withDuration(1200)
            .unlockedBy("has_crucible_furnace", has(Eln2Processing.CRUCIBLE_FURNACE_BLOCK.item.get()))
            .save(pWriter, resource("crucible/steel_ingot"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.BLOWER.get())
            .pattern("PLP")
            .pattern("SGL")
            .pattern(" P ")
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('L', Items.LEATHER)
            .define('S', Eln2Ingredients.IRON_SHAFT.get())
            .define('G', Eln2Ingredients.IRON_GEAR.get())
            .unlockedBy("has_iron_gear", has(Eln2Ingredients.IRON_GEAR.get()))
            .save(pWriter, resource("crafting/blower"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.CRUCIBLE_FURNACE_BLOCK.item.get())
            .pattern("R R")
            .pattern("CBC")
            .pattern("R R")
            .define('R', Items.BRICKS)
            .define('C', Eln2Ingredients.INSULATED_COMBUSTION_CHAMBER.get())
            .define('B', Eln2Ingredients.BLOWER.get())
            .unlockedBy("has_blower", has(Eln2Ingredients.BLOWER.get()))
            .save(pWriter, resource("crafting/crucible_furnace"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Processing.LATHE_HULL.hullItem.get())
            .pattern("MSB")
            .pattern("P P")
            .define('M', Eln2Ingredients.MACHINE_FRAME.get())
            .define('S', Eln2Ingredients.STEEL_SHAFT.get())
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('B', Ingredient.of(Eln2ConventionTags.GLUE))
            .unlockedBy("has_steel_shaft", has(Eln2Ingredients.STEEL_SHAFT.get()))
            .save(pWriter, resource("crafting/lathe_hull"))

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, Eln2Processing.STEEL_CUTTING_TOOL.get())
            .pattern("I")
            .pattern("S")
            .define('I', taggedIngredient(Eln2Ingredients.STEEL_INGOT.get()))
            .define('S', Tags.Items.RODS_WOODEN)
            .unlockedBy("has_steel_ingot", has(Eln2Ingredients.STEEL_INGOT.get()))
            .save(pWriter, resource("crafting/steel_cutting_tool"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.BALL_BEARING.get(), 2)
            .pattern("NRN")
            .pattern(" L ")
            .pattern("NRN")
            .define('N', Items.IRON_NUGGET)
            .define('R', Eln2Ingredients.BEARING_RACE.get())
            .define('L', Eln2Ingredients.CREOSOTE_BRUSH.get())
            .unlockedBy("has_bearing_race", has(Eln2Ingredients.BEARING_RACE.get()))
            .save(pWriter, resource("crafting/ball_bearing"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.BALL_BEARING.get(), 4)
            .pattern("NRN")
            .pattern(" L ")
            .pattern("NRN")
            .define('N', Items.IRON_NUGGET)
            .define('R', Eln2Ingredients.BEARING_RACE.get())
            .define('L', Eln2ForgeFluids.LUBRICATING_OIL.requireBottle().bottleItem.get())
            .unlockedBy("has_bearing_race", has(Eln2Ingredients.BEARING_RACE.get()))
            .save(pWriter, resource("crafting/ball_bearing_with_lubricating_oil"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Processing.EXTRUDER_TUBE_DIE.get())
            .requires(Eln2Processing.EXTRUDER_ROD_DIE.get())
            .requires(Items.IRON_NUGGET, 2)
            .unlockedBy("has_extruder_rod_die", has(Eln2Processing.EXTRUDER_ROD_DIE.get()))
            .save(pWriter, resource("crafting/extruder_tube_die"))
    }

    private fun buildSiliconRecipes(pWriter: Consumer<FinishedRecipe?>) {
        fun sawing(input: Item, output: Item, tool: Item, count: Int, duration: Double) {
            CatalyzedSimpleProcessingRecipeBuilder(Eln2Processing.TURNING_RECIPE)
                .withInput(taggedIngredient(input))
                .withCatalyst(Ingredient.of(tool))
                .withOutput(output, count)
                .withDuration(duration)
                .unlockedBy("has_${tool.itemID.path}", has(tool))
                .save(pWriter, resource("turning/${output.itemID.path}"))
        }

        val saw = Eln2Ingredients.DIAMOND_SAW_BLADE.get()

        sawing(Eln2Ingredients.SILICON_BOULE.get(), Eln2Ingredients.ROUGH_SILICON_WAFER.get(), saw, 8, 40.0)
        sawing(Eln2Ingredients.JUNCTION_WAFER.get(), Eln2Ingredients.DIODE_DIE.get(), saw, 8, 15.0)
        sawing(Eln2Ingredients.MOSFET_WAFER.get(), Eln2Ingredients.MOSFET_DIE.get(), saw, 8, 15.0)
        sawing(Eln2Ingredients.SYNTHETIC_GRAPHITE.get(), Eln2Ingredients.GRAPHITE_FLOW_PLATE.get(), saw, 4, 30.0)
        sawing(
            Eln2Ingredients.STEEL_SHAFT.get(), Eln2Ingredients.GUN_BARREL.get(),
            Eln2Ingredients.DRILL_BIT.get(), 1, 40.0
        )
        sawing(
            Eln2Ingredients.BRONZE_INGOT.get(), Eln2Firearms.CARTRIDGE_CASE.get(),
            Eln2Ingredients.DRILL_BIT.get(), 8, 10.0
        )
        sawing(
            Eln2Ingredients.SYNTHETIC_GRAPHITE.get(), Eln2Ingredients.GRAPHITE_MOLD.get(),
            Eln2Ingredients.DRILL_BIT.get(), 1, 20.0
        )

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.DIAMOND_SAW_BLADE.get())
            .pattern(" D ")
            .pattern("DBD")
            .pattern(" D ")
            .define('D', Items.DIAMOND)
            .define('B', Eln2Ingredients.STEEL_BLADE.get())
            .unlockedBy("has_steel_blade", has(Eln2Ingredients.STEEL_BLADE.get()))
            .save(pWriter, resource("crafting/diamond_saw_blade"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.SILICON_DIODE.get(), 4)
            .pattern("DBD")
            .pattern("DPD")
            .pattern(" S ")
            .define('D', Eln2Ingredients.DIODE_DIE.get())
            .define('B', Eln2Ingredients.BAKELITE.get())
            .define('P', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('S', Eln2Ingredients.SOLDER.get())
            .unlockedBy("has_diode_die", has(Eln2Ingredients.DIODE_DIE.get()))
            .save(pWriter, resource("crafting/silicon_diode"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.PHOTOVOLTAIC_CELL.get())
            .pattern(" G ")
            .pattern("WJW")
            .pattern(" S ")
            .define('G', Items.GLASS_PANE)
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('J', Eln2Ingredients.JUNCTION_WAFER.get())
            .define('S', Eln2Ingredients.SOLDER.get())
            .unlockedBy("has_junction_wafer", has(Eln2Ingredients.JUNCTION_WAFER.get()))
            .save(pWriter, resource("crafting/photovoltaic_cell"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Ingredients.LASER_DIODE.get(), 4)
            .requires(Eln2Ingredients.JUNCTION_WAFER.get())
            .requires(Items.AMETHYST_SHARD)
            .requires(Items.GOLD_NUGGET)
            .unlockedBy("has_junction_wafer", has(Eln2Ingredients.JUNCTION_WAFER.get()))
            .save(pWriter, resource("crafting/laser_diode"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Ingredients.PHOTORESIST.get())
            .requires(Eln2Ingredients.PHENOLIC_RESIN.get())
            .requires(Eln2ForgeFluids.NAPHTHA.requireBottle().bottleItem.get())
            .unlockedBy("has_phenolic_resin", has(Eln2Ingredients.PHENOLIC_RESIN.get()))
            .save(pWriter, resource("crafting/photoresist"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Ingredients.PHOTOMASK.get())
            .requires(Items.GLASS_PANE)
            .requires(Items.INK_SAC)
            .requires(Items.GOLD_NUGGET)
            .unlockedBy("has_silicon_wafer", has(Eln2Ingredients.SILICON_WAFER.get()))
            .save(pWriter, resource("crafting/photomask"))

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Eln2Ingredients.PATTERNED_WAFER.get())
            .requires(Eln2Ingredients.OXIDIZED_WAFER.get())
            .requires(Eln2Ingredients.PHOTORESIST.get())
            .requires(Eln2Ingredients.PHOTOMASK.get())
            .unlockedBy("has_oxidized_wafer", has(Eln2Ingredients.OXIDIZED_WAFER.get()))
            .save(pWriter, resource("crafting/patterned_wafer"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.POWER_MOSFET.get(), 2)
            .pattern("DBD")
            .pattern("WPS")
            .define('D', Eln2Ingredients.MOSFET_DIE.get())
            .define('B', Eln2Ingredients.BAKELITE.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('P', taggedIngredient(Eln2Ingredients.COPPER_PLATE.get()))
            .define('S', Eln2Ingredients.SOLDER.get())
            .unlockedBy("has_mosfet_die", has(Eln2Ingredients.MOSFET_DIE.get()))
            .save(pWriter, resource("crafting/power_mosfet"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.TRANSISTOR.get(), 4)
            .pattern(" B ")
            .pattern("WDW")
            .pattern(" W ")
            .define('B', Eln2Ingredients.BAKELITE.get())
            .define('W', Eln2Ingredients.COPPER_WIRE.get())
            .define('D', Eln2Ingredients.MOSFET_DIE.get())
            .unlockedBy("has_mosfet_die", has(Eln2Ingredients.MOSFET_DIE.get()))
            .save(pWriter, resource("crafting/transistor"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.SOLID_STATE_CIRCUIT.get())
            .pattern("TRT")
            .pattern("TBT")
            .pattern("CS ")
            .define('T', Eln2Ingredients.TRANSISTOR.get())
            .define('R', Eln2Ingredients.RESISTOR.get())
            .define('B', Eln2Ingredients.RAW_CIRCUIT_BOARD.get())
            .define('C', Eln2Ingredients.CAPACITOR.get())
            .define('S', Eln2Ingredients.SOLDER.get())
            .unlockedBy("has_transistor", has(Eln2Ingredients.TRANSISTOR.get()))
            .save(pWriter, resource("crafting/solid_state_circuit"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.SOLID_STATE_CIRCUIT.get(), 2)
            .pattern("TRT")
            .pattern("TBT")
            .pattern("CS ")
            .define('T', Eln2Ingredients.TRANSISTOR.get())
            .define('R', Eln2Ingredients.RESISTOR.get())
            .define('B', Eln2Ingredients.EPOXY_CIRCUIT_BOARD.get())
            .define('C', Eln2Ingredients.CAPACITOR.get())
            .define('S', Eln2Ingredients.SOLDER.get())
            .unlockedBy("has_epoxy_circuit_board", has(Eln2Ingredients.EPOXY_CIRCUIT_BOARD.get()))
            .save(pWriter, resource("crafting/solid_state_circuit_from_epoxy_board"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.POWER_MODULE.get())
            .pattern("MCM")
            .pattern("DSD")
            .pattern("MHM")
            .define('M', Eln2Ingredients.POWER_MOSFET.get())
            .define('C', Eln2Ingredients.SOLID_STATE_CIRCUIT.get())
            .define('D', Eln2Ingredients.SILICON_DIODE.get())
            .define('S', Eln2Ingredients.SOLDER.get())
            .define('H', Eln2Ingredients.HEAT_SINK.get())
            .unlockedBy("has_power_mosfet", has(Eln2Ingredients.POWER_MOSFET.get()))
            .save(pWriter, resource("crafting/power_module"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.PULSE_CAPACITOR.get())
            .pattern("CRC")
            .pattern("PTP")
            .pattern("CRC")
            .define('C', Eln2Ingredients.CAPACITOR.get())
            .define('R', Eln2Ingredients.COPPER_ROD.get())
            .define('P', Eln2Ingredients.POLYETHYLENE.get())
            .define('T', Eln2Ingredients.STEEL_TUBE.get())
            .unlockedBy("has_polyethylene", has(Eln2Ingredients.POLYETHYLENE.get()))
            .save(pWriter, resource("crafting/pulse_capacitor"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.GUN_RECEIVER.get())
            .pattern("PPP")
            .pattern("PTB")
            .define('P', taggedIngredient(Eln2Ingredients.STEEL_PLATE.get()))
            .define('T', Eln2Ingredients.STEEL_TUBE.get())
            .define('B', Eln2Ingredients.BAKELITE.get())
            .unlockedBy("has_steel_tube", has(Eln2Ingredients.STEEL_TUBE.get()))
            .save(pWriter, resource("crafting/gun_receiver"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.RAILGUN_RAIL.get())
            .pattern("RTR")
            .pattern("R R")
            .define('R', Eln2Ingredients.COPPER_ROD.get())
            .define('T', Eln2Ingredients.TUNGSTEN_CARBIDE.get())
            .unlockedBy("has_tungsten_carbide", has(Eln2Ingredients.TUNGSTEN_CARBIDE.get()))
            .save(pWriter, resource("crafting/railgun_rail"))
    }

    private fun buildElectronicsRecipes(pWriter: Consumer<FinishedRecipe?>) {
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.CONTROL_UNIT.get())
            .pattern("BSB")
            .pattern("WCW")
            .pattern("PR ")
            .define('B', Eln2Ingredients.BAKELITE.get())
            .define('S', Eln2BasicComponents.SWITCH_PART.item.get())
            .define('W', Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part.item.get())
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .define('R', Eln2Signal.RELAY_PART.item.get())
            .unlockedBy("has_primitive_circuit", has(Eln2Ingredients.PRIMITIVE_CIRCUIT.get()))
            .save(pWriter, resource("crafting/control_unit"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.SERVO_ACTUATOR.get())
            .pattern("GMG")
            .pattern("CTB")
            .define('G', Eln2Ingredients.STEEL_GEAR.get())
            .define('M', Eln2Ingredients.BRUSHED_DC_MOTOR.get())
            .define('C', Eln2Ingredients.PRIMITIVE_CIRCUIT.get())
            .define('T', Eln2Ingredients.STEEL_TUBE.get())
            .define('B', Eln2Ingredients.BALL_BEARING.get())
            .unlockedBy("has_primitive_circuit", has(Eln2Ingredients.PRIMITIVE_CIRCUIT.get()))
            .save(pWriter, resource("crafting/servo_actuator"))

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, Eln2Processing.CARBIDE_CUTTING_TOOL.get())
            .pattern("T")
            .pattern("S")
            .define('T', Eln2Ingredients.TUNGSTEN_CARBIDE.get())
            .define('S', Eln2Processing.STEEL_CUTTING_TOOL.get())
            .unlockedBy("has_tungsten_carbide", has(Eln2Ingredients.TUNGSTEN_CARBIDE.get()))
            .save(pWriter, resource("crafting/carbide_cutting_tool"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.DRILL_BIT.get())
            .pattern("T")
            .pattern("S")
            .define('T', Eln2Ingredients.TUNGSTEN_CARBIDE.get())
            .define('S', Eln2Ingredients.STEEL_SHAFT.get())
            .unlockedBy("has_tungsten_carbide", has(Eln2Ingredients.TUNGSTEN_CARBIDE.get()))
            .save(pWriter, resource("crafting/drill_bit"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.DRILL_HEAD.get())
            .pattern(" G ")
            .pattern("BBB")
            .pattern(" D ")
            .define('G', Eln2Ingredients.STEEL_GEAR.get())
            .define('B', Eln2Ingredients.DRILL_BIT.get())
            .define('D', Items.DIAMOND)
            .unlockedBy("has_drill_bit", has(Eln2Ingredients.DRILL_BIT.get()))
            .save(pWriter, resource("crafting/drill_head"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.UNSEALED_CATHODE_RAY_TUBE.get())
            .pattern("EGE")
            .pattern("KFK")
            .pattern(" P ")
            .define('E', Eln2Ingredients.GLASS_ENVELOPE.get())
            .define('G', Items.GLOWSTONE_DUST)
            .define('K', Eln2Ingredients.COPPER_COIL.get())
            .define('F', Eln2Ingredients.TUNGSTEN_FILAMENT.get())
            .define('P', taggedIngredient(Eln2Ingredients.IRON_PLATE.get()))
            .unlockedBy("has_glass_envelope", has(Eln2Ingredients.GLASS_ENVELOPE.get()))
            .save(pWriter, resource("crafting/unsealed_cathode_ray_tube"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.UNSEALED_NIXIE_TUBE.get())
            .pattern(" E ")
            .pattern("ICI")
            .define('E', Eln2Ingredients.GLASS_ENVELOPE.get())
            .define('I', Eln2Ingredients.IRON_WIRE.get())
            .define('C', Eln2Ingredients.COPPER_WIRE.get())
            .unlockedBy("has_glass_envelope", has(Eln2Ingredients.GLASS_ENVELOPE.get()))
            .save(pWriter, resource("crafting/unsealed_nixie_tube"))

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Eln2Ingredients.HIGH_VOLTAGE_COIL.get())
            .pattern("WRW")
            .pattern("WBW")
            .define('W', Eln2Ingredients.ENAMELED_COPPER_WIRE.get())
            .define('R', Eln2Ingredients.COPPER_ROD.get())
            .define('B', Eln2Ingredients.BAKELITE.get())
            .unlockedBy("has_bakelite", has(Eln2Ingredients.BAKELITE.get()))
            .save(pWriter, resource("crafting/high_voltage_coil"))

        DirectSimpleProcessingRecipeBuilder(Eln2Processing.VACUUM_SEALING_RECIPE)
            .withInput(Eln2Ingredients.UNSEALED_CATHODE_RAY_TUBE.get())
            .withOutput(Eln2Ingredients.CATHODE_RAY_TUBE.get())
            .withDuration(60.0)
            .unlockedBy("has_unsealed_cathode_ray_tube", has(Eln2Ingredients.UNSEALED_CATHODE_RAY_TUBE.get()))
            .save(pWriter, resource("vacuum_sealing/cathode_ray_tube"))

        DirectSimpleProcessingRecipeBuilder(Eln2Processing.VACUUM_SEALING_RECIPE)
            .withInput(Eln2Ingredients.UNSEALED_NIXIE_TUBE.get())
            .withOutput(Eln2Ingredients.NIXIE_TUBE.get())
            .withDuration(60.0)
            .unlockedBy("has_unsealed_nixie_tube", has(Eln2Ingredients.UNSEALED_NIXIE_TUBE.get()))
            .save(pWriter, resource("vacuum_sealing/nixie_tube"))

        AlloyingRecipe.Builder(Eln2Processing.ALLOYING_RECIPE)
            .withInput(Eln2WeightedItemIngredient(Ingredient.of(Eln2ConventionTags.INGOT_TIN)), 3)
            .withInput(Eln2WeightedItemIngredient(Ingredient.of(Eln2ConventionTags.INGOT_LEAD)), 2)
            .withOutput(ItemStack(Eln2Ingredients.SOLDER.get(), 5))
            .withDuration(400)
            .unlockedBy("has_tin", has(Eln2ConventionTags.INGOT_TIN))
            .save(pWriter, resource("alloying/solder"))
    }

    private val ingotsByDust get() = listOf(
        Eln2ConventionTags.DUST_IRON to Items.IRON_INGOT,
        Eln2ConventionTags.DUST_COPPER to Items.COPPER_INGOT,
        Eln2ConventionTags.DUST_TIN to Eln2Ingredients.TIN_INGOT.get(),
        Eln2ConventionTags.DUST_LEAD to Eln2Ingredients.LEAD_INGOT.get()
    )

    private fun buildDustSmeltingRecipes(pWriter: Consumer<FinishedRecipe?>) {
        // No experience, because an ingot can be crushed and smelted again forever:
        val experience = 0.0f

        ingotsByDust.forEach { (dust, ingot) ->
            val name = "${ingot.itemID.path}_from_dust"

            SimpleCookingRecipeBuilder.smelting(Ingredient.of(dust), RecipeCategory.MISC, ingot, experience, 200)
                .unlockedBy("has_dust", has(dust))
                .save(pWriter, resource("smelting/$name"))

            SimpleCookingRecipeBuilder.blasting(Ingredient.of(dust), RecipeCategory.MISC, ingot, experience, 100)
                .unlockedBy("has_dust", has(dust))
                .save(pWriter, resource("blasting/$name"))
        }
    }

    private fun buildArcSmeltingRecipes(pWriter: Consumer<FinishedRecipe?>) {
        fun arcSmelting(name: String, duration: Int, output: ItemStack, vararg inputs: Pair<Ingredient, Int>) {
            val builder = AlloyingRecipe.Builder(Eln2Processing.ARC_SMELTING_RECIPE)
                .withOutput(output)
                .withDuration(duration)
                .unlockedBy("has_arc_furnace", has(Eln2Processing.ARC_FURNACE_BLOCK_ITEM.get()))

            inputs.forEach { (ingredient, count) ->
                builder.withInput(Eln2WeightedItemIngredient(ingredient), count)
            }

            builder.save(pWriter, resource("arc_smelting/$name"))
        }

        arcSmelting(
            "steel_ingot", 300, ItemStack(Eln2Ingredients.STEEL_INGOT.get(), 8),
            Ingredient.of(Eln2ConventionTags.INGOT_IRON) to 8,
            Ingredient.of(Eln2Ingredients.COKE.get(), Eln2Ingredients.COKE_DUST.get()) to 1
        )

        arcSmelting(
            "calcium_carbide", 300, ItemStack(Eln2Ingredients.CALCIUM_CARBIDE.get(), 8),
            Ingredient.of(Items.CALCITE, Items.DRIPSTONE_BLOCK) to 8,
            Ingredient.of(Eln2Ingredients.COKE.get(), Eln2Ingredients.COKE_DUST.get()) to 4
        )

        arcSmelting(
            "tungsten_carbide", 400, ItemStack(Eln2Ingredients.TUNGSTEN_CARBIDE.get(), 2),
            Ingredient.of(Eln2Ingredients.TUNGSTEN_TRIOXIDE_DUST.get()) to 2,
            Ingredient.of(Eln2Ingredients.COKE.get(), Eln2Ingredients.COKE_DUST.get()) to 1
        )

        arcSmelting(
            "silicon", 400, ItemStack(Eln2Ingredients.SILICON.get(), 4),
            Ingredient.of(Items.QUARTZ) to 4,
            Ingredient.of(Eln2Ingredients.COKE.get(), Eln2Ingredients.COKE_DUST.get()) to 2
        )

        arcSmelting(
            "phosphorus_dust", 300, ItemStack(Eln2Ingredients.PHOSPHORUS_DUST.get(), 2),
            Ingredient.of(Items.BONE_MEAL) to 4,
            Ingredient.of(Items.SAND) to 1,
            Ingredient.of(Eln2Ingredients.COKE.get(), Eln2Ingredients.COKE_DUST.get()) to 1
        )

        arcSmelting(
            "platinum_ingot", 400, ItemStack(Eln2Ingredients.PLATINUM_INGOT.get()),
            Ingredient.of(Eln2Ingredients.PLATINUM_SPONGE.get()) to 1
        )

        arcSmelting(
            "chromium_ingot", 300, ItemStack(Eln2Ingredients.CHROMIUM_INGOT.get(), 2),
            Ingredient.of(Eln2Ingredients.CHROMIUM_OXIDE.get()) to 2,
            Ingredient.of(Eln2ConventionTags.INGOT_ALUMINIUM) to 2
        )

        arcSmelting(
            "nichrome_ingot", 300, ItemStack(Eln2Ingredients.NICHROME_INGOT.get(), 5),
            Ingredient.of(Eln2ConventionTags.INGOT_NICKEL) to 4,
            Ingredient.of(Eln2ConventionTags.INGOT_CHROMIUM) to 1
        )

        arcSmelting(
            "crude_superalloy_ingot", 400, ItemStack(Eln2Ingredients.CRUDE_SUPERALLOY_INGOT.get(), 8),
            Ingredient.of(Eln2ConventionTags.INGOT_NICKEL) to 5,
            Ingredient.of(Eln2ConventionTags.INGOT_CHROMIUM) to 2,
            Ingredient.of(Eln2ConventionTags.INGOT_COBALT) to 1,
            Ingredient.of(Eln2ConventionTags.INGOT_ALUMINIUM) to 1
        )

        arcSmelting(
            "bronze_ingot", 240, ItemStack(Eln2Ingredients.BRONZE_INGOT.get(), 8),
            Ingredient.of(Eln2ConventionTags.INGOT_COPPER) to 6,
            Ingredient.of(Eln2ConventionTags.INGOT_TIN) to 2
        )

        listOf(
            Tags.Items.RAW_MATERIALS_IRON to Items.IRON_INGOT,
            Tags.Items.RAW_MATERIALS_COPPER to Items.COPPER_INGOT,
            Tags.Items.RAW_MATERIALS_GOLD to Items.GOLD_INGOT
        ).forEach { (ore, ingot) ->
            arcSmelting("${ingot.itemID.path}_from_raw_material", 240, ItemStack(ingot, 12), Ingredient.of(ore) to 8)
        }

        listOf(
            Eln2Ingredients.CRUSHED_IRON_ORE to Items.IRON_INGOT,
            Eln2Ingredients.CRUSHED_COPPER_ORE to Items.COPPER_INGOT,
            Eln2Ingredients.CRUSHED_GOLD_ORE to Items.GOLD_INGOT
        ).forEach { (crushedOre, ingot) ->
            arcSmelting(
                "${ingot.itemID.path}_from_crushed_ore", 240, ItemStack(ingot, 12), Ingredient.of(crushedOre.get()) to 8
            )
        }

        Eln2Ores.ORE_SMELTING_FOR_DATAGEN.forEach { (ore, ingot) ->
            val rawOreItem = ore.rawOreItem.get()

            arcSmelting(
                "${ingot.get().itemID.path}_from_${rawOreItem.itemID.path}", 240, ItemStack(ingot.get(), 12),
                Ingredient.of(rawOreItem) to 8
            )
        }

        ingotsByDust.forEach { (dust, ingot) ->
            arcSmelting("${ingot.itemID.path}_from_dust", 200, ItemStack(ingot, 8), Ingredient.of(dust) to 8)
        }
    }

    override fun buildRecipes(pWriter: Consumer<FinishedRecipe?>) {
        Eln2Ores.ORE_SMELTING_FOR_DATAGEN.forEach { (obj, resultSupplier) ->
            val rawOreItem = obj.rawOreItem.get()
            val blockItem = obj.oreBlockItem.get()
            val result = resultSupplier.get()

            /**
             * Smelts the raw ore item.
             * */
            SimpleCookingRecipeBuilder.smelting(
                Ingredient.of(rawOreItem),
                RecipeCategory.MISC,
                result,
                0.7f,
                200
            ).apply {
                unlockedBy("has_${result.itemID.path}", has(rawOreItem))
                save(pWriter, resource("smelting/${rawOreItem.itemID.path}_to_${result.itemID.path}_smelting"))
            }

            /**
             * Smelts the block item.
             * */
            SimpleCookingRecipeBuilder.smelting(
                Ingredient.of(blockItem),
                RecipeCategory.MISC,
                result,
                0.7f,
                200
            ).apply {
                unlockedBy("has_${blockItem.itemID.path}", has(blockItem))
                save(pWriter, resource("smelting/${blockItem.itemID.path}_to_${result.itemID.path}_smelting"))
            }

            val deepslateBlockItem = obj.deepslateOreBlockItem.get()

            SimpleCookingRecipeBuilder.smelting(
                Ingredient.of(deepslateBlockItem),
                RecipeCategory.MISC,
                result,
                0.7f,
                200
            ).apply {
                unlockedBy("has_${deepslateBlockItem.itemID.path}", has(deepslateBlockItem))
                save(pWriter, resource("smelting/${deepslateBlockItem.itemID.path}_to_${result.itemID.path}_smelting"))
            }

            /**
             * Blasts the raw ore item.
             * */
            SimpleCookingRecipeBuilder.blasting(
                Ingredient.of(rawOreItem),
                RecipeCategory.MISC,
                result,
                0.7f,
                100
            ).apply {
                unlockedBy("has_${result.itemID.path}", has(rawOreItem))
                save(pWriter, resource("blasting/${rawOreItem.itemID.path}_to_${result.itemID.path}_blasting"))
            }

            LOG.info(
                "Registered smelting recipes for {}, {} -> {}",
                rawOreItem.itemID,
                blockItem.itemID,
                result.itemID
            )
        }

        Eln2Processing.PROCESSING_MACHINES_FOR_VISUAL_REGISTRATION_AND_DATAGEN.forEach { obj ->
            val blockItem = obj.blockAndItem.item.get()
            val hull = obj.hullItem.get()
            val boxItem = obj.box.item.get()

            /**
             * Assembly recipe:
             * */
            ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, blockItem)
                .requires(hull)
                .requires(boxItem)
                .unlockedBy("has_hull", has(hull))
                .unlockedBy("has_work_box", has(boxItem))
                .save(pWriter, resource("crafting/processing_machine/${blockItem.itemID.path}_assembly"))

            /**
             * Disassembly recipe. The hull is left behind thanks to the registered craft remainder:
             * */
            ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, hull)
                .requires(blockItem)
                .unlockedBy("has_machine", has(blockItem))
                .save(pWriter, resource("crafting/processing_machine/${blockItem.itemID.path}_disassembly"))

            LOG.info("Registered assembly and disassembly recipes for: {}", blockItem.itemID)
        }

        Eln2Tools.METAL_EQUIPMENT.forEach { equipment ->
            equipment.recipePatterns.forEach { (item, pattern) ->
                val result = item.get()

                val category = if (item in equipment.tools) {
                    RecipeCategory.TOOLS
                }
                else {
                    RecipeCategory.COMBAT
                }

                val builder = ShapedRecipeBuilder.shaped(category, result)
                    .define('I', equipment.ingot)
                    .unlockedBy("has_ingot", has(equipment.ingot))

                pattern.forEach(builder::pattern)

                if (pattern.any { 'S' in it }) {
                    builder.define('S', Tags.Items.RODS_WOODEN)
                }

                builder.save(pWriter, resource("crafting/${result.itemID.path}"))
            }
        }

        sequentialForEach(Eln2Ingredients.HOT_INGOTS.itemsForRecipeDatagen, Eln2Ingredients.HOT_PLATES.itemsForRecipeDatagen) { obj ->
            val sourceItem = obj.sourceItemForVanillaHeating?.get() ?: return@sequentialForEach
            val hotItem = obj.info.get()

            /**
             * Smelts into hot ingots:
             * */
            SimpleCookingRecipeBuilder.smelting(
                taggedIngredient(sourceItem),
                RecipeCategory.MISC,
                hotItem,
                0.5f,
                200
            ).apply {
                unlockedBy("has_item", has(sourceItem))
                save(pWriter, resource("smelting/${sourceItem.itemID.path}_to_${hotItem.itemID.path}_smelting"))
            }

            /**
             * Blasts into hot ingots:
             * */
            SimpleCookingRecipeBuilder.blasting(
                taggedIngredient(sourceItem),
                RecipeCategory.MISC,
                hotItem,
                0.5f,
                100
            ).apply {
                unlockedBy("has_item", has(sourceItem))
                save(pWriter, resource("blasting/${sourceItem.itemID.path}_to_${hotItem.itemID.path}_blasting"))
            }

            LOG.info("Added smelting and blasting to heat {} into {}", sourceItem.itemID, hotItem.itemID)
        }

        Eln2Ingredients.PLATES.itemsForRecipeDatagen.forEach { obj ->
            val plateItem = obj.info.get()
            val rollingItem = obj.sourceItemForRolling?.get()

            if(rollingItem != null) {
                DirectSimpleProcessingRecipeBuilder(Eln2Processing.ROLLING_RECIPE)
                    .withInput(taggedIngredient(rollingItem))
                    .withOutput(plateItem, 3)
                    .withDuration(obj.rollingDuration)
                    .unlockedBy("has_item_to_roll", has(rollingItem))
                    .save(pWriter, resource("rolling/${rollingItem.itemID.path}_to_${plateItem.itemID.path}"))

                LOG.info("Added plate rolling recipe from {} to {}", rollingItem.itemID, plateItem.itemID)
            }
        }

        DirectSimpleProcessingRecipeBuilder(Eln2Processing.ROLLING_RECIPE)
            .withInput(Eln2Ingredients.OIL_FILLED_POLYETHYLENE.get())
            .withOutput(Eln2Ingredients.POLYETHYLENE_FILM.get(), 2)
            .withDuration(20.0)
            .unlockedBy("has_oil_filled_polyethylene", has(Eln2Ingredients.OIL_FILLED_POLYETHYLENE.get()))
            .save(pWriter, resource("rolling/polyethylene_film"))

        Eln2Ingredients.WIRES.itemsForRecipeDatagen.forEach { obj ->
            val wireItem = obj.info.get()
            val itemForExtruding = obj.sourceItemForExtruding?.get()

            if(itemForExtruding != null) {
                CatalyzedSimpleProcessingRecipeBuilder(Eln2Processing.EXTRUDING_RECIPE)
                    .withInput(taggedIngredient(itemForExtruding))
                    .withCatalyst(Eln2Processing.EXTRUDER_WIRE_DIE.get())
                    .withOutput(wireItem, obj.extrudingCount)
                    .withDuration(obj.extrudingDuration)
                    .unlockedBy("has_item_for_wire_extrusion", has(itemForExtruding))
                    .save(pWriter, resource("extruding/${itemForExtruding.itemID.path}_to_${wireItem.itemID.path}"))

                LOG.info("Added wire extruding recipe from {} to {}", itemForExtruding.itemID, wireItem.itemID)
            }
        }

        Eln2Ingredients.DUSTS.itemsForRecipeDatagen.forEach { obj ->
            val dustItem = obj.info.get()

            obj.sourceItemsForCrushing.forEach { crushingInfo ->
                val crushingSource = crushingInfo.sourceItem.get()

                DirectSimpleProcessingRecipeBuilder(Eln2Processing.CRUSHING_RECIPE)
                    .withInput(taggedIngredient(crushingSource))
                    .withOutput(dustItem)
                    .withDuration(crushingInfo.duration)
                    .withTier(crushingInfo.tier)
                    .unlockedBy("has_item_to_crush", has(crushingSource))
                    .save(pWriter, resource("crushing/${crushingInfo.sourceItem.get().itemID.path}_to_${dustItem.itemID.path}"))

                LOG.info("Added dust crushing recipe from {} to {}", crushingInfo.sourceItem.get().itemID, dustItem.itemID)
            }
        }

        listOf(
            Triple(Eln2Ingredients.BORON_CARBIDE_PLATE.get(), Eln2Ingredients.BORON_CARBIDE.get(), 1),
            Triple(Eln2Ingredients.SILICON_CARBIDE_PLATE.get(), Eln2Ingredients.SILICON_CARBIDE.get(), 2),
            Triple(Eln2Ingredients.ALUMINA_PLATE.get(), Eln2Ingredients.ALUMINA.get(), 1)
        ).forEach { (plate, powder, count) ->
            DirectSimpleProcessingRecipeBuilder(Eln2Processing.CRUSHING_RECIPE)
                .withInput(plate)
                .withOutput(powder, count)
                .withDuration(10.0)
                .unlockedBy("has_item_to_crush", has(plate))
                .save(pWriter, resource("crushing/${plate.itemID.path}_to_${powder.itemID.path}"))
        }

        listOf(
            Items.COBBLESTONE to Items.GRAVEL,
            Items.GRAVEL to Items.SAND
        ).forEach { (source, result) ->
            DirectSimpleProcessingRecipeBuilder(Eln2Processing.CRUSHING_RECIPE)
                .withInput(source)
                .withOutput(result)
                .withDuration(3.0)
                .unlockedBy("has_item_to_crush", has(source))
                .save(pWriter, resource("crushing/${source.itemID.path}_to_${result.itemID.path}"))
        }

        AlloyingRecipe.Builder(Eln2Processing.ALLOYING_RECIPE)
            .withInput(Eln2WeightedItemIngredient(Ingredient.of(Eln2ConventionTags.INGOT_COPPER)), 3)
            .withInput(Eln2WeightedItemIngredient(Ingredient.of(Eln2ConventionTags.INGOT_TIN), 1))
            .withOutput(ItemStack(Eln2Ingredients.BRONZE_INGOT.get(), 4))
            .withDuration(600)
            .unlockedBy("has_copper", has(Eln2ConventionTags.INGOT_COPPER))
            .unlockedBy("has_tin", has(Eln2ConventionTags.INGOT_TIN))
            .save(pWriter, resource("alloying/copper_tin_to_bronze"))

        buildDustSmeltingRecipes(pWriter)
        buildArcSmeltingRecipes(pWriter)
        buildSteelPartRecipes(pWriter)
        buildElectronicsRecipes(pWriter)
        buildSiliconRecipes(pWriter)
        buildWeldingRecipes(pWriter)
        buildReactingRecipes(pWriter)

        BurningRecipe.Builder(Eln2Processing.BURNING_RECIPE)
            .withInput(Eln2WeightedItemIngredient(Ingredient.of(Eln2ConventionTags.DUST_SULFUR), 1))
            .withOutputFluid(FluidStack(Eln2ForgeFluids.SULFUR_DIOXIDE.get(), 25000))
            .withTemperatureRange(648.0, 698.0)
            .withDuration(1800)
            .unlockedBy("has_sulfur_dust", has(Eln2Ingredients.SULFUR_DUST.get()))
            .save(pWriter, resource("burning/sulfur_dust_to_sulfur_dioxide"))

        BurningRecipe.Builder(Eln2Processing.BURNING_RECIPE)
            .withInput(Eln2WeightedItemIngredient(Ingredient.of(Eln2ConventionTags.COAL_EQUIVALENT)))
            .withInput(Eln2WeightedItemIngredient(Ingredient.of(Eln2Ingredients.POTASSIUM_NITRATE_DUST.get())))
            .withInput(Eln2WeightedItemIngredient(taggedIngredient(Items.SAND)))
            .withOutputFluid(FluidStack(Eln2ForgeFluids.NITROGEN_DIOXIDE.get(), 12500))
            .withTemperatureRange(710.01, 723.51)
            .withDuration(1800)
            .unlockedBy("has_potassium_nitrate_dust", has(Eln2Ingredients.POTASSIUM_NITRATE_DUST.get()))
            .save(pWriter, resource("burning/potassium_nitrate_to_nitrogen_dioxide"))

        CatalyzedSimpleProcessingRecipeBuilder(Eln2Processing.EXTRUDING_RECIPE)
            .withInput(Ingredient.of(Items.GLASS))
            .withCatalyst(Eln2Ingredients.PLATINUM_BUSHING.get())
            .withOutput(Eln2Ingredients.GLASS_FIBER.get(), 4)
            .withDuration(15.0)
            .unlockedBy("has_platinum_bushing", has(Eln2Ingredients.PLATINUM_BUSHING.get()))
            .save(pWriter, resource("extruding/glass_fiber"))

        CatalyzedSimpleProcessingRecipeBuilder(Eln2Processing.EXTRUDING_RECIPE)
            .withInput(Eln2Ingredients.NYLON.get())
            .withCatalyst(Eln2Processing.EXTRUDER_WIRE_DIE.get())
            .withOutput(Items.STRING, 6)
            .withDuration(10.0)
            .unlockedBy("has_nylon", has(Eln2Ingredients.NYLON.get()))
            .save(pWriter, resource("extruding/nylon_to_string"))

        //#region Tungsten

        CatalyzedSimpleProcessingRecipeBuilder(Eln2Processing.EXTRUDING_RECIPE)
            .withInput(Eln2Ingredients.TUNGSTEN_TRIOXIDE_PASTE.get())
            .withCatalyst(Eln2Processing.EXTRUDER_WIRE_DIE.get())
            .withOutput(Eln2Ingredients.FILAMENT_SHAPED_TUNGSTEN_TRIOXIDE_PASTE.get())
            .withDuration(15.0)
            .unlockedBy("has_tungsten_trioxide_paste", has(Eln2Ingredients.TUNGSTEN_TRIOXIDE_PASTE.get()))
            .save(pWriter, resource("extruding/tungsten_trioxide_paste_to_filament"))

        HydrogenReductionRecipe.Builder(Eln2Processing.HYDROGEN_REDUCTION_RECIPE)
            .withInput(Eln2WeightedItemIngredient(Ingredient.of(Eln2Ingredients.FILAMENT_SHAPED_TUNGSTEN_TRIOXIDE_PASTE.get())))
            .withOutput(ItemStack(Eln2Ingredients.TUNGSTEN_FILAMENT.get()))
            .withHydrogenAmount(5000)
            .withMinimumTemperature(Quantity(750.0, CELSIUS))
            .withOptimalTemperature(Quantity(900.0, CELSIUS))
            .withEnergyCost(10.0)
            .unlockedBy("has_filament_shaped_paste", has(Eln2Ingredients.FILAMENT_SHAPED_TUNGSTEN_TRIOXIDE_PASTE.get()))
            .save(pWriter, resource("hydrogen_reduction/filament_paste_to_tungsten_filament"))

        HydrogenReductionRecipe.Builder(Eln2Processing.HYDROGEN_REDUCTION_RECIPE)
            .withInput(Eln2WeightedItemIngredient(Ingredient.of(Eln2Ingredients.MAGNETITE_DUST.get())))
            .withOutput(ItemStack(Eln2Ingredients.IRON_CATALYST.get()))
            .withHydrogenAmount(4000)
            .withMinimumTemperature(Quantity(450.0, CELSIUS))
            .withOptimalTemperature(Quantity(600.0, CELSIUS))
            .withEnergyCost(10.0)
            .unlockedBy("has_magnetite_dust", has(Eln2Ingredients.MAGNETITE_DUST.get()))
            .save(pWriter, resource("hydrogen_reduction/magnetite_dust_to_iron_catalyst"))

        //#endregion

        //#region Electrolysis

        NonSeparatedAqueousElectrolysisRecipe.Builder(Eln2Processing.ELECTROLYSIS_RECIPE).apply {
            withAnodeElectrode(Ingredient.of(Eln2ConventionTags.ELECTROLYSIS_ANODES))
            withCathodeElectrode(Eln2Processing.GRAPHITE_ELECTRODE.get())
            withInputFluid(FluidStack(Eln2ForgeFluids.COBALT_SULFATE_SOLUTION.get(), 20))
            withOutputFluid(FluidStack(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get(), 20))
            withOutputGas(FluidStack(Eln2ForgeFluids.OXYGEN.get(), 500))
            withCathodeOutputItem(Eln2Ingredients.COBALT_INGOT.get())
            withEnergyCost(60000.0)
            withResistance(0.3)
            unlockedBy("has_cobalt_sulfate_solution", has(Eln2ForgeFluids.COBALT_SULFATE_SOLUTION.bucket.get()))
            save(pWriter, resource("electrolysis/cobalt_ingot"))
        }

        NonSeparatedAqueousElectrolysisRecipe.Builder(Eln2Processing.ELECTROLYSIS_RECIPE).apply {
            withAnodeElectrode(Ingredient.of(Eln2ConventionTags.ELECTROLYSIS_ANODES))
            withCathodeElectrode(Eln2Processing.GRAPHITE_ELECTRODE.get())
            withInputFluid(FluidStack(Fluids.WATER, 1))
            withOutputGas(FluidStack(Eln2ForgeFluids.HHO_GAS.get(), 100))
            withEnergyCost(10000.0)
            withResistance(0.3)
            unlockedBy("has_graphite_electrode", has(Eln2Processing.GRAPHITE_ELECTRODE.get()))
            save(pWriter, resource("electrolysis/hho_from_water"))
        }

        SeparatedAqueousElectrolysisRecipe.Builder(Eln2Processing.ELECTROLYSIS_RECIPE).apply {
            withAnodeElectrode(Ingredient.of(Eln2ConventionTags.ELECTROLYSIS_ANODES))
            withCathodeElectrode(Eln2Processing.GRAPHITE_ELECTRODE.get())
            withAnodeInputFluid(FluidStack(Fluids.WATER, 1))
            withCathodeInputFluid(FluidStack(Fluids.WATER, 1))
            withAnodeOutputGas(FluidStack(Eln2ForgeFluids.OXYGEN.get(), 100))
            withCathodeOutputGas(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 200))
            withSeparator(Ingredient.of(Eln2ConventionTags.ELECTROLYSIS_SEPARATORS))
            withEnergyCost(10000.0)
            withResistance(0.3)
            unlockedBy("has_graphite_electrode", has(Eln2Processing.GRAPHITE_ELECTRODE.get()))
            unlockedBy("has_asbestos_separator", has(Eln2Processing.ASBESTOS_SEPARATOR.get()))
            save(pWriter, resource("electrolysis/separated_water"))
        }

        SeparatedAqueousElectrolysisRecipe.Builder(Eln2Processing.ELECTROLYSIS_RECIPE).apply {
            withAnodeElectrode(Ingredient.of(Eln2ConventionTags.ELECTROLYSIS_ANODES))
            withCathodeElectrode(Eln2Processing.GRAPHITE_ELECTRODE.get())
            withAnodeInputFluid(FluidStack(Eln2ForgeFluids.SODIUM_TUNGSTATE_SOLUTION.get(), 1))
            withCathodeInputFluid(FluidStack(Fluids.WATER, 1))
            withAnodeOutputItem(Eln2Ingredients.TUNGSTIC_ACID.get())
            withCathodeOutputFluid(FluidStack(Eln2ForgeFluids.SODIUM_HYDROXIDE_SOLUTION.get(), 1))
            withCathodeOutputGas(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 200))
            withSeparator(Ingredient.of(Eln2ConventionTags.ELECTROLYSIS_SEPARATORS))
            withEnergyCost(12000.0)
            withResistance(0.4)
            unlockedBy("has_sodium_tungstate_solution", has(Eln2ForgeFluids.SODIUM_TUNGSTATE_SOLUTION.bucket.get()))
            unlockedBy("has_graphite_electrode", has(Eln2Processing.GRAPHITE_ELECTRODE.get()))
            unlockedBy("has_asbestos_separator", has(Eln2Processing.ASBESTOS_SEPARATOR.get()))
            save(pWriter, resource("electrolysis/sodium_tungstate_to_tungstic_acid"))
        }

        SeparatedAqueousElectrolysisRecipe.Builder(Eln2Processing.ELECTROLYSIS_RECIPE).apply {
            withAnodeElectrode(Ingredient.of(Eln2ConventionTags.ELECTROLYSIS_ANODES))
            withCathodeElectrode(Eln2Processing.GRAPHITE_ELECTRODE.get())
            withAnodeInputFluid(FluidStack(Eln2ForgeFluids.BRINE.get(), 1))
            withCathodeInputFluid(FluidStack(Fluids.WATER, 1))
            withAnodeOutputGas(FluidStack(Eln2ForgeFluids.CHLORINE.get(), 100))
            withCathodeOutputFluid(FluidStack(Eln2ForgeFluids.SODIUM_HYDROXIDE_SOLUTION.get(), 1))
            withCathodeOutputGas(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 100))
            withSeparator(Ingredient.of(Eln2ConventionTags.ELECTROLYSIS_SEPARATORS))
            withEnergyCost(8000.0)
            withResistance(0.25)
            unlockedBy("has_brine", has(Eln2ForgeFluids.BRINE.bucket.get()))
            unlockedBy("has_graphite_electrode", has(Eln2Processing.GRAPHITE_ELECTRODE.get()))
            unlockedBy("has_asbestos_separator", has(Eln2Processing.ASBESTOS_SEPARATOR.get()))
            save(pWriter, resource("electrolysis/brine_to_chlorine"))
        }

        SeparatedAqueousElectrolysisRecipe.Builder(Eln2Processing.ELECTROLYSIS_RECIPE).apply {
            withAnodeElectrode(Ingredient.of(Eln2ConventionTags.ELECTROLYSIS_ANODES))
            withCathodeElectrode(Eln2Processing.GRAPHITE_ELECTRODE.get())
            withAnodeInputFluid(FluidStack(Eln2ForgeFluids.ACIDIC_WATER.get(), 10))
            withCathodeInputFluid(FluidStack(Fluids.WATER, 1))
            withAnodeOutputFluid(FluidStack(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get(), 1))
            withAnodeOutputGas(FluidStack(Eln2ForgeFluids.OXYGEN.get(), 100))
            withCathodeOutputGas(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 200))
            withSeparator(Ingredient.of(Eln2ConventionTags.ELECTROLYSIS_SEPARATORS))
            withEnergyCost(10000.0)
            withResistance(0.25)
            unlockedBy("has_acidic_water", has(Eln2ForgeFluids.ACIDIC_WATER.bucket.get()))
            unlockedBy("has_graphite_electrode", has(Eln2Processing.GRAPHITE_ELECTRODE.get()))
            unlockedBy("has_asbestos_separator", has(Eln2Processing.ASBESTOS_SEPARATOR.get()))
            save(pWriter, resource("electrolysis/acidic_water_to_dilute_sulfuric_acid"))
        }

        //#endregion

        buildManualRecipes(pWriter)
    }
}

/**
 * - Generates the raw ore item model and the block item model from [Eln2Ores.ORE_FOR_MODEL_DATAGEN], which is built by [Eln2Ores.withModelDatagen] which registers tints on indices we use in the models.
 * - Generates bucket models, from [ForgeFluidRegistry.FORGE_FLUID_BUCKETS].
 * - Generates chemical bottle models, from [Eln2ForgeFluids.CHEMICAL_BOTTLES_FOR_RESOLVE_AND_DATAGEN].
 * - Generates models for the machine hulls and final machines, from [Eln2Processing.PROCESSING_MACHINES_FOR_VISUAL_REGISTRATION_AND_DATAGEN].
 * - Generates models for all the repositories in [Eln2Ingredients].
 * */
class Eln2ItemModelProviderDatagen(output: PackOutput, existingFileHelper: ExistingFileHelper) : ItemModelProvider(output, MODID, existingFileHelper) {
    override fun registerModels() {
        Eln2Ores.ORE_FOR_MODEL_DATAGEN.forEach { obj ->
            val rawOreItem = obj.rawOreItem.get()
            val oreBlock = obj.oreBlock.get()
            val deepslateOreBlock = obj.deepslateOreBlock.get()

            /**
             * For the block item, we parent the block's model:
             * */
            withExistingParent(oreBlock.blockID.toString(), modLoc("block/${oreBlock.blockID.path}"))
            withExistingParent(deepslateOreBlock.blockID.toString(), modLoc("block/${deepslateOreBlock.blockID.path}"))

            /**
             * For the raw ore, we create a model with 2 layers, like the block model:
             * */
            singleTexture(
                rawOreItem.itemID.path,
                mcLoc("item/generated"),
                "layer0",
                modLoc("item/raw_ore_overlay")
            )

            LOG.info("Registered ore item models for {}", oreBlock.blockID)
        }

        ForgeFluidRegistry.FORGE_FLUID_BUCKETS.entries.forEach { bucketEntry ->
            val item = bucketEntry.get() as BucketItem
            val id = bucketEntry.id

            withExistingParent(id.path, ResourceLocation.parse("forge:item/bucket"))
                .customLoader { parent, helper ->
                    DynamicFluidContainerModelBuilder.begin(parent, helper)
                }
                .fluid(item.fluid)
                .coverIsMask(false)
                .end()

            LOG.info("Registered bucket model for {}", id)
        }

        Eln2ForgeFluids.CHEMICAL_BOTTLES_FOR_RESOLVE_AND_DATAGEN.forEach { (eln2Fluid, registeredBottle) ->
            val bottle = registeredBottle.bottleItem.get()

            getBuilder(bottle.itemID.path)
                .parent(getExistingFile(mcLoc("item/generated")))
                .texture("layer0", mcLoc("item/glass_bottle"))
                .texture("layer1", modLoc("item/bottle_fluid_overlay"))

            LOG.info("Registered bottle item {} for ELN2 fluid {}", bottle.itemID, eln2Fluid.id)
        }

        Eln2Processing.PROCESSING_MACHINES_FOR_VISUAL_REGISTRATION_AND_DATAGEN.forEach { obj ->
            val hullItem = obj.hullItem.get()
            val machineBlockItem = obj.blockAndItem.item.get()

            val model = obj.modelSupplier.get()
            val bodyLocation = model.body.modelLocation()

            withExistingParent(hullItem.itemID.path, bodyLocation)

            /**
             * Registers the finished machine's model as simply the hull model.
             * We might be able to refine this in the future.
             * It might be possible to take the box's item model (which would be a generated model, from a sprite) and layer it on top of the model used here.
             * */
            withExistingParent(machineBlockItem.itemID.path, bodyLocation)

            LOG.info("Registered processing machine models for {} and {}", hullItem.itemID, machineBlockItem.itemID)
        }

        /**
         * Does some tricks so the item model glows, ignoring light, for hot items.
         * We need to write this data in the model file; parenting doesn't work.
         * That's the first thing I tried, and it has some undefined behavior which makes all children use the texture of the (I think) first child that is loaded with that parent.
         * */
        fun ItemModelBuilder.loadGlowingTemplate(texture: ResourceLocation): ItemModelBuilder {
            this.texture("layer0", texture)
            this.guiLight(GuiLight.FRONT)

            this.customLoader { a, b -> ItemLayerModelBuilder.begin(a, b) }
                .emissive(15, 15, 0)
                .end()

            /**
             * Source: `minecraft:item/generated`
             * */
            this.transforms()
                .transform(ItemDisplayContext.GROUND)
                    .rotation(0f, 0f, 0f)
                    .translation(0f, 2f, 0f)
                    .scale(0.5f, 0.5f, 0.5f)
                    .end()
                .transform(ItemDisplayContext.HEAD)
                    .rotation(0f, 180f, 0f)
                    .translation(0f, 13f, 7f)
                    .scale(1f, 1f, 1f)
                    .end()
                .transform(ItemDisplayContext.THIRD_PERSON_RIGHT_HAND)
                    .rotation(0f, 0f, 0f)
                    .translation(0f, 3f, 1f)
                    .scale(0.55f, 0.55f, 0.55f)
                    .end()
                .transform(ItemDisplayContext.FIRST_PERSON_RIGHT_HAND)
                    .rotation(0f, -90f, 25f)
                    .translation(1.13f, 3.2f, 1.13f)
                    .scale(0.68f, 0.68f, 0.68f)
                    .end()
                .transform(ItemDisplayContext.FIXED)
                    .rotation(0f, 180f, 0f)
                    .scale(1f, 1f, 1f)
                    .end()
                .end()

            return this
        }

        /**
         * Generates item models that simply tint a base texture.
         * */
        fun fromBase(source: Iterable<Supplier<Item>>, baseTexture: String, name: String, glowing: Boolean = false) {
            source.forEach { obj ->
                val item = obj.get()

                val baseTextureResource = modLoc("item/$baseTexture")

                if(glowing) {
                    getBuilder(item.itemID.path)
                        .loadGlowingTemplate(baseTextureResource)
                }
                else {
                    getBuilder(item.itemID.path)
                        .parent(getExistingFile(mcLoc("item/generated")))
                        .texture("layer0", baseTextureResource)
                }

                LOG.info("Registered {} model for {}", name, item.itemID)
            }
        }

        Eln2Tools.METAL_EQUIPMENT.forEach { equipment ->
            equipment.handheldItems.forEach { item ->
                val textureName = equipment.textureNames.getValue(item)

                singleTexture(item.get().itemID.path, mcLoc("item/handheld"), "layer0", modLoc("item/${textureName}_handle"))
                    .texture("layer${MetalEquipment.TOOL_METAL_LAYER}", modLoc("item/${textureName}_base"))
            }

            equipment.armor.forEach { item ->
                val textureName = equipment.textureNames.getValue(item)

                singleTexture(item.get().itemID.path, mcLoc("item/generated"), "layer0", modLoc("item/${textureName}_base"))
            }
        }

        fromBase(Eln2Ingredients.INGOTS.itemsForModelDatagen, "ingot_base", "ingot")
        fromBase(Eln2Ingredients.HOT_INGOTS.itemsForModelDatagen, "hot_ingot_base", "hot ingot", true)
        fromBase(Eln2Ingredients.PLATES.itemsForModelDatagen, "plate_base", "plate")
        fromBase(Eln2Ingredients.HOT_PLATES.itemsForModelDatagen, "hot_plate_base", "hot plate", true)
        fromBase(Eln2Ingredients.WIRES.itemsForModelDatagen, "wire_base", "wire")
        fromBase(Eln2Ingredients.DUSTS.itemsForModelDatagen, "dust_base", "dust")
    }
}
