package org.eln2.mc.common.content.vehicles

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.mojang.serialization.Codec
import com.mojang.serialization.JsonOps
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.core.Direction
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.packs.resources.ResourceManager
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener
import net.minecraft.util.profiling.ProfilerFiller
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import org.eln2.mc.LOG
import org.eln2.mc.common.content.guns.ArmorMaterial
import org.joml.Vector3d
import java.util.Optional
import kotlin.math.sign

data class ColliderRotation(val axis: Direction.Axis, val degrees: Double, val origin: Vec3) {
    private fun rotate(vector: Vec3, angle: Double): Vec3 {
        val result = Vector3d(vector.x, vector.y, vector.z)

        when (axis) {
            Direction.Axis.X -> result.rotateX(angle)
            Direction.Axis.Y -> result.rotateY(angle)
            Direction.Axis.Z -> result.rotateZ(angle)
        }

        return Vec3(result.x, result.y, result.z)
    }

    fun rotateDirection(vector: Vec3) = rotate(vector, Math.toRadians(degrees))

    fun transform(point: Vec3): Vec3 = rotateDirection(point.subtract(origin)).add(origin)

    fun undo(point: Vec3): Vec3 = rotate(point.subtract(origin), -Math.toRadians(degrees)).add(origin)

    companion object {
        val CODEC: Codec<ColliderRotation> = RecordCodecBuilder.create { builder ->
            builder.group(
                Direction.Axis.CODEC.fieldOf("axis").forGetter { it.axis },
                Codec.DOUBLE.fieldOf("angle").forGetter { it.degrees },
                Vec3.CODEC.fieldOf("origin").forGetter { it.origin }
            ).apply(builder, ::ColliderRotation)
        }
    }
}

/**
 * The fractions belong to the path that was checked. The exit may lie behind its end.
 * */
class ColliderHit(
    val collider: VehicleCollider,
    val fraction: Double,
    val normal: Vec3,
    val exitFraction: Double,
    val exitNormal: Vec3
)

data class VehicleCollider(
    val name: String,
    val part: String,
    val material: ArmorMaterial,
    val thickness: Quantity<Distance>,
    val low: Vec3,
    val high: Vec3,
    val rotation: ColliderRotation?
) {
    fun clip(start: Vec3, end: Vec3): ColliderHit? {
        val localStart = rotation?.undo(start) ?: start
        val localEnd = rotation?.undo(end) ?: end
        val direction = localEnd.subtract(localStart)
        var entry = Double.NEGATIVE_INFINITY
        var exit = Double.POSITIVE_INFINITY
        var entryAxis = Direction.Axis.X
        var exitAxis = Direction.Axis.X

        for (axis in Direction.Axis.entries) {
            val position = localStart.get(axis)
            val movement = direction.get(axis)
            val lowest = low.get(axis)
            val highest = high.get(axis)

            if (movement == 0.0) {
                if (position < lowest || position > highest) {
                    return null
                }

                continue
            }

            val first = (lowest - position) / movement
            val second = (highest - position) / movement
            val near = minOf(first, second)
            val far = maxOf(first, second)

            if (near > entry) {
                entry = near
                entryAxis = axis
            }

            if (far < exit) {
                exit = far
                exitAxis = axis
            }
        }

        if (entry > exit || entry < 0.0 || entry > 1.0) {
            return null
        }

        val entryNormal = Vec3.ZERO.with(entryAxis, -sign(direction.get(entryAxis)))
        val exitNormal = Vec3.ZERO.with(exitAxis, sign(direction.get(exitAxis)))

        return ColliderHit(this, entry, rotateDirection(entryNormal), exit, rotateDirection(exitNormal))
    }

    private fun rotateDirection(vector: Vec3) = rotation?.rotateDirection(vector) ?: vector

    fun contains(point: Vec3, tolerance: Double) =
        AABB(low, high).inflate(tolerance).contains(rotation?.undo(point) ?: point)

    companion object {
        private val MATERIAL_CODEC: Codec<ArmorMaterial> =
            Codec.STRING.xmap({ ArmorMaterial.valueOf(it) }, { it.name })

        val CODEC: Codec<VehicleCollider> = RecordCodecBuilder.create { builder ->
            builder.group(
                Codec.STRING.fieldOf("name").forGetter { it.name },
                Codec.STRING.fieldOf("part").forGetter { it.part },
                MATERIAL_CODEC.fieldOf("material").forGetter { it.material },
                Codec.DOUBLE.fieldOf("thickness").forGetter { !it.thickness },
                Vec3.CODEC.fieldOf("from").forGetter { it.low },
                Vec3.CODEC.fieldOf("to").forGetter { it.high },
                ColliderRotation.CODEC.optionalFieldOf("rotation").forGetter { Optional.ofNullable(it.rotation) }
            ).apply(builder) { name, part, material, thickness, low, high, rotation ->
                VehicleCollider(name, part, material, Quantity(thickness, METER), low, high, rotation.orElse(null))
            }
        }

        val LIST_CODEC: Codec<List<VehicleCollider>> = CODEC.listOf().fieldOf("colliders").codec()
    }
}

const val VEHICLE_COLLIDER_DIRECTORY = "vehicle_colliders"

object VehicleColliders : SimpleJsonResourceReloadListener(GsonBuilder().create(), VEHICLE_COLLIDER_DIRECTORY) {
    private var colliders = emptyMap<ResourceLocation, List<VehicleCollider>>()

    override fun apply(
        pObject: Map<ResourceLocation, JsonElement>,
        pResourceManager: ResourceManager,
        pProfiler: ProfilerFiller
    ) {
        colliders = pObject.mapNotNull { (file, json) ->
            val result = VehicleCollider.LIST_CODEC.parse(JsonOps.INSTANCE, json)

            result.error().ifPresent { LOG.error("Invalid vehicle colliders $file: ${it.message()}") }
            result.result().map { Pair(file, it) }.orElse(null)
        }.toMap()
    }

    fun of(vehicle: ResourceLocation) = colliders[vehicle] ?: emptyList()

    fun clip(colliders: List<VehicleCollider>, start: Vec3, end: Vec3) =
        colliders.mapNotNull { it.clip(start, end) }.sortedBy { it.fraction }
}
