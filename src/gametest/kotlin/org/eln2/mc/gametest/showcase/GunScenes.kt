package org.eln2.mc.gametest.showcase

import com.mojang.authlib.GameProfile
import net.minecraft.client.CameraType
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.player.RemotePlayer
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.Difficulty
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.eln2.mc.LOG
import org.eln2.mc.client.guns.GunChargingSound
import org.eln2.mc.client.guns.GunClient
import org.eln2.mc.client.guns.GunEffects
import org.eln2.mc.client.guns.GunMenuScreen
import org.eln2.mc.client.guns.CreatureView
import org.eln2.mc.client.guns.GunActionSound
import org.eln2.mc.client.guns.createSoundAtListener
import org.eln2.mc.common.content.guns.AttachmentSlot
import org.eln2.mc.common.content.guns.BallisticTestTargetBlockEntity
import org.eln2.mc.common.content.guns.CartridgeItem
import org.eln2.mc.common.content.guns.ElectricGunItem
import org.eln2.mc.common.content.guns.FirearmItem
import org.eln2.mc.common.content.guns.GunAttachments
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.guns.GunReloadRequest
import org.eln2.mc.common.content.guns.GunTableMenu
import org.eln2.mc.common.content.guns.GunTableScreen
import org.eln2.mc.common.content.guns.GunTurretBlockEntity
import org.eln2.mc.common.content.modules.Eln2Firearms
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.network.Networking
import java.util.UUID

object GunScenes {
    private val SHOOTER = Vec3(4.5, 1.62, 46.5)
    private val TARGET = Vec3(4.5, 1.3, 20.5)
    private val FAR_TARGET = Vec3(4.5, 7.0, -103.0)
    private const val FAR_WALL = -150
    private const val FAR_GOLEM = -70
    private const val FAR_RENDER_DISTANCE = 14
    private const val NEAR_RENDER_DISTANCE = 6
    private const val CLICKING_TICKS = 400
    private const val KICK_THRESHOLD = 0.04f
    private const val FIREARM_CARTRIDGES = 64

    private enum class Setup {
        IronSights,
        ScopeAndLight,
        Laser,
        ScopeAndLaser,
        ScopeAndRangefinder,
        Rangefinder,
        Suppressor
    }

    @Volatile
    private var setup = Setup.IronSights

    private var isTriggerClicked = false
    private var wasKicked = false
    private var kicks = 0

    private fun look(minecraft: Minecraft, camera: CameraType = CameraType.FIRST_PERSON, isAiming: Boolean = false) {
        minecraft.setScreen(null)
        minecraft.toasts.clear()
        minecraft.gui.chat.clearMessages(true)
        minecraft.options.cameraType = camera
        minecraft.options.hideGui = false
        minecraft.options.keyUse.isDown = isAiming
    }

    private fun shoot(minecraft: Minecraft) {
        val player = checkNotNull(minecraft.player)

        GunClient.pullTrigger(player, player.mainHandItem.item as GunItem)
    }

    private fun checkGunSounds(minecraft: Minecraft) {
        val player = checkNotNull(minecraft.player)
        val stranger = RemotePlayer(checkNotNull(minecraft.level), GameProfile(UUID.randomUUID(), "stranger"))
        val sounds = Eln2Tools.RAILGUN.get().options.sounds
        val sequence = checkNotNull(sounds.sequence).get()
        val charging = Eln2Tools.ELECTRIC_RAILGUN_OPTIONS.chargingSound.get()

        stranger.setPos(player.x + 3.0, player.y, player.z)

        listOf(
            GunActionSound(CreatureView(player), sequence),
            GunChargingSound(player, charging),
            createSoundAtListener(sounds.shot.sound.get(), 1.0)
        ).forEach {
            check(it.isRelative && it.attenuation == SoundInstance.Attenuation.NONE && it.x == 0.0 && it.z == 0.0) {
                "The own gun has a direction: ${it.location}"
            }
        }

        listOf(
            GunActionSound(CreatureView(stranger), sequence),
            GunChargingSound(stranger, charging)
        ).forEach {
            check(!it.isRelative && it.attenuation == SoundInstance.Attenuation.LINEAR && it.x == stranger.x) {
                "The gun of another player has no direction: ${it.location}"
            }
        }
    }

