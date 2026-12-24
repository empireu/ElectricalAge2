@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.instance.Instance
import dev.engine_room.flywheel.api.visual.DynamicVisual
import dev.engine_room.flywheel.api.visual.SectionTrackedVisual
import dev.engine_room.flywheel.api.visual.ShaderLightVisual
import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import dev.engine_room.flywheel.lib.visual.AbstractBlockEntityVisual
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.LevelEvent
import net.minecraft.world.level.block.RotatedPillarBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.items.ItemStackHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.kinetic.KineticDouble
import org.ageseries.libage.sim.kinetic.KineticExtension
import org.ageseries.libage.sim.kinetic.KineticNodeSet
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IFractionalFluidHandler
import org.eln2.mc.common.fluids.foundation.MultipleFractionalFluidTank
import org.eln2.mc.common.fluids.foundation.PhysicalFluidManager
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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

//#region Model

data class PumpjackOptions(
    val node: FrictionNodeDescription,
    val maxTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val shaftTurnsPerStroke: Int,
    val strokeVolume: Double,
    val pumpEfficiency: Double,
    val loadRipple: Double,
    val drillingTorque: Quantity<Torque>,
    val drillingBaseEnergy: Quantity<Energy>,
    val drillingEnergyPerHardness: Quantity<Energy>,
    val tankCapacity: Double
) {
    fun strokeEnergy(density: Double, lift: Double) = strokeVolume * density * GRAVITY * lift / pumpEfficiency

    fun pumpingTorque(density: Double, lift: Double, crankAngle: Double): Double {
        val average = strokeEnergy(density, lift) / (2.0 * PI * shaftTurnsPerStroke)

        return average * (1.0 + loadRipple * sin(crankAngle))
    }

    fun drillingEnergy(hardness: Double) = !drillingBaseEnergy + !drillingEnergyPerHardness * hardness

    companion object {
        private const val GRAVITY = 9.81
    }
}

sealed interface PumpjackLoad {
    object None : PumpjackLoad

    object Drilling : PumpjackLoad

    class Pumping(val density: Double, val lift: Double) : PumpjackLoad
}

object PumpjackLinkage {
    const val CRANK_Y = 1.25
    const val CRANK_Z = 0.5
    const val CRANK_RADIUS = 0.45
    const val PIVOT_Y = 2.75
    const val PIVOT_Z = -1.0
    const val BEAM_ARM = 1.5
    const val PITMAN_LENGTH = 1.5

    fun pinY(crankAngle: Double) = CRANK_Y + CRANK_RADIUS * cos(crankAngle)

    fun pinZ(crankAngle: Double) = CRANK_Z + CRANK_RADIUS * sin(crankAngle)

    fun beamElevation(crankAngle: Double): Double {
        val offsetY = pinY(crankAngle) - PIVOT_Y
        val offsetZ = pinZ(crankAngle) - PIVOT_Z
        val distance = hypot(offsetY, offsetZ)

        val cosine = (BEAM_ARM * BEAM_ARM + distance * distance - PITMAN_LENGTH * PITMAN_LENGTH) /
            (2.0 * BEAM_ARM * distance)

        return atan2(offsetY, offsetZ) + acos(cosine.coerceIn(-1.0, 1.0))
    }

    fun pitmanAngle(crankAngle: Double): Double {
        val elevation = beamElevation(crankAngle)
        val tailY = PIVOT_Y + BEAM_ARM * sin(elevation)
        val tailZ = PIVOT_Z + BEAM_ARM * cos(elevation)

        return atan2(tailZ - pinZ(crankAngle), tailY - pinY(crankAngle))
    }

    fun rodDisplacement(crankAngle: Double) = -BEAM_ARM * beamElevation(crankAngle)
}

//#endregion

//#region Cell

class PumpjackKineticObject(cell: PumpjackCell) : KineticObject<PumpjackCell>(cell), PersistentObject {
    val node = KineticDouble(false)

    init {
        cell.options.node.applyTo(node)
        node.setSafeTorque(cell.options.maxTorque)
    }

    override fun addNodes(builder: KineticNodeSet) {
        builder.add(node)
    }

    override fun offerExtension(remote: KineticObject<*>): KineticExtension? = node.chooseExtension(cell.kineticMap, remote)

    override fun saveObjectNbt() = node.saveNbt()

