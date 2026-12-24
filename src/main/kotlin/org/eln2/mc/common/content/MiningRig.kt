@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.BlockParticleOption
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.LevelEvent
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.common.Tags
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.FakePlayerFactory
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.event.level.BlockEvent
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemHandlerHelper
import net.minecraftforge.items.ItemStackHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.Pole
import org.ageseries.libage.sim.electrical.Capacitor
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.PowerConsumer
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.loadNbt
import org.eln2.mc.extensions.saveNbt
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

//#region Model

data class MiningRigOptions(
    val ratedPower: Quantity<Power>,
    val inputResistance: Quantity<Resistance>,
    val inputCapacitance: Quantity<Capacitance>,
    val minEquivalentResistance: Quantity<Resistance>,
    val breakdownPotential: Quantity<Potential>,
    val baseEnergy: Quantity<Energy>,
    val energyPerHardness: Quantity<Energy>,
    val energyPerMeter: Quantity<Energy>,
    val retractionEnergy: Quantity<Energy>,
    val radius: Int,
    val ratedAngularVelocity: Quantity<AngularVelocity>
) {
    fun excavationEnergy(hardness: Double, horizontalDistance: Double) =
        !baseEnergy + !energyPerHardness * hardness + !energyPerMeter * horizontalDistance
}

enum class MiningRigStatus(val translationKey: String, val isWorking: Boolean) {
    Drilling("drilling", true),
    Extracting("extracting", true),
    Retracting("retracting", true),
    NeedsCasing("needs_casing", false),
    OutputFull("output_full", false),
    OilStruck("oil_struck", false),
    Finished("finished", false),
    Paused("paused", false),
    SwitchedOff("switched_off", false),
    NoPower("no_power", false),
    ReversedPolarity("reversed_polarity", false);
}

enum class MiningRigTask(val translationKey: String) {
    Mine("mine"),
    Retract("retract"),
    Rest("rest");
}

//#endregion

//#region Cell

class MiningRigElectricalObject(cell: MiningRigCell) : ElectricalObject<MiningRigCell>(cell), PersistentObject {
    val inputResistor = Resistor().also { it.resistance = !cell.options.inputResistance }
    val inputCapacitor = Capacitor().also { it.capacitance = !cell.options.inputCapacitance }
    val inputConsumer = PowerConsumer().also { it.minEquivalentResistance = !cell.options.minEquivalentResistance }
    val signalResistor = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }

    var isRemoteControlled = false
        private set

    val command: Double
        get() = if (isRemoteControlled) {
            (signalResistor.potential / MAX_SIGNAL).coerceIn(0.0, 1.0)
        }
        else {
            1.0
        }

    override fun offerPolar(remote: ElectricalObject<*>) =
        when (cell.electricalMap.evaluateOrNull(cell, remote.cell)) {
            Pole.Positive -> inputResistor.positive
            Pole.Negative -> inputCapacitor.negative
            null -> signalResistor.positive
        }

    override fun addComponents(circuit: ElectricalComponentSet) {
        circuit.add(inputResistor)
        circuit.add(inputCapacitor)
        circuit.add(inputConsumer)
        circuit.add(signalResistor)
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)
        map.join(inputResistor.negative, inputCapacitor.positive)
        map.join(inputCapacitor.positive, inputConsumer.positive)
        map.join(inputCapacitor.negative, inputConsumer.negative)
        map.ground(signalResistor.negative)

        isRemoteControlled = connections.any { cell.signalMap.evaluates(cell, it.cell) }
    }

    override fun saveObjectNbt() = CompoundTag().also {
        it.put(CAPACITOR, inputCapacitor.saveNbt())
    }

    override fun loadObjectNbt(tag: CompoundTag) {
        inputCapacitor.loadNbt(tag.getCompound(CAPACITOR))
    }

    companion object {
        private const val CAPACITOR = "capacitor"
    }
}

