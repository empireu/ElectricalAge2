@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.extensions.common.IClientBlockExtensions
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.registries.ForgeRegistries
import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import org.eln2.mc.client.render.FlwModels
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.lerp
import org.ageseries.libage.mathematics.rounded
import org.ageseries.libage.mathematics.smoothstep
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.Material
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.kinetic.KineticDouble
import org.ageseries.libage.sim.kinetic.KineticExtension
import org.ageseries.libage.sim.kinetic.KineticNodeSet
import org.eln2.mc.*
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.client.render.foundation.addScaledParticle
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.fluids.foundation.*
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3dMask
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.min

/**
 * @param relativeEfficiency The part of the possible work that reaches the shaft at the [ratedAngularVelocity].
 * @param maxFlowRate The steam that passes with a full inlet, in gas mB per second.
 * @param maxTorque The highest torque on the shaft.
 * @param ratedAngularVelocity The speed with the highest power. The torque falls to zero at twice this speed.
 * @param sprayConductance The heat that evaporating cooling water carries away, for each kelvin above the ambient.
 */
data class SteamTurbineGeneratorModel(
    val relativeEfficiency: Double,
    val maxFlowRate: Double,
    val maxTorque: Quantity<Torque>,
    val condenserMass: Quantity<Mass>,
    val condenserMaterial: Material,
    val condenserLeakage: ConnectionParameters,
    val sprayConductance: Quantity<ThermalConductance>,
    val ratedAngularVelocity: Quantity<AngularVelocity>,
    val governorOpenAngularVelocity: Quantity<AngularVelocity>,
    val governorClosedAngularVelocity: Quantity<AngularVelocity>,
    val regulatorOpenTemperature: Quantity<Temperature>,
    val regulatorClosedTemperature: Quantity<Temperature>,
    val condensationBand: Quantity<Temperature>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val breakdownTemperature: Quantity<Temperature>,
    val breakdownExplosionRadius: Float,
) {
    fun limits(
        inlet: SteamProperties,
        hotTemperature: Double,
        coldTemperature: Double,
        angularVelocity: Double,
        outputWaterFill: Double,
        outputSteamFill: Double
    ): Map<SteamTurbineStatus, Double> {
        val band = !condensationBand

        return mapOf(
            SteamTurbineStatus.SteamTooCold to
                risingRamp(hotTemperature, inlet.boilingPoint - band, inlet.boilingPoint) *
                risingRamp(hotTemperature - coldTemperature, 0.0, band),
            SteamTurbineStatus.CondenserTooHot to
                1.0 - risingRamp(coldTemperature, !regulatorOpenTemperature, !regulatorClosedTemperature),
            SteamTurbineStatus.OutputFull to
                (1.0 - risingRamp(outputWaterFill, OUTPUT_THROTTLE_FILL, 1.0)) *
                (1.0 - risingRamp(outputSteamFill, OUTPUT_THROTTLE_FILL, 1.0)),
            SteamTurbineStatus.SpeedLimited to
                1.0 - risingRamp(angularVelocity, !governorOpenAngularVelocity, !governorClosedAngularVelocity)
        )
    }

    fun torqueShare(angularVelocity: Double) =
        (2.0 - angularVelocity / !ratedAngularVelocity).coerceIn(0.0, 2.0)

    companion object {
        private const val OUTPUT_THROTTLE_FILL = 0.75
    }
}

enum class SteamTurbineStatus(val translationKey: String) {
    Running("running"),
    NoSteam("no_steam"),
    SteamTooCold("steam_too_cold"),
    CondenserTooHot("condenser_too_hot"),
    OutputFull("output_full"),
    SpeedLimited("speed_limited")
}

private fun risingRamp(value: Double, start: Double, end: Double) = smoothstep((value - start) / (end - start))

/**
 * All values are for one gas mB.
 * */
class SteamProperties(
    val steamHeatCapacity: Double,
    val waterHeatCapacity: Double,
    val latentHeat: Double,
    val boilingPoint: Double
) {
    fun steamEnthalpy(temperature: Double) =
        waterHeatCapacity * boilingPoint + latentHeat + steamHeatCapacity * (temperature - boilingPoint)

    fun steamEntropy(temperature: Double) = waterEntropy(boilingPoint) + latentHeat / boilingPoint +
        steamHeatCapacity * ln(temperature / boilingPoint)

    fun waterEnthalpy(temperature: Double) = waterHeatCapacity * temperature

    fun waterEntropy(temperature: Double) = waterHeatCapacity * ln(temperature)

    fun condensedFraction(temperature: Double, band: Double) =
        1.0 - risingRamp(temperature, boilingPoint - band, boilingPoint)

    fun exhaustEnthalpy(temperature: Double, band: Double) =
        lerp(steamEnthalpy(temperature), waterEnthalpy(temperature), condensedFraction(temperature, band))

    fun exhaustEntropy(temperature: Double, band: Double) =
        lerp(steamEntropy(temperature), waterEntropy(temperature), condensedFraction(temperature, band))

    companion object {
        fun load(steamFluid: Fluid = Eln2ForgeFluids.STEAM.get()): SteamProperties? {
            val steam = PhysicalFluidManager.getProperties(steamFluid)
                ?: return null

            val water = PhysicalFluidManager.getProperties(Fluids.WATER)
                ?: return null

            val condensation = FluidTransformationManager.getTransformations(steamFluid)?.condensation
                ?: return null

            return SteamProperties(
                !steam.specificHeatCapacity / steam.gasExpansionFactor,
                !water.specificHeatCapacity / steam.gasExpansionFactor,
                !condensation.enthalpy / steam.gasExpansionFactor,
                !condensation.temperature
            )
        }
    }
}

/**
 * @param heat The energy that the steam gives up, for one gas mB.
 * @param work The part of the [heat] that can become work without breaking the second law.
 * */
