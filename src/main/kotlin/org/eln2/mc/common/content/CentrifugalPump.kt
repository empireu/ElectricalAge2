@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.LiquidBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.FlowingFluid
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.kinetic.KineticExtension
import org.ageseries.libage.sim.kinetic.KineticMono
import org.ageseries.libage.sim.kinetic.KineticNodeSet
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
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
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sqrt

//#region Model

data class CentrifugalPumpOptions(
    val node: FrictionNodeDescription,
    val ratedAngularVelocity: Quantity<AngularVelocity>,
    val ratedHead: Quantity<Distance>,
    val ratedFlow: Double,
    val churningTorque: Quantity<Torque>,
    val efficiency: Double,
    val maxSuctionLift: Int,
    val maxTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val tankCapacity: Double
) {
    fun head(speed: Double): Double {
        val relativeSpeed = speed / !ratedAngularVelocity

        return !ratedHead * relativeSpeed * relativeSpeed
    }

    fun flow(speed: Double, lift: Double): Double {
        val excessHead = head(speed) - lift

        return if (excessHead <= 0.0) {
            0.0
        }
        else {
            ratedFlow * sqrt(excessHead / !ratedHead)
        }
    }

    fun torque(speed: Double, flow: Double, density: Double): Double {
        val relativeSpeed = speed / !ratedAngularVelocity
        val pumpingTorque = flow * density * GRAVITY * !ratedHead * relativeSpeed / (efficiency * !ratedAngularVelocity)

        return pumpingTorque + !churningTorque * relativeSpeed * relativeSpeed
    }

    fun minimumAngularVelocity(lift: Double) =
        Quantity(!ratedAngularVelocity * sqrt(lift / !ratedHead), RADIAN_PER_SECOND)

    companion object {
        private const val GRAVITY = 9.81
    }
}

data class PumpSuction(val lift: Double, val density: Double)

//#endregion

//#region Cell

class CentrifugalPumpKineticObject(cell: CentrifugalPumpCell) :
    KineticObject<CentrifugalPumpCell>(cell), PersistentObject
{
    val node = KineticMono()

    init {
        cell.options.node.applyTo(node)
        node.setSafeTorque(cell.options.maxTorque)
    }

    override fun addNodes(builder: KineticNodeSet) {
        builder.add(node)
    }

    override fun offerExtension(remote: KineticObject<*>): KineticExtension = node.extension

    override fun saveObjectNbt() = node.saveNbt()

    override fun loadObjectNbt(tag: CompoundTag) = node.loadNbt(tag)
}

class CentrifugalPumpCell(
    ci: CellCreateInfo,
    override val kineticMap: MonopoleMap,
    val options: CentrifugalPumpOptions
) : Cell(ci), SidedKineticMonoMapped<CentrifugalPumpCell> {
    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    @SimObject
    val kinetic = CentrifugalPumpKineticObject(this)

    @Behavior
    val breakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @Behavior
    val stress = KineticStressBehavior.create(options.maxTorque, this) {
        kinetic.node.extension.impulse / kinetic.node.simulation.dt
    }

    @CrossThreadAccess @Volatile
    var suction: PumpSuction? = null

    var flow = 0.0
        private set

    var loadTorque = 0.0
        private set

    private var pumpedVolume = 0.0

    @Replicator
    fun replicator(target: CentrifugalPumpBlockEntity) = CentrifugalPumpReplicator(this, target)

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
        subscribers.addPost(this::simulationPost)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        val suction = this.suction
        val speed = abs(kinetic.node.angularVelocity)

        if (suction == null) {
            flow = 0.0
            loadTorque = 0.0
        }
        else {
            flow = options.flow(speed, suction.lift)
            loadTorque = options.torque(speed, flow, suction.density)
        }

        val friction = options.node.frictionDescription

        kinetic.node.coulombFriction = !friction.coulombFriction + loadTorque
        kinetic.node.staticFriction = !friction.staticThreshold + loadTorque
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        pumpedVolume += flow * dt

        if (!kinetic.node.angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        val volume = pumpedVolume

        pumpedVolume = 0.0

        (container as? CentrifugalPumpBlockEntity)?.update(volume)
    }

    class CentrifugalPumpReplicator(
        cell: CentrifugalPumpCell,
        private val blockEntity: CentrifugalPumpBlockEntity
    ) : ReplicatorBehavior {
        private val shaft = InternalKineticReplicatorBehavior(
            RotatingKineticState.accessor(cell.kinetic.node),
            { blockEntity.sendRotation(it) },
            cell,
            cell.kinetic.node::simulation
        )

        private var replicatedHose = PumpHose.NONE

        override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
            shaft.subscribe(subscribers)
        }

        override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
            shaft.subscribeServerThread(subscribers)
            subscribers.addEnd(this::replicateHose)
        }

        private fun replicateHose(dt: Double, phase: ServerPhase) {
            val hose = blockEntity.intake.hose

            if (hose != replicatedHose) {
                replicatedHose = hose
                blockEntity.sendHose(hose)
            }
        }
    }
}