class MiningRigCell(
    ci: CellCreateInfo,
    val electricalMap: PoleMap,
    val signalMap: MonopoleMap,
    val options: MiningRigOptions
) : Cell(ci), SidedElectrical<MiningRigCell> {
    @SimObject
    val electrical = MiningRigElectricalObject(this)

    @Behavior
    val dielectricBreakdown = DielectricBreakdownBehavior.create(this).also {
        it.addPort(electrical.inputConsumer, !options.breakdownPotential, !options.breakdownPotential)
    }

    @CrossThreadAccess @Volatile
    var isWorking = false

    var inputPower = Quantity<Power>(0.0)
        private set

    var angularVelocity = 0.0
        private set

    private var angle = 0.0
    private var work = 0.0

    val rotationState get() = RotatingKineticState(angle, angularVelocity)

    val supplyStatus: MiningRigStatus?
        get() = when {
            electrical.command < COMMAND_EPSILON -> MiningRigStatus.SwitchedOff
            electrical.inputCapacitor.potential < -REVERSED_POTENTIAL -> MiningRigStatus.ReversedPolarity
            isWorking && !inputPower < MIN_WORKING_POWER -> MiningRigStatus.NoPower
            else -> null
        }

    @Replicator
    fun replicator(target: MiningRigBlockEntity) = MiningRigReplicator(this, target)

    override fun getElectricalSizeOnSide(side: Base6Direction3d, targetCell: Cell) = when {
        signalMap.evaluates(this, targetCell) -> ElectricalSize.Signal
        electricalMap.evaluateOrNull(this, targetCell) != null -> ElectricalSize.Standard
        else -> null
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
        subscribers.addPost(this::simulationPost)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        electrical.inputConsumer.targetPower = if (isWorking) {
            !options.ratedPower * electrical.command
        }
        else {
            0.0
        }
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        val power = max(electrical.inputConsumer.power, 0.0)

        inputPower = Quantity(power)
        work += power * dt

        val targetAngularVelocity = !options.ratedAngularVelocity * sqrt(power / !options.ratedPower)

        angularVelocity += (targetAngularVelocity - angularVelocity) * (1.0 - exp(-dt / SPIN_UP_TIME))

        if (targetAngularVelocity.approxEq(0.0) && angularVelocity < STOPPED_ANGULAR_VELOCITY) {
            angularVelocity = 0.0
        }

        angle = (angle + angularVelocity * dt).mod(2.0 * PI)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        val performedWork = work

        work = 0.0

        (container as? MiningRigBlockEntity)?.excavator?.update(performedWork)
    }

    class MiningRigReplicator(cell: MiningRigCell, private val blockEntity: MiningRigBlockEntity) : ReplicatorBehavior {
        private val rotation = InternalKineticReplicatorBehavior(
            { cell.rotationState },
            { blockEntity.sendRotation(it) },
            cell,
            null
        )

        private var replicatedStroke = MiningRigStroke.RAISED

        override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
            rotation.subscribe(subscribers)
        }

        override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
            rotation.subscribeServerThread(subscribers)
            subscribers.addSubscriber(SubscriberOptions(STROKE_INTERVAL, ServerPhase.End), this::replicateStroke)
        }

        private fun replicateStroke(dt: Double, phase: ServerPhase) {
            val stroke = blockEntity.excavator.stroke

            if (stroke.isCloseTo(replicatedStroke)) {
                return
            }

            replicatedStroke = stroke
            blockEntity.sendStroke(stroke)
        }
    }

    companion object {
        private const val COMMAND_EPSILON = 0.01
        private const val REVERSED_POTENTIAL = 1.0
        private const val MIN_WORKING_POWER = 1.0
        private const val SPIN_UP_TIME = 0.4
        private const val STOPPED_ANGULAR_VELOCITY = 0.05
        private const val STROKE_INTERVAL = 4
    }
}

data class MiningRigStroke(val extension: Double) {
    fun isCloseTo(other: MiningRigStroke) = extension.approxEq(other.extension, TOLERANCE)

    companion object {
        private const val TOLERANCE = 0.01

        val RAISED = MiningRigStroke(0.0)

        fun serialize(stroke: MiningRigStroke, buffer: FriendlyByteBuf) {
            buffer.writeFloat(stroke.extension.toFloat())
        }

        fun deserialize(buffer: FriendlyByteBuf) = MiningRigStroke(buffer.readFloat().toDouble())
    }
}

//#endregion

//#region Excavator

object BlockProtection {
    fun allowsBreaking(level: ServerLevel, position: BlockPos): Boolean {
        val event = BlockEvent.BreakEvent(
            level, position, level.getBlockState(position), FakePlayerFactory.getMinecraft(level)
        )

        return !MinecraftForge.EVENT_BUS.post(event)
    }
}

class MiningRigExcavator(private val blockEntity: MiningRigBlockEntity) {
    var task = MiningRigTask.Mine
        private set

