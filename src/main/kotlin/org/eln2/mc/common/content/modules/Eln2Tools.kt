@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import net.minecraft.client.gui.screens.MenuScreens
import net.minecraft.tags.BlockTags
import net.minecraft.tags.TagKey
import net.minecraft.world.item.ArmorItem
import net.minecraft.world.item.AxeItem
import net.minecraft.world.item.HoeItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import net.minecraft.world.item.PickaxeItem
import net.minecraft.world.item.ShovelItem
import net.minecraft.world.item.SwordItem
import net.minecraft.world.level.block.Block
import net.minecraftforge.client.event.EntityRenderersEvent
import org.ageseries.libage.data.*
import org.ageseries.libage.utils.addUnique
import org.eln2.mc.client.guns.BallisticTestTargetRenderer
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.containers.ContainerRegistry.menu
import org.eln2.mc.common.content.CarbideLampOptions
import org.eln2.mc.common.content.ChainsawItem
import org.eln2.mc.common.content.ChainsawOptions
import org.eln2.mc.common.content.DivingHelmetItem
import org.eln2.mc.common.content.DrillItem
import org.eln2.mc.common.content.DrillModel
import org.eln2.mc.common.content.ExoskeletonItem
import org.eln2.mc.common.content.ExoskeletonOptions
import org.eln2.mc.common.content.FlashlightItem
import org.eln2.mc.common.content.FlashlightModel
import org.eln2.mc.common.content.HandbookItem
import org.eln2.mc.common.content.MetalArmorMaterial
import org.eln2.mc.common.content.MetalArmorOptions
import org.eln2.mc.common.content.MetalEquipment
import org.eln2.mc.common.content.MetalToolOptions
import org.eln2.mc.common.content.MetalDetectorItem
import org.eln2.mc.common.content.MetalDetectorModel
import org.eln2.mc.common.content.MinersCompassItem
import org.eln2.mc.common.content.MinersHelmetItem
import org.eln2.mc.common.content.OxygenTankItem
import org.eln2.mc.common.content.OxygenTankOptions
import org.eln2.mc.common.content.ScrewdriverItem
import org.eln2.mc.common.content.VillageSuppliesModifier
import org.eln2.mc.common.content.WrenchItem
import org.eln2.mc.common.content.guns.ArmorMaterial
import org.eln2.mc.common.content.guns.AttachmentSlot
import org.eln2.mc.common.content.guns.BallisticOptions
import org.eln2.mc.common.content.guns.BallisticTestTargetBlock
import org.eln2.mc.common.content.guns.BallisticTestTargetBlockEntity
import org.eln2.mc.common.content.guns.BallisticTestTargetOptions
import org.eln2.mc.common.content.guns.ElectricGunItem
import org.eln2.mc.common.content.guns.ElectricGunOptions
import org.eln2.mc.common.content.guns.GunAccuracyOptions
import org.eln2.mc.common.content.guns.GunAttachment
import org.eln2.mc.common.content.guns.GunAttachmentItem
import org.eln2.mc.common.content.guns.GunDamage
import org.eln2.mc.common.content.guns.GunOptions
import org.eln2.mc.common.content.guns.GunRecoilOptions
import org.eln2.mc.common.content.guns.GunReport
import org.eln2.mc.common.content.guns.GunSounds
import org.eln2.mc.common.content.guns.GunTableBlock
import org.eln2.mc.common.content.guns.GunTableMenu
import org.eln2.mc.common.content.guns.GunTableScreen
import org.eln2.mc.common.content.guns.LaserOptions
import org.eln2.mc.common.content.guns.RangefinderOptions
import org.eln2.mc.common.content.guns.SightOptions
import org.eln2.mc.common.content.guns.PlateCarrierItem
import org.eln2.mc.common.content.guns.PlateCarrierOptions
import org.eln2.mc.common.content.guns.PlateKind
import org.eln2.mc.common.content.guns.PlateOptions
import org.eln2.mc.common.content.modules.ContentManager.withItemTint
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.modules.ContentManager.withTagDatagen
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.common.items.ItemRegistry.item
import org.eln2.mc.common.items.ItemRegistry.itemDefault
import org.eln2.mc.common.loot.LootModifierRegistry.lootModifier
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import org.joml.Vector3f

object Eln2Tools : ContentModule() {
    val HANDBOOK = item("handbook") { HandbookItem() }

