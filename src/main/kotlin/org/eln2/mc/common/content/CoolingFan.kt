@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.EnvironmentConnection
import org.ageseries.libage.sim.ThermalMass
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.extensions.*
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3dMask
import org.eln2.mc.mixin.AccessorServerGamePacketListener
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.min
import kotlin.math.sign

/**
 * @param reach The length of the air stream in blocks.
 * @param coolingReach The distance in blocks at which the air stream stops cooling.
 * @param coolingFactor How many times its natural heat loss a body loses additionally, right in front of the fan.
 * @param push The acceleration of entities right in front of the fan, in blocks per square tick.
 * */
data class AirStreamOptions(
    val reach: Int,
    val coolingReach: Int,
    val coolingFactor: Double,
    val push: Double
) {
    fun coolingAt(distance: Int) = coolingFactor * (1.0 - (distance - 1.0) / coolingReach).coerceIn(0.0, 1.0)

    fun pushAt(distance: Double) = push * (1.0 - distance / (reach + 1.0)).coerceIn(0.0, 1.0)
}

/**
 * @param spinUpTime The time in which the fan reaches most of its speed.
 * */
data class CoolingFanOptions(
    val load: RemoteControlledLoadOptions,
    val stream: AirStreamOptions,
    val spinUpTime: Quantity<Time>
)

data class KineticCoolingFanOptions(
    val node: FrictionNodeDescription,
    val stream: AirStreamOptions,
    val ratedAngularVelocity: Quantity<AngularVelocity>,
    val ratedPower: Quantity<Power>,
    val maxTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>
) {
    fun airflow(speed: Double) = min(abs(speed) / !ratedAngularVelocity, 1.0)

    fun torque(speed: Double): Double {
        val airflow = airflow(speed)

        return !ratedPower / !ratedAngularVelocity * airflow * airflow
    }
}

object AirStream {
    /**
     * Counts the blocks that the air reaches. The last one can be a solid block.
     * */
    fun evaluateLength(level: Level, origin: BlockPos, direction: Direction, reach: Int): Int {
        for (distance in 1..reach) {
            val position = origin.relative(direction, distance)

            if (!level.isLoaded(position)) {
                return distance - 1
            }

            if (level.getBlockState(position).isCollisionShapeFullBlock(level, position)) {
                return distance
            }
        }

        return reach
    }

    fun findCells(level: ServerLevel, origin: BlockPos, direction: Direction, length: Int): Map<Cell, Int> {
        val result = LinkedHashMap<Cell, Int>()

        for (distance in 1..length) {
            val blockEntity = level.getBlockEntity(origin.relative(direction, distance))
                ?: continue

            listOfNotNull(blockEntity, findMultiblockRepresentative(level, blockEntity))
                .filterIsInstance<CellContainer>()
                .flatMap { it.getCells() }
                .forEach { result.putIfAbsent(it, distance) }
        }

        return result
    }

    /**
     * Moves the heat that the [cell] loses to the environment in the time [dt] because of the moving air.
     * @param cooling The additional heat loss relative to the natural one.
     * @return The removed energy.
     * */
    fun cool(cell: Cell, cooling: Double, dt: Double) =
        when (val thermal = cell.objects.getObjectOrNull(SimulationObjectType.Thermal)) {
            is ThermalWireObject -> cool(cell, thermal.thermalBody, thermal.environmentLeakageParameters, cooling, dt)

            is ThermalBipoleObject<*> -> cool(cell, thermal.b1, thermal.b1Leakage, cooling, dt) +
                cool(cell, thermal.b2, thermal.b2Leakage, cooling, dt)

            else -> 0.0
        }

