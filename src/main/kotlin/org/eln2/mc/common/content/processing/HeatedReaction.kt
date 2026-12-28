package org.eln2.mc.common.content.processing

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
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
import org.eln2.mc.common.sounds.foundation.SoundInfo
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
    val charge: Item,
    val isPowered: Boolean,
    val isReacting: Boolean,
    val isBurningOff: Boolean
) {
    val hasCharge get() = charge != Items.AIR

    fun isCloseTo(other: HeatedReactionState) =
        charge == other.charge &&
            isPowered == other.isPowered &&
            isReacting == other.isReacting &&
            isBurningOff == other.isBurningOff &&
            progress.approxEq(other.progress, PROGRESS_TOLERANCE) &&
            temperature.approxEq(other.temperature, TEMPERATURE_TOLERANCE)

    companion object {
        private const val TEMPERATURE_TOLERANCE = 10.0
        private const val PROGRESS_TOLERANCE = 0.02

        val COLD = HeatedReactionState(!STANDARD_TEMPERATURE, 0.0, Items.AIR, false, false, false)

        fun serialize(state: HeatedReactionState, buffer: FriendlyByteBuf) {
            buffer.writeFloat(state.temperature.toFloat())
            buffer.writeFloat(state.progress.toFloat())
            buffer.writeId(BuiltInRegistries.ITEM, state.charge)
            buffer.writeBoolean(state.isPowered)
            buffer.writeBoolean(state.isReacting)
            buffer.writeBoolean(state.isBurningOff)
        }

        fun deserialize(buffer: FriendlyByteBuf) = HeatedReactionState(
            buffer.readFloat().toDouble(),
            buffer.readFloat().toDouble(),
            buffer.readById(BuiltInRegistries.ITEM)!!,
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
 * Holds its hot zone at the temperature of the [reaction], as long as the grid supplies enough power.
 * */
class ElectricHeaterCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    val options: ElectricHeaterOptions
) : RemoteControlledLoadCell(ci, electricalMap, signalMap, options.load) {
    @CrossThreadAccess @Volatile
    var reaction: ReactionConditions? = null

    @CrossThreadAccess @Volatile
    var temperature = STANDARD_TEMPERATURE

    private val absorbedPower: Double
        get() {
            val reaction = this.reaction
                ?: return 0.0

            return !reaction.absorbedPower * reaction.speed(temperature)
        }

    override val demandedPower: Double
        get() {
            val target = reaction?.middleTemperature
                ?: STANDARD_TEMPERATURE

            return (options.demandedPower(target, temperature) + absorbedPower)
                .coerceAtMost(!loadOptions.ratedPower * powerCommand)
        }

    override fun consume(energy: Double, dt: Double) {
        val loss = (!options.holdingPower(temperature) + absorbedPower) * dt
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

abstract class HeatedReactionBlock(lightLevel: Int) : LitCellMachineBlock<ElectricHeaterCell>(lightLevel)

/**
 * Heats its charge with electricity and lets it react while the temperature is inside the window of the recipe.
 * */
abstract class HeatedReactionBlockEntity(
    pos: BlockPos,
    state: BlockState,
    type: BlockEntityType<*>,
    val options: HeatedReactionOptions,
    recipeType: RecipeType<ReactingRecipe>
) : CellBlockEntity<ElectricHeaterCell>(pos, state, type),
    MachineBlockEntity,
    BulkPacketHandlerBlockEntity,
    HeatedMachine,
    ComponentDisplay
{
    private val process = ReactionProcess(this, recipeType, options.tankCapacity)

    @ServerOnly
    var sentState = HeatedReactionState.COLD
        private set

    val recipe get() = process.recipe
    val progress get() = process.progress
    val tanks get() = process.tanks
    val inventory get() = process.inventory

    var status = HeatedReactionStatus.NoCharge
        private set

    val menuData = ReactionMenuData()

    private val fluidLazy = LazyOptional.of { tanks.pipeHandler }
    private val itemLazy = LazyOptional.of { ReactionItemHandler(inventory) }

    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    @ClientOnly
    var state = HeatedReactionState.COLD
        private set

    /**
     * The item that shows in the open machine.
     * */
    protected open val visibleCharge: ItemStack get() = inventory.input

    @ClientOnly
    protected abstract val soundEvent: SoundEvent

    @ClientOnly
    private val sound = MachineSound(this, { soundEvent }) {
        when {
            this.state.isReacting -> SoundInfo(pitch = 1.0, volume = 0.8)
            this.state.isPowered -> SoundInfo(pitch = 0.92, volume = 0.35)
            else -> SoundInfo.QUIET
        }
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
        process.updateRecipe()

        val recipe = this.recipe
        val isReady = recipe != null && process.hasSpace

        cell.reaction = if (isReady) {
            recipe!!.conditions
        }
        else {
            null
        }

        status = evaluateStatus(recipe, isReady)

        if (status == HeatedReactionStatus.Reacting) {
            process.react(dt * recipe!!.conditions.speed(cell.temperature))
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

    @ServerOnly
    protected fun startOver() = process.startOver()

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

    private fun updateMenu() {
        menuData.temperature = cell.temperature
        menuData.drive = (!cell.inputPower / !options.heater.load.ratedPower).coerceIn(0.0, 1.0)
        menuData.status = status.ordinal
        process.updateMenu(menuData)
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
            visibleCharge.item,
            !cell.inputPower > POWERED_SHARE * !options.heater.load.ratedPower,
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
    override fun onDestroyed() = process.dropItems()

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<HeatedReactionState>(HeatedReactionState::deserialize) {
            state = it
        }
    }

    @ClientOnly
    override fun clientTick() = sound.tick()

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        process.save(pTag)
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        process.load(pTag)
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)
        builder.quantity(cell.temperature)
        builder.quantityInput(cell.inputPower)
        process.submitDisplay(builder)
    }

    companion object {
        private const val GLOWING_TEMPERATURE = 850.0
        private const val POWERED_SHARE = 0.01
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
