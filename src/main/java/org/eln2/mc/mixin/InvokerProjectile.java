package org.eln2.mc.mixin;

import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Projectile.class)
public interface InvokerProjectile {
    @Invoker("onHit")
    void eln2$hit(HitResult result);
}
