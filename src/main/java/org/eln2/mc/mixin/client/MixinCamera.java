package org.eln2.mc.mixin.client;

import net.minecraft.client.Camera;
import org.eln2.mc.client.vehicles.VehicleClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Camera.class)
public abstract class MixinCamera {
    @ModifyArg(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getMaxZoom(D)D"))
    private double eln2$keepDistanceToVehicle(double distance) {
        return VehicleClient.INSTANCE.cameraDistance(distance);
    }
}