    var status = MiningRigStatus.Paused
        private set

    var depth = 0
        private set

    var progress = 0.0
        private set

    val overflow = ArrayList<ItemStack>()

    private val protectedPositions = HashSet<BlockPos>()
    private var isScanned = false
    private var ticksUntilScan = 0
    private var bottom: BlockPos = BlockPos.ZERO
    private var target: BlockPos = BlockPos.ZERO

    private val level get() = blockEntity.level as ServerLevel
    private val options get() = blockEntity.cell.options

    val stroke: MiningRigStroke
        get() = when (status) {
            MiningRigStatus.Drilling -> MiningRigStroke(progress.coerceIn(0.0, 1.0))
            MiningRigStatus.Retracting -> MiningRigStroke((1.0 - progress).coerceIn(0.0, 1.0))
            else -> MiningRigStroke.RAISED
        }

    fun update(work: Double) {
        if (ticksUntilScan-- <= 0) {
            scan()
        }

        if (status.isWorking && work > 0.0) {
            advance(work)
        }

        blockEntity.cell.isWorking = status.isWorking
    }

    fun requestScan() {
        ticksUntilScan = 0
    }

    fun switchTask() {
        task = if (task == MiningRigTask.Mine) {
            MiningRigTask.Retract
        }
        else {
            MiningRigTask.Mine
        }

        progress = 0.0
        blockEntity.setChanged()
        requestScan()
    }

    private fun scan() {
        ticksUntilScan = SCAN_INTERVAL

        val top = blockEntity.blockPos.below()
        val radius = options.radius

        if (!level.hasChunksAt(top.x - radius, top.z - radius, top.x + radius, top.z + radius)) {
            status = MiningRigStatus.Paused
            return
        }

        storeOverflow()
        blockEntity.pushProducts()

        bottom = WellBore.findBottom(level, top)
        depth = top.y - bottom.y

        val ore = findOre()

        status = evaluateStatus(ore != null)

        val nextTarget = when (status) {
            MiningRigStatus.Extracting -> ore!!
            MiningRigStatus.Retracting -> bottom.above()
            else -> bottom
        }

        if (isScanned && nextTarget != target) {
            progress = 0.0
        }

        isScanned = true
        target = nextTarget
    }

    private fun evaluateStatus(hasOre: Boolean): MiningRigStatus {
        if (overflow.isNotEmpty()) {
            return MiningRigStatus.OutputFull
        }

        if (task == MiningRigTask.Rest) {
            return MiningRigStatus.Finished
        }

        if (task == MiningRigTask.Retract) {
            return retractOrFinish()
        }

        if (hasOre) {
            return MiningRigStatus.Extracting
        }

        if (level.getBlockState(bottom).block is OilBearingRockBlock) {
            return MiningRigStatus.OilStruck
        }

        if (!WellBore.isDrillable(level, bottom) || protectedPositions.contains(bottom)) {
            task = MiningRigTask.Retract
            return retractOrFinish()
        }

        return if (blockEntity.casings.getStackInSlot(0).isEmpty) {
            MiningRigStatus.NeedsCasing
        }
        else {
            MiningRigStatus.Drilling
        }
    }

    private fun retractOrFinish(): MiningRigStatus {
        if (depth > 0) {
            return MiningRigStatus.Retracting
        }

        task = MiningRigTask.Rest

        return MiningRigStatus.Finished
    }

    private fun findOre(): BlockPos? {
        if (depth == 0) {
            return null
        }

        val center = bottom.above()
        val radius = options.radius

        return BlockPos.betweenClosed(center.offset(-radius, 0, -radius), center.offset(radius, 0, radius))
            .map { it.immutable() }
            .filter { isOre(it) }
            .minByOrNull { it.distSqr(center) }
    }

    private fun isOre(position: BlockPos) =
        level.getBlockState(position).`is`(Tags.Blocks.ORES) &&
        WellBore.isDrillable(level, position) &&
        !protectedPositions.contains(position)

    private fun requiredEnergy(): Double {
        if (status == MiningRigStatus.Retracting) {
            return !options.retractionEnergy
        }

        val horizontalDistance = sqrt(target.distSqr(bottom.atY(target.y)))

        return options.excavationEnergy(WellBore.hardness(level, target), horizontalDistance)
    }

