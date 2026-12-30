package org.eln2.mc.common.content.modules

import net.minecraft.tags.BlockTags
import net.minecraft.world.level.block.Block
import net.minecraftforge.client.event.EntityRenderersEvent
import org.ageseries.libage.data.*
import org.eln2.mc.client.guns.GunTurretRenderer
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.content.guns.AttachmentSlot
import org.eln2.mc.common.content.guns.BallisticOptions
import org.eln2.mc.common.content.guns.Caliber
import org.eln2.mc.common.content.guns.CartridgeItem
import org.eln2.mc.common.content.guns.FirearmItem
import org.eln2.mc.common.content.guns.FirearmOptions
import org.eln2.mc.common.content.guns.GunAccuracyOptions
import org.eln2.mc.common.content.guns.GunAttachment
import org.eln2.mc.common.content.guns.GunAttachmentItem
import org.eln2.mc.common.content.guns.GunDamage
import org.eln2.mc.common.content.guns.GunOptions
import org.eln2.mc.common.content.guns.GunRecoilOptions
import org.eln2.mc.common.content.guns.GunReport
import org.eln2.mc.common.content.guns.GunSounds
import org.eln2.mc.common.content.guns.GunTurretBlock
import org.eln2.mc.common.content.guns.GunTurretBlockEntity
import org.eln2.mc.common.content.guns.GunTurretOptions
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.modules.ContentManager.withTagDatagen
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.common.items.ItemRegistry.item
import org.eln2.mc.common.items.ItemRegistry.itemDefault
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange

object Eln2Firearms : ContentModule() {
    val SMOKELESS_POWDER = itemDefault("smokeless_powder")
    val CARTRIDGE_CASE = itemDefault("cartridge_case")

    val RIFLE_CARTRIDGE = cartridge(
        "rifle_cartridge", Caliber.Rifle,
        mass = 9.5, muzzleSpeed = 830.0, drag = 0.0011, damage = 7.0, penetration = 4.5
    )

    val SUBSONIC_RIFLE_CARTRIDGE = cartridge(
        "subsonic_rifle_cartridge", Caliber.Rifle,
        mass = 13.0, muzzleSpeed = 310.0, drag = 0.0006, damage = 6.0, penetration = 2.0
    )

    val ARMOR_PIERCING_RIFLE_CARTRIDGE = cartridge(
        "armor_piercing_rifle_cartridge", Caliber.Rifle,
        mass = 9.8, muzzleSpeed = 820.0, drag = 0.0011, damage = 6.0, penetration = 8.5
    )

    val HEAVY_CARTRIDGE = cartridge(
        "heavy_cartridge", Caliber.Heavy,
        mass = 16.0, muzzleSpeed = 900.0, drag = 0.0006, damage = 26.0, penetration = 6.5
    )

    val ARMOR_PIERCING_HEAVY_CARTRIDGE = cartridge(
        "armor_piercing_heavy_cartridge", Caliber.Heavy,
        mass = 16.5, muzzleSpeed = 890.0, drag = 0.0006, damage = 23.0, penetration = 14.0
    )

    val DEPLETED_URANIUM_CARTRIDGE = cartridge(
        "depleted_uranium_cartridge", Caliber.Heavy,
        mass = 21.0, muzzleSpeed = 820.0, drag = 0.0005, damage = 24.0, penetration = 20.0, isPyrophoric = true
    )

    val SUPPRESSOR = item("suppressor") {
        GunAttachmentItem(GunAttachment(AttachmentSlot.Muzzle, isSuppressor = true))
    }

    val AUTOMATIC_RIFLE_SHOT_SOUND = soundEventVariableRange("automatic_rifle.shot")
    val AUTOMATIC_RIFLE_DISTANT_SHOT_SOUND = soundEventVariableRange("automatic_rifle.distant_shot")
    val AUTOMATIC_RIFLE_SUPPRESSED_SHOT_SOUND = soundEventVariableRange("automatic_rifle.suppressed_shot")
    val AUTOMATIC_RIFLE_RELOAD_SOUND = soundEventVariableRange("automatic_rifle.reload")
    val SNIPER_RIFLE_SHOT_SOUND = soundEventVariableRange("sniper_rifle.shot")
    val SNIPER_RIFLE_DISTANT_SHOT_SOUND = soundEventVariableRange("sniper_rifle.distant_shot")
    val SNIPER_RIFLE_SUPPRESSED_SHOT_SOUND = soundEventVariableRange("sniper_rifle.suppressed_shot")
    val SNIPER_RIFLE_RELOAD_SOUND = soundEventVariableRange("sniper_rifle.reload")
    val SNIPER_RIFLE_BOLT_SOUND = soundEventVariableRange("sniper_rifle.bolt")
    val CRACK_SOUND = soundEventVariableRange("gun.crack")
    val WHIZZ_SOUND = soundEventVariableRange("gun.whizz")
    val RICOCHET_SOUND = soundEventVariableRange("gun.ricochet")

