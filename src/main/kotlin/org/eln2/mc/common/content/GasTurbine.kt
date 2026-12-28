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
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateMap
import org.eln2.mc.common.cells.foundation.CellCreateInfo
import org.eln2.mc.common.cells.foundation.Replicator
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.processing.HeatGlow
import org.eln2.mc.common.content.processing.createEffect
import org.eln2.mc.common.fluids.foundation.FluidFuel
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

//#region Options

/**
 * A Brayton cycle, whose air flow grows with the speed and whose pressure rise grows with the square of the speed.
 * @param massFlow The air flow at the rated speed, in kilograms per second.
 * @param pressureRatio The pressure ratio at the rated speed.
 * @param partSpeedLoss The part of both efficiencies that is missing when the rotor stands still.
 * @param maxInletTemperature What the turbine blades survive.
 * @param maxExhaustTemperature What the exhaust survives. It limits the fuel at low speeds.
 * */
data class BraytonCycleOptions(
    val massFlow: Double,
    val pressureRatio: Double,
    val compressorEfficiency: Double,
    val turbineEfficiency: Double,
    val partSpeedLoss: Double,
    val ambientTemperature: Quantity<Temperature>,
    val maxInletTemperature: Quantity<Temperature>,
    val maxExhaustTemperature: Quantity<Temperature>
) {
    /**
     * Evaluates the cycle.
     * @param relativeSpeed The speed as a fraction of the rated speed.
     * @param fuelOpening 1 burns as much fuel as the temperature limits allow, 0 burns nothing.
     * */
    fun evaluate(relativeSpeed: Double, fuelOpening: Double): BraytonCycle {
        val ambient = !ambientTemperature
        val temperatureRatio = (1.0 + (pressureRatio - 1.0) * relativeSpeed * relativeSpeed).pow(ADIABATIC_EXPONENT)
        val quality = 1.0 - partSpeedLoss * (1.0 - min(relativeSpeed, 1.0)).pow(2)
        val compressorOutlet = ambient * (1.0 + (temperatureRatio - 1.0) / (compressorEfficiency * quality))
        val expansion = 1.0 - turbineEfficiency * quality * (1.0 - 1.0 / temperatureRatio)
        val inletLimit = min(!maxInletTemperature, !maxExhaustTemperature / expansion)
        val turbineInlet = compressorOutlet + fuelOpening * max(0.0, inletLimit - compressorOutlet)

        return BraytonCycle(
            heatFlow = massFlow * AIR_HEAT_CAPACITY,
            relativeSpeed = relativeSpeed,
            ambient = ambient,
            compressorOutlet = compressorOutlet,
            turbineInlet = turbineInlet,
            exhaust = turbineInlet * expansion
        )
    }

    companion object {
        private const val ADIABATIC_EXPONENT = 0.2857
        private const val AIR_HEAT_CAPACITY = 1005.0
    }
}

/**
 * The state of the air at every step, as temperatures in Kelvin.
 * @param heatFlow The heat capacity of the air that passes per second at the rated speed, in watts per Kelvin.
 * */
class BraytonCycle(
    private val heatFlow: Double,
    private val relativeSpeed: Double,
    private val ambient: Double,
    val compressorOutlet: Double,
    val turbineInlet: Double,
    val exhaust: Double
) {
    val airHeatFlow get() = heatFlow * relativeSpeed

    val combustorPower get() = airHeatFlow * (turbineInlet - compressorOutlet)

    /**
     * The net power, divided by the relative speed. It is finite when the rotor stands still.
     * */
    val powerPerRelativeSpeed get() = heatFlow * ((turbineInlet - exhaust) - (compressorOutlet - ambient))

    val netPower get() = powerPerRelativeSpeed * relativeSpeed
}

data class GasTurbineOptions(
    override val node: FrictionNodeDescription,
    override val maxShaftTorque: Quantity<Torque>,
    override val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val cycle: BraytonCycleOptions,
    val ignitionAngularVelocity: Quantity<AngularVelocity>,
    val ratedAngularVelocity: Quantity<AngularVelocity>,
    val cutoffAngularVelocity: Quantity<AngularVelocity>,
    val combustionEfficiency: Double,
    val exchangerEffectiveness: Double,
    override val breakdownTemperature: Quantity<Temperature>,
    override val thermalDefinition: ThermalMassDefinition,
    override val leakage: ConnectionParameters,
    override val tankCapacity: Double
) : FuelEngineOptions {
    override val fuelReserve = Quantity<Energy>(
        cycle.evaluate(!cutoffAngularVelocity / !ratedAngularVelocity, 1.0).combustorPower
            / combustionEfficiency * FUEL_RESERVE_DURATION,
        JOULE
    )

    val ratedCycle = cycle.evaluate(1.0, 1.0)

    val ratedPower = Quantity<Power>(ratedCycle.netPower, WATT)

    fun evaluateCycle(speed: Double, fuelOpening: Double) =
        cycle.evaluate(speed / !ratedAngularVelocity, fuelOpening)

    fun torque(cycle: BraytonCycle) = cycle.powerPerRelativeSpeed / !ratedAngularVelocity

    fun governorOpening(speed: Double) = fallingRamp(speed, !ratedAngularVelocity, !cutoffAngularVelocity)

    /**
     * Gets the heat that the [cycle] can give per second to an exchanger at the [temperature].
     * */
    fun exhaustHeat(cycle: BraytonCycle, temperature: Double) = Quantity<Power>(
        exchangerEffectiveness * cycle.airHeatFlow * max(0.0, cycle.exhaust - temperature),
        WATT
    )

    /**
     * Gets the heat that reaches a boiler at the [temperature] per second, through a path with the [conductance].
     * */
    fun heatIntoBoiler(cycle: BraytonCycle, temperature: Double, conductance: Double): Quantity<Power> {
        val exchangerConductance = exchangerEffectiveness * cycle.airHeatFlow
        val total = exchangerConductance * conductance / (exchangerConductance + conductance)

        return Quantity(total * max(0.0, cycle.exhaust - temperature), WATT)
    }

    companion object {
        private const val FUEL_RESERVE_DURATION = 0.2
    }
}

