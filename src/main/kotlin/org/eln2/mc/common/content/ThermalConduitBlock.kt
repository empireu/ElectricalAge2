package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.instance.Instance
import dev.engine_room.flywheel.api.visual.DynamicVisual
import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.model.Models
import dev.engine_room.flywheel.lib.visual.AbstractBlockEntityVisual
import dev.engine_room.flywheel.lib.visual.SimpleDynamicVisual
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.util.StringRepresentable
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.EnumProperty
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.LocatorBuilder
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.Temperature
import org.ageseries.libage.data.put
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.ageseries.libage.sim.ThermalMass
import org.eln2.mc.ClientOnly
import org.eln2.mc.Locators
import org.eln2.mc.OnServerThread
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.FlwInstanceTypes
import org.eln2.mc.common.blocks.foundation.CellBlock
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.parts.foundation.CellPartConnectionMode
import org.eln2.mc.common.parts.foundation.getPartConnectionOrNull
import org.eln2.mc.common.parts.foundation.transformPartWorld
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.extensions.plus
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.Base6Direction3dMask
import org.eln2.mc.mathematics.FacingDirection
import java.util.function.Consumer
import org.ageseries.libage.data.requireLocator

class ThermalConduitCell(ci: CellCreateInfo, thermalProperties: WireThermalProperties) :
    ThermalWireCell(ci, Double.POSITIVE_INFINITY, ThermalSize.Any, thermalProperties)
{
    override fun getThermalSizeOnSide(side: Base6Direction3d, targetCell: Cell) = thermalSize

    override fun cellConnectionPredicate(remote: Cell): Boolean {
        val connection = getPartConnectionOrNull(locator, remote.locator)
            ?: return false

        val isReachable = when (connection.mode) {
            CellPartConnectionMode.Pipelike -> true
            CellPartConnectionMode.Planar -> remote.locator.get(Locators.CELL_LAYER) == CellLayer.Part
            else -> false
        }

        return isReachable && super.cellConnectionPredicate(remote)
    }

    fun setSideOpen(side: Direction, isOpen: Boolean): Boolean {
        val localSide = Base6Direction3d.fromForwardUp(
            locator.requireLocator(Locators.CONVENTIONAL_FACING),
            locator.requireLocator(Locators.SUBSTRATE_FACE),
            side
        )

        val isChanged = if (isOpen) {
            removeFromBlacklist(localSide)
        }
        else {
            addToBlacklist(localSide)
        }

        setChangedIf(isChanged)

        return isChanged
    }
}

enum class ThermalJoint(private val key: String) : StringRepresentable {
    None("none"),
    Center("center"),
    Floor("floor");

    override fun getSerializedName() = key
}

class ThermalJointShapes(val body: AABB, centerJoint: List<AABB>, floorJoint: List<AABB>) {
    private val northBoxes = mapOf(
        ThermalJoint.None to emptyList(),
        ThermalJoint.Center to centerJoint,
        ThermalJoint.Floor to floorJoint
    )

    fun getBoxes(joint: ThermalJoint, side: Direction) = northBoxes.getValue(joint).map { box ->
        when (side) {
            Direction.NORTH -> box
            Direction.SOUTH -> AABB(16.0 - box.minX, box.minY, 16.0 - box.minZ, 16.0 - box.maxX, box.maxY, 16.0 - box.maxZ)
            Direction.WEST -> AABB(box.minZ, box.minY, 16.0 - box.minX, box.maxZ, box.maxY, 16.0 - box.maxX)
            Direction.EAST -> AABB(16.0 - box.minZ, box.minY, box.minX, 16.0 - box.maxZ, box.maxY, box.maxX)
            Direction.UP -> AABB(box.minX, 16.0 - box.minZ, box.minY, box.maxX, 16.0 - box.maxZ, box.maxY)
            Direction.DOWN -> AABB(box.minX, box.minZ, 16.0 - box.minY, box.maxX, box.maxZ, 16.0 - box.maxY)
        }
    }
}

