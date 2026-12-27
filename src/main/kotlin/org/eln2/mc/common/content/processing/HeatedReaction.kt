package org.eln2.mc.common.content.processing

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.Containers
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.eln2.mc.*
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.LoadFault
import org.eln2.mc.common.content.RemoteControlledLoadCell
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.extensions.getQuantity
import org.eln2.mc.extensions.putQuantity
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList

//#region Model

data class ElectricHeaterOptions(
    val load: RemoteControlledLoadOptions,
    val heatCapacity: Quantity<HeatCapacity>,
    val leakage: Quantity<ThermalConductance>,
    val gain: Quantity<ThermalConductance>
) {
    fun holdingPower(temperature: Quantity<Temperature>) =
        Quantity<Power>(!leakage * (!temperature - !STANDARD_TEMPERATURE))

    fun demandedPower(target: Quantity<Temperature>, temperature: Quantity<Temperature>): Double {
        if (target <= STANDARD_TEMPERATURE) {
            return 0.0
        }

        return (!holdingPower(target) + !gain * (!target - !temperature)).coerceIn(0.0, !load.ratedPower)
    }
}

data class HeatedReactionOptions(val heater: ElectricHeaterOptions, val tankCapacity: Double)

enum class HeatedReactionStatus(val translationKey: String) {
    NoCharge("no_charge"),
    OutputFull("output_full"),
    SwitchedOff("switched_off"),
    NoPower("no_power"),
    ReversedPolarity("reversed_polarity"),
    Heating("heating"),
    TooHot("too_hot"),
    Lost("lost"),
    Reacting("reacting");

    val component: Component
        get() = Component.translatable("waila.$MODID.heated_reaction_status.$translationKey")

    companion object {
        fun of(fault: LoadFault) = when (fault) {
            LoadFault.SwitchedOff -> SwitchedOff
            LoadFault.NoPower -> NoPower
            LoadFault.ReversedPolarity -> ReversedPolarity
        }
    }
}

data class HeatedReactionState(
    val temperature: Double,
    val progress: Double,
    val hasCharge: Boolean,
    val isReacting: Boolean,
    val isBurningOff: Boolean
) {
    fun isCloseTo(other: HeatedReactionState) =
        hasCharge == other.hasCharge &&
            isReacting == other.isReacting &&
            isBurningOff == other.isBurningOff &&
            progress.approxEq(other.progress, PROGRESS_TOLERANCE) &&
            temperature.approxEq(other.temperature, TEMPERATURE_TOLERANCE)

    companion object {
        private const val TEMPERATURE_TOLERANCE = 10.0
        private const val PROGRESS_TOLERANCE = 0.02

        val COLD = HeatedReactionState(!STANDARD_TEMPERATURE, 0.0, false, false, false)

        fun serialize(state: HeatedReactionState, buffer: FriendlyByteBuf) {
            buffer.writeFloat(state.temperature.toFloat())
            buffer.writeFloat(state.progress.toFloat())
            buffer.writeBoolean(state.hasCharge)
            buffer.writeBoolean(state.isReacting)
            buffer.writeBoolean(state.isBurningOff)
        }

        fun deserialize(buffer: FriendlyByteBuf) = HeatedReactionState(
            buffer.readFloat().toDouble(),
            buffer.readFloat().toDouble(),
            buffer.readBoolean(),
            buffer.readBoolean(),
            buffer.readBoolean()
        )
    }
}

//#endregion

//#region Cell

/**
 * Implemented by the block entities of an [ElectricHeaterCell], which updates them after the simulation of every tick.
 * */
interface HeatedMachine {
    @OnServerThread
    fun update(dt: Double)
}

/**
 * Holds its hot zone at the [target] temperature, as long as the grid supplies enough power.
 * */
class ElectricHeaterCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    val options: ElectricHeaterOptions
) : RemoteControlledLoadCell(ci, electricalMap, signalMap, options.load) {
    @CrossThreadAccess @Volatile
    var target = STANDARD_TEMPERATURE

    @CrossThreadAccess @Volatile
    var temperature = STANDARD_TEMPERATURE

    override val demandedPower: Double
        get() = options.demandedPower(target, temperature).coerceAtMost(!loadOptions.ratedPower * powerCommand)

    override fun consume(energy: Double, dt: Double) {
        val loss = !options.holdingPower(temperature) * dt
        val change = (energy - loss) / !options.heatCapacity

        if (change.approxEq(0.0)) {
            return
        }

        temperature = Quantity(!temperature + change)
        setChanged()
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? HeatedMachine)?.update(dt)
    }

    override fun saveCellData() = CompoundTag().also {
        it.putQuantity(TEMPERATURE, temperature)
    }

    override fun loadCellData(tag: CompoundTag) {
        temperature = tag.getQuantity(TEMPERATURE)
    }

    companion object {
        private const val TEMPERATURE = "temperature"
    }
}

