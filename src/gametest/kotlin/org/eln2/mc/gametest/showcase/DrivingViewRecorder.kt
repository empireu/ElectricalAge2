package org.eln2.mc.gametest.showcase

import net.minecraft.client.Minecraft
import net.minecraft.util.Mth
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.client.event.ViewportEvent
import net.minecraftforge.event.TickEvent
import net.minecraftforge.eventbus.api.EventPriority
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.content.vehicles.CarEntity
import kotlin.math.abs

@Mod.EventBusSubscriber(modid = MODID, value = [Dist.CLIENT], bus = Mod.EventBusSubscriber.Bus.FORGE)
object DrivingViewRecorder {
    private const val MOUSE_DEGREES_PER_SECOND = 40.0
    private const val DEGREES_PER_MOUSE_UNIT = 0.15
    private const val SECONDS_PER_DIRECTION = 1.0
    private const val MIN_FRAMES_PER_SECOND = 40.0
    private const val MAX_JUMP = 0.05
    private const val TICKS_TO_SIT_DOWN = 2

    private class Frame(
        val time: Double,
        val pitch: Double,
        val yaw: Double,
        val height: Double,
        val expectedPitch: Double,
        val expectedYaw: Double
    )

    private val frames = ArrayList<Frame>()
    private var isRecording = false
    private var time = 0.0
    private var previousNanoseconds = 0L
    private var mouseYaw = 0.0
    private var previousTilt = 0.0
    private var tilt = 0.0
    private var ticksInSeat = 0

    fun start() {
        frames.clear()
        time = 0.0
        previousNanoseconds = System.nanoTime()
        mouseYaw = 0.0
        isRecording = true
    }

    private fun drivenBuggy() = Minecraft.getInstance().player?.vehicle as? CarEntity

    @SubscribeEvent
    @JvmStatic
    fun onClientTick(event: TickEvent.ClientTickEvent) {
        val buggy = drivenBuggy()

        if (event.phase != TickEvent.Phase.END) {
            return
        }

        if (buggy == null) {
            ticksInSeat = 0
            return
        }

        ticksInSeat++

        val relativeYaw = Math.toRadians((Minecraft.getInstance().player!!.yRot - buggy.yRot).toDouble())

        previousTilt = tilt
        tilt = Math.toDegrees(buggy.poseAt(1.0f).viewPitch(relativeYaw))
    }

    @SubscribeEvent
    @JvmStatic
    fun onRenderTick(event: TickEvent.RenderTickEvent) {
        if (!isRecording || event.phase != TickEvent.Phase.START || drivenBuggy() == null) {
            previousNanoseconds = System.nanoTime()
            return
        }

        val now = System.nanoTime()
        val elapsed = (now - previousNanoseconds) * 1e-9

        previousNanoseconds = now
        time += elapsed

        val direction = if ((time / SECONDS_PER_DIRECTION).toInt() % 2 == 0) 1.0 else -1.0
        val degrees = direction * MOUSE_DEGREES_PER_SECOND * elapsed

        Minecraft.getInstance().player!!.turn(degrees / DEGREES_PER_MOUSE_UNIT, 0.0)
        mouseYaw += degrees
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    @JvmStatic
    fun onComputeCameraAngles(event: ViewportEvent.ComputeCameraAngles) {
        val buggy = drivenBuggy()

        if (!isRecording || buggy == null || ticksInSeat < TICKS_TO_SIT_DOWN || event.camera.isDetached) {
            return
        }

        val partialTick = event.partialTick.toFloat()

        frames.add(
            Frame(
                time,
                event.pitch.toDouble(),
                event.yaw.toDouble(),
                event.camera.position.y,
                Mth.lerp(event.partialTick, previousTilt, tilt),
                mouseYaw + buggy.getViewYRot(partialTick)
            )
        )
    }

    fun finish(name: String) {
        isRecording = false

        val steps = frames.zipWithNext()
        val duration = frames.last().time - frames.first().time
        val framesPerSecond = steps.size / duration
        val pitchJumps = steps.map { (from, to) -> abs(to.pitch - from.pitch - to.expectedPitch + from.expectedPitch) }
        val yawJumps = steps.map { (from, to) -> abs(to.yaw - from.yaw - to.expectedYaw + from.expectedYaw) }
        val stillFrames = steps.count { (from, to) -> to.pitch == from.pitch && to.expectedPitch != from.expectedPitch }
        val climb = steps.maxOf { (from, to) -> (to.height - from.height) / (to.time - from.time) }

        LOG.info(
            "SHOWCASE VIEW $name: %.0f frames per second, pitch jumps up to %.3f, yaw jumps up to %.3f, "
                .format(framesPerSecond, pitchJumps.max(), yawJumps.max()) +
                "%d of %d frames without tilt, the head rises at up to %.2f m/s"
                    .format(stillFrames, steps.size, climb)
        )

        check(framesPerSecond > MIN_FRAMES_PER_SECOND) {
            "Only $framesPerSecond frames per second, which is too few to judge the view"
        }

        check(pitchJumps.max() < MAX_JUMP && yawJumps.max() < MAX_JUMP) {
            "The view of the driver jumps in $name"
        }
    }
}