    val WRENCH = item("wrench") { WrenchItem() }

    val SCREWDRIVER = item("screwdriver") { ScrewdriverItem() }

    val DRILL_MODEL = DrillModel(
        baseSpeed = 12.0f,
        powerDemand = Quantity(200.0, WATT),
        areaPowerDemandMultiplier = 2.0,
    )

    val DRILL = item("drill") {
        DrillItem(DRILL_MODEL)
    }

    val FLASHLIGHT_MODEL = FlashlightModel(
        powerDemand = Quantity(50.0, WATT),
        nominalIntensity = 1.0f,
        nominalRange = 24.0f,
        halfAngleDeg = 30.0f,
        color = Vector3f(1.0f, 0.95f, 0.8f),
    )

    val FLASHLIGHT = item("flashlight") {
        FlashlightItem(FLASHLIGHT_MODEL)
    }

    val MINERS_COMPASS = item("miners_compass") { MinersCompassItem(range = 24.0) }

    val VILLAGE_SUPPLIES = lootModifier("village_supplies") { VillageSuppliesModifier.CODEC }

    val METAL_DETECTOR_SOUND = soundEventVariableRange("metal_detector")

    val METAL_DETECTOR_MODEL = MetalDetectorModel(
        powerDemand = Quantity(5.0, WATT),
        range = 8.0
    )

    val METAL_DETECTOR = item("metal_detector") {
        MetalDetectorItem(METAL_DETECTOR_MODEL)
    }

    val IRON_SIGHTS = item("iron_sights") {
        GunAttachmentItem(GunAttachment(AttachmentSlot.Sight, sight = SightOptions(zoom = 1.3, hasReticle = false)))
    }

    val SCOPE = item("scope") {
        GunAttachmentItem(GunAttachment(AttachmentSlot.Sight, sight = SightOptions(zoom = 8.0, hasReticle = true)))
    }

    val GUN_LIGHT_MODEL = FlashlightModel(
        powerDemand = Quantity(50.0, WATT),
        nominalIntensity = 1.0f,
        nominalRange = 32.0f,
        halfAngleDeg = 22.0f,
        color = Vector3f(0.95f, 0.97f, 1.0f),
    )

    val GUN_FLASHLIGHT = item("gun_flashlight") {
        GunAttachmentItem(GunAttachment(AttachmentSlot.Side, light = GUN_LIGHT_MODEL))
    }

    val LASER_SIGHT = item("laser_sight") {
        GunAttachmentItem(
            GunAttachment(
                AttachmentSlot.Side,
                laser = LaserOptions(hipSpreadFactor = 0.55, color = 0xFF2418)
            )
        )
    }

    val RANGEFINDER = item("rangefinder") {
        GunAttachmentItem(
            GunAttachment(
                AttachmentSlot.Side,
                rangefinder = RangefinderOptions(maximumDistance = Quantity(800.0, METER))
            )
        )
    }

    val COILGUN_SHOT_SOUND = soundEventVariableRange("coilgun.shot")
    val RAILGUN_SHOT_SOUND = soundEventVariableRange("railgun.shot")
    val RAILGUN_DISTANT_SHOT_SOUND = soundEventVariableRange("railgun.distant_shot")
    val RAILGUN_SEQUENCE_SOUND = soundEventVariableRange("railgun.sequence")
    val GUN_CHARGING_SOUND = soundEventVariableRange("gun.charging")
    val SLUG_PASSING_SOUND = soundEventVariableRange("gun.passing")
    val SONIC_BOOM_SOUND = soundEventVariableRange("gun.sonic_boom")
    val METAL_IMPACT_SOUND = soundEventVariableRange("gun.metal_impact")
    val STONE_IMPACT_SOUND = soundEventVariableRange("gun.stone_impact")
    val HEAVY_IMPACT_SOUND = soundEventVariableRange("gun.heavy_impact")

    val ELECTRIC_COILGUN_OPTIONS = ElectricGunOptions(
        storeCapacity = Quantity(12.0, KILO * JOULE),
        chargingPower = Quantity(1.0, KILO * WATT),
        shotEnergy = Quantity(2.0, KILO * JOULE),
        ammunition = { Items.IRON_NUGGET },
        ballistics = BallisticOptions(
            mass = Quantity(9.0, GRAM),
            muzzleSpeed = Quantity(95.0, METER_PER_SECOND),
            speedVariation = 0.012,
            drag = 0.0022,
            flatDistance = Quantity(40.0, METER),
            maximumDistance = Quantity(220.0, METER),
            damage = 12.0,
            penetration = Quantity(4.0, MILLI * METER),
            maximumTargets = 3,
            pierceFactor = 0.6,
            knockback = 0.25,
            breaksBlocks = false
        ),
        chargingSound = GUN_CHARGING_SOUND
    )

