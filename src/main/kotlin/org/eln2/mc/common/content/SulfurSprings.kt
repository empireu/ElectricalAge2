package org.eln2.mc.common.content

import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.tags.BlockTags
import net.minecraft.util.Mth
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
import net.minecraft.world.level.levelgen.XoroshiroRandomSource
import net.minecraft.world.level.levelgen.feature.Feature
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration
import net.minecraft.world.level.levelgen.synth.SimplexNoise
import net.minecraft.world.level.material.MapColor
import org.eln2.mc.LOG
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.world.Eln2SulfurSprings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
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

fun interface SulfurGround {
    /**
     * The height of the ground relative to the middle of the spring, or null if there is a liquid on it.
     * */
    fun height(x: Int, z: Int): Int?
}

enum class SulfurSurfaceKind {
    Lake,
    Ponds,
    Vents
}

enum class SulfurDescent {
    Spiral,
    Slope,
    Chasm
}

enum class SulfurCaveShape {
    Hall,
    Grottos,
    Gallery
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

private fun RandomSource.nextDouble(minimum: Double, maximum: Double) = minimum + (maximum - minimum) * nextDouble()

private fun RandomSource.nextInt(range: IntRange) = nextIntBetweenInclusive(range.first, range.last)

private fun interpolate(start: Double, end: Double, progress: Double) = start + (end - start) * progress

class SulfurOutline(random: RandomSource, val centerX: Int, val centerZ: Int, val radius: Double) {
    private val phases = DoubleArray(WAVES.size) { random.nextDouble() * 2.0 * PI }

    val reach = radius * MAX_FACTOR

    fun shoreRadius(angle: Double): Double {
        var factor = 1.0

        WAVES.forEachIndexed { index, (count, amplitude) ->
            factor += amplitude * sin(count * angle + phases[index])
        }

        return radius * factor
    }

    private fun shoreRadius(x: Int, z: Int) =
        shoreRadius(atan2((z - centerZ).toDouble(), (x - centerX).toDouble()))

    private fun distanceFromCenter(x: Int, z: Int) = hypot((x - centerX).toDouble(), (z - centerZ).toDouble())

    /**
     * The distance from the shore, which is negative inside.
     * */
    fun distanceFromShore(x: Int, z: Int) = distanceFromCenter(x, z) - shoreRadius(x, z)

    fun fraction(x: Int, z: Int) = distanceFromCenter(x, z) / shoreRadius(x, z)

    companion object {
        const val MAX_FACTOR = 1.27

        private val WAVES = listOf(2 to 0.14, 3 to 0.08, 5 to 0.05)
    }
}

/**
 * A pool of acid on the surface, or a dry vent if [maxDepth] is zero.
 * */
class SulfurPool(val outline: SulfurOutline, val maxDepth: Int, val level: Int) {
    val isDry get() = maxDepth == 0

    fun depth(x: Int, z: Int): Int {
        if (isDry || outline.distanceFromShore(x, z) >= 0.0) {
            return 0
        }

        val fraction = outline.fraction(x, z)

        return 1 + ((maxDepth - 1) * (1.0 - fraction * fraction)).roundToInt()
    }

    fun bankHeight(x: Int, z: Int): Int {
        val distance = outline.distanceFromShore(x, z)

        if (isDry || distance > BANK_WIDTH) {
            return Int.MAX_VALUE
        }

        return level + floor(distance * BANK_SLOPE).toInt().coerceAtLeast(0)
    }

    companion object {
        private const val BANK_WIDTH = 11.0
        private const val BANK_SLOPE = 0.75
    }
}

class SulfurSurface(val kind: SulfurSurfaceKind, val pools: List<SulfurPool>, val chasm: SulfurOutline?) {
    val outlines = pools.map { it.outline } + listOfNotNull(chasm)

    fun distanceFromShore(x: Int, z: Int) = outlines.minOf { it.distanceFromShore(x, z) }

    fun depth(x: Int, z: Int) = pools.maxOfOrNull { it.depth(x, z) } ?: 0

    fun bankHeight(x: Int, z: Int) = pools.minOfOrNull { it.bankHeight(x, z) } ?: Int.MAX_VALUE
}

private class SulfurSurfaceBuilder(private val random: RandomSource, private val ground: SulfurGround) {
    private val pools = ArrayList<SulfurPool>()

    fun createLake(radius: Int): SulfurSurface? {
        val depth = (MIN_LAKE_DEPTH + radius / LAKE_RADIUS_PER_DEPTH).coerceAtMost(SulfurSurfaces.MAX_DEPTH)

        pools.add(fillPool(SulfurOutline(random, 0, 0, radius.toDouble()), depth) ?: return null)

        repeat(random.nextInt(LAKE_POND_ATTEMPTS + 1)) {
            addPond(LAKE_POND_RADIUS, SulfurSurfaces.lakeTunnelDistance(radius) - SulfurSurfaces.TUNNEL_CLEARANCE)
        }

        return SulfurSurface(SulfurSurfaceKind.Lake, pools, null)
    }

    fun createPonds(): SulfurSurface? {
        val count = random.nextInt(PONDS)
        var pondAttempts = 0

        while (pools.size < count && pondAttempts++ < POND_ATTEMPTS) {
            addPond(POND_RADIUS, SulfurSurfaces.POND_TUNNEL_DISTANCE - SulfurSurfaces.TUNNEL_CLEARANCE)
        }

        if (pools.size < PONDS.first) {
            return null
        }

        return SulfurSurface(SulfurSurfaceKind.Ponds, pools, null)
    }

    fun createVents(chasmRadius: Double?): SulfurSurface {
        val chasm = chasmRadius?.let { SulfurOutline(random, 0, 0, it) }
        val count = random.nextInt(VENTS)
        var ventAttempts = 0

        while (pools.size < count && ventAttempts++ < VENT_ATTEMPTS) {
            val outline = randomOutline(VENT_RADIUS, VENT_DISTANCE)

            if (isFree(outline, VENT_GAP) && (chasm == null || gap(outline, chasm) > VENT_GAP)) {
                pools.add(SulfurPool(outline, 0, 0))
            }
        }

        return SulfurSurface(SulfurSurfaceKind.Vents, pools, chasm)
    }

    private fun addPond(radius: ClosedRange<Double>, maxDistance: Double) {
        val outline = randomOutline(radius, maxDistance)

        if (!isFree(outline, POND_GAP)) {
            return
        }

        val pond = fillPool(outline, random.nextInt(POND_DEPTH))
            ?: return

        if (pools.all { abs(it.level - pond.level) <= gap(it.outline, outline) * MAX_POND_STEP }) {
            pools.add(pond)
        }
    }