//#endregion

//#region Cell

class GasTurbineCell(
    ci: CellCreateInfo,
    kineticMap: MonopoleMap,
    thermalMap: MonopoleMap,
    throttleMap: MonopoleMap,
    val options: GasTurbineOptions
) : FuelEngineCell(ci, kineticMap, thermalMap, throttleMap, options) {
    private val loadedMilestone = SustainedMilestone(this, Milestone.GasTurbineLoaded, LOADED_MILESTONE_TIME)

    private var fuelOpening = 0.0

    var cycle = options.evaluateCycle(0.0, 0.0)
        private set

    val state: GasTurbineState
        get() = GasTurbineState(fuelOpening, cycle.exhaust)

    @Replicator
    fun replicator(target: GasTurbineBlockEntity) = FuelEngineReplicator(
        this, target, GasTurbineState.STOPPED, ::state, GasTurbineState::approxEq, target::sendTurbineState
    )

    override fun evaluateTorque(speed: Double): Double {
        val throttle = electrical.throttle

        status = when {
            fuelEnergy <= Quantity(0.0) -> FuelEngineStatus.NoFuel
            throttle.approxEq(0.0, THROTTLE_EPSILON) -> FuelEngineStatus.ThrottleClosed
            speed < !options.ignitionAngularVelocity -> FuelEngineStatus.TurningTooSlow
            else -> FuelEngineStatus.Running
        }

        fuelOpening = if (status == FuelEngineStatus.Running) {
            throttle * options.governorOpening(speed)
        }
        else {
            0.0
        }

        cycle = options.evaluateCycle(speed, fuelOpening)

        return options.torque(cycle)
    }

    override fun evaluateFuelHeat(work: Double, dt: Double) =
        cycle.combustorPower / options.combustionEfficiency * dt

    override fun evaluateWasteHeat(fuelHeat: Double, dt: Double) =
        !options.exhaustHeat(cycle, !thermal.thermalBody.temperature) * dt

    override fun serverTick(dt: Double) {
        val shaftPower = engineTorque * kinetic.node.angularVelocity
        loadedMilestone.update(dt, shaftPower > LOADED_MILESTONE_POWER)
    }

    companion object {
        private const val LOADED_MILESTONE_TIME = 30.0
        private const val LOADED_MILESTONE_POWER = 150000.0
    }
}

data class GasTurbineState(val fuelOpening: Double, val exhaustTemperature: Double) {
    val isBurning get() = fuelOpening > 0.0

    fun approxEq(other: GasTurbineState) = isBurning == other.isBurning &&
        fuelOpening.approxEq(other.fuelOpening, OPENING_TOLERANCE) &&
        exhaustTemperature.approxEq(other.exhaustTemperature, TEMPERATURE_TOLERANCE)

    companion object {
        private const val OPENING_TOLERANCE = 0.02
        private const val TEMPERATURE_TOLERANCE = 10.0

        val STOPPED = GasTurbineState(0.0, !STANDARD_TEMPERATURE)

        fun serialize(state: GasTurbineState, buffer: FriendlyByteBuf) {
            buffer.writeFloat(state.fuelOpening.toFloat())
            buffer.writeFloat(state.exhaustTemperature.toFloat())
        }

        fun deserialize(buffer: FriendlyByteBuf) = GasTurbineState(
            buffer.readFloat().toDouble(),
            buffer.readFloat().toDouble()
        )
    }
}

//#endregion

//#region Block

class GasTurbineBlock : FuelEngineBlock<GasTurbineCell>("gas_turbine") {
    override fun getCellProvider() = Eln2Petroleum.GAS_TURBINE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = GasTurbineBlockEntity(pPos, pState)
}

