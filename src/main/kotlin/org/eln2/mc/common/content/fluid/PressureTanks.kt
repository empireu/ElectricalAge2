package org.eln2.mc.common.content.fluid

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.LevelReader
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.sim.Material
import org.eln2.mc.MODID
import org.eln2.mc.ServerOnly
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateMap
import org.eln2.mc.common.blocks.foundation.resolveRepresentative
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IThermalFluidHandler
import org.eln2.mc.integration.ComponentDisplayList
import org.joml.Quaternionf
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

data class PressureTankOptions(
    val volume: Double,
    val maxPressure: Double,
    val maxHydrogenPressure: Double,
    val hullMass: Quantity<Mass>,
    val leakage: Quantity<ThermalConductance>,
    val maxTemperature: Quantity<Temperature>,
    val material: Material
) {
    val hull = StorageTankOptions(volume * maxPressure, maxTemperature, material, hullMass, leakage)

    fun maxPressureOf(fluid: Fluid) = if (fluid == Eln2ForgeFluids.HYDROGEN.source.get()) {
        maxHydrogenPressure
    }
    else {
        maxPressure
    }
}

class DrainOnlyStorageHandler(content: StorageTankContent) : IThermalFluidHandler by content {
    override fun isFluidValid(tank: Int, stack: FluidStack) = false

    override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction) = 0

    override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) = 0.0

    override fun fillThermal(
        resource: FractionalFluidStack,
        temperature: OptionalDouble,
        action: IFluidHandler.FluidAction
    ) = 0.0
}

class PressureTankBlock(
    val options: PressureTankOptions,
    private val delegateMapSupplier: () -> Lazy<MultiblockDelegateMap>
) : StorageTankBlock() {
    val delegateMap get() = delegateMapSupplier().value

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = PressureTankBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        fun line(key: String, vararg arguments: Any) = pTooltip.add(
            Component.translatable("tooltip.$MODID.pressure_tank.$key", *arguments).withStyle(ChatFormatting.GRAY)
        )

        line("purpose", (options.hull.capacity / MILLIBUCKETS_PER_BUCKET).toInt(), options.maxPressure.toInt())

        if (options.maxHydrogenPressure < options.maxPressure) {
            line("hydrogen", options.maxHydrogenPressure.toInt())
        }

        line("compressor")
    }

    companion object {
        private const val MILLIBUCKETS_PER_BUCKET = 1000.0
    }
}

class PressureTankBlockEntity(pos: BlockPos, state: BlockState) : StorageTankBlockEntity<PressureTankBlockEntity>(
    BlockRegistry.getBlockEntityType(state.block).get(),
    pos,
    state,
    (state.block as PressureTankBlock).options.hull,
    ::isStorable
) {
    val options get() = (blockState.block as PressureTankBlock).options

    override val delegateMap: MultiblockDelegateMap
        get() = (blockState.block as PressureTankBlock).delegateMap

    override val pipeHandler by lazy { DrainOnlyStorageHandler(content) }

    val pressure get() = content.parent.amount / options.volume

    fun holdsOther(fluid: Fluid) = !content.parent.isEmpty && content.parent.fluid != fluid

    fun roomFor(fluid: Fluid) = if (!content.parent.accepts(fluid) || holdsOther(fluid)) {
        0.0
    }
    else {
        max(0.0, options.maxPressureOf(fluid) * options.volume - content.parent.amount)
    }

    @ServerOnly
    fun compress(fluid: Fluid, amount: Double, temperature: Quantity<Temperature>) = content.fillThermal(
        FractionalFluidStack(fluid, min(amount, roomFor(fluid))),
        OptionalDouble.wrap(!temperature),
        IFluidHandler.FluidAction.EXECUTE
    )

    override fun submitDisplay(builder: ComponentDisplayList) {
        super.submitDisplay(builder)

        if (content.parent.isEmpty) {
            return
        }

        builder.add(
            Component.translatable(
                "waila.$MODID.pressure_tank.pressure",
                "%.1f".format(pressure),
                "%.0f".format(options.maxPressureOf(content.parent.fluid))
            )
        )
    }

    companion object {
        fun isStorable(fluid: Fluid) = !StorageTankContent.isLiquid(fluid) &&
            fluid != Eln2ForgeFluids.STEAM.source.get() &&
            fluid != Eln2ForgeFluids.PRESSURE_STEAM.source.get() &&
            fluid != Eln2ForgeFluids.HHO_GAS.source.get()

        fun find(level: LevelReader, position: BlockPos) =
            level.getBlockEntity(position)?.resolveRepresentative() as? PressureTankBlockEntity
    }
}

abstract class PressureTankVisual(
    ctx: VisualizationContext,
    blockEntity: PressureTankBlockEntity,
    partialTick: Float,
    needleModel: PartialModel,
    private val gaugeX: Double,
    private val gaugeY: Double
) : AnimatedBigBlockEntityVisual<PressureTankBlockEntity>(ctx, blockEntity, partialTick) {
    private val needle = createInstance(needleModel)
    private val shownLevel = FramerateIndependentSmoother1d(NEEDLE_SMOOTHING)

    override fun pose() {
        shownLevel.update(blockEntity.fillLevel)

        needle.toMachineFrame()
            .translate(gaugeX, gaugeY, 0.0)
            .rotate(Quaternionf().rotationZ(((0.5 - shownLevel.value) * NEEDLE_RANGE).toFloat()))
            .translate(-gaugeX, -gaugeY, 0.0)
            .setChanged()
    }

    companion object {
        private const val NEEDLE_SMOOTHING = 0.4
        private const val NEEDLE_RANGE = 1.5 * PI
    }
}

class SmallPressureTankVisual(
    ctx: VisualizationContext,
    blockEntity: PressureTankBlockEntity,
    partialTick: Float,
    body: PartialModel,
    needle: PartialModel
) : PressureTankVisual(ctx, blockEntity, partialTick, needle, 0.5, 20.0 / 16.0) {
    init {
        createInstance(body).toMachineFrame().setChanged()
        pose()
    }
}

class LargePressureTankVisual(
    ctx: VisualizationContext,
    blockEntity: PressureTankBlockEntity,
    partialTick: Float
) : PressureTankVisual(ctx, blockEntity, partialTick, FlwModels.LARGE_PRESSURE_TANK_NEEDLE, 1.0, 17.0 / 16.0) {
    init {
        createInstance(FlwModels.LARGE_PRESSURE_TANK_HALF).toMachineFrame().setChanged()
        createInstance(FlwModels.LARGE_PRESSURE_TANK_DIAL).toMachineFrame().setChanged()

        createInstance(FlwModels.LARGE_PRESSURE_TANK_HALF).toMachineFrame()
            .translate(1.0, 0.0, -1.0)
            .rotate(Quaternionf().rotationY(PI.toFloat()))
            .translate(-1.0, 0.0, 1.0)
            .setChanged()

        pose()
    }
}
