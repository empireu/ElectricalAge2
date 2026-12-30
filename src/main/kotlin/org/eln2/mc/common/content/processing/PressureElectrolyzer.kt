package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.capability.IFluidHandler
import org.ageseries.libage.data.Energy
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.classify
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.OnServerThread
import org.eln2.mc.ServerOnly
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.content.ContinuousLoadCell
import org.eln2.mc.common.content.LoadFault
import org.eln2.mc.common.content.PoweredMachine
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.fluid.PressureTankBlockEntity
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Hydrogen
import org.eln2.mc.common.fluids.foundation.DrainOnlyThermalFluidHandler
import org.eln2.mc.common.fluids.foundation.FillOnlyFluidHandler
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.SingleFractionalFluidTank
import org.eln2.mc.common.fluids.foundation.ThermalFluidTank
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

data class PressureElectrolyzerOptions(
    val load: RemoteControlledLoadOptions,
    val energyPerHydrogen: Quantity<Energy>,
    val pressureShare: Double,
    val hydrogenPerWater: Double,
    val oxygenPerHydrogen: Double
) {
    fun energyPerMillibucket(pressure: Double): Quantity<Energy> =
        Quantity(!energyPerHydrogen * (1.0 + pressureShare * ln(max(pressure, 1.0))), JOULE)

    fun flow(pressure: Double) = !load.ratedPower / !energyPerMillibucket(pressure)
}

class PressureElectrolyzerBlock : LitCellMachineBlock<ContinuousLoadCell>(lightLevel = 0) {
    override fun getCellProvider() = Eln2Hydrogen.PRESSURE_ELECTROLYZER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = PressureElectrolyzerBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        val options = Eln2Hydrogen.PRESSURE_ELECTROLYZER_OPTIONS

        fun line(key: String, vararg arguments: Any) = pTooltip.add(
            Component.translatable("tooltip.$MODID.pressure_electrolyzer.$key", *arguments)
                .withStyle(ChatFormatting.GRAY)
        )

        line("purpose")
        line("rating", options.flow(1.0).toInt(), options.load.ratedPower.classify())
        line("tank")
        line("sides")
    }
}

class PressureElectrolyzerBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<ContinuousLoadCell>(pos, state, Eln2Hydrogen.PRESSURE_ELECTROLYZER_BLOCK_ENTITY.get()),
    MachineBlockEntity,
    PoweredMachine,
    ComponentDisplay
{
    enum class Status(val translationKey: String) {
        NoTank("no_tank"),
        OtherGas("other_gas"),
        TankFull("tank_full"),
        NoWater("no_water"),
        SwitchedOff("switched_off"),
        NoPower("no_power"),
        ReversedPolarity("reversed_polarity"),
        Working("working");

        companion object {
            fun of(fault: LoadFault) = when (fault) {
                LoadFault.SwitchedOff -> SwitchedOff
                LoadFault.NoPower -> NoPower
                LoadFault.ReversedPolarity -> ReversedPolarity
            }
        }
    }

    private val options = Eln2Hydrogen.PRESSURE_ELECTROLYZER_OPTIONS
    private val indicator = WorkIndicator(this)
    private val hydrogen: Fluid = Eln2ForgeFluids.HYDROGEN.source.get()
    private val oxygen: Fluid = Eln2ForgeFluids.OXYGEN.source.get()

    val waterTank = SingleFractionalFluidTank(WATER_CAPACITY, { it.isSame(Fluids.WATER) }, ::setChanged)
    val oxygenTank = ThermalFluidTank(OXYGEN_CAPACITY, { it.isSame(oxygen) }, ::setChanged)

    private val waterLazy = LazyOptional.of { FillOnlyFluidHandler(waterTank) }
    private val oxygenLazy = LazyOptional.of { DrainOnlyThermalFluidHandler(oxygenTank) }

    var status = Status.NoTank
        private set

    var flow = 0.0
        private set

    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    @ClientOnly
    private val sound = MachineSound(this, { Eln2Hydrogen.PRESSURE_ELECTROLYZER_SOUND.get() }) {
        if (indicator.isLit) {
            SoundInfo(pitch = 1.0, volume = 0.6)
        }
        else {
            SoundInfo.QUIET
        }
    }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> = when {
        cap != ForgeCapabilities.FLUID_HANDLER -> super.getCapability(cap, side)
        side == null || side == facing.opposite || side == Direction.DOWN -> waterLazy.cast()
        side == Direction.UP -> oxygenLazy.cast()
        else -> LazyOptional.empty()
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        waterLazy.invalidate()
        oxygenLazy.invalidate()
    }

    @OnServerThread
    override fun update() {
        val energy = cell.takeEnergy()
        val tank = PressureTankBlockEntity.find(level!!, blockPos.relative(facing))

        flow = 0.0

        if (tank != null && !energy > 0.0) {
            val possible = !energy / !options.energyPerMillibucket(tank.pressure)
            val limit = min(waterTank.amount * options.hydrogenPerWater, tank.roomFor(hydrogen))
            val made = tank.compress(hydrogen, min(possible, limit), tank.content.ambientTemperature)

            waterTank.drainFractional(made / options.hydrogenPerWater, IFluidHandler.FluidAction.EXECUTE)
            oxygenTank.fillFractional(
                FractionalFluidStack(oxygen, made * options.oxygenPerHydrogen), IFluidHandler.FluidAction.EXECUTE
            )

            flow = made / TICK_DURATION
        }

        val obstacle = when {
            tank == null -> Status.NoTank
            tank.holdsOther(hydrogen) -> Status.OtherGas
            tank.roomFor(hydrogen) < MIN_ROOM -> Status.TankFull
            waterTank.amount < MIN_WATER -> Status.NoWater
            else -> null
        }

        cell.isReady = obstacle == null
        status = obstacle ?: cell.fault?.let { Status.of(it) } ?: Status.Working
        indicator.update(status == Status.Working)
    }

    @ClientOnly
    override fun clientTick() {
        sound.tick()
    }

    @ServerOnly
    override fun onDestroyed() { }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(WATER, waterTank.toNbt())
        pTag.put(OXYGEN, oxygenTank.toNbt())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        waterTank.loadNbt(pTag.getCompound(WATER))
        oxygenTank.loadNbt(pTag.getCompound(OXYGEN))
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(Component.translatable("waila.$MODID.pressure_electrolyzer.${status.translationKey}"))
        builder.quantityInput(cell.inputPower)

        if (status == Status.Working) {
            builder.add(Component.translatable("waila.$MODID.pressure_electrolyzer.flow", "%.0f".format(flow)))
        }

        listOf(waterTank, oxygenTank).filter { !it.isEmpty }.forEach {
            builder.add(it.fluid.fluidType.description.copy().append(": ${it.describeAmount()}"))
        }
    }

    companion object {
        private const val WATER = "water"
        private const val OXYGEN = "oxygen"
        private const val WATER_CAPACITY = 1000.0
        private const val OXYGEN_CAPACITY = 8000.0
        private const val MIN_WATER = 5.0
        private const val MIN_ROOM = 50.0
        private const val TICK_DURATION = 0.05
    }
}

class PressureElectrolyzerBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: PressureElectrolyzerBlockEntity,
    partialTick: Float
) : AnimatedMachineVisual<PressureElectrolyzerBlockEntity>(ctx, blockEntity, partialTick) {
    override val facing: Direction
        get() = blockEntity.facing

    init {
        createInstance(FlwModels.PRESSURE_ELECTROLYZER_BODY).toMachineFrame().setChanged()
    }

    override fun spannedSections(): LongSet {
        val result = LongOpenHashSet()

        BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1)).forEach {
            result.add(SectionPos.asLong(it))
        }

        return result
    }

    override fun pose() { }
}