//#endregion

//#region Intake

data class PumpHose(val segments: Int, val isSubmerged: Boolean) {
    companion object {
        val NONE = PumpHose(0, false)

        fun serialize(hose: PumpHose, buffer: FriendlyByteBuf) {
            buffer.writeByte(hose.segments)
            buffer.writeBoolean(hose.isSubmerged)
        }

        fun deserialize(buffer: FriendlyByteBuf) = PumpHose(buffer.readByte().toInt(), buffer.readBoolean())
    }
}

object FluidBody {
    private const val MAX_SURVEYED_BLOCKS = 4096
    private const val SOURCES_FOR_REGENERATION = 2

    fun sourceFluidAt(level: Level, position: BlockPos): Fluid {
        val fluid = level.getFluidState(position).type

        return (fluid as? FlowingFluid)?.source ?: fluid
    }

    private fun isSourceOf(level: Level, position: BlockPos, fluid: Fluid) =
        level.isLoaded(position) && level.getFluidState(position).let { it.isSource && it.type.isSame(fluid) }

    private fun isRegenerating(level: Level, position: BlockPos, fluid: Fluid): Boolean {
        if (!isSourceOf(level, position, fluid)) {
            return false
        }

        if (!level.getFluidState(position).canConvertToSource(level, position)) {
            return false
        }

        return Direction.Plane.HORIZONTAL.count { isSourceOf(level, position.relative(it), fluid) } >= SOURCES_FOR_REGENERATION
    }

    private inline fun findLast(
        level: Level,
        start: BlockPos,
        fluid: Fluid,
        stopsAtFirst: Boolean,
        predicate: (BlockPos) -> Boolean
    ): BlockPos? {
        val visited = LongOpenHashSet()
        val queue = LongArrayFIFOQueue()
        val neighbor = BlockPos.MutableBlockPos()
        var result: BlockPos? = null

        visited.add(start.asLong())
        queue.enqueue(start.asLong())

        while (!queue.isEmpty && visited.size <= MAX_SURVEYED_BLOCKS) {
            val position = BlockPos.of(queue.dequeueLong())

            if (!level.isLoaded(position) || !level.getFluidState(position).type.isSame(fluid)) {
                continue
            }

            if (predicate(position)) {
                result = position

                if (stopsAtFirst) {
                    return result
                }
            }

            Direction.entries.forEach { direction ->
                neighbor.setWithOffset(position, direction)

                if (visited.add(neighbor.asLong())) {
                    queue.enqueue(neighbor.asLong())
                }
            }
        }

        return result
    }

    fun isInexhaustible(level: Level, start: BlockPos, fluid: Fluid) =
        findLast(level, start, fluid, true) { isRegenerating(level, it, fluid) } != null

    fun takeFarthestSource(level: ServerLevel, start: BlockPos, fluid: Fluid): Boolean {
        val source = findLast(level, start, fluid, false) {
            isSourceOf(level, it, fluid) && level.getBlockState(it).block is LiquidBlock
        }

        if (source == null || !BlockProtection.allowsBreaking(level, source)) {
            return false
        }

        level.setBlockAndUpdate(source, Blocks.AIR.defaultBlockState())

        return true
    }
}

