package org.eln2.mc.mixin.client;

import net.minecraft.world.entity.Entity;
import org.eln2.mc.client.guns.GunClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Entity.class)
public abstract class MixinEntityViewScale {
    @ModifyVariable(method = "setViewScale", at = @At("HEAD"), argsOnly = true)
    private static double eln2$drawDistantEntitiesInScope(double pRenderDistWeight) {
        return pRenderDistWeight * GunClient.magnification();
    }
}
