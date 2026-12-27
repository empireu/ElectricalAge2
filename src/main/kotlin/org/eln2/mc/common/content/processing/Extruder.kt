package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.material.Materials
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BooleanProperty
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.WATT
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.ServerOnly
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.common.cells.foundation.CellProvider
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.recipes.foundation.CATALYST_SLOT
import org.eln2.mc.common.recipes.foundation.CatalyzedSimpleProcessingRecipe
import org.eln2.mc.common.recipes.foundation.INPUT_SLOT
import org.eln2.mc.extensions.transformFacingBlock

class ExtruderBlock<C : ProcessingCell>(cell: RegistryObject<CellProvider<C>>) : ProcessingMachineBlock<C, ExtruderBlockEntity<C>>(cell) {
    init {
        registerDefaultState(defaultBlockState().setValue(WITH_DIE, false))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(pBuilder)
        pBuilder.add(WITH_DIE)
    }

    override fun getTitle(): MutableComponent = Component.translatable("menu.$MODID.extruder")

    override fun createMenu(pBlockEntity: ExtruderBlockEntity<C>, pContainerId: Int, pPlayerInventory: Inventory) = ExtruderMenu(pBlockEntity, pContainerId, pPlayerInventory)

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = ExtruderBlockEntity<C>(pPos, pState)

    override fun getColliderFor(pState: BlockState, pLevel: BlockGetter, pPos: BlockPos, pContext: CollisionContext): VoxelShape = collider

    companion object {
        val WITH_DIE: BooleanProperty = BooleanProperty.create("has_die")

        private val size = Vector3d(16.0, 11.0, 16.0) / 32.0

        private val collider = Shapes.box(
            0.5 - size.x, 0.5 - size.y, 0.5 - size.z,
            0.5 + size.x, 0.5 + size.y, 0.5 + size.z
        )
    }
}

class ExtruderBlockEntity<C : ProcessingCell>(pPos: BlockPos, pState: BlockState) : SimpleProcessingMachineBlockEntity<C, CatalyzedSimpleProcessingRecipe>(pPos, pState, 3) {
    override val recipe: RecipeType<CatalyzedSimpleProcessingRecipe>
        get() = Eln2Processing.EXTRUDING_RECIPE

    override val inputSlots: IntArray
        get() = intArrayOf(INPUT_SLOT, CATALYST_SLOT)

    override val sound: RegistryObject<SoundEvent>
        get() = Eln2Processing.EXTRUDER_SOUND

    override val outletSide: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    override fun loadSettings() {
        super.loadSettings()

        cell.loadPower = Quantity(120.0, WATT)
        cell.thermalFactor = 0.05
    }

    override fun serverTick() {
        super.serverTick()

        val hasDieItem = !inventoryHandler.getStackInSlot(CATALYST_SLOT).isEmpty

        if(hasDieItem != blockState.getValue(ExtruderBlock.WITH_DIE)) {
            level!!.setBlock(
                blockPos,
                blockState.setValue(ExtruderBlock.WITH_DIE, hasDieItem),
                Block.UPDATE_ALL
            )
        }
    }
}

class ExtruderBlockEntityVisual<C : ProcessingCell, BE : ExtruderBlockEntity<C>>(
    ctx: VisualizationContext,
    blockEntity: BE, partialTick: Float,
    workBox: ProcessingCellType,
    composite: ProcessingMachineCompositeModel
) : ProcessingMachineBlockEntityVisual<C, BE>(ctx, blockEntity, partialTick, workBox, composite) {
    var die: TransformedInstance? = null
    override fun executeFrame(dt: Double, renderState: ProcessingMachineBlockEntity.ClientState, processSpeed: Double) {
        val hasDie = blockState.getValue(ExtruderBlock.WITH_DIE)

        if(die != null && !hasDie) {
            die!!.delete()
            die = null
        }
        else if(die == null && hasDie) {
            die = visualizationContext.instancerProvider()
                .instancer(
                    InstanceTypes.TRANSFORMED,
                    PartialModelHelper.applyMaterial(FlwModels.EXTRUDER_DIE, Materials.CUTOUT_BLOCK)
                )
                .createInstance()
                .transformFacingBlock(visualPos, blockEntity)

            relight(die)
        }
    }

    override fun _delete() {
        super._delete()

        die?.delete()
    }
}

class ExtruderMenu : CatalyzedProcessingMenu {
    @ServerOnly
    constructor(entity: ExtruderBlockEntity<*>, id: Int, inventory: Inventory) : super(
        Eln2Processing.EXTRUDER_MENU.get(), Eln2Processing.EXTRUDING_RECIPE, entity, id, inventory, DIE_X, ROW_Y
    )

    @ClientOnly
    constructor(id: Int, inventory: Inventory) : super(
        Eln2Processing.EXTRUDER_MENU.get(), Eln2Processing.EXTRUDING_RECIPE, id, inventory, DIE_X, ROW_Y
    )

    companion object {
        private const val DIE_X = 85
    }
}
