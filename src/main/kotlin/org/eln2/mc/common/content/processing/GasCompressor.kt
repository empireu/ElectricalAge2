package org.eln2.mc.common.content.processing

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.Energy
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.Power
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.WATT
import org.eln2.mc.MODID
import org.eln2.mc.ServerOnly
import org.eln2.mc.common.content.fluid.PressureTankBlockEntity
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.fluids.foundation.FillOnlyFluidHandler
import org.eln2.mc.common.fluids.foundation.SingleFractionalFluidTank
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

data class GasCompressorOptions(val flow: Double, val heatShare: Double) {
    fun fullPower(pressure: Double): Quantity<Power> = Quantity(flow * !workPerMillibucket(pressure), WATT)

    companion object {
        private const val WORK_PER_PRESSURE_LOGARITHM = 90.0
        private const val MIN_PRESSURE = 1.5

        fun workPerMillibucket(pressure: Double): Quantity<Energy> =
            Quantity(WORK_PER_PRESSURE_LOGARITHM * ln(max(pressure, MIN_PRESSURE)), JOULE)
    }
}

enum class GasCompressorStatus(val id: String) {
    NoTank("no_tank"),
    NoGas("no_gas"),
    OtherGas("other_gas"),
    Full("full"),
    Stopped("stopped"),
    Running("running")
}

class GasCompressorBlock<C : ProcessingCell>(
    workBox: ProcessingCellRegistryItem<C>,
    val options: GasCompressorOptions
) : ProcessingMachineBlock<C, GasCompressorBlockEntity<C>>(workBox) {
    override fun getTitle(): Component = name

    override fun createMenu(
        pBlockEntity: GasCompressorBlockEntity<C>,
        pContainerId: Int,
        pPlayerInventory: Inventory
    ): AbstractContainerMenu = error("The gas compressor has no menu")

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ) = InteractionResult.PASS

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = GasCompressorBlockEntity<C>(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        pTooltip.add(
            Component.translatable("tooltip.$MODID.gas_compressor.flow", options.flow.toInt())
                .withStyle(ChatFormatting.GRAY)
        )

        pTooltip.add(Component.translatable("tooltip.$MODID.gas_compressor.sides").withStyle(ChatFormatting.GRAY))
    }
}

class GasCompressorBlockEntity<C : ProcessingCell>(pPos: BlockPos, pState: BlockState) :
    ProcessingMachineBlockEntity<C>(pPos, pState) {
    override val sound: RegistryObject<SoundEvent>
        get() = Eln2Processing.GAS_COMPRESSOR_SOUND

    val intake = SingleFractionalFluidTank(INTAKE_CAPACITY, PressureTankBlockEntity::isStorable, ::setChanged)

    private val intakeLazy = LazyOptional.of { FillOnlyFluidHandler(intake) }

    private val options get() = (blockState.block as GasCompressorBlock<*>).options

    private val outletSide: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    private var idleTicks = 0

    var flow = 0.0
        private set

    var status = GasCompressorStatus.NoTank
        private set

    override fun <T : Any?> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.FLUID_HANDLER && (side == null || side == outletSide.opposite)) {
            intakeLazy.cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        intakeLazy.invalidate()
    }

    @ServerOnly
    override fun serverTick() {
        val tank = PressureTankBlockEntity.find(level!!, blockPos.relative(outletSide))
        val fluid = intake.fluid
        val isReady = tank != null && !intake.isEmpty && tank.roomFor(fluid) > 0.0

        idleTicks = if (isReady) {
            0
        }
        else {
            min(idleTicks + 1, RUN_ON_TICKS)
        }

        cell.isActive = idleTicks < RUN_ON_TICKS
        cell.thermalFactor = options.heatShare

        val speed = cell.processingSpeed
        val possible = options.flow * speed * TICK_DURATION
        var moved = 0.0

        if (isReady && possible > 0.0) {
            val offered = min(possible, intake.amount)

            moved = tank!!.compress(fluid, offered, tank.content.ambientTemperature)
            intake.drainFractional(moved, IFluidHandler.FluidAction.EXECUTE)
        }

        val load = when {
            !isReady -> 0.0
            possible > 0.0 -> moved / possible
            else -> 1.0
        }

        cell.loadPower = options.fullPower(tank?.pressure ?: 0.0) * (load / max(speed, MIN_LOADED_SPEED))
        flow = moved / TICK_DURATION

        status = when {
            tank == null -> GasCompressorStatus.NoTank
            intake.isEmpty && moved == 0.0 -> GasCompressorStatus.NoGas
            tank.holdsOther(fluid) -> GasCompressorStatus.OtherGas
            tank.roomFor(fluid) <= 0.0 -> GasCompressorStatus.Full
            moved == 0.0 -> GasCompressorStatus.Stopped
            else -> GasCompressorStatus.Running
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        super.submitDisplay(builder)
        builder.add(Component.translatable("waila.$MODID.gas_compressor.${status.id}"))

        if (status == GasCompressorStatus.Running) {
            builder.add(Component.translatable("waila.$MODID.gas_compressor.flow", "%.1f".format(flow)))
        }
    }

    @ServerOnly
    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(INTAKE, intake.toNbt())
    }

    @ServerOnly
    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        intake.loadNbt(pTag.getCompound(INTAKE))
    }

    companion object {
        private const val INTAKE = "intake"
        private const val INTAKE_CAPACITY = 1000.0
        private const val TICK_DURATION = 0.05
        private const val RUN_ON_TICKS = 100
        private const val MIN_LOADED_SPEED = 0.1
    }
}