    override fun loadObjectNbt(tag: CompoundTag) = node.loadNbt(tag)
}

class PumpjackCell(
    ci: CellCreateInfo,
    override val kineticMap: PoleMap,
    val options: PumpjackOptions
) : Cell(ci), SidedKineticMapped<PumpjackCell> {
    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    @SimObject
    val kinetic = PumpjackKineticObject(this)

    @Behavior
    val breakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @Behavior
    val stress = KineticStressBehavior.create(options.maxTorque, this, kinetic.node)

    @CrossThreadAccess @Volatile
    var load: PumpjackLoad = PumpjackLoad.None

    var crankAngle = 0.0
        private set

    var loadTorque = 0.0
        private set

    private var pumpedVolume = 0.0
    private var drillingWork = 0.0
    private var speedBeforeStep = 0.0

    val crankState
        get() = RotatingKineticState(crankAngle, kinetic.node.angularVelocity / options.shaftTurnsPerStroke)

    @Replicator
    fun replicator(target: PumpjackBlockEntity) = PumpjackReplicator(this, target)

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
        subscribers.addPost(this::simulationPost)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        loadTorque = when (val load = this.load) {
            PumpjackLoad.None -> 0.0
            PumpjackLoad.Drilling -> !options.drillingTorque
            is PumpjackLoad.Pumping -> options.pumpingTorque(load.density, load.lift, crankAngle)
        }

        val friction = options.node.frictionDescription

        speedBeforeStep = kinetic.node.angularVelocity
        kinetic.node.coulombFriction = !friction.coulombFriction + loadTorque
        kinetic.node.staticFriction = !friction.staticThreshold + loadTorque
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        val shaftDisplacement = 0.5 * (speedBeforeStep + kinetic.node.angularVelocity) * dt

        if (shaftDisplacement.approxEq(0.0, DISPLACEMENT_EPSILON)) {
            return
        }

        val crankDisplacement = shaftDisplacement / options.shaftTurnsPerStroke
        val middleAngle = crankAngle + 0.5 * crankDisplacement

        when (load) {
            PumpjackLoad.None -> { }

            PumpjackLoad.Drilling -> {
                drillingWork += loadTorque * abs(shaftDisplacement)
            }

            is PumpjackLoad.Pumping -> {
                pumpedVolume += 0.5 * options.strokeVolume * max(0.0, sin(middleAngle) * crankDisplacement)
            }
        }

        crankAngle = (crankAngle + crankDisplacement).mod(2.0 * PI)
        setChanged()
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        val volume = pumpedVolume
        val work = drillingWork

        pumpedVolume = 0.0
        drillingWork = 0.0

        (container as? PumpjackBlockEntity)?.well?.update(dt, volume, work)
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(CRANK_ANGLE, crankAngle)
    }

    override fun loadCellData(tag: CompoundTag) {
        crankAngle = tag.getDouble(CRANK_ANGLE)
    }

    class PumpjackReplicator(cell: PumpjackCell, blockEntity: PumpjackBlockEntity) : ReplicatorBehavior {
        private val shaft = InternalKineticReplicatorBehavior(
            RotatingKineticState.accessor(cell.kinetic.node),
            { blockEntity.sendRotation(PumpjackBlockEntity.SHAFT, it) },
            cell,
            cell.kinetic.node::simulation
        )

        private val crank = InternalKineticReplicatorBehavior(
            { cell.crankState },
            { blockEntity.sendRotation(PumpjackBlockEntity.CRANK, it) },
            cell,
            null
        )

        override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
            shaft.subscribe(subscribers)
            crank.subscribe(subscribers)
        }

        override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
            shaft.subscribeServerThread(subscribers)
            crank.subscribeServerThread(subscribers)
        }
    }

    companion object {
        private const val CRANK_ANGLE = "crankAngle"
        private const val DISPLACEMENT_EPSILON = 1e-9
    }
}

//#endregion

//#region Well

class WellCasingBlock : RotatedPillarBlock(
    BlockBehaviour.Properties.copy(Blocks.IRON_BARS)
        .strength(3.0f, 6.0f)
        .requiresCorrectToolForDrops()
) {
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getShape(
        pState: BlockState,
        pLevel: BlockGetter,
        pPos: BlockPos,
        pContext: CollisionContext
    ): VoxelShape = SHAPES.getValue(pState.getValue(AXIS))

    companion object {
        private val SHAPES = mapOf(
            Direction.Axis.X to box(0.0, 4.0, 4.0, 16.0, 12.0, 12.0),
            Direction.Axis.Y to box(4.0, 0.0, 4.0, 12.0, 16.0, 12.0),
            Direction.Axis.Z to box(4.0, 4.0, 0.0, 12.0, 12.0, 16.0)
        )
    }
}

