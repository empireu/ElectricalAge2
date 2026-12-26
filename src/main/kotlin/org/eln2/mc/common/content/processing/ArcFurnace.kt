@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content.processing

import com.google.common.util.concurrent.AtomicDouble
import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.SimpleContainer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.SimpleContainerData
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemHandlerHelper
import net.minecraftforge.items.ItemStackHandler
import net.minecraftforge.items.SlotItemHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.map
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.ageseries.libage.sim.Simulator
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.ElectricArc
import org.eln2.mc.client.render.foundation.ElectricArcRenderer
import org.eln2.mc.client.render.foundation.ElectricArcs
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.containers.ContainerHelper
import org.eln2.mc.common.containers.MyAbstractContainerScreen
import org.eln2.mc.common.content.InternallyHeated
import org.eln2.mc.common.content.LoadFault
import org.eln2.mc.common.content.RemoteControlledLoadCell
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.recipes.foundation.applyRecipeWeighted
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.constructMenuHelper2
import org.eln2.mc.extensions.minus
import org.eln2.mc.extensions.plus
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

//#region Model

data class ArcFurnaceOptions(
    val load: RemoteControlledLoadOptions,
    val hearth: ThermalMassDefinition,
    val insulation: ConnectionParameters,
    val workingTemperature: Quantity<Temperature>,
    val electrodeLife: Quantity<Energy>
) {
    fun meltEnergy(recipe: AlloyingRecipe) = Quantity<Energy>(!load.ratedPower * recipe.duration / TICKS_PER_SECOND)

    companion object {
        private const val TICKS_PER_SECOND = 20.0
    }
}

enum class ArcFurnaceStatus(val translationKey: String) {
    NoElectrodes("no_electrodes"),
    NoCharge("no_charge"),
    OutputFull("output_full"),
    SwitchedOff("switched_off"),
    NoPower("no_power"),
    ReversedPolarity("reversed_polarity"),
    Heating("heating"),
    Melting("melting");

    val component: Component get() = Component.translatable("waila.$MODID.arc_furnace_status.$translationKey")

    companion object {
        fun of(fault: LoadFault) = when (fault) {
            LoadFault.SwitchedOff -> SwitchedOff
            LoadFault.NoPower -> NoPower
            LoadFault.ReversedPolarity -> ReversedPolarity
        }
    }
}

data class ArcFurnaceState(val temperature: Quantity<Temperature>, val isArcing: Boolean) {
    fun isCloseTo(other: ArcFurnaceState) =
        isArcing == other.isArcing && (!temperature).approxEq(!other.temperature, TOLERANCE)

    companion object {
        private const val TOLERANCE = 10.0

        val COLD = ArcFurnaceState(STANDARD_TEMPERATURE, false)

        fun serialize(state: ArcFurnaceState, buffer: FriendlyByteBuf) {
            buffer.writeFloat((!state.temperature).toFloat())
            buffer.writeBoolean(state.isArcing)
        }

        fun deserialize(buffer: FriendlyByteBuf) = ArcFurnaceState(
            Quantity(buffer.readFloat().toDouble(), KELVIN),
            buffer.readBoolean()
        )
    }
}

//#endregion

//#region Cell

class ArcFurnaceCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    val options: ArcFurnaceOptions
) : RemoteControlledLoadCell(ci, electricalMap, signalMap, options.load), InternallyHeated {
    val hearth = options.hearth().also {
        environmentData.loadTemperature(it)
    }

    override val internalTemperature get() = hearth.temperature

    private val environmentSimulator = Simulator().also {
        it.add(hearth)
        environmentData.connect(it, options.insulation, hearth)
    }

    @CrossThreadAccess
    var requiredEnergy = Quantity<Energy>(0.0)

    @CrossThreadAccess
    var absorbedEnergy = Quantity<Energy>(0.0)
        private set

    @CrossThreadAccess
    private val arcEnergy = AtomicDouble()

    val isCharged get() = !requiredEnergy > 0.0
    val isMolten get() = isCharged && absorbedEnergy >= requiredEnergy

    val progress: Double
        get() = if (isCharged) {
            (!absorbedEnergy / !requiredEnergy).coerceIn(0.0, 1.0)
        }
        else {
            0.0
        }

    override val demandedPower: Double
        get() = if (isCharged && !isMolten) {
            !loadOptions.ratedPower * powerCommand
        }
        else {
            0.0
        }

    override fun consume(energy: Double, dt: Double) {
        hearth.energy = Quantity(!hearth.energy + energy)
        arcEnergy.addAndGet(energy)
        environmentSimulator.step(dt)

        if (isCharged && !isMolten) {
            melt()
        }
    }

    private fun melt() {
        val surplus = !hearth.energy * (1.0 - !options.workingTemperature / !hearth.temperature)

        if (surplus <= 0.0) {
            return
        }

        hearth.temperature = options.workingTemperature
        absorbedEnergy = Quantity(min(!absorbedEnergy + surplus, !requiredEnergy))
    }

    @OnServerThread
    fun discardMelt() {
        absorbedEnergy = Quantity(0.0)
    }

    @OnServerThread
    fun takeArcEnergy() = arcEnergy.getAndSet(0.0)

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? ArcFurnaceBlockEntity)?.update()
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(TEMPERATURE, !hearth.temperature)
        it.putDouble(ABSORBED_ENERGY, !absorbedEnergy)
    }

    override fun loadCellData(tag: CompoundTag) {
        hearth.temperature = Quantity(tag.getDouble(TEMPERATURE), KELVIN)
        absorbedEnergy = Quantity(tag.getDouble(ABSORBED_ENERGY))
    }

    companion object {
        private const val TEMPERATURE = "temperature"
        private const val ABSORBED_ENERGY = "absorbedEnergy"
    }
}

//#endregion

//#region Inventory

class ArcFurnaceInventory(private val onChanged: () -> Unit) : ItemStackHandler(SLOT_COUNT) {
    val hasElectrodes get() = ELECTRODE_SLOTS.all { !getStackInSlot(it).isEmpty }
    val inputs get() = INPUT_SLOTS.map { getStackInSlot(it) }

    override fun isItemValid(slot: Int, stack: ItemStack) = when (slot) {
        in INPUT_SLOTS -> !isElectrode(stack)
        in ELECTRODE_SLOTS -> isElectrode(stack)
        else -> false
    }

    override fun getSlotLimit(slot: Int) = if (slot in ELECTRODE_SLOTS) {
        1
    }
    else {
        super.getSlotLimit(slot)
    }

    override fun onContentsChanged(slot: Int) = onChanged()

    fun createContainer(): SimpleContainer {
        val container = SimpleContainer(INPUT_SLOTS.count())

        inputs.forEachIndexed { index, stack ->
            container.setItem(index, stack.copy())
        }

        return container
    }

    fun hasSpaceFor(product: ItemStack): Boolean {
        val current = getStackInSlot(OUTPUT_SLOT)

        return current.isEmpty || (ItemHandlerHelper.canItemStacksStack(current, product) &&
            current.count + product.count <= current.maxStackSize)
    }

    fun convert(recipe: AlloyingRecipe) {
        check(inputs.applyRecipeWeighted(recipe.inputItems, true))

        val current = getStackInSlot(OUTPUT_SLOT)
        val product = recipe.output.copy()

        product.grow(current.count)
        setStackInSlot(OUTPUT_SLOT, product)
    }

    fun removeElectrode() {
        val slot = ELECTRODE_SLOTS.lastOrNull { !getStackInSlot(it).isEmpty }
            ?: return

        setStackInSlot(slot, ItemStack.EMPTY)
    }

    companion object {
        val INPUT_SLOTS = 0..3
        val ELECTRODE_SLOTS = 4..6
        const val OUTPUT_SLOT = 7
        const val SLOT_COUNT = 8

        fun isElectrode(stack: ItemStack) = stack.`is`(Eln2Processing.GRAPHITE_ELECTRODE.get())
    }
}

