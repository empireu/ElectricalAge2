package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.SimpleContainerData
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.items.SlotItemHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.map
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.containers.ContainerHelper
import org.eln2.mc.common.containers.MyAbstractContainerScreen
import org.eln2.mc.common.containers.dropContents
import org.eln2.mc.common.content.PoweredMachine
import org.eln2.mc.common.content.modules.Eln2Metallurgy
import org.eln2.mc.common.fluids.foundation.DrainOnlyThermalFluidHandler
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridNode
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.extensions.constructMenuHelper2
import org.eln2.mc.extensions.getQuantity
import org.eln2.mc.extensions.putQuantity
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

//#region Model

/**
 * @param frozenResistance The resistance of the bed of coke that carries the current while the bath is solid.
 * @param decompositionPotential The part of the potential that splits the feed. The rest heats the bath.
 * */
data class MoltenSaltPotOptions(
    val ratedPotential: Quantity<Potential>,
    val frozenResistance: Quantity<Resistance>,
    val moltenResistance: Quantity<Resistance>,
    val decompositionPotential: Quantity<Potential>,
    val bath: MoltenBathOptions,
    val burstTemperature: Quantity<Temperature>,
    val tankCapacity: Double
) {
    val ratedCurrent: Quantity<Current>
        get() = Quantity((!ratedPotential - !decompositionPotential) / !moltenResistance)

    val ratedPower: Quantity<Power>
        get() = Quantity(!ratedPotential * !ratedCurrent)

    /**
     * The lowest potential that keeps the whole bath molten.
     * */
    val holdingPotential: Quantity<Potential>
        get() = potentialFor(bath.holdingPower)

    /**
     * The potential that slowly heats a bath with this [meltingTemperature] until the pot bursts.
     * */
    fun burstPotential(meltingTemperature: Quantity<Temperature>) =
        potentialFor(bath.loss(burstTemperature, meltingTemperature))

    private fun potentialFor(heating: Quantity<Power>) =
        Quantity<Potential>(!decompositionPotential + sqrt(!heating * !moltenResistance))

    fun duration(charge: Quantity<ElectricalCharge>) = Quantity<Time>(!charge / !ratedCurrent)
}

enum class MoltenSaltPotStatus(val translationKey: String) {
    NoSalt("no_salt"),
    NoAnode("no_anode"),
    NoFeed("no_feed"),
    OutputFull("output_full"),
    NoPower("no_power"),
    ReversedPolarity("reversed_polarity"),
    LowPotential("low_potential"),
    Melting("melting"),
    Overheating("overheating"),
    Working("working");

    val component: Component
        get() = Component.translatable("waila.$MODID.molten_salt_pot_status.$translationKey")
}

