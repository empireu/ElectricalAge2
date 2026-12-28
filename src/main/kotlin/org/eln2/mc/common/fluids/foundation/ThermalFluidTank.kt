package org.eln2.mc.common.fluids.foundation

import net.minecraft.nbt.CompoundTag
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.eln2.mc.extensions.getQuantity
import org.eln2.mc.extensions.putQuantity

open class ThermalFluidTank(
    capacity: Double,
    isAccepted: (Fluid) -> Boolean,
    onChanged: () -> Unit
) : SingleFractionalFluidTank(capacity, isAccepted, onChanged), IThermalFluidHandler {
    var temperature = STANDARD_TEMPERATURE
        private set

    protected fun mix(previousAmount: Double, addedAmount: Double, addedTemperature: Quantity<Temperature>) {
        if (addedAmount <= 0.0) {
            return
        }

        val sum = previousAmount * !temperature + addedAmount * !addedTemperature

        temperature = Quantity(sum / (previousAmount + addedAmount), KELVIN)
    }

    fun coolDown(ambientTemperature: Quantity<Temperature>, dt: Double) {
        val excess = !temperature - !ambientTemperature

        temperature = Quantity(!temperature - excess * (dt / COOLING_TIME).coerceAtMost(1.0), KELVIN)
    }

    override fun describeAmount() = if (!temperature - !STANDARD_TEMPERATURE > SHOWN_EXCESS) {
        "${super.describeAmount()}, ${temperature.classify()}"
    }
    else {
        super.describeAmount()
    }

    override fun toNbt() = super.toNbt().also {
        saveTemperature(it)
    }

    override fun loadNbt(tag: CompoundTag) {
        super.loadNbt(tag)
        loadTemperature(tag)
    }

    protected fun saveTemperature(tag: CompoundTag) = tag.putQuantity(TEMPERATURE, temperature)

    protected fun loadTemperature(tag: CompoundTag) {
        temperature = if (tag.contains(TEMPERATURE)) {
            tag.getQuantity(TEMPERATURE)
        }
        else {
            STANDARD_TEMPERATURE
        }
    }

    override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction): Int {
        val previousAmount = amount
        val filled = super.fill(resource, action)

        if (action.execute()) {
            mix(previousAmount, filled.toDouble(), STANDARD_TEMPERATURE)
        }

        return filled
    }

    override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
        fillThermal(resource, OptionalDouble.EMPTY, action)

    override fun fillThermal(
        resource: FractionalFluidStack,
        temperature: OptionalDouble,
        action: IFluidHandler.FluidAction
    ): Double {
        val previousAmount = amount
        val filled = super.fillFractional(resource, action)

        if (action.execute()) {
            val addedTemperature = if (temperature.isPresent) {
                Quantity(temperature.unwrap(), KELVIN)
            }
            else {
                STANDARD_TEMPERATURE
            }

            mix(previousAmount, filled, addedTemperature)
        }

        return filled
    }

    private fun attachTemperature(stack: FractionalFluidStack) = if (stack.isEmpty) {
        null
    }
    else {
        ThermalFluidStack(stack, !temperature)
    }

    override fun drainThermal(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
        attachTemperature(drainFractional(resource, action))

    override fun drainThermal(maxDrain: Double, action: IFluidHandler.FluidAction) =
        attachTemperature(drainFractional(maxDrain, action))

    companion object {
        private const val TEMPERATURE = "temperature"
        private const val COOLING_TIME = 300.0
        private const val SHOWN_EXCESS = 40.0
    }
}

class DrainOnlyThermalFluidHandler(private val tank: ThermalFluidTank) : IThermalFluidHandler by tank {
    override fun isFluidValid(tank: Int, stack: FluidStack) = false

    override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction) = 0

    override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) = 0.0

    override fun fillThermal(
        resource: FractionalFluidStack,
        temperature: OptionalDouble,
        action: IFluidHandler.FluidAction
    ) = 0.0
}
