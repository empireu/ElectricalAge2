package org.eln2.mc.client

import net.minecraft.client.Minecraft
import net.minecraftforge.event.TickEvent
import org.ageseries.libage.utils.PausableClock
import org.eln2.mc.ClientOnly
import java.util.function.LongSupplier

@ClientOnly
object ClientClock : LongSupplier {
    private const val NANOSECONDS_PER_MILLISECOND = 1_000_000L

    private val clock = PausableClock(System::nanoTime)

    val milliseconds get() = getAsLong() / NANOSECONDS_PER_MILLISECOND

    override fun getAsLong() = clock.getAsLong()

    fun onRenderTick(event: TickEvent.RenderTickEvent) {
        if (event.phase == TickEvent.Phase.START) {
            clock.setPaused(Minecraft.getInstance().isPaused)
        }
    }
}