class PumpjackWell(private val blockEntity: PumpjackBlockEntity) {
    enum class Status(val translationKey: String) {
        Pumping("pumping"),
        Drilling("drilling"),
        NeedsCasing("needs_casing"),
        TankFull("tank_full"),
        Blocked("blocked");
    }

    var status = Status.Blocked
        private set

    var depth = 0
        private set

    var drillingProgress = 0.0
        private set

    var flowRate = 0.0
        private set

    private var isScanned = false
    private var ticksUntilScan = 0
    private var bottom: BlockPos = BlockPos.ZERO
    private var remainingOil = 0.0
    private var reservoir = ArrayList<BlockPos>()

    private val level get() = blockEntity.level!!
    private val options get() = blockEntity.cell.options

    val reservoirBlockCount get() = reservoir.size

    fun update(dt: Double, pumpedVolume: Double, drillingWork: Double) {
        if (ticksUntilScan-- <= 0) {
            scan()
        }

        when (status) {
            Status.Pumping -> pump(dt, pumpedVolume)
            Status.Drilling -> drill(drillingWork)
            else -> flowRate = 0.0
        }

        updateLoad()
    }

    fun requestScan() {
        ticksUntilScan = 0
    }

    private fun scan() {
        ticksUntilScan = SCAN_INTERVAL

        val top = blockEntity.wellheadPos.below()
        val position = top.mutable()

        while (level.getBlockState(position).`is`(Eln2Petroleum.WELL_CASING.get())) {
            position.move(Direction.DOWN)
        }

        if (!isScanned || position != bottom) {
            if (isScanned) {
                drillingProgress = 0.0
            }

            isScanned = true
            bottom = position.immutable()
            depth = top.y - bottom.y
            reservoir.clear()
        }

        status = evaluateStatus()
    }

    private fun evaluateStatus(): Status {
        val state = level.getBlockState(bottom)

        if (state.block is OilBearingRockBlock) {
            if (reservoir.isEmpty()) {
                reservoir = OilReservoir.survey(level, bottom)
            }

            if (reservoir.isNotEmpty() || remainingOil > 0.0) {
                return if (blockEntity.tank.remainingCapacity < TANK_FULL_MARGIN) {
                    Status.TankFull
                }
                else {
                    Status.Pumping
                }
            }
        }

        if (!isDrillable(state)) {
            return Status.Blocked
        }

        return if (blockEntity.casings.getStackInSlot(0).isEmpty) {
            Status.NeedsCasing
        }
        else {
            Status.Drilling
        }
    }

    private fun isDrillable(state: BlockState) =
        !level.isOutsideBuildHeight(bottom) &&
        level.getBlockEntity(bottom) == null &&
        state.getDestroySpeed(level, bottom) >= 0.0f

    private fun pump(dt: Double, pumpedVolume: Double) {
        val requested = min(pumpedVolume, blockEntity.tank.remainingCapacity)

        while (remainingOil < requested && reservoir.isNotEmpty()) {
            val released = OilReservoir.tap(level, reservoir.last())

            if (released.approxEq(0.0)) {
                reservoir.removeLast()
            }

            remainingOil += released
        }

        val volume = min(requested, remainingOil)

        flowRate += (volume / dt - flowRate) * FLOW_RATE_SMOOTHING

        if (volume > 0.0) {
            remainingOil -= volume
            blockEntity.tank.mergeStack(FractionalFluidStack(Eln2ForgeFluids.CRUDE_OIL.get(), volume), false)
            blockEntity.tank.incrementVersion()
            blockEntity.setChanged()
        }

        if (volume < requested || blockEntity.tank.remainingCapacity < TANK_FULL_MARGIN) {
            requestScan()
        }
    }

