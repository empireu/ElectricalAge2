package org.eln2.mc.common.content

import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.tags.BlockTags
import net.minecraft.util.RandomSource
import net.minecraft.util.StringRepresentable
import net.minecraft.util.valueproviders.IntProvider
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.Level
import net.minecraft.world.level.WorldGenLevel
import net.minecraft.world.level.block.AmethystClusterBlock
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.block.state.properties.EnumProperty
import net.minecraft.world.level.levelgen.Heightmap
import net.minecraft.world.level.levelgen.feature.Feature
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration
import net.minecraft.world.level.levelgen.synth.SimplexNoise
import net.minecraft.world.level.material.MapColor
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.world.Eln2SulfurSprings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

//#region Blocks

enum class SulfurTone(private val id: String, val color: MapColor) : StringRepresentable {
    Pale("pale", MapColor.SAND),
    Lemon("lemon", MapColor.COLOR_YELLOW),
    Golden("golden", MapColor.GOLD);

    override fun getSerializedName() = id
}

class NativeSulfurBlock : Block(
    BlockBehaviour.Properties.copy(Blocks.STONE)
        .mapColor { it.getValue(TONE).color }
        .strength(1.0f, 3.0f)
        .sound(SoundType.CALCITE)
        .requiresCorrectToolForDrops()
) {
    init {
        registerDefaultState(getStateDefinition().any().setValue(TONE, SulfurTone.Lemon))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(builder)
        builder.add(TONE)
    }

    companion object {
        val TONE: EnumProperty<SulfurTone> = EnumProperty.create("tone", SulfurTone::class.java)
    }
}

enum class SulfurousRockTone(private val id: String, val color: MapColor) : StringRepresentable {
    Ochre("ochre", MapColor.TERRACOTTA_YELLOW),
    Orange("orange", MapColor.COLOR_ORANGE),
    Rust("rust", MapColor.TERRACOTTA_ORANGE),
    Grey("grey", MapColor.TERRACOTTA_LIGHT_GRAY);

    override fun getSerializedName() = id
}

class SulfurousRockBlock : Block(
    BlockBehaviour.Properties.copy(Blocks.STONE)
        .mapColor { it.getValue(TONE).color }
        .strength(1.5f, 6.0f)
        .sound(SoundType.TUFF)
        .requiresCorrectToolForDrops()
) {
    init {
        registerDefaultState(getStateDefinition().any().setValue(TONE, SulfurousRockTone.Ochre))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(builder)
        builder.add(TONE)
    }

    companion object {
        val TONE: EnumProperty<SulfurousRockTone> = EnumProperty.create("tone", SulfurousRockTone::class.java)
    }
}

class SulfurCrystalsBlock : AmethystClusterBlock(
    HEIGHT, INSET,
    BlockBehaviour.Properties.copy(Blocks.AMETHYST_CLUSTER)
        .mapColor(MapColor.COLOR_YELLOW)
        .lightLevel { LIGHT_LEVEL }
) {
    companion object {
        private const val HEIGHT = 11
        private const val INSET = 3
        private const val LIGHT_LEVEL = 2
    }
}

class GypsumCrystalsBlock : AmethystClusterBlock(
    HEIGHT, INSET,
    BlockBehaviour.Properties.copy(Blocks.AMETHYST_CLUSTER)
        .mapColor(MapColor.QUARTZ)
        .lightLevel { LIGHT_LEVEL }
) {
    companion object {
        private const val HEIGHT = 12
        private const val INSET = 3
        private const val LIGHT_LEVEL = 7
    }
}

/**
 * Steams when it is not lit, and burns with a blue flame when it is.
 * */
class FumaroleBlock : Block(
    BlockBehaviour.Properties.copy(Blocks.STONE)
        .mapColor(MapColor.TERRACOTTA_YELLOW)
        .strength(1.5f, 6.0f)
        .sound(SoundType.TUFF)
        .requiresCorrectToolForDrops()
        .lightLevel {
            if (it.getValue(LIT)) {
                LIGHT_LEVEL
            }
            else {
                0
            }
        }
) {
    init {
        registerDefaultState(getStateDefinition().any().setValue(LIT, false))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(builder)
        builder.add(LIT)
    }

    override fun animateTick(state: BlockState, level: Level, position: BlockPos, random: RandomSource) {
        if (level.getBlockState(position.above()).isSolid) {
            return
        }

        if (state.getValue(LIT)) {
            repeat(FLAMES) {
                level.addParticle(
                    ParticleTypes.SOUL_FIRE_FLAME,
                    position.x + random.triangle(0.5, 0.3),
                    position.y + 1.02,
                    position.z + random.triangle(0.5, 0.3),
                    0.0, 0.01 + 0.03 * random.nextDouble(), 0.0
                )
            }

            return
        }

        level.addParticle(
            ParticleTypes.CLOUD,
            position.x + random.triangle(0.5, 0.2),
            position.y + 1.02,
            position.z + random.triangle(0.5, 0.2),
            0.0, 0.06 + 0.04 * random.nextDouble(), 0.0
        )

        if (random.nextInt(PLUME_INTERVAL) == 0) {
            level.addAlwaysVisibleParticle(
                ParticleTypes.CAMPFIRE_COSY_SMOKE,
                true,
                position.x + random.triangle(0.5, 0.2),
                position.y + 1.1,
                position.z + random.triangle(0.5, 0.2),
                0.0, 0.07, 0.0
            )
        }
    }

    companion object {
        val LIT = BlockStateProperties.LIT!!

        private const val LIGHT_LEVEL = 14
        private const val FLAMES = 2
        private const val PLUME_INTERVAL = 3
    }
}

