package org.eln2.mc.mixin.client;

import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.eln2.mc.client.vehicles.VehicleClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class MixinCamera {
    @Shadow
    protected abstract void setPosition(Vec3 position);

    @Inject(
        method = "setup",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;setPosition(DDD)V",
            shift = At.Shift.AFTER
        )
    )
    private void eln2$followVehicle(
        BlockGetter level, Entity entity, boolean isDetached, boolean isMirrored, float partialTick,
        CallbackInfo callback
    ) {
        Vec3 position = isDetached ? VehicleClient.INSTANCE.chasePoint(entity, partialTick) : null;

        if (position != null) {
            this.setPosition(position);
        }
    }

    @ModifyArg(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getMaxZoom(D)D"))
    private double eln2$keepDistanceToVehicle(double distance) {
        return VehicleClient.INSTANCE.cameraDistance(distance);
    }

    @ModifyArg(
        method = "setup",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;move(DDD)V", ordinal = 0),
        index = 0
    )
    private double eln2$moveAwaySlowly(double offset) {
        return -VehicleClient.INSTANCE.chaseDistance((Camera) (Object) this, -offset);
    }
}
