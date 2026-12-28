package org.eln2.mc.gametest.showcase

import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.Difficulty
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.phys.Vec3
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.client.event.ViewportEvent
import net.minecraftforge.client.event.sound.PlaySoundEvent
import net.minecraftforge.eventbus.api.EventPriority
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.content.guns.BallisticTestTargetBlockEntity
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.guns.GunProjectiles
import org.eln2.mc.common.content.guns.GunShot
import org.eln2.mc.common.content.guns.GunTurretBlockEntity
import org.eln2.mc.common.content.modules.Eln2Firearms
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.modules.Eln2Vehicles
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@Mod.EventBusSubscriber(modid = MODID, value = [Dist.CLIENT], bus = Mod.EventBusSubscriber.Bus.FORGE)
object GunSoundScenes {
    private const val CASE_TICKS = 22
    private const val SMALLEST_SHAKE = 0.05

    private val LISTENER = Vec3(20.5, 2.0, 20.5)
    private val VIEW = Vec3(20.5, 2.0, 0.5)

    private class HeardSound(val name: String, val gain: Double, val distance: Double, val ticks: Int) {
        override fun toString() =
            String.format(Locale.ROOT, "%s gain %.2f at %.1f m after %d ticks", name, gain, distance, ticks)
    }

    private class Case(
        val name: String,
        val expected: Set<String>,
        val unexpected: Set<String> = emptySet(),
        val isShaking: Boolean = false,
        val shoot: () -> Unit
    )

    private val sounds = ArrayList<HeardSound>()
    private var case: Case? = null
    private var caseStart = 0L
    private var shake = 0.0

    @Volatile
    private var corner = Vec3.ZERO

    @Volatile
    private var serverLevel: ServerLevel? = null

    private fun report(name: String, isPassed: Boolean, details: String) {
        val verdict = if (isPassed) "SHOWCASE GUN OK" else "SHOWCASE FAILED GUN"

        LOG.info("$verdict $name: $details")
    }

    private fun findGain(sound: SoundInstance, distance: Double): Double {
        val volume = sound.volume.toDouble()
        val gain = min(volume, 1.0)

        if (sound.attenuation == SoundInstance.Attenuation.NONE) {
            return gain
        }

        return gain * max(0.0, 1.0 - distance / (max(volume, 1.0) * sound.sound.attenuationDistance))
    }

