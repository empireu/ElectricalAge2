package org.eln2.mc.mixin.client;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import org.eln2.mc.common.content.BuggyEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
public abstract class MixinLocalPlayer {
    @Inject(method = "getViewXRot", at = @At("HEAD"), cancellable = true)
    private void eln2$interpolatePitchInBuggy(float pPartialTick, CallbackInfoReturnable<Float> cir) {
        LocalPlayer player = (LocalPlayer) (Object) this;

        if (player.getVehicle() instanceof BuggyEntity) {
            cir.setReturnValue(Mth.lerp(pPartialTick, player.xRotO, player.getXRot()));
        }
    }

    @Inject(method = "getViewYRot", at = @At("HEAD"), cancellable = true)
    private void eln2$interpolateYawInBuggy(float pPartialTick, CallbackInfoReturnable<Float> cir) {
        LocalPlayer player = (LocalPlayer) (Object) this;

        if (player.getVehicle() instanceof BuggyEntity) {
            cir.setReturnValue(Mth.lerp(pPartialTick, player.yRotO, player.getYRot()));
        }
    }
}
