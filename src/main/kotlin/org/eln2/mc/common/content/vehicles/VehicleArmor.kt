package org.eln2.mc.common.content.vehicles

import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import org.eln2.mc.common.content.guns.PlateKind
import org.eln2.mc.common.content.guns.PlateOptions
import org.eln2.mc.common.content.guns.isShatteredAfter
import org.eln2.mc.common.content.guns.plateHits
import kotlin.math.abs

/**
 * A place on the outside of a vehicle where armor plates can be bolted on, in the coordinates of the vehicle.
 * @param facing The direction away from the vehicle, where south is its front and east its left side.
 * */
data class VehicleArmorSlot(val id: String, val facing: Direction, val low: Vec3, val high: Vec3) {
    val center: Vec3 = low.lerp(high, 0.5)

    val depth = abs(high.subtract(low).get(facing.axis))

    val width = abs(high.subtract(low).get(facing.clockWise.axis))

    val height = high.y - low.y
}

data class VehicleArmorOptions(val plates: PlateOptions, val platesPerSlot: Int, val slots: List<VehicleArmorSlot>)

class MountedArmor(val slot: VehicleArmorSlot, val stack: ItemStack, val kind: PlateKind, options: PlateOptions) {
    val strength get() = kind.material.strengthAfter(stack.plateHits)

    val mass: Quantity<Mass> = Quantity(!kind.density * slot.width * slot.height * !options.thickness, KILOGRAM)

    val collider = VehicleCollider(
        slot.id, VehiclePartOptions.BODY, kind.material, options.thickness, slot.low, slot.high, null
    )
}

/**
 * The armor plates that players add to a vehicle.
 * */
class VehicleArmor(val options: VehicleArmorOptions) {
    private var mountedBySlot = emptyMap<VehicleArmorSlot, MountedArmor>()

    val mounted: Collection<MountedArmor> get() = mountedBySlot.values

    val mass: Quantity<Mass> get() = Quantity(mounted.sumOf { !it.mass }, KILOGRAM)

    fun isPlate(stack: ItemStack) = options.plates.kindOf(stack) != null

    fun findFreeSlot(point: Vec3) =
        options.slots.filter { it !in mountedBySlot }.minByOrNull { it.center.distanceToSqr(point) }

    fun findMounted(point: Vec3) = mounted.minByOrNull { it.slot.center.distanceToSqr(point) }

    fun mount(slot: VehicleArmorSlot, stack: ItemStack) {
        val kind = options.plates.kindOf(stack)
            ?: return

        mountedBySlot = mountedBySlot + Pair(slot, MountedArmor(slot, stack, kind, options.plates))
    }

    fun remove(armor: MountedArmor) {
        mountedBySlot = mountedBySlot - armor.slot
    }

    /**
     * Weakens a brittle plate that was hit.
     * @return True if the plate has shattered.
     * */
    fun crack(armor: MountedArmor): Boolean {
        if (!armor.kind.material.isBrittle) {
            return false
        }

        armor.stack.plateHits++

        val isShattered = armor.kind.material.isShatteredAfter(armor.stack.plateHits)

        if (isShattered) {
            remove(armor)
        }

        return isShattered
    }

    fun save() = CompoundTag().also { tag ->
        mounted.forEach { tag.put(it.slot.id, it.stack.save(CompoundTag())) }
    }

    fun load(tag: CompoundTag) {
        mountedBySlot = emptyMap()

        options.slots.filter { tag.contains(it.id) }.forEach {
            mount(it, ItemStack.of(tag.getCompound(it.id)))
        }
    }
}
