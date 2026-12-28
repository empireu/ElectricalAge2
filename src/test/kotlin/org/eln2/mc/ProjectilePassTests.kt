package org.eln2.mc

import net.minecraft.world.phys.Vec3
import org.eln2.mc.common.content.guns.ProjectilePassDetector
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

internal class ProjectilePassTests {
    private val start = Vec3(0.0, 0.0, 0.0)

    private fun pathTo(z: Double) = Vec3(0.0, 0.0, z)

    @Test
    fun shockWaveLeavesBeforeTheClosestPoint() {
        val pass = ProjectilePassDetector().advance(Vec3(3.0, 0.0, 20.0), start, pathTo(40.0), SUPERSONIC)

        assertNotNull(pass)
        assertEquals(3.0, pass!!.distance, 1e-9)
        assertEquals(20.0 - 3.0 / sqrt(3.0), pass.position.z, 1e-9)
    }

    @Test
    fun slowProjectileIsHeardAtTheClosestPoint() {
        val pass = ProjectilePassDetector().advance(Vec3(3.0, 0.0, 20.0), start, pathTo(40.0), SUBSONIC)

        assertEquals(20.0, pass!!.position.z, 1e-9)
    }

    @Test
    fun shotAwayFromTheListenerIsNotHeard() {
        listOf(SUBSONIC, SUPERSONIC).forEach { speed ->
            val detector = ProjectilePassDetector()

            assertNull(detector.advance(Vec3(3.0, 0.0, -1.0), start, pathTo(40.0), speed))
            assertNull(detector.advance(Vec3(3.0, 0.0, -1.0), pathTo(40.0), pathTo(80.0), speed))
        }
    }

    @Test
    fun listenerBesideTheMuzzleIsOutsideTheShockWave() {
        assertNull(ProjectilePassDetector().advance(Vec3(5.0, 0.0, 1.0), start, pathTo(40.0), SUPERSONIC))
    }

    @Test
    fun projectileThatStopsBeforeTheListenerIsNotHeard() {
        assertNull(ProjectilePassDetector().advance(Vec3(3.0, 0.0, 50.0), start, pathTo(40.0), SUPERSONIC))
    }

    @Test
    fun passIsHeardOnceOnABrokenPath() {
        listOf(SUBSONIC, SUPERSONIC).forEach { speed ->
            for (listenerZ in 30..70) {
                val listener = Vec3(4.0, 0.0, listenerZ.toDouble())
                val detector = ProjectilePassDetector()
                var passes = 0

                for (step in 0 until 12) {
                    val from = Vec3(0.0, -0.02 * step * step, 8.0 * step)
                    val to = Vec3(0.0, -0.02 * (step + 1) * (step + 1), 8.0 * (step + 1))

                    if (detector.advance(listener, from, to, speed) != null) {
                        passes++
                    }
                }

                assertEquals(1, passes, "Passes of a listener at $listenerZ with a speed of $speed")
            }
        }
    }

    companion object {
        private const val SUPERSONIC = 686.0
        private const val SUBSONIC = 100.0
    }
}