abstract class ThermalJointBlock(private val shapes: ThermalJointShapes) :
    CellBlock<ThermalConduitCell>(eln2StandardBlockProperties().noOcclusion().dynamicShape())
{
    companion object {
        private const val CLICK_TOLERANCE = 0.02

        val JOINTS: Map<Direction, EnumProperty<ThermalJoint>> = Direction.entries.associateWith { side ->
            if (side.axis.isVertical) {
                EnumProperty.create(side.serializedName, ThermalJoint::class.java, ThermalJoint.None, ThermalJoint.Center)
            }
            else {
                EnumProperty.create(side.serializedName, ThermalJoint::class.java)
            }
        }
    }

    init {
        registerDefaultState(JOINTS.values.fold(getStateDefinition().any()) { state, property ->
            state.setValue(property, ThermalJoint.None)
        })
    }

    private val shapeByState = getShapeForEachState { state ->
        val boxes = Direction.entries.flatMap { shapes.getBoxes(state.getValue(JOINTS.getValue(it)), it) }

        (boxes + shapes.body).fold(Shapes.empty()) { shape, part ->
            Shapes.or(shape, box(part.minX, part.minY, part.minZ, part.maxX, part.maxY, part.maxZ))
        }
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(pBuilder)
        JOINTS.values.forEach { pBuilder.add(it) }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getShape(
        pState: BlockState,
        pLevel: BlockGetter,
        pPos: BlockPos,
        pContext: CollisionContext
    ): VoxelShape = shapeByState.getValue(pState)

    fun getJointAt(state: BlockState, positionInBlock: Vec3): Direction? {
        val position = positionInBlock.scale(16.0)

        return Direction.entries.firstOrNull { side ->
            shapes.getBoxes(state.getValue(JOINTS.getValue(side)), side).any {
                it.inflate(CLICK_TOLERANCE).contains(position)
            }
        }
    }

    override fun appendLocatorData(state: BlockState, builder: LocatorBuilder) {
        builder.put(Locators.SUBSTRATE_FACE, Direction.UP)
        builder.put(Locators.CONVENTIONAL_FACING, FacingDirection.NORTH)
        builder.put(Locators.PIPELIKE_MASK, Base6Direction3dMask.FULL)
    }

    override fun spatialNeighborScan(level: Level, results: HashSet<CellAndContainerHandle>, cell: Cell) {
        pipelikeCellScan(level, cell, results::add)

        Base6Direction3dMask.HORIZONTALS.directionList.forEach { searchDirection ->
            planarCellScan(level, cell, searchDirection, results::add)
        }
    }
}

class ThermalConduitBlock : ThermalJointBlock(
    ThermalJointShapes(
        AABB(5.5, 5.5, 5.5, 10.5, 10.5, 10.5),
        listOf(AABB(6.0, 6.0, 0.0, 10.0, 10.0, 5.5)),
        listOf(
            AABB(6.0, 6.0, 4.6, 10.0, 10.0, 5.5),
            AABB(6.0, 0.0, 1.0, 10.0, 10.0, 4.6),
            AABB(6.4, 0.0, 0.0, 9.6, 2.2, 1.0)
        )
    )
) {
    override fun getCellProvider() = Eln2Wires.THERMAL_CONDUIT_BLOCK_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) =
        ThermalJointBlockEntity(pPos, pState, Eln2Wires.THERMAL_CONDUIT_BLOCK_ENTITY.get())
}

class ThermalRadiatorBlock : ThermalJointBlock(
    ThermalJointShapes(
        AABB(2.0, 2.0, 2.0, 14.0, 14.0, 14.0),
        listOf(AABB(6.0, 6.0, 0.0, 10.0, 10.0, 2.0)),
        listOf(AABB(6.4, 0.0, 0.0, 9.6, 2.2, 5.0))
    )
) {
    override fun getCellProvider() = Eln2Wires.THERMAL_RADIATOR_BLOCK_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = ThermalRadiatorBlockEntity(pPos, pState)
}

class ThermalJointBlockItem(block: ThermalJointBlock) : BlockItem(block, Properties()) {
    override fun placeBlock(pContext: BlockPlaceContext, pState: BlockState): Boolean {
        if (!super.placeBlock(pContext, pState)) {
            return false
        }

        if (!pContext.level.isClientSide) {
            val blockEntity = pContext.level.getBlockEntity(pContext.clickedPos) as? ThermalJointBlockEntity

            blockEntity?.connectOnlyTo(pContext.clickedFace.opposite.takeIf { !pContext.replacingClickedOnBlock() })
        }

        return true
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("placement", "floor", "wrench").forEach { key ->
            pTooltip.add(Component.translatable("tooltip.eln2.thermal_joint.$key").withStyle(ChatFormatting.GRAY))
        }
    }
}