//#endregion

//#region Layout

/**
 * The outline of a round lake with an uneven shore.
 * */
class SulfurLake(random: RandomSource, val radius: Int) {
    private val phases = DoubleArray(SHORE_WAVES.size) { random.nextDouble() * 2.0 * PI }

    fun shoreRadius(angle: Double): Double {
        var factor = 1.0

        SHORE_WAVES.forEachIndexed { index, (count, amplitude) ->
            factor += amplitude * sin(count * angle + phases[index])
        }

        return radius * factor
    }

    /**
     * The distance from the shore, which is negative inside the lake.
     * */
    fun distanceFromShore(x: Int, z: Int) =
        hypot(x.toDouble(), z.toDouble()) - shoreRadius(atan2(z.toDouble(), x.toDouble()))

    fun depth(x: Int, z: Int): Int {
        if (distanceFromShore(x, z) >= 0.0) {
            return 0
        }

        val fraction = hypot(x.toDouble(), z.toDouble()) / shoreRadius(atan2(z.toDouble(), x.toDouble()))

        return 1 + ((MAX_DEPTH - 1) * (1.0 - fraction * fraction)).roundToInt()
    }

    /**
     * How far the ground may rise above the surface of the lake.
     * */
    fun bankHeight(x: Int, z: Int) = floor(distanceFromShore(x, z) * BANK_SLOPE).toInt().coerceAtLeast(0)

    companion object {
        val RADIUS = 5..9

        const val MAX_DEPTH = 4
        const val MAX_SHORE_FACTOR = 1.27

        private const val BANK_SLOPE = 0.75
        private val SHORE_WAVES = listOf(2 to 0.14, 3 to 0.08, 5 to 0.05)
    }
}

class SulfurMound(random: RandomSource, val radius: Double, private val height: Double) {
    private val phases = DoubleArray(WAVES.size) { random.nextDouble() * 2.0 * PI }

    val reach = ceil(radius * MAX_FACTOR).toInt()

    fun height(x: Int, z: Int): Int {
        val angle = atan2(z.toDouble(), x.toDouble())
        var factor = 1.0

        WAVES.forEachIndexed { index, (count, amplitude) ->
            factor += amplitude * sin(count * angle + phases[index])
        }

        val fraction = hypot(x.toDouble(), z.toDouble()) / (radius * factor)

        if (fraction >= 1.0) {
            return 0
        }

        return (height * (1.0 - fraction.pow(STEEPNESS))).roundToInt()
    }

    inline fun forEachColumn(action: (Int, Int, Int) -> Unit) {
        for (x in -reach..reach) {
            for (z in -reach..reach) {
                val height = height(x, z)

                if (height > 0) {
                    action(x, z, height)
                }
            }
        }
    }

    companion object {
        const val MAX_FACTOR = 1.3

        private const val STEEPNESS = 2.4
        private val WAVES = listOf(2 to 0.18, 3 to 0.12)
    }
}

enum class SulfurSpringCell {
    Air,
    Acid,

    /**
     * Holds the acid or the floor of the tunnel, so it has to be solid.
     * */
    Basin,

    /**
     * Covers the rock around the cave, and leaves the openings to other caves.
     * */
    Lining
}

/**
 * The cave below a sulfur lake and the winding tunnel that leads into it.
 * All positions are relative to the surface block in the middle of the lake.
 * */
