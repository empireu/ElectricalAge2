@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.tags.FluidTags
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.FlowingFluid
import net.minecraft.world.level.material.MapColor
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.geometry.Vector2d
import org.ageseries.libage.sim.kinetic.KineticDouble
import org.ageseries.libage.sim.kinetic.KineticExtension
import org.ageseries.libage.sim.kinetic.KineticNodeSet
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.extensions.loadNbt
import org.eln2.mc.extensions.saveNbt
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.abs

//#region Model

data class WaterWheelOptions(
    val node: FrictionNodeDescription,
    val paddleRadius: Quantity<Distance>,
    val massFlowPerSide: Double,
    val streamVelocity: Quantity<Velocity>,
    val fallVelocity: Quantity<Velocity>,
    val maxWaterTorque: Quantity<Torque>,
    val maxShaftTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>
)

data class WaterWheelFlow(val push: Double, val drag: Double, val wetPaddles: Int, val isObstructed: Boolean) {
    val isMoving get() = !push.approxEq(0.0, PUSH_EPSILON)

    fun torque(angularVelocity: Double, limit: Quantity<Torque>) = if (isObstructed) {
        0.0
    }
    else {
        (push - drag * angularVelocity).coerceIn(-!limit, !limit)
    }

    fun saveNbt() = CompoundTag().also {
        it.putDouble(PUSH, push)
        it.putDouble(DRAG, drag)
        it.putInt(WET_PADDLES, wetPaddles)
        it.putBoolean(OBSTRUCTED, isObstructed)
    }

    companion object {
        private const val PUSH_EPSILON = 1e-3
        private const val PUSH = "push"
        private const val DRAG = "drag"
        private const val WET_PADDLES = "wetPaddles"
        private const val OBSTRUCTED = "obstructed"

        val DRY = WaterWheelFlow(0.0, 0.0, 0, false)

        fun loadNbt(tag: CompoundTag) = WaterWheelFlow(
            tag.getDouble(PUSH),
            tag.getDouble(DRAG),
            tag.getInt(WET_PADDLES),
            tag.getBoolean(OBSTRUCTED)
        )
    }
}

class WaterWheelPaddle(val x: Int, val y: Int) {
    val tangent: Vector2d = Vector2d(-y.toDouble(), x.toDouble()).normalized()

    fun position(hub: BlockPos, facing: Direction): BlockPos {
        val right = facing.clockWise

        return hub.offset(right.stepX * x, y, right.stepZ * x)
    }

    companion object {
        private const val RING_DISTANCE = 2
        const val PADDLES_PER_SIDE = 3

        val ALL = (-1..1).flatMap {
            listOf(
                WaterWheelPaddle(it, RING_DISTANCE),
                WaterWheelPaddle(it, -RING_DISTANCE),
                WaterWheelPaddle(RING_DISTANCE, it),
                WaterWheelPaddle(-RING_DISTANCE, it)
            )
        }
    }
}

object WaterWheelSurvey {
    fun survey(level: Level, hub: BlockPos, facing: Direction, options: WaterWheelOptions): WaterWheelFlow? {
        val radius = !options.paddleRadius
        val massFlow = options.massFlowPerSide / WaterWheelPaddle.PADDLES_PER_SIDE
        var push = 0.0
        var drag = 0.0
        var wetPaddles = 0
        var isObstructed = false

        WaterWheelPaddle.ALL.forEach { paddle ->
            val position = paddle.position(hub, facing)

            if (!level.isLoaded(position)) {
                return null
            }

            if (!level.getBlockState(position).getCollisionShape(level, position).isEmpty) {
                isObstructed = true
            }

            val velocity = waterVelocity(level, position, facing, options)
                ?: return@forEach

            wetPaddles++
            push += massFlow * radius * (velocity dot paddle.tangent)
            drag += massFlow * radius * radius
        }

        return WaterWheelFlow(push, drag, wetPaddles, isObstructed)
    }

