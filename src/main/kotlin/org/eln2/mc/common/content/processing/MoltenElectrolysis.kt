package org.eln2.mc.common.content.processing

import com.google.gson.JsonObject
import net.minecraft.advancements.Advancement
import net.minecraft.advancements.CriterionTriggerInstance
import net.minecraft.data.recipes.FinishedRecipe
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.GsonHelper
import net.minecraft.world.SimpleContainer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.item.crafting.RecipeSerializer
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.item.crafting.ShapedRecipe
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemHandlerHelper
import net.minecraftforge.items.ItemStackHandler
import net.minecraftforge.registries.ForgeRegistries
import org.ageseries.libage.data.*
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.eln2.mc.LOG
import org.eln2.mc.ServerOnly
import org.eln2.mc.common.containers.AutomationItemHandler
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.ThermalFluidTank
import org.eln2.mc.common.fluids.foundation.fractional
import org.eln2.mc.common.recipes.RecipeRegistry
import org.eln2.mc.common.recipes.foundation.*
import org.eln2.mc.extensions.asFluidStack
import org.eln2.mc.extensions.eln2Unlock
import java.util.function.Consumer
import kotlin.math.pow

//#region Bath

/**
 * @param holdingPower The heat that a bath loses at its melting temperature.
 * @param meltingHeat The heat that melts the whole bath once it has reached its melting temperature.
 * */
data class MoltenBathOptions(
    val holdingPower: Quantity<Power>,
    val heatCapacity: Quantity<HeatCapacity>,
    val meltingHeat: Quantity<Energy>
) {
    /**
     * The heat that a bath loses. It rises steeply, so a bath that gets a bit more power only gets a bit hotter.
     * */
    fun loss(temperature: Quantity<Temperature>, meltingTemperature: Quantity<Temperature>): Quantity<Power> {
        val surroundings = (!STANDARD_TEMPERATURE).pow(4)

        return Quantity(
            !holdingPower * ((!temperature).pow(4) - surroundings) / ((!meltingTemperature).pow(4) - surroundings)
        )
    }
}

/**
 * A bath of salt that keeps its temperature while it melts or freezes.
 * */
class MoltenBath(private val options: MoltenBathOptions) {
    /**
     * The heat that is stored above the temperature of the surroundings.
     * */
    var heat = Quantity<Energy>(0.0)

    /**
     * Null while there is no salt.
     * */
    var meltingTemperature: Quantity<Temperature>? = null

    private val heatOfMeltingPoint: Double
        get() {
            val meltingTemperature = this.meltingTemperature
                ?: return Double.POSITIVE_INFINITY

            return (!meltingTemperature - !STANDARD_TEMPERATURE) * !options.heatCapacity
        }

    /**
     * The part of the bath that is liquid, from 0 to 1.
     * */
    val moltenFraction: Double
        get() = ((!heat - heatOfMeltingPoint) / !options.meltingHeat).coerceIn(0.0, 1.0)

    val temperature: Quantity<Temperature>
        get() {
            val sensibleHeat = !heat - (!heat - heatOfMeltingPoint).coerceIn(0.0, !options.meltingHeat)

            return Quantity(!STANDARD_TEMPERATURE + sensibleHeat / !options.heatCapacity)
        }

    val loss: Quantity<Power>
        get() = options.loss(temperature, meltingTemperature ?: DEFAULT_MELTING_TEMPERATURE)

    fun step(heating: Quantity<Power>, dt: Double) {
        heat = Quantity((!heat + (!heating - !loss) * dt).coerceAtLeast(0.0))
    }

    fun meltCompletely() {
        checkNotNull(meltingTemperature) {
            "There is no salt that could melt"
        }

        heat = Quantity(heatOfMeltingPoint + !options.meltingHeat)
    }

    companion object {
        private val DEFAULT_MELTING_TEMPERATURE = Quantity(1000.0, KELVIN)
    }
}

//#endregion

//#region Recipe

/**
 * Splits a feed that is dissolved in a bath of molten [salt].
 * @param salt The bath, which isn't used up. A salt can only be used by one recipe.
 * @param batchesPerAnode The number of batches after which an anode is used up, or 0 if it lasts forever.
 * @param charge The electric charge that flows through the bath for one batch.
 * */