    private fun advance(work: Double) {
        progress += work / requiredEnergy()
        blockEntity.setChanged()

        if (progress < 1.0) {
            return
        }

        scan()

        if (progress < 1.0) {
            return
        }

        progress = 0.0

        when (status) {
            MiningRigStatus.Drilling -> drill()
            MiningRigStatus.Extracting -> extract()
            MiningRigStatus.Retracting -> retract()
            else -> { }
        }

        scan()
    }

    private fun drill() {
        if (!isBreakingAllowed() || blockEntity.casings.extractItem(0, 1, false).isEmpty) {
            return
        }

        if (level.getBlockState(target).`is`(Tags.Blocks.ORES)) {
            storeDrops()
        }

        WellBore.placeCasing(level, target)
    }

    private fun extract() {
        if (!isBreakingAllowed()) {
            return
        }

        storeDrops()
        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, target, Block.getId(level.getBlockState(target)))
        level.setBlockAndUpdate(target, backfill())
    }

    private fun retract() {
        val casing = ItemStack(Eln2Petroleum.WELL_CASING.item.get())

        level.setBlockAndUpdate(target, backfill())
        store(blockEntity.casings.insertItem(0, casing, false))
    }

    private fun isBreakingAllowed(): Boolean {
        if (BlockProtection.allowsBreaking(level, target)) {
            return true
        }

        protectedPositions.add(target)

        return false
    }

    private fun backfill(): BlockState = when {
        level.dimensionType().ultraWarm() -> Blocks.NETHERRACK
        target.y < 0 -> Blocks.COBBLED_DEEPSLATE
        else -> Blocks.COBBLESTONE
    }.defaultBlockState()

    private fun storeDrops() {
        Block.getDrops(level.getBlockState(target), level, target, null, null, TOOL).forEach { store(it) }
    }

    private fun store(stack: ItemStack) {
        val remaining = ItemHandlerHelper.insertItemStacked(blockEntity.products, stack, false)

        if (!remaining.isEmpty) {
            overflow.add(remaining)
        }
    }

    private fun storeOverflow() {
        val stacks = overflow.toList()

        overflow.clear()
        stacks.forEach { store(it) }
    }

    fun saveNbt() = CompoundTag().also { tag ->
        tag.putInt(TASK, task.ordinal)
        tag.putDouble(PROGRESS, progress)

        tag.put(OVERFLOW, ListTag().also { list ->
            overflow.forEach { list.add(it.save(CompoundTag())) }
        })
    }

    fun loadNbt(tag: CompoundTag) {
        task = MiningRigTask.entries.getOrElse(tag.getInt(TASK)) { MiningRigTask.Mine }
        progress = tag.getDouble(PROGRESS)

        overflow.clear()
        tag.getList(OVERFLOW, Tag.TAG_COMPOUND.toInt()).forEach { overflow.add(ItemStack.of(it as CompoundTag)) }
    }

    companion object {
        private const val SCAN_INTERVAL = 20
        private const val TASK = "task"
        private const val PROGRESS = "progress"
        private const val OVERFLOW = "overflow"

        private val TOOL get() = ItemStack(Items.DIAMOND_PICKAXE)
    }
}

//#endregion

//#region Block

class MiningRigItemHandler(private val casings: IItemHandler, private val products: IItemHandler) : IItemHandler {
    override fun getSlots() = products.slots + 1

    override fun getStackInSlot(slot: Int): ItemStack = if (slot == 0) {
        casings.getStackInSlot(0)
    }
    else {
        products.getStackInSlot(slot - 1)
    }

    override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack = if (slot == 0) {
        casings.insertItem(0, stack, simulate)
    }
    else {
        stack
    }

    override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack = if (slot == 0) {
        ItemStack.EMPTY
    }
    else {
        products.extractItem(slot - 1, amount, simulate)
    }

    override fun getSlotLimit(slot: Int) = if (slot == 0) {
        casings.getSlotLimit(0)
    }
    else {
        products.getSlotLimit(slot - 1)
    }

    override fun isItemValid(slot: Int, stack: ItemStack) = slot == 0 && casings.isItemValid(0, stack)
}

class MiningRigBlock : UprightHorizontalDirectionCellBlock<MiningRigCell>() {
    override fun getCellProvider() = Eln2Processing.MINING_RIG_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = MiningRigBlockEntity(pPos, pState)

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
            (blockEntity as? MiningRigBlockEntity)?.clientTick()
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        pTooltip.add(
            Component.translatable("tooltip.$MODID.mining_rig.reach", Eln2Processing.MINING_RIG_OPTIONS.radius)
                .withStyle(ChatFormatting.GRAY)
        )

