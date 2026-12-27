@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.processing.HeatGlow
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3dMask
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max

/**
 * @param torquePerKelvin The torque at standstill for each kelvin between the two sides.
 * @param speedPerKelvin The angular velocity without a load for each kelvin between the two sides.
 * @param minDifference The temperature difference in kelvin below which the engine does nothing.
 * @param relativeEfficiency The part of the Carnot efficiency that the engine reaches.
 * @param conduction The heat that passes through the engine without doing work.
 * */
data class StirlingEngineOptions(
    val node: FrictionNodeDescription,
    val maxTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val breakdownTemperature: Quantity<Temperature>,
    val hotDefinition: ThermalMassDefinition,
    val coldDefinition: ThermalMassDefinition,
    val hotLeakage: ConnectionParameters,
    val coldLeakage: ConnectionParameters,
    val conduction: Quantity<ThermalConductance>,
    val torquePerKelvin: Double,
    val speedPerKelvin: Double,
    val minDifference: Double,
    val relativeEfficiency: Double
) {
    fun torque(difference: Double, angularVelocity: Double): Double {
        if (abs(difference) < minDifference) {
            return 0.0
        }

        val relativeSpeed = angularVelocity / (speedPerKelvin * difference)

        return torquePerKelvin * difference * (1.0 - relativeSpeed).coerceIn(0.0, 1.0)
    }

    fun efficiency(hotTemperature: Double, coldTemperature: Double) =
        relativeEfficiency * (1.0 - coldTemperature / hotTemperature)
}

class StirlingEngineCell(
    ci: CellCreateInfo,
    override val thermalMap: PoleMap,
    override val kineticMap: MonopoleMap,
    val options: StirlingEngineOptions
) : Cell(ci), SidedThermalMapped<StirlingEngineCell>, SidedKineticMonoMapped<StirlingEngineCell> {
    override val thermalSize: ThermalSize
        get() = ThermalSize.Any

    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    @SimObject
    val thermal = ThermalBipoleObject(
        this, thermalMap,
        options.hotDefinition(), options.coldDefinition(),
        options.hotLeakage, options.coldLeakage
    )

    @SimObject
    val kinetic = ShaftEndObject(this, options.node, options.maxTorque)

    @Behavior
    val thermalBreakdown = ThermalBreakdownBehavior.create(options.breakdownTemperature, this) {
        Quantity(max(!thermal.b1.temperature, !thermal.b2.temperature))
    }

    @Behavior
    val kineticBreakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @Behavior
    val stress = KineticStressBehavior.create(options.maxTorque, this) {
        kinetic.node.extension.impulse / kinetic.node.simulation.dt
    }

    val difference get() = !thermal.b1.temperature - !thermal.b2.temperature

    var shaftPower = Quantity<Power>(0.0)
        private set

    var heatFlow = Quantity<Power>(0.0)
        private set

    @Replicator
    fun kineticReplicator(target: InternalKineticStateConsumer) = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(kinetic.node),
        target,
        this,
        kinetic.node::simulation
    )

    @Replicator
    fun heaterReplicator(target: StirlingEngineBlockEntity) = StirlingHeaterReplicator(this, target)

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        val angularVelocity = kinetic.node.angularVelocity
        val difference = this.difference
        val torque = options.torque(difference, angularVelocity)
        val power = torque * angularVelocity

        val (hotBody, coldBody) = if (difference >= 0.0) {
            Pair(thermal.b1, thermal.b2)
        }
        else {
            Pair(thermal.b2, thermal.b1)
        }

        val workingHeat = if (power > 0.0) {
            power / options.efficiency(!hotBody.temperature, !coldBody.temperature)
        }
        else {
            0.0
        }

        val absorbedHeat = workingHeat + !options.conduction * abs(difference)
        val rejectedHeat = absorbedHeat - power

        kinetic.node.externalTorque = torque
        hotBody.energy = Quantity(!hotBody.energy - absorbedHeat * dt)
        coldBody.energy = Quantity(!coldBody.energy + rejectedHeat * dt + kinetic.node.deltaHeatFromFriction)
        shaftPower = Quantity(power)
        heatFlow = Quantity(absorbedHeat)

        if (!angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }
}

class StirlingHeaterReplicator(
    private val cell: StirlingEngineCell,
    private val target: StirlingEngineBlockEntity
) : ReplicatorBehavior {
    private var trackedTemperature = Double.NaN

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addSubscriber(SubscriberOptions(INTERVAL, SimulationPhase.Post), this::scan)
    }

    private fun scan(dt: Double, phase: SimulationPhase) {
        val temperature = !cell.thermal.b1.temperature

        if (!temperature.approxEq(trackedTemperature, TOLERANCE)) {
            trackedTemperature = temperature
            target.sendHeaterTemperature(temperature)
        }
    }

    companion object {
        private const val INTERVAL = 20
        private const val TOLERANCE = 15.0
    }
}

