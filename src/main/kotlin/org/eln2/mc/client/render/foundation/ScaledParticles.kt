package org.eln2.mc.client.render.foundation

import net.minecraft.client.Minecraft
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.world.phys.Vec3
import org.eln2.mc.ClientOnly

@ClientOnly
fun addScaledParticle(options: ParticleOptions, position: Vec3, velocity: Vec3, scale: Float) {
    Minecraft.getInstance().particleEngine
        .createParticle(options, position.x, position.y, position.z, velocity.x, velocity.y, velocity.z)
        ?.scale(scale)
}
