package org.eln2.mc.gametest

import io.netty.buffer.Unpooled
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.AnalogOscilloscopeCell
import org.eln2.mc.common.content.AnalogOscilloscopeListener
import org.eln2.mc.common.content.AnalogOscilloscopePart
import org.eln2.mc.common.content.ScopeSample
import org.eln2.mc.common.content.ScopeSettings
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.parts.foundation.GridCellPart
import org.eln2.mc.common.parts.foundation.Part

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object AnalogOscilloscopeGameTests {
    private fun Part.setReference(signal: Double) = graph().runSuspended {
        cellAs<SignalReferenceCell>().value = signal
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun oscilloscopeReadsBothSides(helper: GameTestHelper) {
        val first = helper.placePart(6, 8, Eln2Signal.SIGNAL_REFERENCE_PART)
        val scope = helper.placePart(7, 8, Eln2Signal.ANALOG_OSCILLOSCOPE_PART)
        val second = helper.placePart(8, 8, Eln2Signal.SIGNAL_REFERENCE_PART)
        val cell = scope.cellAs<AnalogOscilloscopeCell>()

        checkConnected(first, scope)
        checkConnected(scope, second)
        first.setReference(12.0)
        second.setReference(87.0)

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkClose(12.0, cell.getPotential(0), 1e-3, "Input 1 at the left side")
                checkClose(87.0, cell.getPotential(1), 1e-3, "Input 2 at the right side")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun oscilloscopeReadsTheSocketsAtTheFront(helper: GameTestHelper) {
        val scope = helper.placePart(8, 8, Eln2Signal.ANALOG_OSCILLOSCOPE_PART) as GridCellPart<*>
        val cell = scope.cellAs<AnalogOscilloscopeCell>()

        listOf(0 to 30.0, 1 to 65.0).forEach { (channel, signal) ->
            val reference = helper.placePart(5 + 6 * channel, 11, Eln2Signal.SIGNAL_REFERENCE_PART)

            connectSignalTerminals(helper.level, reference as GridCellPart<*>, 0, scope, channel)
            reference.setReference(signal)
        }

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkClose(30.0, cell.getPotential(0), 1e-2, "Input 1 at its socket")
                checkClose(65.0, cell.getPotential(1), 1e-2, "Input 2 at its socket")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun oscilloscopeTakesAHundredSamplesPerSecond(helper: GameTestHelper) {
        val scope = helper.placePart(7, 8, Eln2Signal.ANALOG_OSCILLOSCOPE_PART)
        val cell = scope.cellAs<AnalogOscilloscopeCell>()
        val samples = ArrayList<ScopeSample>()

        scope.graph().runSuspended {
            cell.listener = AnalogOscilloscopeListener { synchronized(samples) { samples.addAll(it) } }
        }

        helper.startSequence()
            .thenExecuteAfter(40) {
                synchronized(samples) {
                    checkThat(samples.size >= 50) { "There are only ${samples.size} samples" }

                    samples.zipWithNext { before, after ->
                        checkClose(0.01, after.time - before.time, 1e-9, "Time between two samples")
                    }

                    checkThat(samples.all { it.first == 0.0 && it.second == 0.0 }) { "An open input is not at 0 V" }
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun oscilloscopeKeepsItsSettings(helper: GameTestHelper) {
        val scope = helper.placePart(5, 8, Eln2Signal.ANALOG_OSCILLOSCOPE_PART) as AnalogOscilloscopePart
        val tag = scope.getServerSaveTag()

        fun load() = Eln2Signal.ANALOG_OSCILLOSCOPE_PART.part.get().create(scope.placement).also {
            it.loadServerSaveTag(tag)
        } as AnalogOscilloscopePart

        val changed = ScopeSettings().copy(timeBase = 5, triggerLevel = -3, isTriggeredBySecond = true)

        tag.putByteArray("settings", changed.pack())
        load().let {
            checkThat(it.serverSettings == changed) { "The settings are ${it.serverSettings}" }
            checkThat(ScopeSettings.unpack(it.getServerSaveTag().getByteArray("settings")) == changed) {
                "The settings were not saved again"
            }
        }

        tag.putByteArray("settings", byteArrayOf(1, 2, 3))
        checkThat(load().serverSettings == ScopeSettings()) { "Broken settings were loaded" }

        val buffer = FriendlyByteBuf(Unpooled.buffer())
        buffer.writeByteArray(byteArrayOf(1, 2, 3))

        val failure = runCatching { AnalogOscilloscopePart.SettingsPacket.deserialize(buffer) }.exceptionOrNull()

        checkThat(failure is IllegalArgumentException) { "A broken packet ended with $failure" }
        helper.succeed()
    }
}
