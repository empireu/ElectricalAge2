package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.Containers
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
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemStackHandler
import net.minecraftforge.items.SlotItemHandler
import org.ageseries.libage.data.*
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.ElectricArc
import org.eln2.mc.client.render.foundation.ElectricArcRenderer
import org.eln2.mc.client.render.foundation.ElectricArcs
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.client.render.foundation.addScaledParticle
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.containers.ContainerHelper
import org.eln2.mc.common.containers.MyAbstractContainerScreen
import org.eln2.mc.common.content.LoadFault
import org.eln2.mc.common.content.RemoteControlledLoadCell
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.deliverItems
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.recipes.foundation.Eln2WeightedItemRecipeRequirement
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.constructMenuHelper2
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.ceil
import kotlin.random.Random

//#region Model

data class HeavyAssemblyStationOptions(
    val load: RemoteControlledLoadOptions,
    val energyPerRod: Quantity<Energy>
) {
    fun weldingEnergy(recipe: AlloyingRecipe) = Quantity<Energy>(!load.ratedPower * recipe.duration / TICKS_PER_SECOND)

    fun rodsNeeded(recipe: AlloyingRecipe) = ceil(!weldingEnergy(recipe) / !energyPerRod).toInt()

    companion object {
        private const val TICKS_PER_SECOND = 20.0
    }
}

enum class HeavyAssemblyStationStatus(val translationKey: String) {
    NoJob("no_job"),
    MissingParts("missing_parts"),
    NoRods("no_rods"),
    OutputFull("output_full"),
    SwitchedOff("switched_off"),
    NoPower("no_power"),
    ReversedPolarity("reversed_polarity"),
    Welding("welding");

    val component: Component
        get() = Component.translatable("waila.$MODID.heavy_assembly_station_status.$translationKey")

    companion object {
        fun of(fault: LoadFault) = when (fault) {
            LoadFault.SwitchedOff -> SwitchedOff
            LoadFault.NoPower -> NoPower
            LoadFault.ReversedPolarity -> ReversedPolarity
        }
    }
}

data class HeavyAssemblyStationState(val isWelding: Boolean, val hasWork: Boolean) {
    companion object {
        val IDLE = HeavyAssemblyStationState(isWelding = false, hasWork = false)

        fun serialize(state: HeavyAssemblyStationState, buffer: FriendlyByteBuf) {
            buffer.writeBoolean(state.isWelding)
            buffer.writeBoolean(state.hasWork)
        }

        fun deserialize(buffer: FriendlyByteBuf) = HeavyAssemblyStationState(
            buffer.readBoolean(),
            buffer.readBoolean()
        )
    }
}

/**
 * Leads the torch along one seam, over to the other one, and back again.
 * The offsets are in blocks, from the middle of the table.
 * */
data class TorchPosition(val gantryOffset: Double, val carriageOffset: Double, val isOnSeam: Boolean) {
    companion object {
        private const val SEAM_START = -14.0 / 16.0
        private const val SEAM_END = 4.4 / 16.0
        private const val SEAM_DISTANCE = 4.6 / 16.0
        private const val SEAM_FRACTION = 0.42
        private const val CROSSING_FRACTION = 0.5 - SEAM_FRACTION

        fun at(phase: Double): TorchPosition {
            val isReturning = phase >= 0.5
            val halfPhase = phase % 0.5
            val isOnSeam = halfPhase < SEAM_FRACTION
            val travel = (halfPhase / SEAM_FRACTION).coerceAtMost(1.0)
            val crossing = ((halfPhase - SEAM_FRACTION) / CROSSING_FRACTION).coerceAtLeast(0.0)
            val carriageOffset = SEAM_DISTANCE * (2.0 * crossing - 1.0)

            return if (isReturning) {
                TorchPosition(SEAM_END + (SEAM_START - SEAM_END) * travel, -carriageOffset, isOnSeam)
            }
            else {
                TorchPosition(SEAM_START + (SEAM_END - SEAM_START) * travel, carriageOffset, isOnSeam)
            }
        }
    }
}

//#endregion

//#region Cell

class HeavyAssemblyStationCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    val options: HeavyAssemblyStationOptions
) : RemoteControlledLoadCell(ci, electricalMap, signalMap, options.load) {
    @CrossThreadAccess @Volatile
    var isReady = false

    @CrossThreadAccess
    var requiredEnergy = Quantity<Energy>(0.0)

    @CrossThreadAccess
    var absorbedEnergy = Quantity<Energy>(0.0)
        private set

    @CrossThreadAccess
    private var weldedEnergy = 0.0

    val isFinished get() = !requiredEnergy > 0.0 && absorbedEnergy >= requiredEnergy

    val progress: Double
        get() = if (!requiredEnergy > 0.0) {
            (!absorbedEnergy / !requiredEnergy).coerceIn(0.0, 1.0)
        }
        else {
            0.0
        }

    override val demandedPower: Double
        get() = if (isReady && !isFinished) {
            !loadOptions.ratedPower * powerCommand
        }
        else {
            0.0
        }

    override fun consume(energy: Double, dt: Double) {
        if (isReady && !isFinished) {
            absorbedEnergy = Quantity(!absorbedEnergy + energy)
            weldedEnergy += energy
        }
    }

    @OnServerThread
    fun startOver() {
        absorbedEnergy = Quantity(0.0)
    }

    @OnServerThread
    fun takeWeldedEnergy(): Double {
        val energy = weldedEnergy

        weldedEnergy = 0.0

        return energy
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? HeavyAssemblyStationBlockEntity)?.update()
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(ABSORBED_ENERGY, !absorbedEnergy)
    }

    override fun loadCellData(tag: CompoundTag) {
        absorbedEnergy = Quantity(tag.getDouble(ABSORBED_ENERGY))
    }

    companion object {
        private const val ABSORBED_ENERGY = "absorbedEnergy"
    }
}

//#endregion

//#region Inventory

class WeldingRodInventory(private val onChanged: () -> Unit) : ItemStackHandler(1) {
    val isEmpty get() = getStackInSlot(0).isEmpty

    override fun isItemValid(slot: Int, stack: ItemStack) = stack.`is`(Eln2Processing.WELDING_ROD.get())

    override fun onContentsChanged(slot: Int) = onChanged()
}

class HeavyAssemblyStationItemHandler(
    inventory: ChargeInventory,
    private val rods: WeldingRodInventory,
    isIngredient: (ItemStack) -> Boolean
) : IItemHandler {
    private val charge = ChargeItemHandler(inventory, isIngredient)

    override fun getSlots() = charge.slots + rods.slots

    private fun isRodSlot(slot: Int) = slot >= charge.slots

    override fun getStackInSlot(slot: Int): ItemStack = if (isRodSlot(slot)) {
        rods.getStackInSlot(slot - charge.slots)
    }
    else {
        charge.getStackInSlot(slot)
    }

    override fun getSlotLimit(slot: Int) = if (isRodSlot(slot)) {
        rods.getSlotLimit(slot - charge.slots)
    }
    else {
        charge.getSlotLimit(slot)
    }

    override fun isItemValid(slot: Int, stack: ItemStack) = if (isRodSlot(slot)) {
        rods.isItemValid(slot - charge.slots, stack)
    }
    else {
        charge.isItemValid(slot, stack)
    }

    override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack = if (isRodSlot(slot)) {
        rods.insertItem(slot - charge.slots, stack, simulate)
    }
    else {
        charge.insertItem(slot, stack, simulate)
    }

    override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack = if (isRodSlot(slot)) {
        ItemStack.EMPTY
    }
    else {
        charge.extractItem(slot, amount, simulate)
    }
}

//#endregion

//#region Block

class HeavyAssemblyStationBlock : UprightHorizontalDirectionCellBlock<HeavyAssemblyStationCell>(
    eln2StandardBlockProperties().noOcclusion().lightLevel {
        if (it.getValue(BlockStateProperties.LIT)) {
            LIGHT_LEVEL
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

    override fun getCellProvider() = Eln2Processing.HEAVY_ASSEMBLY_STATION_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = HeavyAssemblyStationBlockEntity(pPos, pState)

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
            (blockEntity as? HeavyAssemblyStationBlockEntity)?.clientTick()
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "rods").forEach {
            pTooltip.add(
                Component.translatable("tooltip.$MODID.heavy_assembly_station.$it").withStyle(ChatFormatting.GRAY)
            )
        }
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
            (pLevel.getBlockEntity(pPos) as? HeavyAssemblyStationBlockEntity)?.also {
                it.dropContents()
                it.destroyDelegates()
            }
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }

    companion object {
        private const val LIGHT_LEVEL = 14

        fun openMenu(level: Level, position: BlockPos, player: Player) =
            level.constructMenuHelper2<HeavyAssemblyStationBlockEntity>(
                position,
                player,
                Component.translatable("block.$MODID.heavy_assembly_station"),
                ::HeavyAssemblyStationMenu
            )
    }
}

class HeavyAssemblyStationBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<HeavyAssemblyStationCell>(pos, state, Eln2Processing.HEAVY_ASSEMBLY_STATION_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<HeavyAssemblyStationBlockEntity>,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Processing.HEAVY_ASSEMBLY_STATION_DELEGATE_MAP.value

    private val options get() = Eln2Processing.HEAVY_ASSEMBLY_STATION_OPTIONS

    private var isInventoryChanged = true
    private var hasMaterials = false
    private var rodWear = 0.0
    private var sentState = HeavyAssemblyStationState.IDLE

    val inventory = ChargeInventory(INPUT_COUNT) { markChanged() }
    val rods = WeldingRodInventory { markChanged() }
    val menuData = HeavyAssemblyStationMenuData()

    var jobId: ResourceLocation? = null
        private set

    var job: AlloyingRecipe? = null
        private set

    var status = HeavyAssemblyStationStatus.NoJob
        private set

    private val itemLazy = LazyOptional.of {
        HeavyAssemblyStationItemHandler(inventory, rods) { stack ->
            job?.let { ChargeItemHandler.isIngredient(it, stack) } ?: false
        }
    }

    @ClientOnly
    var state = HeavyAssemblyStationState.IDLE
        private set

    @ClientOnly
    val arcs = ElectricArcs()

    @ClientOnly
    private var phase = 0.0

    @ClientOnly
    private var previousPhase = 0.0

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<HeavyAssemblyStationBlockEntity>? = null

    private fun markChanged() {
        isInventoryChanged = true
        setChanged()
    }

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
    ) = HeavyAssemblyStationBlock.openMenu(level!!, blockPos, pPlayer)

    @ServerOnly
    fun selectJob(index: Int): Boolean {
        val selected = jobs(level!!).getOrNull(index)
            ?: return false

        if (selected.recipeId != jobId) {
            jobId = selected.recipeId
            cell.startOver()
            markChanged()
            refresh()
        }

        return true
    }

    @ServerOnly
    fun update() {
        wearRods()
        refresh()
        finishJob()
        refresh()
        deliverProduct()
        updateStatus()

        menuData.progress = cell.progress
        menuData.rodWear = rodWear
        menuData.status = status

        updateLight()
        sendState()
    }

    private fun wearRods() {
        val energy = cell.takeWeldedEnergy()

        if (energy <= 0.0) {
            return
        }

        rodWear += energy / !options.energyPerRod

        while (rodWear >= 1.0) {
            rodWear -= 1.0
            rods.extractItem(0, 1, false)
        }

        setChanged()
    }

    private fun refresh() {
        if (!isInventoryChanged) {
            return
        }

        isInventoryChanged = false

        val jobs = jobs(level!!)
        val index = jobs.indexOfFirst { it.recipeId == jobId }
        val job = jobs.getOrNull(index)

        this.job = job
        menuData.jobIndex = index
        hasMaterials = job != null && inventory.hasMaterials(job)
        cell.requiredEnergy = job?.let { options.weldingEnergy(it) } ?: Quantity(0.0)
    }

    private fun finishJob() {
        val job = this.job

        if (job == null || !cell.isFinished || !hasMaterials || !inventory.hasSpaceFor(job.output)) {
            return
        }

        inventory.convert(job).forEach { Block.popResource(level!!, blockPos.above(), it) }
        cell.startOver()

        level!!.playSound(null, blockPos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 0.5f, 0.7f)
    }

    private fun deliverProduct() {
        if (level!!.gameTime % DELIVERY_INTERVAL != 0L) {
            return
        }

        val outputSide = representativeFacing.clockWise

        inventory.deliverItems(
            level!!,
            blockPos.relative(representativeFacing).relative(outputSide, TABLE_REACH + 1),
            outputSide,
            listOf(inventory.outputSlot)
        )
    }

    private fun updateStatus() {
        val job = this.job

        val obstacle = when {
            job == null -> HeavyAssemblyStationStatus.NoJob
            !hasMaterials -> HeavyAssemblyStationStatus.MissingParts
            rods.isEmpty -> HeavyAssemblyStationStatus.NoRods
            !inventory.hasSpaceFor(job.output) -> HeavyAssemblyStationStatus.OutputFull
            else -> null
        }

        cell.isReady = obstacle == null

        status = obstacle
            ?: cell.fault?.let { HeavyAssemblyStationStatus.of(it) }
            ?: HeavyAssemblyStationStatus.Welding
    }

    private fun updateLight() {
        val isLit = status == HeavyAssemblyStationStatus.Welding

        if (blockState.getValue(BlockStateProperties.LIT) != isLit) {
            level!!.setBlock(blockPos, blockState.setValue(BlockStateProperties.LIT, isLit), Block.UPDATE_ALL)
        }
    }

    @ServerOnly
    private fun sendState() {
        val state = HeavyAssemblyStationState(status == HeavyAssemblyStationStatus.Welding, hasMaterials)

        if (state != sentState) {
            sentState = state
            sendBulkPacket(HeavyAssemblyStationState::serialize, state)
        }
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        sendBulkPacket(HeavyAssemblyStationState::serialize, sentState)

        return super.getUpdateTag()
    }

    @ServerOnly
    fun dropContents() {
        val stacks = List(inventory.slots) { inventory.getStackInSlot(it) } + rods.getStackInSlot(0)

        stacks.forEach {
            Containers.dropItemStack(
                level!!,
                blockPos.x.toDouble(), blockPos.y.toDouble(), blockPos.z.toDouble(),
                it
            )
        }
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<HeavyAssemblyStationState>(HeavyAssemblyStationState::deserialize) {
            state = it
        }
    }

    @ClientOnly
    fun phaseAt(partialTick: Double) = previousPhase + (phase - previousPhase) * partialTick

    @ClientOnly
    fun torchPoint(torch: TorchPosition): Vec3 {
        val facing = representativeFacing
        val forwards = Vec3.atLowerCornerOf(facing.normal)
        val toRight = Vec3.atLowerCornerOf(facing.clockWise.normal)

        return Vec3(0.5, SEAM_HEIGHT, 0.5)
            .add(forwards.scale(TABLE_DISTANCE - torch.carriageOffset))
            .add(toRight.scale(TORCH_X + torch.gantryOffset - 0.5))
    }

    @ClientOnly
    fun clientTick() {
        startSound()
        arcs.removeExpired(level!!.gameTime)

        if (phase >= 1.0) {
            phase -= 1.0
        }

        previousPhase = phase

        if (state.isWelding) {
            phase += 1.0 / LOOP_TICKS
            emitEffects(TorchPosition.at(phase % 1.0))
        }
    }

    @ClientOnly
    private fun emitEffects(torch: TorchPosition) {
        if (!torch.isOnSeam) {
            return
        }

        val level = this.level!!
        val random = level.random
        val point = torchPoint(torch)
        val position = point.add(Vec3.atLowerCornerOf(blockPos))

        fun spread(range: Double) = (random.nextDouble() - 0.5) * range

        arcs.add(
            ElectricArc(
                listOf(point.add(0.0, TIP_HEIGHT, 0.0), point.add(spread(0.12), 0.0, spread(0.12))),
                ARC_THICKNESS, level.gameTime, ARC_LIFETIME
            )
        )

        repeat(SPARKS_PER_TICK) {
            addScaledParticle(
                ParticleTypes.ELECTRIC_SPARK,
                position.add(0.0, 0.03, 0.0),
                Vec3(spread(0.8), 0.15 + 0.3 * random.nextDouble(), spread(0.8)),
                SPARK_SCALE
            )
        }

        if (random.nextDouble() < DROP_RATE) {
            addScaledParticle(ParticleTypes.LAVA, position, Vec3.ZERO, DROP_SCALE)
        }

        if (random.nextDouble() < SMOKE_RATE) {
            level.addParticle(
                ParticleTypes.SMOKE,
                position.x, position.y + 0.1, position.z,
                spread(0.01), 0.03, spread(0.01)
            )
        }
    }

    @ClientOnly
    private fun startSound() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(this, Eln2Processing.WELDING_SOUND.get()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = if (state.isWelding && TorchPosition.at(phase % 1.0).isOnSeam) {
                    SoundInfo(pitch = 1.0, volume = 0.9)
                }
                else {
                    SoundInfo.QUIET
                }
            }

            sound.registerOnAudioManager()
        }
    }

    override fun getRenderBoundingBox(): AABB {
        val table = blockPos.relative(representativeFacing)

        return AABB(blockPos).minmax(AABB(table).inflate(2.0))
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(INVENTORY, inventory.serializeNBT())
        pTag.put(RODS, rods.serializeNBT())
        pTag.putDouble(ROD_WEAR, rodWear)

        jobId?.also {
            pTag.putString(JOB, it.toString())
        }
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        inventory.deserializeNBT(pTag.getCompound(INVENTORY))
        rods.deserializeNBT(pTag.getCompound(RODS))
        rodWear = pTag.getDouble(ROD_WEAR)
        isInventoryChanged = true

        if (pTag.contains(JOB)) {
            jobId = ResourceLocation.parse(pTag.getString(JOB))
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)
        job?.also { builder.add(it.output.hoverName) }
        builder.quantityInput(cell.inputPower)

        if (cell.progress > 0.0) {
            builder.progress(cell.progress)
        }
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        const val INPUT_COUNT = 9
        const val TABLE_REACH = 1
        const val TORCH_X = 13.3 / 16.0
        const val SEAM_HEIGHT = 14.7 / 16.0
        private const val TIP_HEIGHT = 1.0 / 16.0
        private const val TABLE_DISTANCE = 1.5

        private const val INVENTORY = "inventory"
        private const val RODS = "rods"
        private const val ROD_WEAR = "rodWear"
        private const val JOB = "job"
        private const val DELIVERY_INTERVAL = 4L
        private const val LOOP_TICKS = 220.0
        private const val ARC_THICKNESS = 0.008
        private const val ARC_LIFETIME = 2
        private const val SPARKS_PER_TICK = 3
        private const val SPARK_SCALE = 0.3f
        private const val DROP_SCALE = 0.3f
        private const val DROP_RATE = 0.12
        private const val SMOKE_RATE = 0.4

        fun jobs(level: Level): List<AlloyingRecipe> = level.recipeManager
            .getAllRecipesFor(Eln2Processing.WELDING_RECIPE)
            .sortedBy { it.recipeId.toString() }
    }
}

