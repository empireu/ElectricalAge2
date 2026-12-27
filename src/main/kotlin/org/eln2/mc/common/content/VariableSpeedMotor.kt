@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.context.UseOnContext
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.map
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.common.UnitPreferences
import org.eln2.mc.common.blocks.foundation.MultipartVisualizationContext
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.parts.foundation.PartCreateInfo
import org.eln2.mc.extensions.getQuantity
import org.eln2.mc.extensions.putQuantity
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3dMask
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sign

data class VariableSpeedMotorOptions(
    val load: RemoteControlledLoadOptions,
    val node: FrictionNodeDescription,
    val maxTorque: Quantity<Torque>,
    val slip: Quantity<AngularVelocity>,
    val driveEfficiency: Double,
    val windingLoss: Quantity<Power>,
    val linkCapacity: Quantity<Energy>,
    val defaultAngularVelocity: Quantity<AngularVelocity>,
    val maxAngularVelocity: Quantity<AngularVelocity>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val deratingTemperature: Quantity<Temperature>,
    val shutdownTemperature: Quantity<Temperature>,
    val breakdownTemperature: Quantity<Temperature>,
    val thermalDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters
) {
    fun thermalLimit(temperature: Quantity<Temperature>) = map(
        !temperature,
        !deratingTemperature,
        !shutdownTemperature,
        1.0,
        0.0
    ).coerceIn(0.0, 1.0)

    fun electricalPower(torque: Double, angularVelocity: Double): Double {
        val relativeTorque = torque / !maxTorque

        return max(torque * angularVelocity, 0.0) / driveEfficiency + !windingLoss * relativeTorque * relativeTorque
    }
}

class VariableSpeedMotorCell(
    ci: CellCreateInfo,
    override val kineticMap: MonopoleMap,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    val options: VariableSpeedMotorOptions
) : RemoteControlledLoadCell(ci, electricalMap, signalMap, options.load), SidedKineticMonoMapped<VariableSpeedMotorCell> {
    enum class Status(val translationKey: String) {
        Running("running"),
        Overloaded("overloaded"),
        Hot("hot"),
        Stopped("stopped");
    }

    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    @SimObject
    val kinetic = ShaftEndObject(this, options.node)

    @SimObject
    val thermal = ThermalWireObject(this, options.thermalDefinition(), options.leakage)

    @Behavior
    val thermalBreakdown = ThermalBreakdownBehavior.create(options.breakdownTemperature, this) {
        thermal.thermalBody.temperature
    }

    @Behavior
    val kineticBreakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    var setpoint = options.defaultAngularVelocity
        private set

    var linkEnergy = Quantity<Energy>(0.0)
        private set

    var usedPower = Quantity<Power>(0.0)
        private set

    var torque = Quantity<Torque>(0.0)
        private set

    val targetAngularVelocity get() = Quantity(!setpoint * powerCommand, RADIAN_PER_SECOND)

    val status: Status
        get() = when {
            abs(!targetAngularVelocity) < STOPPED_ANGULAR_VELOCITY -> Status.Stopped
            options.thermalLimit(thermal.thermalBody.temperature) < 1.0 -> Status.Hot
            abs(!targetAngularVelocity - kinetic.node.angularVelocity) > 2.0 * !options.slip -> Status.Overloaded
            else -> Status.Running
        }

    override val demandedPower: Double
        get() = if (powerCommand < MIN_COMMAND) {
            0.0
        }
        else {
            (!usedPower + (!options.linkCapacity - !linkEnergy) / LINK_TIME).coerceIn(0.0, !loadOptions.ratedPower)
        }

    @Replicator
    fun kineticReplicator(target: InternalKineticStateConsumer) = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(kinetic.node),
        target,
        this,
        kinetic.node::simulation
    )

    @Replicator
    fun powerReplicator(target: PowerLoadConsumer) = PowerLoadReplicator(target) { !usedPower }

    override fun thermalObjectPredicate(remote: ThermalObject<*>) = false

    fun changeSetpoint(value: Quantity<AngularVelocity>) {
        setpoint = Quantity((!value).coerceIn(-!options.maxAngularVelocity, !options.maxAngularVelocity))
        setChanged()
    }

    override fun consume(energy: Double, dt: Double) {
        val storedEnergy = !linkEnergy + energy
        val direction = sign(!setpoint)
        val angularVelocity = kinetic.node.angularVelocity * direction
        val torque = evaluateTorque(angularVelocity, storedEnergy / LINK_TIME)
        val power = options.electricalPower(torque, angularVelocity)

        linkEnergy = Quantity((storedEnergy - power * dt).coerceIn(0.0, !options.linkCapacity))
        usedPower = Quantity(power)
        this.torque = Quantity(torque * direction)
        kinetic.node.externalTorque = torque * direction

        val heat = (power - torque * angularVelocity) * dt

        thermal.thermalBody.energy += Quantity(heat + kinetic.node.deltaHeatFromFriction, JOULE)

        if (!kinetic.node.angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }

    private fun evaluateTorque(angularVelocity: Double, availablePower: Double): Double {
        val lag = abs(!targetAngularVelocity) - angularVelocity
        val limit = !options.maxTorque * options.thermalLimit(thermal.thermalBody.temperature)
        val torque = (!options.maxTorque * lag / !options.slip).coerceIn(0.0, limit)
        val power = options.electricalPower(torque, angularVelocity)

        return if (power > availablePower) {
            torque * availablePower / power
        }
        else {
            torque
        }
    }

    override fun saveCellData() = CompoundTag().also {
        it.putQuantity(SETPOINT, setpoint)
        it.putQuantity(LINK_ENERGY, linkEnergy)
    }

    override fun loadCellData(tag: CompoundTag) {
        setpoint = tag.getQuantity(SETPOINT)
        linkEnergy = tag.getQuantity(LINK_ENERGY)
    }

    companion object {
        private const val SETPOINT = "setpoint"
        private const val LINK_ENERGY = "linkEnergy"
        private const val LINK_TIME = 0.2
        private const val MIN_COMMAND = 0.01
        private const val STOPPED_ANGULAR_VELOCITY = 0.1
    }
}

