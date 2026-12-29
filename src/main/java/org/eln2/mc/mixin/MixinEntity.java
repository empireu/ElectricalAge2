package org.eln2.mc.mixin;

import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import org.eln2.mc.common.fluids.foundation.BasicForgeFluidType;
import org.eln2.mc.common.fluids.foundation.LiquidEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class MixinEntity {
    @Unique
    private static final float eln2$QUIET_SPLASH_VOLUME = 0.25F;

    @Shadow
    protected boolean firstTick;

    @Shadow
    private float nextStep;

    @Unique
    private boolean eln2$isTouchingLiquid;

    @Shadow
    protected abstract float nextStep();

    @Shadow
    protected abstract void waterSwimSound();

    @Shadow
    protected abstract SoundEvent getSwimSplashSound();

    @Shadow
    protected abstract SoundEvent getSwimHighSpeedSplashSound();

    @Shadow
    protected abstract Entity.MovementEmission getMovementEmission();

    @Inject(method = "updateInWaterStateAndDoWaterCurrentPushing", at = @At("TAIL"))
    private void eln2$splashIntoLiquid(CallbackInfo callback) {
        Entity entity = (Entity) (Object) this;
        BasicForgeFluidType liquid = LiquidEffects.INSTANCE.findLiquid(entity);

        if (liquid != null && !this.eln2$isTouchingLiquid && !this.firstTick && !entity.isSpectator()) {
            float volume = LiquidEffects.INSTANCE.splashVolume(entity);

            SoundEvent sound = volume < eln2$QUIET_SPLASH_VOLUME
                ? this.getSwimSplashSound()
                : this.getSwimHighSpeedSplashSound();

            LiquidEffects.INSTANCE.splash(entity, liquid, sound, volume);
        }

        this.eln2$isTouchingLiquid = liquid != null;
    }

    @Inject(
        method = "move",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;isInWater()Z")
    )
    private void eln2$swimInLiquid(MoverType type, Vec3 movement, CallbackInfo callback) {
        Entity entity = (Entity) (Object) this;

        if (!this.eln2$isTouchingLiquid || entity.isInWater()) {
            return;
        }

        Entity.MovementEmission emission = this.getMovementEmission();

        this.nextStep = this.nextStep();

        if (emission.emitsSounds()) {
            this.waterSwimSound();
        }

        if (emission.emitsEvents()) {
            entity.gameEvent(GameEvent.SWIM);
        }
    }
}
