@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.lerp
import org.ageseries.libage.mathematics.smoothstep
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.fluids.foundation.FluidFuel
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

//#region Options

data class DieselEngineOptions(
    override val node: FrictionNodeDescription,
    override val maxShaftTorque: Quantity<Torque>,
    override val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val peakTorque: Quantity<Torque>,
    val peakTorqueAngularVelocity: Quantity<AngularVelocity>,
    val torqueFalloff: Double,
    val ignitionAngularVelocity: Quantity<AngularVelocity>,
    val ignitionQuality: Double,
    val idleAngularVelocity: Quantity<AngularVelocity>,
    val governedAngularVelocity: Quantity<AngularVelocity>,
    val cutoffAngularVelocity: Quantity<AngularVelocity>,
    val combustionEfficiency: Double,
    val coolantHeatFraction: Double,
    val regulatorOpenTemperature: Quantity<Temperature>,
    val regulatorClosedTemperature: Quantity<Temperature>,
    override val breakdownTemperature: Quantity<Temperature>,
    override val thermalDefinition: ThermalMassDefinition,
    override val leakage: ConnectionParameters,
    override val tankCapacity: Double
) : FuelEngineOptions {
    override val fuelReserve = Quantity<Energy>(
        !peakTorque * !cutoffAngularVelocity / combustionEfficiency * FUEL_RESERVE_DURATION,
        JOULE
    )

    fun combustionQuality(speed: Double): Double {
        val progress = (speed - !ignitionAngularVelocity) / (!idleAngularVelocity - !ignitionAngularVelocity)

        return lerp(ignitionQuality, 1.0, smoothstep(progress.coerceIn(0.0, 1.0)))
    }

    fun fullTorque(speed: Double): Double {
        if (speed < !ignitionAngularVelocity) {
            return 0.0
        }

        val deviation = (speed - !peakTorqueAngularVelocity) / !governedAngularVelocity
        val shape = max(0.0, 1.0 - torqueFalloff * deviation * deviation)

        return !peakTorque * shape * combustionQuality(speed)
    }

    fun coolantPower(speed: Double): Quantity<Power> {
        val friction = !node.frictionDescription.coulombFriction + node.frictionDescription.damping * speed
        val combustionPower = fullTorque(speed) * speed / combustionEfficiency

        return Quantity(combustionPower * coolantHeatFraction + friction * speed, WATT)
    }

    fun governorOpening(speed: Double) = fallingRamp(speed, !governedAngularVelocity, !cutoffAngularVelocity)

    fun regulatorOpening(temperature: Double) =
        fallingRamp(temperature, !regulatorOpenTemperature, !regulatorClosedTemperature)

    companion object {
        private const val FUEL_RESERVE_DURATION = 0.2
    }
}

//#endregion

//#region Cell