//#endregion

//#region Menu

class HeavyAssemblyStationMenuData : SimpleContainerData(4) {
    init {
        this.set(JOB, -1)
    }

    var jobIndex: Int
        get() = this.get(JOB)
        set(value) { this.set(JOB, value) }

    var progress: Double
        get() = this.get(PROGRESS) / RESOLUTION
        set(value) { this.set(PROGRESS, (value * RESOLUTION).toInt()) }

    var rodWear: Double
        get() = this.get(ROD_WEAR) / RESOLUTION
        set(value) { this.set(ROD_WEAR, (value * RESOLUTION).toInt()) }

    var status: HeavyAssemblyStationStatus
        get() = HeavyAssemblyStationStatus.entries[this.get(STATUS)]
        set(value) { this.set(STATUS, value.ordinal) }

    companion object {
        private const val JOB = 0
        private const val PROGRESS = 1
        private const val ROD_WEAR = 2
        private const val STATUS = 3
        private const val RESOLUTION = 16384.0
    }
}

class HeavyAssemblyStationMenu(
    pContainerId: Int,
    playerInventory: Inventory,
    val inventory: ChargeInventory,
    val rods: WeldingRodInventory,
    val data: HeavyAssemblyStationMenuData,
    val access: ContainerLevelAccess,
    private val onJobSelected: (Int) -> Boolean
) : AbstractContainerMenu(Eln2Processing.HEAVY_ASSEMBLY_STATION_MENU.get(), pContainerId) {
    val jobs = HeavyAssemblyStationBlockEntity.jobs(playerInventory.player.level())

    @ServerOnly
    constructor(entity: HeavyAssemblyStationBlockEntity, id: Int, playerInventory: Inventory) : this(
        id,
        playerInventory,
        entity.inventory,
        entity.rods,
        entity.menuData,
        ContainerLevelAccess.create(entity.level!!, entity.blockPos),
        entity::selectJob
    )

    constructor(pContainerId: Int, playerInventory: Inventory) : this(
        pContainerId,
        playerInventory,
        ChargeInventory(HeavyAssemblyStationBlockEntity.INPUT_COUNT) { },
        WeldingRodInventory { },
        HeavyAssemblyStationMenuData(),
        ContainerLevelAccess.NULL,
        { true }
    )

    init {
        addSlot(SlotItemHandler(rods, 0, 152, 18))

        for (slot in inventory.inputSlots) {
            addSlot(SlotItemHandler(inventory, slot, 8 + 18 * (slot % 3), 18 + 18 * (slot / 3)))
        }

        addSlot(SlotItemHandler(inventory, inventory.outputSlot, 152, 50))
        addDataSlots(data)
        ContainerHelper.addPlayerGrid(playerInventory, this::addSlot)
    }

    override fun clickMenuButton(pPlayer: Player, pId: Int) = pId in jobs.indices && onJobSelected(pId)

    override fun stillValid(pPlayer: Player) =
        stillValid(access, pPlayer, Eln2Processing.HEAVY_ASSEMBLY_STATION_BLOCK.get())

    override fun quickMoveStack(pPlayer: Player, pIndex: Int) = ContainerHelper.quickMove(slots, pPlayer, pIndex)
}

