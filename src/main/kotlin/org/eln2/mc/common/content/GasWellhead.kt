package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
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
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.client.render.foundation.addScaledParticle
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.containers.AutomationItemHandler
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.MultipleFractionalFluidTank
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3dMask
import org.joml.Quaternionf
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

//#region Model

data class GasWellheadOptions(
    val node: FrictionNodeDescription,
    val maxTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val drillingTorque: Quantity<Torque>,
    val drillingBaseEnergy: Quantity<Energy>,
    val drillingEnergyPerHardness: Quantity<Energy>,
    val tankCapacity: Double,
    val maxFlowRate: Double,
    val fullPressureLevels: Int,
    val minimumPressure: Double
) {
    fun drillingEnergy(hardness: Double) = !drillingBaseEnergy + !drillingEnergyPerHardness * hardness

    fun pressure(levels: Int) = if (levels == 0) {
        0.0
    }
    else {
        (levels.toDouble() / fullPressureLevels).coerceIn(minimumPressure, 1.0)
    }
}

data class GasWellheadState(val pressure: Double, val isFlowing: Boolean) {
    companion object {
        val IDLE = GasWellheadState(0.0, false)

        fun serialize(state: GasWellheadState, buffer: FriendlyByteBuf) {
            buffer.writeFloat(state.pressure.toFloat())
            buffer.writeBoolean(state.isFlowing)
        }

        fun deserialize(buffer: FriendlyByteBuf) = GasWellheadState(buffer.readFloat().toDouble(), buffer.readBoolean())
    }
}

//#endregion

//#region Cell

class GasWellheadCell(
    ci: CellCreateInfo,
    override val kineticMap: MonopoleMap,
    val options: GasWellheadOptions
) : Cell(ci), SidedKineticMonoMapped<GasWellheadCell> {
    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    @SimObject
    val kinetic = ShaftEndObject(this, options.node, options.maxTorque)

    @Behavior
    val breakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @Behavior
    val stress = KineticStressBehavior.create(options.maxTorque, this) {
        kinetic.node.extension.impulse / kinetic.node.simulation.dt
    }

    @CrossThreadAccess @Volatile
    var isDrilling = false

    private var drillingWork = 0.0
    private var speedBeforeStep = 0.0

    @Replicator
    fun replicator(target: GasWellheadBlockEntity) = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(kinetic.node),
        { target.sendRotation(it) },
        this,
        kinetic.node::simulation
    )

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
        subscribers.addPost(this::simulationPost)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        val load = if (isDrilling) {
            !options.drillingTorque
        }
        else {
            0.0
        }

        val friction = options.node.frictionDescription

        speedBeforeStep = kinetic.node.angularVelocity
        kinetic.node.coulombFriction = !friction.coulombFriction + load
        kinetic.node.staticFriction = !friction.staticThreshold + load
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        val displacement = 0.5 * (speedBeforeStep + kinetic.node.angularVelocity) * dt

        if (displacement.approxEq(0.0, DISPLACEMENT_EPSILON)) {
            return
        }

        if (isDrilling) {
            drillingWork += !options.drillingTorque * abs(displacement)
        }

        setChanged()
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        val work = drillingWork

        drillingWork = 0.0

        (container as? GasWellheadBlockEntity)?.well?.update(dt, work)
    }

    companion object {
        private const val DISPLACEMENT_EPSILON = 1e-9
    }
}

//#endregion

//#region Well

class GasWell(private val blockEntity: GasWellheadBlockEntity) {
    enum class Status(val translationKey: String) {
        Flowing("flowing"),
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

    val pressure get() = if (releasedGas > 0.0) {
        max(options.minimumPressure, options.pressure(remainingLevels))
    }
    else {
        options.pressure(remainingLevels)
    }

    private var isScanned = false
    private var ticksUntilScan = 0
    private var bottom: BlockPos = BlockPos.ZERO
    private var protectedPosition: BlockPos? = null
    private var releasedGas = 0.0
    private var remainingLevels = 0
    private var reservoir = ArrayList<BlockPos>()

    private val level get() = blockEntity.level!!
    private val options get() = blockEntity.cell.options

    fun requestScan() {
        ticksUntilScan = 0
    }

    fun update(dt: Double, drillingWork: Double) {
        if (ticksUntilScan-- <= 0) {
            scan()
        }

        when (status) {
            Status.Flowing -> flow(dt)
            Status.Drilling -> drill(drillingWork)
            else -> flowRate = 0.0
        }

        blockEntity.cell.isDrilling = status == Status.Drilling
        blockEntity.sendState(GasWellheadState(pressure, status == Status.Flowing))
    }

    private fun scan() {
        ticksUntilScan = SCAN_INTERVAL

        val top = blockEntity.blockPos.below()
        val position = WellBore.findBottom(level, top)

        if (!isScanned || position != bottom) {
            if (isScanned) {
                drillingProgress = 0.0
            }

            isScanned = true
            bottom = position
            depth = top.y - bottom.y
            reservoir.clear()
            remainingLevels = 0
        }

        status = evaluateStatus()
    }

