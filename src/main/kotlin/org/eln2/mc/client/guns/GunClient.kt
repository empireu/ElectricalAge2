package org.eln2.mc.client.guns

import com.mojang.blaze3d.platform.InputConstants
import net.minecraft.Util
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.player.LocalPlayer
import net.minecraft.util.Mth
import net.minecraft.world.InteractionHand
import net.minecraft.world.phys.BlockHitResult
import net.minecraftforge.client.event.InputEvent
import net.minecraftforge.client.event.MovementInputUpdateEvent
import net.minecraftforge.client.event.RenderGuiOverlayEvent
import net.minecraftforge.client.event.RenderHandEvent
import net.minecraftforge.client.event.ViewportEvent
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay
import net.minecraftforge.client.settings.KeyConflictContext
import net.minecraftforge.event.TickEvent
import org.ageseries.libage.mathematics.lerp
import org.ageseries.libage.mathematics.smoothstep
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.common.content.guns.GunAttachments
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.guns.GunMount
import org.eln2.mc.common.content.guns.GunReloadRequest
import org.eln2.mc.common.content.guns.GunRules
import org.eln2.mc.common.content.guns.GunTriggerMessage
import org.eln2.mc.common.content.guns.ShooterTracker
import org.eln2.mc.common.content.guns.ShotResult
import org.eln2.mc.common.content.vehicles.VehicleEntity
import org.eln2.mc.common.network.Networking
import org.lwjgl.glfw.GLFW
import kotlin.math.atan
import kotlin.math.min
import kotlin.math.tan

class HeldGunView(
    val aim: Float,
    val lowering: Float,
    val kickback: Float,
    val lift: Float,
    val pitch: Float,
    val roll: Float
)

@ClientOnly
object GunClient {
    private const val AIMED_RECOIL = 0.75
    private const val CROUCHED_RECOIL = 0.85
    private const val AIMED_MOVEMENT = 2.75f
    private const val LOWERING_STEP = 0.16f
    private const val NANOSECOND = 1e-9
    private const val MAXIMUM_FRAME_TIME = 0.1
    private const val SCOPE_THRESHOLD = 0.85
    private const val NO_SEQUENCE = -1

    val MENU by lazy {
        KeyMapping(
            GunItem.MENU_KEY,
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G,
            "key.$MODID.category"
        )
    }

    val RELOAD by lazy {
        KeyMapping(
            GunItem.RELOAD_KEY,
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_R,
            "key.$MODID.category"
        )
    }

    private var tracker = ShooterTracker()
    private val recoil = GunRecoil()
    private var gun: GunItem? = null
    private var previousAim = 0.0
    private var previousSpread = 0.0
    private var spread = 0.0
    private var previousLowering = 0.0f
    private var lowering = 0.0f
    private var sequenceTicks = NO_SEQUENCE
    private var lastFrame = 0L
    private var viewAngle = 70.0

    val heldGun get() = gun

    val heartRate get() = tracker.accuracy.heartRate

    val fieldOfView get() = viewAngle

    var isReloading
        get() = tracker.isReloading
        set(value) {
            tracker.isReloading = value
        }

    fun clear() {
        gun = null
        tracker = ShooterTracker()
        recoil.reset()
        sequenceTicks = NO_SEQUENCE
        Rangefinder.clear()
    }

    fun onClientTick(event: TickEvent.ClientTickEvent) {
        if (event.phase != TickEvent.Phase.START) {
            return
        }

        val minecraft = Minecraft.getInstance()
        val player = minecraft.player

        if (player == null || minecraft.level == null) {
            clear()
            return
        }

        if (minecraft.isPaused) {
            return
        }

        GunEffects.tick()

        val held = player.mainHandItem.item as? GunItem

        if (held !== gun) {
            gun = held
            sequenceTicks = NO_SEQUENCE
            isReloading = false
            recoil.reset()
        }

        previousAim = tracker.aim
        previousSpread = spread
        previousLowering = lowering
        tracker.update(player)

        if (held == null) {
            spread = 0.0
            lowering = 0.0f
            Rangefinder.clear()
            return
        }

        spread = tracker.accuracy.spread(held.accuracyOptions(player.mainHandItem))
        updateLowering(player)
        Rangefinder.update(player, tracker.aim)
        updateTrigger(minecraft, player, held)
    }

    private fun updateLowering(player: LocalPlayer) {
        val isLowered = player.isSprinting && !player.isUsingItem && sequenceTicks == NO_SEQUENCE && !player.isPassenger

        val target = if (isLowered) {
            1.0f
        }
        else {
            0.0f
        }

        lowering = Mth.approach(lowering, target, LOWERING_STEP)
    }

