package org.eln2.mc.common.content.guns

import com.google.common.collect.ImmutableMultimap
import com.google.common.collect.Multimap
import net.minecraft.ChatFormatting
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.SlotAccess
import net.minecraft.world.entity.ai.attributes.Attribute
import net.minecraft.world.entity.ai.attributes.AttributeModifier
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ClickAction
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ArmorItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.crafting.Ingredient
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.Area
import org.ageseries.libage.data.KILOGRAM
import org.ageseries.libage.data.Mass
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.classify
import org.eln2.mc.MODID
import org.eln2.mc.OnServerThread
import org.eln2.mc.common.content.modules.Eln2Ingredients
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt
import net.minecraft.world.item.ArmorMaterial as WornArmorMaterial

enum class PlatePocket {
    Front,
    Back;

    val key get() = name.lowercase(Locale.ROOT)
}

/**
 * @param armorPerPlate Armor points of a steel plate.
 * @param toughnessPerPlate Armor toughness of a steel plate.
 * @param slowdownPerKilogram The share of the walking speed that a kilogram of plates costs.
 * @param coveredHeight The part of the height of the body that is behind the plates.
 * @param coveredAngle The largest angle to the front or the back, in degrees, from which a shot still hits a plate.
 * @param bluntFactor The share of the damage that is felt behind a plate that stops the shot.
 * */
data class PlateCarrierOptions(
    val plates: PlateOptions,
    val plateArea: Quantity<Area>,
    val armorPerPlate: Double,
    val toughnessPerPlate: Double,
    val slowdownPerKilogram: Double,
    val coveredHeight: ClosedFloatingPointRange<Double>,
    val coveredAngle: Double,
    val bluntFactor: Double
) {
    fun massOf(kind: PlateKind): Quantity<Mass> = Quantity(!kind.density * !plateArea * !plates.thickness, KILOGRAM)
}

object PlateCarrierMaterial : WornArmorMaterial {
    override fun getDurabilityForType(type: ArmorItem.Type) = 480

    override fun getDefenseForType(type: ArmorItem.Type) = 1

    override fun getEnchantmentValue() = 9

    override fun getEquipSound(): SoundEvent = SoundEvents.ARMOR_EQUIP_LEATHER

    override fun getRepairIngredient(): Ingredient = Ingredient.of(Eln2Ingredients.NYLON.get())

    override fun getName() = "$MODID:plate_carrier"

    override fun getToughness() = 0.0f

    override fun getKnockbackResistance() = 0.0f
}

/**
 * A vest with a pocket for an armor plate on the front and one on the back.
 * */
