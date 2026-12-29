package org.eln2.mc.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.eln2.mc.client.vehicles.MotorbikeRider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class MixinLivingEntityRenderer {
    @Inject(method = "setupRotations", at = @At("HEAD"))
    private void eln2$leanWithMotorbike(
        LivingEntity pEntityLiving,
        PoseStack pPoseStack,
        float pAgeInTicks,
        float pRotationYaw,
        float pPartialTicks,
        CallbackInfo ci
    ) {
        MotorbikeRider.INSTANCE.place(pEntityLiving, pPoseStack, pPartialTicks);
    }
}