    @SubscribeEvent
    @JvmStatic
    fun onSound(event: PlaySoundEvent) {
        val minecraft = Minecraft.getInstance()
        val sound = event.originalSound

        if (case == null || sound.location.namespace != MODID || sound.resolve(minecraft.soundManager) == null) {
            return
        }

        val distance = if (sound.isRelative) {
            0.0
        }
        else {
            minecraft.gameRenderer.mainCamera.position.distanceTo(Vec3(sound.x, sound.y, sound.z))
        }

        val ticks = (checkNotNull(minecraft.level).gameTime - caseStart).toInt()

        sounds.add(HeardSound(sound.location.path, findGain(sound, distance), distance, ticks))
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    @JvmStatic
    fun onCameraAngles(event: ViewportEvent.ComputeCameraAngles) {
        shake = max(shake, abs(event.roll.toDouble()))
    }

    private fun begin(minecraft: Minecraft, next: Case) {
        finish()
        sounds.clear()
        shake = 0.0
        case = next
        caseStart = checkNotNull(minecraft.level).gameTime
        minecraft.setScreen(null)
        checkNotNull(minecraft.singleplayerServer).execute(next.shoot)
    }

    private fun finish() {
        val finished = case
            ?: return

        val names = sounds.map { it.name }.toSet()
        val isShaken = shake > SMALLEST_SHAKE

        val isPassed = names.containsAll(finished.expected) &&
            names.none { it in finished.unexpected } &&
            isShaken == finished.isShaking

        case = null

        report(
            finished.name, isPassed,
            "shake ${String.format(Locale.ROOT, "%.2f", shake)}, expected ${finished.expected}, " +
                "not ${finished.unexpected}, heard $sounds"
        )
    }

    private fun fire(gun: GunItem, ammunition: Item, start: Vec3, target: Vec3) {
        val gunner = VehicleScenes.HiddenGunner(checkNotNull(serverLevel), corner.add(start))

        GunProjectiles.launch(gunner, GunShot(gun, ammunition), target.subtract(start).normalize())
    }

    private val rifle get() = Eln2Firearms.AUTOMATIC_RIFLE.get()

    private val ball get() = Eln2Firearms.RIFLE_CARTRIDGE.get()

    private const val CRACK = "gun.crack"
    private const val WHIZZ = "gun.whizz"
    private const val PASSING = "gun.passing"
    private const val BOOM = "gun.sonic_boom"
    private const val RICOCHET = "gun.ricochet"

    private val CASES = listOf(
        Case("near miss before a wall", setOf(CRACK, WHIZZ), setOf(PASSING, BOOM)) {
            fire(rifle, ball, Vec3(23.5, 2.0, 45.0), Vec3(23.5, 2.0, 5.0))
        },
        Case("miss at 15 m before a wall", setOf(CRACK), setOf(WHIZZ, PASSING, BOOM)) {
            fire(rifle, ball, Vec3(35.5, 2.0, 45.0), Vec3(35.5, 2.0, 5.0))
        },
        Case("near miss in open air", setOf(CRACK, WHIZZ), setOf(PASSING, BOOM)) {
            fire(rifle, ball, Vec3(18.5, 2.5, 80.0), Vec3(18.5, 3.5, 20.0))
        },
        Case("shot away from the listener", emptySet(), setOf(CRACK, WHIZZ, PASSING, BOOM)) {
            fire(rifle, ball, Vec3(23.5, 2.0, 18.0), Vec3(23.5, 12.0, 0.0))
        },
        Case("subsonic near miss", setOf(WHIZZ), setOf(CRACK, PASSING, BOOM)) {
            fire(rifle, Eln2Firearms.SUBSONIC_RIFLE_CARTRIDGE.get(), Vec3(23.5, 2.0, 45.0), Vec3(23.5, 2.0, 5.0))
        },
        Case("coilgun near miss", setOf(PASSING), setOf(CRACK, WHIZZ, BOOM)) {
            fire(
                Eln2Tools.COILGUN.get(), Eln2Tools.COILGUN.get().electric.ammunition.get(),
                Vec3(23.5, 2.0, 45.0), Vec3(23.5, 2.0, 5.0)
            )
        },
        Case("railgun passes", setOf(BOOM), setOf(CRACK, WHIZZ, PASSING), isShaking = true) {
            fire(
                Eln2Tools.RAILGUN.get(), Eln2Tools.TUNGSTEN_SABOT.get(), Vec3(25.5, 2.0, 80.0), Vec3(25.5, 2.0, 5.0)
            )
        },
        Case("railgun shoots away", emptySet(), setOf(BOOM, CRACK, WHIZZ, PASSING)) {
            fire(
                Eln2Tools.RAILGUN.get(), Eln2Tools.TUNGSTEN_SABOT.get(), Vec3(25.5, 2.0, 17.0), Vec3(25.5, 8.0, 0.0)
            )
        },
        Case("ricochet", setOf(RICOCHET, "gun.metal_impact")) {
            fire(rifle, ball, Vec3(12.5, 1.6, 12.025), Vec3(22.5, 1.6, 10.625))
        },
        Case("near shot", setOf("automatic_rifle.shot"), setOf("automatic_rifle.distant_shot", CRACK)) {
            fire(rifle, ball, Vec3(20.5, 2.0, 28.5), Vec3(20.5, 20.0, 60.0))
        },
        Case("distant shot", setOf("automatic_rifle.distant_shot"), setOf("automatic_rifle.shot", CRACK)) {
            fire(rifle, ball, Vec3(20.5, 2.0, 100.5), Vec3(20.5, 30.0, 140.0))
        },
        Case(
            "turret at 90 m", setOf("automatic_rifle.distant_shot", CRACK, WHIZZ),
            setOf("automatic_rifle.shot", PASSING, BOOM), shoot = ::startTurret
        )
    )

    private fun startTurret() {
        val level = checkNotNull(serverLevel)
        val position = BlockPos.containing(corner.add(26.5, 0.0, 100.5))
        val husk = checkNotNull(EntityType.HUSK.create(level))

        level.server.setDifficulty(Difficulty.NORMAL, true)
        level.setBlockAndUpdate(position, Eln2Firearms.GUN_TURRET.block.get().defaultBlockState())
        (level.getBlockEntity(position) as GunTurretBlockEntity).exchangeGun(ItemStack(rifle))

        husk.isNoAi = true
        husk.getAttribute(Attributes.MAX_HEALTH)?.baseValue = 1000.0
        husk.health = 1000.0f
        husk.moveTo(corner.x + 26.5, corner.y, corner.z + 10.5, 0.0f, 0.0f)
        level.addFreshEntity(husk)
    }

    private val PASSING_SHOTS = Scene(
        "passing_shots",
        listOf(Shot("ready", LISTENER, VIEW, CASE_TICKS)) +
            CASES.map { next ->
                Shot(next.name.replace(' ', '_'), LISTENER, VIEW, CASE_TICKS) { begin(it, next) }
            } +
            Shot("finished", LISTENER, VIEW, 2) { finish() }
    ) {
        floor(41, 60)
        corner = Vec3.atLowerCornerOf(position(0, 0, 0))
        serverLevel = level

        for (x in 14..40) {
            for (y in 0..5) {
                level.setBlockAndUpdate(position(x, y, 5), Blocks.STONE_BRICKS.defaultBlockState())
            }
        }

        val target = position(22, 1, 10)

        level.setBlockAndUpdate(target.below(), Blocks.STONE_BRICKS.defaultBlockState())

        level.setBlockAndUpdate(
            target,
            Eln2Tools.BALLISTIC_TEST_TARGET.block.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH)
        )

        repeat(8) {
            (level.getBlockEntity(target) as BallisticTestTargetBlockEntity)
                .insertPlate(ItemStack(Eln2Ingredients.STEEL_PLATE.get()))
        }

        return@Scene { }
    }

