package org.eln2.mc.client.vehicles

import net.minecraft.client.Minecraft
import net.minecraft.client.particle.Particle
import net.minecraft.core.particles.ParticleOptions
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.world.phys.Vec3
import org.eln2.mc.ClientOnly

@ClientOnly
class FuelLeak {
    private val drops = ArrayList<Particle>()
    private val stains = ArrayList<Particle>()

    fun drip(position: Vec3) {
        val drop = create(ParticleTypes.FALLING_NECTAR, position) ?: return

        drop.setColor(DROP_RED, DROP_GREEN, DROP_BLUE)
        drops.add(drop)
    }

    fun tick() {
        stains.removeIf { !it.isAlive }

        val iterator = drops.iterator()

        while (iterator.hasNext()) {
            val drop = iterator.next()

            if (!drop.isAlive) {
                iterator.remove()

                val bounds = drop.boundingBox
                val position = Vec3(bounds.center.x, bounds.minY, bounds.center.z)

                create(ParticleTypes.LANDING_HONEY, position)?.also { stains.add(it) }
            }
        }
    }

    fun clear() {
        drops.forEach { it.remove() }
        stains.forEach { it.remove() }
        drops.clear()
        stains.clear()
    }

    private fun create(options: ParticleOptions, position: Vec3): Particle? =
        Minecraft.getInstance().particleEngine.createParticle(options, position.x, position.y, position.z, 0.0, 0.0, 0.0)

    companion object {
        private const val DROP_RED = 0.522f
        private const val DROP_GREEN = 0.408f
        private const val DROP_BLUE = 0.082f
    }
}
