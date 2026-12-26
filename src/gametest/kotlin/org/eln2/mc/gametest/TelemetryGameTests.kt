package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.BarrelBlockEntity
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.BatteryCell
import org.eln2.mc.common.content.InstrumentRange
import org.eln2.mc.common.content.LevelSensorCell
import org.eln2.mc.common.content.NixieDisplayCell
import org.eln2.mc.common.content.NixieFormat
import org.eln2.mc.common.content.RadioReceiverCell
import org.eln2.mc.common.content.RadioStation
import org.eln2.mc.common.content.RadioTransmitterCell
import org.eln2.mc.common.content.RangedInstrument
import org.eln2.mc.common.content.SignalOutputCell
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.SirenCell
import org.eln2.mc.common.content.modules.Eln2Batteries
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.processing.PhaseChangeModuleBlockEntity
import org.eln2.mc.common.parts.foundation.Part

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object TelemetryGameTests {
    private fun <T> Part.read(action: () -> T) = graph().runSuspended { action() }

    private fun Part.signal() = read { cellAs<SignalOutputCell>().electrical.signalSource.signal }

    private fun Part.setReference(value: Double) = read { cellAs<SignalReferenceCell>().value = value }

    private fun Part.setChannel(channel: Int) = read { (cell() as RadioStation).channel = channel }

    private fun Part.setRange(low: Double, high: Double) = read {
        (cell() as RangedInstrument).range = InstrumentRange(low, high)
    }

    private fun show(value: Double, low: Double, high: Double) =
        NixieFormat.format(value, NixieFormat.countDecimals(InstrumentRange(low, high)))
            .joinToString("") { symbol -> symbol.character + (if (symbol.hasPoint) "." else "") }

    @GameTest(template = ARENA)
    @JvmStatic
    fun numbersFitOnTheDisplay(helper: GameTestHelper) {
        val expectations = listOf(
            Triple(42.0, 0.0 to 50.0, "42.00"),
            Triple(7.126, 0.0 to 50.0, " 7.13"),
            Triple(-7.5, -50.0 to 50.0, "-7.50"),
            Triple(-42.27, -50.0 to 50.0, "-42.3"),
            Triple(240.0, 0.0 to 400.0, "240.0"),
            Triple(-240.04, -400.0 to 400.0, "-240"),
            Triple(1234.6, 0.0 to 3000.0, "1235"),
            Triple(5.0, 0.0 to 3000.0, "   5"),
            Triple(-0.001, 0.0 to 50.0, " 0.00"),
            Triple(99999.0, 0.0 to 9999.0, "9999"),
            Triple(-99999.0, 0.0 to 9999.0, "-999")
        )

        expectations.forEach { (value, range, expected) ->
            val shown = show(value, range.first, range.second)

            checkThat(shown == expected) {
                "$value on a display from $range shows '$shown' instead of '$expected'"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun nixieDisplayShowsTheSignal(helper: GameTestHelper) {
        val reference = helper.placePart(6, 8, Eln2Signal.SIGNAL_REFERENCE_PART)
        val display = helper.placePart(7, 8, Eln2Signal.NIXIE_DISPLAY_PART)
        val cell = display.cellAs<NixieDisplayCell>()

        checkConnected(reference, display)
        display.setRange(0.0, 400.0)
        reference.setReference(60.0)

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkClose(240.0, display.read { cell.reading }, 1e-9, "Number for 60 V")
                display.setRange(100.0, -100.0)
            }
            .thenExecuteAfter(5) {
                checkClose(-20.0, display.read { cell.reading }, 1e-9, "Number with a reversed range")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun sirenHasHysteresis(helper: GameTestHelper) {
        val reference = helper.placePart(6, 8, Eln2Signal.SIGNAL_REFERENCE_PART)
        val siren = helper.placePart(7, 8, Eln2Signal.SIREN_PART)
        val cell = siren.cellAs<SirenCell>()

        fun checkActive(expected: Boolean, description: String) = checkThat(siren.read { cell.isActive } == expected) {
            "The siren is ${if (expected) "silent" else "active"} $description"
        }

        checkConnected(reference, siren)
        reference.setReference(49.0)

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkActive(false, "below the threshold")
                reference.setReference(60.0)
            }
            .thenExecuteAfter(5) {
                checkActive(true, "above the threshold")
                reference.setReference(48.0)
            }
            .thenExecuteAfter(5) {
                checkActive(true, "just below the threshold")
                reference.setReference(40.0)
            }
            .thenExecuteAfter(5) {
                checkActive(false, "well below the threshold")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun levelSensorMeasuresAllFluidsOfAMixture(helper: GameTestHelper) {
        val tankPosition = arenaPosition(4, 7)

        helper.placeCellBlock(tankPosition, Eln2ForgeFluids.IRON_TANK.blockAndItem.block.get())

        val tank = helper.getBlockEntity(tankPosition) as PhaseChangeModuleBlockEntity
        val sensor = helper.placePart(4, 8, Eln2Signal.LEVEL_SENSOR_PART)

        tank.liquidTank.fill(FluidStack(Fluids.WATER, 1600), IFluidHandler.FluidAction.EXECUTE)
        tank.liquidTank.fill(FluidStack(Eln2ForgeFluids.DIESEL.get(), 2000), IFluidHandler.FluidAction.EXECUTE)

        helper.startSequence()
            .thenExecuteAfter(12) {
                checkClose(100.0, sensor.signal(), 0.5, "Signal of a full tank with two liquids")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun levelSensorMeasuresTanksContainersAndBatteries(helper: GameTestHelper) {
        val tankPosition = arenaPosition(4, 7)
        val barrelPosition = arenaPosition(8, 8).below()

        helper.placeCellBlock(tankPosition, Eln2ForgeFluids.IRON_TANK.blockAndItem.block.get())
        helper.setBlock(barrelPosition, Blocks.BARREL)

        val tank = helper.getBlockEntity(tankPosition) as PhaseChangeModuleBlockEntity
        val barrel = helper.getBlockEntity(barrelPosition) as BarrelBlockEntity
        val battery = helper.placePart(12, 7, Eln2Batteries.BATTERY_PART_12V)
        val batteryCell = battery.cellAs<BatteryCell>()

        val tankSensor = helper.placePart(4, 8, Eln2Signal.LEVEL_SENSOR_PART)
        val barrelSensor = helper.placePart(8, 8, Eln2Signal.LEVEL_SENSOR_PART)
        val batterySensor = helper.placePart(12, 8, Eln2Signal.LEVEL_SENSOR_PART)
        val idleSensor = helper.placePart(8, 12, Eln2Signal.LEVEL_SENSOR_PART)

        // Liquids can only take up nine tenths of the tank:
        val expectedTankLevel = 3000.0 / 3600.0

        tank.liquidTank.fill(FluidStack(Fluids.WATER, 3000), IFluidHandler.FluidAction.EXECUTE)
        repeat(9) { barrel.setItem(it, ItemStack(Items.IRON_INGOT, 64)) }

        battery.read {
            batteryCell.energy = batteryCell.model.energyCapacity * 0.4
        }

        helper.startSequence()
            .thenExecuteAfter(12) {
                checkClose(100.0 * expectedTankLevel, tankSensor.signal(), 0.5, "Signal of the tank")
                checkClose(100.0 / 3.0, barrelSensor.signal(), 0.5, "Signal of the barrel")
                checkClose(40.0, batterySensor.signal(), 0.5, "Signal of the battery")
                checkClose(0.0, idleSensor.signal(), 1e-9, "Signal without a target")

                checkThat(!idleSensor.cellAs<LevelSensorCell>().hasTarget) {
                    "The sensor measures something where nothing is"
                }

                tankSensor.setRange(100.0, 50.0)
            }
            .thenExecuteAfter(5) {
                checkClose(
                    200.0 * (1.0 - expectedTankLevel), tankSensor.signal(), 1.0,
                    "Signal of the tank with a reversed range"
                )
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun radioCarriesTheHighestSignalOfItsChannel(helper: GameTestHelper) {
        val references = listOf(4, 8).map { helper.placePart(it, 12, Eln2Signal.SIGNAL_REFERENCE_PART) }
        val transmitters = listOf(4, 8).map { helper.placePart(it, 11, Eln2Signal.RADIO_TRANSMITTER_PART) }
        val receiver = helper.placePart(6, 5, Eln2Signal.RADIO_RECEIVER_PART)
        val stranger = helper.placePart(10, 5, Eln2Signal.RADIO_RECEIVER_PART)

        references.zip(transmitters).forEach { (reference, transmitter) ->
            checkConnected(reference, transmitter)
            transmitter.setChannel(701)
        }

        references[0].setReference(30.0)
        references[1].setReference(80.0)
        receiver.setChannel(701)
        stranger.setChannel(702)

        helper.startSequence()
            .thenExecuteAfter(12) {
                checkClose(80.0, receiver.signal(), 1e-3, "Received signal")
                checkClose(0.0, stranger.signal(), 1e-9, "Signal on an empty channel")

                checkThat(receiver.cellAs<RadioReceiverCell>().isReceiving) {
                    "The receiver does not see its transmitters"
                }

                checkThat(!stranger.cellAs<RadioReceiverCell>().isReceiving) {
                    "The receiver on the empty channel receives something"
                }

                transmitters[1].setChannel(702)
            }
            .thenExecuteAfter(20) {
                checkClose(30.0, receiver.signal(), 1e-3, "Signal after one transmitter left")
                checkClose(80.0, stranger.signal(), 1e-3, "Signal after one transmitter arrived")
                helper.setBlock(arenaPosition(4, 11), Blocks.AIR)
            }
            .thenExecuteAfter(20) {
                checkClose(0.0, receiver.signal(), 1e-9, "Signal after the transmitter was removed")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun telemetrySettingsAreRestored(helper: GameTestHelper) {
        val display = helper.placePart(4, 8, Eln2Signal.NIXIE_DISPLAY_PART)
        val siren = helper.placePart(6, 8, Eln2Signal.SIREN_PART)
        val transmitter = helper.placePart(8, 8, Eln2Signal.RADIO_TRANSMITTER_PART)

        display.setRange(-20.0, 250.0)
        siren.read { siren.cellAs<SirenCell>().isSilent = true }
        transmitter.setChannel(703)

        fun restore(part: Part) = part.graph().let { graph ->
            val tag = graph.runSuspended { graph.toNbt() }

            CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level).getCellByLocator(part.cell().locator)
        }

        checkThat((restore(display) as NixieDisplayCell).range == InstrumentRange(-20.0, 250.0)) {
            "The range of the display was lost"
        }

        checkThat((restore(siren) as SirenCell).isSilent) {
            "The siren is loud again"
        }

        checkThat((restore(transmitter) as RadioTransmitterCell).channel == 703) {
            "The channel was lost"
        }

        helper.succeed()
    }
}