    val COILGUN_OPTIONS = GunOptions(
        cooldownTicks = 12,
        aimTime = Quantity(0.25, SECOND),
        accuracy = GunAccuracyOptions(
            hipSpread = 1.8,
            aimedSpread = 0.16,
            movementSpread = 0.45,
            airborneSpread = 4.0,
            turningSpread = 0.012,
            shotSpread = 1.6,
            heartbeatSpread = 1.1,
            crouchingFactor = 0.7
        ),
        damageType = GunDamage.SLUG,
        recoil = GunRecoilOptions(
            pitch = 2.2,
            yaw = 0.7,
            climb = 0.5,
            roll = 1.3,
            kickback = 0.13,
            push = 0.0
        ),
        sounds = GunSounds(
            shot = GunReport(COILGUN_SHOT_SOUND, Quantity(64.0, METER)),
            passing = SLUG_PASSING_SOUND
        ),
        slots = listOf(AttachmentSlot.Sight, AttachmentSlot.Side),
        defaultAttachments = listOf(IRON_SIGHTS)
    )

    val COILGUN = item("coilgun") { ElectricGunItem(COILGUN_OPTIONS, ELECTRIC_COILGUN_OPTIONS) }

    val TUNGSTEN_SABOT = itemDefault("tungsten_sabot")

    val ELECTRIC_RAILGUN_OPTIONS = ElectricGunOptions(
        storeCapacity = Quantity(200.0, KILO * JOULE),
        chargingPower = Quantity(5.0, KILO * WATT),
        shotEnergy = Quantity(50.0, KILO * JOULE),
        ammunition = TUNGSTEN_SABOT,
        ballistics = BallisticOptions(
            mass = Quantity(14.0, GRAM),
            muzzleSpeed = Quantity(1900.0, METER_PER_SECOND),
            speedVariation = 0.004,
            drag = 0.0002,
            flatDistance = Quantity(400.0, METER),
            maximumDistance = Quantity(320.0, METER),
            damage = 130.0,
            penetration = Quantity(60.0, MILLI * METER),
            maximumTargets = 6,
            pierceFactor = 0.8,
            knockback = 1.6,
            breaksBlocks = true
        ),
        chargingSound = GUN_CHARGING_SOUND
    )

    val RAILGUN_OPTIONS = GunOptions(
        sequenceTicks = 19,
        cooldownTicks = 50,
        aimTime = Quantity(0.5, SECOND),
        accuracy = GunAccuracyOptions(
            hipSpread = 3.0,
            aimedSpread = 0.05,
            movementSpread = 0.8,
            airborneSpread = 6.0,
            turningSpread = 0.012,
            shotSpread = 4.0,
            heartbeatSpread = 1.2,
            crouchingFactor = 0.6
        ),
        damageType = GunDamage.SABOT,
        recoil = GunRecoilOptions(
            pitch = 8.5,
            yaw = 2.4,
            climb = 2.6,
            roll = 4.5,
            kickback = 0.34,
            push = 0.55
        ),
        sounds = GunSounds(
            shot = GunReport(RAILGUN_SHOT_SOUND, Quantity(160.0, METER), RAILGUN_DISTANT_SHOT_SOUND),
            sequence = RAILGUN_SEQUENCE_SOUND
        ),
        slots = listOf(AttachmentSlot.Sight, AttachmentSlot.Side),
        defaultAttachments = listOf(IRON_SIGHTS)
    )

    val RAILGUN = item("railgun") { ElectricGunItem(RAILGUN_OPTIONS, ELECTRIC_RAILGUN_OPTIONS) }

    val GUN_TABLE = blockAndItem<Block>("gun_table") { GunTableBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)
        .withSelfDrop()

    val GUN_TABLE_MENU = menu("gun_table", ::GunTableMenu)

