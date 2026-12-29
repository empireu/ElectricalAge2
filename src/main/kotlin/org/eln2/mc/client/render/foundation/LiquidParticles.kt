package org.eln2.mc.client.render.foundation

import net.minecraft.client.Minecraft
import net.minecraft.client.ParticleStatus
import net.minecraft.client.particle.Particle
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.world.entity.Entity
import org.eln2.mc.ClientOnly
import org.eln2.mc.common.fluids.foundation.BasicForgeFluidType
import org.eln2.mc.mixin.client.AccessorParticle

@ClientOnly
object LiquidParticles {
    private const val DROP_GRAVITY = 0.06f
    private const val SPLASH_DROPS_PER_WIDTH = 20.0
    private const val SPLASH_SPREAD = 0.06
    private const val SPLASH_MIN_SPEED = 0.1
    private const val SPLASH_EXTRA_SPEED = 0.2
    private const val SPLASH_MIN_LIFETIME = 6
    private const val SPLASH_EXTRA_LIFETIME = 6
    private const val REDUCED_PARTICLE_INTERVAL = 3

    fun speck(type: BasicForgeFluidType, x: Double, y: Double, z: Double) {
        create(ParticleTypes.UNDERWATER, type, x, y, z)
    }

    fun drip(type: BasicForgeFluidType, x: Double, y: Double, z: Double) {
        createDrop(type, x, y, z)
    }

    fun splash(entity: Entity, type: BasicForgeFluidType) {
        val random = entity.level().random
        val width = entity.bbWidth.toDouble()
        val surface = entity.y + entity.getFluidTypeHeight(type)

        repeat((1.0 + width * SPLASH_DROPS_PER_WIDTH).toInt()) {
            val drop = createDrop(
                type,
                entity.x + random.triangle(0.0, width),
                surface,
                entity.z + random.triangle(0.0, width)
            )

            if (drop != null) {
                drop.setParticleSpeed(
                    random.triangle(0.0, SPLASH_SPREAD),
                    SPLASH_MIN_SPEED + SPLASH_EXTRA_SPEED * random.nextDouble(),
                    random.triangle(0.0, SPLASH_SPREAD)
                )

                drop.setLifetime(SPLASH_MIN_LIFETIME + random.nextInt(SPLASH_EXTRA_LIFETIME))
            }
        }
    }

    private fun createDrop(type: BasicForgeFluidType, x: Double, y: Double, z: Double): Particle? {
        val drop = create(ParticleTypes.FALLING_NECTAR, type, x, y, z)
            ?: return null

        (drop as AccessorParticle).`eln2$setGravity`(DROP_GRAVITY)

        return drop
    }

    private fun create(options: ParticleOptions, type: BasicForgeFluidType, x: Double, y: Double, z: Double): Particle? {
        val minecraft = Minecraft.getInstance()

        val isSkipped = when (minecraft.options.particles().get()) {
            ParticleStatus.MINIMAL -> true
            ParticleStatus.DECREASED -> minecraft.level?.random?.nextInt(REDUCED_PARTICLE_INTERVAL) == 0
            else -> false
        }

        if (isSkipped) {
            return null
        }

        val particle = minecraft.particleEngine.createParticle(options, x, y, z, 0.0, 0.0, 0.0)
            ?: return null

        val color = type.clientOptions.tintColor ?: MyColor.WHITE

        particle.setColor(color.rF, color.gF, color.bF)

        return particle
    }
}