    val AUTOMATIC_RIFLE = item("automatic_rifle") {
        FirearmItem(
            GunOptions(
                cooldownTicks = 2,
                aimTime = Quantity(0.25, SECOND),
                accuracy = GunAccuracyOptions(
                    hipSpread = 2.2,
                    aimedSpread = 0.12,
                    movementSpread = 0.5,
                    airborneSpread = 5.0,
                    turningSpread = 0.012,
                    shotSpread = 0.3,
                    heartbeatSpread = 1.1,
                    crouchingFactor = 0.7
                ),
                damageType = GunDamage.SLUG,
                recoil = GunRecoilOptions(
                    pitch = 0.75,
                    yaw = 0.45,
                    climb = 0.28,
                    roll = 0.8,
                    kickback = 0.07,
                    push = 0.0
                ),
                sounds = GunSounds(
                    shot = GunReport(
                        AUTOMATIC_RIFLE_SHOT_SOUND, Quantity(160.0, METER), AUTOMATIC_RIFLE_DISTANT_SHOT_SOUND
                    ),
                    suppressedShot = GunReport(AUTOMATIC_RIFLE_SUPPRESSED_SHOT_SOUND, Quantity(24.0, METER)),
                    passing = WHIZZ_SOUND
                ),
                slots = listOf(AttachmentSlot.Sight, AttachmentSlot.Side, AttachmentSlot.Muzzle),
                defaultAttachments = listOf(Eln2Tools.IRON_SIGHTS),
                isAutomatic = true
            ),
            FirearmOptions(
                caliber = Caliber.Rifle,
                capacity = 20,
                reloadTicks = 46,
                reloadSound = AUTOMATIC_RIFLE_RELOAD_SOUND,
                defaultCartridge = RIFLE_CARTRIDGE
            )
        )
    }

    val SNIPER_RIFLE = item("sniper_rifle") {
        FirearmItem(
            GunOptions(
                cooldownTicks = 28,
                aimTime = Quantity(0.45, SECOND),
                accuracy = GunAccuracyOptions(
                    hipSpread = 3.5,
                    aimedSpread = 0.02,
                    movementSpread = 0.8,
                    airborneSpread = 6.0,
                    turningSpread = 0.012,
                    shotSpread = 3.0,
                    heartbeatSpread = 1.2,
                    crouchingFactor = 0.5
                ),
                damageType = GunDamage.SLUG,
                recoil = GunRecoilOptions(
                    pitch = 4.8,
                    yaw = 1.1,
                    climb = 1.2,
                    roll = 2.4,
                    kickback = 0.22,
                    push = 0.12
                ),
                sounds = GunSounds(
                    shot = GunReport(
                        SNIPER_RIFLE_SHOT_SOUND, Quantity(224.0, METER), SNIPER_RIFLE_DISTANT_SHOT_SOUND
                    ),
                    suppressedShot = GunReport(SNIPER_RIFLE_SUPPRESSED_SHOT_SOUND, Quantity(32.0, METER)),
                    cycle = SNIPER_RIFLE_BOLT_SOUND,
                    passing = WHIZZ_SOUND
                ),
                slots = listOf(AttachmentSlot.Sight, AttachmentSlot.Side, AttachmentSlot.Muzzle),
                defaultAttachments = listOf(Eln2Tools.SCOPE)
            ),
            FirearmOptions(
                caliber = Caliber.Heavy,
                capacity = 5,
                reloadTicks = 56,
                reloadSound = SNIPER_RIFLE_RELOAD_SOUND,
                defaultCartridge = HEAVY_CARTRIDGE
            )
        )
    }

    val GUN_TURRET_OPTIONS = GunTurretOptions(
        range = Quantity(256.0, METER),
        turnRate = 240.0,
        pitches = -60.0..35.0
    )

    /**
     * Has no recipe, because its shots are free.
     * */
    val GUN_TURRET = blockAndItem<Block>("gun_turret") { GunTurretBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)
        .withSelfDrop()

    val GUN_TURRET_BLOCK_ENTITY = blockEntityOnly(
        "gun_turret", GUN_TURRET, ::GunTurretBlockEntity
    )

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(GUN_TURRET_BLOCK_ENTITY.get()) { GunTurretRenderer() }
    }

    private fun cartridge(
        name: String,
        caliber: Caliber,
        mass: Double,
        muzzleSpeed: Double,
        drag: Double,
        damage: Double,
        penetration: Double,
        isPyrophoric: Boolean = false
    ) = item(name) {
        CartridgeItem(
            caliber,
            BallisticOptions(
                mass = Quantity(mass, GRAM),
                muzzleSpeed = Quantity(muzzleSpeed, METER_PER_SECOND),
                speedVariation = 0.004,
                drag = drag,
                flatDistance = Quantity(0.0, METER),
                maximumDistance = Quantity(800.0, METER),
                damage = damage,
                penetration = Quantity(penetration, MILLI * METER),
                maximumTargets = 2,
                pierceFactor = 0.5,
                knockback = 0.1,
                breaksBlocks = false,
                gravityFactor = 3.0,
                isPyrophoric = isPyrophoric
            )
        )
    }

    init {
        assignCategory(
            ItemCategory.Gear,
            AUTOMATIC_RIFLE, SNIPER_RIFLE, SUPPRESSOR,
            RIFLE_CARTRIDGE, SUBSONIC_RIFLE_CARTRIDGE, ARMOR_PIERCING_RIFLE_CARTRIDGE,
            HEAVY_CARTRIDGE, ARMOR_PIERCING_HEAVY_CARTRIDGE, DEPLETED_URANIUM_CARTRIDGE,
            CARTRIDGE_CASE, SMOKELESS_POWDER, GUN_TURRET.item
        )
    }
}