    private fun waterVelocity(
        level: Level,
        position: BlockPos,
        facing: Direction,
        options: WaterWheelOptions
    ): Vector2d? {
        val state = level.getFluidState(position)

        if (!state.`is`(FluidTags.WATER)) {
            return null
        }

        if (state.hasProperty(FlowingFluid.FALLING) && state.getValue(FlowingFluid.FALLING)) {
            return Vector2d(0.0, -!options.fallVelocity)
        }

        val flow = state.getFlow(level, position)
        val right = facing.clockWise

        return Vector2d((flow.x * right.stepX + flow.z * right.stepZ) * !options.streamVelocity, 0.0)
    }
}

//#endregion

//#region Cell

class WaterWheelObject(cell: WaterWheelCell) : KineticObject<WaterWheelCell>(cell), PersistentObject {
    val node = KineticDouble(false)

    init {
        cell.options.node.applyTo(node)
        node.setSafeTorque(cell.options.maxShaftTorque)
    }

    override fun addNodes(builder: KineticNodeSet) {
        builder.add(node)
    }

    override fun offerExtension(remote: KineticObject<*>): KineticExtension? = node.chooseExtension(cell.kineticMap, remote)

    override fun saveObjectNbt() = node.saveNbt()

    override fun loadObjectNbt(tag: CompoundTag) = node.loadNbt(tag)
}

class WaterWheelCell(
    ci: CellCreateInfo,
    override val kineticMap: PoleMap,
    val options: WaterWheelOptions
) : Cell(ci), SidedKineticMapped<WaterWheelCell> {
    enum class Status(val translationKey: String) {
        Driven("driven"),
        StillWater("still_water"),
        Dry("dry"),
        Obstructed("obstructed");
    }

    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    @SimObject
    val kinetic = WaterWheelObject(this)

    @Behavior
    val breakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @Behavior
    val stress = KineticStressBehavior.create(options.maxShaftTorque, this, kinetic.node)

    @CrossThreadAccess @Volatile
    var flow = WaterWheelFlow.DRY
        private set

    var waterTorque = 0.0
        private set

    private val milestone = SustainedMilestone(this, Milestone.WaterWheelTurning, MILESTONE_TIME)

    val waterPower get() = Quantity<Power>(waterTorque * kinetic.node.angularVelocity)

    val status: Status
        get() {
            val flow = this.flow

            return when {
                flow.isObstructed -> Status.Obstructed
                flow.wetPaddles == 0 -> Status.Dry
                !flow.isMoving -> Status.StillWater
                else -> Status.Driven
            }
        }

    @Replicator
    fun replicator(target: InternalKineticStateConsumer) = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(kinetic.node),
        target,
        this,
        kinetic.node::simulation
    )

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addSubscriber(SubscriberOptions(SURVEY_INTERVAL, ServerPhase.End), this::survey)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        val angularVelocity = kinetic.node.angularVelocity

        waterTorque = flow.torque(angularVelocity, options.maxWaterTorque)
        kinetic.node.externalTorque += waterTorque

        if (!angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }

    @OnServerThread
    private fun survey(dt: Double, phase: ServerPhase) {
        milestone.update(dt, !waterPower > MILESTONE_POWER)

        val blockEntity = container as? WaterWheelBlockEntity
            ?: return

        val surveyed = WaterWheelSurvey.survey(
            blockEntity.level!!,
            blockEntity.representativePos,
            blockEntity.representativeFacing,
            options
        )

        if (surveyed != null && surveyed != flow) {
            flow = surveyed
            setChanged()
        }
    }

    override fun saveCellData() = CompoundTag().also {
        it.put(FLOW, flow.saveNbt())
    }

    override fun loadCellData(tag: CompoundTag) {
        flow = WaterWheelFlow.loadNbt(tag.getCompound(FLOW))
    }

    companion object {
        private const val FLOW = "flow"
        private const val SURVEY_INTERVAL = 20
        private const val MILESTONE_TIME = 5.0
        private const val MILESTONE_POWER = 100.0
    }
}

//#endregion