    private fun cool(
        cell: Cell,
        body: ThermalMass,
        parameters: ConnectionParameters,
        cooling: Double,
        dt: Double
    ): Double {
        val ambientTemperature = cell.environmentData.ambientTemperature
        val leakage = EnvironmentConnection(body, ambientTemperature, parameters)
        val difference = !body.temperature - !ambientTemperature
        val capacity = !body.mass * !body.material.specificHeat
        val energy = sign(difference) * abs(difference) * min(leakage.conductance * cooling * dt, 0.5 * capacity)

        if (!energy.isFinite() || energy.approxEq(0.0)) {
            return 0.0
        }

        body.energy = Quantity(!body.energy - energy)
        cell.setChanged()

        return energy
    }
}

interface AirflowSource {
    val airflow: Double
}

class CoolingFanCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    val options: CoolingFanOptions
) : RemoteControlledLoadCell(ci, electricalMap, signalMap, options.load), AirflowSource {
    @CrossThreadAccess @Volatile
    override var airflow = 0.0
        private set

    override val demandedPower: Double
        get() = !loadOptions.ratedPower * powerCommand

    override fun consume(energy: Double, dt: Double) {
        val target = cbrt(energy / dt / !loadOptions.ratedPower).coerceIn(0.0, 1.0)

        airflow += (target - airflow) * min(1.0, dt / !options.spinUpTime)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? FanBlockEntity<*>)?.update(dt)
    }
}

class KineticCoolingFanCell(
    ci: CellCreateInfo,
    override val kineticMap: PoleMap,
    val options: KineticCoolingFanOptions
) : Cell(ci), SidedKineticMapped<KineticCoolingFanCell>, AirflowSource {
    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    @SimObject
    val kinetic = ThroughShaftObject(this, kineticMap, options.node, options.maxTorque)

    @Behavior
    val breakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @Behavior
    val stress = KineticStressBehavior.create(options.maxTorque, this, kinetic.node)

    @CrossThreadAccess @Volatile
    override var airflow = 0.0
        private set

    val inputPower: Quantity<Power>
        get() {
            val speed = abs(kinetic.node.angularVelocity)

            return Quantity((kinetic.node.coulombFriction + kinetic.node.viscousDamping * speed) * speed)
        }

    @Replicator
    fun replicator(target: KineticCoolingFanBlockEntity) = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(kinetic.node),
        { target.sendRotation(it) },
        this,
        kinetic.node::simulation
    )

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        val speed = kinetic.node.angularVelocity
        val torque = options.torque(speed)
        val friction = options.node.frictionDescription

        airflow = options.airflow(speed)
        kinetic.node.coulombFriction = !friction.coulombFriction + torque
        kinetic.node.staticFriction = !friction.staticThreshold + torque

        if (!speed.approxEq(0.0)) {
            setChanged()
        }
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? FanBlockEntity<*>)?.update(dt)
    }
}

abstract class FanBlock<C : Cell>(private val stream: AirStreamOptions) : UprightHorizontalDirectionCellBlock<C>() {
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
                "tooltip.$MODID.cooling_fan.cooling",
                stream.coolingReach
            ).withStyle(ChatFormatting.GRAY)
        )

        pTooltip.add(Component.translatable("tooltip.$MODID.cooling_fan.tilt").withStyle(ChatFormatting.GRAY))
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
        if (pHand != InteractionHand.MAIN_HAND || !pPlayer.getItemInHand(pHand).isEmpty) {
            return InteractionResult.PASS
        }

        val fan = pLevel.getBlockEntity(pPos) as? FanBlockEntity<*>
            ?: return InteractionResult.PASS

        if (!pLevel.isClientSide) {
            fan.tilt()
        }

        return InteractionResult.sidedSuccess(pLevel.isClientSide)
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
            (blockEntity as? FanBlockEntity<*>)?.clientTick()
        }
    }
}

class CoolingFanBlock : FanBlock<CoolingFanCell>(Eln2PowerDevices.COOLING_FAN_OPTIONS.stream) {
    override fun getCellProvider() = Eln2PowerDevices.COOLING_FAN_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = CoolingFanBlockEntity(pPos, pState)
}

class KineticCoolingFanBlock : FanBlock<KineticCoolingFanCell>(Eln2PowerDevices.KINETIC_COOLING_FAN_OPTIONS.stream) {
    override val pipelikeMask get() = Base6Direction3dMask.LEFT + Base6Direction3dMask.RIGHT