    private fun evaluateStatus(): Status {
        if (level.getBlockState(bottom).block is GasBearingRockBlock) {
            if (remainingLevels == 0) {
                reservoir = Reservoir.survey(level, bottom)
                remainingLevels = reservoir.sumOf { ReservoirRockBlock.getSaturation(level.getBlockState(it)) ?: 0 }
            }

            if (remainingLevels > 0 || releasedGas > 0.0) {
                return if (blockEntity.tank.remainingCapacity < TANK_FULL_MARGIN) {
                    Status.TankFull
                }
                else {
                    Status.Flowing
                }
            }
        }

        if (!WellBore.isDrillable(level, bottom) || bottom == protectedPosition) {
            return Status.Blocked
        }

        return if (blockEntity.casings.getStackInSlot(0).isEmpty) {
            Status.NeedsCasing
        }
        else {
            Status.Drilling
        }
    }

    private fun flow(dt: Double) {
        val requested = min(options.maxFlowRate * pressure * dt, blockEntity.tank.remainingCapacity)

        while (releasedGas < requested && reservoir.isNotEmpty()) {
            val released = Reservoir.tap(level, reservoir.last())

            if (released.approxEq(0.0)) {
                reservoir.removeLast()
            }
            else {
                remainingLevels--
            }

            releasedGas += released
        }

        if (reservoir.isEmpty()) {
            remainingLevels = 0
        }

        val volume = min(requested, releasedGas)

        flowRate = volume / dt

        if (volume > 0.0) {
            releasedGas -= volume
            blockEntity.tank.mergeStack(FractionalFluidStack(Eln2ForgeFluids.METHANE.get(), volume), false)
            blockEntity.tank.incrementVersion()
            blockEntity.setChanged()
        }

        if (volume < requested || blockEntity.tank.remainingCapacity < TANK_FULL_MARGIN) {
            requestScan()
        }
    }

    private fun drill(work: Double) {
        if (!WellBore.isDrillable(level, bottom)) {
            requestScan()

            return
        }

        drillingProgress += work / options.drillingEnergy(WellBore.hardness(level, bottom))

        if (work > 0.0) {
            blockEntity.setChanged()
        }

        if (drillingProgress < 1.0) {
            return
        }

        requestScan()

        if (!BlockProtection.allowsBreaking(level as ServerLevel, bottom)) {
            protectedPosition = bottom

            return
        }

        if (blockEntity.casings.extractItem(0, 1, false).isEmpty) {
            return
        }

        drillingProgress = 0.0
        WellBore.placeCasing(level, bottom)
    }

    fun saveNbt() = CompoundTag().also {
        it.putDouble(RELEASED_GAS, releasedGas)
        it.putDouble(DRILLING_PROGRESS, drillingProgress)
    }

    fun loadNbt(tag: CompoundTag) {
        releasedGas = tag.getDouble(RELEASED_GAS)
        drillingProgress = tag.getDouble(DRILLING_PROGRESS)
    }

    companion object {
        private const val SCAN_INTERVAL = 20
        private const val TANK_FULL_MARGIN = 1.0
        private const val RELEASED_GAS = "releasedGas"
        private const val DRILLING_PROGRESS = "drillingProgress"
    }
}

//#endregion

//#region Block

class GasWellheadBlock : UprightHorizontalDirectionCellBlock<GasWellheadCell>() {
    override val pipelikeMask get() = Base6Direction3dMask.FRONT

    override fun getCellProvider() = Eln2Petroleum.GAS_WELLHEAD_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = GasWellheadBlockEntity(pPos, pState)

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
            (blockEntity as? GasWellheadBlockEntity)?.clientTick()
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "sides").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.gas_wellhead.$it").withStyle(ChatFormatting.GRAY))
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
        val wellhead = pLevel.getBlockEntity(pPos) as? GasWellheadBlockEntity
            ?: return InteractionResult.PASS