    private fun randomOutline(radius: ClosedRange<Double>, maxDistance: Double): SulfurOutline {
        val size = random.nextDouble(radius.start, radius.endInclusive)
        val angle = random.nextDouble() * 2.0 * PI
        val distance = (maxDistance - size * SulfurOutline.MAX_FACTOR).coerceAtLeast(0.0) * random.nextDouble().pow(0.7)

        return SulfurOutline(random, (cos(angle) * distance).roundToInt(), (sin(angle) * distance).roundToInt(), size)
    }

    private fun gap(first: SulfurOutline, second: SulfurOutline) =
        hypot((first.centerX - second.centerX).toDouble(), (first.centerZ - second.centerZ).toDouble()) -
            first.reach - second.reach

    private fun isFree(outline: SulfurOutline, minGap: Double) = pools.all { gap(it.outline, outline) > minGap }

    private fun fillPool(outline: SulfurOutline, depth: Int): SulfurPool? {
        val extent = ceil(outline.reach + SHORE_WIDTH).toInt()
        var lowest = Int.MAX_VALUE
        var highest = Int.MIN_VALUE

        for (x in outline.centerX - extent..outline.centerX + extent) {
            for (z in outline.centerZ - extent..outline.centerZ + extent) {
                if (outline.distanceFromShore(x, z) <= SHORE_WIDTH) {
                    val height = ground.height(x, z)
                        ?: return null

                    lowest = minOf(lowest, height)
                    highest = maxOf(highest, height)
                }
            }
        }

        return if (highest - lowest > MAX_HEIGHT_DIFFERENCE) {
            null
        }
        else {
            SulfurPool(outline, depth, lowest)
        }
    }

    companion object {
        private const val SHORE_WIDTH = 2.5
        private const val MAX_HEIGHT_DIFFERENCE = 6

        private const val MIN_LAKE_DEPTH = 2
        private const val LAKE_RADIUS_PER_DEPTH = 4
        private const val LAKE_POND_ATTEMPTS = 3
        private val LAKE_POND_RADIUS = 1.4..2.2

        private val PONDS = 3..6
        private val POND_RADIUS = 1.6..3.8
        private val POND_DEPTH = 1..3
        private const val POND_ATTEMPTS = 24
        private const val POND_GAP = 2.0
        private const val MAX_POND_STEP = 0.6

        private val VENTS = 4..8
        private val VENT_RADIUS = 0.9..2.4
        private const val VENT_DISTANCE = 17.0
        private const val VENT_ATTEMPTS = 24
        private const val VENT_GAP = 1.5
    }
}

object SulfurSurfaces {
    val LAKE_RADIUS = 3..9
    const val MAX_DEPTH = 4
    const val POND_TUNNEL_DISTANCE = 17.0

    const val TUNNEL_CLEARANCE = 5.4

    private const val MIN_TUNNEL_DISTANCE = 13.0