class SulfurCave(
    random: RandomSource,
    private val lake: SulfurLake,
    val radius: Int,
    depth: Int,
    private val entranceAngle: Double,
    private val entranceHeight: Int
) {
    val floor = -depth
    val cells = Long2ObjectOpenHashMap<SulfurSpringCell>()

    /**
     * The middle of the tunnel, from the entrance to the cave.
     * */
    val path: List<BlockPos>

    private val noise = SimplexNoise(random)
    private val winding = if (random.nextBoolean()) {
        1.0
    }
    else {
        -1.0
    }

    private val exitX: Double
    private val exitZ: Double

    init {
        val points = tunnelPoints()

        exitX = points.last()[0]
        exitZ = points.last()[2]
        path = points.map { BlockPos.containing(it[0], it[1], it[2]) }.distinct()

        fillLake()
        points.forEach { carveTunnel(it[0], it[1], it[2]) }
        points.forEach { supportTunnel(it[0], it[1], it[2]) }
        carveChamber()
        fillPool()
        cover()
    }

    operator fun get(x: Int, y: Int, z: Int): SulfurSpringCell? = cells.get(BlockPos.asLong(x, y, z))

    private fun setIfAbsent(x: Int, y: Int, z: Int, cell: SulfurSpringCell) {
        cells.putIfAbsent(BlockPos.asLong(x, y, z), cell)
    }

    private fun tunnelPoints(): List<DoubleArray> {
        val start = entranceHeight + TUNNEL_RADIUS
        val end = floor + TUNNEL_RADIUS

        return (0..TUNNEL_STEPS).map { step ->
            val progress = step.toDouble() / TUNNEL_STEPS
            val angle = entranceAngle + winding * 2.0 * PI * TUNNEL_TURNS * progress
            val inward = ((progress - TUNNEL_INWARD_START) / (1.0 - TUNNEL_INWARD_START)).coerceIn(0.0, 1.0)
            val distance = TUNNEL_DISTANCE + (radius * TUNNEL_EXIT_FRACTION - TUNNEL_DISTANCE) * inward
            val height = start + (end - start) * progress.pow(TUNNEL_DESCENT)

            doubleArrayOf(cos(angle) * distance, height, sin(angle) * distance)
        }
    }

    private fun fillLake() {
        val extent = ceil(lake.radius * SulfurLake.MAX_SHORE_FACTOR).toInt() + BASIN_WIDTH + 1

        for (x in -extent..extent) {
            for (z in -extent..extent) {
                val lakeDepth = lake.depth(x, z)

                for (y in 0 downTo 1 - lakeDepth) {
                    setIfAbsent(x, y, z, SulfurSpringCell.Acid)
                }

                if (lake.distanceFromShore(x, z) <= BASIN_WIDTH) {
                    for (y in -lakeDepth downTo -SulfurLake.MAX_DEPTH - 1) {
                        setIfAbsent(x, y, z, SulfurSpringCell.Basin)
                    }
                }
            }
        }
    }

    private fun carveChamber() {
        val extent = ceil(radius * MAX_CHAMBER_FACTOR).toInt()
        val height = ceil(CHAMBER_HALF_HEIGHT * MAX_CHAMBER_FACTOR).toInt()

        for (x in -extent..extent) {
            for (z in -extent..extent) {
                for (y in floor..floor + CHAMBER_CENTER + height) {
                    val horizontal = (x * x + z * z).toDouble() / (radius * radius)
                    val vertical = (y - floor - CHAMBER_CENTER).toDouble() / CHAMBER_HALF_HEIGHT
                    val roughness = noise.getValue(x * CHAMBER_SCALE, y * CHAMBER_SCALE, z * CHAMBER_SCALE)

                    if (horizontal + vertical * vertical < 1.0 + CHAMBER_ROUGHNESS * roughness) {
                        setIfAbsent(x, y, z, SulfurSpringCell.Air)
                    }
                }
            }
        }
    }

    private fun fillPool() {
        for (x in -radius..radius) {
            for (z in -radius..radius) {
                if (this[x, floor, z] != SulfurSpringCell.Air) {
                    continue
                }

                if (hypot(x - exitX, z - exitZ) < POOL_EXIT_CLEARANCE) {
                    continue
                }

                val distance = hypot(x.toDouble(), z.toDouble()) / radius
                val shore = POOL_SIZE - distance + POOL_ROUGHNESS * noise.getValue(x * POOL_SCALE, z * POOL_SCALE)

                if (shore <= 0.0) {
                    continue
                }

                val poolDepth = (1 + (shore * POOL_STEEPNESS).toInt()).coerceAtMost(MAX_POOL_DEPTH)

                for (y in 1..poolDepth) {
                    setIfAbsent(x, floor - y, z, SulfurSpringCell.Acid)
                }
            }
        }
    }

    private fun carveTunnel(centerX: Double, centerY: Double, centerZ: Double) {
        val reach = ceil(TUNNEL_RADIUS).toInt()
        val center = BlockPos.containing(centerX, centerY, centerZ)

        for (x in center.x - reach..center.x + reach) {
            for (y in (center.y - reach).coerceAtLeast(floor)..center.y + reach) {
                for (z in center.z - reach..center.z + reach) {
                    val distanceX = x + 0.5 - centerX
                    val distanceY = y + 0.5 - centerY
                    val distanceZ = z + 0.5 - centerZ
                    val distanceSquared = distanceX * distanceX + distanceY * distanceY + distanceZ * distanceZ

                    if (distanceSquared <= TUNNEL_RADIUS * TUNNEL_RADIUS) {
                        setIfAbsent(x, y, z, SulfurSpringCell.Air)
                    }
                }
            }
        }
    }

    /**
     * Keeps a floor below the tunnel, also where it runs along the wall of the cave.
     * */
    private fun supportTunnel(centerX: Double, centerY: Double, centerZ: Double) {
        val reach = ceil(SUPPORT_RADIUS).toInt()
        val center = BlockPos.containing(centerX, centerY - TUNNEL_RADIUS, centerZ)

        for (x in center.x - reach..center.x + reach) {
            for (z in center.z - reach..center.z + reach) {
                if (hypot(x + 0.5 - centerX, z + 0.5 - centerZ) > SUPPORT_RADIUS) {
                    continue
                }

                for (y in center.y - SUPPORT_THICKNESS..center.y) {
                    setIfAbsent(x, y, z, SulfurSpringCell.Basin)
                }
            }
        }
    }

    private fun cover() {
        val open = cells.long2ObjectEntrySet()
            .filter { it.value != SulfurSpringCell.Basin }
            .map { it.longKey to it.value }

        open.filter { it.second == SulfurSpringCell.Acid }.forEach { (key, _) ->
            Direction.entries.filter { it != Direction.UP }.forEach { direction ->
                cells.putIfAbsent(BlockPos.offset(key, direction), SulfurSpringCell.Basin)
            }
        }

        open.forEach { (key, _) ->
            val x = BlockPos.getX(key)
            val y = BlockPos.getY(key)
            val z = BlockPos.getZ(key)

            for (offsetX in -1..1) {
                for (offsetY in -1..1) {
                    for (offsetZ in -1..1) {
                        setIfAbsent(x + offsetX, y + offsetY, z + offsetZ, SulfurSpringCell.Lining)
                    }
                }
            }
        }
    }

    companion object {
        val RADIUS = 11..16
        val DEPTH = 24..40

        const val TUNNEL_DISTANCE = 16.5

        private const val BASIN_WIDTH = 2

        private const val CHAMBER_CENTER = 3
        private const val CHAMBER_HALF_HEIGHT = 8.0
        private const val CHAMBER_SCALE = 0.13
        private const val CHAMBER_ROUGHNESS = 0.32
        private const val MAX_CHAMBER_FACTOR = 1.15

        private const val POOL_SIZE = 0.62
        private const val POOL_SCALE = 0.16
        private const val POOL_ROUGHNESS = 0.3
        private const val POOL_STEEPNESS = 5.0
        private const val POOL_EXIT_CLEARANCE = 4.5
        private const val MAX_POOL_DEPTH = 3

        private const val TUNNEL_RADIUS = 2.4
        private const val TUNNEL_STEPS = 480
        private const val SUPPORT_RADIUS = 2.0
        private const val SUPPORT_THICKNESS = 2
        private const val TUNNEL_TURNS = 1.15
        private const val TUNNEL_DESCENT = 0.85
        private const val TUNNEL_INWARD_START = 0.82
        private const val TUNNEL_EXIT_FRACTION = 0.6
    }
}