    private fun updateTrigger(minecraft: Minecraft, player: LocalPlayer, gun: GunItem) {
        var isPulled = false
        val isPlaying = minecraft.screen == null && minecraft.overlay == null

        if (isPlaying) {
            while (minecraft.options.keyAttack.consumeClick()) {
                isPulled = true
            }

            while (RELOAD.consumeClick()) {
                Networking.sendToServer(GunReloadRequest)
            }

            while (MENU.consumeClick()) {
                if (player.isUsingItem) {
                    minecraft.gameMode?.releaseUsingItem(player)
                }

                minecraft.setScreen(GunMenuScreen())
            }
        }

        if (sequenceTicks != NO_SEQUENCE) {
            sequenceTicks++

            if (sequenceTicks >= gun.options.sequenceTicks) {
                sequenceTicks = NO_SEQUENCE
                fire(player, gun)
            }

            return
        }

        if (isPulled) {
            pullTrigger(player, gun)
        }
        else if (gun.options.isAutomatic && isPlaying && minecraft.options.keyAttack.isDown) {
            holdTrigger(player, gun)
        }
    }

    fun holdTrigger(player: LocalPlayer, gun: GunItem) {
        if (canFire(player, gun)) {
            fire(player, gun)
        }
    }

    private fun canFire(player: LocalPlayer, gun: GunItem): Boolean {
        if (isReloading || !tracker.cadence.isReady()) {
            return false
        }

        val stack = player.mainHandItem
        val hasShots = player.abilities.instabuild || gun.countReadyShots(stack) > GunEffects.unconfirmedShots

        return hasShots && gun.checkReadiness(player, stack) == ShotResult.Fired
    }

    fun pullTrigger(player: LocalPlayer, gun: GunItem) {
        if (isReloading || !tracker.cadence.isReady()) {
            return
        }

        val isReady = canFire(player, gun)

        if (gun.options.sequenceTicks > 0) {
            send(player, true)

            if (isReady) {
                sequenceTicks = 0
                GunEffects.beginSequence(CreatureView(player), gun)
            }

            return
        }

        if (isReady) {
            fire(player, gun)
        }
        else if (GunRules.canShoot(player)) {
            send(player, false)
        }
    }

    private fun send(player: LocalPlayer, isBeginning: Boolean) = Networking.sendToServer(
        GunTriggerMessage(isBeginning, player.yRot, player.xRot, tracker.accuracy.pulse.toFloat())
    )

    private fun fire(player: LocalPlayer, gun: GunItem) {
        send(player, false)
        gun.startCooldown(player, tracker)
        GunEffects.predictShot(player, gun)
        kick(player, gun)
    }

    fun kick(player: LocalPlayer, gun: GunItem) {
        val options = gun.options

        tracker.accuracy.addShot(options.accuracy)

        val crouching = if (player.isCrouching) {
            CROUCHED_RECOIL
        }
        else {
            1.0
        }

        recoil.shoot(options.recoil, lerp(1.0, AIMED_RECOIL, tracker.aim) * crouching)

        if (options.recoil.push > 0.0 && !player.isPassenger) {
            val push = player.lookAngle.scale(-options.recoil.push)

            player.push(push.x, push.y * 0.5, push.z)
        }
    }

    fun shake(strength: Double) = recoil.shake(strength)

    fun onRenderTick(event: TickEvent.RenderTickEvent) {
        if (event.phase != TickEvent.Phase.START) {
            return
        }

        val now = Util.getNanos()
        val dt = min((now - lastFrame) * NANOSECOND, MAXIMUM_FRAME_TIME)

        lastFrame = now

        val minecraft = Minecraft.getInstance()
        val player = minecraft.player

        if (player == null || minecraft.isPaused) {
            return
        }

        val turn = recoil.update(dt)

        turn(player, turn.pitch, turn.yaw)
        GunEffects.updateLights()
    }

    private fun turn(player: LocalPlayer, pitch: Double, yaw: Double) {
        val newPitch = Mth.clamp(player.xRot - pitch.toFloat(), -90.0f, 90.0f)
        val pitchChange = newPitch - player.xRot

        player.xRot = newPitch
        player.xRotO += pitchChange
        player.yRot += yaw.toFloat()
        player.yRotO += yaw.toFloat()
    }