open class ThermalJointBlockEntity(pos: BlockPos, state: BlockState, type: BlockEntityType<*>) :
    CellBlockEntity<ThermalConduitCell>(pos, state, type),
    WrenchInteractable,
    ComponentDisplay
{
    @OnServerThread
    fun connectOnlyTo(side: Direction?) {
        Direction.entries.forEach {
            cell.setSideOpen(it, it == side)
        }

        if (side != null) {
            getNeighborCell(side)?.setSideOpen(side.opposite, true)
        }

        CellConnections.retopologize(cell, this)
    }

    private fun getNeighborCell(side: Direction): ThermalConduitCell? {
        val neighbor = level?.getBlockEntity(blockPos + side) as? ThermalJointBlockEntity

        return neighbor?.takeIf { it.hasCell }?.cell
    }

    override fun onCellConnected(actualCell: Cell, remoteCell: Cell) {
        super.onCellConnected(actualCell, remoteCell)
        updateJoints()
    }

    override fun onCellDisconnected(actualCell: Cell, remoteCell: Cell) {
        super.onCellDisconnected(actualCell, remoteCell)
        updateJoints()
    }

    private fun updateJoints() {
        val level = this.level
            ?: return

        val previousState = level.getBlockState(blockPos)

        if (!hasCell || !previousState.`is`(blockState.block)) {
            return
        }

        var state = blockState.block.defaultBlockState()

        cell.connections.forEach { remote ->
            val connection = getPartConnectionOrNull(cell.locator, remote.locator)
                ?: return@forEach

            val joint = if (remote is ThermalConduitCell) {
                ThermalJoint.Center
            }
            else {
                ThermalJoint.Floor
            }

            val side = cell.locator.transformPartWorld(connection.directionSpecificFrame)
            state = state.setValue(ThermalJointBlock.JOINTS.getValue(side), joint)
        }

        if (state != previousState) {
            level.setBlock(blockPos, state, Block.UPDATE_CLIENTS)
        }
    }

    override fun applyWrench(wrench: WrenchItem, context: UseOnContext): InteractionResult {
        if (!hasCell) {
            return InteractionResult.FAIL
        }

        val block = blockState.block as ThermalJointBlock
        val joint = block.getJointAt(blockState, context.clickLocation.subtract(Vec3.atLowerCornerOf(blockPos)))
        val side = joint ?: context.clickedFace
        val isOpen = joint == null

        val isChanged = cell.setSideOpen(side, isOpen)
        val isNeighborChanged = getNeighborCell(side)?.setSideOpen(side.opposite, isOpen) ?: false

        if (!isChanged && !isNeighborChanged) {
            return InteractionResult.FAIL
        }

        CellConnections.retopologize(cell, this)

        return InteractionResult.SUCCESS
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.quantity(cell.thermalWire.thermalBody.temperature)
    }
}

class ThermalRadiatorBlockEntity(pos: BlockPos, state: BlockState) :
    ThermalJointBlockEntity(pos, state, Eln2Wires.THERMAL_RADIATOR_BLOCK_ENTITY.get()),
    InternalMultiThermalBodyTemperatureConsumer,
    BulkPacketHandlerBlockEntity
{
    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    var renderTemperature: Quantity<Temperature> = STANDARD_TEMPERATURE
        private set

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<InternalTemperatureReplicatorBehavior.InternalTemperaturePacket>(
            InternalTemperatureReplicatorBehavior.InternalTemperaturePacket::deserialize
        ) {
            renderTemperature = Quantity(it.temperature, KELVIN)
        }
    }

    override fun onInternalTemperatureChanges(dirty: List<ThermalMass>) = sendTemperature(dirty.first().temperature)

    private fun sendTemperature(temperature: Quantity<Temperature>) {
        sendBulkPacket(
            InternalTemperatureReplicatorBehavior.InternalTemperaturePacket::serialize,
            InternalTemperatureReplicatorBehavior.InternalTemperaturePacket(!temperature)
        )
    }

    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendTemperature(cell.thermalWire.thermalBody.temperature)
        }

        return super.getUpdateTag()
    }
}

class ThermalRadiatorBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: ThermalRadiatorBlockEntity,
    partialTick: Float
) : AbstractBlockEntityVisual<ThermalRadiatorBlockEntity>(ctx, blockEntity, partialTick), SimpleDynamicVisual {
    private val instance = visualizationContext.instancerProvider()
        .instancer(FlwInstanceTypes.TRANSFORMED_LIGHT_OVERRIDE, Models.partial(FlwModels.THERMAL_RADIATOR_BLOCK))
        .createInstance()
        .also { it.translate(visualPosition) }

    private var temperature = Quantity(-1.0, KELVIN)

    override fun beginFrame(ctx: DynamicVisual.Context?) {
        val targetTemperature = blockEntity.renderTemperature

        if (targetTemperature != temperature) {
            temperature = targetTemperature
            instance.colorWithOverride(RADIATOR_TINT, temperature).handle().setChanged()
        }
    }

    override fun updateLight(partialTick: Float) {
        relight(instance)
    }

    override fun collectCrumblingInstances(consumer: Consumer<Instance?>) {
        consumer.accept(instance)
    }

    override fun _delete() {
        instance.delete()
    }
}
