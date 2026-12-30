package org.eln2.mc.client.guns

import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.vertex.PoseStack
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.resources.sounds.SoundInstance
import net.minecraft.core.particles.BlockParticleOption
import net.minecraft.core.particles.ItemParticleOption
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.ClipContext
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.event.RenderLevelStageEvent
import org.ageseries.libage.mathematics.smoothstep
import org.eln2.mc.ClientOnly
import org.eln2.mc.client.ClientClock
import org.eln2.mc.client.dynamicLight.DynamicLightManager
import org.eln2.mc.client.dynamicLight.DynamicLightSource
import org.eln2.mc.client.render.foundation.GlowColor
import org.eln2.mc.client.render.foundation.GlowPainter
import org.eln2.mc.client.render.foundation.GlowRenderTypes
import org.eln2.mc.client.render.foundation.SurfaceGlow
import org.eln2.mc.client.render.foundation.SurfaceGlowRenderer
import org.eln2.mc.common.content.guns.BallisticFlight
import org.eln2.mc.common.content.guns.FirearmItem
import org.eln2.mc.common.content.guns.GunAttachmentItem
import org.eln2.mc.common.content.guns.GunAttachments
import org.eln2.mc.common.content.guns.GunImpactMessage
import org.eln2.mc.common.content.guns.GunItem
import org.eln2.mc.common.content.guns.GunReloadMessage
import org.eln2.mc.common.content.guns.GunReport
import org.eln2.mc.common.content.guns.GunSequenceMessage
import org.eln2.mc.common.content.guns.GunShotMessage
import org.eln2.mc.common.content.guns.GunnerReference
import org.eln2.mc.common.content.guns.ImpactKind
import org.eln2.mc.common.content.guns.ProjectilePassDetector
import org.eln2.mc.common.content.guns.SPEED_OF_SOUND
import org.eln2.mc.common.content.modules.Eln2Firearms
import org.eln2.mc.common.content.modules.Eln2Tools
import org.joml.Matrix4f
import org.joml.Vector3f
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

@ClientOnly
object GunEffects {
    private const val TICK = 0.05
    private const val NANOSECOND = 1e-9
    private const val SHOT_RECOIL_TIME = 0.35
    private const val SHOT_MEMORY_TIME = 2.0
    private const val CONFIRMATION_TICKS = 20
    private const val LOUD_SHARE = 0.15
    private const val SMALLEST_VOLUME = 0.01
    private const val DISTANT_SOUND_START = 16.0
    private const val DISTANT_SOUND_END = 64.0
    private const val CRACK_RANGE = 128.0
    private const val BOOM_RANGE = 160.0
    private const val PASSING_RANGE = 48.0
    private const val RICOCHET_RANGE = 64.0
    private const val IMPACT_RANGE = 48.0
    private const val HEAVY_IMPACT_RANGE = 128.0
    private const val OWN_CRACK_DISTANCE = 24.0
    private const val CRACK_DISTANCE = 24.0
    private const val RELOAD_POSE_TIME = 0.16
    private const val RELOAD_END = 0.9
    private const val MUZZLE_BLEND_DISTANCE = 14.0
    private const val TRACER_TIME = 1.1
    private const val PASSING_DISTANCE = 8.0
    private const val BOOM_DISTANCE = 32.0
    private const val MINIMUM_SLUG_ANGLE = 0.0034
    private const val SLUG_LENGTH = 0.45
    private const val SLUG_TRAIL_LENGTH = 6.0
    private const val MAXIMUM_HELD_GLOWS = 64
    private const val TRACER_FADE_DISTANCE = 5.0
    private const val LIGHT_RANGE = 22.0f
    private val SPARK_HOT = GlowColor(1.0f, 0.93f, 0.7f)
    private val CREATURE_COLOR = GlowColor(0.8f, 0.25f, 0.2f)
    private val BURNING_COLOR = GlowColor(1.0f, 0.97f, 0.88f)

    private class SlugVisual(
        val gun: GunItem,
        var flight: BallisticFlight,
        val muzzleOffset: Vec3,
        var passDetector: ProjectilePassDetector?
    ) {
        var previousPosition: Vec3 = flight.position
        var position: Vec3 = flight.position
        var isStopped = false

        val isSupersonic get() = flight.velocity.length() > SPEED_OF_SOUND

        fun visiblePosition(position: Vec3): Vec3 {
            val blend = 1.0 - smoothstep(flight.distance / MUZZLE_BLEND_DISTANCE)

            return position.add(muzzleOffset.scale(blend))
        }
    }

    private class Tracer(val style: ShotStyle, val start: Vec3, var end: Vec3, val startTime: Long)

    private class Flash(val startTime: Long, val seed: Int, val isVisible: Boolean)

    private class Reload(val gun: GunItem, val startTime: Long, val sound: SoundInstance?)