class MoltenElectrolysisRecipe(
    override val recipeSerializer: Serializer,
    override val recipeId: ResourceLocation,
    val salt: Ingredient,
    val saltCount: Int,
    val feed: Ingredient,
    val feedCount: Int,
    val anode: Ingredient,
    val batchesPerAnode: Int,
    val outputItem: ItemStack,
    val outputFluid: FluidStack,
    val meltingTemperature: Quantity<Temperature>,
    val charge: Quantity<ElectricalCharge>
) : Eln2CustomRecipe<MoltenElectrolysisRecipe>, Eln2NonStandardRecipe {
    override fun matches(pContainer: SimpleContainer, pLevel: Level) = false

    fun hasSalt(stack: ItemStack) = salt.test(stack) && stack.count >= saltCount

    fun hasFeed(stack: ItemStack) = feed.test(stack) && stack.count >= feedCount

    class Builder(val recipe: RecipeType<MoltenElectrolysisRecipe>) {
        var salt: Ingredient = Ingredient.EMPTY
        var saltCount = 0
        var feed: Ingredient = Ingredient.EMPTY
        var feedCount = 0
        var anode: Ingredient = Ingredient.EMPTY
        var batchesPerAnode = 0
        var outputItem: ItemStack = ItemStack.EMPTY
        var outputFluid: FluidStack = FluidStack.EMPTY
        var meltingTemperature: Quantity<Temperature>? = null
        var charge: Quantity<ElectricalCharge>? = null
        val advancement: Advancement.Builder = Advancement.Builder.advancement()

        fun withSalt(ingredient: Ingredient, count: Int, meltingTemperature: Quantity<Temperature>) = this.also {
            salt = ingredient
            saltCount = count
            this.meltingTemperature = meltingTemperature
        }

        fun withFeed(ingredient: Ingredient, count: Int) = this.also {
            feed = ingredient
            feedCount = count
        }

        fun withAnode(ingredient: Ingredient, batches: Int = 0) = this.also {
            anode = ingredient
            batchesPerAnode = batches
        }

        fun withOutput(stack: ItemStack) = this.also { outputItem = stack }

        fun withOutput(fluid: FluidStack) = this.also { outputFluid = fluid }

        fun withCharge(charge: Quantity<ElectricalCharge>) = this.also { this.charge = charge }

        fun unlockedBy(name: String, trigger: CriterionTriggerInstance) = this.also {
            advancement.addCriterion(name, trigger)
        }

        fun save(consumer: Consumer<FinishedRecipe?>, id: ResourceLocation) {
            check(!salt.isEmpty && !feed.isEmpty && !anode.isEmpty) { "Molten electrolysis recipe $id lacks an input" }
            check(!outputItem.isEmpty) { "Molten electrolysis recipe $id has no output" }
            checkNotNull(meltingTemperature) { "Molten electrolysis recipe $id has no melting temperature" }
            checkNotNull(charge) { "Molten electrolysis recipe $id has no charge" }

            if (advancement.criteria.isEmpty()) {
                LOG.error("No criterion for molten electrolysis recipe $id")
            }
            else {
                advancement.eln2Unlock(id)
            }

            consumer.accept(Result(this, id))
        }

        class Result(val parent: Builder, val recipeId: ResourceLocation) : Eln2FinishedRecipe {
            override fun serializeRecipeData(json: JsonObject) {
                json.add(SALT, parent.salt.toJson())
                json.addProperty(SALT_COUNT, parent.saltCount)
                json.add(FEED, parent.feed.toJson())
                json.addProperty(FEED_COUNT, parent.feedCount)
                json.add(ANODE, parent.anode.toJson())
                json.addProperty(BATCHES_PER_ANODE, parent.batchesPerAnode)

                json.add(OUTPUT_ITEM, JsonObject().also {
                    it.addProperty("item", ForgeRegistries.ITEMS.getKey(parent.outputItem.item)!!.toString())
                    it.addProperty("count", parent.outputItem.count)
                })

                if (!parent.outputFluid.isEmpty) {
                    json.add(OUTPUT_FLUID, JsonObject().also {
                        it.addProperty("fluid", ForgeRegistries.FLUIDS.getKey(parent.outputFluid.fluid)!!.toString())
                        it.addProperty("amount", parent.outputFluid.amount)
                    })
                }

                json.addProperty(MELTING_TEMPERATURE, !parent.meltingTemperature!!)
                json.addProperty(CHARGE, !parent.charge!!)
            }

            override fun getId(): ResourceLocation = recipeId

            override fun getType(): RecipeSerializer<*> = RecipeRegistry.getRecipeSerializer(parent.recipe)!!.get()

            override fun serializeAdvancement(): JsonObject = parent.advancement.serializeToJson()
        }
    }

    class Serializer(
        override val recipeType: RecipeType<MoltenElectrolysisRecipe>
    ) : Eln2RecipeSerializer<MoltenElectrolysisRecipe> {
        override fun fromJson(pRecipeId: ResourceLocation, pSerializedRecipe: JsonObject) = MoltenElectrolysisRecipe(
            this,
            pRecipeId,
            Ingredient.fromJson(pSerializedRecipe.get(SALT)),
            GsonHelper.getAsInt(pSerializedRecipe, SALT_COUNT),
            Ingredient.fromJson(pSerializedRecipe.get(FEED)),
            GsonHelper.getAsInt(pSerializedRecipe, FEED_COUNT),
            Ingredient.fromJson(pSerializedRecipe.get(ANODE)),
            GsonHelper.getAsInt(pSerializedRecipe, BATCHES_PER_ANODE, 0),
            ShapedRecipe.itemStackFromJson(GsonHelper.getAsJsonObject(pSerializedRecipe, OUTPUT_ITEM)),
            if (pSerializedRecipe.has(OUTPUT_FLUID)) {
                GsonHelper.getAsJsonObject(pSerializedRecipe, OUTPUT_FLUID).asFluidStack()
            }
            else {
                FluidStack.EMPTY
            },
            Quantity(GsonHelper.getAsDouble(pSerializedRecipe, MELTING_TEMPERATURE), KELVIN),
            Quantity(GsonHelper.getAsDouble(pSerializedRecipe, CHARGE), COULOMB)
        )

        override fun fromNetwork(pRecipeId: ResourceLocation, pBuffer: FriendlyByteBuf) = MoltenElectrolysisRecipe(
            this,
            pRecipeId,
            Ingredient.fromNetwork(pBuffer),
            pBuffer.readInt(),
            Ingredient.fromNetwork(pBuffer),
            pBuffer.readInt(),
            Ingredient.fromNetwork(pBuffer),
            pBuffer.readInt(),
            pBuffer.readItem(),
            pBuffer.readFluidStack(),
            Quantity(pBuffer.readDouble(), KELVIN),
            Quantity(pBuffer.readDouble(), COULOMB)
        )

        override fun toNetwork(pBuffer: FriendlyByteBuf, pRecipe: MoltenElectrolysisRecipe) {
            pRecipe.salt.toNetwork(pBuffer)
            pBuffer.writeInt(pRecipe.saltCount)
            pRecipe.feed.toNetwork(pBuffer)
            pBuffer.writeInt(pRecipe.feedCount)
            pRecipe.anode.toNetwork(pBuffer)
            pBuffer.writeInt(pRecipe.batchesPerAnode)
            pBuffer.writeItem(pRecipe.outputItem)
            pBuffer.writeFluidStack(pRecipe.outputFluid)
            pBuffer.writeDouble(!pRecipe.meltingTemperature)
            pBuffer.writeDouble(!pRecipe.charge)
        }
    }

    companion object {
        private const val SALT = "salt"
        private const val SALT_COUNT = "saltCount"
        private const val FEED = "feed"
        private const val FEED_COUNT = "feedCount"
        private const val ANODE = "anode"
        private const val BATCHES_PER_ANODE = "batchesPerAnode"
        private const val OUTPUT_ITEM = "outputItem"
        private const val OUTPUT_FLUID = "outputFluid"
        private const val MELTING_TEMPERATURE = "meltingTemperature"
        private const val CHARGE = "charge"
    }
}