class ArcFurnaceItemHandler(
    private val inventory: ArcFurnaceInventory,
    private val isIngredient: (ItemStack) -> Boolean
) : IItemHandler {
    override fun getSlots() = inventory.slots

    override fun getStackInSlot(slot: Int): ItemStack = inventory.getStackInSlot(slot)

    override fun getSlotLimit(slot: Int) = inventory.getSlotLimit(slot)

    override fun isItemValid(slot: Int, stack: ItemStack): Boolean {
        if (!inventory.isItemValid(slot, stack)) {
            return false
        }

        if (slot !in ArcFurnaceInventory.INPUT_SLOTS) {
            return true
        }

        val isElsewhere = ArcFurnaceInventory.INPUT_SLOTS.any {
            it != slot && ItemStack.isSameItem(inventory.getStackInSlot(it), stack)
        }

        return !isElsewhere && isIngredient(stack)
    }

    override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack = if (isItemValid(slot, stack)) {
        inventory.insertItem(slot, stack, simulate)
    }
    else {
        stack
    }

    override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack =
        if (slot == ArcFurnaceInventory.OUTPUT_SLOT) {
            inventory.extractItem(slot, amount, simulate)
        }
        else {
            ItemStack.EMPTY
        }
}

//#endregion

//#region Block

class ArcFurnaceBlock : UprightHorizontalDirectionCellBlock<ArcFurnaceCell>() {
    override fun getCellProvider() = Eln2Processing.ARC_FURNACE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = ArcFurnaceBlockEntity(pPos, pState)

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
            (blockEntity as? ArcFurnaceBlockEntity)?.clientTick()
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        pTooltip.add(Component.translatable("tooltip.$MODID.arc_furnace.purpose").withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.arc_furnace.electrodes").withStyle(ChatFormatting.GRAY))
    }

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult = openMenu(pLevel, pPos, pPlayer)

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block) && !pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? ArcFurnaceBlockEntity)?.also {
                it.dropContents()
                it.destroyDelegates()
            }
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }

    companion object {
        fun openMenu(level: Level, position: BlockPos, player: Player) =
            level.constructMenuHelper2<ArcFurnaceBlockEntity>(
                position,
                player,
                Component.translatable("block.$MODID.arc_furnace"),
                ::ArcFurnaceMenu
            )
    }
}

class ArcFurnaceBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<ArcFurnaceCell>(pos, state, Eln2Processing.ARC_FURNACE_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<ArcFurnaceBlockEntity>,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Processing.ARC_FURNACE_DELEGATE_MAP.value

    private val options get() = Eln2Processing.ARC_FURNACE_OPTIONS

    private var isInventoryChanged = true
    private var recipe: AlloyingRecipe? = null
    private var recipeId: ResourceLocation? = null
    private var electrodeWear = 0.0
    private var sentState = ArcFurnaceState.COLD

    val inventory = ArcFurnaceInventory {
        isInventoryChanged = true
        setChanged()
    }

    val menuData = ArcFurnaceMenuData()

    var status = ArcFurnaceStatus.NoElectrodes
        private set

    private val itemLazy = LazyOptional.of { ArcFurnaceItemHandler(inventory, this::isIngredient) }

    @ClientOnly
    var state = ArcFurnaceState.COLD
        private set

    @ClientOnly
    val arcs = ElectricArcs()

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<ArcFurnaceBlockEntity>? = null

    val vesselCenter: Vec3
        get() = Vec3.atBottomCenterOf(blockPos.relative(representativeFacing, VESSEL_DISTANCE))

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            itemLazy.cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        itemLazy.invalidate()
    }

    override fun onDelegateUse(
        delegate: BlockEntity,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ) = ArcFurnaceBlock.openMenu(level!!, blockPos, pPlayer)

    private fun isIngredient(stack: ItemStack) = level!!.recipeManager
        .getAllRecipesFor(Eln2Processing.ARC_SMELTING_RECIPE)
        .any { recipe ->
            recipe.inputItems.requirements.any { requirement ->
                requirement.options.any { it.ingredient.test(stack) }
            }
        }

    @ServerOnly
    fun update() {
        wearElectrodes()

        if (isInventoryChanged) {
            isInventoryChanged = false
            selectRecipe()
        }

        finishMelt()
        updateStatus()
        updateMenuData()
        sendState()
    }

    private fun wearElectrodes() {
        val energy = cell.takeArcEnergy()

        if (energy <= 0.0) {
            return
        }

        electrodeWear += energy / !options.electrodeLife

        if (electrodeWear >= 1.0) {
            electrodeWear = 0.0
            inventory.removeElectrode()
        }

        setChanged()
    }

    private fun selectRecipe() {
        val container = inventory.createContainer()

        recipe = level!!.recipeManager
            .getRecipeFor(Eln2Processing.ARC_SMELTING_RECIPE, container, level!!)
            .orElse(null)

        if (recipe?.recipeId != recipeId) {
            recipeId = recipe?.recipeId
            cell.discardMelt()
        }
    }

    private fun finishMelt() {
        val recipe = this.recipe

        if (recipe == null || !cell.isMolten || !inventory.hasSpaceFor(recipe.output)) {
            return
        }

        inventory.convert(recipe)
        cell.discardMelt()
        selectRecipe()

        val level = this.level as ServerLevel
        val center = vesselCenter

        level.playSound(
            null,
            center.x, center.y + ROOF_HEIGHT, center.z,
            SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS,
            0.5f, 0.7f
        )

        level.sendParticles(
            ParticleTypes.LAVA,
            center.x, center.y + ROOF_HEIGHT, center.z,
            FINISH_PARTICLES,
            0.5, 0.1, 0.5,
            0.0
        )
    }

    private fun updateStatus() {
        val recipe = this.recipe

        val obstacle = when {
            !inventory.hasElectrodes -> ArcFurnaceStatus.NoElectrodes
            recipe == null -> ArcFurnaceStatus.NoCharge
            !inventory.hasSpaceFor(recipe.output) -> ArcFurnaceStatus.OutputFull
            else -> null
        }

        cell.requiredEnergy = if (obstacle == null) {
            options.meltEnergy(recipe!!)
        }
        else {
            Quantity(0.0)
        }

        status = obstacle
            ?: cell.fault?.let { ArcFurnaceStatus.of(it) }
            ?: if (!cell.hearth.temperature < !options.workingTemperature - HEATING_MARGIN) {
                ArcFurnaceStatus.Heating
            }
            else {
                ArcFurnaceStatus.Melting
            }
    }

    private fun updateMenuData() {
        menuData.temperature = cell.hearth.temperature
        menuData.progress = cell.progress
        menuData.electrodeWear = electrodeWear
        menuData.status = status
    }

    @ServerOnly
    private fun sendState() {
        val state = ArcFurnaceState(cell.hearth.temperature, !cell.inputPower > MIN_ARC_POWER)

        if (!state.isCloseTo(sentState)) {
            sentState = state
            sendBulkPacket(ArcFurnaceState::serialize, state)
        }
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        sendBulkPacket(ArcFurnaceState::serialize, sentState)

        return super.getUpdateTag()
    }

    @ServerOnly
    fun dropContents() {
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
        handler.withHandler<ArcFurnaceState>(ArcFurnaceState::deserialize) {
            state = it
        }
    }

    @ClientOnly
    fun clientTick() {
        startSound()
        arcs.removeExpired(level!!.gameTime)

        if (state.isArcing) {
            emitEffects()
        }
    }

    @ClientOnly
    private fun emitEffects() {
        val level = this.level!!
        val random = level.random
        val center = vesselCenter
        val angle = random.nextDouble() * 2.0 * PI
        val direction = Vec3(cos(angle), 0.0, sin(angle))

        if (random.nextDouble() < SMOKE_RATE) {
            level.addParticle(
                ParticleTypes.CAMPFIRE_COSY_SMOKE,
                center.x + direction.x * 0.4, center.y + ROOF_HEIGHT, center.z + direction.z * 0.4,
                direction.x * 0.01, 0.05, direction.z * 0.01
            )
        }

        if (random.nextDouble() < SPARK_RATE) {
            level.addParticle(
                ParticleTypes.LAVA,
                center.x + direction.x * RIM_RADIUS,
                center.y + RIM_HEIGHT,
                center.z + direction.z * RIM_RADIUS,
                0.0, 0.0, 0.0
            )
        }

        if (random.nextDouble() < ARC_RATE) {
            val base = center - Vec3.atLowerCornerOf(blockPos)
            val start = base + Vec3(direction.x * 0.38, ROOF_HEIGHT + 0.25 * random.nextDouble(), direction.z * 0.38)

            val end = base + Vec3(
                direction.x * 0.7 + (random.nextDouble() - 0.5) * 0.3,
                ROOF_HEIGHT - 0.1,
                direction.z * 0.7 + (random.nextDouble() - 0.5) * 0.3
            )

            arcs.add(ElectricArc(listOf(start, end), ARC_THICKNESS, level.gameTime, ARC_LIFETIME))
        }
    }

    @ClientOnly
    private fun startSound() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(this, Eln2Processing.ARC_FURNACE_SOUND.get()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = if (state.isArcing) {
                    SoundInfo(pitch = 1.0, volume = 0.8)
                }
                else {
                    SoundInfo.QUIET
                }
            }

            sound.registerOnAudioManager()
        }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(INVENTORY, inventory.serializeNBT())
        pTag.putDouble(ELECTRODE_WEAR, electrodeWear)

        recipeId?.also {
            pTag.putString(RECIPE, it.toString())
        }
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        inventory.deserializeNBT(pTag.getCompound(INVENTORY))
        electrodeWear = pTag.getDouble(ELECTRODE_WEAR)
        isInventoryChanged = true

        if (pTag.contains(RECIPE)) {
            recipeId = ResourceLocation.parse(pTag.getString(RECIPE))
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)
        builder.quantity(cell.hearth.temperature)
        builder.quantityInput(cell.inputPower)

        if (cell.isCharged) {
            builder.progress(cell.progress)
        }
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        const val VESSEL_DISTANCE = 2

        private const val INVENTORY = "inventory"
        private const val ELECTRODE_WEAR = "electrodeWear"
        private const val RECIPE = "recipe"
        private const val HEATING_MARGIN = 5.0
        private const val MIN_ARC_POWER = 1000.0
        private const val FINISH_PARTICLES = 12
        private const val ROOF_HEIGHT = 2.2
        private const val RIM_HEIGHT = 1.78
        private const val RIM_RADIUS = 1.25
        private const val SMOKE_RATE = 0.12
        private const val SPARK_RATE = 0.05
        private const val ARC_RATE = 0.35
        private const val ARC_THICKNESS = 0.025
        private const val ARC_LIFETIME = 3
    }
}