    private class PendingEffect(
        val gunner: GunnerView, val gun: GunItem, var remainingTicks: Int, val show: () -> Unit
    )

    private class Sequence(val gun: GunItem, val startTime: Long, val sound: SoundInstance?)

    private class HeldGlow(val gunner: GunnerReference, val gun: GunItem, val model: GunModel, val pose: Matrix4f)

    private class FlashLight(
        val source: DynamicLightSource,
        val startTime: Long,
        val duration: Double,
        val power: Float
    )

    private val slugs = Int2ObjectOpenHashMap<SlugVisual>()
    private val tracers = Int2ObjectOpenHashMap<Tracer>()
    private val flashes = HashMap<GunnerReference, Flash>()
    private val sequences = HashMap<GunnerReference, Sequence>()
    private val reloads = HashMap<GunnerReference, Reload>()
    private val pendingEffects = ArrayList<PendingEffect>()
    private val lights = ArrayList<FlashLight>()
    private val sparks = SparkSystem()
    private val heldGlows = ArrayList<HeldGlow>()
    private var predictedShots = 0
    private var ticksSincePrediction = 0

    /**
     * Shots of the local player that the server has not confirmed yet.
     * */
    val unconfirmedShots get() = predictedShots

    private val level: ClientLevel? get() = Minecraft.getInstance().level

    private val listener: Vec3 get() = Minecraft.getInstance().gameRenderer.mainCamera.position

    private fun secondsSince(time: Long) = (ClientClock.asLong - time) * NANOSECOND

    fun clear() {
        slugs.clear()
        tracers.clear()
        flashes.clear()
        sequences.clear()
        reloads.clear()
        pendingEffects.clear()
        lights.forEach { DynamicLightManager.removeLightSource(it.source) }
        lights.clear()
        sparks.clear()
        heldGlows.clear()
        predictedShots = 0
        GunChargingSounds.clear()
        GunMounts.clear()
    }

    fun isSequenceRunning(gunner: GunnerReference) = gunner in sequences

    fun recoilOf(gunner: GunnerReference): Float {
        val flash = flashes[gunner]
            ?: return 0.0f

        val progress = (secondsSince(flash.startTime) / SHOT_RECOIL_TIME).coerceIn(0.0, 1.0)

        return (1.0 - progress).pow(2.0).toFloat()
    }

    /**
     * How far a [part] of the held gun is away from its place, between 0 and 1.
     * */
    fun findDisplacement(gunner: GunnerReference, part: MovingGunPart) = part.motions.maxOf { motion ->
        val time = when (motion.action) {
            GunAction.Shot -> flashes[gunner]?.let { secondsSince(it.startTime) }
            GunAction.Reload -> reloads[gunner]?.let { progressOf(it) }
        }

        time?.let { motion.displacementAt(it) } ?: 0.0f
    }

    private fun progressOf(reload: Reload): Double {
        val duration = (reload.gun as FirearmItem).firearm.reloadTicks * TICK

        return (secondsSince(reload.startTime) / duration).coerceIn(0.0, 1.0)
    }

    /**
     * How far the shooter has lowered the gun to reload it, between 0 and 1.
     * */
    fun reloadPose(gunner: GunnerReference): Float {
        val reload = reloads[gunner]
            ?: return 0.0f

        val progress = progressOf(reload)

        return smoothstep(min(progress, 1.0 - progress) / RELOAD_POSE_TIME).toFloat()
    }

    fun onReload(message: GunReloadMessage) {
        val gunner = GunnerView.find(message.gunner)
            ?: return

        val previous = reloads.remove(message.gunner)

        if (gunner.isLocalPlayer) {
            GunClient.isReloading = message.isStarted
        }

        if (!message.isStarted) {
            previous?.sound?.takeIf { progressOf(previous) < RELOAD_END }?.let {
                Minecraft.getInstance().soundManager.stop(it)
            }

            return
        }

        val gun = message.gun as? FirearmItem
            ?: return

        val sound = GunActionSound(gunner, gun.firearm.reloadSound.get())

        Minecraft.getInstance().soundManager.play(sound)
        reloads[message.gunner] = Reload(gun, ClientClock.asLong, sound)
    }

    fun beginSequence(gunner: GunnerView, gun: GunItem) {
        val sound = gun.options.sounds.sequence?.let { event ->
            GunActionSound(gunner, event.get()).also { Minecraft.getInstance().soundManager.play(it) }
        }

        sequences[gunner.reference] = Sequence(gun, ClientClock.asLong, sound)
    }

    fun onSequence(message: GunSequenceMessage) {
        val gunner = GunnerView.find(message.gunner)
            ?: return

        if (!message.isStarted) {
            endSequence(message.gunner, true)
        }
        else if (!gunner.isLocalPlayer) {
            beginSequence(gunner, message.gun)
        }
    }

