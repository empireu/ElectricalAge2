package org.eln2.mc.gametest

import io.netty.buffer.Unpooled
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.*
import org.eln2.mc.MODID
import org.eln2.mc.common.content.guns.ArmorMaterial
import org.eln2.mc.common.content.guns.ArmorPlate
import org.eln2.mc.common.content.guns.AttachmentSlot
import org.eln2.mc.common.content.guns.CartridgeItem
import org.eln2.mc.common.content.guns.FirearmItem
import org.eln2.mc.common.content.guns.GunAttachments
import org.eln2.mc.common.content.guns.GunProjectiles
import org.eln2.mc.common.content.guns.GunShooters
import org.eln2.mc.common.content.guns.GunShot
import org.eln2.mc.common.content.guns.GunShotMessage
import org.eln2.mc.common.content.guns.GunnerReference
import org.eln2.mc.common.content.guns.ShotResult
import org.eln2.mc.common.content.modules.Eln2Firearms
import org.eln2.mc.common.content.modules.Eln2Tools

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object FirearmGameTests {
    private const val LANE = 8

    private val NORTH = Vec3(0.0, 0.0, -1.0)
    private val RIFLE get() = Eln2Firearms.AUTOMATIC_RIFLE.get()
    private val SNIPER get() = Eln2Firearms.SNIPER_RIFLE.get()
    private val BALL get() = Eln2Firearms.RIFLE_CARTRIDGE.get()
    private val SUBSONIC get() = Eln2Firearms.SUBSONIC_RIFLE_CARTRIDGE.get()
    private val ARMOR_PIERCING get() = Eln2Firearms.ARMOR_PIERCING_RIFLE_CARTRIDGE.get()
    private val HEAVY get() = Eln2Firearms.HEAVY_CARTRIDGE.get()
    private val ARMOR_PIERCING_HEAVY get() = Eln2Firearms.ARMOR_PIERCING_HEAVY_CARTRIDGE.get()

    private fun GameTestHelper.placeShooter(
        gun: FirearmItem, vararg cartridges: Pair<CartridgeItem, Int>
    ): ServerPlayer {
        for (x in 0..15) {
            for (z in 0..15) {
                setBlock(arenaPosition(x, z).below(), Blocks.STONE)
            }

            for (y in 0..3) {
                setBlock(arenaPosition(x, 0).above(y), Blocks.BARRIER)
            }
        }

        val player = placeServerPlayer(arenaPosition(LANE, 14))

        player.setGameMode(GameType.SURVIVAL)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(gun))
        player.xRot = 0.0f
        player.yRot = 180.0f
        player.setOnGround(true)

        cartridges.forEachIndexed { index, (cartridge, count) ->
            player.inventory.setItem(9 + index, ItemStack(cartridge, count))
        }

        return player
    }

    private fun ServerPlayer.shoot() = GunShooters.fire(this, NORTH, 0.0)

    private fun ServerPlayer.passTicks(count: Int) = repeat(count) { GunShooters.onPlayerTickEnd(this) }

    private fun ServerPlayer.reload() {
        checkThat(GunShooters.beginReload(this)) { "The gun does not reload" }
        passTicks((mainHandItem.item as FirearmItem).firearm.reloadTicks)
    }

    private val ServerPlayer.rounds get() = (mainHandItem.item as FirearmItem).countReadyShots(mainHandItem)

    @GameTest(template = ARENA)
    @JvmStatic
    fun reloadingFillsTheMagazine(helper: GameTestHelper) {
        val shooter = helper.placeShooter(RIFLE, BALL to 15, BALL to 15)

        checkThat(GunShooters.beginReload(shooter)) { "The gun does not reload" }
        shooter.passTicks(RIFLE.firearm.reloadTicks - 1)
        checkThat(shooter.rounds == 0) { "The magazine is full too early" }
        checkThat(shooter.shoot() == ShotResult.NotReady) { "The gun shoots while it is reloaded" }
        shooter.passTicks(1)

        checkThat(shooter.rounds == 20) { "The magazine holds ${shooter.rounds}" }
        checkThat(shooter.inventory.countItem(BALL) == 10) { "The wrong number of cartridges is left" }
        checkThat(!GunShooters.beginReload(shooter)) { "A full gun reloads" }

        shooter.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun switchingWeaponsStopsTheReload(helper: GameTestHelper) {
        val shooter = helper.placeShooter(RIFLE, BALL to 30)

        shooter.inventory.setItem(1, ItemStack(RIFLE))
        GunShooters.beginReload(shooter)
        shooter.passTicks(5)
        shooter.inventory.selected = 1
        shooter.passTicks(RIFLE.firearm.reloadTicks)

        checkThat(shooter.rounds == 0) { "The other gun was reloaded" }
        checkThat(shooter.inventory.countItem(BALL) == 30) { "Cartridges disappeared" }

        shooter.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun offHandChoosesTheCartridge(helper: GameTestHelper) {
        val shooter = helper.placeShooter(RIFLE, BALL to 30)

        shooter.reload()
        shooter.setItemInHand(InteractionHand.OFF_HAND, ItemStack(ARMOR_PIERCING, 12))
        shooter.reload()

        checkThat(RIFLE.findLoadedCartridge(shooter.mainHandItem) === ARMOR_PIERCING && shooter.rounds == 12) {
            "The gun holds ${shooter.mainHandItem.tag}"
        }

        checkThat(shooter.inventory.countItem(BALL) == 30) { "The old rounds did not come back" }
        checkThat(shooter.offhandItem.isEmpty) { "The off hand still holds ${shooter.offhandItem}" }

        shooter.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun emptyGunReloadsWhenTriggered(helper: GameTestHelper) {
        val shooter = helper.placeShooter(SNIPER, HEAVY to 7, BALL to 10)

        checkThat(shooter.shoot() == ShotResult.NeedsReload) { "The empty gun shoots" }
        shooter.passTicks(SNIPER.firearm.reloadTicks)
        checkThat(shooter.rounds == 5 && SNIPER.findLoadedCartridge(shooter.mainHandItem) === HEAVY) {
            "The gun holds ${shooter.mainHandItem.tag}"
        }

        shooter.inventory.clearContent()
        shooter.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(SNIPER))
        shooter.inventory.setItem(9, ItemStack(BALL, 10))
        checkThat(shooter.shoot() == ShotResult.OutOfAmmunition) { "The gun takes cartridges of another size" }

        shooter.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun automaticRifleKeepsItsRate(helper: GameTestHelper) {
        val shooter = helper.placeShooter(RIFLE, BALL to 20)

        shooter.reload()

        val burst = (1..10).count { shooter.shoot() == ShotResult.Fired }

        checkThat(burst == 3) { "$burst shots leave the gun at once" }
        shooter.passTicks(20)

        var shots = 0

        repeat(30) {
            shooter.passTicks(1)

            if (shooter.shoot() == ShotResult.Fired) {
                shots++
            }
        }

        checkThat(shots in 15..17) { "$shots shots in 30 ticks" }
        checkThat(shooter.rounds == 20 - burst - shots) { "${shooter.rounds} rounds are left" }

        shooter.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everyBulletOfABurstHurts(helper: GameTestHelper) {
        val shooter = helper.placeShooter(RIFLE)
        val golem = helper.spawnWithNoFreeWill(EntityType.IRON_GOLEM, arenaPosition(LANE, 8))

        repeat(3) {
            GunProjectiles.launch(shooter, GunShot(RIFLE, BALL), NORTH)
        }

        checkClose(
            3.0 * BALL.ballistics.damage, (golem.maxHealth - golem.health).toDouble(), 1.0, "Damage of three bullets"
        )

        shooter.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun platesStopTheRightCartridges(helper: GameTestHelper) {
        fun pierces(cartridge: CartridgeItem, material: ArmorMaterial): Boolean {
            val plate = ArmorPlate(material, Eln2Tools.PLATE_OPTIONS.thickness, NORTH.reverse())

            return !cartridge.ballistics.penetration * 0.98 > !plate.effectiveThickness(NORTH)
        }

        val softPlates = listOf(ArmorMaterial.Iron, ArmorMaterial.Aluminium)

        checkThat(softPlates.all { pierces(BALL, it) }) { "Iron and aluminium stop a bullet" }
        checkThat(!pierces(BALL, ArmorMaterial.Steel)) { "A bullet goes through steel" }
        checkThat(!pierces(SUBSONIC, ArmorMaterial.Iron)) { "A subsonic bullet goes through iron" }
        checkThat(pierces(ARMOR_PIERCING, ArmorMaterial.SiliconCarbide)) { "Silicon carbide stops a hard core" }
        checkThat(!pierces(ARMOR_PIERCING, ArmorMaterial.BoronCarbide)) { "A hard core goes through boron carbide" }
        checkThat(pierces(HEAVY, ArmorMaterial.Alumina)) { "Alumina stops a heavy bullet" }
        checkThat(!pierces(HEAVY, ArmorMaterial.SiliconCarbide)) { "A heavy bullet goes through silicon carbide" }
        checkThat(pierces(ARMOR_PIERCING_HEAVY, ArmorMaterial.BoronCarbide)) { "Boron carbide stops everything" }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun suppressorOnlyFitsRifles(helper: GameTestHelper) {
        val suppressor = ItemStack(Eln2Firearms.SUPPRESSOR.get())
        val rifle = ItemStack(RIFLE)

        checkThat(GunAttachments.canInstall(rifle, AttachmentSlot.Muzzle, suppressor)) { "It does not fit a rifle" }
        checkThat(!GunAttachments.canInstall(rifle, AttachmentSlot.Side, suppressor)) { "It fits the side" }
        checkThat(!GunAttachments.canInstall(ItemStack(Eln2Tools.COILGUN.get()), AttachmentSlot.Muzzle, suppressor)) {
            "It fits a coilgun"
        }

        GunAttachments.set(rifle, AttachmentSlot.Muzzle, suppressor)
        checkThat(GunAttachments.hasSuppressor(rifle)) { "The suppressor is not on the gun" }

        helper.succeed()
    }

    private fun checkHearing(
        helper: GameTestHelper, cartridge: CartridgeItem, isSuppressed: Boolean, isHeard: Boolean
    ) {
        val shooter = helper.placeShooter(RIFLE)

        shooter.setGameMode(GameType.CREATIVE)
        shooter.teleportTo(shooter.x - 7.0, shooter.y, shooter.z)

        val zombie = helper.spawn(EntityType.ZOMBIE, arenaPosition(LANE + 6, 3))

        zombie.setItemSlot(EquipmentSlot.HEAD, ItemStack(Items.IRON_HELMET))
        zombie.goalSelector.removeAllGoals { true }
        zombie.targetSelector.removeAllGoals { true }

        helper.runAfterDelay(10) {
            zombie.navigation.stop()
            GunProjectiles.launch(shooter, GunShot(RIFLE, cartridge, isSuppressed), NORTH)

            val isWalking = !zombie.navigation.isDone

            checkThat(isWalking == isHeard) { "The zombie walks: $isWalking, path ${zombie.navigation.path}" }
            zombie.discard()
            shooter.leave()
            helper.succeed()
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun monstersHearShots(helper: GameTestHelper) = checkHearing(helper, BALL, isSuppressed = false, isHeard = true)

    @GameTest(template = ARENA)
    @JvmStatic
    fun monstersHearTheCrackOfSuppressedShots(helper: GameTestHelper) =
        checkHearing(helper, BALL, isSuppressed = true, isHeard = true)

    @GameTest(template = ARENA)
    @JvmStatic
    fun monstersDoNotHearQuietShots(helper: GameTestHelper) =
        checkHearing(helper, SUBSONIC, isSuppressed = true, isHeard = false)

    @GameTest(template = ARENA)
    @JvmStatic
    fun shotMessageKeepsItsCartridge(helper: GameTestHelper) {
        val gunner = GunnerReference.Mount(BlockPos(1, 2, 3))
        val message = GunShotMessage(gunner, 7, GunShot(RIFLE, SUBSONIC, true), Vec3.ZERO, NORTH)
        val buffer = FriendlyByteBuf(Unpooled.buffer())

        GunShotMessage.encode(message, buffer)

        val decoded = GunShotMessage.decode(buffer)

        checkThat(decoded.gunner == message.gunner) { "The gunner became ${decoded.gunner}" }
        checkThat(decoded.shot == message.shot && decoded.velocity == NORTH) { "The message became ${decoded.shot}" }
        checkThat(decoded.shot.ballistics === SUBSONIC.ballistics) { "The bullet has other ballistics" }

        helper.succeed()
    }
}