class SteamExpansion(val heat: Double, val work: Double, val condensedFraction: Double) {
    companion object {
        fun calculate(
            inlet: SteamProperties,
            exhaust: SteamProperties,
            hotTemperature: Double,
            coldTemperature: Double,
            band: Double
        ): SteamExpansion {
            val heat = inlet.steamEnthalpy(hotTemperature) - exhaust.exhaustEnthalpy(coldTemperature, band)
            val entropyDrop = inlet.steamEntropy(hotTemperature) - exhaust.exhaustEntropy(coldTemperature, band)

            return SteamExpansion(
                heat.coerceAtLeast(0.0),
                (heat - coldTemperature * entropyDrop).coerceIn(0.0, heat.coerceAtLeast(0.0)),
                exhaust.condensedFraction(coldTemperature, band)
            )
        }
    }
}

class SteamTurbineKineticObject(cell: SteamTurbineCell) : KineticObject<SteamTurbineCell>(cell), PersistentObject {
    val node = KineticDouble()

    init {
        cell.shaftFriction.applyTo(node)
    }

    override fun addNodes(builder: KineticNodeSet) {
        builder.add(node)
    }

    override fun offerExtension(remote: KineticObject<*>): KineticExtension? {
        if (remote !is SteamTurbineKineticPortKineticObject) {
            return null
        }

        val localPos = cell.locator.requireLocator(Locators.BLOCK)
        val remotePos = remote.cell.locator.requireLocator(Locators.BLOCK)
        val facing = cell.locator.requireLocator(Locators.CONVENTIONAL_FACING)

        val localRemote = MultiblockTransformations.transformWorldMultiblock(
            facing.direction, localPos, remotePos
        )

        return if (localRemote.x < 0) {
            node.e1
        } else {
            node.e2
        }
    }

    override fun saveObjectNbt() = CompoundTag().also {
        it.putDouble(ANGLE, node.angle)
        it.putDouble(OMEGA, node.angularVelocity)
    }

    override fun loadObjectNbt(tag: CompoundTag) {
        node.setExternalAngle(tag.getDouble(ANGLE))
        node.angularVelocity = tag.getDouble(OMEGA)
    }

    companion object {
        private const val ANGLE = "angle"
        private const val OMEGA = "omega"
    }
}
class SteamTurbineCell(ci: CellCreateInfo, val model: SteamTurbineGeneratorModel, val shaftFriction: FrictionNodeDescription) : Cell(ci) {

    @SimObject
    val kinetic = SteamTurbineKineticObject(this)

    @SimObject
    val thermal = ThermalWireObject(
        this,
        ThermalMassDefinition(model.condenserMaterial, mass = model.condenserMass)(),
        model.condenserLeakage
    )

    @Behavior
    val kineticBreakdown = KineticBreakdownBehavior.create(
        model.breakdownAngularVelocity,
        ExplosionConsumer { explode() },
        kinetic.node::angularVelocity
    )

    @Behavior
    val thermalBreakdown = ThermalBreakdownBehavior.create(
        model.breakdownTemperature,
        this,
        ExplosionConsumer { explode() },
        thermal.thermalBody::temperature
    )

    @Replicator
    fun kineticReplicator(target: InternalKineticStateConsumer) = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(kinetic.node),
        target,
        this,
        kinetic.node::simulation
    )

    override fun kineticObjectPredicate(remote: KineticObject<*>): Boolean {
        if (remote.cell is SteamTurbineKineticPortCell) {
            return true
        }

        return super.kineticObjectPredicate(remote)
    }

    override fun thermalObjectPredicate(remote: ThermalObject<*>): Boolean {
        if (remote.cell is SteamTurbineThermalPortCell) {
            return true
        }

        return super.thermalObjectPredicate(remote)
    }
    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
        subscribers.addPost(this::simulationPost)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addStart(this::serverStart)
        subscribers.addEnd(this::serverEnd)
    }

    //#region Snapshot and Delta

    class Snapshot(
        val inlet: SteamProperties,
        val exhaust: SteamProperties,
        val steam: Double,
        val steamTemperature: Double,
        val outputWater: Double,
        val outputSteam: Double,
        val coolingWater: Double,
        val expansionFactor: Double
    )

    var snapshot: Snapshot? = null
        private set

    var deltaSteamConsumed = 0.0
        internal set

    var deltaWaterProduced = 0.0
        internal set

    var deltaSteamProduced = 0.0
        internal set

    var deltaCoolingWater = 0.0
        internal set

    var deltaShaftWork = 0.0
        internal set

    var deltaReleasedHeat = 0.0
        internal set

    var status = SteamTurbineStatus.NoSteam
        internal set

    var shaftPower = Quantity(0.0, WATT)
        private set

    var steamFlow = 0.0
        private set

    var efficiency = 0.0
        private set

    private var lastSentFlow = SteamTurbineFlow(0.0, 0.0)

    fun fluidHandler(): SteamTurbineBlockEntity.SteamTurbineFluidHandler? {
        return (container as? SteamTurbineBlockEntity)?.fluidHandler
    }

    //#endregion

    private val generator = SteamTurbineGenerator(this)

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        generator.preTick(dt)
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        generator.postTick(dt)
    }

    private fun serverStart(dt: Double, phase: ServerPhase) {
        val handler = fluidHandler()
            ?: return

        runningMilestone.update(
            dt,
            abs(kinetic.node.angularVelocity) > MILESTONE_SPEED * !model.ratedAngularVelocity
        )

        val inlet = SteamProperties.load(handler.inputFluid)
        val exhaust = SteamProperties.load()

        snapshot = if (inlet == null || exhaust == null) {
            null
        }
        else {
            Snapshot(
                inlet,
                exhaust,
                handler.inputSteam,
                handler.inputTemperature,
                handler.outputWater,
                handler.outputSteam,
                handler.coolingWater,
                PhysicalFluidManager.requireProperties(handler.inputFluid).gasExpansionFactor
            )
        }

        deltaSteamConsumed = 0.0
        deltaWaterProduced = 0.0
        deltaSteamProduced = 0.0
        deltaCoolingWater = 0.0
        deltaShaftWork = 0.0
        deltaReleasedHeat = 0.0
    }

    private fun serverEnd(dt: Double, phase: ServerPhase) {
        val handler = fluidHandler()
            ?: return

        val coldTemperature = !thermal.thermalBody.temperature

        handler.takeSteam(deltaSteamConsumed)
        handler.coolingWater = (handler.coolingWater - deltaCoolingWater).coerceAtLeast(0.0)
        handler.addExhaust(deltaWaterProduced, deltaSteamProduced, coldTemperature)

        if (deltaSteamConsumed > 0.0 || deltaCoolingWater > 0.0) {
            setChanged()
            handler.onChanged()
        }

        steamFlow = deltaSteamConsumed / dt
        shaftPower = Quantity(deltaShaftWork / dt)
        efficiency = if (deltaReleasedHeat > 0.0) {
            (deltaShaftWork / deltaReleasedHeat).coerceIn(0.0, 1.0)
        }
        else {
            0.0
        }

        val flow = SteamTurbineFlow(steamFlow / model.maxFlowRate, deltaCoolingWater / dt)

        if (!flow.steam.approxEq(lastSentFlow.steam, FLOW_TOLERANCE) ||
            !flow.coolingWater.approxEq(lastSentFlow.coolingWater, FLOW_TOLERANCE)
        ) {
            lastSentFlow = flow
            sendFlow()
        }
    }

    fun sendFlow() {
        (container as? SteamTurbineBlockEntity)?.sendBulkPacket(SteamTurbineFlow::serialize, lastSentFlow)
    }

    companion object {
        private const val MILESTONE_SPEED = 0.9
        private const val MILESTONE_TIME = 10.0
        private const val FLOW_TOLERANCE = 0.01
    }

    private val runningMilestone = SustainedMilestone(this, Milestone.SteamTurbineRunning, MILESTONE_TIME)

    @OnServerThread
    private fun explode(): Boolean {
        val blockEntity = container as? BlockEntity
            ?: return false

        val level = blockEntity.level as? ServerLevel
            ?: return false

        val center = blockEntity.blockPos.center

        if (!defaultNotifier(this)) {
            return false
        }

        level.explode(
            null, center.x, center.y, center.z, model.breakdownExplosionRadius, Level.ExplosionInteraction.BLOCK
        )

        return true
    }

    override fun saveCellData() = CompoundTag()

    override fun loadCellData(tag: CompoundTag) { }
}
/**
 * @param steam The share of the highest steam flow.
 * @param coolingWater The cooling water that evaporates, in mB per second.
 * */