    private fun endSequence(gunner: GunnerReference, isAborted: Boolean) {
        val sequence = sequences.remove(gunner)
            ?: return

        if (isAborted) {
            sequence.sound?.let { Minecraft.getInstance().soundManager.stop(it) }
        }
    }

    fun predictShot(player: LocalPlayer, gun: GunItem) {
        predictedShots++
        ticksSincePrediction = 0
        showShot(CreatureView(player), gun, GunAttachments.hasSuppressor(player.mainHandItem), player.lookAngle)
    }

    private fun showShot(gunner: GunnerView, gun: GunItem, isSuppressed: Boolean, direction: Vec3) {
        val model = GunModels.of(gun)
        val style = model.style

        endSequence(gunner.reference, false)
        flashes[gunner.reference] = Flash(ClientClock.asLong, Random.nextInt(), !isSuppressed)

        model.ejection?.let { ejection ->
            showLater(gunner, gun, ejection.delay) { throwOutCase(gunner, ejection) }
        }

        gun.options.sounds.cycle?.let { sound ->
            showLater(gunner, gun, model.cycleDelay) {
                Minecraft.getInstance().soundManager.play(GunActionSound(gunner, sound.get()))
            }
        }

        if (!isSuppressed) {
            lightUp(gunner, style, direction)
        }

        if (style.burnsPowder) {
            smoke(gunner, direction)
        }

        if (gunner.isLocalPlayer) {
            val sound = gun.options.sounds.findReport(isSuppressed).sound.get()

            Minecraft.getInstance().soundManager.play(createSoundAtListener(sound, randomShotPitch()))
        }

        if (style.leavesTracer && gunner.isLocalPlayer) {
            GunClient.shake(1.6)
        }
    }

    private fun lightUp(gunner: GunnerView, style: ShotStyle, direction: Vec3) {
        val source = DynamicLightManager.createLightSource(
            poseUpdater = { Pair(gunner.muzzlePosition(it).subtract(direction.scale(0.4)), direction) },
            color = Vector3f(style.flashColor.red, style.flashColor.green, style.flashColor.blue)
                .lerp(Vector3f(1.0f), 0.35f),
            intensity = 0.0f,
            range = LIGHT_RANGE * min(style.flashSize, 1.6f).coerceAtLeast(0.5f),
            halfAngleDeg = 72.0f,
            ownerEntity = (gunner as? CreatureView)?.creature
        )

        val power = 1.4f * style.flashSize.coerceAtMost(1.4f)

        lights.add(FlashLight(source, ClientClock.asLong, style.flashTime * 1.6, power))
    }

    private fun smoke(gunner: GunnerView, direction: Vec3) {
        val partialTick = Minecraft.getInstance().partialTick

        if (gunner.isLocalPlayer && GunClient.scopeVisibility(partialTick.toDouble()) > 0.0) {
            return
        }

        val muzzle = gunner.muzzlePosition(partialTick)

        val position = muzzle.add(direction.scale(0.3))
        val velocity = direction.scale(0.16).add(randomVector(0.02))

        level?.addParticle(
            ParticleTypes.SMOKE, position.x, position.y, position.z, velocity.x, velocity.y, velocity.z
        )
    }

    private fun showLater(gunner: GunnerView, gun: GunItem, delay: Double, show: () -> Unit) {
        pendingEffects.add(PendingEffect(gunner, gun, (delay / TICK).roundToInt(), show))
    }

    private fun showPendingEffects() {
        pendingEffects.filter { it.remainingTicks <= 0 }.forEach {
            if (!it.gunner.isGone && it.gunner.gunStack.item === it.gun) {
                it.show()
            }
        }

        pendingEffects.removeIf { it.remainingTicks-- <= 0 }
    }

    private fun throwOutCase(gunner: GunnerView, ejection: CaseEjection) {
        val partialTick = Minecraft.getInstance().partialTick
        val forward = gunner.viewVector(partialTick)
        val right = forward.cross(Vec3(0.0, 1.0, 0.0)).normalize()
        val position = gunner.findGunPoint(ejection.position, partialTick).add(right.scale(0.06))
        val velocity = right.scale(0.14).add(0.0, 0.1, 0.0).add(randomVector(0.02)).add(gunner.velocity)

        level?.addParticle(
            ItemParticleOption(ParticleTypes.ITEM, ItemStack(Eln2Firearms.CARTRIDGE_CASE.get())),
            position.x, position.y, position.z, velocity.x, velocity.y, velocity.z
        )
    }

    private fun randomShotPitch() = Random.nextDouble(0.96, 1.04)

    private fun findVolume(distance: Double, range: Double) =
        max(0.0, 1.0 - distance / range) / (1.0 + distance / (LOUD_SHARE * range))

