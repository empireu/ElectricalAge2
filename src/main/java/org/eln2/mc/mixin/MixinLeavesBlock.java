package org.eln2.mc.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.eln2.mc.common.content.vehicles.CarEntity;
import org.eln2.mc.common.content.vehicles.MotorbikeEntity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(LeavesBlock.class)
public abstract class MixinLeavesBlock extends Block {
    private MixinLeavesBlock(Properties properties) {
        super(properties);
    }

    @Override
    public VoxelShape getCollisionShape(
        BlockState state, BlockGetter level, BlockPos position, CollisionContext context
    ) {
        VoxelShape shape = super.getCollisionShape(state, level, position, context);

        boolean isMotorbike = context instanceof EntityCollisionContext entityContext &&
            entityContext.getEntity() instanceof MotorbikeEntity;

        if (isMotorbike && !context.isAbove(Shapes.block(), position, true)) {
            return Shapes.empty();
        }

        return shape;
    }

    @Override
    public VoxelShape getVisualShape(
        BlockState state, BlockGetter level, BlockPos position, CollisionContext context
    ) {
        boolean isInCar = context instanceof EntityCollisionContext entityContext &&
            entityContext.getEntity() != null &&
            entityContext.getEntity().getVehicle() instanceof CarEntity;

        if (isInCar) {
            return Shapes.empty();
        }

        return super.getVisualShape(state, level, position, context);
    }
}