    fun lakeTunnelDistance(radius: Int) =
        max(MIN_TUNNEL_DISTANCE, radius * SulfurOutline.MAX_FACTOR + TUNNEL_CLEARANCE)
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

class SulfurTunnelPoint(val x: Double, val floor: Double, val z: Double, val radius: Double) {
    val centerY get() = floor + radius
    val position: BlockPos get() = BlockPos.containing(x, centerY, z)
}

class SulfurChamber(
    val centerX: Double,
    val centerZ: Double,
    val floor: Int,
    val radius: Double,
    val halfHeight: Double,
    val poolSize: Double
)

class SulfurEntrance(val angle: Double, val distance: Double, val height: Int)

class SulfurCave(
    private val random: RandomSource,
    private val surface: SulfurSurface,
    private val entrance: SulfurEntrance,
    val descent: SulfurDescent,
    val shape: SulfurCaveShape,
    private val radius: Int,
    depth: Int
) {
    val floor = -depth
    val cells = Long2ObjectOpenHashMap<SulfurSpringCell>()

    /**
     * The way from the entrance to the first chamber.
     * */
    val path: List<SulfurTunnelPoint>
    val chambers: List<SulfurChamber>
    val connections: List<SulfurTunnelPoint>

    private val entryChamber: SulfurChamber
    private val noise = SimplexNoise(random)
    private val winding = if (random.nextBoolean()) {
        1.0
    }
    else {
        -1.0
    }

    init {
        val turns = when (descent) {
            SulfurDescent.Spiral -> turns(entrance.distance, random.nextDouble(MIN_SPIRAL_SLOPE, MAX_SPIRAL_SLOPE))
            SulfurDescent.Slope -> 0.5
            SulfurDescent.Chasm -> turns(entrance.distance, CHASM_SLOPE)
        }

        val endAngle = entrance.angle + winding * 2.0 * PI * turns

        chambers = createChambers(endAngle)
        entryChamber = if (shape == SulfurCaveShape.Gallery && descent != SulfurDescent.Spiral) {
            chambers[chambers.size / 2]
        }
        else {
            chambers.first()
        }
        connections = connectChambers()
        path = if (descent == SulfurDescent.Slope) {
            slopePath(endAngle)
        }
        else {
            windingPath(turns, endAngle)
        }

        fillPools()

        for (tunnel in listOf(path, connections)) {
            tunnel.forEach(::carveTunnel)
            tunnel.forEach(::supportTunnel)
        }

        if (descent != SulfurDescent.Chasm && random.nextDouble() < OPEN_ENTRANCE_SHARE) {
            openEntrance()
        }

        surface.chasm?.let(::carveChasm)
        chambers.forEach(::carveChamber)
        chambers.forEach(::fillPool)
        cover()
    }

    operator fun get(x: Int, y: Int, z: Int): SulfurSpringCell? = cells.get(BlockPos.asLong(x, y, z))

    private operator fun get(position: BlockPos) = cells.get(position.asLong())

    private fun canStand(position: BlockPos): Boolean {
        val ground = this[position.below()]

        return this[position] == SulfurSpringCell.Air && this[position.above()] == SulfurSpringCell.Air &&
            ground != SulfurSpringCell.Air && ground != SulfurSpringCell.Acid
    }

    /**
     * Checks that the player can walk from the entrance into every chamber without touching the acid.
     * */
    fun isAccessible(): Boolean {
        var start = path.first().position

        while (this[start.below()] == SulfurSpringCell.Air) {
            start = start.below()
        }

        val visited = hashSetOf(start)
        val queue = ArrayDeque(visited)
        val missing = chambers.toMutableSet()

        while (queue.isNotEmpty() && missing.isNotEmpty()) {
            val position = queue.removeFirst()

            missing.removeIf {
                position.y == it.floor && hypot(position.x - it.centerX, position.z - it.centerZ) < it.radius
            }

            Direction.Plane.HORIZONTAL.forEach { direction ->
                for (step in -1..1) {
                    val next = position.relative(direction).above(step)

                    if (next !in visited && canStand(next)) {
                        visited.add(next)
                        queue.add(next)
                    }
                }
            }
        }

        return missing.isEmpty()
    }

    private fun setIfAbsent(x: Int, y: Int, z: Int, cell: SulfurSpringCell) {
        cells.putIfAbsent(BlockPos.asLong(x, y, z), cell)
    }

    private fun turns(distance: Double, slope: Double) =
        ((entrance.height - floor) / (slope * 2.0 * PI * distance)).coerceAtLeast(MIN_TURNS)

    private fun createChambers(angle: Double) = when (shape) {
        SulfurCaveShape.Hall -> listOf(createHall(angle))
        SulfurCaveShape.Grottos -> createGrottos(angle)
        SulfurCaveShape.Gallery -> createGallery(angle)
    }

    private fun createHall(angle: Double): SulfurChamber {
        val isMoved = descent == SulfurDescent.Slope

        val distance = if (isMoved) {
            SLOPE_CAVE_DISTANCE
        }
        else {
            0.0
        }

        val hallRadius = if (isMoved) {
            radius.toDouble().coerceAtMost(MAX_SLOPE_HALL_RADIUS)
        }
        else {
            radius.toDouble()
        }

        return SulfurChamber(
            cos(angle) * distance,
            sin(angle) * distance,
            floor,
            hallRadius,
            halfHeight = random.nextDouble(MIN_HALL_HEIGHT, maxHalfHeight(MAX_HALL_HEIGHT)),
            poolSize = random.nextDouble(MIN_HALL_POOL, MAX_HALL_POOL)
        )
    }

    private fun maxHalfHeight(limit: Double) =
        ((-SulfurSurfaces.MAX_DEPTH - ROOF_THICKNESS - floor - CHAMBER_CENTER) / MAX_CHAMBER_FACTOR).coerceAtMost(limit)

    private fun createGrottos(angle: Double): List<SulfurChamber> {
        val count = random.nextInt(GROTTOS)
        val chambers = ArrayList<SulfurChamber>()

        surface.chasm?.let {
            chambers.add(
                SulfurChamber(
                    0.0, 0.0, floor, it.radius + CHASM_GROTTO_EXTRA, MIN_GROTTO_HEIGHT, MAX_GROTTO_POOL
                )
            )
        }

        repeat(count) {
            val grottoAngle = angle + winding * 2.0 * PI * it / (count + GROTTO_GAP)
            val distance = random.nextDouble(MIN_GROTTO_DISTANCE, MAX_GROTTO_DISTANCE)

            val rise = if (it == 0) {
                0
            }
            else {
                random.nextInt(MAX_GROTTO_RISE + 1)
            }

            val poolSize = if (random.nextDouble() < GROTTO_POOL_SHARE) {
                random.nextDouble(MIN_GROTTO_POOL, MAX_GROTTO_POOL)
            }
            else {
                0.0
            }

            chambers.add(
                SulfurChamber(
                    cos(grottoAngle) * distance,
                    sin(grottoAngle) * distance,
                    floor + rise,
                    random.nextDouble(MIN_GROTTO_RADIUS, MAX_GROTTO_RADIUS),
                    random.nextDouble(MIN_GROTTO_HEIGHT, MAX_GROTTO_HEIGHT),
                    poolSize
                )
            )
        }

        return chambers
    }

    private fun createGallery(angle: Double): List<SulfurChamber> {
        val bend = GALLERY_BEND * random.nextDouble(-1.0, 1.0)
        val isMoved = descent == SulfurDescent.Slope

        val axis = if (descent == SulfurDescent.Spiral) {
            angle
        }
        else {
            angle + PI / 2.0
        }

        val center = if (isMoved) {
            SLOPE_CAVE_DISTANCE
        }
        else {
            0.0
        }

        val length = if (isMoved) {
            SLOPE_GALLERY_DISTANCE
        }
        else {
            GALLERY_DISTANCE
        }

        return (0 until GALLERY_CHAMBERS).map {
            val along = length * (1.0 - 2.0 * it / (GALLERY_CHAMBERS - 1))
            val aside = bend * sin(PI * along / length)

            SulfurChamber(
                cos(angle) * center + cos(axis) * along - sin(axis) * aside,
                sin(angle) * center + sin(axis) * along + cos(axis) * aside,
                floor,
                random.nextDouble(MIN_GALLERY_RADIUS, MAX_GALLERY_RADIUS),
                random.nextDouble(MIN_GALLERY_HEIGHT, maxHalfHeight(MAX_GALLERY_HEIGHT)),
                random.nextDouble(MIN_GROTTO_POOL, 1.0)
            )
        }
    }

    private fun connectChambers(): List<SulfurTunnelPoint> {
        val isStar = shape == SulfurCaveShape.Grottos && surface.chasm != null

        val pairs = if (isStar) {
            chambers.drop(1).map { chambers.first() to it }
        }
        else {
            chambers.zipWithNext()
        }

        val inset = if (shape == SulfurCaveShape.Gallery) {
            0.0
        }
        else {
            CONNECTION_INSET
        }

        return pairs.flatMap { (first, second) ->
            val distance = hypot(second.centerX - first.centerX, second.centerZ - first.centerZ)
            val start = inset * first.radius / distance
            val end = 1.0 - inset * second.radius / distance
            val steps = ceil(distance * STEPS_PER_BLOCK).toInt()

            (0..steps).map {
                val progress = it.toDouble() / steps
                val position = interpolate(start, end, progress)

                SulfurTunnelPoint(
                    interpolate(first.centerX, second.centerX, position),
                    interpolate(first.floor.toDouble(), second.floor.toDouble(), progress),
                    interpolate(first.centerZ, second.centerZ, position),
                    CONNECTION_RADIUS
                )
            }
        }
    }

    private fun windingPath(turns: Double, endAngle: Double): List<SulfurTunnelPoint> {
        val exitFraction = if (shape == SulfurCaveShape.Hall) {
            HALL_EXIT_FRACTION
        }
        else {
            EXIT_FRACTION
        }

        val exitX = entryChamber.centerX + cos(endAngle) * entryChamber.radius * exitFraction
        val exitZ = entryChamber.centerZ + sin(endAngle) * entryChamber.radius * exitFraction
        val steps = ceil(turns * 2.0 * PI * entrance.distance * STEPS_PER_BLOCK).toInt()

        return (0..steps).map { step ->
            val progress = step.toDouble() / steps
            val angle = entrance.angle + winding * 2.0 * PI * turns * progress
            val inward = ((progress - INWARD_START) / (1.0 - INWARD_START)).coerceIn(0.0, 1.0)
            val distance = surface.chasm?.let { it.shoreRadius(angle) + CHASM_PATH_DISTANCE } ?: entrance.distance

            val roughness = noise.getValue(
                cos(angle) * TUNNEL_NOISE_SCALE, progress * TUNNEL_NOISE_LENGTH, sin(angle) * TUNNEL_NOISE_SCALE
            )

            SulfurTunnelPoint(
                interpolate(cos(angle) * distance, exitX, inward),
                interpolate(entrance.height.toDouble(), floor.toDouble(), progress.pow(DESCENT_EXPONENT)),
                interpolate(sin(angle) * distance, exitZ, inward),
                TUNNEL_RADIUS + TUNNEL_ROUGHNESS * roughness
            )
        }
    }

    private fun slopePath(endAngle: Double): List<SulfurTunnelPoint> {
        val startX = cos(entrance.angle) * entrance.distance
        val startZ = sin(entrance.angle) * entrance.distance
        val exitX = entryChamber.centerX + cos(endAngle) * entryChamber.radius * EXIT_FRACTION
        val exitZ = entryChamber.centerZ + sin(endAngle) * entryChamber.radius * EXIT_FRACTION
        val bend = winding * random.nextDouble(MIN_SLOPE_BEND, MAX_SLOPE_BEND)
        val steps = ceil(hypot(exitX - startX, exitZ - startZ) * 2.0 * STEPS_PER_BLOCK).toInt()

        return (0..steps).map { step ->
            val progress = step.toDouble() / steps
            val aside = bend * sin(2.0 * PI * progress)
            val mouth = (1.0 - progress / MOUTH_LENGTH).coerceAtLeast(0.0)

            SulfurTunnelPoint(
                interpolate(startX, exitX, progress) - sin(entrance.angle) * aside,
                interpolate(entrance.height.toDouble(), floor.toDouble(), progress),
                interpolate(startZ, exitZ, progress) + cos(entrance.angle) * aside,
                TUNNEL_RADIUS + MOUTH_EXTRA_RADIUS * mouth
            )
        }
    }

    private fun fillPools() = surface.pools.filter { !it.isDry }.forEach { pool ->
        val outline = pool.outline
        val extent = ceil(outline.reach).toInt() + BASIN_WIDTH + 1

        for (x in outline.centerX - extent..outline.centerX + extent) {
            for (z in outline.centerZ - extent..outline.centerZ + extent) {
                val depth = pool.depth(x, z)

                for (y in pool.level downTo pool.level + 1 - depth) {
                    setIfAbsent(x, y, z, SulfurSpringCell.Acid)
                }

                if (outline.distanceFromShore(x, z) <= BASIN_WIDTH) {
                    for (y in pool.level - depth downTo pool.level - pool.maxDepth - 1) {
                        setIfAbsent(x, y, z, SulfurSpringCell.Basin)
                    }
                }
            }
        }
    }

    private fun carveTunnel(point: SulfurTunnelPoint) {
        val reach = ceil(point.radius).toInt()
        val center = point.position

        for (x in center.x - reach..center.x + reach) {
            for (y in (center.y - reach).coerceAtLeast(floor)..center.y + reach) {
                for (z in center.z - reach..center.z + reach) {
                    val distanceX = x + 0.5 - point.x
                    val distanceY = y + 0.5 - point.centerY
                    val distanceZ = z + 0.5 - point.z
                    val distanceSquared = distanceX * distanceX + distanceY * distanceY + distanceZ * distanceZ

                    if (distanceSquared <= point.radius * point.radius) {
                        setIfAbsent(x, y, z, SulfurSpringCell.Air)
                    }
                }
            }
        }
    }

    /**
     * Keeps a floor below the tunnel, also where it runs along the wall of a cave.
     * */
    private fun supportTunnel(point: SulfurTunnelPoint) {
        val radius = point.radius * SUPPORT_FRACTION
        val reach = ceil(radius).toInt()
        val center = BlockPos.containing(point.x, point.floor, point.z)

        for (x in center.x - reach..center.x + reach) {
            for (z in center.z - reach..center.z + reach) {
                if (hypot(x + 0.5 - point.x, z + 0.5 - point.z) > radius) {
                    continue
                }

                for (y in center.y - SUPPORT_THICKNESS..center.y) {
                    setIfAbsent(x, y, z, SulfurSpringCell.Basin)
                }
            }
        }
    }

    private fun openEntrance() = path.takeWhile { it.floor > entrance.height - OPEN_DEPTH }.forEach { point ->
        val radius = point.radius * OPEN_WIDTH
        val reach = ceil(radius).toInt()
        val center = point.position

        for (x in center.x - reach..center.x + reach) {
            for (z in center.z - reach..center.z + reach) {
                if (hypot(x + 0.5 - point.x, z + 0.5 - point.z) <= radius) {
                    for (y in center.y..entrance.height + OPEN_HEIGHT) {
                        setIfAbsent(x, y, z, SulfurSpringCell.Air)
                    }
                }
            }
        }
    }

    private fun carveChasm(outline: SulfurOutline) {
        val extent = ceil(outline.reach).toInt()

        for (x in -extent..extent) {
            for (z in -extent..extent) {
                for (y in floor..entrance.height + OPEN_HEIGHT) {
                    val roughness = noise.getValue(x * CHASM_SCALE, y * CHASM_SCALE, z * CHASM_SCALE)

                    if (outline.distanceFromShore(x, z) < CHASM_ROUGHNESS * roughness) {
                        setIfAbsent(x, y, z, SulfurSpringCell.Air)
                    }
                }
            }
        }
    }

    private fun carveChamber(chamber: SulfurChamber) {
        val extent = ceil(chamber.radius * MAX_CHAMBER_FACTOR).toInt()
        val height = ceil(chamber.halfHeight * MAX_CHAMBER_FACTOR).toInt()
        val centerX = chamber.centerX.roundToInt()
        val centerZ = chamber.centerZ.roundToInt()

        for (x in centerX - extent..centerX + extent) {
            for (z in centerZ - extent..centerZ + extent) {
                for (y in chamber.floor..chamber.floor + CHAMBER_CENTER + height) {
                    val offsetX = x - chamber.centerX
                    val offsetZ = z - chamber.centerZ
                    val horizontal = (offsetX * offsetX + offsetZ * offsetZ) / (chamber.radius * chamber.radius)
                    val vertical = (y - chamber.floor - CHAMBER_CENTER) / chamber.halfHeight
                    val roughness = noise.getValue(x * CHAMBER_SCALE, y * CHAMBER_SCALE, z * CHAMBER_SCALE)

                    if (horizontal + vertical * vertical < 1.0 + CHAMBER_ROUGHNESS * roughness) {
                        setIfAbsent(x, y, z, SulfurSpringCell.Air)
                    }
                }
            }
        }
    }

    private fun fillPool(chamber: SulfurChamber) {
        if (chamber.poolSize == 0.0) {
            return
        }

        val extent = ceil(chamber.radius).toInt()
        val centerX = chamber.centerX.roundToInt()
        val centerZ = chamber.centerZ.roundToInt()
        val exit = path.last()

        for (x in centerX - extent..centerX + extent) {
            for (z in centerZ - extent..centerZ + extent) {
                if (this[x, chamber.floor, z] != SulfurSpringCell.Air) {
                    continue
                }

                if (hypot(x - exit.x, z - exit.z) < POOL_EXIT_CLEARANCE) {
                    continue
                }

                if (connections.any { hypot(x - it.x, z - it.z) < POOL_CONNECTION_CLEARANCE }) {
                    continue
                }

                val distance = hypot(x - chamber.centerX, z - chamber.centerZ) / chamber.radius
                val roughness = noise.getValue(x * POOL_SCALE, z * POOL_SCALE)
                val shore = chamber.poolSize - distance + POOL_ROUGHNESS * roughness

                if (shore <= 0.0) {
                    continue
                }

                val poolDepth = (1 + (shore * POOL_STEEPNESS).toInt()).coerceAtMost(MAX_POOL_DEPTH)

                for (y in chamber.floor - 1 downTo chamber.floor - poolDepth) {
                    if (isOpenBelow(x, y, z)) {
                        break
                    }

                    setIfAbsent(x, y, z, SulfurSpringCell.Acid)
                }
            }
        }
    }

    private fun isOpenBelow(x: Int, y: Int, z: Int): Boolean {
        val position = BlockPos.asLong(x, y, z)

        return Direction.entries.any {
            it != Direction.UP && cells.get(BlockPos.offset(position, it)) == SulfurSpringCell.Air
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
        val RADIUS = 9..16
        val DEPTH = 20..40
        val SLOPE_DEPTH = 16..19

        private const val BASIN_WIDTH = 2

        private const val CHAMBER_CENTER = 3
        private const val CHAMBER_SCALE = 0.13
        private const val CHAMBER_ROUGHNESS = 0.32
        private const val MAX_CHAMBER_FACTOR = 1.15
        private const val ROOF_THICKNESS = 4

        private const val MIN_HALL_HEIGHT = 5.5
        private const val MAX_HALL_HEIGHT = 10.0
        private const val MIN_HALL_POOL = 0.4
        private const val MAX_HALL_POOL = 0.8
        private const val SLOPE_CAVE_DISTANCE = 7.0
        private const val MAX_SLOPE_HALL_RADIUS = 11.0
        private const val HALL_EXIT_FRACTION = 0.6
        private const val EXIT_FRACTION = 0.3

        private val GROTTOS = 3..5
        private const val GROTTO_GAP = 0.4
        private const val MIN_GROTTO_DISTANCE = 9.0
        private const val MAX_GROTTO_DISTANCE = 12.0
        private const val MIN_GROTTO_RADIUS = 4.5
        private const val MAX_GROTTO_RADIUS = 7.2
        private const val MIN_GROTTO_HEIGHT = 4.0
        private const val MAX_GROTTO_HEIGHT = 5.5
        private const val MAX_GROTTO_RISE = 3
        private const val GROTTO_POOL_SHARE = 0.6
        private const val MIN_GROTTO_POOL = 0.45
        private const val MAX_GROTTO_POOL = 0.75
        private const val CHASM_GROTTO_EXTRA = 2.0

        private const val GALLERY_CHAMBERS = 7
        private const val GALLERY_DISTANCE = 14.0
        private const val SLOPE_GALLERY_DISTANCE = 11.0
        private const val GALLERY_BEND = 6.0
        private const val MIN_GALLERY_RADIUS = 3.8
        private const val MAX_GALLERY_RADIUS = 5.6
        private const val MIN_GALLERY_HEIGHT = 5.0
        private const val MAX_GALLERY_HEIGHT = 9.0

        private const val POOL_SCALE = 0.16
        private const val POOL_ROUGHNESS = 0.3
        private const val POOL_STEEPNESS = 5.0
        private const val POOL_EXIT_CLEARANCE = 4.5
        private const val POOL_CONNECTION_CLEARANCE = 2.8
        private const val MAX_POOL_DEPTH = 3

        private const val CONNECTION_RADIUS = 2.4
        private const val CONNECTION_INSET = 0.3

        private const val STEPS_PER_BLOCK = 4.0
        private const val TUNNEL_RADIUS = 2.5
        private const val TUNNEL_ROUGHNESS = 0.35
        private const val TUNNEL_NOISE_SCALE = 1.5
        private const val TUNNEL_NOISE_LENGTH = 6.0
        private const val SUPPORT_FRACTION = 0.83
        private const val SUPPORT_THICKNESS = 2
        private const val INWARD_START = 0.82
        private const val DESCENT_EXPONENT = 0.85
        private const val MIN_TURNS = 0.35

        private const val MIN_SPIRAL_SLOPE = 0.24
        private const val MAX_SPIRAL_SLOPE = 0.42

        private const val MIN_SLOPE_BEND = 2.0
        private const val MAX_SLOPE_BEND = 5.0
        private const val MOUTH_LENGTH = 0.35
        private const val MOUTH_EXTRA_RADIUS = 1.0

        private const val CHASM_SLOPE = 0.42
        private const val CHASM_SCALE = 0.18
        private const val CHASM_ROUGHNESS = 1.0
        const val CHASM_PATH_DISTANCE = 1.8

        private const val OPEN_ENTRANCE_SHARE = 0.4
        private const val OPEN_DEPTH = 7
        private const val OPEN_HEIGHT = 10
        private const val OPEN_WIDTH = 0.7
    }
}

class SulfurSpringLayout(val surface: SulfurSurface, val cave: SulfurCave) {
    override fun toString() = "${surface.kind} with ${cave.descent} and ${cave.shape}"

    companion object {
        /**
         * How far a spring may reach from its middle.
         * A feature may only change the chunk it is in and the chunks around it, and this one starts in the middle of its chunk.
         * */
        const val REACH = 22

        private const val LAKE_SHARE = 0.45
        private const val POND_SHARE = 0.2
        private const val CHASM_SHARE = 0.4
        private const val SLOPE_SHARE = 0.35

        private const val MIN_CHASM_RADIUS = 3.5
        private const val MAX_CHASM_RADIUS = 6.0
        private const val SLOPE_DISTANCE = 17.0
        private const val MIN_SPIRAL_DISTANCE = 11.0
        private const val MAX_SPIRAL_DISTANCE = 17.0

        private const val CAVE_ATTEMPTS = 8
        private const val DRY_DISTANCE = 8
        private const val EVEN_DISTANCE = 14
        private const val MAX_GROUND_DIFFERENCE = 12
        private const val ENTRANCE_CANDIDATES = 16
        private const val PREFERRED_ENTRANCE_HEIGHT = 1
        private const val MAX_ENTRANCE_DIFFERENCE = 6

        fun create(
            random: RandomSource,
            ground: SulfurGround,
            lakeRadius: Int,
            caveRadius: Int,
            caveDepth: Int
        ): SulfurSpringLayout? {
            val kindSample = random.nextDouble()

            val kind = when {
                kindSample < LAKE_SHARE -> SulfurSurfaceKind.Lake
                kindSample < LAKE_SHARE + POND_SHARE -> SulfurSurfaceKind.Ponds
                else -> SulfurSurfaceKind.Vents
            }

            val descentSample = random.nextDouble()

            val descent = when {
                kind != SulfurSurfaceKind.Vents -> SulfurDescent.Spiral
                descentSample < CHASM_SHARE -> SulfurDescent.Chasm
                descentSample < CHASM_SHARE + SLOPE_SHARE -> SulfurDescent.Slope
                else -> SulfurDescent.Spiral
            }

            val shape = SulfurCaveShape.entries[random.nextInt(SulfurCaveShape.entries.size)]

            if (!isSuitable(ground)) {
                return null
            }

            val builder = SulfurSurfaceBuilder(random, ground)

            val surface = when (kind) {
                SulfurSurfaceKind.Lake -> builder.createLake(lakeRadius)
                SulfurSurfaceKind.Ponds -> builder.createPonds()
                SulfurSurfaceKind.Vents -> builder.createVents(
                    if (descent == SulfurDescent.Chasm) {
                        random.nextDouble(MIN_CHASM_RADIUS, MAX_CHASM_RADIUS)
                    }
                    else {
                        null
                    }
                )
            } ?: return null

            val entranceDistance = when (kind) {
                SulfurSurfaceKind.Lake -> SulfurSurfaces.lakeTunnelDistance(lakeRadius)
                SulfurSurfaceKind.Ponds -> SulfurSurfaces.POND_TUNNEL_DISTANCE
                SulfurSurfaceKind.Vents -> when (descent) {
                    SulfurDescent.Spiral -> random.nextDouble(MIN_SPIRAL_DISTANCE, MAX_SPIRAL_DISTANCE)
                    SulfurDescent.Slope -> SLOPE_DISTANCE
                    SulfurDescent.Chasm -> checkNotNull(surface.chasm).radius + SulfurCave.CHASM_PATH_DISTANCE
                }
            }

            val entrance = findEntrance(random, ground, surface, entranceDistance)
                ?: return null

            val depth = if (descent == SulfurDescent.Slope) {
                random.nextInt(SulfurCave.SLOPE_DEPTH)
            }
            else {
                caveDepth
            }

            repeat(CAVE_ATTEMPTS) {
                val cave = SulfurCave(random, surface, entrance, descent, shape, caveRadius, depth)

                if (cave.isAccessible()) {
                    return SulfurSpringLayout(surface, cave)
                }
            }

            return null
        }

        /**
         * Checks that there is no liquid in the middle and that no ravine or cliff cuts through the spring.
         * */
        private fun isSuitable(ground: SulfurGround): Boolean {
            for (x in -EVEN_DISTANCE..EVEN_DISTANCE) {
                for (z in -EVEN_DISTANCE..EVEN_DISTANCE) {
                    val height = ground.height(x, z)

                    if (height == null) {
                        if (max(abs(x), abs(z)) <= DRY_DISTANCE) {
                            return false
                        }
                    }
                    else if (abs(height) > MAX_GROUND_DIFFERENCE) {
                        return false
                    }
                }
            }

            return true
        }

        private fun findEntrance(
            random: RandomSource,
            ground: SulfurGround,
            surface: SulfurSurface,
            distance: Double
        ): SulfurEntrance? {
            val offset = random.nextDouble() * 2.0 * PI
            val level = surface.pools.filter { !it.isDry }.minOfOrNull { it.level } ?: 0

            return (0 until ENTRANCE_CANDIDATES)
                .mapNotNull {
                    val angle = offset + 2.0 * PI * it / ENTRANCE_CANDIDATES
                    val x = (cos(angle) * distance).roundToInt()
                    val z = (sin(angle) * distance).roundToInt()
                    val height = ground.height(x, z)
                        ?: return@mapNotNull null

                    SulfurEntrance(angle, distance, height.coerceAtMost(surface.bankHeight(x, z)) + 1)
                }
                .filter { abs(it.height - 1 - level - PREFERRED_ENTRANCE_HEIGHT) <= MAX_ENTRANCE_DIFFERENCE }
                .minByOrNull { abs(it.height - 1 - level - PREFERRED_ENTRANCE_HEIGHT) }
        }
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
                rangeCodec(SulfurSurfaces.LAKE_RADIUS).fieldOf("lake_radius").forGetter { it.lakeRadius },
                rangeCodec(SulfurCave.RADIUS).fieldOf("cave_radius").forGetter { it.caveRadius },
                rangeCodec(SulfurCave.DEPTH).fieldOf("cave_depth").forGetter { it.caveDepth }
            ).apply(instance, ::SulfurSpringConfiguration)
        }
    }
}

class SulfurSpring(val origin: BlockPos, val layout: SulfurSpringLayout)

class SulfurSpringFeature : Feature<SulfurSpringConfiguration>(SulfurSpringConfiguration.CODEC) {
    override fun place(context: FeaturePlaceContext<SulfurSpringConfiguration>) =
        createSpring(context.level(), context.random(), ChunkPos(context.origin()), context.config()) != null