    override fun getCellProvider() = Eln2PowerDevices.KINETIC_COOLING_FAN_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = KineticCoolingFanBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        pTooltip.add(
            Component.translatable(
                "tooltip.$MODID.kinetic_cooling_fan.speed",
                Eln2PowerDevices.KINETIC_COOLING_FAN_OPTIONS.ratedAngularVelocity.classify()
            ).withStyle(ChatFormatting.GRAY)
        )
    }
}

abstract class FanBlockEntity<C>(
    pos: BlockPos,
    state: BlockState,
    type: BlockEntityType<*>,
    private val options: AirStreamOptions
) :
    CellBlockEntity<C>(pos, state, type),
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
    where C : Cell, C : AirflowSource
{
    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    var isUpright = false
        private set

    val direction: Direction
        get() = if (isUpright) {
            Direction.UP
        }
        else {
            facing
        }

    private var length = 0
    private var surveyCountdown = 0
    private var cooledCells = emptyMap<Cell, Int>()
    private var sentAirflow = 0.0

    @ServerOnly
    var coolingPower = Quantity<Power>(0.0)
        private set

    @ClientOnly
    var airflow = 0.0
        private set

    @ServerOnly
    fun tilt() {
        isUpright = !isUpright
        surveyCountdown = 0
        setChanged()
        sendState()
        level!!.playSound(null, blockPos, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.5f, 0.8f)
    }

    @ServerOnly
    fun update(dt: Double) {
        val airflow = cell.airflow

        if (surveyCountdown-- <= 0) {
            surveyCountdown = SURVEY_INTERVAL
            survey()
        }

        if (airflow > MIN_AIRFLOW) {
            coolingPower = Quantity(coolMachines(airflow, dt) / dt)
            pushEntities(airflow) { it !is Player }
            allowHovering()
        }
        else {
            coolingPower = Quantity(0.0)
        }

        if (!airflow.approxEq(sentAirflow, AIRFLOW_TOLERANCE)) {
            sentAirflow = airflow
            sendState()
        }
    }

    private fun survey() {
        val level = this.level as ServerLevel

        length = AirStream.evaluateLength(level, blockPos, direction, options.reach)
        cooledCells = AirStream.findCells(level, blockPos, direction, min(length, options.coolingReach))
    }

    private fun coolMachines(airflow: Double, dt: Double) = cooledCells.entries.sumOf { (cell, distance) ->
        if (cell.isBeingRemoved || !cell.hasGraph) {
            0.0
        }
        else {
            AirStream.cool(cell, options.coolingAt(distance) * airflow, dt)
        }
    }

    private val stream
        get() = AABB(blockPos.relative(direction)).minmax(AABB(blockPos.relative(direction, length)))

    private fun pushEntities(airflow: Double, predicate: (Entity) -> Boolean) {
        if (length == 0) {
            return
        }

        val entities = level!!.getEntitiesOfClass(Entity::class.java, stream) {
            (it is ItemEntity || it is LivingEntity) && predicate(it)
        }

        entities.forEach {
            push(it, airflow)
        }
    }

    /**
     * Keeps servers that don't allow flying from kicking the players that hover over the fan.
     * */
    @ServerOnly
    private fun allowHovering() {
        if (!isUpright || length == 0) {
            return
        }

        level!!.getEntitiesOfClass(ServerPlayer::class.java, stream).forEach {
            (it.connection as AccessorServerGamePacketListener).`eln2$setAboveGroundTickCount`(0)

            if (canPush(it)) {
                it.resetFallDistance()
            }
        }
    }

    private fun canPush(entity: Entity) =
        !entity.isSpectator && (entity !is Player || !entity.abilities.flying && !entity.isShiftKeyDown)

    private fun push(entity: Entity, airflow: Double) {
        if (!canPush(entity)) {
            return
        }

        val normal = Vec3.atLowerCornerOf(direction.normal)
        val distance = (entity.position() - Vec3.atCenterOf(blockPos)).dot(normal)
        val speed = entity.deltaMovement.dot(normal)
        val acceleration = min(options.pushAt(distance) * airflow, MAX_SPEED - speed)

        if (acceleration <= 0.0) {
            return
        }

        entity.deltaMovement = entity.deltaMovement + normal * acceleration

        if (isUpright) {
            entity.resetFallDistance()
        }

        if (!level!!.isClientSide && entity is ItemEntity && (level!!.gameTime + entity.id) % ITEM_INTERVAL == 0L) {
            entity.hasImpulse = true
        }
    }

    @ServerOnly
    private fun sendState() {
        sendBulkPacket(StatePacket::serialize, StatePacket(sentAirflow, isUpright))
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        sendState()

        return super.getUpdateTag()
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<StatePacket>(StatePacket::deserialize) {
            airflow = it.airflow
            isUpright = it.isUpright
            surveyCountdown = 0
        }
    }

    @ClientOnly
    open fun clientTick() {
        if (airflow < MIN_AIRFLOW) {
            return
        }

        if (surveyCountdown-- <= 0) {
            surveyCountdown = SURVEY_INTERVAL
            length = AirStream.evaluateLength(level!!, blockPos, direction, options.reach)
        }

        pushEntities(airflow) { it is Player && it.isLocalPlayer }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.putBoolean(UPRIGHT, isUpright)
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        isUpright = pTag.getBoolean(UPRIGHT)
    }

    private data class StatePacket(val airflow: Double, val isUpright: Boolean) {
        companion object {
            fun serialize(packet: StatePacket, buffer: FriendlyByteBuf) {
                buffer.writeFloat(packet.airflow.toFloat())
                buffer.writeBoolean(packet.isUpright)
            }

            fun deserialize(buffer: FriendlyByteBuf) = StatePacket(
                buffer.readFloat().toDouble(),
                buffer.readBoolean()
            )
        }
    }

    companion object {
        private const val UPRIGHT = "upright"
        private const val SURVEY_INTERVAL = 10
        private const val MIN_AIRFLOW = 0.1
        private const val AIRFLOW_TOLERANCE = 0.04
        private const val ITEM_INTERVAL = 3L
        private const val MAX_SPEED = 0.6
    }
}