//#endregion

//#region Menu

class ArcFurnaceMenuData : SimpleContainerData(4) {
    var temperature: Quantity<Temperature>
        get() = Quantity(this.get(TEMPERATURE).toDouble(), KELVIN)
        set(value) { this.set(TEMPERATURE, (!value).toInt()) }

    var progress: Double
        get() = this.get(PROGRESS) / RESOLUTION
        set(value) { this.set(PROGRESS, (value * RESOLUTION).toInt()) }

    var electrodeWear: Double
        get() = this.get(ELECTRODE_WEAR) / RESOLUTION
        set(value) { this.set(ELECTRODE_WEAR, (value * RESOLUTION).toInt()) }

    var status: ArcFurnaceStatus
        get() = ArcFurnaceStatus.entries[this.get(STATUS)]
        set(value) { this.set(STATUS, value.ordinal) }

    companion object {
        private const val TEMPERATURE = 0
        private const val PROGRESS = 1
        private const val ELECTRODE_WEAR = 2
        private const val STATUS = 3
        private const val RESOLUTION = 16384.0
    }
}

class ArcFurnaceMenu(
    pContainerId: Int,
    playerInventory: Inventory,
    inventory: ArcFurnaceInventory,
    val data: ArcFurnaceMenuData,
    val access: ContainerLevelAccess
) : AbstractContainerMenu(Eln2Processing.ARC_FURNACE_MENU.get(), pContainerId) {
    @ServerOnly
    constructor(entity: ArcFurnaceBlockEntity, id: Int, playerInventory: Inventory) : this(
        id,
        playerInventory,
        entity.inventory,
        entity.menuData,
        ContainerLevelAccess.create(entity.level!!, entity.blockPos)
    )

    constructor(pContainerId: Int, playerInventory: Inventory) : this(
        pContainerId,
        playerInventory,
        ArcFurnaceInventory { },
        ArcFurnaceMenuData(),
        ContainerLevelAccess.NULL
    )

    init {
        for (slot in ArcFurnaceInventory.INPUT_SLOTS) {
            addSlot(SlotItemHandler(inventory, slot, 27 + 18 * (slot % 2), 17 + 18 * (slot / 2)))
        }

        ArcFurnaceInventory.ELECTRODE_SLOTS.forEachIndexed { index, slot ->
            addSlot(SlotItemHandler(inventory, slot, 73 + 18 * index, 17))
        }

        addSlot(SlotItemHandler(inventory, ArcFurnaceInventory.OUTPUT_SLOT, 146, 26))
        addDataSlots(data)
        ContainerHelper.addPlayerGrid(playerInventory, this::addSlot)
    }

    override fun stillValid(pPlayer: Player) = stillValid(access, pPlayer, Eln2Processing.ARC_FURNACE_BLOCK.get())

    override fun quickMoveStack(pPlayer: Player, pIndex: Int) = ContainerHelper.quickMove(slots, pPlayer, pIndex)
}