    fun createSpring(
        level: WorldGenLevel,
        random: RandomSource,
        chunk: ChunkPos,
        configuration: SulfurSpringConfiguration
    ): SulfurSpring? {
        val terrain = Terrain(level, chunk.getMiddleBlockPosition(0))
        val lakeRadius = configuration.lakeRadius.sample(random)
        val caveRadius = configuration.caveRadius.sample(random)
        val caveDepth = configuration.caveDepth.sample(random)

        if (terrain.origin.y - caveDepth - CLEARANCE_BELOW < level.minBuildHeight) {
            return null
        }

        val layout = SulfurSpringLayout.create(random, terrain, lakeRadius, caveRadius, caveDepth)
            ?: return null

        LOG.debug("Placing a sulfur spring at {}: {}", terrain.origin, layout)
        Builder(level, random, terrain, layout.surface, layout.cave).build()

        return SulfurSpring(terrain.origin, layout)
    }

    /**
     * The ground around the middle of the spring without trees and plants.
     * */
    private class Terrain(private val level: WorldGenLevel, private val center: BlockPos) : SulfurGround {
        private val heights = Array(SIZE * SIZE) { index -> findGround(index % SIZE - REACH, index / SIZE - REACH) }

        val origin: BlockPos = center.atY(heights[columnIndex(0, 0)] ?: level.minBuildHeight)

