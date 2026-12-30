package org.eln2.mc.common.content.guns

import net.minecraft.ChatFormatting
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level
import org.ageseries.libage.data.Distance
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.content.FlashlightModel

enum class AttachmentSlot(val id: String) {
    Sight("sight"),
    Side("side"),
    Underbarrel("underbarrel"),
    Muzzle("muzzle");

    val component get() = Component.translatable("gun.$MODID.slot.$id")
}

data class SightOptions(val zoom: Double, val hasReticle: Boolean)

data class LaserOptions(val hipSpreadFactor: Double, val color: Int)

data class RangefinderOptions(val maximumDistance: Quantity<Distance>)

data class GunAttachment(
    val slot: AttachmentSlot,
    val sight: SightOptions? = null,
    val light: FlashlightModel? = null,
    val laser: LaserOptions? = null,
    val rangefinder: RangefinderOptions? = null,
    val isSuppressor: Boolean = false
) {
    val isSwitchable get() = light != null || laser != null
}

class GunAttachmentItem(val attachment: GunAttachment) : Item(Properties().stacksTo(1)) {
    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        pTooltipComponents.add(
            Component.translatable("tooltip.$MODID.gun_attachment", attachment.slot.component)
                .withStyle(ChatFormatting.GRAY)
        )
    }
}

object GunAttachments {
    private const val ATTACHMENTS = "attachments"
    private const val SWITCHED_OFF = "switchedOff"

    fun all(gun: ItemStack): Map<AttachmentSlot, ItemStack> {
        val item = gun.item as? GunItem
            ?: return emptyMap()

        val saved = gun.tag?.getCompound(ATTACHMENTS)?.takeIf { gun.tag!!.contains(ATTACHMENTS) }
            ?: return item.options.defaultAttachments.map { ItemStack(it.get()) }.associateBy {
                (it.item as GunAttachmentItem).attachment.slot
            }

        return item.options.slots
            .filter { saved.contains(it.id) }
            .associateWith { ItemStack.of(saved.getCompound(it.id)) }
            .filterValues { it.item is GunAttachmentItem }
    }

    fun get(gun: ItemStack, slot: AttachmentSlot) = all(gun)[slot] ?: ItemStack.EMPTY

    fun set(gun: ItemStack, slot: AttachmentSlot, attachment: ItemStack) {
        val installed = all(gun).toMutableMap()

        if (attachment.isEmpty) {
            installed.remove(slot)
        }
        else {
            installed[slot] = attachment.copyWithCount(1)
        }

        save(gun, installed)
    }

    private fun save(gun: ItemStack, installed: Map<AttachmentSlot, ItemStack>) {
        val tag = CompoundTag()

        installed.forEach { (slot, stack) ->
            tag.put(slot.id, stack.save(CompoundTag()))
        }

        gun.orCreateTag.put(ATTACHMENTS, tag)
    }

    fun canInstall(gun: ItemStack, slot: AttachmentSlot, attachment: ItemStack): Boolean {
        val item = gun.item as? GunItem ?: return false
        val candidate = attachment.item as? GunAttachmentItem ?: return false

        return slot in item.options.slots && candidate.attachment.slot == slot
    }

    fun isSwitchedOn(attachment: ItemStack) = attachment.tag?.getBoolean(SWITCHED_OFF) != true

    fun setSwitchedOn(gun: ItemStack, slot: AttachmentSlot, isOn: Boolean): Boolean {
        val attachment = get(gun, slot)
        val item = attachment.item as? GunAttachmentItem

        if (item?.attachment?.isSwitchable != true) {
            return false
        }

        if (isOn) {
            attachment.removeTagKey(SWITCHED_OFF)
        }
        else {
            attachment.orCreateTag.putBoolean(SWITCHED_OFF, true)
        }

        set(gun, slot, attachment)

        return true
    }

    private fun active(gun: ItemStack) = all(gun).values
        .filter { isSwitchedOn(it) }
        .map { (it.item as GunAttachmentItem).attachment }

    fun sight(gun: ItemStack): SightOptions? =
        (get(gun, AttachmentSlot.Sight).item as? GunAttachmentItem)?.attachment?.sight

    fun light(gun: ItemStack): FlashlightModel? = active(gun).firstNotNullOfOrNull { it.light }

    fun rangefinder(gun: ItemStack): RangefinderOptions? = active(gun).firstNotNullOfOrNull { it.rangefinder }

    fun hasSuppressor(gun: ItemStack) = active(gun).any { it.isSuppressor }

    fun laser(gun: ItemStack): LaserOptions? = active(gun).firstNotNullOfOrNull { it.laser }
}