data class SteamTurbineFlow(val steam: Double, val coolingWater: Double) {
    companion object {
        fun serialize(packet: SteamTurbineFlow, buffer: FriendlyByteBuf) {
            buffer.writeFloat(packet.steam.toFloat())
            buffer.writeFloat(packet.coolingWater.toFloat())
        }

        fun deserialize(buffer: FriendlyByteBuf) = SteamTurbineFlow(
            buffer.readFloat().toDouble(),
            buffer.readFloat().toDouble()
        )
    }
}

/**
 * The steam expands from the inlet to the temperature of the condenser and turns the shaft.
 * The condenser takes all the heat that doesn't become work.
 */
class SteamTurbineGenerator(val cell: SteamTurbineCell) {
    private var appliedTorque = 0.0
    private var speedBeforeStep = 0.0
    private var releasedHeat = 0.0

    fun preTick(dt: Double) {
        val model = cell.model
        val node = cell.kinetic.node
        val angularVelocity = node.angularVelocity

        appliedTorque = 0.0
        releasedHeat = 0.0
        speedBeforeStep = angularVelocity
        node.externalTorque = 0.0

        val snapshot = cell.snapshot
            ?: return

        val steam = snapshot.steam - cell.deltaSteamConsumed

        if (steam < FractionalFluidStack.EPSILON) {
            cell.status = SteamTurbineStatus.NoSteam
            return
        }

        val coldTemperature = !cell.thermal.thermalBody.temperature

        val limits = model.limits(
            snapshot.inlet,
            snapshot.steamTemperature,
            coldTemperature,
            angularVelocity,
            (snapshot.outputWater + cell.deltaWaterProduced) /
                SteamTurbineBlockEntity.SteamTurbineFluidHandler.OUTPUT_WATER_CAPACITY,
            (snapshot.outputSteam + cell.deltaSteamProduced) /
                SteamTurbineBlockEntity.SteamTurbineFluidHandler.OUTPUT_STEAM_CAPACITY
        )

        val strongestLimit = limits.minBy { it.value }

        cell.status = if (strongestLimit.value < THROTTLED_VALVE) {
            strongestLimit.key
        }
        else {
            SteamTurbineStatus.Running
        }

        val fill = steam / SteamTurbineBlockEntity.SteamTurbineFluidHandler.INPUT_STEAM_CAPACITY
        val valve = limits.values.fold(1.0) { product, limit -> product * limit }
        val consumed = min(steam, model.maxFlowRate * fill * valve * dt)

        if (consumed <= 0.0) {
            return
        }

        val expansion = SteamExpansion.calculate(
            snapshot.inlet,
            snapshot.exhaust,
            snapshot.steamTemperature,
            coldTemperature,
            !model.condensationBand
        )

        val availablePower = consumed / dt * expansion.work * model.relativeEfficiency

        appliedTorque = min(
            availablePower * model.torqueShare(angularVelocity) / !model.ratedAngularVelocity,
            !model.maxTorque
        )
        releasedHeat = consumed * expansion.heat
        node.externalTorque = appliedTorque

        cell.deltaSteamConsumed += consumed
        cell.deltaWaterProduced += consumed * expansion.condensedFraction / snapshot.expansionFactor
        cell.deltaSteamProduced += consumed * (1.0 - expansion.condensedFraction)
        cell.deltaReleasedHeat += releasedHeat
    }

    fun postTick(dt: Double) {
        val node = cell.kinetic.node
        val body = cell.thermal.thermalBody
        val shaftWork = appliedTorque * 0.5 * (speedBeforeStep + node.angularVelocity) * dt

        cell.deltaShaftWork += shaftWork
        body.energy += Quantity(releasedHeat - shaftWork + node.deltaHeatFromFriction - evaporate(dt), JOULE)
    }

    private fun evaporate(dt: Double): Double {
        val snapshot = cell.snapshot
            ?: return 0.0

        val excess = !cell.thermal.thermalBody.temperature - !cell.environmentData.ambientTemperature

        if (excess <= 0.0) {
            return 0.0
        }

        val heatPerMillibucket = snapshot.exhaust.latentHeat * snapshot.expansionFactor
        val water = snapshot.coolingWater - cell.deltaCoolingWater
        val evaporated = min(!cell.model.sprayConductance * excess * dt / heatPerMillibucket, water)

        cell.deltaCoolingWater += evaporated

        return evaporated * heatPerMillibucket
    }