//#endregion

//#region Generation

class SulfurSpringConfiguration(
    val lakeRadius: IntProvider,
    val caveRadius: IntProvider,
    val caveDepth: IntProvider
) : FeatureConfiguration {
    companion object {
        private fun rangeCodec(range: IntRange) = IntProvider.codec(range.first, range.last)

        val CODEC: Codec<SulfurSpringConfiguration> = RecordCodecBuilder.create { instance ->
            instance.group(
                rangeCodec(SulfurLake.RADIUS).fieldOf("lake_radius").forGetter { it.lakeRadius },
                rangeCodec(SulfurCave.RADIUS).fieldOf("cave_radius").forGetter { it.caveRadius },
                rangeCodec(SulfurCave.DEPTH).fieldOf("cave_depth").forGetter { it.caveDepth }
            ).apply(instance, ::SulfurSpringConfiguration)
        }
    }
}

class SulfurSpringFeature : Feature<SulfurSpringConfiguration>(SulfurSpringConfiguration.CODEC) {
    override fun place(context: FeaturePlaceContext<SulfurSpringConfiguration>): Boolean {
        val level = context.level()
        val random = context.random()
        val configuration = context.config()

        val lake = SulfurLake(random, configuration.lakeRadius.sample(random))
        val terrain = Terrain(level, ChunkPos(context.origin()).getMiddleBlockPosition(0))
        val surface = findSurface(lake, terrain)
            ?: return false

        val caveDepth = configuration.caveDepth.sample(random)

        if (surface - caveDepth - CLEARANCE_BELOW < level.minBuildHeight) {
            return false
        }

        val entranceAngle = findEntrance(lake, terrain, surface, random)
            ?: return false

        val cave = SulfurCave(
            random,
            lake,
            configuration.caveRadius.sample(random),
            caveDepth,
            entranceAngle,
            entranceHeight(lake, terrain, surface, entranceAngle)
        )

        Builder(level, random, terrain, lake, cave, terrain.center.atY(surface)).build()

        return true
    }

    private fun findSurface(lake: SulfurLake, terrain: Terrain): Int? {
        var lowest = Int.MAX_VALUE
        var highest = Int.MIN_VALUE

        terrain.forEachColumn { x, z ->
            if (lake.distanceFromShore(x, z) <= SHORE_WIDTH) {
                val height = terrain.height(x, z)
                    ?: return null

                lowest = minOf(lowest, height)
                highest = maxOf(highest, height)
            }
        }

        return if (highest - lowest > MAX_HEIGHT_DIFFERENCE) {
            null
        }
        else {
            lowest
        }
    }

    private fun entranceHeight(lake: SulfurLake, terrain: Terrain, surface: Int, angle: Double): Int {
        val x = (cos(angle) * SulfurCave.TUNNEL_DISTANCE).roundToInt()
        val z = (sin(angle) * SulfurCave.TUNNEL_DISTANCE).roundToInt()
        val height = terrain.height(x, z)
            ?: return Int.MAX_VALUE

        return (height - surface).coerceAtMost(lake.bankHeight(x, z)) + 1
    }

    private fun findEntrance(lake: SulfurLake, terrain: Terrain, surface: Int, random: RandomSource): Double? {
        val offset = random.nextDouble() * 2.0 * PI

        return (0 until ENTRANCE_CANDIDATES)
            .map { offset + 2.0 * PI * it / ENTRANCE_CANDIDATES }
            .map { it to abs(entranceHeight(lake, terrain, surface, it) - PREFERRED_ENTRANCE_HEIGHT) }
            .filter { it.second <= MAX_ENTRANCE_DIFFERENCE }
            .minByOrNull { it.second }
            ?.first
    }

    /**
     * The ground around [center] without trees and plants.
     * */
    private class Terrain(private val level: WorldGenLevel, val center: BlockPos) {
        private val heights = Array(SIZE * SIZE) { index -> findGround(index % SIZE - REACH, index / SIZE - REACH) }

        /**
         * The highest block of the ground, or null if there is a liquid on it.
         * */
        fun height(x: Int, z: Int): Int? = heights[(z + REACH) * SIZE + x + REACH]

        inline fun forEachColumn(action: (Int, Int) -> Unit) {
            for (z in -REACH..REACH) {
                for (x in -REACH..REACH) {
                    action(x, z)
                }
            }
        }