class PlateCarrierItem(val options: PlateCarrierOptions) :
    ArmorItem(PlateCarrierMaterial, Type.CHESTPLATE, Properties().stacksTo(1)) {
    class CarriedPlate(val pocket: PlatePocket, val stack: ItemStack, val kind: PlateKind) {
        val strength get() = kind.material.strengthAfter(stack.plateHits)
    }

    fun plateIn(carrier: ItemStack, pocket: PlatePocket): ItemStack =
        carrier.getTagElement(pocket.key)?.let { ItemStack.of(it) } ?: ItemStack.EMPTY

    fun setPlate(carrier: ItemStack, pocket: PlatePocket, plate: ItemStack) {
        if (plate.isEmpty) {
            carrier.removeTagKey(pocket.key)
        }
        else {
            carrier.addTagElement(pocket.key, plate.save(CompoundTag()))
        }
    }

    private fun carriedPlate(carrier: ItemStack, pocket: PlatePocket): CarriedPlate? {
        val stack = plateIn(carrier, pocket)
        val kind = options.plates.kindOf(stack)
            ?: return null

        return CarriedPlate(pocket, stack, kind)
    }

    private fun carriedPlates(carrier: ItemStack) = PlatePocket.entries.mapNotNull { carriedPlate(carrier, it) }

    /**
     * A right click with a plate puts it into the first empty pocket, and one with an empty hand takes the last plate.
     * */
    override fun overrideOtherStackedOnMe(
        pStack: ItemStack,
        pOther: ItemStack,
        pSlot: Slot,
        pAction: ClickAction,
        pPlayer: Player,
        pAccess: SlotAccess
    ): Boolean {
        if (pAction != ClickAction.SECONDARY || !pSlot.allowModification(pPlayer)) {
            return false
        }

        if (pOther.isEmpty) {
            val pocket = PlatePocket.entries.lastOrNull { !plateIn(pStack, it).isEmpty }
                ?: return false

            pAccess.set(plateIn(pStack, pocket))
            setPlate(pStack, pocket, ItemStack.EMPTY)
            pPlayer.playSound(SoundEvents.ARMOR_EQUIP_LEATHER, 0.8f, 0.8f)

            return true
        }

        if (options.plates.kindOf(pOther) == null) {
            return false
        }

        val pocket = PlatePocket.entries.firstOrNull { plateIn(pStack, it).isEmpty }
            ?: return true

        setPlate(pStack, pocket, pOther.split(1))
        pPlayer.playSound(SoundEvents.ARMOR_EQUIP_IRON, 0.8f, 1.0f)

        return true
    }

    /**
     * Filled pockets show on the body.
     * */
    override fun getArmorTexture(stack: ItemStack, entity: Entity, slot: EquipmentSlot, type: String?): String {
        val filled = PlatePocket.entries.filter { !plateIn(stack, it).isEmpty }

        val suffix = when (filled.size) {
            0 -> ""
            1 -> "_${filled.single().key}"
            else -> "_both"
        }

        return "$MODID:textures/models/armor/plate_carrier${suffix}_layer_1.png"
    }

    override fun getAttributeModifiers(slot: EquipmentSlot, stack: ItemStack): Multimap<Attribute, AttributeModifier> {
        val plates = carriedPlates(stack)

        if (slot != EquipmentSlot.CHEST || plates.isEmpty()) {
            return super.getAttributeModifiers(slot, stack)
        }

        val steelPlates = plates.sumOf { it.kind.material.steelFactor * it.strength }
        val slowdown = plates.sumOf { !options.massOf(it.kind) } * options.slowdownPerKilogram

        return ImmutableMultimap.builder<Attribute, AttributeModifier>()
            .put(
                Attributes.ARMOR,
                modifier(defense + options.armorPerPlate * steelPlates, AttributeModifier.Operation.ADDITION)
            )
            .put(
                Attributes.ARMOR_TOUGHNESS,
                modifier(options.toughnessPerPlate * steelPlates, AttributeModifier.Operation.ADDITION)
            )
            .put(Attributes.MOVEMENT_SPEED, modifier(-slowdown, AttributeModifier.Operation.MULTIPLY_TOTAL))
            .build()
    }

    private fun modifier(amount: Double, operation: AttributeModifier.Operation) =
        AttributeModifier(PLATES_MODIFIER, "Armor plates", amount, operation)

    /**
     * Finds the plate between the shot and the body, or null if the shot misses the plates.
     * */
    private fun findSurface(carrier: ItemStack, wearer: LivingEntity, position: Vec3, direction: Vec3): SurfaceHit? {
        val height = (position.y - wearer.y) / wearer.bbHeight

        if (height !in options.coveredHeight) {
            return null
        }

        val forward = Vec3.directionFromRotation(0.0f, wearer.yBodyRot)

        val pocket = if (direction.dot(forward) < 0.0) {
            PlatePocket.Front
        }
        else {
            PlatePocket.Back
        }

        val normal = if (pocket == PlatePocket.Front) {
            forward
        }
        else {
            forward.reverse()
        }

        val carried = carriedPlate(carrier, pocket)
            ?: return null

        val plate = ArmorPlate(carried.kind.material, options.plates.thickness, normal, carried.strength)

        if (plate.obliquity(direction) > options.coveredAngle) {
            return null
        }

        return SurfaceHit(position, plate) { crack(carrier, wearer, carried) }
    }

    @OnServerThread
    private fun crack(carrier: ItemStack, wearer: LivingEntity, carried: CarriedPlate) {
        if (!carried.kind.material.isBrittle) {
            return
        }

        val plate = carried.stack

        plate.plateHits++

        if (carried.kind.material.isShatteredAfter(plate.plateHits)) {
            setPlate(carrier, carried.pocket, ItemStack.EMPTY)

            wearer.level().playSound(
                null, wearer.blockPosition(), SoundEvents.DEEPSLATE_BREAK, SoundSource.PLAYERS, 1.0f, 1.3f
            )
        }
        else {
            setPlate(carrier, carried.pocket, plate)
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltipComponents, pIsAdvanced)

        PlatePocket.entries.forEach { pocket ->
            pTooltipComponents.add(
                Component.translatable("tooltip.$MODID.plate_carrier.${pocket.key}", describe(pStack, pocket))
                    .withStyle(ChatFormatting.GRAY)
            )
        }

        val plates = carriedPlates(pStack)

        if (plates.isNotEmpty()) {
            val mass = Quantity(plates.sumOf { !options.massOf(it.kind) }, KILOGRAM)

            pTooltipComponents.add(
                Component.translatable("tooltip.$MODID.plate_carrier.mass", mass.classify())
                    .withStyle(ChatFormatting.GRAY)
            )
        }

        pTooltipComponents.add(
            Component.translatable("tooltip.$MODID.plate_carrier.use").withStyle(ChatFormatting.DARK_GRAY)
        )
    }

    private fun describe(carrier: ItemStack, pocket: PlatePocket): Component {
        val carried = carriedPlate(carrier, pocket)
            ?: return Component.translatable("tooltip.$MODID.plate_carrier.empty").withStyle(ChatFormatting.DARK_GRAY)

        val name = carried.stack.hoverName.copy().withStyle(ChatFormatting.WHITE)

        if (carried.stack.plateHits == 0) {
            return name
        }

        return Component.translatable(
            "tooltip.$MODID.plate_carrier.cracked", name, (carried.strength * 100.0).roundToInt()
        ).withStyle(ChatFormatting.GOLD)
    }

    companion object {
        private val PLATES_MODIFIER = UUID.fromString("5f0d3c56-1f0c-4c58-9f0e-4f0a7d1b8c21")

        fun wornBy(entity: LivingEntity) =
            entity.getItemBySlot(EquipmentSlot.CHEST).takeIf { it.item is PlateCarrierItem }

        @OnServerThread
        fun findSurface(wearer: LivingEntity, position: Vec3, direction: Vec3): SurfaceHit? {
            val carrier = wornBy(wearer)
                ?: return null

            return (carrier.item as PlateCarrierItem).findSurface(carrier, wearer, position, direction)
        }
    }
}
