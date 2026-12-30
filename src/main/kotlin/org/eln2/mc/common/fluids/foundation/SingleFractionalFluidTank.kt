package org.eln2.mc.common.fluids.foundation

import net.minecraft.nbt.CompoundTag
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler

open class SingleFractionalFluidTank(
    capacity: Double,
    private val isAccepted: (Fluid) -> Boolean,
    private val onChanged: () -> Unit
) : MultipleFractionalFluidTank(capacity, false) {
    var content: FractionalFluidStack
        get() = fluids.firstOrNull() ?: FractionalFluidStack.EMPTY
        set(value) {
            fluids.clear()

            if (!value.isEmpty) {
                fluids.add(value.copy())
            }

            incrementVersion()
        }

    val fluid: Fluid get() = content.fluid

    val isEmpty: Boolean get() = content.isEmpty

    fun accepts(fluid: Fluid) = isAccepted(fluid)

    private fun hasRoomFor(fluid: Fluid) = accepts(fluid) && (isEmpty || this.fluid == fluid)

    fun spaceFor(fluid: Fluid) = if (isEmpty || this.fluid == fluid) {
        remainingCapacity
    }
    else {
        0.0
    }

    open fun describeAmount() = "%.0f / %.0f mB".format(amount, capacity)

    open fun toNbt() = content.toNbt()

    open fun loadNbt(tag: CompoundTag) {
        content = FractionalFluidStack.fromNbt(tag)
    }

    override fun incrementVersion() {
        super.incrementVersion()
        onChanged()
    }

    override fun getTanks() = 1

    override fun isFluidValid(tank: Int, stack: FluidStack) = accepts(stack.fluid)

    override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction) = if (hasRoomFor(resource.fluid)) {
        super.fill(resource, action)
    }
    else {
        0
    }

    override fun fillFractional(
        resource: FractionalFluidStack,
        action: IFluidHandler.FluidAction
    ) = if (hasRoomFor(resource.fluid)) {
        super.fillFractional(resource, action)
    }
    else {
        0.0
    }
}

class FillOnlyFluidHandler(private vararg val inputs: SingleFractionalFluidTank) : IFractionalFluidHandler {
    private fun findInput(fluid: Fluid) = inputs.firstOrNull { it.accepts(fluid) }

    override fun getTanks() = inputs.size

    override fun getFractionalFluidInTank(tank: Int) = inputs[tank].content

    override fun getFractionalTankCapacity(tank: Int) = inputs[tank].capacity

    override fun getFluidInTank(tank: Int): FluidStack = inputs[tank].content.quantized()

    override fun getTankCapacity(tank: Int) = inputs[tank].getTankCapacity(0)

    override fun isFluidValid(tank: Int, stack: FluidStack) = inputs[tank].accepts(stack.fluid)

    override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction) =
        findInput(resource.fluid)?.fill(resource, action) ?: 0

    override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
        findInput(resource.fluid)?.fillFractional(resource, action) ?: 0.0

    override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY

    override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY

    override fun drainFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
        FractionalFluidStack.EMPTY

    override fun drainFractional(maxDrain: Double, action: IFluidHandler.FluidAction) = FractionalFluidStack.EMPTY
}

class DrainOnlyFluidHandler(private vararg val outputs: SingleFractionalFluidTank) : IFractionalFluidHandler {
    private fun findOutput(fluid: Fluid) = outputs.firstOrNull { !it.isEmpty && it.fluid == fluid }

    override fun getTanks() = outputs.size

    override fun getFractionalFluidInTank(tank: Int) = outputs[tank].content

    override fun getFractionalTankCapacity(tank: Int) = outputs[tank].capacity

    override fun getFluidInTank(tank: Int): FluidStack = outputs[tank].content.quantized()

    override fun getTankCapacity(tank: Int) = outputs[tank].getTankCapacity(0)

    override fun isFluidValid(tank: Int, stack: FluidStack) = false

    override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction) = 0

    override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) = 0.0

    override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack =
        findOutput(resource.fluid)?.drain(resource, action) ?: FluidStack.EMPTY

    override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack {
        val output = outputs.firstOrNull { !it.isEmpty }
            ?: return FluidStack.EMPTY

        return output.drain(maxDrain, action)
    }

    override fun drainFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction): FractionalFluidStack =
        findOutput(resource.fluid)?.drainFractional(resource, action) ?: FractionalFluidStack.EMPTY

    override fun drainFractional(maxDrain: Double, action: IFluidHandler.FluidAction): FractionalFluidStack {
        val output = outputs.firstOrNull { !it.isEmpty }
            ?: return FractionalFluidStack.EMPTY

        return output.drainFractional(maxDrain, action)
    }
}