    private fun playSound(event: SoundEvent, position: Vec3, range: Double, pitch: Double, share: Double = 1.0) {
        val soundManager = Minecraft.getInstance().soundManager
        val distance = listener.distanceTo(position)
        val volume = share * findVolume(distance, range)

        if (volume < SMALLEST_VOLUME) {
            return
        }

        val sound = createSoundAt(event, position, volume, pitch)
        val delay = (distance / SPEED_OF_SOUND / TICK).toInt()

        if (delay > 0) {
            soundManager.playDelayed(sound, delay)
        }
        else {
            soundManager.play(sound)
        }
    }

    private fun playReport(report: GunReport, position: Vec3) {
        val pitch = randomShotPitch()
        val distance = listener.distanceTo(position)

        val distantShare = if (report.distantSound == null) {
            0.0
        }
        else {
            smoothstep((distance - DISTANT_SOUND_START) / (DISTANT_SOUND_END - DISTANT_SOUND_START))
        }

        playSound(report.sound.get(), position, !report.range, pitch, 1.0 - distantShare)
        report.distantSound?.let { playSound(it.get(), position, !report.range, pitch, distantShare) }
    }

    fun onShot(message: GunShotMessage) {
        val level = level ?: return
        val minecraft = Minecraft.getInstance()
        val gunner = GunnerView.find(message.gunner)
        val isOwn = gunner?.isLocalPlayer == true
        val gun = message.shot.gun
        val style = GunModels.of(gun).style

        if (isOwn && predictedShots > 0) {
            predictedShots--
        }
        else if (gunner != null) {
            showShot(gunner, gun, message.shot.isSuppressed, message.velocity.normalize())

            if (isOwn) {
                GunClient.kick(minecraft.player!!, gun)
            }
        }

        if (!isOwn) {
            playReport(message.shot.report, message.start)
        }

        if (isOwn && message.shot.isSuppressed && message.velocity.length() > SPEED_OF_SOUND) {
            crack(message.start.add(message.velocity.normalize().scale(OWN_CRACK_DISTANCE)))
        }

        val muzzle = gunner?.muzzlePosition(minecraft.partialTick) ?: message.start
        val offset = muzzle.subtract(message.start)

        if (style.leavesTracer) {
            val end = findTracerEnd(level, message)

            tracers.put(message.projectileId, Tracer(style, muzzle, end, ClientClock.asLong))

            if (!isOwn) {
                boom(message.start, end, message.velocity.length())
            }

            return
        }

        val flight = BallisticFlight(message.shot.ballistics, message.start, message.velocity)

        val passDetector = if (isOwn) {
            null
        }
        else {
            ProjectilePassDetector()
        }

        slugs.put(message.projectileId, SlugVisual(gun, flight, offset, passDetector))
    }

    private fun findTracerEnd(level: ClientLevel, message: GunShotMessage): Vec3 {
        val direction = message.velocity.normalize()
        val end = message.start.add(direction.scale(!message.shot.ballistics.maximumDistance))

        val hit = level.clip(
            ClipContext(
                message.start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                Minecraft.getInstance().player!!
            )
        )

        return if (hit.type == HitResult.Type.MISS) {
            end
        }
        else {
            hit.location
        }
    }

    private fun crack(position: Vec3) =
        playSound(Eln2Firearms.CRACK_SOUND.get(), position, CRACK_RANGE, Random.nextDouble(0.92, 1.08))

    private fun boom(start: Vec3, end: Vec3, speed: Double) {
        val pass = ProjectilePassDetector().advance(listener, start, end, speed)
            ?: return

        if (pass.distance > BOOM_DISTANCE) {
            return
        }

        val strength = 1.0 - pass.distance / BOOM_DISTANCE

        playSound(Eln2Tools.SONIC_BOOM_SOUND.get(), pass.position, BOOM_RANGE, Random.nextDouble(0.9, 1.1))
        GunClient.shake(2.6 * strength * strength)
    }

    fun onImpact(message: GunImpactMessage) {
        val level = level ?: return
        val style = GunModels.of(message.gun).style
        val tracer = tracers.get(message.projectileId)
        val slug = slugs.get(message.projectileId)

        if (message.isFinal || message.velocity != null) {
            tracer?.end = message.position
        }

        if (slug != null && (message.isFinal || message.velocity != null)) {
            finishFlight(slug, message.position)
        }

        if (message.isFinal) {
            slugs.remove(message.projectileId)
        }

        if (message.velocity != null) {
            val pitch = if (style.leavesTracer) {
                0.7
            }
            else {
                1.0
            }

            playSound(
                Eln2Firearms.RICOCHET_SOUND.get(), message.position, RICOCHET_RANGE,
                pitch * Random.nextDouble(0.88, 1.12)
            )

            if (slug != null) {
                slug.passDetector = ProjectilePassDetector()

                slug.flight = BallisticFlight(
                    slug.flight.options, message.position, message.velocity, slug.flight.distance
                )

                slug.previousPosition = message.position
                slug.position = message.position
            }

            if (tracer != null) {
                val end = message.position.add(message.velocity.normalize().scale(RICOCHET_TRACER_LENGTH))

                tracers.put(-message.projectileId - 1, Tracer(style, message.position, end, ClientClock.asLong))
            }
        }

        showImpact(level, message, style)
    }