    companion object {
        private const val THROTTLED_VALVE = 0.5
    }
}

class SteamTurbineBlock : UprightHorizontalDirectionCellBlock<SteamTurbineCell>() {
    override fun getCellProvider() = Eln2SteamTurbine.STEAM_TURBINE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = SteamTurbineBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState?, pAdjacentState: BlockState?, pDirection: Direction?) = true

    override fun initializeClient(consumer: Consumer<IClientBlockExtensions?>) {
        consumer.accept(ReplaceVanillaParticlesBlockExtension)
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "steam", "cooling", "shaft").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.steam_turbine.$it").withStyle(ChatFormatting.GRAY))
        }
    }

    override fun <T : BlockEntity?> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (pLevel.isClientSide) {
            return BlockEntityTicker { _, _, _, pBlockEntity ->
                if (pBlockEntity is SteamTurbineBlockEntity) {
                    pBlockEntity.clientTick()
                }
            }
        }

        return null
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block)) {
            if (!pLevel.isClientSide) {
                val blockEntity = pLevel.getBlockEntity(pPos) as? SteamTurbineBlockEntity
                blockEntity?.destroyDelegates()
            }
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }

    override fun spatialNeighborScan(level: Level, results: HashSet<CellAndContainerHandle>, cell: Cell) {
        val pos = cell.locator.requireLocator(Locators.BLOCK)
        val facing = cell.locator.requireLocator(Locators.CONVENTIONAL_FACING)
        val blockEntity = level.getBlockEntity(pos) as? SteamTurbineBlockEntity ?: return

        blockEntity.delegateMap.forEachDelegateInWorld(facing.direction, pos) { delegatePos ->
            val delegate = level.getBlockEntity(delegatePos) as? MultiblockDelegateCellBlockEntity<*> ?: return@forEachDelegateInWorld
            results.add(CellAndContainerHandle.captureInScope(delegate.cell))
        }
    }
}

class SteamTurbineBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<SteamTurbineCell>(pos, state, Eln2SteamTurbine.STEAM_TURBINE_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<SteamTurbineBlockEntity>,
    BulkPacketHandlerBlockEntity,
    InternalKineticStateConsumer,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap get() = Eln2SteamTurbine.STEAM_TURBINE_DELEGATE_MAP.value

    @ClientOnly
    class RenderState {
        var targetAngularVelocity = 0.0
        var targetSteamFlow = 0.0
        var coolingWater = 0.0

        val angularVelocitySmoother = FramerateIndependentSmoother1d(0.2)
        val steamFlowSmoother = FramerateIndependentSmoother1d(0.3)

        var steamSound: SimpleLoopingBlockEntitySoundInstance<SteamTurbineBlockEntity>? = null
        var frictionSound: SimpleLoopingBlockEntitySoundInstance<SteamTurbineBlockEntity>? = null
    }

    @ClientOnly
    var renderState: RenderState? = null
        private set

    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    override fun setLevel(pLevel: Level) {
        super.setLevel(pLevel)

        if (pLevel.isClientSide) {
            renderState = RenderState()
        }
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<RotatingKineticState>(RotatingKineticState::deserialize) {
            renderState?.targetAngularVelocity = it.angularVelocity
            rotation.load(it)
        }

        handler.withHandler<SteamTurbineFlow>(SteamTurbineFlow::deserialize) {
            renderState?.targetSteamFlow = it.steam
            renderState?.coolingWater = it.coolingWater
        }
    }

    @ServerOnly
    override fun onKineticStateChanged(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ClientOnly
    fun clientTick() {
        val state = renderState ?: return

        showVapor(state.coolingWater)

        if (state.steamSound == null) {
            state.steamSound = SimpleLoopingBlockEntitySoundInstance(this, Eln2SteamTurbine.STEAM_TURBINE_STEAM_SOUND.get()).also {
                it.events.registerHandler<SoundInstanceTickEvent> { _ ->
                    state.steamFlowSmoother.update(state.targetSteamFlow)
                    it.soundInfo = SoundInfo.steamFlow(
                        state.steamFlowSmoother.value,
                        1.0
                    )
                }

                it.registerOnAudioManager()
            }
        }

        if (state.frictionSound == null) {
            state.frictionSound = SimpleLoopingBlockEntitySoundInstance(this, Eln2SteamTurbine.STEAM_TURBINE_FRICTION_SOUND.get()).also {
                it.events.registerHandler<SoundInstanceTickEvent> { _ ->
                    state.angularVelocitySmoother.update(state.targetAngularVelocity)
                    it.soundInfo = SoundInfo.turbineFriction(
                        state.angularVelocitySmoother.value,
                        !Eln2SteamTurbine.STEAM_TURBINE_MODEL.ratedAngularVelocity
                    )
                }

                it.registerOnAudioManager()
            }
        }
    }

    @ClientOnly
    private fun showVapor(coolingWater: Double) {
        val random = level!!.random

        repeat(floor(coolingWater * VAPOR_RATE + random.nextDouble()).toInt()) {
            val right = Vec3.atLowerCornerOf(representativeFacing.clockWise.normal)

            addScaledParticle(
                ParticleTypes.CLOUD,
                Vec3.atBottomCenterOf(blockPos)
                    .add(right.scale(VENT_DISTANCE + (random.nextDouble() - 0.5) * 0.3))
                    .add(0.0, VENT_HEIGHT, 0.0),
                Vec3((random.nextDouble() - 0.5) * 0.03, 0.08, (random.nextDouble() - 0.5) * 0.03),
                1.5f
            )
        }
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendBulkPacket(RotatingKineticState::serialize, RotatingKineticState(cell.kinetic.node.angle, cell.kinetic.node.angularVelocity))
            cell.sendFlow()
        }

        return super.getUpdateTag()
    }

    //#region Capability

    class SteamTurbineFluidHandler(
        val ambientTemperature: () -> Quantity<Temperature>,
        val onChanged: () -> Unit
    ) {
        companion object {
            const val INPUT_STEAM_CAPACITY = 640.0
            const val OUTPUT_WATER_CAPACITY = 128.0
            const val OUTPUT_STEAM_CAPACITY = 12800.0
            const val COOLING_WATER_CAPACITY = 200.0

            private const val INPUT_FLUID = "inputFluid"
            private const val INPUT_STEAM = "inputSteam"
            private const val INPUT_FLUID_ENERGY = "inputFluidEnergy"
            private const val OUTPUT_WATER = "outputWater"
            private const val OUTPUT_STEAM = "outputSteam"
            private const val OUTPUT_FLUID_ENERGY = "outputFluidEnergy"
            private const val COOLING_WATER = "coolingWater"

            fun isSteam(fluid: Fluid) =
                fluid == Eln2ForgeFluids.STEAM.get() || fluid == Eln2ForgeFluids.PRESSURE_STEAM.get()
        }

        var inputSteam = 0.0
        var inputFluidEnergy = 0.0
        var outputWater = 0.0
        var outputSteam = 0.0
        var outputFluidEnergy = 0.0
        var coolingWater = 0.0

        var inputFluid: Fluid = Eln2ForgeFluids.STEAM.get()
            private set

        val steamFluid: Fluid get() = Eln2ForgeFluids.STEAM.get()
        val waterFluid: Fluid get() = Fluids.WATER

        private fun heatCapacity(fluid: Fluid): Double {
            val properties = PhysicalFluidManager.getPropertiesWithFallback(fluid)

            return !properties.specificHeatCapacity / properties.gasExpansionFactor
        }

        val inputCp: Double get() = heatCapacity(inputFluid)
        val steamCp: Double get() = heatCapacity(steamFluid)
        val waterCp: Double get() = heatCapacity(waterFluid)

        val inputTemperature: Double get() = if (inputSteam < FractionalFluidStack.EPSILON) {
            !ambientTemperature()
        }
        else {
            inputFluidEnergy / (inputSteam * inputCp)
        }

        fun accepts(fluid: Fluid) =
            isSteam(fluid) && (fluid == inputFluid || inputSteam < FractionalFluidStack.EPSILON)

        fun addSteam(fluid: Fluid, amount: Double, temperature: Double) {
            if (fluid != inputFluid) {
                inputFluid = fluid
                inputSteam = 0.0
                inputFluidEnergy = 0.0
            }

            inputSteam += amount
            inputFluidEnergy += amount * inputCp * temperature
        }

        fun takeSteam(amount: Double) {
            val energy = amount * inputCp * inputTemperature

            inputSteam = (inputSteam - amount).coerceAtLeast(0.0)
            inputFluidEnergy = (inputFluidEnergy - energy).coerceAtLeast(0.0)
        }

        fun addExhaust(water: Double, steam: Double, temperature: Double) {
            outputWater += water
            outputSteam += steam
            outputFluidEnergy += (water * waterCp + steam * steamCp) * temperature
        }

        val outputTemperature: Double get() {
            val totalCp = outputWater * waterCp + outputSteam * steamCp

            if (totalCp < FractionalFluidStack.EPSILON) {
                return !ambientTemperature()
            }

            return outputFluidEnergy / totalCp
        }

        val inputHandler = SteamTurbineInputFluidHandler(this)
        val outputHandler = SteamTurbineOutputFluidHandler(this)
        val coolingHandler = SteamTurbineCoolingFluidHandler(this)

        fun saveNbt(tag: CompoundTag) {
            tag.putString(INPUT_FLUID, ForgeRegistries.FLUIDS.getKey(inputFluid).toString())
            tag.putDouble(INPUT_STEAM, inputSteam)
            tag.putDouble(COOLING_WATER, coolingWater)
            tag.putDouble(INPUT_FLUID_ENERGY, inputFluidEnergy)
            tag.putDouble(OUTPUT_WATER, outputWater)
            tag.putDouble(OUTPUT_STEAM, outputSteam)
            tag.putDouble(OUTPUT_FLUID_ENERGY, outputFluidEnergy)
        }

        fun loadNbt(tag: CompoundTag) {
            ResourceLocation.tryParse(tag.getString(INPUT_FLUID))
                ?.let { ForgeRegistries.FLUIDS.getValue(it) }
                ?.takeIf { isSteam(it) }
                ?.let { inputFluid = it }

            inputSteam = tag.getDouble(INPUT_STEAM)
            coolingWater = tag.getDouble(COOLING_WATER)
            inputFluidEnergy = tag.getDouble(INPUT_FLUID_ENERGY)
            outputWater = tag.getDouble(OUTPUT_WATER)
            outputSteam = tag.getDouble(OUTPUT_STEAM)
            outputFluidEnergy = tag.getDouble(OUTPUT_FLUID_ENERGY)
        }
    }

    class SteamTurbineInputFluidHandler(val parent: SteamTurbineFluidHandler) : IThermalFluidHandler {
        override fun getTanks() = 1

        override fun getFractionalFluidInTank(tank: Int) = when (tank) {
            0 -> FractionalFluidStack(parent.inputFluid, parent.inputSteam)
            else -> FractionalFluidStack.EMPTY
        }

        override fun getFractionalTankCapacity(tank: Int) = when (tank) {
            0 -> SteamTurbineFluidHandler.INPUT_STEAM_CAPACITY
            else -> 0.0
        }

        override fun getFluidInTank(tank: Int): FluidStack = getFractionalFluidInTank(tank).quantized()
        override fun getTankCapacity(tank: Int): Int = getFractionalTankCapacity(tank).toInt()

        override fun isFluidValid(tank: Int, stack: FluidStack): Boolean {
            return tank == 0 && parent.accepts(stack.fluid)
        }

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction): Int {
            if (resource.isEmpty) {
                return 0
            }

            val fractional = resource.fractional()
            val simulated = fillThermal(fractional, OptionalDouble.EMPTY, IFluidHandler.FluidAction.SIMULATE)
            val quantized = fractional.copyWithAmount(simulated).quantized()

            if (quantized.isEmpty) {
                return 0
            }

            if (action == IFluidHandler.FluidAction.SIMULATE) {
                return quantized.amount
            }

            fillThermal(quantized.fractional(), OptionalDouble.EMPTY, IFluidHandler.FluidAction.EXECUTE)

            return quantized.amount
        }

        override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction): Double {
            return fillThermal(resource, OptionalDouble.EMPTY, action)
        }

        override fun fillThermal(resource: FractionalFluidStack, temperature: OptionalDouble, action: IFluidHandler.FluidAction): Double {
            if (resource.isEmpty || !parent.accepts(resource.fluid)) {
                return 0.0
            }

            val space = SteamTurbineFluidHandler.INPUT_STEAM_CAPACITY - parent.inputSteam
            val accepted = resource.amount.coerceAtMost(space)

            if (accepted < FractionalFluidStack.EPSILON) {
                return 0.0
            }

            if (action == IFluidHandler.FluidAction.EXECUTE) {
                val incomingTemp = if (temperature.isPresent) {
                    temperature.unwrap()
                } else {
                    SteamProperties.load(resource.fluid)?.boilingPoint ?: !parent.ambientTemperature()
                }

                parent.addSteam(resource.fluid, accepted, incomingTemp)
                parent.onChanged()
            }

            return accepted
        }

        override fun drain(resource: FluidStack?, action: IFluidHandler.FluidAction?): FluidStack = FluidStack.EMPTY
        override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction?): FluidStack = FluidStack.EMPTY
        override fun drainFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) = FractionalFluidStack.EMPTY
        override fun drainFractional(maxDrain: Double, action: IFluidHandler.FluidAction) = FractionalFluidStack.EMPTY
        override fun drainThermal(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) = null
        override fun drainThermal(maxDrain: Double, action: IFluidHandler.FluidAction) = null
    }

    class SteamTurbineOutputFluidHandler(val parent: SteamTurbineFluidHandler) : IThermalFluidHandler {
        private val isSteamFirst get() =
            parent.outputSteam / SteamTurbineFluidHandler.OUTPUT_STEAM_CAPACITY >
                parent.outputWater / SteamTurbineFluidHandler.OUTPUT_WATER_CAPACITY

        override fun getTanks() = 2

        private fun isSteamTank(tank: Int) = (tank == 0) == isSteamFirst

        override fun getFractionalFluidInTank(tank: Int): FractionalFluidStack = when {
            tank !in 0 until tanks -> FractionalFluidStack.EMPTY
            isSteamTank(tank) -> FractionalFluidStack(parent.steamFluid, parent.outputSteam)
            else -> FractionalFluidStack(parent.waterFluid, parent.outputWater)
        }

        override fun getFractionalTankCapacity(tank: Int): Double = when {
            tank !in 0 until tanks -> 0.0
            isSteamTank(tank) -> SteamTurbineFluidHandler.OUTPUT_STEAM_CAPACITY
            else -> SteamTurbineFluidHandler.OUTPUT_WATER_CAPACITY
        }

        override fun getFluidInTank(tank: Int): FluidStack = getFractionalFluidInTank(tank).quantized()
        override fun getTankCapacity(tank: Int): Int = getFractionalTankCapacity(tank).toInt()

        override fun isFluidValid(tank: Int, stack: FluidStack) = false

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction) = 0
        override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) = 0.0
        override fun fillThermal(resource: FractionalFluidStack, temperature: OptionalDouble, action: IFluidHandler.FluidAction) = 0.0

        override fun drainThermal(resource: FractionalFluidStack, action: IFluidHandler.FluidAction): ThermalFluidStack? {
            if (resource.isEmpty) {
                return null
            }

            if (resource.fluid == parent.waterFluid) {
                return drainWaterThermal(resource.amount, action)
            }

            if (resource.fluid == parent.steamFluid) {
                return drainSteamThermal(resource.amount, action)
            }

            return null
        }

        override fun drainThermal(maxDrain: Double, action: IFluidHandler.FluidAction): ThermalFluidStack? {
            if (maxDrain < FractionalFluidStack.EPSILON) {
                return null
            }

            return if (isSteamFirst) {
                drainSteamThermal(maxDrain, action)
            }
            else {
                drainWaterThermal(maxDrain, action) ?: drainSteamThermal(maxDrain, action)
            }
        }

        private fun drainWaterThermal(amount: Double, action: IFluidHandler.FluidAction): ThermalFluidStack? {
            val drained = amount.coerceAtMost(parent.outputWater)

            if (drained < FractionalFluidStack.EPSILON) {
                return null
            }

            val temp = parent.outputTemperature

            if (action == IFluidHandler.FluidAction.EXECUTE) {
                parent.outputWater -= drained
                parent.outputFluidEnergy -= drained * parent.waterCp * temp
                parent.onChanged()
            }

            return ThermalFluidStack(FractionalFluidStack(parent.waterFluid, drained), temp)
        }

        private fun drainSteamThermal(amount: Double, action: IFluidHandler.FluidAction): ThermalFluidStack? {
            val drained = amount.coerceAtMost(parent.outputSteam)

            if (drained < FractionalFluidStack.EPSILON) {
                return null
            }

            val temp = parent.outputTemperature

            if (action == IFluidHandler.FluidAction.EXECUTE) {
                parent.outputSteam -= drained
                parent.outputFluidEnergy -= drained * parent.steamCp * temp
                parent.onChanged()
            }

            return ThermalFluidStack(FractionalFluidStack(parent.steamFluid, drained), temp)
        }

        override fun drainFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction): FractionalFluidStack {
            return drainThermal(resource, action)?.packet ?: FractionalFluidStack.EMPTY
        }

        override fun drainFractional(maxDrain: Double, action: IFluidHandler.FluidAction): FractionalFluidStack {
            return drainThermal(maxDrain, action)?.packet ?: FractionalFluidStack.EMPTY
        }

        override fun drain(resource: FluidStack?, action: IFluidHandler.FluidAction?): FluidStack {
            if (resource == null || action == null || resource.isEmpty) {
                return FluidStack.EMPTY
            }

            val available = drainFractional(resource.fractional(), IFluidHandler.FluidAction.SIMULATE).quantized()

            if (action == IFluidHandler.FluidAction.EXECUTE) {
                drainFractional(available.fractional(), action)
            }

            return available
        }

        override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction?): FluidStack {
            if (action == null || maxDrain <= 0) {
                return FluidStack.EMPTY
            }

            val available = (0 until tanks).map { getFluidInTank(it) }.firstOrNull { !it.isEmpty }
                ?: return FluidStack.EMPTY

            return drain(FluidStack(available, maxDrain), action)
        }
    }

    class SteamTurbineCoolingFluidHandler(val parent: SteamTurbineFluidHandler) : IFractionalFluidHandler {
        override fun getTanks() = 1

        override fun getFractionalFluidInTank(tank: Int) = FractionalFluidStack(Fluids.WATER, parent.coolingWater)

        override fun getFractionalTankCapacity(tank: Int) = SteamTurbineFluidHandler.COOLING_WATER_CAPACITY

        override fun getFluidInTank(tank: Int) = FluidStack(Fluids.WATER, parent.coolingWater.toInt())

        override fun getTankCapacity(tank: Int) = SteamTurbineFluidHandler.COOLING_WATER_CAPACITY.toInt()

        override fun isFluidValid(tank: Int, stack: FluidStack) = stack.fluid == Fluids.WATER

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction): Int {
            if (resource.fluid != Fluids.WATER) {
                return 0
            }

            val space = floor(SteamTurbineFluidHandler.COOLING_WATER_CAPACITY - parent.coolingWater).toInt()
            val accepted = min(resource.amount, space)

            if (action == IFluidHandler.FluidAction.EXECUTE) {
                parent.coolingWater += accepted
                parent.onChanged()
            }

            return accepted
        }

        override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction): Double {
            if (resource.fluid != Fluids.WATER) {
                return 0.0
            }

            val accepted = min(
                resource.amount,
                SteamTurbineFluidHandler.COOLING_WATER_CAPACITY - parent.coolingWater
            )

            if (accepted < FractionalFluidStack.EPSILON) {
                return 0.0
            }

            if (action == IFluidHandler.FluidAction.EXECUTE) {
                parent.coolingWater += accepted
                parent.onChanged()
            }

            return accepted
        }

        override fun drainFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
            FractionalFluidStack.EMPTY

        override fun drainFractional(maxDrain: Double, action: IFluidHandler.FluidAction) = FractionalFluidStack.EMPTY

        override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY

        override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY
    }

    val fluidHandler = SteamTurbineFluidHandler({ cell.environmentData.ambientTemperature }, ::setChanged)
    val inputFluidLazy: LazyOptional<SteamTurbineInputFluidHandler> = LazyOptional.of { fluidHandler.inputHandler }
    val outputFluidLazy: LazyOptional<SteamTurbineOutputFluidHandler> = LazyOptional.of { fluidHandler.outputHandler }
    val coolingFluidLazy: LazyOptional<SteamTurbineCoolingFluidHandler> =
        LazyOptional.of { fluidHandler.coolingHandler }

    override fun invalidateCaps() {
        super.invalidateCaps()
        inputFluidLazy.invalidate()
        outputFluidLazy.invalidate()
        coolingFluidLazy.invalidate()
    }

    //#endregion

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        fluidHandler.saveNbt(pTag)
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        fluidHandler.loadNbt(pTag)
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(Component.translatable("waila.$MODID.steam_turbine_status.${cell.status.translationKey}"))
        builder.translateQuantityRow("shaft_power", cell.shaftPower)
        builder.efficiency(cell.efficiency)
        builder.translateRow("steam_flow", "%.0f mB/s".format(cell.steamFlow))

        if (fluidHandler.inputSteam > 0.0) {
            builder.translateQuantityRow("steam_temperature", Quantity<Temperature>(fluidHandler.inputTemperature))
        }

        builder.translateQuantityRow("condenser_temperature", cell.thermal.thermalBody.temperature)
        builder.translateRow("cooling_water", "%.0f mB".format(fluidHandler.coolingWater))
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        private const val VAPOR_RATE = 0.4
        private const val VENT_DISTANCE = 2.0
        private const val VENT_HEIGHT = 2.85
    }
}

