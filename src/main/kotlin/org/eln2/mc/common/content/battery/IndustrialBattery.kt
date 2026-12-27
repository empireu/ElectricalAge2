package org.eln2.mc.common.content.battery

import dev.engine_room.flywheel.api.instance.Instance
import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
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
import org.ageseries.libage.data.classify
import org.eln2.mc.ItemPersistent
import org.eln2.mc.ItemPersistentLoadOrder
import org.eln2.mc.MINUS
import org.eln2.mc.MODID
import org.eln2.mc.PLUS
import org.eln2.mc.PoleMap
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.common.blocks.foundation.GridCellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Batteries
import org.eln2.mc.common.grids.GridConnectionCell
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridNode
import org.eln2.mc.extensions.useSubTagIfPreset
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import java.util.function.Consumer
import kotlin.math.roundToInt

//#region Cell

class IndustrialBatteryObject(cell: IndustrialBatteryCell, map: PoleMap) :
    PolarVRGObject<IndustrialBatteryCell>(cell, map)
{
    override fun offerTerminal(gc: GridConnectionCell, m0: GridConnectionCell.NodeInfo) = when (m0.terminal) {
        PLUS -> plusOffer()
        MINUS -> minusOffer()
        else -> null
    }
}

class IndustrialBatteryCell(
    ci: CellCreateInfo,
    model: BatteryModel,
    initialCharge: Double,
    override val electricalMap: PoleMap,
    override val electricalSize: ElectricalSize
) : BatteryCell(ci, model, initialCharge), SidedElectricalMapped<IndustrialBatteryCell> {
    @SimObject
    override val generator = IndustrialBatteryObject(this, electricalMap).also {
        it.source.potential = simulation.potential
        it.resistor.resistance = simulation.resistance
    }

    @Node
    val grid = GridNode(this)
}

//#endregion

//#region Block

class IndustrialBatteryBlock : UprightHorizontalDirectionCellBlock<IndustrialBatteryCell>() {
    override fun getCellProvider() = Eln2Batteries.INDUSTRIAL_BATTERY_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = IndustrialBatteryBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        val model = Eln2Batteries.INDUSTRIAL_BATTERY_MODEL

        fun line(key: String, vararg arguments: Any) = pTooltip.add(
            Component.translatable("tooltip.$MODID.industrial_battery.$key", *arguments).withStyle(ChatFormatting.GRAY)
        )

        line("purpose", model.cellCount * NOMINAL_CELL_POTENTIAL, model.nominalEnergy.classify())
        line("series")

        val state = pStack.tag?.getCompound(BATTERY)?.let(::readBatteryState)
            ?: return

        line("charge", (state.charge(model.chemistry) * 100.0).roundToInt())
        line("capacity", (state.remainingCapacity(model.chemistry) * 100.0).roundToInt())
    }

    companion object {
        private const val NOMINAL_CELL_POTENTIAL = 2
    }
}

class IndustrialBatteryBlockEntity(pos: BlockPos, state: BlockState) :
    GridCellBlockEntity<IndustrialBatteryCell>(pos, state, Eln2Batteries.INDUSTRIAL_BATTERY_BLOCK_ENTITY.get()),
    ItemPersistent,
    ComponentDisplay
{
    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    override fun createTerminals() {
        val categories = listOf(GridMaterialCategory.PowerGrid)

        defineCellBoxTerminalBB(
            7.2, 15.0, 0.9,
            1.6, 1.0, 1.2,
            highlightColor = MyColor.RED,
            categories = categories
        )

        defineCellBoxTerminalBB(
            7.2, 15.0, 13.9,
            1.6, 1.0, 1.2,
            highlightColor = MyColor.BLUE,
            categories = categories
        )
    }

    override val order get() = ItemPersistentLoadOrder.AfterSim

    override fun saveToItemNbt(tag: CompoundTag) {
        tag.put(BATTERY, cell.serializeNbt())
    }

    override fun loadFromItemNbt(tag: CompoundTag?) {
        tag?.useSubTagIfPreset(BATTERY, cell::deserializeNbt)
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        cell.submitDisplay(builder)
    }
}

//#endregion

//#region Visual

class IndustrialBatteryBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: IndustrialBatteryBlockEntity,
    partialTick: Float
) : AnimatedMachineVisual<IndustrialBatteryBlockEntity>(ctx, blockEntity, partialTick) {
    private val cases = visualizationContext.instancerProvider()
        .instancer(
            InstanceTypes.TRANSFORMED,
            PartialModelHelper.applyMaterial(
                FlwModels.INDUSTRIAL_BATTERY_CASES, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT
            )
        )
        .createInstance()

    override val facing: Direction
        get() = blockEntity.facing

    init {
        createInstance(FlwModels.INDUSTRIAL_BATTERY_RACK).toMachineFrame().setChanged()
        cases.toMachineFrame().setChanged()
    }

    override fun spannedSections(): LongSet {
        val result = LongOpenHashSet()

        BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1)).forEach {
            result.add(SectionPos.asLong(it))
        }

        return result
    }

    override fun pose() { }

    override fun collectCrumblingInstances(consumer: Consumer<Instance?>) {
        super.collectCrumblingInstances(consumer)
        consumer.accept(cases)
    }

    override fun _delete() {
        super._delete()
        cases.delete()
    }
}

//#endregion
