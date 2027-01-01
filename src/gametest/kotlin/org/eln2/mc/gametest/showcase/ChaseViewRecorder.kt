package org.eln2.mc.gametest.showcase

import net.minecraft.client.Minecraft
import net.minecraft.util.Mth
import net.minecraft.world.phys.Vec3
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.client.event.ViewportEvent
import net.minecraftforge.eventbus.api.EventPriority
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.content.vehicles.CarEntity
import kotlin.math.abs
import kotlin.math.sqrt

@Mod.EventBusSubscriber(modid = MODID, value = [Dist.CLIENT], bus = Mod.EventBusSubscriber.Bus.FORGE)
object ChaseViewRecorder {
    private const val MIN_FRAMES_PER_SECOND = 40.0

    private class Frame(val time: Double, val pitch: Double, val offset: Vec3, val height: Double, val way: Double)

    class Motion(val way: Double, val tiltRate: Double, val liftRate: Double, val swayRate: Double)

    private val frames = ArrayList<Frame>()
    private var isRecording = false

    fun start() {
        frames.clear()
        isRecording = true
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    @JvmStatic
    fun onComputeCameraAngles(event: ViewportEvent.ComputeCameraAngles) {
        val car = Minecraft.getInstance().player?.vehicle as? CarEntity

        if (!isRecording || car == null || !event.camera.isDetached) {
            return
        }

        val camera = event.camera.position
        val offset = camera.subtract(car.getPosition(event.partialTick.toFloat()))
        val way = Mth.lerp(event.partialTick, car.zo, car.z)

        frames.add(Frame(System.nanoTime() * 1e-9, event.pitch.toDouble(), offset, camera.y, way))
    }

    fun finish(name: String): Motion {
        isRecording = false

        val steps = frames.zipWithNext().filter { (from, to) -> to.time > from.time }
        val duration = frames.last().time - frames.first().time
        val framesPerSecond = steps.size / duration

        fun rates(change: (Frame, Frame) -> Double) =
            steps.map { (from, to) -> abs(change(from, to)) / (to.time - from.time) to to.time - from.time }

        fun average(rates: List<Pair<Double, Double>>) =
            sqrt(rates.sumOf { (rate, time) -> rate * rate * time } / duration)

        val way = frames.last().way - frames.first().way
        val tilting = rates { from, to -> to.pitch - from.pitch }
        val lifting = rates { from, to -> to.height - from.height }
        val swaying = rates { from, to -> to.offset.subtract(from.offset).horizontalDistance() }

        LOG.info(
            "SHOWCASE CHASE $name: %.0f frames per second over %.0f blocks, ".format(framesPerSecond, way) +
                "tilt %.1f (up to %.0f) degrees/s, lift %.2f (up to %.1f) m/s, sway %.2f (up to %.1f) m/s".format(
                    average(tilting), tilting.maxOf { it.first }, average(lifting), lifting.maxOf { it.first },
                    average(swaying), swaying.maxOf { it.first }
                )
        )

        check(framesPerSecond > MIN_FRAMES_PER_SECOND) {
            "Only $framesPerSecond frames per second, which is too few to judge the view"
        }

        return Motion(way, average(tilting), average(lifting), average(swaying))
    }
}