class CoolingFanBlockEntity(pos: BlockPos, state: BlockState) : FanBlockEntity<CoolingFanCell>(
    pos, state, Eln2PowerDevices.COOLING_FAN_BLOCK_ENTITY.get(), Eln2PowerDevices.COOLING_FAN_OPTIONS.stream
) {
    @ClientOnly
    var bladeAngle = 0.0
        private set

    @ClientOnly
    var lastBladeAngle = 0.0
        private set

    @ClientOnly
    override fun clientTick() {
        lastBladeAngle = bladeAngle
        bladeAngle += airflow * BLADE_SPEED

        if (bladeAngle > 2.0 * PI) {
            bladeAngle -= 2.0 * PI
            lastBladeAngle -= 2.0 * PI
        }

        super.clientTick()
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        cell.fault?.also {
            builder.add(Component.translatable("waila.$MODID.load_fault.${it.translationKey}"))
        }

        builder.quantityInput(cell.inputPower)
        builder.translateQuantityRow("fan_cooling_power", coolingPower)
    }

    companion object {
        private const val BLADE_SPEED = 1.3
    }
}

class KineticCoolingFanBlockEntity(pos: BlockPos, state: BlockState) : FanBlockEntity<KineticCoolingFanCell>(
    pos, state,
    Eln2PowerDevices.KINETIC_COOLING_FAN_BLOCK_ENTITY.get(),
    Eln2PowerDevices.KINETIC_COOLING_FAN_OPTIONS.stream
) {
    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    @ServerOnly
    fun sendRotation(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendRotation(RotatingKineticState.accessor(cell.kinetic.node).get())
        }

        return super.getUpdateTag()
    }

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        super.setupPacketsOnClient(handler)

        handler.withHandler<RotatingKineticState>(RotatingKineticState::deserialize) {
            rotation.load(it)
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        builder.quantityInput(cell.inputPower)
        builder.translateQuantityRow("fan_cooling_power", coolingPower)
    }
}