//#endregion

//#region Block

abstract class HeatedReactionBlock(lightLevel: Int) : UprightHorizontalDirectionCellBlock<ElectricHeaterCell>(
    eln2StandardBlockProperties().noOcclusion().lightLevel {
        if (it.getValue(BlockStateProperties.LIT)) {
            lightLevel
        }
        else {
            0
        }
    }
) {
    init {
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(pBuilder)
        pBuilder.add(BlockStateProperties.LIT)
    }

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (!pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { _, _, _, blockEntity ->
            (blockEntity as? HeatedReactionBlockEntity)?.clientTick()
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block) && !pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? HeatedReactionBlockEntity)?.onDestroyed()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

/**
 * Heats its charge with electricity and lets it react while the temperature is inside the window of the recipe.
 * */
abstract class HeatedReactionBlockEntity(
    pos: BlockPos,
    state: BlockState,
    type: BlockEntityType<*>,
    val options: HeatedReactionOptions,
    private val recipeType: RecipeType<ReactingRecipe>
) : CellBlockEntity<ElectricHeaterCell>(pos, state, type),
    BulkPacketHandlerBlockEntity,
    HeatedMachine,
    ComponentDisplay
{
    private var isChargeChanged = true
    private var recipeId: ResourceLocation? = null
    private var sentState = HeatedReactionState.COLD

    var recipe: ReactingRecipe? = null
        private set

    var progress = 0.0
        protected set

    var status = HeatedReactionStatus.NoCharge
        private set

    val tanks = ReactionTanks(options.tankCapacity, ::isIngredient, ::markChanged)
    val inventory = ReactionInventory({ recipes(level!!, recipeType) }, ::markChanged)
    val menuData = ReactionMenuData()

    private val fluidLazy = LazyOptional.of { tanks.pipeHandler }
    private val itemLazy = LazyOptional.of { ReactionItemHandler(inventory) }

    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    @ClientOnly
    var state = HeatedReactionState.COLD
        private set

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<HeatedReactionBlockEntity>? = null

    @ClientOnly
    protected abstract val soundEvent: SoundEvent

    private fun markChanged() {
        isChargeChanged = true
        setChanged()
    }

    private fun isIngredient(fluid: Fluid) = recipes(level!!, recipeType).any { recipe ->
        recipe.inputFluids.any { it.fluid == fluid }
    }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> = when {
        cap == ForgeCapabilities.FLUID_HANDLER && options.tankCapacity > 0.0 -> fluidLazy.cast()
        cap == ForgeCapabilities.ITEM_HANDLER -> itemLazy.cast()
        else -> super.getCapability(cap, side)
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fluidLazy.invalidate()
        itemLazy.invalidate()
    }

    @ServerOnly
    override fun update(dt: Double) {
        if (isChargeChanged) {
            isChargeChanged = false
            selectRecipe()
        }

        val recipe = this.recipe
        val isReady = recipe != null &&
            tanks.hasSpaceFor(recipe.outputFluids) &&
            inventory.hasSpaceFor(recipe.outputItem)

        cell.target = if (isReady) {
            recipe!!.conditions.middleTemperature
        }
        else {
            STANDARD_TEMPERATURE
        }

        status = evaluateStatus(recipe, isReady)

        if (status == HeatedReactionStatus.Reacting) {
            react(recipe!!, dt)
        }
        else if (progress > 0.0) {
            onInterrupted()
        }

        updateMenu()
        updateLight()
        sendState(recipe)
    }

    @ServerOnly
    protected open fun onInterrupted() { }

    private fun selectRecipe() {
        recipe = ReactingRecipe.select(recipes(level!!, recipeType), tanks, inventory)

        if (recipe?.recipeId != recipeId) {
            recipeId = recipe?.recipeId
            progress = 0.0
        }
    }

    protected open fun evaluateStatus(recipe: ReactingRecipe?, isReady: Boolean): HeatedReactionStatus {
        if (recipe == null) {
            return HeatedReactionStatus.NoCharge
        }

        if (!isReady) {
            return HeatedReactionStatus.OutputFull
        }

        val fault = cell.fault

        return when {
            cell.temperature > recipe.conditions.maxTemperature -> HeatedReactionStatus.TooHot
            cell.temperature >= recipe.conditions.minTemperature -> HeatedReactionStatus.Reacting
            fault != null -> HeatedReactionStatus.of(fault)
            else -> HeatedReactionStatus.Heating
        }
    }

    private fun react(recipe: ReactingRecipe, dt: Double) {
        progress += dt / !recipe.conditions.duration
        setChanged()

        if (progress >= 1.0) {
            progress = 0.0
            tanks.convert(recipe)
            inventory.convert(recipe)
        }
    }

    private fun updateMenu() {
        menuData.temperature = cell.temperature
        menuData.setWindow(recipe?.conditions)
        menuData.progress = progress
        menuData.drive = (!cell.inputPower / !options.heater.load.ratedPower).coerceIn(0.0, 1.0)
        menuData.status = status.ordinal
        tanks.contents.forEachIndexed { index, fluid -> menuData.setFluid(index, fluid.quantized()) }
    }

    private fun updateLight() {
        val isLit = !cell.temperature > GLOWING_TEMPERATURE

        if (blockState.getValue(BlockStateProperties.LIT) != isLit) {
            level!!.setBlockAndUpdate(blockPos, blockState.setValue(BlockStateProperties.LIT, isLit))
        }
    }

    @ServerOnly
    private fun sendState(recipe: ReactingRecipe?) {
        val isReacting = status == HeatedReactionStatus.Reacting

        val state = HeatedReactionState(
            !cell.temperature,
            progress,
            !inventory.input.isEmpty,
            isReacting,
            isReacting && recipe!!.inputFluids.any { it.fluid.isSame(Eln2ForgeFluids.HYDROGEN.get()) }
        )

        if (!state.isCloseTo(sentState)) {
            sentState = state
            sendBulkPacket(HeatedReactionState::serialize, state)
        }
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendBulkPacket(HeatedReactionState::serialize, sentState)
        }

        return super.getUpdateTag()
    }

    @ServerOnly
    open fun onDestroyed() {
        for (slot in 0 until inventory.slots) {
            Containers.dropItemStack(
                level!!,
                blockPos.x.toDouble(), blockPos.y.toDouble(), blockPos.z.toDouble(),
                inventory.getStackInSlot(slot)
            )
        }
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<HeatedReactionState>(HeatedReactionState::deserialize) {
            state = it
        }
    }

    @ClientOnly
    open fun clientTick() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(this, soundEvent).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = when {
                    state.isReacting -> SoundInfo(pitch = 1.0, volume = 0.8)
                    state.temperature > AUDIBLE_TEMPERATURE -> SoundInfo(pitch = 0.92, volume = 0.35)
                    else -> SoundInfo.QUIET
                }
            }

            sound.registerOnAudioManager()
        }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(INVENTORY, inventory.serializeNBT())
        pTag.put(TANKS, tanks.save())
        pTag.putDouble(PROGRESS, progress)

        recipeId?.also {
            pTag.putString(RECIPE, it.toString())
        }
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        inventory.deserializeNBT(pTag.getCompound(INVENTORY))
        tanks.load(pTag.getList(TANKS, Tag.TAG_COMPOUND.toInt()))
        progress = pTag.getDouble(PROGRESS)
        isChargeChanged = true

        if (pTag.contains(RECIPE)) {
            recipeId = ResourceLocation.parse(pTag.getString(RECIPE))
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)
        builder.quantity(cell.temperature)
        builder.quantityInput(cell.inputPower)

        tanks.contents.filter { !it.isEmpty }.forEach {
            builder.add(
                it.fluid.fluidType.description.copy()
                    .append(": %.0f / %.0f mB".format(it.amount, options.tankCapacity))
            )
        }

        if (progress > 0.0) {
            builder.progress(progress)
        }
    }

    companion object {
        private const val INVENTORY = "inventory"
        private const val TANKS = "tanks"
        private const val PROGRESS = "progress"
        private const val RECIPE = "recipe"
        private const val GLOWING_TEMPERATURE = 850.0
        private const val AUDIBLE_TEMPERATURE = 400.0

        fun recipes(level: Level, type: RecipeType<ReactingRecipe>): List<ReactingRecipe> =
            level.recipeManager.getAllRecipesFor(type)
    }
}

//#endregion

//#region Menu

class HeatedReactionScreen<M : ReactionMenu>(
    menu: M,
    playerInventory: Inventory,
    title: Component,
    options: ReactionScreenOptions,
    private val ratedPower: Quantity<Power>
) : ReactionScreen<M>(menu, playerInventory, title, options) {
    override val status get() = HeatedReactionStatus.entries[menu.data.status].component

    override val driveDescription: Component
        get() = Component.translatable(
            "tooltip.$MODID.reaction.power",
            (ratedPower * menu.data.drive).classify(),
            ratedPower.classify()
        )
}

//#endregion
