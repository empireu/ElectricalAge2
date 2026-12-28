package org.eln2.mc.common.content.vehicles

import net.minecraft.nbt.CompoundTag
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import org.eln2.mc.common.content.guns.StrikeOutcome
import org.eln2.mc.common.content.guns.SurfaceStrike
import java.nio.ByteBuffer
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A place on the surface of a vehicle, in the coordinates of the vehicle when it stands level.
 * */
class VehicleSurfacePoint(val position: Vec3, val normal: Vec3)

/**
 * The trace of a shot.
 * @param isCracked True if the surface around it has cracks, such as glass and ceramics.
 * @param size Grows with the energy of the shot, where 1 is the smallest trace.
 * */
class VehicleMark(
    val point: VehicleSurfacePoint, val outcome: StrikeOutcome, val isCracked: Boolean, val size: Double
) {
    fun write(buffer: ByteBuffer) {
        val position = point.position
        val normal = point.normal

        listOf(position.x, position.y, position.z).forEach {
            buffer.putShort((it * POSITION_STEPS).roundToInt().toShort())
        }

        listOf(normal.x, normal.y, normal.z).forEach {
            buffer.put((it * NORMAL_STEPS).roundToInt().toByte())
        }

        buffer.put((outcome.ordinal * 2 + isCracked.compareTo(false)).toByte())
        buffer.put((size * SIZE_STEPS).roundToInt().coerceAtMost(Byte.MAX_VALUE.toInt()).toByte())
    }

    companion object {
        const val BYTES = 11
        private const val POSITION_STEPS = 1000.0
        private const val NORMAL_STEPS = 100.0
        private const val SIZE_STEPS = 16.0

        fun sizeOf(strike: SurfaceStrike) = max(1.0, log10(max(!strike.energy, 1.0)))

        fun read(buffer: ByteBuffer): VehicleMark {
            fun position() = buffer.getShort() / POSITION_STEPS
            fun normal() = buffer.get() / NORMAL_STEPS

            val point = VehicleSurfacePoint(
                Vec3(position(), position(), position()), Vec3(normal(), normal(), normal()).normalize()
            )

            val kind = buffer.get().toInt()

            return VehicleMark(point, StrikeOutcome.byIndex(kind / 2), kind % 2 == 1, buffer.get() / SIZE_STEPS)
        }
    }
}

/**
 * The bullet holes, dents and scratches of a vehicle. The oldest ones disappear first.
 * */
class VehicleMarks {
    private val marks = ArrayDeque<VehicleMark>()

    val all: List<VehicleMark> get() = marks

    fun add(mark: VehicleMark) {
        marks.addLast(mark)
        removeOldest(marks.size - MAXIMUM_MARKS)
    }

    fun removeOldest(count: Int) = repeat(count.coerceIn(0, marks.size)) {
        marks.removeFirst()
    }

    fun removeFrom(collider: VehicleCollider) {
        marks.removeIf { collider.contains(it.point.position, SURFACE_TOLERANCE) }
    }

    fun clear() = marks.clear()

    fun save() = CompoundTag().also { tag ->
        val buffer = ByteBuffer.allocate(marks.size * VehicleMark.BYTES)

        marks.forEach { it.write(buffer) }
        tag.putByteArray(MARKS, buffer.array())
    }

    fun load(tag: CompoundTag) {
        val bytes = tag.getByteArray(MARKS)
        val buffer = ByteBuffer.wrap(bytes)

        marks.clear()

        repeat((bytes.size / VehicleMark.BYTES).coerceAtMost(MAXIMUM_MARKS)) {
            marks.addLast(VehicleMark.read(buffer))
        }
    }

    companion object {
        const val MAXIMUM_MARKS = 64
        private const val MARKS = "marks"
        private const val SURFACE_TOLERANCE = 0.005
    }
}