        return wellhead.casings.insertFrom(pPlayer, pHand)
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
            (pLevel.getBlockEntity(pPos) as? GasWellheadBlockEntity)?.also {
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

class GasWellheadBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<GasWellheadCell>(pos, state, Eln2Petroleum.GAS_WELLHEAD_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<GasWellheadBlockEntity>,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Petroleum.GAS_WELLHEAD_DELEGATE_MAP.value

    val tank = MultipleFractionalFluidTank(Eln2Petroleum.GAS_WELLHEAD_OPTIONS.tankCapacity, true)

    val casings = WellCasingHandler {
        setChanged()
        well.requestScan()
    }

    val well = GasWell(this)

    private val fluidLazy = LazyOptional.of { DrainOnlyFluidHandler(tank) }
    private val casingLazy = LazyOptional.of { AutomationItemHandler(casings) }
    private var sentState = GasWellheadState.IDLE

    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    @ClientOnly
    var state = GasWellheadState.IDLE
        private set

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<GasWellheadBlockEntity>? = null

    private fun isGasOutlet(side: Direction?) = side == null || side.axis == representativeFacing.clockWise.axis

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> = when {
        cap == ForgeCapabilities.FLUID_HANDLER && isGasOutlet(side) -> fluidLazy.cast()
        cap == ForgeCapabilities.ITEM_HANDLER -> casingLazy.cast()
        else -> super.getCapability(cap, side)
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fluidLazy.invalidate()
        casingLazy.invalidate()
    }

    @ServerOnly
    fun sendState(state: GasWellheadState) {
        if (state.isFlowing != sentState.isFlowing || !state.pressure.approxEq(sentState.pressure, PRESSURE_TOLERANCE)) {
            sentState = state
            sendBulkPacket(GasWellheadState::serialize, state)
        }
    }

    @ServerOnly
    fun sendRotation(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendRotation(RotatingKineticState.accessor(cell.kinetic.node).get())
            sendBulkPacket(GasWellheadState::serialize, sentState)
        }

        return super.getUpdateTag()
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<RotatingKineticState>(RotatingKineticState::deserialize) {
            rotation.load(it)
        }

        handler.withHandler<GasWellheadState>(GasWellheadState::deserialize) {
            state = it
        }
    }

    @ClientOnly
    fun clientTick() {
        startSound()

        val random = level!!.random

        if (!state.isFlowing || random.nextDouble() > PUFF_RATE * state.pressure) {
            return
        }

        addScaledParticle(
            ParticleTypes.CLOUD,
            Vec3.atBottomCenterOf(blockPos).add(0.0, CAP_HEIGHT, 0.0),
            Vec3((random.nextDouble() - 0.5) * 0.05, 0.03, (random.nextDouble() - 0.5) * 0.05),
            0.35f
        )
    }

    @ClientOnly
    private fun startSound() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(this, Eln2Petroleum.GAS_WELLHEAD_SOUND.get()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = if (state.isFlowing) {
                    SoundInfo(pitch = 0.85 + 0.3 * state.pressure, volume = 0.35 + 0.65 * state.pressure)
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
        pTag.putDouble(GAS, tank.amount)
        pTag.put(CASINGS, casings.serializeNBT())
        pTag.put(WELL, well.saveNbt())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        tank.fluids.clear()

        val amount = pTag.getDouble(GAS)

        if (amount > 0.0) {
            tank.mergeStack(FractionalFluidStack(Eln2ForgeFluids.METHANE.get(), amount), false)
        }

        casings.deserializeNBT(pTag.getCompound(CASINGS))
        well.loadNbt(pTag.getCompound(WELL))
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(Component.translatable("waila.$MODID.gas_wellhead_status.${well.status.translationKey}"))
        builder.translateRow("well_depth", "${well.depth} m")

        when (well.status) {
            GasWell.Status.Drilling, GasWell.Status.NeedsCasing -> {
                builder.progress(well.drillingProgress)
                builder.translateRow("well_casings", casings.getStackInSlot(0).count.toString())
                builder.quantity(cell.kinetic.node.angularVelocityQuantity)
            }

            GasWell.Status.Flowing, GasWell.Status.TankFull -> {
                builder.translateRow("gas_flow", "%.0f mB/s".format(well.flowRate))
                builder.translateRow("gas_pressure", "%.0f %%".format(well.pressure * 100.0))
            }

            else -> { }
        }

        builder.translateRow("methane_stored", "%.0f / %.0f mB".format(tank.amount, tank.capacity))
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        private const val GAS = "gas"
        private const val CASINGS = "casings"
        private const val WELL = "well"
        private const val PRESSURE_TOLERANCE = 0.01
        private const val PUFF_RATE = 0.12
        private const val CAP_HEIGHT = 1.68
    }
}

//#endregion

//#region Visual

class GasWellheadBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: GasWellheadBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<GasWellheadBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)
    private val shaft = createInstance(FlwModels.GAS_WELLHEAD_SHAFT)
    private val table = createInstance(FlwModels.GAS_WELLHEAD_TABLE)
    private val needle = createInstance(FlwModels.GAS_WELLHEAD_NEEDLE)
    private var shownPressure = blockEntity.state.pressure

    init {
        createInstance(FlwModels.GAS_WELLHEAD_BODY).toMachineFrame().setChanged()
        pose()
    }

    override fun pose() {
        val angle = rotation.update()

        shownPressure += (blockEntity.state.pressure - shownPressure) * NEEDLE_SMOOTHING

        shaft.toMachineFrame()
            .turnWithShaft(Direction.NORTH, angle)
            .setChanged()

        table.toMachineFrame()
            .translate(0.5, 0.0, 0.5)
            .rotate(Quaternionf().rotationY((angle * TABLE_RATIO).toFloat()))
            .translate(-0.5, 0.0, -0.5)
            .setChanged()

        needle.toMachineFrame()
            .translate(0.5, GAUGE_HEIGHT, 0.0)
            .rotate(Quaternionf().rotationZ(((0.5 - shownPressure) * NEEDLE_RANGE).toFloat()))
            .translate(-0.5, -GAUGE_HEIGHT, 0.0)
            .setChanged()
    }

    companion object {
        private const val TABLE_RATIO = 0.5
        private const val GAUGE_HEIGHT = 28.4 / 16.0
        private const val NEEDLE_RANGE = 1.5 * PI
        private const val NEEDLE_SMOOTHING = 0.08
    }
}

//#endregion
