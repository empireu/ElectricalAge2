package org.eln2.mc.common.content.vehicles

import net.minecraft.resources.ResourceLocation
import net.minecraft.sounds.SoundEvent
import net.minecraft.util.Mth
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import org.eln2.mc.common.fluids.foundation.FluidFuel
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import java.util.function.Supplier
import kotlin.math.cos
import kotlin.math.sin

data class VehicleSeat(val position: Vec3, val canShoot: Boolean)

data class VehicleHeadlights(
    val lamps: List<Vec3>,
    val intensity: Float,
    val range: Float,
    val halfAngle: Float,
    val drop: Double
)

data class VehicleBox(val offset: Double, val width: Float, val height: Float)

data class VehicleOptions(
    val id: ResourceLocation,
    val seats: List<VehicleSeat>,
    val boxes: List<VehicleBox>,
    val parts: List<VehiclePartOptions>,
    val armor: VehicleArmorOptions,
    val fuel: VehicleFuel,
    val tankCapacity: Int,
    val efficiency: Double,
    val idlePower: Quantity<Power>,
    val headlights: VehicleHeadlights,
    val exhaust: Vec3,
    val engine: Vec3,
    val dismountDistance: Double,
    val maxHeadAngle: Float,
    val blastFactor: Double,
    val meleeFactor: Double,
    val engineSound: Supplier<SoundEvent>,
    val enginePitch: Double,
    val speedometerRange: Quantity<Velocity>,
    val cameraDistance: Quantity<Distance>,
    val enginePitchRange: Double = 0.7,
    val hasTrunk: Boolean = true,
    val generator: VehicleGeneratorOptions? = null
)

enum class VehicleFuel(val id: String, private val burns: (FluidFuel) -> Boolean) {
    Diesel("diesel", FluidFuel::isCompressionIgnited),
    Petrol("petrol", FluidFuel::isSparkIgnited),
    Turbine("turbine", { it.isTurbineFuel && it.isLiquid });

    fun accepts(fluid: Fluid) = FluidFuelManager.getFuel(fluid)?.let(burns) == true
}

data class VehicleControls(val throttle: Double, val steering: Double, val lift: Double = 0.0)

data class VehiclePose(val pitch: Double, val roll: Double, val heave: Double) {
    fun interpolate(target: VehiclePose, fraction: Double) = VehiclePose(
        Mth.lerp(fraction, pitch, target.pitch),
        Mth.lerp(fraction, roll, target.roll),
        Mth.lerp(fraction, heave, target.heave)
    )

    fun rotate(vector: Vec3): Vec3 {
        val left = vector.x * cos(roll) - vector.y * sin(roll)
        val up = vector.y * cos(roll) + vector.x * sin(roll)

        return Vec3(
            left,
            up * cos(pitch) + vector.z * sin(pitch),
            vector.z * cos(pitch) - up * sin(pitch)
        )
    }

    fun transform(point: Vec3): Vec3 = rotate(point).add(0.0, heave, 0.0)

    fun undo(point: Vec3): Vec3 {
        val height = point.y - heave
        val up = height * cos(pitch) - point.z * sin(pitch)
        val forward = point.z * cos(pitch) + height * sin(pitch)

        return Vec3(
            point.x * cos(roll) + up * sin(roll),
            up * cos(roll) - point.x * sin(roll),
            forward
        )
    }

    fun viewPitch(relativeYaw: Double) = roll * sin(relativeYaw) - pitch * cos(relativeYaw)

    fun viewRoll(relativeYaw: Double) = roll * cos(relativeYaw) + pitch * sin(relativeYaw)

    companion object {
        val LEVEL = VehiclePose(0.0, 0.0, 0.0)
    }
}
