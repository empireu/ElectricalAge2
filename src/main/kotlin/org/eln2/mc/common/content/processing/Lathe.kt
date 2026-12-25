package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.instance.Instance
import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.ChatFormatting
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.BlockParticleOption
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BooleanProperty
import net.minecraft.world.phys.Vec3
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.WATT
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.ServerOnly
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.client.render.foundation.addScaledParticle
import org.eln2.mc.common.cells.foundation.CellProvider
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.recipes.foundation.CATALYST_SLOT
import org.eln2.mc.common.recipes.foundation.CatalyzedSimpleProcessingRecipe
import org.eln2.mc.common.recipes.foundation.INPUT_SLOT
import java.util.function.Consumer

/**
 * Cuts [speed] times as fast as a steel tool in a lathe.
 * */
class CuttingToolItem(val speed: Double) : Item(Properties().stacksTo(1)) {
    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltipComponents, pIsAdvanced)

        pTooltipComponents.add(
            Component.translatable("tooltip.$MODID.cutting_tool.speed", (speed * 100.0).toInt())
                .withStyle(ChatFormatting.GRAY)
        )
    }
}

class LatheBlock<C : ProcessingCell>(cell: RegistryObject<CellProvider<C>>) :
    ProcessingMachineBlock<C, LatheBlockEntity<C>>(cell) {
    init {
        registerDefaultState(defaultBlockState().setValue(HAS_TOOL, false).setValue(HAS_WORK, false))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(pBuilder)
        pBuilder.add(HAS_TOOL, HAS_WORK)
    }

    override fun getTitle(): MutableComponent = Component.translatable("menu.$MODID.lathe")

    override fun createMenu(pBlockEntity: LatheBlockEntity<C>, pContainerId: Int, pPlayerInventory: Inventory) =
        LatheMenu(pBlockEntity, pContainerId, pPlayerInventory)

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = LatheBlockEntity<C>(pPos, pState)

    companion object {
        val HAS_TOOL: BooleanProperty = BooleanProperty.create("has_tool")
        val HAS_WORK: BooleanProperty = BooleanProperty.create("has_work")
    }
}

class LatheBlockEntity<C : ProcessingCell>(pPos: BlockPos, pState: BlockState) :
    SimpleProcessingMachineBlockEntity<C, CatalyzedSimpleProcessingRecipe>(pPos, pState, 3) {
    override val recipe: RecipeType<CatalyzedSimpleProcessingRecipe>
        get() = Eln2Processing.TURNING_RECIPE

    override val inputSlots: IntArray
        get() = intArrayOf(INPUT_SLOT, CATALYST_SLOT)

    override val sound: RegistryObject<SoundEvent>
        get() = Eln2Processing.LATHE_SOUND

    override fun loadSettings() {
        super.loadSettings()

        cell.loadPower = Quantity(250.0, WATT)
        cell.thermalFactor = 0.06
        wrapper = ToolWrapper()
    }

    private inner class ToolWrapper : RecipeWrapper(cell, 1.0, Int.MAX_VALUE) {
        override val processingSpeed: Double
            get() = super.processingSpeed * toolSpeed

        private val toolSpeed: Double
            get() = (inventoryHandler.getStackInSlot(CATALYST_SLOT).item as? CuttingToolItem)?.speed ?: 1.0
    }

    @ServerOnly
    override fun serverTick() {
        super.serverTick()

        val state = blockState
            .setValue(LatheBlock.HAS_TOOL, !inventoryHandler.getStackInSlot(CATALYST_SLOT).isEmpty)
            .setValue(LatheBlock.HAS_WORK, !inventoryHandler.getStackInSlot(INPUT_SLOT).isEmpty)

        if (state != blockState) {
            level!!.setBlock(blockPos, state, Block.UPDATE_ALL)
        }
    }

    @ClientOnly
    override fun animateClientTick(
        dt: Double,
        state: ClientState,
        processingDirection: ProcessingCell.ProcessingDirection,
        avSpeed: Double,
        level: ClientLevel
    ) {
        val random = level.random

        if (random.nextDouble() > CHIP_RATE * avSpeed) {
            return
        }

        val facing = blockState.getValue(HorizontalDirectionalBlock.FACING)
        val toFront = Vec3.atLowerCornerOf(facing.opposite.normal)
        val toRight = Vec3.atLowerCornerOf(facing.clockWise.normal)

        val position = Vec3.atBottomCenterOf(blockPos)
            .add(0.0, CUT_HEIGHT, 0.0)
            .add(toFront.scale(CUT_FRONT))
            .add(toRight.scale((random.nextDouble() - 0.5) * CUT_SPREAD))

        val velocity = toFront.scale(0.06 + 0.06 * random.nextDouble())
            .add(toRight.scale((random.nextDouble() - 0.5) * 0.08))

        addScaledParticle(CHIP_PARTICLE, position, velocity.add(0.0, 0.05, 0.0), CHIP_SCALE)
    }

    companion object {
        private const val CHIP_RATE = 0.9
        private const val CHIP_SCALE = 0.35f
        private const val CUT_HEIGHT = 0.76
        private const val CUT_FRONT = 0.06
        private const val CUT_SPREAD = 0.2

        private val CHIP_PARTICLE = BlockParticleOption(ParticleTypes.BLOCK, Blocks.IRON_BLOCK.defaultBlockState())
    }
}