class PumpIntake(private val blockEntity: CentrifugalPumpBlockEntity) {
    enum class Status(val translationKey: String) {
        Ready("ready"),
        NoFluid("no_fluid"),
        TankFull("tank_full");
    }

    var status = Status.NoFluid
        private set

    var hose = PumpHose.NONE
        private set

    var fluid: Fluid = Fluids.EMPTY
        private set

    var isInexhaustible = false
        private set

    var pendingVolume = 0.0
        private set

    private var ticksUntilScan = 0
    private var position: BlockPos = BlockPos.ZERO

    private val level get() = blockEntity.level as ServerLevel
    private val tank get() = blockEntity.tank

    val suction: PumpSuction?
        get() = if (status == Status.Ready) {
            PumpSuction(
                hose.segments + 1.0,
                !PhysicalFluidManager.getPropertiesWithFallback(fluid).density
            )
        }
        else {
            null
        }

    fun requestScan() {
        ticksUntilScan = 0
    }

    fun update(volume: Double) {
        if (ticksUntilScan-- <= 0) {
            scan()
        }

        if (status == Status.Ready && volume > 0.0) {
            draw(volume)
        }

        if (status != Status.NoFluid) {
            status = evaluateStatus()
        }
    }

    private fun scan() {
        ticksUntilScan = SCAN_INTERVAL

        val position = blockEntity.blockPos.below().mutable()
        var segments = 0

        while (segments < Eln2Kinetic.CENTRIFUGAL_PUMP_OPTIONS.maxSuctionLift - 1 && isOpen(position)) {
            position.move(Direction.DOWN)
            segments++
        }

        this.position = position.immutable()

        val fluid = FluidBody.sourceFluidAt(level, this.position)

        if (fluid == Fluids.EMPTY) {
            hose = PumpHose.NONE
            status = Status.NoFluid
            return
        }

        if (fluid != this.fluid) {
            pendingVolume = 0.0
        }

        this.fluid = fluid
        hose = PumpHose(segments, true)
        isInexhaustible = FluidBody.isInexhaustible(level, this.position, fluid)
        status = evaluateStatus()
    }

    private fun isOpen(position: BlockPos): Boolean {
        val state = level.getBlockState(position)

        return state.fluidState.isEmpty && state.getCollisionShape(level, position).isEmpty
    }

    private fun evaluateStatus(): Status {
        val stored = tank.fluids.firstOrNull { it.amount > 0.0 }

        val requiredCapacity = if (isInexhaustible) {
            TANK_FULL_MARGIN
        }
        else {
            SOURCE_VOLUME
        }

        return if ((stored != null && stored.fluid != fluid) || tank.remainingCapacity < requiredCapacity) {
            Status.TankFull
        }
        else {
            Status.Ready
        }
    }

    private fun draw(volume: Double) {
        if (isInexhaustible) {
            store(min(volume, tank.remainingCapacity))
            return
        }

        pendingVolume += volume
        blockEntity.setChanged()

        if (pendingVolume < SOURCE_VOLUME) {
            return
        }

        pendingVolume = 0.0

        if (FluidBody.takeFarthestSource(level, position, fluid)) {
            store(SOURCE_VOLUME)
        }
        else {
            hose = PumpHose.NONE
            status = Status.NoFluid
        }

        requestScan()
    }

    private fun store(volume: Double) {
        tank.mergeStack(FractionalFluidStack(fluid, volume), false)
        tank.incrementVersion()
        blockEntity.setChanged()
    }

    fun saveNbt() = CompoundTag().also {
        it.putDouble(PENDING_VOLUME, pendingVolume)
    }

    fun loadNbt(tag: CompoundTag) {
        pendingVolume = tag.getDouble(PENDING_VOLUME)
    }

    companion object {
        private const val SCAN_INTERVAL = 20
        private const val SOURCE_VOLUME = 1000.0
        private const val TANK_FULL_MARGIN = 1.0
        private const val PENDING_VOLUME = "pendingVolume"
    }
}