//#endregion

//#region Process

/**
 * The salt, the feed and the products of a pot, and the progress of the current batch.
 * */
class MoltenElectrolysisProcess(
    private val blockEntity: BlockEntity,
    private val recipeType: RecipeType<MoltenElectrolysisRecipe>,
    tankCapacity: Double,
    isSaltLocked: () -> Boolean
) {
    private var isChargeChanged = true

    /**
     * The recipe of the salt that is in the pot, even if there is no feed.
     * */
    var recipe: MoltenElectrolysisRecipe? = null
        private set

    var progress = 0.0
        private set

    /**
     * The worn part of the first anode, from 0 to 1.
     * */
    var anodeWear = 0.0
        private set

    val inventory = MoltenSaltPotInventory({ recipes(blockEntity.level!!, recipeType) }, isSaltLocked, ::markChanged)

    val tank = ThermalFluidTank(tankCapacity, { true }, blockEntity::setChanged)

    val hasAnode get() = recipe?.anode?.test(inventory.anode) == true
    val hasFeed get() = recipe?.hasFeed(inventory.feed) == true

    val hasSpace: Boolean
        get() {
            val recipe = this.recipe
                ?: return true

            return inventory.hasSpaceFor(recipe.outputItem) && hasSpaceFor(recipe.outputFluid)
        }

    private fun hasSpaceFor(fluid: FluidStack): Boolean {
        if (fluid.isEmpty) {
            return true
        }

        val accepted = tank.fillFractional(fluid.fractional(), IFluidHandler.FluidAction.SIMULATE)

        return accepted + FractionalFluidStack.EPSILON >= fluid.amount
    }

    private fun markChanged() {
        isChargeChanged = true
        blockEntity.setChanged()
    }

    @ServerOnly
    fun updateRecipe() {
        if (!isChargeChanged) {
            return
        }

        isChargeChanged = false

        val selected = recipes(blockEntity.level!!, recipeType).firstOrNull { it.hasSalt(inventory.salt) }

        if (selected?.recipeId != recipe?.recipeId && recipe != null) {
            progress = 0.0
        }

        recipe = selected
    }

    /**
     * Splits as much feed as the [charge] is enough for.
     * */
    @ServerOnly
    fun electrolyze(charge: Quantity<ElectricalCharge>, gasTemperature: Quantity<Temperature>) {
        val recipe = checkNotNull(this.recipe) {
            "There is no salt in the pot"
        }

        if (!charge <= 0.0) {
            return
        }

        progress += !charge / !recipe.charge
        blockEntity.setChanged()

        if (progress < 1.0) {
            return
        }

        progress = 0.0
        inventory.convert(recipe)

        if (!recipe.outputFluid.isEmpty) {
            tank.fillThermal(
                recipe.outputFluid.fractional(),
                OptionalDouble.wrap(!gasTemperature),
                IFluidHandler.FluidAction.EXECUTE
            )
        }

        wearAnode(recipe)
    }

    private fun wearAnode(recipe: MoltenElectrolysisRecipe) {
        if (recipe.batchesPerAnode <= 0) {
            return
        }

        anodeWear += 1.0 / recipe.batchesPerAnode

        if (anodeWear + FractionalFluidStack.EPSILON >= 1.0) {
            anodeWear = 0.0
            inventory.removeAnode()
        }
    }

    fun save(tag: CompoundTag) {
        tag.put(INVENTORY, inventory.serializeNBT())
        tag.put(TANK, tank.toNbt())
        tag.putDouble(PROGRESS, progress)
        tag.putDouble(ANODE_WEAR, anodeWear)
    }

    fun load(tag: CompoundTag) {
        inventory.deserializeNBT(tag.getCompound(INVENTORY))
        tank.loadNbt(tag.getCompound(TANK))
        progress = tag.getDouble(PROGRESS)
        anodeWear = tag.getDouble(ANODE_WEAR)
        isChargeChanged = true
    }

    companion object {
        private const val INVENTORY = "inventory"
        private const val TANK = "tank"
        private const val PROGRESS = "progress"
        private const val ANODE_WEAR = "anodeWear"

        fun recipes(level: Level, type: RecipeType<MoltenElectrolysisRecipe>): List<MoltenElectrolysisRecipe> =
            level.recipeManager.getAllRecipesFor(type)
    }
}