    val PLATE_OPTIONS = PlateOptions(
        kinds = listOf(
            PlateKind(Eln2ConventionTags.PLATE_STEEL, ArmorMaterial.Steel, Quantity(7.85, G_PER_CM3)),
            PlateKind(Eln2ConventionTags.PLATE_IRON, ArmorMaterial.Iron, Quantity(7.87, G_PER_CM3)),
            PlateKind(Eln2ConventionTags.PLATE_BORON_CARBIDE, ArmorMaterial.BoronCarbide, Quantity(2.52, G_PER_CM3)),
            PlateKind(
                Eln2ConventionTags.PLATE_SILICON_CARBIDE, ArmorMaterial.SiliconCarbide, Quantity(3.21, G_PER_CM3)
            ),
            PlateKind(Eln2ConventionTags.PLATE_ALUMINA, ArmorMaterial.Alumina, Quantity(3.95, G_PER_CM3)),
            PlateKind(Eln2ConventionTags.PLATE_ALUMINIUM, ArmorMaterial.Aluminium, Quantity(2.7, G_PER_CM3)),
            PlateKind(Eln2ConventionTags.PLATE_TITANIUM, ArmorMaterial.Titanium, Quantity(4.51, G_PER_CM3))
        ),
        thickness = Quantity(5.0, MILLI * METER)
    )

    val PLATE_CARRIER_OPTIONS = PlateCarrierOptions(
        plates = PLATE_OPTIONS,
        plateArea = Quantity(0.075, METER2),
        armorPerPlate = 2.0,
        toughnessPerPlate = 0.5,
        slowdownPerKilogram = 0.01,
        coveredHeight = 0.4..0.82,
        coveredAngle = 65.0,
        bluntFactor = 0.12
    )

    val PLATE_CARRIER = item("plate_carrier") { PlateCarrierItem(PLATE_CARRIER_OPTIONS) }

    val BALLISTIC_TEST_TARGET_OPTIONS = BallisticTestTargetOptions(
        plates = PLATE_OPTIONS,
        maximumPlates = 16,
        maximumMarks = 24
    )

    val BALLISTIC_TEST_TARGET = blockAndItem<Block>("ballistic_test_target") { BallisticTestTargetBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)
        .withSelfDrop()

    val BALLISTIC_TEST_TARGET_BLOCK_ENTITY = blockEntityOnly(
        "ballistic_test_target", BALLISTIC_TEST_TARGET, ::BallisticTestTargetBlockEntity
    )

    val CHAINSAW_OPTIONS = ChainsawOptions(
        storeCapacity = Quantity(30.0, KILO * JOULE),
        chargingPower = Quantity(400.0, WATT),
        energyPerBlock = Quantity(500.0, JOULE),
        woodSpeed = 14.0f,
        leavesSpeed = 20.0f,
        maximumLogs = 160,
        maximumSpread = 6,
        minimumLeaves = 6
    )

    val CHAINSAW = item("chainsaw") { ChainsawItem(CHAINSAW_OPTIONS) }

    val CHAINSAW_CUT_SOUND = soundEventVariableRange("chainsaw.cut")

    val EXOSKELETON_OPTIONS = ExoskeletonOptions(
        storeCapacity = Quantity(20.0, KILO * JOULE),
        restartEnergy = Quantity(2.0, KILO * JOULE),
        chargingPower = Quantity(400.0, WATT),
        walkingPower = Quantity(100.0, WATT),
        sprintingPower = Quantity(250.0, WATT),
        jumpEnergy = Quantity(800.0, JOULE),
        fallEnergyPerMeter = Quantity(800.0, JOULE),
        speedBonus = 0.3,
        stepHeightBonus = 0.5,
        jumpVelocityBonus = 0.14
    )

    val OXYGEN_TANK_OPTIONS = OxygenTankOptions(capacity = 4000, ticksPerMillibucket = 5)

    val DIVING_HELMET = item("diving_helmet") { DivingHelmetItem() }

    val OXYGEN_TANK = item("oxygen_tank") { OxygenTankItem(OXYGEN_TANK_OPTIONS) }

    val CARBIDE_LAMP_OPTIONS = CarbideLampOptions(
        ticksPerCarbide = 12000,
        ticksPerCreosote = 6000,
        creosoteBrightness = 0.45f,
        intensity = 0.7f,
        range = 20.0f,
        halfAngle = 42.0f,
        color = Vector3f(1.0f, 0.88f, 0.62f)
    )