class SteamTurbineKineticPortKineticObject(cell: SteamTurbineKineticPortCell) : KineticObject<SteamTurbineKineticPortCell>(cell), PersistentObject {
    val node = KineticDouble()

    init {
        KINETIC_PORT_FRICTION_DESCRIPTION.applyTo(node)
    }

    override fun addNodes(builder: KineticNodeSet) {
        builder.add(node)
    }

    override fun offerExtension(remote: KineticObject<*>): KineticExtension? {
        return if (remote is SteamTurbineKineticObject) {
            node.e2
        } else {
            node.e1
        }
    }

    override fun saveObjectNbt() = CompoundTag().also {
        it.putDouble(ANGLE, node.angle)
        it.putDouble(OMEGA, node.angularVelocity)
    }

    override fun loadObjectNbt(tag: CompoundTag) {
        node.setExternalAngle(tag.getDouble(ANGLE))
        node.angularVelocity = tag.getDouble(OMEGA)
    }

    companion object {
        private const val ANGLE = "angle"
        private const val OMEGA = "omega"
    }
}

class SteamTurbineKineticPortCell(
    ci: CellCreateInfo,
    override val kineticMap: PoleMap,
    override val kineticSize: KineticSize,
) : Cell(ci), SidedKineticMapped<SteamTurbineKineticPortCell>
{
    override fun kineticObjectPredicate(remote: KineticObject<*>): Boolean {
        if (remote.cell is SteamTurbineCell) {
            return true
        }

        return super.kineticObjectPredicate(remote)
    }

    @SimObject
    val kinetic = SteamTurbineKineticPortKineticObject(this)
}