class LatheBlockEntityVisual<C : ProcessingCell, BE : LatheBlockEntity<C>>(
    ctx: VisualizationContext,
    blockEntity: BE,
    partialTick: Float,
    workBox: ProcessingCellType,
    composite: ProcessingMachineCompositeModel
) : ProcessingMachineBlockEntityVisual<C, BE>(ctx, blockEntity, partialTick, workBox, composite) {
    private val carriage = createPart(FlwModels.LATHE_CARRIAGE)

    private val tool = if (blockEntity.blockState.getValue(LatheBlock.HAS_TOOL)) {
        createPart(FlwModels.LATHE_TOOL)
    }
    else {
        null
    }

    private val workpiece = if (blockEntity.blockState.getValue(LatheBlock.HAS_WORK)) {
        createPart(FlwModels.LATHE_WORKPIECE)
    }
    else {
        null
    }

    private val workpieceCenter = FlwModels.getModelCenter(FlwModels.LATHE_WORKPIECE)
    private var feed = 0.0

    init {
        poseCarriage()
        workpiece?.also { poseShaft(it, workpieceCenter, 0.0) }
    }

    private fun createPart(model: PartialModel): TransformedInstance = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, PartialModelHelper.applyMaterial(model, FlwMaterials.SMOOTH_LIT))
        .createInstance()

    override fun executeFrame(
        dt: Double,
        renderState: ProcessingMachineBlockEntity.ClientState,
        processSpeed: Double
    ) {
        val increment = processSpeedSmoother.value * dt

        if (increment == 0.0) {
            return
        }

        feed = (feed + increment * STROKES_PER_SECOND) % 1.0

        poseCarriage()
        workpiece?.also { poseShaft(it, workpieceCenter, processRotation.ln() * CHUCK_SPEED) }
    }

    private fun poseCarriage() {
        val travel = if (feed < CUTTING_FRACTION) {
            1.0 - feed / CUTTING_FRACTION
        }
        else {
            (feed - CUTTING_FRACTION) / (1.0 - CUTTING_FRACTION)
        }

        val offset = LEFT_LIMIT + (RIGHT_LIMIT - LEFT_LIMIT) * travel

        poseMoved(carriage, offset)
        tool?.also { poseMoved(it, offset) }
    }

    private fun poseMoved(instance: TransformedInstance, offset: Double) {
        instance.setIdentityTransform()
            .translate(visualPos)
            .center()
            .rotateToFace(blockEntity.blockState.getValue(HorizontalDirectionalBlock.FACING))
            .uncenter()
            .translate(offset, 0.0, 0.0)
            .setChanged()
    }

    override fun updateLight(p0: Float) {
        super.updateLight(p0)

        relight(listOfNotNull(carriage, tool, workpiece))
    }

    override fun collectCrumblingInstances(p0: Consumer<Instance?>) {
        super.collectCrumblingInstances(p0)

        p0.accept(carriage)
        p0.accept(tool)
        p0.accept(workpiece)
    }

    override fun _delete() {
        super._delete()

        carriage.delete()
        tool?.delete()
        workpiece?.delete()
    }

    companion object {
        const val CHUCK_SPEED = 14.0

        private const val STROKES_PER_SECOND = 0.12
        private const val CUTTING_FRACTION = 0.85
        private const val LEFT_LIMIT = -0.3 / 16.0
        private const val RIGHT_LIMIT = 1.8 / 16.0
    }
}

class LatheMenu : CatalyzedProcessingMenu {
    @ServerOnly
    constructor(entity: LatheBlockEntity<*>, id: Int, inventory: Inventory) : super(
        Eln2Processing.LATHE_MENU.get(), Eln2Processing.TURNING_RECIPE, entity, id, inventory, TOOL_X, TOOL_Y
    )

    @ClientOnly
    constructor(id: Int, inventory: Inventory) : super(
        Eln2Processing.LATHE_MENU.get(), Eln2Processing.TURNING_RECIPE, id, inventory, TOOL_X, TOOL_Y
    )

    companion object {
        private const val TOOL_X = 82
        private const val TOOL_Y = 58
    }
}
