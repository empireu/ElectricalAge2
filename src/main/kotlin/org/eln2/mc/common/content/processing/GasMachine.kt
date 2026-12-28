package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.material.Material
import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.network.chat.Component
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.capability.IFluidHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.eln2.mc.MODID
import org.eln2.mc.OnServerThread
import org.eln2.mc.ServerOnly
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.content.ContinuousLoadCell
import org.eln2.mc.common.content.LoadFault
import org.eln2.mc.common.content.PoweredMachine
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.fluid.PlayerFluidHandlerProvider
import org.eln2.mc.common.fluids.foundation.DrainOnlyThermalFluidHandler
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.ThermalFluidTank
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.random.Random

enum class GasMachineStatus(val translationKey: String) {
    NoFeed("no_feed"),
    NotLit("not_lit"),
    OutputFull("output_full"),
    SwitchedOff("switched_off"),
    NoPower("no_power"),
    ReversedPolarity("reversed_polarity"),
    Working("working");

    val component: Component get() = Component.translatable("waila.$MODID.gas_machine_status.$translationKey")

    companion object {
        fun of(fault: LoadFault) = when (fault) {
            LoadFault.SwitchedOff -> SwitchedOff
            LoadFault.NoPower -> NoPower
            LoadFault.ReversedPolarity -> ReversedPolarity
        }
    }
}

//#region Air Machines

/**
 * @param amount The amount that one kilojoule makes, in mB.
 * */
class AirProduct(
    private val fluidSupplier: () -> Fluid,
    val amount: Double,
    val temperature: Quantity<Temperature> = STANDARD_TEMPERATURE
) {
    val fluid: Fluid get() = fluidSupplier()
}

data class AirMachineOptions(
    val load: RemoteControlledLoadOptions,
    val products: List<AirProduct>,
    val tankCapacity: Double
) {
    /**
     * Gets the amount of a product that is made at full power, in mB per second.
     * */
    fun rate(product: AirProduct) = product.amount * !load.ratedPower / JOULES_PER_KILOJOULE

    companion object {
        const val JOULES_PER_KILOJOULE = 1000.0
    }
}

/**
 * Makes gases from air and power. It only stops when all of its tanks are full, what doesn't fit goes back into the air.
 * */
abstract class AirMachineBlockEntity(
    pos: BlockPos,
    state: BlockState,
    type: BlockEntityType<*>,
    val options: AirMachineOptions
) : CellBlockEntity<ContinuousLoadCell>(pos, state, type), MachineBlockEntity, PoweredMachine, ComponentDisplay {
    val tanks = options.products.map { product ->
        ThermalFluidTank(options.tankCapacity, { it.isSame(product.fluid) }, ::setChanged)
    }

    var status = GasMachineStatus.NoPower
        private set

    protected val indicator = WorkIndicator(this)

    private var isPaused = false
    private val outputs = tanks.map { tank -> LazyOptional.of { DrainOnlyThermalFluidHandler(tank) } }

    /**
     * Gets the index of the product that leaves on the given [side], or null if there is none.
     * */
    protected abstract fun findOutput(side: Direction?): Int?

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> {
        if (cap != ForgeCapabilities.FLUID_HANDLER) {
            return super.getCapability(cap, side)
        }

        val output = findOutput(side)
            ?: return LazyOptional.empty()

        return outputs[output].cast()
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        outputs.forEach { it.invalidate() }
    }

    @OnServerThread
    override fun update() {
        tanks.forEach { it.coolDown(cell.environmentData.ambientTemperature, TICK_DURATION) }
        produce(cell.takeEnergy())

        val lowestFill = tanks.minOf { it.amount / it.capacity }

        isPaused = if (isPaused) {
            lowestFill > RESUMING_FILL
        }
        else {
            lowestFill >= 1.0
        }

        cell.isReady = !isPaused

        status = when {
            isPaused -> GasMachineStatus.OutputFull
            else -> cell.fault?.let { GasMachineStatus.of(it) } ?: GasMachineStatus.Working
        }

        indicator.update(status == GasMachineStatus.Working)
    }

    private fun produce(energy: Quantity<Energy>) {
        if (!energy <= 0.0) {
            return
        }

        options.products.forEachIndexed { index, product ->
            tanks[index].fillThermal(
                FractionalFluidStack(product.fluid, product.amount * !energy / AirMachineOptions.JOULES_PER_KILOJOULE),
                OptionalDouble.wrap(!product.temperature),
                IFluidHandler.FluidAction.EXECUTE
            )
        }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)

        pTag.put(TANKS, ListTag().also { list ->
            tanks.forEach { list.add(it.toNbt()) }
        })
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)

        val list = pTag.getList(TANKS, Tag.TAG_COMPOUND.toInt())

        tanks.forEachIndexed { index, tank -> tank.loadNbt(list.getCompound(index)) }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)
        builder.quantityInput(cell.inputPower)

        tanks.filter { !it.isEmpty }.forEach {
            builder.add(it.fluid.fluidType.description.copy().append(": ${it.describeAmount()}"))
        }
    }

    companion object {
        private const val TANKS = "tanks"
        private const val RESUMING_FILL = 0.9
        private const val TICK_DURATION = 1.0 / 20.0
    }
}

