package org.eln2.mc.gametest.showcase

import net.minecraft.client.CameraType
import net.minecraft.client.Minecraft
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import org.eln2.mc.client.guns.GunClient
import org.eln2.mc.client.guns.GunMenuScreen
import org.eln2.mc.common.content.guns.AttachmentSlot
import org.eln2.mc.common.content.guns.GunAttachments
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.guns.GunTableMenu
import org.eln2.mc.common.content.guns.GunTableScreen
import org.eln2.mc.common.content.modules.Eln2Tools

object GunScenes {
    private val SHOOTER = Vec3(4.5, 1.62, 46.5)
    private val TARGET = Vec3(4.5, 1.3, 20.5)

    private enum class Setup {
        IronSights,
        ScopeAndLight,
        Laser
    }

    @Volatile
    private var setup = Setup.IronSights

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

        setup = Setup.IronSights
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
        gun.setEnergy(it, 0.7 * !gun.options.storeCapacity)

        when (setup) {
            Setup.IronSights -> { }
            Setup.ScopeAndLight -> {
                GunAttachments.set(it, AttachmentSlot.Sight, ItemStack(Eln2Tools.SCOPE.get()))
                GunAttachments.set(it, AttachmentSlot.Side, ItemStack(Eln2Tools.GUN_FLASHLIGHT.get()))
            }
            Setup.Laser -> GunAttachments.set(it, AttachmentSlot.Side, ItemStack(Eln2Tools.LASER_SIGHT.get()))
        }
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
            lane("hip", 60) { look(it) },
            lane("charging", 16) { shoot(it) },
            lane("charged", 18) { },
            lane("flash", 4) { },
            lane("recovering", 8) { },
            lane("sights", 60) { look(it, isAiming = true) },
            lane("behind", 40) { look(it, CameraType.THIRD_PERSON_BACK) },
            lane("behind_charging", 34) { shoot(it) },
            lane("behind_flash", 4) { },
            lane("front", 60) { look(it, CameraType.THIRD_PERSON_FRONT) }
        )
    ) {
        level.dayTime = 13600L
        buildRange(Eln2Tools.RAILGUN.get())
    }

    val ALL = listOf(COILGUN, RAILGUN)
}
