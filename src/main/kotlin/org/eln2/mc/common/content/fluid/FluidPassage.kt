package org.eln2.mc.common.content.fluid

import net.minecraft.world.level.material.Fluid
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import org.ageseries.libage.data.OptionalDouble
import org.eln2.mc.OnServerThread
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IFractionalFluidHandler
import org.eln2.mc.common.fluids.foundation.IThermalFluidHandler
import org.eln2.mc.common.fluids.foundation.PhysicalFluidManager
import org.eln2.mc.common.fluids.foundation.ThermalFluidStack
import org.eln2.mc.common.fluids.foundation.fractional
import kotlin.math.max
import kotlin.math.min

/**
 * @param mass The mass in kg.
 * @param volume The volume in mB.
 * */
data class FluidParcel(val mass: Double, val volume: Double)

/**
 * Connects two fluid handlers without storing anything. Fluid only goes from the [inlet] to the [outlet].
 * It works for machines and pipes that push into the [inlet] and for pipes that pull out of the [outlet].
 * @param findSource Gets the handler in front of the [inlet].
 * @param findDestination Gets the handler behind the [outlet].
 * @param findAmbientTemperature Gets the temperature of fluid that comes from a source without a temperature.
 * */
@OnServerThread
class FluidPassage(
    private val findSource: () -> IFluidHandler?,
    private val findDestination: () -> IFluidHandler?,
    private val findAmbientTemperature: () -> Double
) {
    val inlet: IThermalFluidHandler = Inlet()
    val outlet: IThermalFluidHandler = Outlet()

    private var allowance = 0.0
    private var massPerMillibucket = 0.0
    private var passedMass = 0.0
    private var passedVolume = 0.0
    private var isBusy = false

    /**
     * Starts a new tick, in which up to [maxMass] kg can pass.
     * Unused allowance adds up to one mB, so that a slow flow still reaches handlers that only take whole amounts.
     * @return What passed since the last call.
     * */
    fun advance(maxMass: Double): FluidParcel {
        val result = FluidParcel(passedMass, passedVolume)

        passedMass = 0.0
        passedVolume = 0.0

        allowance = if (maxMass <= 0.0 || maxMass.isInfinite()) {
            maxMass
        }
        else {
            val unused = if (allowance.isFinite()) {
                allowance
            }
            else {
                0.0
            }

            min(unused + maxMass, max(maxMass, massPerMillibucket))
        }

        return result
    }

    private fun limit(content: FractionalFluidStack): FractionalFluidStack {
        massPerMillibucket = getMassPerMillibucket(content.fluid)

        return content.copyWithAmount(min(content.amount, allowance / massPerMillibucket))
    }

    private fun count(volume: Double) {
        val mass = volume * massPerMillibucket

        allowance = max(allowance - mass, 0.0)
        passedMass += mass
        passedVolume += volume
    }

    /**
     * Passages can be connected in a circle, which would never end.
     * */
    private inline fun <T> withoutReentry(fallback: T, action: () -> T): T {
        if (isBusy) {
            return fallback
        }

        isBusy = true

        try {
            return action()
        }
        finally {
            isBusy = false
        }
    }

    private fun push(
        resource: FractionalFluidStack,
        temperature: OptionalDouble,
        action: IFluidHandler.FluidAction
    ): Double = withoutReentry(0.0) {
        val destination = findDestination()
            ?: return@withoutReentry 0.0

        val offered = limit(resource)

        if (offered.isEmpty) {
            return@withoutReentry 0.0
        }

        val filled = when (destination) {
            is IThermalFluidHandler -> destination.fillThermal(offered, temperature, action)
            is IFractionalFluidHandler -> destination.fillFractional(offered, action)
            else -> destination.fill(offered.quantized(), action).toDouble()
        }

        if (action.execute()) {
            count(filled)
        }

        filled
    }

    private fun pull(maxDrain: Double, fluid: Fluid?, action: IFluidHandler.FluidAction): ThermalFluidStack? =
        withoutReentry(null) {
            val source = findSource()
                ?: return@withoutReentry null

            val available = if (fluid == null) {
                source.drainAny(maxDrain)
            }
            else {
                source.drainFluid(FractionalFluidStack(fluid, maxDrain), IFluidHandler.FluidAction.SIMULATE)
            }

            if (available == null) {
                return@withoutReentry null
            }

            val request = limit(available.packet)

            if (request.isEmpty) {
                return@withoutReentry null
            }

            val drained = source.drainFluid(request, action)

            if (drained != null && action.execute()) {
                count(drained.packet.amount)
            }

            drained
        }

    private fun IFluidHandler.drainAny(maxDrain: Double): ThermalFluidStack? {
        val action = IFluidHandler.FluidAction.SIMULATE

        return when (this) {
            is IThermalFluidHandler -> this.drainThermal(maxDrain, action)
            is IFractionalFluidHandler -> atAmbientTemperature(this.drainFractional(maxDrain, action))
            else -> atAmbientTemperature(this.drain(maxDrain.toInt(), action).fractional())
        }
    }

    private fun IFluidHandler.drainFluid(
        resource: FractionalFluidStack,
        action: IFluidHandler.FluidAction
    ): ThermalFluidStack? = when (this) {
        is IThermalFluidHandler -> this.drainThermal(resource, action)
        is IFractionalFluidHandler -> atAmbientTemperature(this.drainFractional(resource, action))
        else -> atAmbientTemperature(this.drain(resource.quantized(), action).fractional())
    }

    private fun atAmbientTemperature(content: FractionalFluidStack) = if (content.isEmpty) {
        null
    }
    else {
        ThermalFluidStack(content, findAmbientTemperature())
    }

    /**
     * Stands for the fluid that is on its way, which can't be seen from the outside.
     * */
    private abstract class PassingHandler : IThermalFluidHandler {
        override fun getTanks() = 1

        override fun getFluidInTank(tank: Int): FluidStack = FluidStack.EMPTY

        override fun getFractionalFluidInTank(tank: Int) = FractionalFluidStack.EMPTY

        override fun getTankCapacity(tank: Int) = CAPACITY

        override fun getFractionalTankCapacity(tank: Int) = CAPACITY.toDouble()
    }

    private inner class Inlet : PassingHandler() {
        override fun isFluidValid(tank: Int, stack: FluidStack) = withoutReentry(false) {
            val destination = findDestination()

            destination != null && (0 until destination.tanks).any { destination.isFluidValid(it, stack) }
        }

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction): Int {
            val whole = FractionalFluidStack(
                resource.fluid,
                push(resource.fractional(), OptionalDouble.EMPTY, IFluidHandler.FluidAction.SIMULATE)
            ).quantized()

            if (whole.isEmpty) {
                return 0
            }

            if (action.execute()) {
                push(whole.fractional(), OptionalDouble.EMPTY, action)
            }

            return whole.amount
        }

        override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
            push(resource, OptionalDouble.EMPTY, action)

        override fun fillThermal(
            resource: FractionalFluidStack,
            temperature: OptionalDouble,
            action: IFluidHandler.FluidAction
        ) = push(resource, temperature, action)

        override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY

        override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY

        override fun drainFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
            FractionalFluidStack.EMPTY

        override fun drainFractional(maxDrain: Double, action: IFluidHandler.FluidAction) = FractionalFluidStack.EMPTY

        override fun drainThermal(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) = null

        override fun drainThermal(maxDrain: Double, action: IFluidHandler.FluidAction) = null
    }

    private inner class Outlet : PassingHandler() {
        override fun isFluidValid(tank: Int, stack: FluidStack) = false

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction) = 0

        override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) = 0.0

        override fun fillThermal(
            resource: FractionalFluidStack,
            temperature: OptionalDouble,
            action: IFluidHandler.FluidAction
        ) = 0.0

        override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction) =
            drainWhole(resource.amount, resource.fluid, action)

        override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction) = drainWhole(maxDrain, null, action)

        private fun drainWhole(maxDrain: Int, fluid: Fluid?, action: IFluidHandler.FluidAction): FluidStack {
            val whole = pull(maxDrain.toDouble(), fluid, IFluidHandler.FluidAction.SIMULATE)?.packet?.quantized()

            if (whole == null || whole.isEmpty) {
                return FluidStack.EMPTY
            }

            if (action.execute()) {
                pull(whole.amount.toDouble(), whole.fluid, action)
            }

            return whole
        }

        override fun drainFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
            drainThermal(resource, action)?.packet ?: FractionalFluidStack.EMPTY

        override fun drainFractional(maxDrain: Double, action: IFluidHandler.FluidAction) =
            drainThermal(maxDrain, action)?.packet ?: FractionalFluidStack.EMPTY

        override fun drainThermal(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
            pull(resource.amount, resource.fluid, action)

        override fun drainThermal(maxDrain: Double, action: IFluidHandler.FluidAction) = pull(maxDrain, null, action)
    }

    companion object {
        private const val CAPACITY = 1000

        /**
         * Gets the mass of one mB in kg. A gas takes up more room than the same mass of its liquid.
         * */
        fun getMassPerMillibucket(fluid: Fluid): Double {
            val properties = PhysicalFluidManager.getPropertiesWithFallback(fluid)

            return !properties.density / properties.gasExpansionFactor
        }
    }
}