class SteamTurbineKineticDelegateBlock(val portLabel: String) : MultiblockDelegateUprightHorizontalDirectionCellBlock<SteamTurbineKineticPortCell>() {
    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override val pipelikeMask get() = Base6Direction3dMask.LEFT + Base6Direction3dMask.RIGHT

    override fun getCellProvider() = Eln2SteamTurbine.STEAM_TURBINE_KINETIC_DELEGATE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = SteamTurbineKineticDelegateBlockEntity(pPos, pState).also { it.portLabel = portLabel }

    override fun spatialNeighborScan(level: Level, results: HashSet<CellAndContainerHandle>, cell: Cell) {
        val blockEntity = level.getBlockEntity(cell.locator.requireLocator(Locators.BLOCK))
            as? SteamTurbineKineticDelegateBlockEntity ?: return

        val representative = getRepresentativeFromDelegateBlockEntity<SteamTurbineBlockEntity>(
            blockEntity, blockEntity.representativePos
        )

        val facing = cell.locator.requireLocator(Locators.CONVENTIONAL_FACING).direction

        planarCellScan(level, cell, facing.clockWise, results::add)
        planarCellScan(level, cell, facing.counterClockWise, results::add)
        pipelikeCellScan(level, cell, results::add)

        results.add(CellAndContainerHandle.captureInScope(representative.cell))
    }
}