class DieselEngineCell(
    ci: CellCreateInfo,
    kineticMap: MonopoleMap,
    thermalMap: MonopoleMap,
    throttleMap: MonopoleMap,
    val options: DieselEngineOptions
) : FuelEngineCell(ci, kineticMap, thermalMap, throttleMap, options) {
    private val runningMilestone = SustainedMilestone(this, Milestone.DieselEngineRunning, RUNNING_MILESTONE_TIME)
    private val loadedMilestone = SustainedMilestone(this, Milestone.DieselEngineLoaded, LOADED_MILESTONE_TIME)

    val combustionState: DieselCombustionState
        get() {
            val speed = abs(kinetic.node.angularVelocity)

            if (engineTorque.approxEq(0.0)) {
                return DieselCombustionState.STOPPED
            }

            val load = (abs(engineTorque) / !options.peakTorque).coerceIn(0.0, 1.0)
            val soot = load * (1.0 - options.combustionQuality(speed))

            return DieselCombustionState(load, soot)
        }

    @Replicator
    fun replicator(target: DieselEngineBlockEntity) = FuelEngineReplicator(
        this,
        target,
        DieselCombustionState.STOPPED,
        ::combustionState,
        DieselCombustionState::approxEq,
        target::sendCombustion
    )

    private fun evaluateFuelRack(speed: Double): Double {
        val throttle = electrical.throttle
        val regulator = options.regulatorOpening(!thermal.thermalBody.temperature)

        status = when {
            fuelEnergy <= Quantity(0.0) -> FuelEngineStatus.NoFuel
            throttle.approxEq(0.0, THROTTLE_EPSILON) -> FuelEngineStatus.ThrottleClosed
            regulator.approxEq(0.0) -> FuelEngineStatus.Overheated
            speed < !options.ignitionAngularVelocity -> FuelEngineStatus.TurningTooSlow
            else -> FuelEngineStatus.Running
        }

        return if (status == FuelEngineStatus.Running) {
            throttle * regulator * options.governorOpening(speed)
        }
        else {
            0.0
        }
    }

    override fun evaluateTorque(speed: Double) = evaluateFuelRack(speed) * options.fullTorque(speed)

    override fun evaluateFuelHeat(work: Double, dt: Double) = max(0.0, work) / options.combustionEfficiency

    override fun evaluateWasteHeat(fuelHeat: Double, dt: Double) = fuelHeat * options.coolantHeatFraction

    override fun serverTick(dt: Double) {
        runningMilestone.update(dt, status == FuelEngineStatus.Running)
        loadedMilestone.update(dt, !fuelPower * options.combustionEfficiency > LOADED_MILESTONE_POWER)
    }

    companion object {
        private const val RUNNING_MILESTONE_TIME = 5.0
        private const val LOADED_MILESTONE_TIME = 30.0
        private const val LOADED_MILESTONE_POWER = 20000.0
    }
}

data class DieselCombustionState(val load: Double, val soot: Double) {
    val isFiring get() = load > 0.0

    fun approxEq(other: DieselCombustionState) = isFiring == other.isFiring &&
        load.approxEq(other.load, TOLERANCE) &&
        soot.approxEq(other.soot, TOLERANCE)

    companion object {
        private const val TOLERANCE = 0.02

        val STOPPED = DieselCombustionState(0.0, 0.0)

        fun serialize(state: DieselCombustionState, buffer: FriendlyByteBuf) {
            buffer.writeFloat(state.load.toFloat())
            buffer.writeFloat(state.soot.toFloat())
        }

        fun deserialize(buffer: FriendlyByteBuf) = DieselCombustionState(
            buffer.readFloat().toDouble(),
            buffer.readFloat().toDouble()
        )
    }
}

//#endregion

//#region Block

class DieselEngineBlock : FuelEngineBlock<DieselEngineCell>("diesel_engine") {
    override fun getCellProvider() = Eln2Petroleum.DIESEL_ENGINE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = DieselEngineBlockEntity(pPos, pState)
}