    private val VEHICLE_CAMERA = Vec3(4.0, 1.9, 9.6)
    private val VEHICLE = Vec3(4.0, 0.6, 6.0)
    private val CHEST_CAMERA = Vec3(10.5, 1.62, 8.0)
    private val CHEST = Vec3(10.5, 0.5, 5.5)
    private val TURRET_CAMERA = Vec3(15.5, 1.62, 8.0)
    private val TURRET = Vec3(15.5, 0.4, 5.5)

    @Volatile
    private var turret: GunTurretBlockEntity? = null

    private fun serverPlayer(minecraft: Minecraft): ServerPlayer =
        checkNotNull(minecraft.singleplayerServer).playerList.players.first()

    private fun use(minecraft: Minecraft, isDown: Boolean) {
        minecraft.options.keyUse.isDown = isDown
    }

    private fun checkAim(minecraft: Minecraft, name: String) {
        val player = checkNotNull(minecraft.player)
        val hasInteracted = player.isPassenger || minecraft.screen != null

        report(
            "right click on $name", player.isUsingItem && !hasInteracted,
            "aims ${player.isUsingItem}, rides ${player.vehicle}, screen ${minecraft.screen}, sees ${minecraft.hitResult?.type}"
        )

        use(minecraft, false)
        minecraft.setScreen(null)
        serverPlayer(minecraft).let { it.server.execute { it.stopRiding() } }
    }

    private val GUN_RIGHT_CLICK = Scene(
        "gun_right_click",
        listOf(
            Shot("vehicle", VEHICLE_CAMERA, VEHICLE, 40) { it.setScreen(null) },
            Shot("vehicle_clicked", VEHICLE_CAMERA, VEHICLE, 15) { use(it, true) },
            Shot("chest", CHEST_CAMERA, CHEST, 20) { checkAim(it, "a vehicle") },
            Shot("chest_aimed", CHEST_CAMERA, CHEST, 20),
            Shot("chest_clicked", CHEST_CAMERA, CHEST, 15) { use(it, true) },
            Shot("turret", TURRET_CAMERA, TURRET, 20) { checkAim(it, "a chest") },
            Shot("turret_aimed", TURRET_CAMERA, TURRET, 20),
            Shot("turret_clicked", TURRET_CAMERA, TURRET, 3) { use(it, true) },
            Shot("finished", TURRET_CAMERA, TURRET, 10) {
                val mounted = checkNotNull(turret).gunStack
                val held = serverPlayer(it).mainHandItem

                use(it, false)
                report(
                    "right click on a turret", mounted.item === rifle && held.isEmpty,
                    "mounted $mounted, still held $held"
                )
            }
        )
    ) {
        floor(20, 12)

        val origin = Vec3.atLowerCornerOf(position(0, 0, 0))
        val buggy = checkNotNull(Eln2Vehicles.BUGGY_ENTITY.get().create(level))

        buggy.moveTo(origin.x + VEHICLE.x, origin.y, origin.z + VEHICLE.z, 0.0f, 0.0f)
        level.addFreshEntity(buggy)
        level.setBlockAndUpdate(position(10, 0, 5), Blocks.CHEST.defaultBlockState())
        level.setBlockAndUpdate(position(15, 0, 5), Eln2Firearms.GUN_TURRET.block.get().defaultBlockState())
        turret = level.getBlockEntity(position(15, 0, 5)) as GunTurretBlockEntity

        player.setGameMode(GameType.CREATIVE)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(rifle))

        return@Scene { }
    }

    val ALL = listOf(PASSING_SHOTS, GUN_RIGHT_CLICK)
}