/**
 * @param isSaltLocked True while the salt is too hot to be taken out.
 * */
class MoltenSaltPotInventory(
    private val recipes: () -> List<MoltenElectrolysisRecipe>,
    private val isSaltLocked: () -> Boolean,
    private val onChanged: () -> Unit
) : ItemStackHandler(4) {
    val salt: ItemStack get() = getStackInSlot(SALT)
    val feed: ItemStack get() = getStackInSlot(FEED)
    val anode: ItemStack get() = getStackInSlot(ANODE)

    /**
     * Pipes and hoppers fill the bath first and only take out products.
     * */
    val pipeHandler: IItemHandler = AutomationItemHandler(this) { it == OUTPUT }

    override fun onContentsChanged(slot: Int) = onChanged()

    override fun isItemValid(slot: Int, stack: ItemStack) = when (slot) {
        SALT -> recipes().any { it.salt.test(stack) }
        FEED -> recipes().any { it.feed.test(stack) }
        ANODE -> recipes().any { it.anode.test(stack) }
        else -> false
    }

    override fun getSlotLimit(slot: Int) = if (slot == SALT) {
        recipes().maxOfOrNull { it.saltCount } ?: 1
    }
    else {
        super.getSlotLimit(slot)
    }

    override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack =
        if (slot == SALT && isSaltLocked()) {
            ItemStack.EMPTY
        }
        else {
            super.extractItem(slot, amount, simulate)
        }

    fun hasSpaceFor(product: ItemStack): Boolean {
        val current = getStackInSlot(OUTPUT)

        return current.isEmpty || (ItemHandlerHelper.canItemStacksStack(current, product) &&
            current.count + product.count <= current.maxStackSize)
    }

    fun convert(recipe: MoltenElectrolysisRecipe) {
        extractItem(FEED, recipe.feedCount, false)

        val product = recipe.outputItem.copy()

        product.grow(getStackInSlot(OUTPUT).count)
        setStackInSlot(OUTPUT, product)
    }

    fun removeAnode() {
        extractItem(ANODE, 1, false)
    }

    companion object {
        const val SALT = 0
        const val FEED = 1
        const val ANODE = 2
        const val OUTPUT = 3
    }
}

//#endregion