class DieselEngineBlockEntity(pos: BlockPos, state: BlockState) :
    FuelEngineBlockEntity<DieselEngineBlockEntity, DieselEngineCell>(
        pos,
        state,
        Eln2Petroleum.DIESEL_ENGINE_BLOCK_ENTITY.get(),
        Eln2Petroleum.DIESEL_ENGINE_OPTIONS.tankCapacity,
        BlockPos(0, 0, -2),
        Eln2Petroleum.DIESEL_ENGINE_SOUND::get,
        FluidFuel::isCompressionIgnited
    )
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Petroleum.DIESEL_ENGINE_DELEGATE_MAP.value

    @ClientOnly
    var combustion = DieselCombustionState.STOPPED
        private set

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        super.setupPacketsOnClient(handler)

        handler.withHandler<DieselCombustionState>(DieselCombustionState::deserialize) {
            combustion = it
        }
    }

    @ServerOnly
    fun sendCombustion(state: DieselCombustionState) {
        sendBulkPacket(DieselCombustionState::serialize, state)
    }

    @ServerOnly
    override fun sendState() = sendCombustion(cell.combustionState)

    @ClientOnly
    override fun emitExhaust(level: Level) {
        if (!combustion.isFiring) {
            return
        }

        val random = level.random
        val position = positionOf(EXHAUST_RIGHT, EXHAUST_HEIGHT, EXHAUST_FORWARD)

        if (random.nextDouble() < 0.15 + 0.5 * combustion.load) {
            level.addParticle(ParticleTypes.SMOKE, position.x, position.y, position.z, 0.0, 0.06, 0.0)
        }

        if (random.nextDouble() < SOOT_PARTICLE_RATE * combustion.soot) {
            level.addParticle(ParticleTypes.LARGE_SMOKE, position.x, position.y, position.z, 0.0, 0.08, 0.0)
        }
    }

    @ClientOnly
    override fun evaluateSound() = if (combustion.isFiring) {
        SoundInfo(
            pitch = (abs(rotation.angularVelocity) / SOUND_ANGULAR_VELOCITY).coerceIn(0.5, 1.5),
            volume = 0.6 + 0.6 * combustion.load
        )
    }
    else {
        SoundInfo.QUIET
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        submitEngine(builder)
        builder.quantity(cell.thermal.thermalBody.temperature)
    }

    companion object {
        private const val EXHAUST_RIGHT = -0.306
        private const val EXHAUST_FORWARD = 1.719
        private const val EXHAUST_HEIGHT = 1.95
        private const val SOOT_PARTICLE_RATE = 3.0
        private const val SOUND_ANGULAR_VELOCITY = 104.72
    }
}

//#endregion

//#region Visual

class DieselEngineBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: DieselEngineBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<DieselEngineBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)

    private val frame = createInstance(FlwModels.DIESEL_ENGINE_FRAME)
    private val engine = createInstance(FlwModels.DIESEL_ENGINE_ENGINE)
    private val flywheel = createInstance(FlwModels.DIESEL_ENGINE_FLYWHEEL)
    private val flap = createInstance(FlwModels.DIESEL_ENGINE_FLAP)

    init {
        frame.toMachineFrame().toModelFrame().setChanged()
        pose()
    }

    private fun TransformedInstance.toModelFrame() = this.translate(0.0, 0.0, MODEL_OFFSET)

    override fun pose() {
        val angle = rotation.update()
        val combustion = blockEntity.combustion

        val shake = if (combustion.isFiring) {
            SHAKE_AMPLITUDE * (0.4 + 0.6 * combustion.load)
        }
        else {
            0.0
        }

        engine.toMachineFrame()
            .translate(shake * sin(angle * 1.5), 0.5 * shake * sin(angle * 3.0), 0.0)
            .toModelFrame()
            .setChanged()

        flywheel.toMachineFrame()
            .turnWithShaft(Direction.SOUTH, angle)
            .toModelFrame()
            .setChanged()

        val flapAngle = if (combustion.isFiring) {
            FLAP_OPEN_ANGLE * (0.35 + 0.55 * combustion.load + 0.1 * sin(angle * 1.5))
        }
        else {
            0.0
        }

        flap.toMachineFrame()
            .translate(0.0, FLAP_HINGE_Y, FLAP_HINGE_Z)
            .rotateX(flapAngle.toFloat())
            .translate(0.0, -FLAP_HINGE_Y, -FLAP_HINGE_Z)
            .toModelFrame()
            .setChanged()
    }

    companion object {
        private const val MODEL_OFFSET = -1.0
        private const val SHAKE_AMPLITUDE = 0.006
        private const val FLAP_OPEN_ANGLE = 0.4 * PI
        private const val FLAP_HINGE_Y = 30.1 / 16.0
        private const val FLAP_HINGE_Z = (-3.5 + 1.5) / 16.0 - 1.0
    }
}

//#endregion