        pTooltip.add(Component.translatable("tooltip.$MODID.mining_rig.casings").withStyle(ChatFormatting.GRAY))
    }

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult {
        val blockEntity = pLevel.getBlockEntity(pPos) as? MiningRigBlockEntity
            ?: return InteractionResult.PASS

        return blockEntity.interact(pPlayer, pHand)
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
            (pLevel.getBlockEntity(pPos) as? MiningRigBlockEntity)?.also {
                it.dropContents()
                it.destroyDelegates()
            }
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

class MiningRigBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<MiningRigCell>(pos, state, Eln2Processing.MINING_RIG_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<MiningRigBlockEntity>,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Processing.MINING_RIG_DELEGATE_MAP.value

    val casings = WellCasingHandler {
        setChanged()
        excavator.requestScan()
    }

    val products = object : ItemStackHandler(PRODUCT_SLOTS) {
        override fun onContentsChanged(slot: Int) {
            setChanged()

            if (excavator.overflow.isNotEmpty()) {
                excavator.requestScan()
            }
        }
    }

    val excavator = MiningRigExcavator(this)

    private val itemLazy = LazyOptional.of { MiningRigItemHandler(casings, products) }

    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    @ClientOnly
    var stroke = MiningRigStroke.RAISED
        private set

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<MiningRigBlockEntity>? = null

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
    ) = interact(pPlayer, pHand)

    fun interact(player: Player, hand: InteractionHand): InteractionResult {
        val stack = player.getItemInHand(hand)

        if (casings.isItemValid(0, stack)) {
            return casings.insertFrom(player, hand)
        }

        if (!stack.isEmpty || hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS
        }

        if (level!!.isClientSide) {
            return InteractionResult.SUCCESS
        }

        if (player.isShiftKeyDown) {
            excavator.switchTask()

            player.displayClientMessage(
                Component.translatable("message.$MODID.mining_rig.${excavator.task.translationKey}"),
                true
            )
        }
        else {
            giveProducts(player)
        }

        return InteractionResult.SUCCESS
    }

    private fun giveProducts(player: Player) {
        for (slot in 0 until products.slots) {
            ItemHandlerHelper.giveItemToPlayer(player, products.extractItem(slot, Int.MAX_VALUE, false))
        }
    }

    @ServerOnly
    fun pushProducts() {
        val side = representativeFacing

        val receiver = level!!.getBlockEntity(blockPos.relative(side))
            ?.getCapability(ForgeCapabilities.ITEM_HANDLER, side.opposite)
            ?.resolve()
            ?.orElse(null)
            ?: return

        for (slot in 0 until products.slots) {
            val stack = products.getStackInSlot(slot)

            if (stack.isEmpty) {
                continue
            }

            val remaining = ItemHandlerHelper.insertItemStacked(receiver, stack.copy(), false)

            if (remaining.count != stack.count) {
                products.setStackInSlot(slot, remaining)
            }
        }
    }

    @ServerOnly
    fun dropContents() {
        val stacks = List(products.slots) { products.getStackInSlot(it) } +
            casings.getStackInSlot(0) +
            excavator.overflow

        stacks.forEach {
            Containers.dropItemStack(level!!, blockPos.x.toDouble(), blockPos.y.toDouble(), blockPos.z.toDouble(), it)
        }
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<RotatingKineticState>(RotatingKineticState::deserialize) {
            rotation.load(it)
        }

        handler.withHandler<MiningRigStroke>(MiningRigStroke::deserialize) {
            stroke = it
        }
    }

    @ServerOnly
    fun sendRotation(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    fun sendStroke(stroke: MiningRigStroke) {
        sendBulkPacket(MiningRigStroke::serialize, stroke)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendRotation(cell.rotationState)
            sendStroke(excavator.stroke)
        }

        return super.getUpdateTag()
    }

    @ClientOnly
    fun clientTick() {
        startSound()
        emitCuttings()
    }

    @ClientOnly
    private val activity: Double
        get() = abs(rotation.angularVelocity) / !Eln2Processing.MINING_RIG_OPTIONS.ratedAngularVelocity

    @ClientOnly
    private fun emitCuttings() {
        val level = this.level!!
        val random = level.random

        if (random.nextDouble() > CUTTINGS_RATE * activity) {
            return
        }

        val angle = random.nextDouble() * 2.0 * PI

        level.addParticle(
            BlockParticleOption(ParticleTypes.BLOCK, Blocks.STONE.defaultBlockState()).setPos(blockPos.below()),
            blockPos.x + 0.5 + CUTTINGS_RADIUS * cos(angle),
            blockPos.y + CUTTINGS_HEIGHT,
            blockPos.z + 0.5 + CUTTINGS_RADIUS * sin(angle),
            0.0, 0.1, 0.0
        )
    }

    @ClientOnly
    private fun startSound() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(this, Eln2Processing.CRUSHER_SOUND.get()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = if (activity < SILENT_ACTIVITY) {
                    SoundInfo.QUIET
                }
                else {
                    SoundInfo(
                        pitch = (0.6 + 0.3 * activity).coerceIn(0.5, 1.5),
                        volume = (0.5 * activity).coerceIn(0.0, 1.0)
                    )
                }
            }

            sound.registerOnAudioManager()
        }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(CASINGS, casings.serializeNBT())
        pTag.put(PRODUCTS, products.serializeNBT())
        pTag.put(EXCAVATOR, excavator.saveNbt())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        casings.deserializeNBT(pTag.getCompound(CASINGS))
        products.deserializeNBT(pTag.getCompound(PRODUCTS))
        excavator.loadNbt(pTag.getCompound(EXCAVATOR))
    }

    val status: MiningRigStatus
        get() {
            val status = excavator.status

            return if (status.isWorking) {
                cell.supplyStatus ?: status
            }
            else {
                status
            }
        }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(
            Component.translatable("waila.$MODID.mining_rig_status").append(": ").append(
                Component.translatable("waila.$MODID.mining_rig_status.${status.translationKey}")
            )
        )

        builder.translateRow("well_depth", "${excavator.depth} m")

        if (excavator.status.isWorking) {
            builder.progress(excavator.progress)
        }

        builder.translateRow("well_casings", casings.getStackInSlot(0).count.toString())
        builder.translateRow("mined_items", (0 until products.slots).sumOf { products.getStackInSlot(it).count }.toString())
        builder.quantityInput(cell.inputPower)
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        const val PRODUCT_SLOTS = 9

        private const val CASINGS = "casings"
        private const val PRODUCTS = "products"
        private const val EXCAVATOR = "excavator"
        private const val CUTTINGS_RATE = 0.5
        private const val CUTTINGS_RADIUS = 0.2
        private const val CUTTINGS_HEIGHT = 0.4
        private const val SILENT_ACTIVITY = 0.02
    }
}