//#endregion

//#region Block

class CentrifugalPumpBlock : UprightHorizontalDirectionCellBlock<CentrifugalPumpCell>() {
    override fun getCellProvider() = Eln2Kinetic.CENTRIFUGAL_PUMP_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = CentrifugalPumpBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        pTooltip.add(
            Component.translatable(
                "tooltip.$MODID.centrifugal_pump.suction",
                Eln2Kinetic.CENTRIFUGAL_PUMP_OPTIONS.maxSuctionLift
            ).withStyle(ChatFormatting.GRAY)
        )

        pTooltip.add(Component.translatable("tooltip.$MODID.centrifugal_pump.speed").withStyle(ChatFormatting.GRAY))
    }

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (!pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { _, _, _, blockEntity ->
            (blockEntity as? CentrifugalPumpBlockEntity)?.clientTick()
        }
    }
}

class CentrifugalPumpBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<CentrifugalPumpCell>(pos, state, Eln2Kinetic.CENTRIFUGAL_PUMP_BLOCK_ENTITY.get()),
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    enum class Status(val translationKey: String) {
        Pumping("pumping"),
        Stopped("stopped"),
        TooSlow("too_slow"),
        NoFluid("no_fluid"),
        TankFull("tank_full");
    }

    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    private val outlets
        get() = listOf(Direction.UP, facing.opposite)

    val tank = MultipleFractionalFluidTank(Eln2Kinetic.CENTRIFUGAL_PUMP_OPTIONS.tankCapacity, false)

    val intake = PumpIntake(this)

    private val drain = DrainOnlyFluidHandler(tank)
    private val fluidLazy = LazyOptional.of { drain }

    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    @ClientOnly
    var hose = PumpHose.NONE
        private set

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<CentrifugalPumpBlockEntity>? = null

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.FLUID_HANDLER && (side == null || outlets.contains(side))) {
            fluidLazy.cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fluidLazy.invalidate()
    }

    @ServerOnly
    fun update(pumpedVolume: Double) {
        intake.update(pumpedVolume)
        discharge()
        cell.suction = intake.suction
    }

    @ServerOnly
    private fun discharge() {
        outlets.forEach { side ->
            val available = drain.drain(Int.MAX_VALUE, IFluidHandler.FluidAction.SIMULATE)

            if (available.isEmpty) {
                return
            }

            val position = blockPos.relative(side)

            if (!level!!.isLoaded(position)) {
                return@forEach
            }

            val receiver = level!!.getBlockEntity(position)
                ?.getCapability(ForgeCapabilities.FLUID_HANDLER, side.opposite)
                ?.resolve()
                ?.orElse(null)
                ?: return@forEach

            val accepted = receiver.fill(available, IFluidHandler.FluidAction.EXECUTE)

            if (accepted > 0) {
                drain.drain(FluidStack(available.fluid, accepted), IFluidHandler.FluidAction.EXECUTE)
                setChanged()
            }
        }
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<RotatingKineticState>(RotatingKineticState::deserialize) {
            rotation.load(it)
        }

        handler.withHandler<PumpHose>(PumpHose::deserialize) {
            hose = it
        }
    }

    @ServerOnly
    fun sendRotation(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    fun sendHose(hose: PumpHose) {
        sendBulkPacket(PumpHose::serialize, hose)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendRotation(RotatingKineticState.accessor(cell.kinetic.node).get())
            sendHose(intake.hose)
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
                    rotation.angularVelocity,
                    !ShaftSound.NOMINAL_ANGULAR_VELOCITY
                )
            }

            sound.registerOnAudioManager()
        }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(INTAKE, intake.saveNbt())

        val stored = tank.fluids.firstOrNull { it.amount > 0.0 }
            ?: return

        pTag.put(FLUID, FluidStack(stored.fluid, 1).writeToNBT(CompoundTag()))
        pTag.putDouble(AMOUNT, stored.amount)
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        intake.loadNbt(pTag.getCompound(INTAKE))
        tank.fluids.clear()

        val fluid = FluidStack.loadFluidStackFromNBT(pTag.getCompound(FLUID)).fluid
        val amount = pTag.getDouble(AMOUNT)

        if (fluid != Fluids.EMPTY && amount > 0.0) {
            tank.mergeStack(FractionalFluidStack(fluid, amount), false)
        }
    }

    val status: Status
        get() {
            val speed = abs(cell.kinetic.node.angularVelocity)
            val suction = intake.suction

            return when {
                intake.status == PumpIntake.Status.NoFluid -> Status.NoFluid
                suction == null -> Status.TankFull
                speed.approxEq(0.0, STOPPED_ANGULAR_VELOCITY) -> Status.Stopped
                cell.options.flow(speed, suction.lift).approxEq(0.0) -> Status.TooSlow
                else -> Status.Pumping
            }
        }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(
            Component.translatable("waila.$MODID.centrifugal_pump_status").append(": ").append(
                Component.translatable("waila.$MODID.centrifugal_pump_status.${status.translationKey}")
            )
        )

        intake.suction?.also {
            builder.translateRow("suction_lift", "%.0f m".format(it.lift))
            builder.translateQuantityRow("minimum_speed", cell.options.minimumAngularVelocity(it.lift))
        }

        builder.translateRow("pump_flow", "%.1f mB/s".format(cell.flow))

        tank.fluids.firstOrNull { it.amount > 0.0 }?.also {
            builder.add(
                it.fluid.fluidType.description.copy()
                    .append(": %.0f / %.0f mB".format(floor(it.amount), tank.capacity))
            )
        }

        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        builder.quantityInput(Quantity<Power>(abs(cell.loadTorque * cell.kinetic.node.angularVelocity), WATT))
    }

    companion object {
        private const val INTAKE = "intake"
        private const val FLUID = "fluid"
        private const val AMOUNT = "amount"
        private const val STOPPED_ANGULAR_VELOCITY = 0.1
    }
}