    private fun lane(name: String, delay: Int, action: (Minecraft) -> Unit) =
        Shot(name, SHOOTER, TARGET, delay, action)

    private fun SceneBuilder.buildRange(gun: GunItem): () -> Unit {
        floor(9, 50)

        for (x in 0..8) {
            for (y in 0..5) {
                level.setBlockAndUpdate(position(x, y, 0), Blocks.STONE_BRICKS.defaultBlockState())
            }
        }

        for (z in listOf(8, 20, 34)) {
            val target = checkNotNull(EntityType.IRON_GOLEM.create(level))
            val position = position(if (z == 20) 4 else 2, 0, z)

            target.isNoAi = true
            target.getAttribute(Attributes.MAX_HEALTH)?.baseValue = 1000.0
            target.health = 1000.0f
            target.moveTo(position.x + 0.5, position.y.toDouble(), position.z + 0.5, 0.0f, 0.0f)
            level.addFreshEntity(target)
        }

        return equip(gun, Setup.IronSights)
    }

    private fun SceneBuilder.buildLaserCourse(): () -> Unit {
        floor(9, 50)

        for (x in -6..15) {
            for (y in 0..14) {
                level.setBlockAndUpdate(position(x, y, -104), Blocks.STONE_BRICKS.defaultBlockState())
            }
        }

        for (z in 30..44) {
            for (y in 0..3) {
                level.setBlockAndUpdate(position(6, y, z), Blocks.STONE_BRICKS.defaultBlockState())
            }
        }

        for (step in 0..3) {
            for (x in 0..3) {
                for (y in 0..step) {
                    level.setBlockAndUpdate(position(x, y, 38 - 2 * step), Blocks.GRASS_BLOCK.defaultBlockState())
                    level.setBlockAndUpdate(position(x, y, 37 - 2 * step), Blocks.GRASS_BLOCK.defaultBlockState())
                }
            }
        }

        return equip(Eln2Tools.COILGUN.get(), Setup.Laser)
    }

    private fun SceneBuilder.equip(gun: GunItem, initialSetup: Setup): () -> Unit {
        setup = initialSetup
        player.setGameMode(GameType.CREATIVE)
        player.setItemInHand(InteractionHand.MAIN_HAND, createGun(gun))

        var installed = setup

        return {
            if (setup != installed) {
                installed = setup
                player.setItemInHand(InteractionHand.MAIN_HAND, createGun(gun))
            }
        }
    }

    private fun createGun(gun: GunItem) = ItemStack(gun).also {
        if (gun is ElectricGunItem) {
            gun.setEnergy(it, 0.7 * !gun.storeCapacity)
        }

        when (setup) {
            Setup.IronSights -> { }
            Setup.Suppressor ->
                GunAttachments.set(it, AttachmentSlot.Muzzle, ItemStack(Eln2Firearms.SUPPRESSOR.get()))
            Setup.ScopeAndLight -> {
                GunAttachments.set(it, AttachmentSlot.Sight, ItemStack(Eln2Tools.SCOPE.get()))
                GunAttachments.set(it, AttachmentSlot.Side, ItemStack(Eln2Tools.GUN_FLASHLIGHT.get()))
            }
            Setup.Laser -> GunAttachments.set(it, AttachmentSlot.Side, ItemStack(Eln2Tools.LASER_SIGHT.get()))
            Setup.ScopeAndLaser -> {
                GunAttachments.set(it, AttachmentSlot.Sight, ItemStack(Eln2Tools.SCOPE.get()))
                GunAttachments.set(it, AttachmentSlot.Side, ItemStack(Eln2Tools.LASER_SIGHT.get()))
            }
            Setup.ScopeAndRangefinder -> {
                GunAttachments.set(it, AttachmentSlot.Sight, ItemStack(Eln2Tools.SCOPE.get()))
                GunAttachments.set(it, AttachmentSlot.Side, ItemStack(Eln2Tools.RANGEFINDER.get()))
            }
            Setup.Rangefinder -> {
                GunAttachments.set(it, AttachmentSlot.Sight, ItemStack(Eln2Tools.IRON_SIGHTS.get()))
                GunAttachments.set(it, AttachmentSlot.Side, ItemStack(Eln2Tools.RANGEFINDER.get()))
            }
        }
    }