    private const val RICOCHET_TRACER_LENGTH = 60.0

    private fun showImpact(level: ClientLevel, message: GunImpactMessage, style: ShotStyle) {
        val position = message.position
        val isHeavy = style.leavesTracer
        val isFar = listener.distanceTo(position) > PARTICLE_DISTANCE

        if (message.state != null) {
            repeat(
                if (isHeavy) {
                    40
                }
                else {
                    12
                }
            ) {
                val velocity = message.normal.scale(0.18).add(randomVector(0.12))

                level.addParticle(
                    BlockParticleOption(ParticleTypes.BLOCK, message.state), isFar,
                    position.x, position.y, position.z, velocity.x, velocity.y, velocity.z
                )
            }

            if (isFar) {
                raiseDust(level, message)
            }
        }

        if (message.kind == ImpactKind.Creature) {
            repeat(8) {
                val velocity = message.normal.scale(-0.2).add(randomVector(0.12))

                level.addParticle(
                    ParticleTypes.DAMAGE_INDICATOR,
                    position.x, position.y, position.z, velocity.x, velocity.y, velocity.z
                )
            }
        }

        if (isHeavy) {
            repeat(14) {
                val velocity = message.normal.scale(0.06).add(randomVector(0.05))

                level.addParticle(
                    ParticleTypes.LARGE_SMOKE,
                    position.x, position.y, position.z, velocity.x, velocity.y, velocity.z
                )
            }
        }

        val sparkFactor = when (message.kind) {
            ImpactKind.Metal -> 1.6
            ImpactKind.Block -> 1.0
            ImpactKind.Glass -> 0.5
            ImpactKind.Creature -> 0.25
            ImpactKind.Rubber -> 0.0
        }

        val color = if (message.kind == ImpactKind.Creature && !isHeavy) {
            CREATURE_COLOR
        }
        else {
            SPARK_HOT
        }

        val speed = if (isHeavy) {
            15.0
        }
        else {
            6.0
        }

        sparks.burst(position, message.normal, (style.sparkCount * sparkFactor).toInt(), speed, color, isHeavy)

        val sound = when (message.kind) {
            ImpactKind.Metal -> Eln2Tools.METAL_IMPACT_SOUND.get()
            ImpactKind.Creature -> null
            else -> Eln2Tools.STONE_IMPACT_SOUND.get()
        }

        val range = if (isHeavy) {
            HEAVY_IMPACT_RANGE
        }
        else {
            IMPACT_RANGE
        }

        val pitch = if (isHeavy) {
            0.7
        }
        else {
            1.1
        }

        sound?.let { playSound(it, position, range, pitch * Random.nextDouble(0.92, 1.08)) }

        if (isHeavy) {
            playSound(Eln2Tools.HEAVY_IMPACT_SOUND.get(), position, range, Random.nextDouble(0.94, 1.06))
            lightUp(message)
        }

        if (message.throwsBurningMetal) {
            throwBurningMetal(level, message, style)
        }
    }

    private fun lightUp(message: GunImpactMessage) {
        val source = DynamicLightManager.createLightSource(
            poseUpdater = { Pair(message.position.add(message.normal.scale(0.6)), message.normal) },
            color = Vector3f(1.0f, 0.72f, 0.4f),
            intensity = 0.0f,
            range = LIGHT_RANGE,
            halfAngleDeg = 75.0f
        )

        lights.add(FlashLight(source, ClientClock.asLong, 0.6, 1.2f))
    }

    private fun throwBurningMetal(level: ClientLevel, message: GunImpactMessage, style: ShotStyle) {
        val position = message.position

        sparks.burst(position, message.normal, BURNING_SPARKS, 9.0, BURNING_COLOR, true)

        if (message.isPierced) {
            val exit = position.subtract(message.normal.scale(EXIT_DISTANCE))

            sparks.burst(exit, message.normal.reverse(), 2 * BURNING_SPARKS, 13.0, BURNING_COLOR, true)
        }

        repeat(6) {
            val velocity = message.normal.scale(0.05).add(randomVector(0.04))

            level.addParticle(
                ParticleTypes.SMOKE, position.x, position.y, position.z, velocity.x, velocity.y, velocity.z
            )
        }

        if (!style.leavesTracer) {
            lightUp(message)
        }
    }

    private fun raiseDust(level: ClientLevel, message: GunImpactMessage) {
        val position = message.position

        repeat(DUST_CLOUDS) {
            val velocity = message.normal.scale(0.12).add(randomVector(0.05))

            level.addParticle(
                ParticleTypes.POOF, true,
                position.x, position.y, position.z, velocity.x, velocity.y, velocity.z
            )
        }
    }