class StirlingEngineBlock : UprightHorizontalDirectionCellBlock<StirlingEngineCell>() {
    override val pipelikeMask get() = Base6Direction3dMask.FRONT

    override fun getCellProvider() = Eln2Kinetic.STIRLING_ENGINE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = StirlingEngineBlockEntity(pPos, pState)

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
            (blockEntity as? StirlingEngineBlockEntity)?.clientTick()
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("sides", "cooling").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.stirling_engine.$it").withStyle(ChatFormatting.GRAY))
        }
    }
}

class StirlingEngineBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<StirlingEngineCell>(pos, state, Eln2Kinetic.STIRLING_ENGINE_BLOCK_ENTITY.get()),
    BulkPacketHandlerBlockEntity,
    InternalKineticStateConsumer,
    ComponentDisplay
{
    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    @ClientOnly
    var heaterTemperature = !STANDARD_TEMPERATURE
        private set

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<StirlingEngineBlockEntity>? = null

    @ClientOnly
    fun clientTick() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(this, Eln2Kinetic.STIRLING_ENGINE_SOUND.get()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                val relativeSpeed = abs(rotation.angularVelocity) / SOUND_ANGULAR_VELOCITY

                sound.soundInfo = SoundInfo(
                    pitch = relativeSpeed.coerceIn(0.5, 2.0),
                    volume = 0.7 * relativeSpeed.coerceIn(0.0, 1.0)
                )
            }

            sound.registerOnAudioManager()
        }
    }

    @ServerOnly
    override fun onKineticStateChanged(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    fun sendHeaterTemperature(temperature: Double) {
        sendBulkPacket(HeaterPacket::serialize, HeaterPacket(temperature))
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            onKineticStateChanged(RotatingKineticState.accessor(cell.kinetic.node).get())
            sendHeaterTemperature(!cell.thermal.b1.temperature)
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

        handler.withHandler<HeaterPacket>(HeaterPacket::deserialize) {
            heaterTemperature = it.temperature
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.translateQuantityRow("stirling_hot", cell.thermal.b1.temperature)
        builder.translateQuantityRow("stirling_cold", cell.thermal.b2.temperature)
        builder.translateQuantityRow("stirling_heat", cell.heatFlow)
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        builder.quantityOutput(cell.shaftPower)
    }

    private data class HeaterPacket(val temperature: Double) {
        companion object {
            fun serialize(packet: HeaterPacket, buffer: FriendlyByteBuf) {
                buffer.writeFloat(packet.temperature.toFloat())
            }

            fun deserialize(buffer: FriendlyByteBuf) = HeaterPacket(buffer.readFloat().toDouble())
        }
    }

    companion object {
        private const val SOUND_ANGULAR_VELOCITY = 31.4
    }
}

class StirlingEngineBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: StirlingEngineBlockEntity,
    partialTick: Float
) : AnimatedMachineVisual<StirlingEngineBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)
    private val rotor = createInstance(FlwModels.STIRLING_ENGINE_ROTOR)
    private val yoke = createInstance(FlwModels.STIRLING_ENGINE_YOKE)

    private val heater = ctx.instancerProvider()
        .instancer(
            InstanceTypes.TRANSFORMED,
            PartialModelHelper.applyMaterial(FlwModels.STIRLING_ENGINE_HEATER, FlwMaterials.GLOWING)
        )
        .createInstance()

    override val facing: Direction
        get() = blockEntity.facing

    init {
        createInstance(FlwModels.STIRLING_ENGINE_BODY).toMachineFrame().setChanged()
        pose()
    }

    override fun spannedSections(): LongSet {
        val result = LongOpenHashSet()

        BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1)).forEach {
            result.add(SectionPos.asLong(it))
        }

        return result
    }

    override fun pose() {
        val angle = rotation.update()

        rotor.toMachineFrame()
            .turnWithShaft(Direction.NORTH, angle)
            .setChanged()

        yoke.toMachineFrame()
            .translate(CRANK_RADIUS * cos(angle), 0.0, 0.0)
            .setChanged()

        val color = HeatGlow.evaluate(blockEntity.heaterTemperature)

        heater.toMachineFrame()
            .color(color.x.toInt(), color.y.toInt(), color.z.toInt(), 0xFF)
            .setChanged()
    }

    override fun _delete() {
        super._delete()
        heater.delete()
    }

    companion object {
        private const val CRANK_RADIUS = 1.6 / 16.0
    }
}