class HeavyAssemblyStationScreen(menu: HeavyAssemblyStationMenu, playerInventory: Inventory, title: Component) :
    MyAbstractContainerScreen<HeavyAssemblyStationMenu>(menu, playerInventory, title)
{
    private val jobs get() = menu.jobs
    private val hiddenRows = ((jobs.size + COLUMNS - 1) / COLUMNS - ROWS).coerceAtLeast(0)

    private var firstRow = 0
    private var isScrolling = false
    private var readyJobs = emptySet<Int>()

    private val visibleJobs get() = (firstRow * COLUMNS until (firstRow + ROWS) * COLUMNS).filter { it < jobs.size }

    override fun init() {
        super.init()
        firstRow = (menu.data.jobIndex.coerceAtLeast(0) / COLUMNS).coerceAtMost(hiddenRows)
        findReadyJobs()
    }

    override fun containerTick() {
        super.containerTick()
        findReadyJobs()
    }

    private fun findReadyJobs() {
        readyJobs = visibleJobs.filterTo(HashSet()) { menu.inventory.hasMaterials(jobs[it]) }
    }

    private fun cellX(index: Int) = LIST_X + CELL_SIZE * (index % COLUMNS)

    private fun cellY(index: Int) = LIST_Y + CELL_SIZE * (index / COLUMNS - firstRow)

    private fun jobAt(mouseX: Double, mouseY: Double) = visibleJobs.firstOrNull {
        isHovering(cellX(it), cellY(it), CELL_SIZE - 1, CELL_SIZE - 1, mouseX, mouseY)
    }

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        blitHelper(pGuiGraphics, TEXTURE)
        visibleJobs.forEach { renderJob(pGuiGraphics, it) }
        renderScrollbar(pGuiGraphics)

        val left = leftPos + WEAR_X
        val top = topPos + WEAR_Y

        if (!menu.rods.isEmpty) {
            val width = ((1.0 - menu.data.rodWear) * WEAR_WIDTH).toInt()

            pGuiGraphics.fill(left, top, left + width, top + WEAR_HEIGHT, WEAR_COLOR)
        }
    }

    private fun renderJob(graphics: GuiGraphics, index: Int) {
        val left = leftPos + cellX(index)
        val top = topPos + cellY(index)
        val product = jobs[index].output

        val textureY = if (index in readyJobs) {
            CELL_SIZE
        }
        else {
            0
        }

        graphics.blit(TEXTURE, left, top, CELL_U, textureY, CELL_SIZE, CELL_SIZE)
        graphics.renderFakeItem(product, left + 1, top + 1)
        graphics.renderItemDecorations(font, product, left + 1, top + 1)

        if (index == menu.data.jobIndex) {
            graphics.pose().pushPose()
            graphics.pose().translate(0.0, 0.0, OVERLAY_DEPTH)
            graphics.blit(TEXTURE, left, top, CELL_U + CELL_SIZE, 0, CELL_SIZE, CELL_SIZE)
            renderProgress(graphics, left, top)
            graphics.pose().popPose()
        }
    }

    private fun renderProgress(graphics: GuiGraphics, left: Int, top: Int) {
        val width = (menu.data.progress * PROGRESS_WIDTH).toInt()

        if (width == 0) {
            return
        }

        val barLeft = left + 2
        val barTop = top + 2

        graphics.fill(barLeft, barTop, barLeft + PROGRESS_WIDTH, barTop + 2, PROGRESS_BACKGROUND)
        graphics.fill(barLeft, barTop, barLeft + width, barTop + 2, PROGRESS_COLOR)
    }

    private fun renderScrollbar(graphics: GuiGraphics) {
        val travel = if (hiddenRows == 0) {
            0
        }
        else {
            (SCROLLBAR_HEIGHT - KNOB_HEIGHT) * firstRow / hiddenRows
        }

        graphics.blit(
            TEXTURE,
            leftPos + SCROLLBAR_X, topPos + LIST_Y + travel,
            CELL_U, KNOB_V,
            KNOB_WIDTH, KNOB_HEIGHT
        )
    }

    private fun scrollTo(row: Int) {
        val clamped = row.coerceIn(0, hiddenRows)

        if (clamped != firstRow) {
            firstRow = clamped
            findReadyJobs()
        }
    }

    private fun scrollToMouse(mouseY: Double) {
        val fraction = (mouseY - topPos - LIST_Y - KNOB_HEIGHT / 2.0) / (SCROLLBAR_HEIGHT - KNOB_HEIGHT)

        scrollTo(Math.round(fraction * hiddenRows).toInt())
    }

    override fun mouseClicked(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        if (isHovering(SCROLLBAR_X, LIST_Y, KNOB_WIDTH, SCROLLBAR_HEIGHT, pMouseX, pMouseY)) {
            isScrolling = true
            scrollToMouse(pMouseY)

            return true
        }

        val job = jobAt(pMouseX, pMouseY)
            ?: return super.mouseClicked(pMouseX, pMouseY, pButton)

        minecraft!!.soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f))
        minecraft!!.gameMode!!.handleInventoryButtonClick(menu.containerId, job)

        return true
    }

    override fun mouseReleased(pMouseX: Double, pMouseY: Double, pButton: Int): Boolean {
        isScrolling = false

        return super.mouseReleased(pMouseX, pMouseY, pButton)
    }

    override fun mouseDragged(
        pMouseX: Double,
        pMouseY: Double,
        pButton: Int,
        pDragX: Double,
        pDragY: Double
    ): Boolean {
        if (isScrolling) {
            scrollToMouse(pMouseY)

            return true
        }

        return super.mouseDragged(pMouseX, pMouseY, pButton, pDragX, pDragY)
    }

    override fun mouseScrolled(pMouseX: Double, pMouseY: Double, pDelta: Double): Boolean {
        scrollTo(firstRow - Math.signum(pDelta).toInt())

        return true
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) {
        super.renderLabels(pGuiGraphics, pMouseX, pMouseY)
        pGuiGraphics.drawString(font, menu.data.status.component, STATUS_X, STATUS_Y, LABEL_COLOR, false)
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)

        val job = jobAt(pMouseX.toDouble(), pMouseY.toDouble())
            ?: return

        pGuiGraphics.renderComponentTooltip(font, describe(jobs[job]), pMouseX, pMouseY)
    }

    private fun describe(job: AlloyingRecipe): List<Component> {
        val rods = Eln2Processing.HEAVY_ASSEMBLY_STATION_OPTIONS.rodsNeeded(job)

        return listOf(job.output.hoverName) +
            job.inputItems.requirements.map { describe(it) } +
            Component.translatable("tooltip.$MODID.heavy_assembly_station.rods_needed", rods)
                .withStyle(ChatFormatting.DARK_GRAY)
    }

    private fun describe(requirement: Eln2WeightedItemRecipeRequirement): Component {
        val option = requirement.options.first()
        val items = option.ingredient.items
        val name = items.getOrNull((System.currentTimeMillis() / NAME_MILLISECONDS % items.size.coerceAtLeast(1)).toInt())
            ?.hoverName
            ?: Component.empty()

        val color = if (menu.inventory.hasMaterials(requirement)) {
            ChatFormatting.GREEN
        }
        else {
            ChatFormatting.GRAY
        }

        return Component.literal("${requirement.countNeeded(option)}x ").append(name).withStyle(color)
    }

    companion object {
        private val TEXTURE = resource("textures/gui/container/heavy_assembly_station.png")
        private const val COLUMNS = 4
        private const val ROWS = 3
        private const val CELL_SIZE = 18
        private const val LIST_X = 67
        private const val LIST_Y = 18
        private const val CELL_U = 176
        private const val SCROLLBAR_X = 142
        private const val SCROLLBAR_HEIGHT = 54
        private const val KNOB_V = 36
        private const val KNOB_WIDTH = 4
        private const val KNOB_HEIGHT = 10
        private const val WEAR_X = 152
        private const val WEAR_Y = 40
        private const val WEAR_WIDTH = 16
        private const val WEAR_HEIGHT = 2
        private const val WEAR_COLOR = 0xFFC79B38.toInt()
        private const val PROGRESS_WIDTH = 14
        private const val PROGRESS_COLOR = 0xFFFCA32A.toInt()
        private const val PROGRESS_BACKGROUND = 0xFF202020.toInt()
        private const val OVERLAY_DEPTH = 300.0
        private const val STATUS_X = 8
        private const val STATUS_Y = 74
        private const val LABEL_COLOR = 0x404040
        private const val NAME_MILLISECONDS = 1000L
    }
}