class SteamTurbineKineticDelegateBlockEntity(pos: BlockPos, state: BlockState) :
    MultiblockDelegateCellBlockEntity<SteamTurbineKineticPortCell>(
        pos, state, Eln2SteamTurbine.STEAM_TURBINE_KINETIC_DELEGATE_BLOCK_ENTITY.get()
    ),
    ComponentDisplay
{
    var portLabel: String = "?"

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.debugInIDE { "Kinetic Port [$portLabel] @ $blockPos (rep: $representativePos)" }
        builder.debugInIDE { "Vel: ${cell.kinetic.node.angularVelocity.rounded()}" }
    }
}

class SteamTurbineThermalPortCell(
    ci: CellCreateInfo,
    thermalDef: ThermalMassDefinition,
    override val thermalMap: MonopoleMap,
    override val thermalSize: ThermalSize,
) : Cell(ci), SidedThermalMonoMapped<SteamTurbineThermalPortCell>
{
    override fun thermalObjectPredicate(remote: ThermalObject<*>): Boolean {
        if (remote.cell is SteamTurbineCell) {
            return true
        }

        return super.thermalObjectPredicate(remote)
    }

    @SimObject
    val thermalWire = ThermalWireObject(this, thermalDef())
}

class SteamTurbineThermalDelegateBlock(val portLabel: String) :
    MultiblockDelegateUprightHorizontalDirectionCellBlock<SteamTurbineThermalPortCell>()
{
    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun getCellProvider() = Eln2SteamTurbine.STEAM_TURBINE_THERMAL_DELEGATE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) =
        SteamTurbineThermalDelegateBlockEntity(pPos, pState).also { it.portLabel = portLabel }

    override fun spatialNeighborScan(level: Level, results: HashSet<CellAndContainerHandle>, cell: Cell) {
        val blockEntity = level.getBlockEntity(cell.locator.requireLocator(Locators.BLOCK))
            as? SteamTurbineThermalDelegateBlockEntity ?: return

        val representative = getRepresentativeFromDelegateBlockEntity<SteamTurbineBlockEntity>(
            blockEntity, blockEntity.representativePos
        )

        planarCellScan(
            level,
            cell,
            cell.locator.requireLocator(Locators.CONVENTIONAL_FACING).direction,
            results::add
        )

        results.add(CellAndContainerHandle.captureInScope(representative.cell))
    }
}

class SteamTurbineThermalDelegateBlockEntity(pos: BlockPos, state: BlockState) :
    MultiblockDelegateCellBlockEntity<SteamTurbineThermalPortCell>(
        pos, state, Eln2SteamTurbine.STEAM_TURBINE_THERMAL_DELEGATE_BLOCK_ENTITY.get()
    ),
    ComponentDisplay
{
    var portLabel: String = "?"

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.debugInIDE { "Thermal Port [$portLabel] @ $blockPos (rep: $representativePos)" }
    }
}

class SteamTurbineFluidDelegateBlock : MultiblockDelegateBlock() {
    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) =
        SteamTurbineFluidDelegateBlockEntity(pPos, pState)
}

class SteamTurbineFluidDelegateBlockEntity(pos: BlockPos, state: BlockState) :
    MultiblockDelegateBlockEntity(
        pos, state, Eln2SteamTurbine.STEAM_TURBINE_FLUID_DELEGATE_BLOCK_ENTITY.get()
    )
{
    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> {
        if (cap == ForgeCapabilities.FLUID_HANDLER) {
            val representativePos = this.representativePos
                ?: return super.getCapability(cap, side)

            val level = this.level
                ?: return super.getCapability(cap, side)

            if (!level.isLoaded(representativePos)) {
                return LazyOptional.empty()
            }

            val representative = level.getBlockEntity(representativePos) as? SteamTurbineBlockEntity
                ?: return super.getCapability(cap, side)

            return when (blockState.block) {
                Eln2SteamTurbine.STEAM_TURBINE_FLUID_DELEGATE_BLOCK_INPUT.get() -> representative.inputFluidLazy.cast()
                Eln2SteamTurbine.STEAM_TURBINE_FLUID_DELEGATE_BLOCK_COOLING.get() ->
                    representative.coolingFluidLazy.cast()

                else -> representative.outputFluidLazy.cast()
            }
        }

        return super.getCapability(cap, side)
    }
}

private val KINETIC_PORT_FRICTION_DESCRIPTION = FrictionNodeDescription(
    Quantity(0.001, KILOGRAM_METER2),
    NodeFrictionDescription(
        0.0,
        Quantity(0.0, NEWTON_METER),
        Quantity(0.0, NEWTON_METER)
    )
)

class SteamTurbineBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: SteamTurbineBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<SteamTurbineBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)
    private val rotor = createInstance(FlwModels.STEAM_TURBINE_ROTOR)

    init {
        createInstance(FlwModels.STEAM_TURBINE_BODY).toMachineFrame().toModelFrame().setChanged()
        pose()
    }

    private fun TransformedInstance.toModelFrame() = this
        .translate(MODEL_X, 0.0, MODEL_Z)
        .scale(MODEL_SCALE)

    override fun pose() {
        rotor.toMachineFrame()
            .translate(0.0, AXIS_Y, AXIS_Z)
            .rotateX(rotation.update().toFloat())
            .translate(0.0, -AXIS_Y, -AXIS_Z)
            .toModelFrame()
            .setChanged()
    }

    companion object {
        private const val MODEL_X = -1.0
        private const val MODEL_Z = -2.0
        private const val MODEL_SCALE = 2.0f
        private const val AXIS_Y = 1.5
        private const val AXIS_Z = -0.5
    }
}