    private fun SceneBuilder.buildTargets(firstX: Int, vararg plates: Pair<Item, Int>): () -> Unit {
        val equipGun = buildRange(Eln2Tools.RAILGUN.get())

        fun placeTarget(x: Int, z: Int, plate: Item, count: Int) {
            val target = position(x, 1, z)

            level.setBlockAndUpdate(target.below(), Blocks.STONE_BRICKS.defaultBlockState())

            level.setBlockAndUpdate(
                target,
                Eln2Tools.BALLISTIC_TEST_TARGET.block.get().defaultBlockState()
                    .setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH)
            )

            repeat(count) {
                (level.getBlockEntity(target) as BallisticTestTargetBlockEntity).insertPlate(ItemStack(plate))
            }
        }

        plates.forEachIndexed { index, (plate, count) ->
            placeTarget(firstX + index, 42, plate, count)
        }

        return equipGun
    }

    private fun target(name: String, x: Double, delay: Int, action: (Minecraft) -> Unit = { }) =
        Shot(name, Vec3(x, 1.7, 44.6), Vec3(x, 1.4, 42.5), delay, action)

    private val TEST_TARGET = Scene(
        "test_target",
        listOf(
            target("before", 4.5, 60) { look(it) },
            target("charging", 4.5, 40) { shoot(it) },
            target("steel", 4.5, 40),
            target("iron_charging", 3.5, 40) { shoot(it) },
            target("iron", 3.5, 30),
            target("paper_charging", 5.6, 40) { shoot(it) },
            target("paper", 5.6, 30),
            Shot("overview", Vec3(6.8, 2.4, 45.2), Vec3(4.5, 1.4, 42.5), 40) { it.options.hideGui = true },
            Shot("behind", Vec3(3.2, 2.0, 40.6), Vec3(4.3, 1.4, 42.5), 20) { }
        )
    ) {
        buildTargets(
            3,
            Eln2Ingredients.IRON_PLATE.get() to 6,
            Eln2Ingredients.STEEL_PLATE.get() to 16,
            Items.AIR to 0
        )
    }

    private val TEST_TARGET_PLATES = Scene(
        "test_target_plates",
        listOf("boron_carbide", "silicon_carbide", "alumina", "aluminium", "titanium").flatMapIndexed { index, name ->
            val x = 2.5 + index

            listOf(
                target("${name}_charging", x, 40) { shoot(it) },
                target(name, x, 30)
            )
        } + listOf(
            Shot("overview", Vec3(5.6, 2.2, 45.0), Vec3(4.5, 1.4, 42.5), 40) { it.options.hideGui = true },
            Shot("behind", Vec3(3.4, 2.2, 40.0), Vec3(4.5, 1.4, 42.5), 20) { }
        )
    ) {
        buildTargets(
            2,
            Eln2Ingredients.BORON_CARBIDE_PLATE.get() to 4,
            Eln2Ingredients.SILICON_CARBIDE_PLATE.get() to 4,
            Eln2Ingredients.ALUMINA_PLATE.get() to 4,
            Eln2Ingredients.ALUMINIUM_PLATE.get() to 12,
            Eln2Ingredients.TITANIUM_PLATE.get() to 12
        )
    }

    private val COILGUN = Scene(
        "coilgun",
        listOf(
            lane("hip", 60) { look(it) },
            lane("flash", 0) { shoot(it) },
            lane("slug", 1) { },
            lane("slug_far", 2) { },
            lane("sights", 30) { look(it, isAiming = true) },
            lane("sights_shot", 1) { shoot(it) },
            lane("scope_hip", 40) {
                look(it)
                setup = Setup.ScopeAndLight
            },
            lane("scope", 30) { look(it, isAiming = true) },
            lane("scope_shot", 2) { shoot(it) },
            lane("menu", 20) {
                look(it)
                it.gameMode?.releaseUsingItem(checkNotNull(it.player))
                it.setScreen(GunMenuScreen())
            },
            lane("table", 20) {
                val player = checkNotNull(it.player)
                val menu = GunTableMenu(0, player.inventory)

                menu.slots[0].set(player.mainHandItem.copy())
                look(it)
                it.setScreen(GunTableScreen(menu, player.inventory, Eln2Tools.GUN_TABLE.block.get().name))
            },
            lane("laser", 40) {
                look(it)
                setup = Setup.Laser
            },
            lane("behind", 30) { look(it, CameraType.THIRD_PERSON_BACK) },
            lane("behind_shot", 0) { shoot(it) },
            lane("front", 30) { look(it, CameraType.THIRD_PERSON_FRONT) }
        )
    ) { buildRange(Eln2Tools.COILGUN.get()) }

    private val RAILGUN = Scene(
        "railgun",
        listOf(
            lane("hip", 60) {
                checkGunSounds(it)
                look(it)
            },
            lane("charging", 7) { shoot(it) },
            lane("charged", 6) { },
            lane("flash", 4) { },
            lane("recovering", 8) { },
            lane("sights", 60) { look(it, isAiming = true) },
            lane("behind", 40) { look(it, CameraType.THIRD_PERSON_BACK) },
            lane("behind_charging", 13) { shoot(it) },
            lane("behind_flash", 4) { },
            lane("front", 60) { look(it, CameraType.THIRD_PERSON_FRONT) }
        )
    ) {
        level.dayTime = 13600L
        buildRange(Eln2Tools.RAILGUN.get())
    }

    private fun SceneBuilder.buildLongRange(gun: GunItem): () -> Unit {
        floor(9, 50)

        for (x in -6..15) {
            for (y in 0..14) {
                level.setBlockAndUpdate(position(x, y, FAR_WALL), Blocks.STONE_BRICKS.defaultBlockState())
            }
        }

        for ((type, x) in listOf(Pair(EntityType.IRON_GOLEM, 4), Pair(EntityType.CHICKEN, 6))) {
            val target = checkNotNull(type.create(level))
            val position = position(x, 0, FAR_GOLEM)

            level.setBlockAndUpdate(position.below(), Blocks.STONE_BRICKS.defaultBlockState())
            target.isNoAi = true
            target.moveTo(position.x + 0.5, position.y.toDouble(), position.z + 0.5, 0.0f, 0.0f)
            level.addFreshEntity(target)
        }

        return equip(gun, Setup.ScopeAndRangefinder)
    }

    private val RANGEFINDER = Scene(
        "rangefinder",
        listOf(
            Shot("golem", SHOOTER, Vec3(4.5, 1.3, FAR_GOLEM + 0.5), 160) {
                it.options.renderDistance().set(FAR_RENDER_DISTANCE)
                look(it, isAiming = true)
            },
            Shot("wall", SHOOTER, Vec3(8.5, 6.0, FAR_WALL + 1.0), 40) { look(it, isAiming = true) },
            Shot("impact", SHOOTER, Vec3(8.5, 6.0, FAR_WALL + 1.0), 6) { shoot(it) },
            Shot("dust", SHOOTER, Vec3(8.5, 6.0, FAR_WALL + 1.0), 5) { },
            Shot("sky", SHOOTER, Vec3(8.5, 60.0, FAR_WALL + 1.0), 60) { look(it, isAiming = true) },
            Shot("sights", SHOOTER, Vec3(8.5, 6.0, FAR_WALL + 1.0), 60) {
                look(it, isAiming = true)
                setup = Setup.Rangefinder
            },
            Shot("hip", SHOOTER, Vec3(8.5, 6.0, FAR_WALL + 1.0), 40) { look(it) },
            Shot("front", SHOOTER, TARGET, 40) {
                look(it, CameraType.THIRD_PERSON_FRONT)
                it.options.renderDistance().set(NEAR_RENDER_DISTANCE)
            }
        )
    ) { buildLongRange(Eln2Firearms.SNIPER_RIFLE.get()) }

    private val LASER = Scene(
        "laser",
        listOf(
            Shot("far_wall", SHOOTER, FAR_TARGET, 160) {
                it.options.renderDistance().set(FAR_RENDER_DISTANCE)
                look(it)
            },
            Shot("far_behind", SHOOTER, FAR_TARGET, 20) { look(it, CameraType.THIRD_PERSON_BACK) },
            Shot("far_sky", SHOOTER, Vec3(4.5, 30.0, -20.0), 20) { look(it, CameraType.THIRD_PERSON_BACK) },
            Shot("far_scope", SHOOTER, FAR_TARGET, 40) {
                look(it, isAiming = true)
                setup = Setup.ScopeAndLaser
            },
            Shot("wall", SHOOTER, Vec3(6.0, 1.3, 40.0), 60) {
                it.options.renderDistance().set(NEAR_RENDER_DISTANCE)
                look(it)
                setup = Setup.Laser
            },
            Shot("wall_edge", SHOOTER, Vec3(6.0, 1.3, 44.99), 20) { look(it) },
            Shot("step_top", SHOOTER, Vec3(2.0, 1.0, 38.6), 20) { look(it) },
            Shot("step_edge", SHOOTER, Vec3(2.0, 0.98, 39.0), 20) { look(it) },
            Shot("step_foot", SHOOTER, Vec3(2.0, 1.02, 37.0), 20) { look(it) },
            Shot("ground", SHOOTER, Vec3(4.5, 0.0, 20.0), 20) { look(it) },
            Shot("behind", SHOOTER, Vec3(2.0, 1.02, 37.0), 20) { look(it, CameraType.THIRD_PERSON_BACK) },
            Shot("scope_step_edge", SHOOTER, Vec3(2.0, 0.98, 39.0), 40) {
                look(it, isAiming = true)
                setup = Setup.ScopeAndLaser
            },
            Shot("scope_step_foot", SHOOTER, Vec3(2.0, 1.02, 37.0), 30) { look(it, isAiming = true) },
            Shot("scope_wall", SHOOTER, Vec3(6.0, 1.3, 40.0), 30) { look(it, isAiming = true) }
        )
    ) { buildLaserCourse() }

    private fun clickTrigger(minecraft: Minecraft) {
        if (isTriggerClicked) {
            KeyMapping.click(minecraft.options.keyAttack.key)
        }

        countKicks()
    }

    private fun countKicks() {
        val isKicked = GunClient.heldView(1.0f, true).kickback > KICK_THRESHOLD

        if (isKicked && !wasKicked) {
            kicks++
        }

        wasKicked = isKicked
    }

    private fun checkKicks(minecraft: Minecraft) {
        val player = checkNotNull(minecraft.singleplayerServer).playerList.players.first()
        val shots = Items.IRON_NUGGET.maxStackSize - player.inventory.countItem(Items.IRON_NUGGET)
        val verdict = if (shots > 0 && kicks == shots) "SHOWCASE GUN OK" else "SHOWCASE FAILED GUN"

        LOG.info("$verdict trigger clicked in every tick: $shots shots, $kicks kicks")
    }

    private val COILGUN_CLICKS = Scene(
        "coilgun_clicks",
        listOf(
            lane("ready", 40) { look(it) },
            lane("clicking", CLICKING_TICKS) {
                look(it)
                kicks = 0
                isTriggerClicked = true
            },
            lane("released", 30) {
                look(it)
                isTriggerClicked = false
            },
            lane("counted", 1, ::checkKicks)
        )
    ) {
        val equipGun = buildRange(Eln2Tools.COILGUN.get())

        player.setGameMode(GameType.SURVIVAL)
        player.inventory.setItem(9, ItemStack(Items.IRON_NUGGET, Items.IRON_NUGGET.maxStackSize))

        return@Scene {
            val gun = player.mainHandItem

            equipGun()

            if (Eln2Tools.COILGUN.get().getEnergy(gun) < 0.4 * !Eln2Tools.ELECTRIC_COILGUN_OPTIONS.storeCapacity) {
                Eln2Tools.COILGUN.get().setEnergy(gun, !Eln2Tools.ELECTRIC_COILGUN_OPTIONS.storeCapacity)
            }

            Minecraft.getInstance().let { it.execute { clickTrigger(it) } }
        }
    }

    private fun holdTrigger(minecraft: Minecraft, isHeld: Boolean) {
        minecraft.options.keyAttack.isDown = isHeld
    }

    private fun reload() = Networking.sendToServer(GunReloadRequest)

    private fun SceneBuilder.buildFirearmRange(gun: FirearmItem, cartridge: CartridgeItem): () -> Unit {
        val equipGun = buildRange(gun)

        player.setGameMode(GameType.SURVIVAL)
        player.inventory.setItem(9, ItemStack(cartridge, FIREARM_CARTRIDGES))
        gun.reload(player, player.mainHandItem)

        return {
            val previous = player.mainHandItem

            equipGun()

            if (player.mainHandItem !== previous) {
                gun.reload(player, player.mainHandItem)
            }
        }
    }

    private fun checkBurst(minecraft: Minecraft) {
        val player = checkNotNull(minecraft.singleplayerServer).playerList.players.first()
        val gun = player.mainHandItem
        val rifle = gun.item as FirearmItem
        val shots = rifle.firearm.capacity - rifle.countReadyShots(gun)
        val isSynchronized = shots == rifle.firearm.capacity && GunEffects.unconfirmedShots == 0
        val verdict = if (isSynchronized) "SHOWCASE GUN OK" else "SHOWCASE FAILED GUN"

        LOG.info("$verdict trigger held: $shots shots, ${GunEffects.unconfirmedShots} not confirmed")
    }

    private val AUTOMATIC_RIFLE = Scene(
        "automatic_rifle",
        listOf(
            lane("hip", 60) { look(it) },
            lane("flash", 0) { shoot(it) },
            lane("burst", 9) { holdTrigger(it, true) },
            lane("released", 20) { holdTrigger(it, false) },
            lane("reload_out", 16) { reload() },
            lane("reload_in", 16) { },
            lane("sights", 40) { look(it, isAiming = true) },
            lane("sights_shot", 0) { shoot(it) },
            lane("suppressor", 40) {
                look(it)
                setup = Setup.Suppressor
            },
            lane("suppressed_shot", 0) { shoot(it) },
            lane("menu", 20) {
                look(it)
                it.setScreen(GunMenuScreen())
            },
            lane("table", 20) {
                val player = checkNotNull(it.player)
                val menu = GunTableMenu(0, player.inventory)

                menu.slots[0].set(player.mainHandItem.copy())
                look(it)
                it.setScreen(GunTableScreen(menu, player.inventory, Eln2Tools.GUN_TABLE.block.get().name))
            },
            lane("behind", 30) { look(it, CameraType.THIRD_PERSON_BACK) },
            lane("behind_burst", 7) { holdTrigger(it, true) },
            lane("front", 30) {
                holdTrigger(it, false)
                look(it, CameraType.THIRD_PERSON_FRONT)
            },
            lane("reloaded", 60) {
                look(it)
                reload()
            },
            lane("emptied", 60) { holdTrigger(it, true) },
            lane("counted", 5) {
                holdTrigger(it, false)
                checkBurst(it)
            }
        )
    ) { buildFirearmRange(Eln2Firearms.AUTOMATIC_RIFLE.get(), Eln2Firearms.RIFLE_CARTRIDGE.get()) }

    private val SNIPER_RIFLE = Scene(
        "sniper_rifle",
        listOf(
            lane("hip", 60) { look(it) },
            lane("flash", 0) { shoot(it) },
            lane("bolt", 14) { },
            lane("scope", 40) { look(it, isAiming = true) },
            lane("reload_out", 18) {
                look(it)
                reload()
            },
            lane("reload_in", 28) { },
            lane("sights", 50) { setup = Setup.Suppressor },
            lane("behind", 30) { look(it, CameraType.THIRD_PERSON_BACK) },
            lane("behind_reload", 20) { reload() },
            lane("front", 60) { look(it, CameraType.THIRD_PERSON_FRONT) }
        )
    ) { buildFirearmRange(Eln2Firearms.SNIPER_RIFLE.get(), Eln2Firearms.HEAVY_CARTRIDGE.get()) }

    private fun SceneBuilder.buildTurrets() {
        val guns = listOf(
            Eln2Firearms.AUTOMATIC_RIFLE.get() to Setup.Suppressor,
            Eln2Firearms.SNIPER_RIFLE.get() to Setup.ScopeAndLaser,
            Eln2Tools.COILGUN.get() to Setup.ScopeAndLight,
            Eln2Tools.RAILGUN.get() to Setup.Laser
        )

        floor(13, 50)
        level.dayTime = 13400L

        for (x in 0..12) {
            for (y in 0..5) {
                level.setBlockAndUpdate(position(x, y, 0), Blocks.STONE_BRICKS.defaultBlockState())
            }
        }

        guns.forEachIndexed { index, (gun, attachments) ->
            val turret = position(1 + 3 * index, 0, 30)

            level.setBlockAndUpdate(turret, Eln2Firearms.GUN_TURRET.block.get().defaultBlockState())
            setup = attachments
            (level.getBlockEntity(turret) as GunTurretBlockEntity).exchangeGun(createGun(gun))
        }
    }

    private fun placeTurretTargets(minecraft: Minecraft) {
        val server = checkNotNull(minecraft.singleplayerServer)

        server.execute {
            val level = server.playerList.players.first().serverLevel()

            server.setDifficulty(Difficulty.NORMAL, true)

            level.getEntitiesOfClass(ArmorStand::class.java, AABB(BlockPos.ZERO).inflate(1000.0)).forEach { stand ->
                val husk = checkNotNull(EntityType.HUSK.create(level))

                husk.isNoAi = true
                husk.getAttribute(Attributes.MAX_HEALTH)?.baseValue = 1000.0
                husk.health = 1000.0f
                husk.moveTo(stand.x, stand.y, stand.z, 0.0f, 0.0f)
                level.addFreshEntity(husk)
                stand.discard()
            }
        }
    }

    private val TURRETS = Scene(
        "turrets",
        listOf(
            Shot("waiting", Vec3(-1.5, 2.6, 35.5), Vec3(5.0, 1.0, 29.0), 60) {
                look(it)
                it.options.hideGui = true
            },
            Shot("rifle", Vec3(3.2, 1.9, 28.4), Vec3(1.5, 1.0, 30.5), 40),
            Shot("railgun", Vec3(12.4, 1.9, 32.6), Vec3(10.5, 1.0, 30.5), 40),
            Shot("aiming", Vec3(-1.5, 2.6, 35.5), Vec3(5.0, 1.0, 26.0), 14, ::placeTurretTargets),
            Shot("shooting", Vec3(-1.5, 2.6, 35.5), Vec3(5.0, 1.0, 26.0), 6),
            Shot("shooting_later", Vec3(-1.5, 2.6, 35.5), Vec3(5.0, 1.0, 26.0), 7),
            Shot("behind", Vec3(10.5, 2.9, 34.2), Vec3(10.0, 1.4, 26.0), 9),
            Shot("front", Vec3(6.0, 2.2, 24.0), Vec3(5.6, 1.1, 30.5), 11)
        )
    ) {
        buildTurrets()

        for (x in listOf(2, 7, 11)) {
            val stand = checkNotNull(EntityType.ARMOR_STAND.create(level))
            val position = position(x, 0, 10)

            stand.moveTo(position.x + 0.5, position.y.toDouble(), position.z + 0.5, 0.0f, 0.0f)
            level.addFreshEntity(stand)
        }

        return@Scene { }
    }

    val ALL = listOf(
        COILGUN, COILGUN_CLICKS, RAILGUN, LASER, RANGEFINDER, TEST_TARGET, TEST_TARGET_PLATES, AUTOMATIC_RIFLE,
        SNIPER_RIFLE, TURRETS
    )
}
