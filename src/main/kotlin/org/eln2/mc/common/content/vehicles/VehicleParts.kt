package org.eln2.mc.common.content.vehicles

import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import org.eln2.mc.MODID
import kotlin.math.max
import kotlin.math.min

data class VehiclePartOptions(
    val id: String, val health: Double, val isCritical: Boolean, val damageFactor: Double = 1.0
) {
    val component get() = Component.translatable("vehicle.$MODID.part.$id")

    companion object {
        const val BODY = "body"
        const val ENGINE = "engine"
        const val FUEL_TANK = "fuel_tank"
        const val WINDOWS = "windows"
        const val ROTOR = "rotor"
        const val TAIL_ROTOR = "tail_rotor"
        const val WHEEL_FRONT_LEFT = "wheel_front_left"
        const val WHEEL_FRONT_RIGHT = "wheel_front_right"
        const val WHEEL_REAR_LEFT = "wheel_rear_left"
        const val WHEEL_REAR_RIGHT = "wheel_rear_right"
        const val WHEEL_FRONT = "wheel_front"
        const val WHEEL_REAR = "wheel_rear"
        val WHEELS = listOf(WHEEL_FRONT_LEFT, WHEEL_FRONT_RIGHT, WHEEL_REAR_LEFT, WHEEL_REAR_RIGHT)
    }
}

class VehicleParts(val options: List<VehiclePartOptions>) {
    private val health = options.associateTo(LinkedHashMap()) { Pair(it.id, it.health) }
    private val optionsById = options.associateBy { it.id }

    val isBroken get() = options.any { it.isCritical && health.getValue(it.id) <= 0.0 }

    val isDamaged get() = options.any { health.getValue(it.id) < it.health }

    val condition get() = options.filter { it.isCritical }.minOf { fraction(it.id) }

    fun contains(id: String) = id in health

    fun fraction(id: String): Double {
        val options = optionsById[id] ?: return 1.0

        return health.getValue(id) / options.health
    }

    fun isDestroyed(id: String) = fraction(id) <= 0.0

    fun damage(id: String, amount: Double): Boolean {
        val current = health[id] ?: return false
        val remaining = max(current - amount * optionsById.getValue(id).damageFactor, 0.0)

        health[id] = remaining

        return remaining <= 0.0 && current > 0.0
    }

    fun repair(amount: Double): Boolean {
        val worst = options.filter { health.getValue(it.id) < it.health }.minByOrNull { fraction(it.id) }
            ?: return false

        health[worst.id] = min(health.getValue(worst.id) + amount, worst.health)

        return true
    }

    fun save() = CompoundTag().also { tag ->
        options.filter { health.getValue(it.id) < it.health }.forEach {
            tag.putFloat(it.id, health.getValue(it.id).toFloat())
        }
    }

    fun load(tag: CompoundTag) = options.forEach {
        health[it.id] = if (tag.contains(it.id)) {
            tag.getFloat(it.id).toDouble().coerceIn(0.0, it.health)
        }
        else {
            it.health
        }
    }
}