        private fun findGround(x: Int, z: Int): Int? {
            val position = BlockPos.MutableBlockPos(center.x + x, 0, center.z + z)

            position.y = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, position.x, position.z) - 1

            while (position.y > level.minBuildHeight && !isGround(level.getBlockState(position))) {
                position.y--
            }

            val height = position.y

            return if (level.getBlockState(position.above()).fluidState.isEmpty) {
                height
            }
            else {
                null
            }
        }

        private fun isGround(state: BlockState) = state.isSolid && !isTree(state)
    }

    private class Builder(
        private val level: WorldGenLevel,
        private val random: RandomSource,
        private val terrain: Terrain,
        private val lake: SulfurLake,
        private val cave: SulfurCave,
        private val origin: BlockPos
    ) {
        private val noise = SimplexNoise(random)
        private val position = BlockPos.MutableBlockPos()

        private val air = Blocks.AIR.defaultBlockState()
        private val caveAir = Blocks.CAVE_AIR.defaultBlockState()
        private val acid = Eln2ForgeFluids.ACIDIC_WATER.block.get().defaultBlockState()
        private val fumarole = Eln2SulfurSprings.FUMAROLE.get().defaultBlockState()
        private val gypsumCrystals = Eln2SulfurSprings.GYPSUM_CRYSTALS.get().defaultBlockState()
        private val sulfurCrystals = Eln2SulfurSprings.SULFUR_CRYSTALS.get().defaultBlockState()
        private val calcite = Blocks.CALCITE.defaultBlockState()
        private val coarseDirt = Blocks.COARSE_DIRT.defaultBlockState()

        private val sulfur = SulfurTone.entries.associateWith {
            Eln2SulfurSprings.NATIVE_SULFUR.get().defaultBlockState().setValue(NativeSulfurBlock.TONE, it)
        }

        private val rock = SulfurousRockTone.entries.associateWith {
            Eln2SulfurSprings.SULFUROUS_ROCK.get().defaultBlockState().setValue(SulfurousRockBlock.TONE, it)
        }

        fun build() {
            shapeBank()
            clearEntrance()
            placeCells()
            placeOutcrops()
            placeShoreFumaroles()
            growShoreCrystals()
            lightTunnel()
            buildFormations()
            decorateCave()
        }

        private fun move(x: Int, y: Int, z: Int) = position.setWithOffset(origin, x, y, z)

        private fun set(x: Int, y: Int, z: Int, state: BlockState) {
            level.setBlock(move(x, y, z), state, UPDATE_CLIENTS)
        }

        private fun isInReach(x: Int, z: Int) = abs(x) <= REACH && abs(z) <= REACH

        private fun groundHeight(x: Int, z: Int): Int? {
            val height = terrain.height(x, z)
                ?: return null

            val ground = height - origin.y

            return if (lake.distanceFromShore(x, z) <= BANK_WIDTH) {
                ground.coerceAtMost(lake.bankHeight(x, z))
            }
            else {
                ground
            }
        }

        private fun shapeBank() = terrain.forEachColumn { x, z ->
            val height = terrain.height(x, z)
            val distance = lake.distanceFromShore(x, z)

            if (height == null || distance > BANK_WIDTH) {
                return@forEachColumn
            }

            val ground = height - origin.y
            val shaped = ground.coerceAtMost(lake.bankHeight(x, z))
            val top = level.getBlockState(move(x, ground, z))

            clearPlants(x, ground + 1, z)

            for (y in ground downTo shaped + 1) {
                set(x, y, z, air)
            }

            if (distance >= 0.0) {
                set(x, shaped, z, shoreMaterial(x, z, distance) ?: top)
            }
        }

        private fun shoreMaterial(x: Int, z: Int, distance: Double): BlockState? {
            val spread = SHORE_ROUGHNESS * noise.getValue(x * SHORE_SCALE, z * SHORE_SCALE)
            val fraction = distance / CRUST_WIDTH + spread + random.triangle(0.0, SHORE_SCATTER)

            return when {
                fraction < PALE_END -> sulfur[SulfurTone.Pale]
                fraction < LEMON_END -> sulfur[SulfurTone.Lemon]
                fraction < GOLDEN_END -> sulfur[SulfurTone.Golden]
                fraction < ORANGE_END -> rock[SulfurousRockTone.Orange]
                fraction < RUST_END -> rock[SulfurousRockTone.Rust]
                fraction < OCHRE_END -> rock[SulfurousRockTone.Ochre]
                fraction < GREY_END -> if (random.nextInt(DIRT_INTERVAL) == 0) {
                    coarseDirt
                }
                else {
                    rock[SulfurousRockTone.Grey]
                }

                else -> null
            }
        }

        private fun placeOutcrops() {
            repeat(random.nextIntBetweenInclusive(OUTCROPS.first, OUTCROPS.last)) {
                val radius = OUTCROP_MIN_RADIUS + OUTCROP_EXTRA_RADIUS * random.nextDouble()
                val slope = OUTCROP_MIN_SLOPE + OUTCROP_EXTRA_SLOPE * random.nextDouble()
                val mound = SulfurMound(random, radius, radius * slope)

                val angle = random.nextDouble() * 2.0 * PI
                val distance = lake.shoreRadius(angle) + OUTCROP_START + OUTCROP_SPREAD * random.nextDouble()
                val centerX = (cos(angle) * distance).roundToInt()
                val centerZ = (sin(angle) * distance).roundToInt()

                if (!isInEntrance(centerX, centerZ, mound.radius)) {
                    placeOutcrop(mound, centerX, centerZ, random.nextDouble() < SULFUR_OUTCROP_SHARE)
                }
            }
        }

        private fun isInEntrance(x: Int, z: Int, radius: Double) = cave.path.any {
            it.y > ENTRANCE_DEPTH && hypot((it.x - x).toDouble(), (it.z - z).toDouble()) < radius + ENTRANCE_CLEARANCE
        }

        private fun placeOutcrop(mound: SulfurMound, centerX: Int, centerZ: Int, isSulfur: Boolean) {
            mound.forEachColumn { offsetX, offsetZ, height ->
                val x = centerX + offsetX
                val z = centerZ + offsetZ

                if (!isInReach(x, z)) {
                    return@forEachColumn
                }

                val ground = groundHeight(x, z)
                    ?: return@forEachColumn

                val lakeDepth = lake.depth(x, z)

                val bottom = if (lakeDepth > 0) {
                    1 - lakeDepth
                }
                else {
                    ground
                }

                val top = ground + height

                if (lakeDepth == 0) {
                    clearPlants(x, ground + 1, z)
                }

                for (y in bottom..top) {
                    val fraction = (y - ground).toDouble() / height

                    set(x, y, z, outcropMaterial(x, y, z, fraction, isSulfur))
                }

                if (isSulfur && offsetX == 0 && offsetZ == 0 && random.nextInt(CHIMNEY_INTERVAL) == 0) {
                    set(x, top, z, fumarole)
                }
            }
        }

        private fun outcropMaterial(x: Int, y: Int, z: Int, fraction: Double, isSulfur: Boolean): BlockState {
            val patch = noise.getValue(x * OUTCROP_SCALE, y * OUTCROP_SCALE, z * OUTCROP_SCALE)
            val tone = fraction + OUTCROP_ROUGHNESS * patch + random.triangle(0.0, OUTCROP_SCATTER)

            if (isSulfur) {
                return when {
                    tone < 0.1 -> rock.getValue(SulfurousRockTone.Rust)
                    tone < 0.35 -> rock.getValue(SulfurousRockTone.Orange)
                    tone < 0.6 -> sulfur.getValue(SulfurTone.Golden)
                    tone < 1.0 -> sulfur.getValue(SulfurTone.Lemon)
                    else -> sulfur.getValue(SulfurTone.Pale)
                }
            }

            return when {
                tone < 0.0 -> rock.getValue(SulfurousRockTone.Rust)
                tone < 0.25 -> rock.getValue(SulfurousRockTone.Ochre)
                tone < 1.15 -> rock.getValue(SulfurousRockTone.Grey)
                else -> sulfur.getValue(SulfurTone.Pale)
            }
        }

        private fun growShoreCrystals() = terrain.forEachColumn { x, z ->
            if (lake.distanceFromShore(x, z) !in 0.0..CRUST_WIDTH || random.nextInt(SHORE_CRYSTAL_INTERVAL) != 0) {
                return@forEachColumn
            }

            var y = groundHeight(x, z)
                ?: return@forEachColumn

            while (isSulfur(level.getBlockState(move(x, y + 1, z)))) {
                y++
            }

            if (isSulfur(level.getBlockState(move(x, y, z))) && level.getBlockState(move(x, y + 1, z)).isAir) {
                level.setBlock(position, sulfurCrystals, UPDATE_CLIENTS)
            }
        }

        private fun isSulfur(state: BlockState) = state.`is`(Eln2SulfurSprings.NATIVE_SULFUR.get())

        /**
         * Removes the trees and plants where the tunnel comes to the surface.
         * */
        private fun clearEntrance() = terrain.forEachColumn { x, z ->
            val height = terrain.height(x, z)
                ?: return@forEachColumn

            val ground = height - origin.y

            if (cave[x, ground, z] != null && lake.distanceFromShore(x, z) > 0.0) {
                clearPlants(x, ground + 1, z)
            }
        }

        private fun clearPlants(x: Int, bottom: Int, z: Int) {
            for (y in bottom until bottom + TREE_HEIGHT) {
                val state = level.getBlockState(move(x, y, z))

                if (isTree(state) || !state.isAir && !state.isSolid && state.fluidState.isEmpty) {
                    level.setBlock(position, air, UPDATE_CLIENTS)
                }
            }
        }

        private fun placeCells() = cave.cells.long2ObjectEntrySet().forEach { entry ->
            val x = BlockPos.getX(entry.longKey)
            val y = BlockPos.getY(entry.longKey)
            val z = BlockPos.getZ(entry.longKey)
            val existing = level.getBlockState(move(x, y, z))

            when (entry.value) {
                SulfurSpringCell.Air -> {
                    if (!existing.isAir) {
                        level.setBlock(position, caveAir, UPDATE_CLIENTS)
                    }
                }

                SulfurSpringCell.Acid -> level.setBlock(position, acid, UPDATE_CLIENTS)
                SulfurSpringCell.Basin -> level.setBlock(position, material(x, y, z), UPDATE_CLIENTS)
                else -> {
                    if (existing.isSolid && !isTree(existing) || !existing.fluidState.isEmpty) {
                        level.setBlock(position, material(x, y, z), UPDATE_CLIENTS)
                    }
                }
            }
        }

        private fun material(x: Int, y: Int, z: Int): BlockState {
            if (y == 0) {
                val shore = shoreMaterial(x, z, lake.distanceFromShore(x, z).coerceAtLeast(0.0))

                if (shore != null) {
                    return shore
                }
            }

            val vein = noise.getValue(x * VEIN_SCALE, y * VEIN_SCALE, z * VEIN_SCALE)
            val depth = (y.toDouble() / cave.floor).coerceIn(0.0, 1.0)
            val threshold = SULFUR_THRESHOLD_TOP + (SULFUR_THRESHOLD_BOTTOM - SULFUR_THRESHOLD_TOP) * depth
            val richness = vein - threshold + random.triangle(0.0, VEIN_SCATTER)

            return when {
                vein < CALCITE_THRESHOLD -> calcite
                richness > PALE_RICHNESS -> sulfur.getValue(SulfurTone.Pale)
                richness > LEMON_RICHNESS -> sulfur.getValue(SulfurTone.Lemon)
                richness > 0.0 -> sulfur.getValue(SulfurTone.Golden)
                richness > ORANGE_RICHNESS -> rock.getValue(SulfurousRockTone.Orange)
                richness > RUST_RICHNESS -> rock.getValue(SulfurousRockTone.Rust)
                richness > OCHRE_RICHNESS -> rock.getValue(SulfurousRockTone.Ochre)
                else -> rock.getValue(SulfurousRockTone.Grey)
            }
        }

        private fun placeShoreFumaroles() {
            repeat(SHORE_FUMAROLES) {
                val x = random.nextIntBetweenInclusive(-REACH, REACH)
                val z = random.nextIntBetweenInclusive(-REACH, REACH)
                val ground = groundHeight(x, z)

                if (ground != null && lake.distanceFromShore(x, z) in 1.0..FUMAROLE_DISTANCE &&
                    !level.getBlockState(move(x, ground + 1, z)).isSolid
                ) {
                    set(x, ground, z, fumarole)
                }
            }
        }

        private fun lightTunnel() = cave.path
            .filterIndexed { index, _ -> index % TUNNEL_LIGHT_SPACING == TUNNEL_LIGHT_SPACING - 1 }
            .forEach { placeFlame(it.x, it.y, it.z) }

        private fun placeFlame(x: Int, startY: Int, z: Int) {
            var y = startY

            while (cave[x, y, z] == SulfurSpringCell.Air) {
                y--
            }

            if (cave[x, y, z] != SulfurSpringCell.Acid && level.getBlockState(move(x, y, z)).isSolid) {
                level.setBlock(position, fumarole.setValue(FumaroleBlock.LIT, true), UPDATE_CLIENTS)
            }
        }

        private fun buildFormations() {
            repeat(FORMATIONS) {
                val angle = random.nextDouble() * 2.0 * PI
                val distance = cave.radius * sqrt(random.nextDouble())
                val centerX = (cos(angle) * distance).roundToInt()
                val centerZ = (sin(angle) * distance).roundToInt()
                val space = ceiling(centerX, centerZ) - cave.floor

                if (space < FORMATION_MIN_SPACE) {
                    return@repeat
                }

                val radius = FORMATION_MIN_RADIUS + FORMATION_EXTRA_RADIUS * random.nextDouble()

                if (isInTunnel(centerX, centerZ, radius)) {
                    return@repeat
                }

                when (random.nextInt(FORMATION_KINDS)) {
                    0 -> {
                        val height = space * COLUMN_FRACTION

                        standFormation(SulfurMound(random, radius, height), centerX, centerZ)
                        hangFormation(SulfurMound(random, radius, height), centerX, centerZ)
                    }

                    1 -> {
                        val height = space * MOUND_FRACTION * random.nextDouble() + 1.0

                        standFormation(SulfurMound(random, radius, height), centerX, centerZ)
                    }

                    else -> {
                        val height = space * MOUND_FRACTION * random.nextDouble() + 1.0

                        hangFormation(SulfurMound(random, radius * HANGING_WIDTH, height), centerX, centerZ)
                    }
                }
            }
        }

        private fun ceiling(x: Int, z: Int): Int {
            var y = cave.floor

            while (cave[x, y, z] == SulfurSpringCell.Air) {
                y++
            }

            return y
        }

        private fun isInTunnel(x: Int, z: Int, radius: Double) = cave.path.any {
            it.y < cave.floor + TUNNEL_CLEARANCE_HEIGHT &&
                hypot((it.x - x).toDouble(), (it.z - z).toDouble()) < radius + TUNNEL_CLEARANCE
        }

        private fun standFormation(mound: SulfurMound, centerX: Int, centerZ: Int) {
            mound.forEachColumn { offsetX, offsetZ, height ->
                val x = centerX + offsetX
                val z = centerZ + offsetZ
                var bottom = cave.floor

                while (cave[x, bottom - 1, z] == SulfurSpringCell.Acid) {
                    bottom--
                }

                for (y in bottom until cave.floor + height) {
                    placeFormation(x, y, z)
                }
            }
        }

        private fun hangFormation(mound: SulfurMound, centerX: Int, centerZ: Int) {
            mound.forEachColumn { offsetX, offsetZ, height ->
                val x = centerX + offsetX
                val z = centerZ + offsetZ
                val top = ceiling(x, z) - 1

                for (y in top downTo (top - height + 1).coerceAtLeast(cave.floor)) {
                    placeFormation(x, y, z)
                }
            }
        }

        private fun placeFormation(x: Int, y: Int, z: Int) {
            val cell = cave[x, y, z]

            if (cell == SulfurSpringCell.Air || cell == SulfurSpringCell.Acid) {
                set(x, y, z, material(x, y, z))
            }
        }

        private fun decorateCave() {
            cave.cells.long2ObjectEntrySet()
                .filter { it.value == SulfurSpringCell.Air }
                .map { BlockPos.of(it.longKey) }
                .filter { level.getBlockState(move(it.x, it.y, it.z)).isAir }
                .forEach { cell ->
                    if (cell.y == cave.floor && random.nextInt(FLOOR_FLAME_INTERVAL) == 0) {
                        placeFlame(cell.x, cell.y, cell.z)
                    }
                    else if (cell.y < CRYSTAL_MAX_HEIGHT) {
                        placeCrystals(cell)
                    }
                }
        }

        private fun placeCrystals(cell: BlockPos) {
            val cluster = noise.getValue(cell.x * CRYSTAL_SCALE, cell.y * CRYSTAL_SCALE, cell.z * CRYSTAL_SCALE)

            if (cluster < CRYSTAL_THRESHOLD || random.nextInt(CRYSTAL_INTERVAL) != 0) {
                return
            }

            val direction = Direction.getRandom(random)
            val support = cell.relative(direction.opposite)

            if (cave[support.x, support.y, support.z] == null) {
                return
            }

            val supportState = level.getBlockState(move(support.x, support.y, support.z))

            if (!supportState.isFaceSturdy(level, position, direction)) {
                return
            }

            val crystals = if (isSulfur(supportState)) {
                sulfurCrystals
            }
            else {
                gypsumCrystals
            }

            if (level.getBlockState(move(cell.x, cell.y, cell.z)).isAir) {
                level.setBlock(position, crystals.setValue(AmethystClusterBlock.FACING, direction), UPDATE_CLIENTS)
            }
        }
    }

    companion object {
        /**
         * A feature may only change the chunk it is in and the chunks around it, and this one starts in the middle of its chunk.
         * */
        const val REACH = 22

        private const val SIZE = 2 * REACH + 1
        private const val UPDATE_CLIENTS = Block.UPDATE_CLIENTS

        private const val CLEARANCE_BELOW = 10
        private const val SHORE_WIDTH = 2.5
        private const val MAX_HEIGHT_DIFFERENCE = 6
        private const val ENTRANCE_CANDIDATES = 16
        private const val PREFERRED_ENTRANCE_HEIGHT = 2
        private const val MAX_ENTRANCE_DIFFERENCE = 5

        private const val BANK_WIDTH = 11.0
        private const val CRUST_WIDTH = 10.0
        private const val PALE_END = 0.08
        private const val LEMON_END = 0.24
        private const val GOLDEN_END = 0.33
        private const val ORANGE_END = 0.5
        private const val RUST_END = 0.66
        private const val OCHRE_END = 0.8
        private const val GREY_END = 0.95
        private const val DIRT_INTERVAL = 3
        private const val SHORE_SCALE = 0.16
        private const val SHORE_ROUGHNESS = 0.22
        private const val SHORE_SCATTER = 0.07
        private const val SHORE_CRYSTAL_INTERVAL = 14
        private const val TREE_HEIGHT = 32
        private const val SHORE_FUMAROLES = 40
        private const val FUMAROLE_DISTANCE = 4.0

        private val OUTCROPS = 8..13
        private const val OUTCROP_MIN_RADIUS = 1.4
        private const val OUTCROP_EXTRA_RADIUS = 2.2
        private const val OUTCROP_MIN_SLOPE = 0.6
        private const val OUTCROP_EXTRA_SLOPE = 0.6
        private const val OUTCROP_START = -1.0
        private const val OUTCROP_SPREAD = 11.0
        private const val OUTCROP_SCALE = 0.3
        private const val OUTCROP_ROUGHNESS = 0.3
        private const val OUTCROP_SCATTER = 0.12
        private const val SULFUR_OUTCROP_SHARE = 0.6
        private const val CHIMNEY_INTERVAL = 2
        private const val ENTRANCE_DEPTH = -6
        private const val ENTRANCE_CLEARANCE = 4.0

        private const val VEIN_SCALE = 0.12
        private const val VEIN_SCATTER = 0.08
        private const val SULFUR_THRESHOLD_TOP = 0.55
        private const val SULFUR_THRESHOLD_BOTTOM = 0.05
        private const val CALCITE_THRESHOLD = -0.55
        private const val PALE_RICHNESS = 0.5
        private const val LEMON_RICHNESS = 0.14
        private const val ORANGE_RICHNESS = -0.14
        private const val RUST_RICHNESS = -0.28
        private const val OCHRE_RICHNESS = -0.42

        private const val FORMATIONS = 14
        private const val FORMATION_KINDS = 3
        private const val FORMATION_MIN_SPACE = 5
        private const val FORMATION_MIN_RADIUS = 1.0
        private const val FORMATION_EXTRA_RADIUS = 1.4
        private const val COLUMN_FRACTION = 0.62
        private const val MOUND_FRACTION = 0.5
        private const val HANGING_WIDTH = 0.8
        private const val TUNNEL_CLEARANCE = 3.0
        private const val TUNNEL_CLEARANCE_HEIGHT = 8

        private const val TUNNEL_LIGHT_SPACING = 12
        private const val FLOOR_FLAME_INTERVAL = 14
        private const val CRYSTAL_SCALE = 0.17
        private const val CRYSTAL_THRESHOLD = 0.2
        private const val CRYSTAL_INTERVAL = 2
        private const val CRYSTAL_MAX_HEIGHT = -8

        private fun isTree(state: BlockState) = state.`is`(BlockTags.LOGS) || state.`is`(BlockTags.LEAVES)
    }
}

//#endregion