//#region Block

class WaterWheelItem(definition: MultiblockDelegateMap, representative: Block) :
    BigBlockItem(definition, representative)
{
    override fun place(pContext: BlockPlaceContext): InteractionResult {
        val result = super.place(pContext)

        if (result == InteractionResult.FAIL && pContext.level.isClientSide) {
            pContext.player?.displayClientMessage(Component.translatable("message.$MODID.water_wheel.no_room"), true)
        }

        return result
    }
}

class WaterWheelBlock : UprightHorizontalDirectionCellBlock<WaterWheelCell>(
    eln2StandardBlockProperties()
        .noOcclusion()
        .mapColor(MapColor.WOOD)
        .sound(SoundType.WOOD)
) {
    override val pipelikeMask get() = Eln2Kinetic.INLINE_SHAFT_MASK

    override fun getCellProvider() = Eln2Kinetic.WATER_WHEEL_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = WaterWheelBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        pTooltip.add(Component.translatable("tooltip.$MODID.water_wheel.placement").withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.water_wheel.water").withStyle(ChatFormatting.GRAY))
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
            (blockEntity as? WaterWheelBlockEntity)?.clientTick()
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
            (pLevel.getBlockEntity(pPos) as? WaterWheelBlockEntity)?.destroyDelegates()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

class WaterWheelBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<WaterWheelCell>(pos, state, Eln2Kinetic.WATER_WHEEL_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<WaterWheelBlockEntity>,
    BulkPacketHandlerBlockEntity,
    InternalKineticStateConsumer,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Kinetic.WATER_WHEEL_DELEGATE_MAP.value

    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<RotatingKineticState>(RotatingKineticState::deserialize) {
            rotation.load(it)
        }
    }

    @ServerOnly
    override fun onKineticStateChanged(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            onKineticStateChanged(RotatingKineticState.accessor(cell.kinetic.node).get())
        }

        return super.getUpdateTag()
    }

    @ClientOnly
    fun clientTick() {
        val level = this.level!!
        val random = level.random
        val speed = abs(rotation.angularVelocity)

        if (random.nextDouble() > speed * SPLASHES_PER_RADIAN) {
            return
        }

        val paddle = WaterWheelPaddle.ALL[random.nextInt(WaterWheelPaddle.ALL.size)]
        val position = paddle.position(blockPos, representativeFacing)
        val fluid = level.getFluidState(position)

        if (!fluid.`is`(FluidTags.WATER)) {
            return
        }

        repeat(PARTICLES_PER_SPLASH) {
            level.addParticle(
                ParticleTypes.SPLASH,
                position.x + random.nextDouble(),
                position.y + fluid.getHeight(level, position).toDouble(),
                position.z + random.nextDouble(),
                0.0, 0.1, 0.0
            )
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(
            Component.translatable("waila.$MODID.water_wheel_status").append(": ").append(
                Component.translatable("waila.$MODID.water_wheel_status.${cell.status.translationKey}")
            )
        )

        builder.translateRow("water_wheel_paddles", "${cell.flow.wetPaddles} / ${WaterWheelPaddle.ALL.size}")
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        builder.quantityOutput(Quantity<Torque>(cell.waterTorque, NEWTON_METER))
        builder.quantityOutput(cell.waterPower)
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        private const val SPLASHES_PER_RADIAN = 0.6
        private const val PARTICLES_PER_SPLASH = 4
    }
}

//#endregion

//#region Visual

class WaterWheelBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: WaterWheelBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<WaterWheelBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)
    private val wheel = createInstance(FlwModels.WATER_WHEEL)

    init {
        pose()
    }

    override fun pose() {
        wheel.toMachineFrame()
            .translate(0.5, 0.5, 0.5)
            .rotateZ(rotation.update().toFloat())
            .scale(MODEL_SCALE)
            .translate(-0.5, -0.5, -0.5)
            .setChanged()
    }

    companion object {
        private const val MODEL_SCALE = 2.0f
    }
}

//#endregion