    fun onClick(event: InputEvent.InteractionKeyMappingTriggered) {
        val minecraft = Minecraft.getInstance()
        val player = minecraft.player ?: return

        if (player.mainHandItem.item !is GunItem) {
            return
        }

        if (event.isAttack) {
            event.isCanceled = true
            event.setSwingHand(false)
        }
        else if (event.isUseItem && !isDriving(player) && !isLookingAtMount(minecraft)) {
            event.isCanceled = true
            event.setSwingHand(false)
            takeAim(minecraft, player)
        }
    }

    private fun isDriving(player: LocalPlayer) =
        (player.vehicle as? VehicleEntity)?.controllingPassenger === player

    private fun isLookingAtMount(minecraft: Minecraft): Boolean {
        val hit = minecraft.hitResult as? BlockHitResult ?: return false

        return minecraft.level?.getBlockEntity(hit.blockPos) is GunMount
    }

    private fun takeAim(minecraft: Minecraft, player: LocalPlayer) {
        val result = minecraft.gameMode?.useItem(player, InteractionHand.MAIN_HAND)

        if (result?.consumesAction() == true) {
            minecraft.gameRenderer.itemInHandRenderer.itemUsed(InteractionHand.MAIN_HAND)
        }
    }

    fun onMovementInput(event: MovementInputUpdateEvent) {
        val player = event.entity

        if (player.isUsingItem && player.useItem.item is GunItem && !player.isPassenger) {
            event.input.leftImpulse *= AIMED_MOVEMENT
            event.input.forwardImpulse *= AIMED_MOVEMENT
        }
    }

    private fun aim(partialTick: Double) = smoothstep(lerp(previousAim, tracker.aim, partialTick))

    fun aimOf(partialTick: Double) = aim(partialTick)

    fun spreadOf(partialTick: Double) = lerp(previousSpread, spread, partialTick)

    fun heldView(partialTick: Float, isMainHand: Boolean): HeldGunView {
        if (!isMainHand) {
            return HeldGunView(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f)
        }

        val aim = aim(partialTick.toDouble()).toFloat()
        val steadiness = 1.0f - 0.55f * aim

        return HeldGunView(
            aim,
            Mth.lerp(partialTick, previousLowering, lowering),
            recoil.kickback,
            recoil.lift * steadiness,
            recoil.pitch * steadiness,
            recoil.gunTilt * steadiness
        )
    }

    private fun zoom(partialTick: Double): Double {
        val player = Minecraft.getInstance().player ?: return 1.0

        if (gun == null || !Minecraft.getInstance().options.cameraType.isFirstPerson) {
            return 1.0
        }

        val sight = GunAttachments.sight(player.mainHandItem)
            ?: return 1.0

        return lerp(1.0, sight.zoom, aim(partialTick))
    }

    fun scopeVisibility(partialTick: Double): Double {
        val player = Minecraft.getInstance().player ?: return 0.0
        val isFirstPerson = Minecraft.getInstance().options.cameraType.isFirstPerson

        if (gun == null || !isFirstPerson || GunAttachments.sight(player.mainHandItem)?.hasReticle != true) {
            return 0.0
        }

        return ((aim(partialTick) - SCOPE_THRESHOLD) / (1.0 - SCOPE_THRESHOLD)).coerceIn(0.0, 1.0)
    }

    @JvmStatic
    fun magnification(): Double = zoom(Minecraft.getInstance().partialTick.toDouble())

    @JvmStatic
    fun mouseSensitivity(): Double = 1.0 / magnification()

    fun onComputeFieldOfView(event: ViewportEvent.ComputeFov) {
        if (!event.usedConfiguredFov()) {
            return
        }

        if (gun != null) {
            val zoom = zoom(event.partialTick)

            val zoomed = 2.0 * Math.toDegrees(atan(tan(Math.toRadians(event.fov) / 2.0) / zoom))

            event.fov = zoomed * recoil.fieldOfViewFactor
        }

        viewAngle = event.fov
    }

    fun onComputeCameraAngles(event: ViewportEvent.ComputeCameraAngles) {
        event.roll += recoil.roll.toFloat()
    }

    fun onRenderHand(event: RenderHandEvent) {
        if (scopeVisibility(event.partialTick.toDouble()) > 0.0) {
            event.isCanceled = true
        }
    }

    fun onRenderOverlay(event: RenderGuiOverlayEvent.Pre) {
        val minecraft = Minecraft.getInstance()

        if (event.overlay.id() == VanillaGuiOverlay.CROSSHAIR.id() && gun != null && !minecraft.player!!.isSpectator) {
            event.isCanceled = true
        }
    }
}