data class MoltenSaltPotState(
    val temperature: Double,
    val moltenFraction: Double,
    val anodeWear: Double,
    val hasSalt: Boolean,
    val hasAnode: Boolean,
    val isWorking: Boolean
) {
    fun isCloseTo(other: MoltenSaltPotState) =
        hasSalt == other.hasSalt &&
            hasAnode == other.hasAnode &&
            isWorking == other.isWorking &&
            anodeWear.approxEq(other.anodeWear, FRACTION_TOLERANCE) &&
            moltenFraction.approxEq(other.moltenFraction, FRACTION_TOLERANCE) &&
            temperature.approxEq(other.temperature, TEMPERATURE_TOLERANCE)

    companion object {
        private const val TEMPERATURE_TOLERANCE = 10.0
        private const val FRACTION_TOLERANCE = 0.02

        val EMPTY = MoltenSaltPotState(!STANDARD_TEMPERATURE, 0.0, 0.0, false, false, false)

        fun serialize(state: MoltenSaltPotState, buffer: FriendlyByteBuf) {
            buffer.writeFloat(state.temperature.toFloat())
            buffer.writeFloat(state.moltenFraction.toFloat())
            buffer.writeFloat(state.anodeWear.toFloat())
            buffer.writeBoolean(state.hasSalt)
            buffer.writeBoolean(state.hasAnode)
            buffer.writeBoolean(state.isWorking)
        }

        fun deserialize(buffer: FriendlyByteBuf) = MoltenSaltPotState(
            buffer.readFloat().toDouble(),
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
 * A pot for molten salt, which lies directly in the circuit. Several pots in series share the potential of a grid.
 * */
class MoltenSaltPotCell(
    ci: CellCreateInfo,
    override val electricalMap: PoleMap,
    val options: MoltenSaltPotOptions
) : Cell(ci), SidedElectricalMapped<MoltenSaltPotCell> {
    override val electricalSize = ElectricalSize.Standard

    @SimObject
    val electrical = PolarTerminalVRGObject(this, electricalMap).also {
        it.resistor.resistance = OPEN_RESISTANCE
    }

    @Node
    val grid = GridNode(this)

    val bath = MoltenBath(options.bath)

    @Behavior
    val explosion = ThermalBreakdownBehavior.create(options.burstTemperature, this) { bath.temperature }

    /**
     * Null while there is no salt.
     * */
    @CrossThreadAccess @Volatile
    var meltingTemperature: Quantity<Temperature>? = null

    @CrossThreadAccess @Volatile
    var hasAnode = false

    @CrossThreadAccess @Volatile
    var potential = Quantity<Potential>(0.0)
        private set

    @CrossThreadAccess @Volatile
    var current = Quantity<Current>(0.0)
        private set

    @CrossThreadAccess @Volatile
    var isGainingHeat = false
        private set

    @CrossThreadAccess
    private var charge = 0.0

    /**
     * Takes the charge that has split the feed since the last call. Only the molten part of the bath conducts it.
     * */
    @OnServerThread
    fun takeCharge(): Quantity<ElectricalCharge> {
        val result = charge

        charge = 0.0

        return Quantity(result)
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
        subscribers.addPost(this::simulationPost)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        bath.meltingTemperature = meltingTemperature

        val moltenFraction = bath.moltenFraction

        val resistance = if (meltingTemperature != null && hasAnode) {
            map(moltenFraction, 0.0, 1.0, !options.frozenResistance, !options.moltenResistance)
        }
        else {
            OPEN_RESISTANCE
        }

        if (!electrical.resistor.resistance.approxEq(resistance, resistance * RESISTANCE_TOLERANCE)) {
            electrical.resistor.resistance = resistance
        }

        // The bath only opposes a current, it never works like a battery.
        electrical.source.potential = min(
            !options.decompositionPotential * moltenFraction,
            max(!potential, 0.0)
        )
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        val current = -electrical.source.current
        val heating = Quantity<Power>(current * current * electrical.resistor.resistance)

        this.current = Quantity(current)
        potential = Quantity(electrical.source.potential + current * electrical.resistor.resistance)
        isGainingHeat = heating > bath.loss

        if (bath.heat > Quantity(0.0) || !heating > 0.0) {
            bath.step(heating, dt)
            setChanged()
        }

        charge += max(current, 0.0) * bath.moltenFraction * dt
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? PoweredMachine)?.update()
    }

    override fun saveCellData() = CompoundTag().also {
        it.putQuantity(HEAT, bath.heat)
    }

    override fun loadCellData(tag: CompoundTag) {
        bath.heat = tag.getQuantity(HEAT)
    }

    companion object {
        private const val HEAT = "heat"
        private const val OPEN_RESISTANCE = 1e8
        private const val RESISTANCE_TOLERANCE = 0.01
    }
}

//#endregion

//#region Block

class MoltenSaltPotBlock : LitCellMachineBlock<MoltenSaltPotCell>(12) {
    override fun getCellProvider() = Eln2Metallurgy.MOLTEN_SALT_POT_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = MoltenSaltPotBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        val options = Eln2Metallurgy.MOLTEN_SALT_POT_OPTIONS

        fun line(key: String, vararg arguments: Any) = pTooltip.add(
            Component.translatable("tooltip.$MODID.molten_salt_pot.$key", *arguments).withStyle(ChatFormatting.GRAY)
        )

        line("purpose")
        line("rating", options.ratedPotential.classify(), options.ratedCurrent.classify())
        line("series")
        line("sides")
    }

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult = pLevel.constructMenuHelper2<MoltenSaltPotBlockEntity>(
        pPos,
        pPlayer,
        name,
        ::createMoltenSaltPotMenu
    )
}

class MoltenSaltPotBlockEntity(pos: BlockPos, state: BlockState) :
    GridCellBlockEntity<MoltenSaltPotCell>(pos, state, Eln2Metallurgy.MOLTEN_SALT_POT_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<MoltenSaltPotBlockEntity>,
    MachineBlockEntity,
    PoweredMachine,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    val process = MoltenElectrolysisProcess(
        this,
        Eln2Metallurgy.MOLTEN_ELECTROLYSIS_RECIPE,
        Eln2Metallurgy.MOLTEN_SALT_POT_OPTIONS.tankCapacity
    ) { hasCell && cell.bath.heat > LOCKING_HEAT }

    val menuData = MoltenSaltPotMenuData()

    var status = MoltenSaltPotStatus.NoSalt
        private set

    private var sentState = MoltenSaltPotState.EMPTY

    private val fluidLazy = LazyOptional.of { DrainOnlyThermalFluidHandler(process.tank) }
    private val itemLazy = LazyOptional.of { process.inventory.pipeHandler }

    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Metallurgy.MOLTEN_SALT_POT_DELEGATE_MAP.value

    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    @ClientOnly
    var state = MoltenSaltPotState.EMPTY
        private set

    @ClientOnly
    private val sound = MachineSound(this, { Eln2Metallurgy.MOLTEN_SALT_POT_SOUND.get() }) {
        when {
            this.state.isWorking -> SoundInfo(pitch = 1.0, volume = 0.6)
            this.state.moltenFraction > 0.0 -> SoundInfo(pitch = 0.85, volume = 0.25)
            else -> SoundInfo.QUIET
        }
    }

    override fun createTerminals() {
        val categories = listOf(GridMaterialCategory.PowerGrid)

        defineCellBoxTerminalBB(
            0.0, 9.0, 6.6,
            1.4, 2.8, 2.8,
            highlightColor = MyColor.RED,
            categories = categories
        )

        defineCellBoxTerminalBB(
            14.6, 9.0, 6.6,
            1.4, 2.8, 2.8,
            highlightColor = MyColor.BLUE,
            categories = categories
        )
    }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> = when (cap) {
        ForgeCapabilities.FLUID_HANDLER -> fluidLazy.cast()
        ForgeCapabilities.ITEM_HANDLER -> itemLazy.cast()
        else -> super.getCapability(cap, side)
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fluidLazy.invalidate()
        itemLazy.invalidate()
    }

    private val gasTemperature: Quantity<Temperature>
        get() = Quantity(0.5 * (!cell.bath.temperature + !cell.environmentData.ambientTemperature))

    @OnServerThread
    override fun update() {
        process.updateRecipe()
        process.tank.coolDown(cell.environmentData.ambientTemperature, TICK_DURATION)

        val charge = cell.takeCharge()

        if (process.hasAnode && process.hasFeed && process.hasSpace) {
            process.electrolyze(charge, gasTemperature)
        }

        cell.meltingTemperature = process.recipe?.meltingTemperature
        cell.hasAnode = process.hasAnode
        status = evaluateStatus()

        updateMenu()
        updateLight()
        sendState()
    }

    private fun evaluateStatus(): MoltenSaltPotStatus {
        val recipe = process.recipe
            ?: return MoltenSaltPotStatus.NoSalt

        val isPowered = !cell.current > MIN_CURRENT

        return when {
            !process.hasAnode -> MoltenSaltPotStatus.NoAnode
            !cell.current < -MIN_CURRENT -> MoltenSaltPotStatus.ReversedPolarity
            cell.bath.temperature > recipe.meltingTemperature * OVERHEATING_RATIO -> MoltenSaltPotStatus.Overheating
            !isPowered -> MoltenSaltPotStatus.NoPower
            cell.bath.moltenFraction < WORKING_FRACTION && cell.isGainingHeat -> MoltenSaltPotStatus.Melting
            cell.bath.moltenFraction < WORKING_FRACTION -> MoltenSaltPotStatus.LowPotential
            !process.hasSpace -> MoltenSaltPotStatus.OutputFull
            !process.hasFeed -> MoltenSaltPotStatus.NoFeed
            else -> MoltenSaltPotStatus.Working
        }
    }

    private fun updateMenu() {
        menuData.temperature = cell.bath.temperature
        menuData.meltingTemperature = cell.meltingTemperature ?: Quantity(0.0)
        menuData.moltenFraction = cell.bath.moltenFraction
        menuData.progress = process.progress
        menuData.anodeWear = process.anodeWear
        menuData.potential = cell.potential
        menuData.current = cell.current
        menuData.status = status.ordinal
        menuData.product = process.tank.content.quantized()
    }

    private fun updateLight() {
        val isLit = process.recipe != null && !cell.bath.temperature > GLOWING_TEMPERATURE

        if (blockState.getValue(BlockStateProperties.LIT) != isLit) {
            level!!.setBlockAndUpdate(blockPos, blockState.setValue(BlockStateProperties.LIT, isLit))
        }
    }

    @ServerOnly
    private fun sendState() {
        val state = MoltenSaltPotState(
            !cell.bath.temperature,
            cell.bath.moltenFraction,
            process.anodeWear,
            process.recipe != null,
            process.hasAnode,
            status == MoltenSaltPotStatus.Working
        )

        if (!state.isCloseTo(sentState)) {
            sentState = state
            sendBulkPacket(MoltenSaltPotState::serialize, state)
        }
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendBulkPacket(MoltenSaltPotState::serialize, sentState)
        }

        return super.getUpdateTag()
    }

    @ServerOnly
    override fun onDestroyed() {
        process.inventory.dropContents(level!!, blockPos)
        destroyDelegates()
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<MoltenSaltPotState>(MoltenSaltPotState::deserialize) {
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
        builder.quantity(cell.bath.temperature)
        builder.translatePercent("molten", cell.bath.moltenFraction)
        builder.quantity(cell.potential)
        builder.quantity(cell.current)

        if (process.hasAnode && process.recipe!!.batchesPerAnode > 0) {
            builder.translatePercent("anode_left", 1.0 - process.anodeWear)
        }

        val product = process.tank.content

        if (!product.isEmpty) {
            builder.add(product.fluid.fluidType.description.copy().append(": ${process.tank.describeAmount()}"))
        }

        if (process.progress > 0.0) {
            builder.progress(process.progress)
        }
    }

    companion object {
        private const val TICK_DURATION = 1.0 / 20.0
        private const val MIN_CURRENT = 1.0
        private const val WORKING_FRACTION = 0.95
        private const val OVERHEATING_RATIO = 1.3
        private const val GLOWING_TEMPERATURE = 850.0
        private val LOCKING_HEAT = Quantity(150.0, KILO * JOULE)
    }
}

//#endregion

//#region Menu

class MoltenSaltPotMenuData : SimpleContainerData(11) {
    private fun getFraction(index: Int) = this.get(index) / RESOLUTION

    private fun setFraction(index: Int, value: Double) = this.set(index, (value * RESOLUTION).toInt())

    private fun getDecimal(index: Int) = this.get(index) / DECIMALS

    private fun setDecimal(index: Int, value: Double) =
        this.set(index, (value * DECIMALS).coerceIn(-MAX_DECIMAL, MAX_DECIMAL).toInt())

    var temperature: Quantity<Temperature>
        get() = Quantity(this.get(TEMPERATURE).toDouble(), KELVIN)
        set(value) { this.set(TEMPERATURE, (!value).toInt()) }

    /**
     * Zero while there is no salt.
     * */
    var meltingTemperature: Quantity<Temperature>
        get() = Quantity(this.get(MELTING_TEMPERATURE).toDouble(), KELVIN)
        set(value) { this.set(MELTING_TEMPERATURE, (!value).toInt()) }

    var moltenFraction: Double
        get() = getFraction(MOLTEN_FRACTION)
        set(value) = setFraction(MOLTEN_FRACTION, value)

    var progress: Double
        get() = getFraction(PROGRESS)
        set(value) = setFraction(PROGRESS, value)

    var anodeWear: Double
        get() = getFraction(ANODE_WEAR)
        set(value) = setFraction(ANODE_WEAR, value)

    var potential: Quantity<Potential>
        get() = Quantity(getDecimal(POTENTIAL), VOLT)
        set(value) = setDecimal(POTENTIAL, !value)

    var current: Quantity<Current>
        get() = Quantity(getDecimal(CURRENT), AMPERE)
        set(value) = setDecimal(CURRENT, !value)

    var status: Int
        get() = this.get(STATUS)
        set(value) { this.set(STATUS, value) }

    var product: FluidStack
        get() = FluidStack(BuiltInRegistries.FLUID.byId(this.get(PRODUCT)), this.get(PRODUCT_AMOUNT))
        set(value) {
            this.set(PRODUCT, BuiltInRegistries.FLUID.getId(value.fluid))
            this.set(PRODUCT_AMOUNT, value.amount)
        }

    companion object {
        private const val TEMPERATURE = 0
        private const val MELTING_TEMPERATURE = 1
        private const val MOLTEN_FRACTION = 2
        private const val PROGRESS = 3
        private const val ANODE_WEAR = 4
        private const val POTENTIAL = 5
        private const val CURRENT = 6
        private const val STATUS = 7
        private const val PRODUCT = 8
        private const val PRODUCT_AMOUNT = 9
        private const val RESOLUTION = 16384.0
        private const val DECIMALS = 10.0
        private const val MAX_DECIMAL = 32767.0
    }
}

class MoltenSaltPotMenu(
    pContainerId: Int,
    playerInventory: Inventory,
    inventory: MoltenSaltPotInventory,
    val data: MoltenSaltPotMenuData,
    private val access: ContainerLevelAccess
) : AbstractContainerMenu(Eln2Metallurgy.MOLTEN_SALT_POT_MENU.get(), pContainerId) {
    init {
        addSlot(SlotItemHandler(inventory, MoltenSaltPotInventory.SALT, 26, 18))
        addSlot(SlotItemHandler(inventory, MoltenSaltPotInventory.FEED, 62, 28))
        addSlot(SlotItemHandler(inventory, MoltenSaltPotInventory.ANODE, 26, 38))
        addSlot(SlotItemHandler(inventory, MoltenSaltPotInventory.OUTPUT, 122, 28))
        addDataSlots(data)
        ContainerHelper.addPlayerGrid(playerInventory, this::addSlot)
    }

    override fun quickMoveStack(pPlayer: Player, pIndex: Int) = ContainerHelper.quickMove(slots, pPlayer, pIndex)

    override fun stillValid(pPlayer: Player) =
        stillValid(access, pPlayer, Eln2Metallurgy.MOLTEN_SALT_POT_BLOCK.get())
}

@ServerOnly
fun createMoltenSaltPotMenu(entity: MoltenSaltPotBlockEntity, id: Int, playerInventory: Inventory) =
    MoltenSaltPotMenu(
        id,
        playerInventory,
        entity.process.inventory,
        entity.menuData,
        ContainerLevelAccess.create(entity.level!!, entity.blockPos)
    )

@ClientOnly
fun createMoltenSaltPotMenu(id: Int, playerInventory: Inventory): MoltenSaltPotMenu {
    val data = MoltenSaltPotMenuData()

    val inventory = MoltenSaltPotInventory(
        {
            MoltenElectrolysisProcess.recipes(
                playerInventory.player.level(),
                Eln2Metallurgy.MOLTEN_ELECTROLYSIS_RECIPE
            )
        },
        { data.moltenFraction > 0.0 }
    ) { }

    return MoltenSaltPotMenu(id, playerInventory, inventory, data, ContainerLevelAccess.NULL)
}

class MoltenSaltPotScreen(menu: MoltenSaltPotMenu, playerInventory: Inventory, title: Component) :
    MyAbstractContainerScreen<MoltenSaltPotMenu>(menu, playerInventory, title)
{
    private val options = Eln2Metallurgy.MOLTEN_SALT_POT_OPTIONS

    private fun temperatureHeight(temperature: Quantity<Temperature>) =
        map(!temperature, !STANDARD_TEMPERATURE, !options.burstTemperature, 0.0, GAUGE_HEIGHT.toDouble())
            .toInt()
            .coerceIn(0, GAUGE_HEIGHT)

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        blitHelper(pGuiGraphics, TEXTURE)
        renderTemperature(pGuiGraphics)
        renderProduct(pGuiGraphics)

        val data = menu.data

        renderBar(pGuiGraphics, CURRENT_Y, !data.current / (!options.ratedCurrent * CURRENT_RANGE), CURRENT_COLOR)
        renderBar(pGuiGraphics, MOLTEN_Y, data.moltenFraction, MOLTEN_COLOR)

        pGuiGraphics.fill(
            leftPos + BAR_X + (BAR_WIDTH / CURRENT_RANGE).toInt(), topPos + CURRENT_Y - 1,
            leftPos + BAR_X + (BAR_WIDTH / CURRENT_RANGE).toInt() + 1, topPos + CURRENT_Y + BAR_HEIGHT + 1,
            MARKER_COLOR
        )

        pGuiGraphics.blit(
            TEXTURE,
            leftPos + ARROW_X, topPos + ARROW_Y,
            FILL_U, ARROW_V,
            (data.progress * ARROW_WIDTH).toInt(), ARROW_HEIGHT
        )

        if (menu.slots[MoltenSaltPotInventory.ANODE].hasItem()) {
            val height = ((1.0 - data.anodeWear) * SLOT_SIZE).toInt()

            pGuiGraphics.fill(
                leftPos + ANODE_BAR_X, topPos + ANODE_BAR_Y + SLOT_SIZE - height,
                leftPos + ANODE_BAR_X + 2, topPos + ANODE_BAR_Y + SLOT_SIZE,
                ANODE_COLOR
            )
        }
    }

    private fun renderBar(graphics: GuiGraphics, y: Int, fraction: Double, color: Int) = graphics.fill(
        leftPos + BAR_X, topPos + y,
        leftPos + BAR_X + (fraction.coerceIn(0.0, 1.0) * BAR_WIDTH).toInt(), topPos + y + BAR_HEIGHT,
        color
    )

    private fun renderTemperature(graphics: GuiGraphics) {
        val left = leftPos + THERMOMETER_X
        val bottom = topPos + GAUGE_Y + GAUGE_HEIGHT
        val height = temperatureHeight(menu.data.temperature)

        graphics.blit(TEXTURE, left, bottom - height, FILL_U, GAUGE_HEIGHT - height, THERMOMETER_WIDTH, height)

        if (!menu.data.meltingTemperature > 0.0) {
            val marker = bottom - temperatureHeight(menu.data.meltingTemperature)

            graphics.fill(left - 1, marker, left + THERMOMETER_WIDTH + 1, marker + 1, MARKER_COLOR)
        }
    }

    private fun renderProduct(graphics: GuiGraphics) {
        val fluid = menu.data.product

        if (fluid.isEmpty) {
            return
        }

        val height = (fluid.amount * GAUGE_HEIGHT / options.tankCapacity).toInt().coerceIn(1, GAUGE_HEIGHT)
        val left = leftPos + TANK_X
        val bottom = topPos + GAUGE_Y + GAUGE_HEIGHT

        graphics.fill(
            left, bottom - height,
            left + TANK_WIDTH, bottom,
            IClientFluidTypeExtensions.of(fluid.fluid).tintColor or OPAQUE
        )
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) {
        super.renderLabels(pGuiGraphics, pMouseX, pMouseY)

        val status = MoltenSaltPotStatus.entries[menu.data.status].component
        val reading = "${menu.data.potential.classify()}  ${menu.data.current.classify()}"

        pGuiGraphics.drawString(font, status, STATUS_X, STATUS_Y, LABEL_COLOR, false)
        pGuiGraphics.drawString(font, reading, READING_RIGHT - font.width(reading), STATUS_Y, LABEL_COLOR, false)
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)

        val text = describe(pMouseX.toDouble(), pMouseY.toDouble())

        if (text.isNotEmpty()) {
            pGuiGraphics.renderComponentTooltip(font, text, pMouseX, pMouseY)
        }
    }

    private fun tooltip(key: String, vararg arguments: Any) =
        Component.translatable("tooltip.$MODID.molten_salt_pot.$key", *arguments)

    private fun describe(mouseX: Double, mouseY: Double): List<Component> {
        val data = menu.data

        fun isOverBar(y: Int) = isHovering(BAR_X, y, BAR_WIDTH, BAR_HEIGHT, mouseX, mouseY)

        return when {
            isHovering(THERMOMETER_X, GAUGE_Y, THERMOMETER_WIDTH, GAUGE_HEIGHT, mouseX, mouseY) ->
                describeTemperature()
            isHovering(TANK_X, GAUGE_Y, TANK_WIDTH, GAUGE_HEIGHT, mouseX, mouseY) -> describeProduct()
            isOverBar(CURRENT_Y) -> listOf(
                tooltip("current", data.current.classify(), options.ratedCurrent.classify()),
                tooltip("potential", options.holdingPotential.classify(), options.ratedPotential.classify())
                    .withStyle(ChatFormatting.GRAY)
            )
            isOverBar(MOLTEN_Y) -> listOf(tooltip("molten", (data.moltenFraction * 100.0).toInt()))
            isEmptySlot(MoltenSaltPotInventory.SALT, mouseX, mouseY) -> listOf(tooltip("salt_slot"))
            isEmptySlot(MoltenSaltPotInventory.FEED, mouseX, mouseY) -> listOf(tooltip("feed_slot"))
            isEmptySlot(MoltenSaltPotInventory.ANODE, mouseX, mouseY) -> listOf(tooltip("anode_slot"))
            else -> emptyList()
        }
    }

    private fun isEmptySlot(index: Int, mouseX: Double, mouseY: Double): Boolean {
        val slot = menu.slots[index]

        return !slot.hasItem() && menu.carried.isEmpty && isHovering(slot.x, slot.y, 16, 16, mouseX, mouseY)
    }

    private fun describeTemperature(): List<Component> {
        val temperature = Component.literal(menu.data.temperature.classify())

        if (!menu.data.meltingTemperature <= 0.0) {
            return listOf(temperature)
        }

        return listOf(
            temperature,
            tooltip("melting_temperature", menu.data.meltingTemperature.classify()).withStyle(ChatFormatting.GRAY)
        )
    }

    private fun describeProduct(): List<Component> {
        val fluid = menu.data.product

        if (fluid.isEmpty) {
            return listOf(Component.translatable("tooltip.$MODID.reaction.empty"))
        }

        return listOf(
            fluid.displayName,
            Component.literal("%d / %.0f mB".format(fluid.amount, options.tankCapacity)).withStyle(ChatFormatting.GRAY)
        )
    }

    companion object {
        private val TEXTURE = resource("textures/gui/container/molten_salt_pot.png")
        private const val OPAQUE = 0xFF000000.toInt()
        private const val FILL_U = 176
        private const val GAUGE_Y = 17
        private const val GAUGE_HEIGHT = 40
        private const val THERMOMETER_X = 10
        private const val THERMOMETER_WIDTH = 8
        private const val TANK_X = 151
        private const val TANK_WIDTH = 12
        private const val MARKER_COLOR = 0xFF202020.toInt()
        private const val BAR_X = 84
        private const val BAR_WIDTH = 28
        private const val BAR_HEIGHT = 3
        private const val CURRENT_Y = 45
        private const val CURRENT_COLOR = 0xFF4AA8F0.toInt()
        private const val CURRENT_RANGE = 1.5
        private const val MOLTEN_Y = 52
        private const val MOLTEN_COLOR = 0xFFFF8A2A.toInt()
        private const val ANODE_BAR_X = 45
        private const val ANODE_BAR_Y = 38
        private const val ANODE_COLOR = 0xFF303034.toInt()
        private const val SLOT_SIZE = 16
        private const val ARROW_X = 84
        private const val ARROW_Y = 28
        private const val ARROW_V = 42
        private const val ARROW_WIDTH = 28
        private const val ARROW_HEIGHT = 12
        private const val STATUS_X = 10
        private const val STATUS_Y = 64
        private const val READING_RIGHT = 166
        private const val LABEL_COLOR = 0x404040
    }
}