//#endregion

//#region Visual

class CentrifugalPumpBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: CentrifugalPumpBlockEntity,
    partialTick: Float
) : AnimatedMachineVisual<CentrifugalPumpBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)

    private val body = createInstance(FlwModels.CENTRIFUGAL_PUMP_BODY)
    private val rotor = createInstance(FlwModels.CENTRIFUGAL_PUMP_ROTOR)
    private val strainer = createInstance(FlwModels.CENTRIFUGAL_PUMP_STRAINER)

    private val segments = List(Eln2Kinetic.CENTRIFUGAL_PUMP_OPTIONS.maxSuctionLift) {
        createInstance(FlwModels.CENTRIFUGAL_PUMP_HOSE)
    }

    private var posedHose: PumpHose? = null

    override val facing: Direction
        get() = blockEntity.facing

    init {
        body.toMachineFrame().setChanged()
        pose()
    }

    override fun spannedSections(): LongSet {
        val result = LongOpenHashSet()

        for (depth in -1..segments.size) {
            val position = pos.below(depth)

            result.add(SectionPos.asLong(position))

            Direction.Plane.HORIZONTAL.forEach {
                result.add(SectionPos.asLong(position.relative(it)))
            }
        }

        return result
    }

    override fun pose() {
        rotor.toMachineFrame()
            .translate(0.5, 0.5, 0.0)
            .rotateZ(-rotation.update().toFloat())
            .translate(-0.5, -0.5, 0.0)
            .setChanged()

        val hose = blockEntity.hose

        if (hose != posedHose) {
            posedHose = hose
            poseHose(hose)
        }
    }

    private fun poseHose(hose: PumpHose) {
        segments.forEachIndexed { index, segment ->
            segment.placeBelow(index + 1, index < hose.segments)
        }

        strainer.placeBelow(hose.segments + 1, hose.isSubmerged)
    }

    private fun TransformedInstance.placeBelow(depth: Int, isVisible: Boolean) {
        if (isVisible) {
            this.toMachineFrame().translate(0.0, -depth.toDouble(), 0.0)
        }
        else {
            this.setZeroTransform()
        }

        this.setChanged()
    }
}

//#endregion