    private fun drill(work: Double) {
        val state = level.getBlockState(bottom)
        val hardness = state.getDestroySpeed(level, bottom).toDouble()

        if (!isDrillable(state)) {
            requestScan()
            return
        }

        drillingProgress += work / options.drillingEnergy(hardness)

        if (work > 0.0) {
            blockEntity.setChanged()
        }

        if (drillingProgress < 1.0) {
            return
        }

        if (blockEntity.casings.extractItem(0, 1, false).isEmpty) {
            requestScan()
            return
        }

        drillingProgress = 0.0

        level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, bottom, Block.getId(state))
        level.setBlockAndUpdate(bottom, Eln2Petroleum.WELL_CASING.get().defaultBlockState())

        requestScan()
    }

    private fun updateLoad() {
        blockEntity.cell.load = when (status) {
            Status.Drilling -> PumpjackLoad.Drilling

            Status.Pumping -> PumpjackLoad.Pumping(
                !PhysicalFluidManager.getPropertiesWithFallback(Eln2ForgeFluids.CRUDE_OIL.get()).density,
                (depth + 1).toDouble()
            )

            else -> PumpjackLoad.None
        }
    }

    fun saveNbt() = CompoundTag().also {
        it.putDouble(REMAINING_OIL, remainingOil)
        it.putDouble(DRILLING_PROGRESS, drillingProgress)
    }

    fun loadNbt(tag: CompoundTag) {
        remainingOil = tag.getDouble(REMAINING_OIL)
        drillingProgress = tag.getDouble(DRILLING_PROGRESS)
    }

    companion object {
        private const val SCAN_INTERVAL = 20
        private const val TANK_FULL_MARGIN = 1.0
        private const val FLOW_RATE_SMOOTHING = 0.02
        private const val REMAINING_OIL = "remainingOil"
        private const val DRILLING_PROGRESS = "drillingProgress"
    }
}

//#endregion

//#region Block

class DrainOnlyFluidHandler(private val tank: MultipleFractionalFluidTank) : IFractionalFluidHandler by tank {
    override fun isFluidValid(tank: Int, stack: FluidStack) = false

    override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction) = 0

    override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) = 0.0
}