//#endregion

//#region Visual

class MoltenSaltPotBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: MoltenSaltPotBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<MoltenSaltPotBlockEntity>(ctx, blockEntity, partialTick) {
    private val anodes = createInstance(FlwModels.MOLTEN_SALT_POT_ANODES)
    private val solidCrust = createInstance(FlwModels.MOLTEN_SALT_POT_SOLID_CRUST)
    private val openCrust = createInstance(FlwModels.MOLTEN_SALT_POT_OPEN_CRUST)
    private val bath = createEffect(ctx, FlwModels.MOLTEN_SALT_POT_BATH, FlwMaterials.GLOWING)
    private val flames = MachineFlames(ctx, FLAMES, FLAME_SIZE)

    init {
        createInstance(FlwModels.MOLTEN_SALT_POT_BODY).toMachineFrame().setChanged()
        pose()
    }

    private fun TransformedInstance.showIf(isVisible: Boolean) = if (isVisible) {
        this.toMachineFrame()
    }
    else {
        this.setZeroTransform()
    }

    override fun pose() {
        val state = blockEntity.state
        val glow = HeatGlow.evaluate(state.temperature)
        val isOpen = state.hasSalt && state.moltenFraction > OPENING_FRACTION

        if (state.hasAnode) {
            anodes.toMachineFrame().translate(0.0, -state.anodeWear * ANODE_TRAVEL, 0.0).setChanged()
        }
        else {
            anodes.setZeroTransform().setChanged()
        }

        solidCrust.showIf(state.hasSalt && !isOpen).setChanged()
        openCrust.showIf(isOpen).setChanged()
        bath.showIf(isOpen).color(glow.x.toInt(), glow.y.toInt(), glow.z.toInt(), 0xFF).setChanged()
        flames.pose(level, state.isWorking) { it.toMachineFrame() }
    }

    override fun _delete() {
        super._delete()
        flames.delete()
        bath.delete()
    }

    companion object {
        private const val OPENING_FRACTION = 0.3
        private const val ANODE_TRAVEL = 2.0 / 16.0
        private const val FLAME_SIZE = 0.6

        private val FLAMES = listOf(
            Vec3(8.0, 12.4, -11.0), Vec3(8.2, 12.4, 2.4), Vec3(7.8, 12.4, 14.0), Vec3(8.0, 12.4, 26.6)
        )
    }
}

//#endregion
