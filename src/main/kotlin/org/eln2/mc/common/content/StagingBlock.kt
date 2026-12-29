package org.eln2.mc.common.content

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EntityType
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.Mirror
import net.minecraft.world.level.block.RenderShape
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.util.FakePlayerFactory
import net.minecraftforge.fluids.FluidStack
import org.eln2.mc.LOG
import org.eln2.mc.OnServerThread
import org.eln2.mc.common.content.modules.world.Eln2Villages
import org.eln2.mc.common.content.vehicles.VehicleEntity
import java.util.function.Supplier

abstract class StagedObject(val offset: BlockPos, val direction: Direction) {
    @OnServerThread
    abstract fun place(level: ServerLevel, position: BlockPos, direction: Direction): Boolean
}

class StagedItem(
    offset: BlockPos, direction: Direction, private val item: Supplier<out Item>
) : StagedObject(offset, direction) {
    override fun place(level: ServerLevel, position: BlockPos, direction: Direction): Boolean {
        val player = FakePlayerFactory.getMinecraft(level)
        val surface = Vec3.atBottomCenterOf(position)

        player.moveTo(surface.x, surface.y, surface.z, direction.toYRot(), 90.0f)

        val hit = BlockHitResult(surface, Direction.UP, position.below(), false)
        val context = UseOnContext(level, player, InteractionHand.MAIN_HAND, ItemStack(item.get()), hit)

        return item.get().useOn(context).consumesAction()
    }

    override fun toString() = item.get().toString()
}

class StagedVehicle(
    offset: BlockPos,
    direction: Direction,
    private val entityType: Supplier<out EntityType<out VehicleEntity>>,
    private val fuel: () -> FluidStack
) : StagedObject(offset, direction) {
    override fun place(level: ServerLevel, position: BlockPos, direction: Direction): Boolean {
        val vehicle = entityType.get().create(level)
            ?: return false

        val surface = Vec3.atBottomCenterOf(position)

        vehicle.moveTo(surface.x, surface.y, surface.z, direction.toYRot(), 0.0f)

        if (!level.noCollision(vehicle, vehicle.boundingBox.deflate(COLLISION_MARGIN))) {
            return false
        }

        vehicle.fillTank(fuel())

        return level.addFreshEntity(vehicle)
    }

    override fun toString() = entityType.get().toString()

    companion object {
        private const val COLLISION_MARGIN = 1e-3
    }
}

class StagingBlock(layoutSupplier: () -> List<StagedObject>) : HorizontalDirectionalBlock(
    Properties.of().noCollission().noOcclusion().noLootTable().instabreak()
), EntityBlock {
    val layout by lazy(layoutSupplier)

    init {
        registerDefaultState(stateDefinition.any().setValue(FACING, LAYOUT_DIRECTION))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        pBuilder.add(FACING)
    }

    override fun getStateForPlacement(pContext: BlockPlaceContext): BlockState =
        defaultBlockState().setValue(FACING, pContext.horizontalDirection)

    @Suppress("OVERRIDE_DEPRECATION")
    override fun rotate(pState: BlockState, pRotation: Rotation): BlockState =
        pState.setValue(FACING, pRotation.rotate(pState.getValue(FACING)))

    @Suppress("OVERRIDE_DEPRECATION")
    override fun mirror(pState: BlockState, pMirror: Mirror): BlockState =
        pState.setValue(FACING, pMirror.mirror(pState.getValue(FACING)))

    @Suppress("OVERRIDE_DEPRECATION")
    override fun getRenderShape(pState: BlockState) = RenderShape.INVISIBLE

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = StagingBlockEntity(pPos, pState)

    override fun <T : BlockEntity> getTicker(
        pLevel: Level, pState: BlockState, pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { level, _, _, entity ->
            (entity as? StagingBlockEntity)?.placeLayout(level as ServerLevel)
        }
    }

    companion object {
        val LAYOUT_DIRECTION = Direction.SOUTH

        fun rotationOf(state: BlockState): Rotation = Rotation.values().first {
            it.rotate(LAYOUT_DIRECTION) == state.getValue(FACING)
        }
    }
}

class StagingBlockEntity(pPos: BlockPos, pState: BlockState) :
    BlockEntity(Eln2Villages.STAGING_BLOCK_ENTITY.get(), pPos, pState) {
    @OnServerThread
    fun placeLayout(level: ServerLevel) {
        val rotation = StagingBlock.rotationOf(blockState)

        val targets = (blockState.block as StagingBlock).layout.map {
            it to blockPos.offset(it.offset.rotate(rotation))
        }

        if (targets.any { (_, position) -> !level.isAreaLoaded(position, 1) }) {
            return
        }

        level.removeBlock(blockPos, false)

        targets.forEach { (staged, position) ->
            val isPlaced = try {
                staged.place(level, position, rotation.rotate(staged.direction))
            }
            catch (exception: Exception) {
                LOG.error("Failed to place {} at {}", staged, position, exception)
                return@forEach
            }

            if (!isPlaced) {
                LOG.warn("There is no space for {} at {}", staged, position)
            }
        }
    }
}