    private const val PARTICLE_DISTANCE = 32.0
    private const val DUST_CLOUDS = 6
    private const val BURNING_SPARKS = 45
    private const val EXIT_DISTANCE = 0.15

    private fun randomVector(size: Double) = Vec3(
        Random.nextDouble(-size, size), Random.nextDouble(-size, size), Random.nextDouble(-size, size)
    )

    fun tick() {
        val level = level ?: return

        slugs.values.removeIf { it.isStopped }
        slugs.values.forEach { tickSlug(level, it) }
        tracers.values.removeIf { secondsSince(it.startTime) > TRACER_TIME }
        flashes.values.removeIf { secondsSince(it.startTime) > SHOT_MEMORY_TIME }
        showPendingEffects()
        ticksSincePrediction++

        if (ticksSincePrediction > CONFIRMATION_TICKS) {
            predictedShots = 0
        }

        sequences.values.removeIf { secondsSince(it.startTime) > (it.gun.options.sequenceTicks + 10) * TICK }
        sparks.tick(level)
        GunChargingSounds.tick(level)
        GunMounts.tick()
    }

    private fun tickSlug(level: ClientLevel, slug: SlugVisual) {
        slug.previousPosition = slug.position

        val steps = slug.flight.stepsFor(TICK)

        repeat(steps) {
            slug.flight.advance(TICK / steps)
        }

        slug.position = slug.flight.position

        val hit = level.clip(
            ClipContext(
                slug.previousPosition, slug.position, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                Minecraft.getInstance().player!!
            )
        )

        if (hit.type != HitResult.Type.MISS || slug.flight.isSpent) {
            slug.position = hit.location
            slug.isStopped = true
        }

        checkPassing(slug, slug.previousPosition, slug.position)
    }

    private fun finishFlight(slug: SlugVisual, end: Vec3) {
        if (end.subtract(slug.position).dot(slug.flight.velocity) > 0.0) {
            checkPassing(slug, slug.position, end)
        }
    }

    private fun checkPassing(slug: SlugVisual, start: Vec3, end: Vec3) {
        val pass = slug.passDetector?.advance(listener, start, end, slug.flight.velocity.length())
            ?: return

        if (slug.isSupersonic && pass.distance < CRACK_DISTANCE) {
            crack(pass.position)
        }

        if (pass.distance < PASSING_DISTANCE) {
            slug.gun.options.sounds.passing?.let {
                playSound(it.get(), pass.position, PASSING_RANGE, Random.nextDouble(0.9, 1.15))
            }
        }
    }

    fun updateLights() {
        lights.removeIf { light ->
            val progress = secondsSince(light.startTime) / light.duration

            light.source.intensity = (light.power * (1.0 - progress).coerceIn(0.0, 1.0).pow(2.0)).toFloat()

            if (progress >= 1.0) {
                DynamicLightManager.removeLightSource(light.source)
            }

            progress >= 1.0
        }
    }

    fun render(event: RenderLevelStageEvent) {
        if (event.stage != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return
        }

        val lasers = findLasers(event.partialTick)

        if (slugs.isEmpty() && tracers.isEmpty() && sparks.isEmpty && lasers.isEmpty() && heldGlows.isEmpty()) {
            return
        }

        val camera = event.camera.position
        val rotation = Matrix4f(event.poseStack.last().pose())
        val buffers = Minecraft.getInstance().renderBuffers().bufferSource()
        val painter = GlowPainter(buffers.getBuffer(GlowRenderTypes.GLOW))

        fun view(position: Vec3) = rotation.transformPosition(
            Vector3f(
                (position.x - camera.x).toFloat(),
                (position.y - camera.y).toFloat(),
                (position.z - camera.z).toFloat()
            )
        )

        slugs.values.forEach { drawSlug(painter, it, event.partialTick.toDouble(), camera, ::view) }
        tracers.values.forEach { drawTracer(painter, it, camera, ::view) }
        sparks.draw(painter, event.partialTick.toDouble(), ::view)

        val pixelAngle = 2.0 / (RenderSystem.getProjectionMatrix().m11() * Minecraft.getInstance().window.height)

        for (laser in lasers) {
            val startWidth = max(0.008, laser.start.distanceTo(camera) * pixelAngle).toFloat()
            val endWidth = max(0.012, laser.end.distanceTo(camera) * pixelAngle).toFloat()
            val endAlpha = if (laser.hasHit) 0.05f else 0.0f

            painter.beam(view(laser.start), view(laser.end), startWidth, endWidth, laser.color, 0.16f, endAlpha)
        }

        heldGlows.forEach { drawGlow(painter, it) }
        heldGlows.clear()
        buffers.endBatch(GlowRenderTypes.GLOW)

        SurfaceGlowRenderer.draw(
            lasers.filter { it.hasHit }.map { createLaserDot(it, camera, ::view) } +
                tracers.values.mapNotNull { createImpactGlow(it, camera, ::view) }
        )
    }

