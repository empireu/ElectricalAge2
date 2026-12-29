package org.eln2.mc.gametest.showcase

import net.minecraft.core.BlockPos
import net.minecraft.tags.StructureTags
import net.minecraft.util.RandomSource
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.levelgen.structure.BoundingBox
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.eln2.mc.LOG
import org.eln2.mc.common.content.VillageWorkshops
import org.eln2.mc.common.content.vehicles.MotorbikeEntity

object VillageScenes {
    private const val SPACING = 14

    private val WORKSHOPS = Scene(
        "village_workshops",
        VillageWorkshops.VILLAGES.flatMapIndexed { index, village ->
            val center = SPACING * index + 4.5

            listOf(
                Shot(village, Vec3(center + 5.5, 2.6, 16.0), Vec3(center, 1.4, 4.0), if (index == 0) 60 else 20),
                Shot("${village}_inside", Vec3(center + 1.0, 1.9, 8.6), Vec3(center - 0.4, 0.8, 2.0), 10)
            )
        } + Shot("back", Vec3(-3.0, 5.0, -7.0), Vec3(6.0, 2.0, 4.0), 10)
    ) {
        floor(SPACING * VillageWorkshops.VILLAGES.size, 20, Blocks.GRASS_BLOCK)

        VillageWorkshops.VILLAGES.forEachIndexed { index, village ->
            val element = StructurePoolElement.single(VillageWorkshops.templateOf(village).toString())
                .apply(StructureTemplatePool.Projection.RIGID)

            val size = element.getSize(level.server.structureManager, Rotation.NONE)
            val origin = position(SPACING * index + (9 - size.x) / 2, -1, 0)

            check(
                element.place(
                    level.server.structureManager, level, level.structureManager(), level.chunkSource.generator, origin,
                    origin, Rotation.NONE, BoundingBox.infinite(), RandomSource.create(1L), false
                )
            ) {
                "Could not place the workshop of $village"
            }
        }

        return@Scene null
    }

    private val VILLAGE = Scene(
        "village",
        listOf(
            Shot("above", Vec3(10.0, 22.0, 24.0), Vec3(0.0, 0.0, 0.0), 200),
            Shot("south", Vec3(1.0, 3.0, 13.0), Vec3(0.0, 1.0, 0.0), 40),
            Shot("north", Vec3(-1.0, 3.0, -13.0), Vec3(0.0, 1.0, 0.0), 40),
            Shot("east", Vec3(13.0, 3.0, 1.0), Vec3(0.0, 1.0, 0.0), 40),
            Shot("west", Vec3(-13.0, 3.0, -1.0), Vec3(0.0, 1.0, 0.0), 40)
        ),
        usesTerrain = true
    ) {
        val village = checkNotNull(
            level.findNearestMapStructure(StructureTags.VILLAGE, BlockPos.ZERO, VILLAGE_SEARCH_RADIUS, false)
        ) {
            "There is no village"
        }

        val workshop = level.getChunk(village).allStarts.values
            .flatMap { it.pieces }
            .filterIsInstance<PoolElementStructurePiece>()
            .first { VillageWorkshops.isWorkshop(it.element) }

        val box = workshop.boundingBox

        origin = BlockPos(box.center.x, box.minY() + 1, box.center.z)

        var ticks = 0

        return@Scene {
            if (++ticks == TICKS_UNTIL_INSPECTION) {
                val contents = BlockPos.betweenClosedStream(box)
                    .map { level.getBlockState(it).block }
                    .filter { it is EntityBlock }
                    .toList()

                val motorbikes = level.getEntitiesOfClass(MotorbikeEntity::class.java, AABB.of(box))

                LOG.info(
                    "SHOWCASE VILLAGE {} at {} with {} and {} motorbikes",
                    workshop.element, origin, contents, motorbikes.map { it.tank.fluidAmount }
                )
            }
        }
    }

    private const val VILLAGE_SEARCH_RADIUS = 100
    private const val TICKS_UNTIL_INSPECTION = 160

    val ALL = listOf(WORKSHOPS, VILLAGE)
}