//#endregion

//#region Visual

class HeavyAssemblyStationBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: HeavyAssemblyStationBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<HeavyAssemblyStationBlockEntity>(ctx, blockEntity, partialTick) {
    private val arcs = ElectricArcRenderer(ctx.instancerProvider(), Vec3.atLowerCornerOf(visualPosition))
    private val work = createInstance(FlwModels.HEAVY_ASSEMBLY_STATION_WORK)
    private val gantry = createInstance(FlwModels.HEAVY_ASSEMBLY_STATION_GANTRY)
    private val carriage = createInstance(FlwModels.HEAVY_ASSEMBLY_STATION_CARRIAGE)

    private val flash = ctx.instancerProvider()
        .instancer(
            InstanceTypes.TRANSFORMED,
            PartialModelHelper.applyMaterial(FlwModels.HEAVY_ASSEMBLY_STATION_FLASH, FlwMaterials.GLOWING)
        )
        .createInstance()

    init {
        createInstance(FlwModels.HEAVY_ASSEMBLY_STATION_CABINET).toMachineFrame().setChanged()
        createInstance(FlwModels.HEAVY_ASSEMBLY_STATION_TABLE).toMachineFrame().translate(0.0, 0.0, -1.0).setChanged()
        pose()
    }

    override fun pose() {
        val state = blockEntity.state
        val phase = blockEntity.phaseAt(Minecraft.getInstance().partialTick.toDouble())
        val torch = TorchPosition.at(phase % 1.0)

        if (state.hasWork) {
            work.toMachineFrame().translate(0.0, 0.0, -1.0).setChanged()
        }
        else {
            work.setZeroTransform().setChanged()
        }

        gantry.toMachineFrame()
            .translate(torch.gantryOffset, 0.0, -1.0)
            .setChanged()

        carriage.toMachineFrame()
            .translate(torch.gantryOffset, 0.0, torch.carriageOffset - 1.0)
            .setChanged()

        poseFlash(torch, state.isWelding && torch.isOnSeam)
        arcs.pose(blockEntity.arcs.active, level.gameTime)
    }

    private fun poseFlash(torch: TorchPosition, isVisible: Boolean) {
        if (!isVisible) {
            flash.setZeroTransform().setChanged()

            return
        }

        val size = 0.5f + 0.9f * Random.nextFloat()
        val shade = 0.75 + 0.25 * Random.nextDouble()

        flash.toMachineFrame()
            .translate(
                HeavyAssemblyStationBlockEntity.TORCH_X + torch.gantryOffset,
                HeavyAssemblyStationBlockEntity.SEAM_HEIGHT,
                torch.carriageOffset - 1.0
            )
            .rotateYDegrees(360.0f * Random.nextFloat())
            .rotateXDegrees(360.0f * Random.nextFloat())
            .scale(size)
            .translate(-0.5, -0.5, -0.5)

        flash.color((220 * shade).toInt(), (238 * shade).toInt(), 0xFF, 0xFF).setChanged()
    }

    override fun _delete() {
        super._delete()
        arcs.delete()
        flash.delete()
    }
}

//#endregion