    private fun drawSlug(
        painter: GlowPainter, slug: SlugVisual, partialTick: Double, camera: Vec3, view: (Vec3) -> Vector3f
    ) {
        val style = GunModels.of(slug.gun).style
        val position = slug.visiblePosition(slug.previousPosition.lerp(slug.position, partialTick))
        val direction = slug.flight.velocity.normalize()
        val distance = position.distanceTo(camera)
        val width = max(0.045, distance * MINIMUM_SLUG_ANGLE).toFloat() * style.slugSize
        val tail = position.subtract(direction.scale(SLUG_LENGTH + distance * 0.01))
        val trail = position.subtract(direction.scale(min(SLUG_TRAIL_LENGTH, slug.flight.distance)))

        painter.beam(view(trail), view(position), width * 0.7f, width * 1.3f, style.slugColor, 0.0f, 0.4f)
        painter.beam(view(tail), view(position), width, width, GlowColor.WHITE, 0.55f, 1.0f)
        painter.glow(view(position), width * 2.2f, style.slugColor, 0.75f)
        painter.glow(view(position), width * 1.1f, GlowColor.WHITE, 1.0f)
    }

    private fun progressOf(tracer: Tracer) = (secondsSince(tracer.startTime) / TRACER_TIME).coerceIn(0.0, 1.0)

    private fun coreFadeAt(progress: Double) = (1.0 - progress * 3.5).coerceIn(0.0, 1.0).toFloat()

    private fun createImpactGlow(tracer: Tracer, camera: Vec3, view: (Vec3) -> Vector3f): SurfaceGlow? {
        val strength = coreFadeAt(progressOf(tracer))

        if (strength == 0.0f) {
            return null
        }

        val size = max(0.5, tracer.end.distanceTo(camera) * 0.03).toFloat()

        return SurfaceGlow(view(tracer.end), tracer.style.slugColor, size, strength, size * 2.2f, 0.7f * strength)
    }

    private fun drawTracer(painter: GlowPainter, tracer: Tracer, camera: Vec3, view: (Vec3) -> Vector3f) {
        val progress = progressOf(tracer)
        val fade = (1.0 - progress).pow(2.2).toFloat()
        val coreFade = coreFadeAt(progress)
        val spreading = (0.55 + 1.4 * progress).toFloat()
        val path = tracer.end.subtract(tracer.start)
        val length = path.length()
        val segments = (length / 5.0).toInt().coerceIn(2, 64)

        fun visibilityAt(position: Vec3) =
            smoothstep((position.distanceTo(tracer.start) / TRACER_FADE_DISTANCE).coerceAtMost(1.0)).toFloat()

        fun widthAt(position: Vec3) = max(0.055, position.distanceTo(camera) * 0.0035).toFloat()

        for (index in 0 until segments) {
            val start = tracer.start.add(path.scale(index.toDouble() / segments))
            val end = tracer.start.add(path.scale((index + 1.0) / segments))
            val startWidth = widthAt(start)
            val endWidth = widthAt(end)
            val viewStart = view(start)
            val viewEnd = view(end)
            val startAlpha = visibilityAt(start)
            val endAlpha = visibilityAt(end)

            painter.beam(
                viewStart, viewEnd, startWidth * 4.5f * spreading, endWidth * 4.5f * spreading,
                tracer.style.flashColor, 0.3f * fade * startAlpha, 0.3f * fade * endAlpha
            )

            painter.beam(
                viewStart, viewEnd, startWidth * 1.7f * spreading, endWidth * 1.7f * spreading,
                tracer.style.slugColor, 0.75f * fade * startAlpha, 0.75f * fade * endAlpha
            )

            if (coreFade > 0.0f) {
                painter.beam(
                    viewStart, viewEnd, startWidth, endWidth,
                    GlowColor.WHITE, coreFade * startAlpha, coreFade * endAlpha
                )
            }
        }
    }

    private class LaserBeam(val start: Vec3, val end: Vec3, val color: GlowColor, val hasHit: Boolean)

    private fun findLasers(partialTick: Float): List<LaserBeam> {
        val level = level ?: return emptyList()

        val gunners = level.players().filter { !it.isSpectator }.map { CreatureView(it) } + GunMounts.views

        return gunners.mapNotNull { createLaser(level, it, partialTick) }
    }

