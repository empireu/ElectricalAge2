package org.eln2.mc.common.content.vehicles

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mojang.serialization.JsonOps
import net.minecraft.core.Direction
import net.minecraft.data.CachedOutput
import net.minecraft.data.DataProvider
import net.minecraft.data.PackOutput
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.packs.PackType
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.data.ExistingFileHelper
import org.ageseries.libage.data.*
import org.eln2.mc.common.content.guns.ArmorMaterial
import org.eln2.mc.resource
import java.util.concurrent.CompletableFuture

internal class ColliderRule(
    val prefix: String, val part: String, val material: ArmorMaterial, val thickness: Quantity<Distance>
)

class VehicleColliderSource(
    val id: ResourceLocation, private val model: String, private val scale: Double, configure: Builder.() -> Unit
) {
    class Builder internal constructor(private val scale: Double) {
        private val rules = ArrayList<ColliderRule>()
        private val skipped = ArrayList<String>()
        internal val glassPanes = ArrayList<Triple<String, String, Quantity<Distance>>>()
        internal val wheels = ArrayList<VehicleCollider>()
        internal val attachments = ArrayList<Pair<String, Vec3>>()

        /**
         * Adds another model, which is moved by a number of pixels.
         * */
        fun attach(model: String, shift: Vec3) {
            attachments.add(Pair(model, shift))
        }

        fun plate(prefix: String, part: String, material: ArmorMaterial, millimeters: Double) {
            rules.add(ColliderRule(prefix, part, material, Quantity(millimeters, MILLI * METER)))
        }

        fun skip(vararg prefixes: String) {
            skipped.addAll(prefixes)
        }

        fun glass(model: String, part: String, millimeters: Double) {
            glassPanes.add(Triple(model, part, Quantity(millimeters, MILLI * METER)))
        }

        fun wheel(name: String, part: String, center: Vec3, radius: Double, width: Double) {
            val extents = Vec3(width / 2.0, radius, radius)

            wheels.add(
                VehicleCollider(
                    name, part, ArmorMaterial.Rubber, TIRE_THICKNESS,
                    toMeters(center.subtract(extents), scale), toMeters(center.add(extents), scale), null
                )
            )
        }

        internal fun findRule(name: String): ColliderRule? {
            val rule = rules.filter { name.startsWith(it.prefix) }.maxByOrNull { it.prefix.length }
            val skippedLength = skipped.filter { name.startsWith(it) }.maxOfOrNull { it.length } ?: -1

            check(rule != null || skippedLength >= 0) {
                "There is no collider rule for the box $name"
            }

            return rule?.takeIf { it.prefix.length > skippedLength }
        }
    }

    private val builder = Builder(scale).also(configure)

    fun createColliders(files: ExistingFileHelper): List<VehicleCollider> {
        val plates = (listOf(Pair(model, Vec3.ZERO)) + builder.attachments).flatMap { (model, shift) ->
            readElements(files, model).mapNotNull { element ->
                builder.findRule(element.get("name").asString)?.let {
                    createCollider(element, it.part, it.material, it.thickness, shift)
                }
            }
        }

        val glass = builder.glassPanes.flatMap { (model, part, thickness) ->
            readElements(files, model).map { createCollider(it, part, ArmorMaterial.Glass, thickness) }
        }

        return plates + glass + builder.wheels
    }

    private fun readElements(files: ExistingFileHelper, model: String): List<JsonObject> {
        val file = files.getResource(resource(model), PackType.CLIENT_RESOURCES, ".json", "models")

        return file.openAsReader().use { JsonParser.parseReader(it) }.asJsonObject
            .getAsJsonArray("elements")
            .map { it.asJsonObject }
    }

    private fun createCollider(
        element: JsonObject, part: String, material: ArmorMaterial, thickness: Quantity<Distance>,
        shift: Vec3 = Vec3.ZERO
    ): VehicleCollider {
        fun position(name: String) = toMeters(element.getAsJsonArray(name).toVector().add(shift), scale)

        val rotation = element.getAsJsonObject("rotation")?.let {
            ColliderRotation(
                checkNotNull(Direction.Axis.byName(it.get("axis").asString)),
                it.get("angle").asDouble,
                toMeters(it.getAsJsonArray("origin").toVector().add(shift), scale)
            )
        }

        return VehicleCollider(
            element.get("name").asString, part, material, thickness,
            position("from"), position("to"), rotation
        )
    }

    private fun JsonArray.toVector() = Vec3(get(0).asDouble, get(1).asDouble, get(2).asDouble)

    companion object {
        private val TIRE_THICKNESS = Quantity(20.0, MILLI * METER)

        private fun toMeters(point: Vec3, scale: Double) = Vec3(
            (point.x / 16.0 - 0.5) * scale, point.y / 16.0 * scale, (point.z / 16.0 - 0.5) * scale
        )
    }
}

class VehicleColliderProvider(
    output: PackOutput, private val files: ExistingFileHelper, private val sources: List<VehicleColliderSource>
) : DataProvider {
    private val paths = output.createPathProvider(PackOutput.Target.DATA_PACK, VEHICLE_COLLIDER_DIRECTORY)

    override fun run(pOutput: CachedOutput): CompletableFuture<*> = CompletableFuture.allOf(
        *sources.map { source ->
            val json = VehicleCollider.LIST_CODEC
                .encodeStart(JsonOps.INSTANCE, source.createColliders(files))
                .getOrThrow(false) { error("The colliders of ${source.id} can't be saved: $it") }

            DataProvider.saveStable(pOutput, json, paths.json(source.id))
        }.toTypedArray()
    )

    override fun getName() = "Vehicle Colliders"
}