        override fun height(x: Int, z: Int) = heights[columnIndex(x, z)]?.minus(origin.y)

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

        private fun isGround(state: BlockState) = state.isSolid && !isTree(state) && !state.`is`(Blocks.ICE)
    }

    private class Builder(
        private val level: WorldGenLevel,
        private val random: RandomSource,
        private val terrain: Terrain,
        private val surface: SulfurSurface,
        private val cave: SulfurCave
    ) {
        private val origin = terrain.origin
        private val noise = SimplexNoise(random)
        private val crustWidth = random.nextDouble(MIN_CRUST_WIDTH, MAX_CRUST_WIDTH)
        private val blockSeed = random.nextLong()
        private val blockRandom = XoroshiroRandomSource(blockSeed)
        private val position = BlockPos.MutableBlockPos()

        private val distances = DoubleArray(SIZE * SIZE) {
            surface.distanceFromShore(it % SIZE - REACH, it / SIZE - REACH)
        }

        private val groundHeights = Array(SIZE * SIZE) {
            val x = it % SIZE - REACH
            val z = it / SIZE - REACH

            terrain.height(x, z)?.coerceAtMost(surface.bankHeight(x, z))
        }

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

        private fun randomAt(x: Int, y: Int, z: Int): RandomSource {
            blockRandom.setSeed(blockSeed xor Mth.getSeed(x, y, z))

            return blockRandom
        }

        private fun isInReach(x: Int, z: Int) = abs(x) <= REACH && abs(z) <= REACH

        private fun distanceFromShore(x: Int, z: Int) = distances[columnIndex(x, z)]

        /**
         * The height of the ground after the banks of the pools have been shaped.
         * */
        private fun groundHeight(x: Int, z: Int) = groundHeights[columnIndex(x, z)]

        private inline fun forEachColumn(action: (Int, Int) -> Unit) {
            for (z in -REACH..REACH) {
                for (x in -REACH..REACH) {
                    action(x, z)
                }
            }
        }

        private fun shapeBank() = forEachColumn { x, z ->
            val ground = terrain.height(x, z)
            val shaped = groundHeight(x, z)

            if (ground == null || shaped == null) {
                return@forEachColumn
            }

            val material = shoreMaterial(x, z)

            if (material == null && shaped == ground) {
                return@forEachColumn
            }

            val top = level.getBlockState(move(x, ground, z))

            clearPlants(x, ground + 1, z)

            for (y in ground downTo shaped + 1) {
                set(x, y, z, air)
            }

            set(x, shaped, z, material ?: top)
        }

        private fun shoreMaterial(x: Int, z: Int): BlockState? {
            val random = randomAt(x, 0, z)
            val distance = distanceFromShore(x, z).coerceAtLeast(0.0)
            val spread = SHORE_ROUGHNESS * noise.getValue(x * SHORE_SCALE, z * SHORE_SCALE)
            val fraction = distance / crustWidth + spread + random.triangle(0.0, SHORE_SCATTER)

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
            surface.pools.filter { it.isDry }.forEach { vent ->
                val outline = vent.outline
                val height = outline.radius * random.nextDouble(MIN_VENT_SLOPE, MAX_VENT_SLOPE)

                if (!isInEntrance(outline.centerX, outline.centerZ, outline.radius)) {
                    placeOutcrop(
                        SulfurMound(random, outline.radius, height),
                        outline.centerX,
                        outline.centerZ,
                        isSulfur = true,
                        hasChimney = true
                    )
                }
            }

            repeat(random.nextIntBetweenInclusive(OUTCROPS.first, OUTCROPS.last)) {
                val radius = OUTCROP_MIN_RADIUS + OUTCROP_EXTRA_RADIUS * random.nextDouble()
                val slope = OUTCROP_MIN_SLOPE + OUTCROP_EXTRA_SLOPE * random.nextDouble()
                val mound = SulfurMound(random, radius, radius * slope)

                val outline = surface.outlines[random.nextInt(surface.outlines.size)]
                val angle = random.nextDouble() * 2.0 * PI
                val distance = outline.shoreRadius(angle) + OUTCROP_START + OUTCROP_SPREAD * random.nextDouble()
                val centerX = outline.centerX + (cos(angle) * distance).roundToInt()
                val centerZ = outline.centerZ + (sin(angle) * distance).roundToInt()

                if (!isInEntrance(centerX, centerZ, mound.radius)) {
                    val isSulfur = random.nextDouble() < SULFUR_OUTCROP_SHARE

                    placeOutcrop(mound, centerX, centerZ, isSulfur, isSulfur && random.nextInt(CHIMNEY_INTERVAL) == 0)
                }
            }
        }

        private fun isInEntrance(x: Int, z: Int, radius: Double) = cave.path.any {
            it.floor > ENTRANCE_DEPTH && hypot(it.x - x, it.z - z) < radius + ENTRANCE_CLEARANCE
        }

        private fun placeOutcrop(
            mound: SulfurMound,
            centerX: Int,
            centerZ: Int,
            isSulfur: Boolean,
            hasChimney: Boolean
        ) {
            mound.forEachColumn { offsetX, offsetZ, height ->
                val x = centerX + offsetX
                val z = centerZ + offsetZ

                if (!isInReach(x, z)) {
                    return@forEachColumn
                }

                val ground = groundHeight(x, z)
                    ?: return@forEachColumn

                if (cave[x, ground, z] == SulfurSpringCell.Air) {
                    return@forEachColumn
                }

                val poolDepth = surface.depth(x, z)

                val bottom = if (poolDepth > 0) {
                    ground + 1 - poolDepth
                }
                else {
                    ground
                }

                val top = ground + height

                if (poolDepth == 0) {
                    clearPlants(x, ground + 1, z)
                }

                for (y in bottom..top) {
                    val fraction = (y - ground).toDouble() / height

                    set(x, y, z, outcropMaterial(x, y, z, fraction, isSulfur))
                }

                if (hasChimney && offsetX == 0 && offsetZ == 0) {
                    set(x, top, z, fumarole)
                }
            }
        }

        private fun outcropMaterial(x: Int, y: Int, z: Int, fraction: Double, isSulfur: Boolean): BlockState {
            val patch = noise.getValue(x * OUTCROP_SCALE, y * OUTCROP_SCALE, z * OUTCROP_SCALE)
            val tone = fraction + OUTCROP_ROUGHNESS * patch + randomAt(x, y, z).triangle(0.0, OUTCROP_SCATTER)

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

        private fun growShoreCrystals() = forEachColumn { x, z ->
            var y = groundHeight(x, z)
                ?: return@forEachColumn

            if (distanceFromShore(x, z) !in 0.0..crustWidth ||
                randomAt(x, y + 1, z).nextInt(SHORE_CRYSTAL_INTERVAL) != 0
            ) {
                return@forEachColumn
            }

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
        private fun clearEntrance() = forEachColumn { x, z ->
            val ground = groundHeight(x, z)
                ?: return@forEachColumn

            if (cave[x, ground, z] != null && surface.depth(x, z) == 0) {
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
            if (y == groundHeight(x, z)) {
                val shore = shoreMaterial(x, z)

                if (shore != null) {
                    return shore
                }
            }

            val vein = noise.getValue(x * VEIN_SCALE, y * VEIN_SCALE, z * VEIN_SCALE)
            val depth = (y.toDouble() / cave.floor).coerceIn(0.0, 1.0)
            val threshold = SULFUR_THRESHOLD_TOP + (SULFUR_THRESHOLD_BOTTOM - SULFUR_THRESHOLD_TOP) * depth
            val richness = vein - threshold + randomAt(x, y, z).triangle(0.0, VEIN_SCATTER)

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

                if (ground != null && distanceFromShore(x, z) in 1.0..FUMAROLE_DISTANCE &&
                    cave[x, ground, z] != SulfurSpringCell.Air &&
                    !level.getBlockState(move(x, ground + 1, z)).isSolid
                ) {
                    set(x, ground, z, fumarole)
                }
            }
        }

        private fun lightTunnel() = cave.path
            .filterIndexed { index, _ -> index % TUNNEL_LIGHT_SPACING == TUNNEL_LIGHT_SPACING - 1 }
            .forEach { placeFlame(it.position.x, it.position.y, it.position.z) }

        private fun placeFlame(x: Int, startY: Int, z: Int) {
            var y = startY

            while (cave[x, y, z] == SulfurSpringCell.Air) {
                y--
            }

            if (cave[x, y, z] != SulfurSpringCell.Acid && level.getBlockState(move(x, y, z)).isSolid) {
                level.setBlock(position, fumarole.setValue(FumaroleBlock.LIT, true), UPDATE_CLIENTS)
            }
        }

        private fun buildFormations() = cave.chambers.forEach { chamber ->
            repeat(ceil(chamber.radius * chamber.radius * FORMATION_DENSITY).toInt()) {
                val angle = random.nextDouble() * 2.0 * PI
                val distance = chamber.radius * sqrt(random.nextDouble())
                val centerX = (chamber.centerX + cos(angle) * distance).roundToInt()
                val centerZ = (chamber.centerZ + sin(angle) * distance).roundToInt()
                val space = ceiling(centerX, centerZ, chamber.floor) - chamber.floor

                if (space < FORMATION_MIN_SPACE) {
                    return@repeat
                }

                val radius = FORMATION_MIN_RADIUS + FORMATION_EXTRA_RADIUS * random.nextDouble()

                if (isInTunnel(centerX, centerZ, radius, chamber.floor)) {
                    return@repeat
                }

                when (random.nextInt(FORMATION_KINDS)) {
                    0 -> {
                        val height = space * COLUMN_FRACTION

                        standFormation(SulfurMound(random, radius, height), centerX, centerZ, chamber.floor)
                        hangFormation(SulfurMound(random, radius, height), centerX, centerZ, chamber.floor)
                    }

                    1 -> {
                        val height = space * MOUND_FRACTION * random.nextDouble() + 1.0

                        standFormation(SulfurMound(random, radius, height), centerX, centerZ, chamber.floor)
                    }

                    else -> {
                        val height = space * MOUND_FRACTION * random.nextDouble() + 1.0

                        hangFormation(
                            SulfurMound(random, radius * HANGING_WIDTH, height), centerX, centerZ, chamber.floor
                        )
                    }
                }
            }
        }

        private fun ceiling(x: Int, z: Int, floor: Int): Int {
            var y = floor

            while (cave[x, y, z] == SulfurSpringCell.Air) {
                y++
            }

            return y
        }

        private fun isInTunnel(x: Int, z: Int, radius: Double, floor: Int) =
            cave.path.any {
                it.floor < floor + TUNNEL_CLEARANCE_HEIGHT && hypot(it.x - x, it.z - z) < radius + TUNNEL_CLEARANCE
            } || cave.connections.any {
                hypot(it.x - x, it.z - z) < radius + CONNECTION_CLEARANCE
            }

        private fun standFormation(mound: SulfurMound, centerX: Int, centerZ: Int, floor: Int) {
            mound.forEachColumn { offsetX, offsetZ, height ->
                val x = centerX + offsetX
                val z = centerZ + offsetZ
                var bottom = floor

                while (cave[x, bottom - 1, z] == SulfurSpringCell.Acid) {
                    bottom--
                }

                for (y in bottom until floor + height) {
                    placeFormation(x, y, z)
                }
            }
        }

        private fun hangFormation(mound: SulfurMound, centerX: Int, centerZ: Int, floor: Int) {
            mound.forEachColumn { offsetX, offsetZ, height ->
                val x = centerX + offsetX
                val z = centerZ + offsetZ
                val top = ceiling(x, z, floor) - 1

                for (y in top downTo (top - height + 1).coerceAtLeast(floor)) {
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
            val chamberFloors = cave.chambers.map { it.floor }.toSet()

            cave.cells.long2ObjectEntrySet()
                .filter { it.value == SulfurSpringCell.Air }
                .map { BlockPos.of(it.longKey) }
                .filter { level.getBlockState(move(it.x, it.y, it.z)).isAir }
                .forEach { cell ->
                    val random = randomAt(cell.x, cell.y, cell.z)

                    if (cell.y in chamberFloors && random.nextInt(FLOOR_FLAME_INTERVAL) == 0) {
                        placeFlame(cell.x, cell.y, cell.z)
                    }
                    else if (cell.y < CRYSTAL_MAX_HEIGHT) {
                        placeCrystals(cell, random)
                    }
                }
        }

        private fun placeCrystals(cell: BlockPos, random: RandomSource) {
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
        private const val REACH = SulfurSpringLayout.REACH
        private const val SIZE = 2 * REACH + 1
        private const val UPDATE_CLIENTS = Block.UPDATE_CLIENTS

        private const val CLEARANCE_BELOW = 10

        private const val MIN_CRUST_WIDTH = 7.0
        private const val MAX_CRUST_WIDTH = 11.0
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
        private const val MIN_VENT_SLOPE = 0.6
        private const val MAX_VENT_SLOPE = 1.3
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

        private const val FORMATION_DENSITY = 0.07
        private const val FORMATION_KINDS = 3
        private const val FORMATION_MIN_SPACE = 5
        private const val FORMATION_MIN_RADIUS = 1.0
        private const val FORMATION_EXTRA_RADIUS = 1.4
        private const val COLUMN_FRACTION = 0.62
        private const val MOUND_FRACTION = 0.5
        private const val HANGING_WIDTH = 0.8
        private const val TUNNEL_CLEARANCE = 3.0
        private const val TUNNEL_CLEARANCE_HEIGHT = 5
        private const val CONNECTION_CLEARANCE = 1.4

        private const val TUNNEL_LIGHT_SPACING = 12
        private const val FLOOR_FLAME_INTERVAL = 14
        private const val CRYSTAL_SCALE = 0.17
        private const val CRYSTAL_THRESHOLD = 0.2
        private const val CRYSTAL_INTERVAL = 2
        private const val CRYSTAL_MAX_HEIGHT = -8

        private fun columnIndex(x: Int, z: Int) = (z + REACH) * SIZE + x + REACH

        private fun isTree(state: BlockState) = state.`is`(BlockTags.LOGS) || state.`is`(BlockTags.LEAVES)
    }
}

//#endregion