abstract class FanVisual<BE : FanBlockEntity<*>>(
    ctx: VisualizationContext,
    blockEntity: BE,
    partialTick: Float,
    standModel: PartialModel,
    headModel: PartialModel,
    bladesModel: PartialModel,
    private val pivotHeight: Double
) : AnimatedMachineVisual<BE>(ctx, blockEntity, partialTick) {
    private val stand = createInstance(standModel)
    private val head = createInstance(headModel)
    private val blades = createInstance(bladesModel)
    private val tilt = FramerateIndependentSmoother1d(TILT_SMOOTHING)

    protected abstract fun bladeAngle(): Double

    override val facing: Direction
        get() = blockEntity.facing

    override fun spannedSections(): LongSet {
        val result = LongOpenHashSet()

        BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1)).forEach {
            result.add(SectionPos.asLong(it))
        }

        return result
    }

    private fun TransformedInstance.toHeadFrame() = this.toMachineFrame()
        .translate(0.5, pivotHeight, 0.5)
        .rotateX(tilt.value.toFloat())
        .translate(-0.5, -pivotHeight, -0.5)

    override fun pose() {
        tilt.update(
            if (blockEntity.isUpright) {
                0.5 * PI
            }
            else {
                0.0
            }
        )

        stand.toMachineFrame().setChanged()
        head.toHeadFrame().setChanged()

        blades.toHeadFrame()
            .translate(0.5, pivotHeight, 0.5)
            .rotateZ(bladeAngle().toFloat())
            .translate(-0.5, -pivotHeight, -0.5)
            .setChanged()
    }

    companion object {
        private const val TILT_SMOOTHING = 0.25
    }
}

class CoolingFanBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: CoolingFanBlockEntity,
    partialTick: Float
) : FanVisual<CoolingFanBlockEntity>(
    ctx, blockEntity, partialTick,
    FlwModels.COOLING_FAN_STAND, FlwModels.COOLING_FAN_HEAD, FlwModels.COOLING_FAN_BLADES,
    PIVOT_HEIGHT
) {
    init {
        pose()
    }

    override fun bladeAngle(): Double {
        val partialTick = Minecraft.getInstance().partialTick

        return blockEntity.lastBladeAngle + (blockEntity.bladeAngle - blockEntity.lastBladeAngle) * partialTick
    }

    companion object {
        private const val PIVOT_HEIGHT = 8.5 / 16.0
    }
}

class KineticCoolingFanBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: KineticCoolingFanBlockEntity,
    partialTick: Float
) : FanVisual<KineticCoolingFanBlockEntity>(
    ctx, blockEntity, partialTick,
    FlwModels.KINETIC_COOLING_FAN_STAND, FlwModels.KINETIC_COOLING_FAN_HEAD, FlwModels.KINETIC_COOLING_FAN_BLADES,
    PIVOT_HEIGHT
) {
    private val shaftRotation = InterpolatedRotation(blockEntity.rotation)
    private val shaft = createInstance(FlwModels.KINETIC_COOLING_FAN_SHAFT)
    private var shaftAngle = 0.0

    init {
        pose()
    }

    override fun bladeAngle() = shaftAngle * GEAR_RATIO

    override fun pose() {
        shaftAngle = shaftRotation.update()

        shaft.toMachineFrame()
            .translate(0.5, PIVOT_HEIGHT, 0.5)
            .rotateX(shaftAngle.toFloat())
            .translate(-0.5, -PIVOT_HEIGHT, -0.5)
            .setChanged()

        super.pose()
    }

    companion object {
        private const val PIVOT_HEIGHT = 0.5
        private const val GEAR_RATIO = 3
    }
}
