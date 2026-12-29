package org.eln2.mc.mixin.client;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.entity.LivingEntity;
import org.eln2.mc.client.vehicles.MotorbikeRider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public abstract class MixinHumanoidModel {
    @Inject(
        method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
        at = @At("TAIL")
    )
    private void eln2$straddleMotorbike(
        LivingEntity pEntity,
        float pLimbSwing,
        float pLimbSwingAmount,
        float pAgeInTicks,
        float pNetHeadYaw,
        float pHeadPitch,
        CallbackInfo ci
    ) {
        MotorbikeRider.INSTANCE.pose((HumanoidModel<?>) (Object) this, pEntity);
    }
}