class VariableSpeedMotorPart(
    ci: PartCreateInfo,
    provider: RegistryObject<CellProvider<VariableSpeedMotorCell>>,
    pipelikeMask: Base6Direction3dMask
) : HummingRotorPart<VariableSpeedMotorCell>(
    ci,
    provider.get(),
    pipelikeMask,
    Eln2Kinetic.VARIABLE_SPEED_MOTOR_OPTIONS.load.ratedPower
), ScrewdriverScrollable, ScrewdriverInteractable {
    override val rotorState: RotatingKineticState
        get() = RotatingKineticState.accessor(cell.kinetic.node).get()

    override val electricalLoad get() = cell.usedPower

    override fun createVisual(ctx: MultipartVisualizationContext) =
        RotorPartVisual(ctx, this, FlwModels.VARIABLE_SPEED_MOTOR_BODY, FlwModels.VARIABLE_SPEED_MOTOR_ROTOR)

    @ServerOnly
    override fun scrollScrewdriver(player: ServerPlayer, delta: Double): Boolean {
        val previous = cell.setpoint
        val steps = round(!previous / !SETPOINT_STEP) + delta

        cell.changeSetpoint(Quantity(steps * !SETPOINT_STEP))

        return cell.setpoint != previous
    }

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        val player = context.player
            ?: return

        if (configValue.isPresent) {
            cell.changeSetpoint(UnitPreferences.interpret(player, configValue.unwrap()))
        }

        player.sendSystemMessage(
            Component.translatable("waila.$MODID.motor_setpoint")
                .append(": ")
                .append(UnitPreferences.classify(player, cell.setpoint))
        )
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        val fault = cell.fault

        builder.add(
            if (fault == null) {
                Component.translatable("waila.$MODID.motor_status.${cell.status.translationKey}")
            }
            else {
                Component.translatable("waila.$MODID.load_fault.${fault.translationKey}")
            }
        )

        builder.translateQuantityRow("motor_setpoint", cell.setpoint)
        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        builder.quantity(cell.torque)
        builder.quantityInput(cell.inputPower)
        builder.quantity(cell.thermal.thermalBody.temperature)
    }

    companion object {
        private val SETPOINT_STEP = Quantity(0.5, REVOLUTION_PER_SECOND)
    }
}