class ArcFurnaceScreen(menu: ArcFurnaceMenu, playerInventory: Inventory, title: Component) :
    MyAbstractContainerScreen<ArcFurnaceMenu>(menu, playerInventory, title)
{
    private val options get() = Eln2Processing.ARC_FURNACE_OPTIONS

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        blitHelper(pGuiGraphics, TEXTURE)
        renderTemperature(pGuiGraphics)
        renderElectrodeWear(pGuiGraphics)
        renderProgress(pGuiGraphics)
    }

    private fun temperatureHeight(temperature: Quantity<Temperature>) = map(
        !temperature,
        !STANDARD_TEMPERATURE,
        MAX_TEMPERATURE,
        0.0,
        THERMOMETER_HEIGHT.toDouble()
    ).toInt().coerceIn(0, THERMOMETER_HEIGHT)

    private fun renderTemperature(graphics: GuiGraphics) {
        val height = temperatureHeight(menu.data.temperature)
        val left = leftPos + THERMOMETER_X
        val bottom = topPos + THERMOMETER_Y + THERMOMETER_HEIGHT

        graphics.blit(
            TEXTURE,
            left, bottom - height,
            THERMOMETER_U, THERMOMETER_HEIGHT - height,
            THERMOMETER_WIDTH, height
        )

        val marker = bottom - temperatureHeight(options.workingTemperature)

        graphics.fill(left - 1, marker, left + THERMOMETER_WIDTH + 1, marker + 1, MARKER_COLOR)
    }

    private fun renderElectrodeWear(graphics: GuiGraphics) {
        val left = leftPos + WEAR_X
        val top = topPos + WEAR_Y
        val width = ((1.0 - menu.data.electrodeWear) * WEAR_WIDTH).toInt()

        graphics.fill(left, top, left + width, top + WEAR_HEIGHT, WEAR_COLOR)
    }

    private fun renderProgress(graphics: GuiGraphics) {
        graphics.blit(
            TEXTURE,
            leftPos + ARROW_X, topPos + ARROW_Y,
            ARROW_U, ARROW_V,
            (menu.data.progress * ARROW_WIDTH).toInt(), ARROW_HEIGHT
        )
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) {
        super.renderLabels(pGuiGraphics, pMouseX, pMouseY)
        pGuiGraphics.drawString(font, menu.data.status.component, STATUS_X, STATUS_Y, LABEL_COLOR, false)
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)

        val isOnThermometer = isHovering(
            THERMOMETER_X, THERMOMETER_Y,
            THERMOMETER_WIDTH, THERMOMETER_HEIGHT,
            pMouseX.toDouble(), pMouseY.toDouble()
        )

        val isOnWear = isHovering(WEAR_X, WEAR_Y, WEAR_WIDTH, WEAR_HEIGHT, pMouseX.toDouble(), pMouseY.toDouble())

        if (isOnThermometer) {
            pGuiGraphics.renderTooltip(font, Component.literal(menu.data.temperature.classify()), pMouseX, pMouseY)
        }
        else if (isOnWear) {
            val percentage = ((1.0 - menu.data.electrodeWear) * 100.0).toInt()

            pGuiGraphics.renderTooltip(
                font,
                Component.translatable("tooltip.$MODID.arc_furnace.electrode_life", percentage),
                pMouseX, pMouseY
            )
        }
    }

    companion object {
        private val TEXTURE = resource("textures/gui/container/arc_furnace.png")
        private const val MAX_TEMPERATURE = 2000.0
        private const val THERMOMETER_X = 10
        private const val THERMOMETER_Y = 17
        private const val THERMOMETER_WIDTH = 8
        private const val THERMOMETER_HEIGHT = 34
        private const val THERMOMETER_U = 176
        private const val MARKER_COLOR = 0xFF202020.toInt()
        private const val WEAR_X = 73
        private const val WEAR_Y = 36
        private const val WEAR_WIDTH = 52
        private const val WEAR_HEIGHT = 2
        private const val WEAR_COLOR = 0xFF4CA64C.toInt()
        private const val ARROW_X = 72
        private const val ARROW_Y = 43
        private const val ARROW_U = 176
        private const val ARROW_V = 40
        private const val ARROW_WIDTH = 54
        private const val ARROW_HEIGHT = 12
        private const val STATUS_X = 10
        private const val STATUS_Y = 64
        private const val LABEL_COLOR = 0x404040
    }
}