//#endregion

//#region Visual

class MiningRigBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: MiningRigBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<MiningRigBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)
    private val extension = FramerateIndependentSmoother1d(STROKE_SMOOTHING)

    private val tower = createInstance(FlwModels.MINING_RIG_TOWER)
    private val head = createInstance(FlwModels.MINING_RIG_HEAD)
    private val string = createInstance(FlwModels.MINING_RIG_STRING)
    private val cable = createInstance(FlwModels.MINING_RIG_CABLE)

    init {
        tower.toMachineFrame().lift(MODEL_LIFT).setChanged()
        pose()
    }

    private fun TransformedInstance.lift(height: Double) = this.translate(0.0, height, 0.0)

    override fun pose() {
        extension.update(blockEntity.stroke.extension)

        val descent = extension.value

        head.toMachineFrame()
            .lift(MODEL_LIFT - descent)
            .setChanged()

        string.toMachineFrame()
            .lift(STRING_LIFT - descent)
            .translate(0.5, 0.0, 0.5)
            .rotateY(-rotation.update().toFloat())
            .translate(-0.5, 0.0, -0.5)
            .setChanged()

        cable.toMachineFrame()
            .lift(HEAD_TOP - descent)
            .scale(1.0f, (CROWN_HEIGHT - HEAD_TOP + descent).toFloat(), 1.0f)
            .setChanged()
    }

    companion object {
        private const val STROKE_SMOOTHING = 0.15
        private const val MODEL_LIFT = 1.0
        private const val STRING_LIFT = 2.0 / 16.0
        private const val HEAD_TOP = 43.6 / 16.0
        private const val CROWN_HEIGHT = 46.0 / 16.0
    }
}

//#endregion