    val MINERS_HELMET = item("miners_helmet") { MinersHelmetItem(CARBIDE_LAMP_OPTIONS) }

    val EXOSKELETON = item("exoskeleton") {
        ExoskeletonItem(EXOSKELETON_OPTIONS)
    }

    //#region Metal Equipment

    val METAL_EQUIPMENT = LinkedHashSet<MetalEquipment>()

    private fun metalEquipment(
        metal: String,
        ingot: TagKey<Item>,
        tint: MyColor,
        toolOptions: MetalToolOptions,
        armorOptions: MetalArmorOptions
    ): MetalEquipment {
        val tier = toolOptions.createTier(ingot)
        val armorMaterial = MetalArmorMaterial(metal, ingot, armorOptions)

        fun <T : Item> tool(name: String, supplier: () -> T) =
            item("${metal}_$name", supplier).withItemTint(MetalEquipment.TOOL_METAL_LAYER, tint)

        fun armor(name: String, type: ArmorItem.Type) =
            item("${metal}_$name") { ArmorItem(armorMaterial, type, Item.Properties()) }.withItemTint(0, tint)

        val equipment = MetalEquipment(
            ingot,
            sword = tool("sword") { SwordItem(tier, 3, -2.4f, Item.Properties()) },
            pickaxe = tool("pickaxe") { PickaxeItem(tier, 1, -2.8f, Item.Properties()) },
            axe = tool("axe") {
                AxeItem(tier, toolOptions.axeDamage - toolOptions.damageBonus, -3.1f, Item.Properties())
            },
            shovel = tool("shovel") { ShovelItem(tier, 1.5f, -3.0f, Item.Properties()) },
            hoe = tool("hoe") { HoeItem(tier, -2, -1.0f, Item.Properties()) },
            helmet = armor("helmet", ArmorItem.Type.HELMET),
            chestplate = armor("chestplate", ArmorItem.Type.CHESTPLATE),
            leggings = armor("leggings", ArmorItem.Type.LEGGINGS),
            boots = armor("boots", ArmorItem.Type.BOOTS)
        )

        METAL_EQUIPMENT.addUnique(equipment)

        return equipment
    }

    val BRONZE_EQUIPMENT = metalEquipment(
        "bronze",
        Eln2ConventionTags.INGOT_BRONZE,
        MyColor(255, 182, 100),
        MetalToolOptions(durability = 235, speed = 6.0f, damageBonus = 2.0f, enchantmentValue = 14),
        MetalArmorOptions(
            durabilityFactor = 14,
            helmetDefense = 2,
            chestplateDefense = 6,
            leggingsDefense = 5,
            bootsDefense = 2,
            toughness = 0.0f,
            enchantmentValue = 9
        )
    )

    val STEEL_EQUIPMENT = metalEquipment(
        "steel",
        Eln2ConventionTags.INGOT_STEEL,
        MyColor(205, 218, 238),
        MetalToolOptions(durability = 900, speed = 7.0f, damageBonus = 2.5f, enchantmentValue = 12),
        MetalArmorOptions(
            durabilityFactor = 24,
            helmetDefense = 3,
            chestplateDefense = 7,
            leggingsDefense = 6,
            bootsDefense = 2,
            toughness = 1.0f,
            enchantmentValue = 9
        )
    )

    //#endregion

    override fun setupScreens() {
        MenuScreens.register(GUN_TABLE_MENU.get(), ::GunTableScreen)
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(BALLISTIC_TEST_TARGET_BLOCK_ENTITY.get(), ::BallisticTestTargetRenderer)
    }

    init {
        assignCategory(
            ItemCategory.Gear,
            HANDBOOK, WRENCH, SCREWDRIVER, DRILL, CHAINSAW, FLASHLIGHT, MINERS_COMPASS, METAL_DETECTOR,
            COILGUN, RAILGUN, TUNGSTEN_SABOT, IRON_SIGHTS, SCOPE, GUN_FLASHLIGHT, LASER_SIGHT, RANGEFINDER,
            GUN_TABLE.item, BALLISTIC_TEST_TARGET.item,
            PLATE_CARRIER, EXOSKELETON, DIVING_HELMET, OXYGEN_TANK, MINERS_HELMET
        )

        METAL_EQUIPMENT.forEach {
            assignCategory(ItemCategory.Gear, *it.items.toTypedArray())
        }
    }
}
