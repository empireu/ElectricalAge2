package org.eln2.mc.mixin.client;

import net.minecraft.client.MouseHandler;
import org.eln2.mc.client.guns.GunClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(MouseHandler.class)
public abstract class MixinMouseHandler {
    @ModifyArg(
        method = "turnPlayer",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"),
        index = 0
    )
    private double eln2$slowYawWhileAiming(double pYaw) {
        return pYaw * GunClient.mouseSensitivity();
    }

    @ModifyArg(
        method = "turnPlayer",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"),
        index = 1
    )
    private double eln2$slowPitchWhileAiming(double pPitch) {
        return pPitch * GunClient.mouseSensitivity();
    }
}