//#endregion

//#region Fluid Reactors

/**
 * Lets fluids react with each other, without a cell and without control.
 * */
abstract class FluidReactorBlockEntity(
    pos: BlockPos,
    state: BlockState,
    type: BlockEntityType<*>,
    recipeType: RecipeType<ReactingRecipe>,
    tankCapacity: Double
) : BlockEntity(type, pos, state), MachineBlockEntity, PlayerFluidHandlerProvider, ComponentDisplay {
    protected val process = ReactionProcess(this, recipeType, tankCapacity)
    protected val indicator = WorkIndicator(this)

    val recipe get() = process.recipe
    val tanks get() = process.tanks
    override val playerFluidHandler get() = tanks.playerHandler

    var status = GasMachineStatus.NoFeed
        private set

    private val fluidLazy = LazyOptional.of { tanks.pipeHandler }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.FLUID_HANDLER) {
            fluidLazy.cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fluidLazy.invalidate()
    }

    @ServerOnly
    open fun serverTick() {
        process.updateRecipe()
        status = evaluateStatus()

        if (status == GasMachineStatus.Working) {
            process.react(TICK_DURATION)
        }

        indicator.update(status == GasMachineStatus.Working)
    }

    protected open fun evaluateStatus() = when {
        recipe == null -> GasMachineStatus.NoFeed
        !process.hasSpace -> GasMachineStatus.OutputFull
        else -> GasMachineStatus.Working
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        process.save(pTag)
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        process.load(pTag)
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)
        process.submitDisplay(builder)
    }

    companion object {
        private const val TICK_DURATION = 1.0 / 20.0
    }
}

//#endregion

/**
 * Creates a part that needs its own material, such as glass or a flame. The visual has to delete it.
 * */
fun createEffect(ctx: VisualizationContext, model: PartialModel, material: Material) = ctx.instancerProvider()
    .instancer(InstanceTypes.TRANSFORMED, PartialModelHelper.applyMaterial(model, material))
    .createInstance()

/**
 * Shows the gas in the thyratrons of an inverter, which flickers while they switch.
 * */
fun TransformedInstance.glowLikeTubes(isSwitching: Boolean): TransformedInstance {
    val brightness = if (isSwitching) {
        0.8 + 0.2 * Random.nextDouble()
    }
    else {
        IDLE_TUBE_BRIGHTNESS
    }

    this.color((190 * brightness).toInt(), (120 * brightness).toInt(), (255 * brightness).toInt(), 0xFF)

    return this
}

private const val IDLE_TUBE_BRIGHTNESS = 0.12