    private fun createLaser(level: ClientLevel, gunner: GunnerView, partialTick: Float): LaserBeam? {
        if (gunner.gunStack.item !is GunItem) {
            return null
        }

        val laser = GunAttachments.laser(gunner.gunStack) ?: return null
        val lens = GunModels.findLens(gunner.gunStack) { it.laser != null }
        val reach = Minecraft.getInstance().gameRenderer.renderDistance * sqrt(2.0)
        val eye = gunner.eyePosition(partialTick)
        val end = eye.add(gunner.viewVector(partialTick).scale(reach))
        val creature = (gunner as? CreatureView)?.creature

        val hit = level.clip(
            ClipContext(eye, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, creature)
        )

        val color = GlowColor(
            (laser.color shr 16 and 0xFF) / 255.0f,
            (laser.color shr 8 and 0xFF) / 255.0f,
            (laser.color and 0xFF) / 255.0f
        )

        return LaserBeam(
            lens?.let { gunner.findGunPoint(it, partialTick) } ?: gunner.muzzlePosition(partialTick),
            hit.location,
            color,
            hit.type != HitResult.Type.MISS
        )
    }

    private fun createLaserDot(laser: LaserBeam, camera: Vec3, view: (Vec3) -> Vector3f): SurfaceGlow {
        val size = max(0.02, laser.end.distanceTo(camera) * 0.0035).toFloat()

        return SurfaceGlow(view(laser.end), laser.color, size * 3.0f, 1.0f, size * 5.0f, 0.6f)
    }

    fun drawHeld(
        gunner: GunnerReference,
        gun: GunItem,
        model: GunModel,
        poseStack: PoseStack,
        buffer: MultiBufferSource,
        isFirstPerson: Boolean
    ) {
        if (sequences[gunner]?.gun !== gun && flashes[gunner] == null) {
            return
        }

        val glow = HeldGlow(gunner, gun, model, Matrix4f(poseStack.last().pose()))

        if (isFirstPerson) {
            drawGlow(GlowPainter(buffer.getBuffer(GlowRenderTypes.GLOW)), glow)
        }
        else if (DynamicLightManager.isRenderingLevelEntities && heldGlows.size < MAXIMUM_HELD_GLOWS) {
            heldGlows.add(glow)
        }
    }

    private fun drawGlow(painter: GlowPainter, glow: HeldGlow) {
        val gun = glow.gun
        val model = glow.model
        val pose = glow.pose
        val sequence = sequences[glow.gunner]?.takeIf { it.gun === gun }
        val flash = flashes[glow.gunner]

        fun view(x: Float, y: Float, z: Float) = pose.transformPosition(Vector3f(x / 16.0f, y / 16.0f, z / 16.0f))

        val scale = pose.getScale(Vector3f()).x

        if (sequence != null && model.rails != null) {
            val progress = secondsSince(sequence.startTime) / (gun.options.sequenceTicks * TICK)

            RailArcs.draw(painter, model, progress.coerceIn(0.0, 1.0).toFloat(), scale, ::view)
        }

        if (flash != null) {
            val progress = secondsSince(flash.startTime) / model.style.flashTime

            if (progress < 1.0 && flash.isVisible) {
                drawFlash(painter, model, flash, progress.toFloat(), scale, ::view)
            }

            val strength = (1.0 - secondsSince(flash.startTime) / SHOT_RECOIL_TIME).coerceIn(0.0, 1.0).toFloat()

            if (model.rails != null && strength > 0.0f) {
                RailArcs.drawAfterglow(painter, model, strength, scale, ::view)
            }
        }
    }

    private fun drawFlash(
        painter: GlowPainter,
        model: GunModel,
        flash: Flash,
        progress: Float,
        scale: Float,
        view: (Float, Float, Float) -> Vector3f
    ) {
        val style = model.style
        val muzzle = model.muzzle
        val fade = (1.0f - progress).pow(1.5f)
        val size = style.flashSize * scale * (0.7f + 0.6f * progress)
        val center = view(muzzle.x, muzzle.y, muzzle.z)
        val random = Random(flash.seed)

        painter.glow(center, size * 1.5f, style.flashColor, 0.65f * fade)
        painter.glow(center, size * 0.55f, GlowColor.WHITE, fade)
        painter.ellipse(center, size * 4.2f, size * 0.09f, style.flashColor, 0.8f * fade)
        painter.ellipse(center, size * 2.2f, size * 0.045f, GlowColor.WHITE, 0.8f * fade)

        val plume = 16.0f * style.flashSize * 1.6f

        painter.beam(
            center, view(muzzle.x, muzzle.y, muzzle.z - plume), size * 0.38f, size * 0.05f,
            style.flashColor.mix(GlowColor.WHITE, 0.45f), 0.95f * fade, 0.0f
        )

        repeat(7) {
            val side = Vector3f(
                random.nextDouble(-1.0, 1.0).toFloat(),
                random.nextDouble(-1.0, 1.0).toFloat(),
                random.nextDouble(-0.9, 0.2).toFloat()
            ).normalize().mul(plume * random.nextDouble(0.3, 0.65).toFloat())

            painter.beam(
                center, view(muzzle.x + side.x, muzzle.y + side.y, muzzle.z + side.z), size * 0.12f, size * 0.01f,
                style.flashColor.mix(GlowColor.WHITE, 0.3f), 0.7f * fade, 0.0f
            )
        }
    }
}