//#endregion

//#region Visual

class ArcFurnaceBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: ArcFurnaceBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<ArcFurnaceBlockEntity>(ctx, blockEntity, partialTick) {
    private val arcs = ElectricArcRenderer(ctx.instancerProvider(), Vec3.atLowerCornerOf(visualPosition))
    private val electrodes = createInstance(FlwModels.ARC_FURNACE_ELECTRODES)
    private val lift = FramerateIndependentSmoother1d(LIFT_SMOOTHING)

    private val glow = ctx.instancerProvider()
        .instancer(
            InstanceTypes.TRANSFORMED,
            PartialModelHelper.applyMaterial(FlwModels.ARC_FURNACE_GLOW, FlwMaterials.GLOWING)
        )
        .createInstance()

    init {
        createInstance(FlwModels.ARC_FURNACE_TRANSFORMER).toMachineFrame().setChanged()
        createInstance(FlwModels.ARC_FURNACE_VESSEL).toVesselFrame().setChanged()
        glow.toVesselFrame().setChanged()
        pose()
    }

    private fun TransformedInstance.toVesselFrame() =
        this.toMachineFrame().translate(0.0, MODEL_LIFT, -ArcFurnaceBlockEntity.VESSEL_DISTANCE.toDouble())

    override fun pose() {
        val state = blockEntity.state

        lift.update(
            if (state.isArcing) {
                0.0
            }
            else {
                RAISED_HEIGHT
            }
        )

        val height = if (state.isArcing) {
            lift.value + Random.nextDouble() * SHAKE_HEIGHT
        }
        else {
            lift.value
        }

        electrodes.toVesselFrame().translate(0.0, height, 0.0).setChanged()
        poseGlow(state)
        arcs.pose(blockEntity.arcs.active, level.gameTime)
    }

    private fun poseGlow(state: ArcFurnaceState) {
        val flicker = if (state.isArcing) {
            0.8 + 0.2 * Random.nextDouble()
        }
        else {
            1.0
        }

        val color = HeatGlow.evaluate(!state.temperature)

        glow.color(
            (color.x * flicker).toInt(),
            (color.y * flicker).toInt(),
            (color.z * flicker).toInt(),
            0xFF
        ).setChanged()
    }

    override fun _delete() {
        super._delete()
        arcs.delete()
        glow.delete()
    }

    companion object {
        private const val MODEL_LIFT = 1.0
        private const val RAISED_HEIGHT = 0.36
        private const val SHAKE_HEIGHT = 0.01
        private const val LIFT_SMOOTHING = 0.5
    }
}

object HeatGlow {
    private val COLORS = listOf(
        700.0 to Vec3(26.0, 22.0, 22.0),
        1000.0 to Vec3(130.0, 24.0, 8.0),
        1300.0 to Vec3(224.0, 78.0, 18.0),
        1600.0 to Vec3(255.0, 158.0, 52.0),
        1850.0 to Vec3(255.0, 228.0, 150.0)
    )

    /**
     * Gets the color of a hot surface, with components from 0 to 255.
     * */
    fun evaluate(temperature: Double): Vec3 {
        val clamped = temperature.coerceIn(COLORS.first().first, COLORS.last().first)
        val (low, high) = COLORS.zipWithNext().first { (_, high) -> clamped <= high.first }

        return low.second.lerp(high.second, map(clamped, low.first, high.first, 0.0, 1.0))
    }
}

//#endregion