class GasTurbineBlockEntity(pos: BlockPos, state: BlockState) :
    FuelEngineBlockEntity<GasTurbineBlockEntity, GasTurbineCell>(
        pos,
        state,
        Eln2Petroleum.GAS_TURBINE_BLOCK_ENTITY.get(),
        Eln2Petroleum.GAS_TURBINE_OPTIONS.tankCapacity,
        BlockPos(0, 0, -2),
        Eln2Petroleum.GAS_TURBINE_SOUND::get,
        FluidFuel::isTurbineFuel
    )
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Petroleum.GAS_TURBINE_DELEGATE_MAP.value

    @ClientOnly
    var turbineState = GasTurbineState.STOPPED
        private set

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        super.setupPacketsOnClient(handler)

        handler.withHandler<GasTurbineState>(GasTurbineState::deserialize) {
            turbineState = it
        }
    }

    @ServerOnly
    fun sendTurbineState(state: GasTurbineState) {
        sendBulkPacket(GasTurbineState::serialize, state)
    }

    @ServerOnly
    override fun sendState() = sendTurbineState(cell.state)

    @ClientOnly
    private val relativeSpeed: Double
        get() = abs(rotation.angularVelocity) / !Eln2Petroleum.GAS_TURBINE_OPTIONS.ratedAngularVelocity

    @ClientOnly
    override fun emitExhaust(level: Level) {
        // It only smokes until the flame burns well:
        if (!turbineState.isBurning || relativeSpeed > SMOKELESS_SPEED) {
            return
        }

        if (level.random.nextDouble() < SMOKE_PARTICLE_RATE) {
            val position = positionOf(0.0, EXHAUST_HEIGHT, EXHAUST_FORWARD)
            level.addParticle(ParticleTypes.LARGE_SMOKE, position.x, position.y, position.z, 0.0, 0.1, 0.0)
        }
    }

    @ClientOnly
    override fun evaluateSound(): SoundInfo {
        val speed = relativeSpeed

        if (speed < SILENT_SPEED) {
            return SoundInfo.QUIET
        }

        return SoundInfo(
            pitch = (0.4 + 0.6 * speed).coerceIn(0.5, 1.5),
            volume = min(speed, 1.0) * (0.5 + 0.6 * turbineState.fuelOpening)
        )
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        submitEngine(builder)
        builder.translateRow("gas_turbine_exhaust", Quantity<Temperature>(cell.cycle.exhaust, KELVIN).classify())
        builder.quantity(cell.thermal.thermalBody.temperature)
    }

    companion object {
        private const val EXHAUST_FORWARD = 1.3
        private const val EXHAUST_HEIGHT = 2.0
        private const val SMOKELESS_SPEED = 0.6
        private const val SMOKE_PARTICLE_RATE = 0.6
        private const val SILENT_SPEED = 0.02
    }
}

//#endregion

//#region Visual

class GasTurbineBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: GasTurbineBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<GasTurbineBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)

    private val shaft = createInstance(FlwModels.GAS_TURBINE_SHAFT)
    private val rotor = createInstance(FlwModels.GAS_TURBINE_ROTOR)
    private val flame = createEffect(ctx, FlwModels.GAS_TURBINE_FLAME, FlwMaterials.GLOWING)
    private val exhaust = createEffect(ctx, FlwModels.GAS_TURBINE_EXHAUST_GLOW, FlwMaterials.GLOWING)

    init {
        createInstance(FlwModels.GAS_TURBINE_BODY).toMachineFrame().toModelFrame().setChanged()
        pose()
    }

    private fun TransformedInstance.toModelFrame() = this.translate(0.0, 0.0, MODEL_OFFSET)

    override fun pose() {
        val angle = rotation.update()
        val state = blockEntity.turbineState

        shaft.toMachineFrame().turnWithShaft(Direction.SOUTH, angle).toModelFrame().setChanged()

        rotor.toMachineFrame()
            .translate(0.0, ROTOR_HEIGHT, 0.0)
            .turnWithShaft(Direction.SOUTH, -angle * ROTOR_RATIO)
            .toModelFrame()
            .setChanged()

        if (state.isBurning) {
            val brightness = (0.55 + 0.35 * state.fuelOpening) * (0.92 + 0.08 * Random.nextDouble())

            flame.toMachineFrame().toModelFrame()
            flame.color(
                (150 * brightness).toInt(), (190 * brightness).toInt(), (255 * brightness).toInt(), 0xFF
            ).setChanged()
        }
        else {
            flame.setZeroTransform().setChanged()
        }

        if (state.isBurning && state.exhaustTemperature > GLOWING_TEMPERATURE) {
            val glow = HeatGlow.evaluate(state.exhaustTemperature)

            exhaust.toMachineFrame().toModelFrame()
            exhaust.color(glow.x.toInt(), glow.y.toInt(), glow.z.toInt(), 0xFF).setChanged()
        }
        else {
            exhaust.setZeroTransform().setChanged()
        }
    }

    override fun _delete() {
        super._delete()
        flame.delete()
        exhaust.delete()
    }

    companion object {
        private const val MODEL_OFFSET = -1.0
        private const val ROTOR_HEIGHT = 10.0 / 16.0
        private const val ROTOR_RATIO = 1.7
        private const val GLOWING_TEMPERATURE = 750.0
    }
}

//#endregion