class PumpjackBlock : UprightHorizontalDirectionCellBlock<PumpjackCell>() {
    override fun getCellProvider() = Eln2Petroleum.PUMPJACK_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = PumpjackBlockEntity(pPos, pState)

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
            (blockEntity as? PumpjackBlockEntity)?.clientTick()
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
    ): InteractionResult {
        val blockEntity = pLevel.getBlockEntity(pPos) as? PumpjackBlockEntity
            ?: return InteractionResult.PASS

        return blockEntity.insertCasings(pPlayer, pHand)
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
            (pLevel.getBlockEntity(pPos) as? PumpjackBlockEntity)?.also {
                Containers.dropItemStack(
                    pLevel,
                    pPos.x.toDouble(), pPos.y.toDouble(), pPos.z.toDouble(),
                    it.casings.getStackInSlot(0)
                )

                it.destroyDelegates()
            }
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

class PumpjackBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<PumpjackCell>(pos, state, Eln2Petroleum.PUMPJACK_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<PumpjackBlockEntity>,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Petroleum.PUMPJACK_DELEGATE_MAP.value

    val wellheadPos: BlockPos
        get() = MultiblockTransformations.transformMultiblockWorld(representativeFacing, blockPos, WELLHEAD)

    val tank = MultipleFractionalFluidTank(Eln2Petroleum.PUMPJACK_OPTIONS.tankCapacity, true)

    val casings = object : ItemStackHandler(1) {
        override fun isItemValid(slot: Int, stack: ItemStack) = stack.`is`(Eln2Petroleum.WELL_CASING.item.get())

        override fun onContentsChanged(slot: Int) {
            setChanged()
            well.requestScan()
        }
    }

    val well = PumpjackWell(this)

    private val fluidLazy = LazyOptional.of { DrainOnlyFluidHandler(tank) }
    private val itemLazy = LazyOptional.of { casings }

    @ClientOnly
    val rotations = Array(ROTATION_COUNT) { BasicKineticPart.RenderStateImpl() }

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<PumpjackBlockEntity>? = null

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

    override fun onDelegateUse(
        delegate: BlockEntity,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ) = insertCasings(pPlayer, pHand)

    fun insertCasings(player: Player, hand: InteractionHand): InteractionResult {
        val stack = player.getItemInHand(hand)

        if (!casings.isItemValid(0, stack)) {
            return InteractionResult.PASS
        }

        if (level!!.isClientSide) {
            return InteractionResult.SUCCESS
        }

        val remaining = casings.insertItem(0, stack.copy(), false)

        if (remaining.count == stack.count) {
            return InteractionResult.CONSUME
        }

        if (!player.abilities.instabuild) {
            player.setItemInHand(hand, remaining)
        }

        return InteractionResult.SUCCESS
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<RotationPacket>(RotationPacket::deserialize) {
            rotations[it.index].load(it.state)
        }
    }

    @ServerOnly
    fun sendRotation(index: Int, state: RotatingKineticState) {
        sendBulkPacket(RotationPacket::serialize, RotationPacket(index, state))
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendRotation(SHAFT, RotatingKineticState.accessor(cell.kinetic.node).get())
            sendRotation(CRANK, cell.crankState)
        }

        return super.getUpdateTag()
    }

    @ClientOnly
    fun clientTick() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(this, Eln2Kinetic.JOINT_SOUND.get()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = SoundInfo.standardWithKineticScraping(
                    rotations[SHAFT].angularVelocity,
                    !ShaftSound.NOMINAL_ANGULAR_VELOCITY
                )
            }

            sound.registerOnAudioManager()
        }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(CASINGS, casings.serializeNBT())
        pTag.put(WELL, well.saveNbt())
        pTag.putDouble(OIL, tank.amount)
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        casings.deserializeNBT(pTag.getCompound(CASINGS))
        well.loadNbt(pTag.getCompound(WELL))

        tank.fluids.clear()

        val amount = pTag.getDouble(OIL)

        if (amount > 0.0) {
            tank.mergeStack(FractionalFluidStack(Eln2ForgeFluids.CRUDE_OIL.get(), amount), false)
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(
            Component.translatable("waila.$MODID.pumpjack_status").append(": ").append(
                Component.translatable("waila.$MODID.pumpjack_status.${well.status.translationKey}")
            )
        )

        builder.translateRow("well_depth", "${well.depth} m")

        when (well.status) {
            PumpjackWell.Status.Pumping -> {
                builder.translateRow("oil_flow", "%.2f mB/s".format(well.flowRate))
            }

            PumpjackWell.Status.Drilling, PumpjackWell.Status.NeedsCasing -> {
                builder.progress(well.drillingProgress)
                builder.translateRow("well_casings", casings.getStackInSlot(0).count.toString())
            }

            else -> { }
        }

        builder.translateRow("crude_oil_stored", "%.0f / %.0f mB".format(tank.amount, tank.capacity))
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        builder.quantityInput(Quantity<Power>(abs(cell.loadTorque * cell.kinetic.node.angularVelocity), WATT))
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    private data class RotationPacket(val index: Int, val state: RotatingKineticState) {
        companion object {
            fun serialize(packet: RotationPacket, buffer: FriendlyByteBuf) {
                buffer.writeByte(packet.index)
                RotatingKineticState.serialize(packet.state, buffer)
            }

            fun deserialize(buffer: FriendlyByteBuf) = RotationPacket(
                buffer.readByte().toInt(),
                RotatingKineticState.deserialize(buffer)
            )
        }
    }

    companion object {
        const val SHAFT = 0
        const val CRANK = 1
        const val ROTATION_COUNT = 2

        val WELLHEAD = BlockPos(0, 0, -3)

        private const val CASINGS = "casings"
        private const val WELL = "well"
        private const val OIL = "crudeOil"
    }
}

//#endregion

//#region Visual

class PumpjackBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: PumpjackBlockEntity,
    partialTick: Float
) : AbstractBlockEntityVisual<PumpjackBlockEntity>(ctx, blockEntity, partialTick), ShaderLightVisual, SimpleDynamicVisual {
    private val shaftInterpolator = KineticInterpolatorClient()
    private val crankInterpolator = KineticInterpolatorClient()
    private var shaftVersion = -1
    private var crankVersion = -1

    private val base = createInstance(FlwModels.PUMPJACK_BASE)
    private val inputShaft = createInstance(FlwModels.PUMPJACK_INPUT_SHAFT)
    private val crank = createInstance(FlwModels.PUMPJACK_CRANK)
    private val pitman = createInstance(FlwModels.PUMPJACK_PITMAN)
    private val beam = createInstance(FlwModels.PUMPJACK_BEAM)
    private val rod = createInstance(FlwModels.PUMPJACK_ROD)
    private val cable = createInstance(FlwModels.PUMPJACK_CABLE)

    init {
        base.toMachineFrame().toModelFrame().setChanged()
        pose()
    }

    private fun createInstance(model: PartialModel): TransformedInstance = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, PartialModelHelper.applyMaterial(model, FlwMaterials.SMOOTH_LIT))
        .createInstance()

    private fun TransformedInstance.toMachineFrame() = this.setIdentityTransform()
        .translate(visualPosition)
        .center()
        .rotateToFace(blockEntity.representativeFacing)
        .uncenter()

    private fun TransformedInstance.toModelFrame() = this
        .translate(0.0, 0.0, MODEL_OFFSET)
        .scale(MODEL_SCALE)

    private fun TransformedInstance.turnAround(y: Double, z: Double, angle: Double) = this
        .translate(0.0, y, z)
        .rotateX(angle.toFloat())
        .translate(0.0, -y, -z)

    private fun pose() {
        val shaftState = blockEntity.rotations[PumpjackBlockEntity.SHAFT]
        val crankState = blockEntity.rotations[PumpjackBlockEntity.CRANK]

        if (shaftVersion != shaftState.version) {
            shaftVersion = shaftState.version
            shaftInterpolator.applyServerState(shaftState.angle, shaftState.angularVelocity)
        }

        if (crankVersion != crankState.version) {
            crankVersion = crankState.version
            crankInterpolator.applyServerState(crankState.angle, crankState.angularVelocity)
        }

        shaftInterpolator.update()
        crankInterpolator.update()

        val crankAngle = crankInterpolator.clientRotation.ln()

        inputShaft.toMachineFrame()
            .turnAround(INPUT_Y, INPUT_Z, shaftInterpolator.clientRotation.ln())
            .toModelFrame()
            .setChanged()

        crank.toMachineFrame()
            .turnAround(PumpjackLinkage.CRANK_Y, PumpjackLinkage.CRANK_Z, crankAngle)
            .toModelFrame()
            .setChanged()

        pitman.toMachineFrame()
            .translate(
                0.0,
                PumpjackLinkage.pinY(crankAngle) - PumpjackLinkage.CRANK_Y,
                PumpjackLinkage.pinZ(crankAngle) - PumpjackLinkage.CRANK_Z
            )
            .turnAround(PumpjackLinkage.CRANK_Y, PumpjackLinkage.CRANK_Z, PumpjackLinkage.pitmanAngle(crankAngle))
            .toModelFrame()
            .setChanged()

        beam.toMachineFrame()
            .turnAround(PumpjackLinkage.PIVOT_Y, PumpjackLinkage.PIVOT_Z, -PumpjackLinkage.beamElevation(crankAngle))
            .toModelFrame()
            .setChanged()

        val rodDisplacement = PumpjackLinkage.rodDisplacement(crankAngle)
        val carrierY = CARRIER_Y + rodDisplacement

        rod.toMachineFrame()
            .translate(0.0, rodDisplacement, 0.0)
            .toModelFrame()
            .setChanged()

        cable.toMachineFrame()
            .translate(0.0, carrierY, 0.0)
            .scale(1.0f, (PumpjackLinkage.PIVOT_Y - carrierY).toFloat(), 1.0f)
            .toModelFrame()
            .setChanged()
    }

    override fun beginFrame(context: DynamicVisual.Context?) {
        pose()
    }

    override fun updateLight(partialTick: Float) { }

    override fun setSectionCollector(sectionCollector: SectionTrackedVisual.SectionCollector) {
        this.lightSections = sectionCollector

        sectionCollector.sections(
            blockEntity.delegateMap.getTotalSpannedSectionsFat(blockEntity.representativeFacing, pos)
        )
    }

    override fun collectCrumblingInstances(consumer: java.util.function.Consumer<Instance?>) {
        consumer.accept(base)
    }

    override fun _delete() {
        listOf(base, inputShaft, crank, pitman, beam, rod, cable).forEach { it.delete() }
    }

    companion object {
        private const val MODEL_OFFSET = -3.0
        private const val MODEL_SCALE = 2.0f
        private const val INPUT_Y = 0.5
        private const val INPUT_Z = 0.5
        private const val CARRIER_Y = 1.625
    }
}

//#endregion
