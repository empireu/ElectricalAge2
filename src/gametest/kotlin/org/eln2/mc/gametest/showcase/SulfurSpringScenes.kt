package org.eln2.mc.gametest.showcase

import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.resources.ResourceKey
import net.minecraft.util.RandomSource
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.phys.Vec3
import org.eln2.mc.LOG
import org.eln2.mc.common.content.SulfurSpring
import org.eln2.mc.common.content.SulfurSpringCell
import org.eln2.mc.common.content.SulfurSpringConfiguration
import org.eln2.mc.common.content.modules.world.Eln2SulfurSprings
import org.eln2.mc.resource

object SulfurSpringScenes {
    private const val SPRINGS = 24
    private const val SEARCH_RADIUS = 14
    private const val SPRING_SPACING = 4

    private var springs: List<SulfurSpring>? = null

    private fun SceneBuilder.placeSprings(): List<SulfurSpring> {
        springs?.let {
            return it
        }

        val configuration = level.registryAccess()
            .registryOrThrow(Registries.CONFIGURED_FEATURE)
            .getOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE, resource("sulfur_spring")))
            .config() as SulfurSpringConfiguration

        val feature = Eln2SulfurSprings.SULFUR_SPRING_FEATURE.get()
        val placed = ArrayList<SulfurSpring>()
        var attempts = 0
        var placementTime = 0L

        for (chunkX in -SEARCH_RADIUS..SEARCH_RADIUS step SPRING_SPACING) {
            for (chunkZ in -SEARCH_RADIUS..SEARCH_RADIUS step SPRING_SPACING) {
                if (placed.size == SPRINGS) {
                    continue
                }

                for (neighborX in -1..1) {
                    for (neighborZ in -1..1) {
                        level.getChunk(chunkX + neighborX, chunkZ + neighborZ)
                    }
                }

                attempts++

                val chunk = ChunkPos(chunkX, chunkZ)
                val startTime = System.nanoTime()
                val spring = feature.createSpring(level, RandomSource.create(chunk.toLong()), chunk, configuration)

                placementTime += System.nanoTime() - startTime

                if (spring != null) {
                    LOG.info("SHOWCASE SPRING ${placed.size} ${spring.layout} at ${spring.origin}")
                    placed.add(spring)
                }
            }
        }

        LOG.info("SHOWCASE SPRINGS ${placed.size} of $attempts attempts, ${placementTime / 1000000} ms")

        return placed.also { springs = it }
    }

    private fun surfaceScene(index: Int) = Scene(
        "sulfur_spring_$index",
        listOf(
            Shot("overview", Vec3(17.0, 27.0, 19.0), Vec3(0.0, -1.0, 0.0), 80),
            Shot("above", Vec3(0.5, 46.0, 6.0), Vec3(0.0, 0.0, 0.0), 30)
        ),
        usesTerrain = true
    ) {
        origin = placeSprings()[index].origin

        return@Scene null
    }

    private fun caveScene(index: Int) = Scene(
        "sulfur_cave_$index",
        VIEWS.map { (name, direction) -> Shot(name, CAVE_CAMERA, CAVE_CAMERA.add(direction), 40) },
        usesTerrain = true
    ) {
        val spring = placeSprings()[index]

        fun clearDistance(start: Vec3, direction: Vec3) = (1..MAX_VIEW).firstOrNull {
            !level.getBlockState(BlockPos.containing(start.add(direction.scale(it.toDouble())))).isAir
        } ?: MAX_VIEW

        origin = spring.layout.cave.cells.long2ObjectEntrySet()
            .filter { it.value == SulfurSpringCell.Air }
            .map { spring.origin.offset(BlockPos.of(it.longKey)) }
            .filter { cell -> spring.layout.cave.chambers.any { cell.y - spring.origin.y - it.floor in CAMERA_HEIGHTS } }
            .maxBy { cell -> VIEWS.sumOf { clearDistance(Vec3.atCenterOf(cell), it.second) } }

        return@Scene null
    }

    private const val MAX_VIEW = 24
    private val CAMERA_HEIGHTS = 2..5
    private val CAVE_CAMERA = Vec3(0.5, 0.5, 0.5)

    private val VIEWS = listOf(
        "west" to Vec3(-1.0, -0.12, 0.25),
        "south" to Vec3(0.25, -0.12, 1.0)
    )

    val ALL = (0 until SPRINGS).flatMap { listOf(surfaceScene(it), caveScene(it)) }
}
