package org.eln2.mc.gametest

import io.netty.buffer.Unpooled
import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.world.level.block.Block
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MINUS
import org.eln2.mc.MODID
import org.eln2.mc.PLUS
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.battery.BatteryControllerBlockEntity
import org.eln2.mc.common.content.battery.BatteryControllerCell
import org.eln2.mc.common.content.battery.BatteryControllerMenu
import org.eln2.mc.common.content.battery.BatteryControllerObject
import org.eln2.mc.common.content.battery.BatteryRegulatorStatus
import org.eln2.mc.common.content.battery.BatterySample
import org.eln2.mc.common.content.battery.BatterySetting
import org.eln2.mc.common.content.battery.IndustrialBatteryBlockEntity
import org.eln2.mc.common.content.modules.Eln2Batteries
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object BatteryControllerGameTests {
    private const val SETTLING_TICKS = 60
    private val POSITION = arenaPosition(6, 7)
    private val PRIMITIVE get() = Eln2Batteries.PRIMITIVE_BATTERY_CONTROLLER_BLOCK.block.get()
    private val ADVANCED get() = Eln2Batteries.BATTERY_CONTROLLER_BLOCK.block.get()

    private class Storage(
        val controller: BatteryControllerBlockEntity,
        val batteries: List<IndustrialBatteryBlockEntity>
    ) {
        val cell get() = controller.cell
        val regulator get() = cell.controller.regulator

        fun checkStatus(expected: BatteryRegulatorStatus) = checkThat(cell.readout.status == expected) {
            "The status is ${cell.readout.status} instead of $expected, the readout is ${cell.readout}"
        }
    }

    private fun GameTestHelper.placeController(block: Block, position: BlockPos = POSITION) =
        placeCellBlock(position, block) as BatteryControllerBlockEntity

    private fun GameTestHelper.placeStorage(
        block: Block,
        charge: Double = 0.5,
        isReversed: Boolean = false
    ): Storage {
        val controller = placeController(block)

        val batteries = (5..9).map {
            placeCellBlock(
                arenaPosition(2, it), Eln2Batteries.INDUSTRIAL_BATTERY_BLOCK.block.get()
            ) as IndustrialBatteryBlockEntity
        }

        val (positive, negative) = if (isReversed) {
            BatteryControllerObject.BATTERY_NEGATIVE to BatteryControllerObject.BATTERY_POSITIVE
        }
        else {
            BatteryControllerObject.BATTERY_POSITIVE to BatteryControllerObject.BATTERY_NEGATIVE
        }

        connectTerminals(controller, positive, batteries.first(), PLUS)
        connectTerminals(controller, negative, batteries.last(), MINUS)

        batteries.first().cell.graph.runSuspended {
            batteries.forEach { it.cell.setCharge(charge) }
        }

        return Storage(controller, batteries)
    }

    private fun GameTestHelper.connectSource(storage: Storage, potential: Double): Part {
        val positive = placePart(10, 5, POWER_INTERFACE)
        val negative = placePart(10, 11, POWER_INTERFACE)
        val wire = placePart(11, 5, ELECTRICAL_WIRE_ITEM)
        val source = placePart(12, 5, VOLTAGE_SOURCE_ITEM, FacingDirection.WEST)

        placePart(11, 11, GROUND_ITEM)
        checkConnected(positive, wire)
        checkConnected(wire, source)
        connectTerminal(storage.controller, BatteryControllerObject.BUS_POSITIVE, positive)
        connectTerminal(storage.controller, BatteryControllerObject.BUS_NEGATIVE, negative)
        source.setSourcePotential(potential)

        return source
    }

    private fun checkSupport(helper: GameTestHelper, block: Block) {
        val storage = helper.placeStorage(block)
        val source = helper.connectSource(storage, 240.0)
        val rating = storage.cell.options.rating

        helper.startSequence()
            .thenExecuteAfter(SETTLING_TICKS) {
                storage.checkStatus(BatteryRegulatorStatus.Charging)

                val readout = storage.cell.readout
                val busPower = readout.busPotential * readout.busCurrent
                val settings = storage.cell.settings

                checkClose(rating.efficiency * busPower, readout.batteryPower, 0.03 * busPower, "Charging power")
                checkThat(busPower <= rating.power * 1.01) { "The controller takes $busPower W" }

                checkThat(readout.batteryCurrent in 20.0..settings[BatterySetting.ChargeCurrent] * 1.01) {
                    "The battery is charged with ${readout.batteryCurrent} A"
                }

                source.setSourcePotential(234.0)
            }
            .thenExecuteAfter(SETTLING_TICKS) {
                storage.checkStatus(BatteryRegulatorStatus.Idle)
                checkClose(0.0, storage.cell.readout.busCurrent, 0.05, "Bus current at rest")
                checkClose(0.0, storage.cell.readout.batteryCurrent, 0.05, "Battery current at rest")
                source.setSourcePotential(225.0)
            }
            .thenExecuteAfter(SETTLING_TICKS) {
                storage.checkStatus(BatteryRegulatorStatus.Discharging)

                val readout = storage.cell.readout
                val busPower = -readout.busPotential * readout.busCurrent
                val batteryPower = -readout.batteryPower

                checkThat(busPower in 0.5 * rating.power..1.01 * rating.power) {
                    "The controller gives $busPower W"
                }

                checkClose(rating.efficiency * batteryPower, busPower, 0.03 * batteryPower, "Supplied power")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun primitiveBatteryControllerChargesRestsAndSupportsTheBus(helper: GameTestHelper) =
        checkSupport(helper, PRIMITIVE)

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun batteryControllerChargesRestsAndSupportsTheBus(helper: GameTestHelper) = checkSupport(helper, ADVANCED)

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun batteryControllerStartsABusWithoutPower(helper: GameTestHelper) {
        val storage = helper.placeStorage(PRIMITIVE)
        val load = helper.placeBulbLoad(11, 4)
        val positive = helper.placePart(10, 5, POWER_INTERFACE)
        val negative = helper.placePart(10, 11, POWER_INTERFACE)

        helper.placePart(11, 11, GROUND_ITEM)
        helper.connectTerminal(storage.controller, BatteryControllerObject.BUS_POSITIVE, positive)
        helper.connectTerminal(storage.controller, BatteryControllerObject.BUS_NEGATIVE, negative)

        helper.startSequence()
            .thenExecuteAfter(SETTLING_TICKS) {
                val expected = storage.cell.settings[BatterySetting.BusDischargePotential]
                val potential = storage.cell.graph.runSuspended { abs(load.loadCell.potential) }

                storage.checkStatus(BatteryRegulatorStatus.Discharging)
                checkClose(expected, potential, 1.0, "Potential of the load")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun signalLimitsTheBatteryController(helper: GameTestHelper) {
        val storage = helper.placeStorage(PRIMITIVE)
        val reference = helper.placePart(5, 7, Eln2Signal.SIGNAL_REFERENCE_PART, FacingDirection.EAST)

        helper.connectSource(storage, 225.0)

        checkThat(storage.cell.connections.contains(reference.cell())) {
            "The controller is not connected to the signal"
        }

        helper.startSequence()
            .thenExecuteAfter(SETTLING_TICKS) {
                storage.checkStatus(BatteryRegulatorStatus.Standby)
                storage.cell.graph.runSuspended { reference.cellAs<SignalReferenceCell>().value = 50.0 }
            }
            .thenExecuteAfter(SETTLING_TICKS) {
                val readout = storage.cell.readout
                val ratedPower = storage.cell.options.rating.power

                checkClose(
                    0.5 * ratedPower, -readout.busPotential * readout.busCurrent, 0.05 * ratedPower,
                    "Supplied power at half signal"
                )

                checkClose(
                    readout.charge * 100.0, storage.cell.controller.signalOutput.signal, 0.1, "Signal of the charge"
                )
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun batteryControllerRefusesAReversedBattery(helper: GameTestHelper) {
        val storage = helper.placeStorage(PRIMITIVE, isReversed = true)

        helper.connectSource(storage, 240.0)

        helper.startSequence()
            .thenExecuteAfter(20) {
                storage.checkStatus(BatteryRegulatorStatus.ReversedBattery)

                val current = storage.cell.graph.runSuspended {
                    storage.batteries.first().cell.generator.source.current
                }

                checkClose(0.0, current, 0.01, "Current of the battery")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun batteryControllerDisconnectsAtHighVoltageAndBreaksAboveItsLimit(helper: GameTestHelper) {
        val storage = helper.placeStorage(ADVANCED)
        val source = helper.connectSource(storage, 450.0)

        helper.startSequence()
            .thenExecuteAfter(20) {
                storage.checkStatus(BatteryRegulatorStatus.Overvoltage)
                checkClose(0.0, storage.cell.readout.busCurrent, 0.01, "Bus current")
                checkClose(0.0, storage.cell.readout.batteryCurrent, 0.01, "Battery current")
                source.setSourcePotential(700.0)
            }
            .thenWaitUntil {
                checkThat(helper.getBlockState(POSITION).isAir) { "The controller is still there" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun batteryControllerSavesItsSettingsAndCharge(helper: GameTestHelper) {
        val saved = helper.placeController(ADVANCED).cell
        val changed = saved.settings.with(BatterySetting.CutoffPotential, 200.0).copy(isEnabled = false)
        val regulator = saved.controller.regulator

        saved.settings = changed

        val (state, tag) = saved.graph.runSuspended {
            regulator.state = regulator.state.copy(charge = 0.7, isCalibrated = true, isEmpty = true)
            regulator.state to saved.graph.toNbt()
        }

        val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
            .getCellByLocator(saved.locator) as BatteryControllerCell

        checkThat(restored.settings == changed) { "The settings became ${restored.settings}" }
        checkThat(restored.controller.regulator.state == state) {
            "The state became ${restored.controller.regulator.state} instead of $state"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun batteryControllerKeepsItsSettingsAsAnItem(helper: GameTestHelper) {
        val target = POSITION.east(3)
        val controller = helper.placeController(ADVANCED)
        val changed = controller.cell.settings
            .with(BatterySetting.Reserve, 0.3)
            .with(BatterySetting.ChargePotential, 290.0)
            .copy(isEnabled = false)

        controller.cell.settings = changed

        val drops = Block.getDrops(
            helper.getBlockState(POSITION), helper.level, helper.absolutePos(POSITION), controller
        )

        checkThat(drops.size == 1) { "The controller dropped $drops" }

        val absolute = helper.absolutePos(target)
        val state = ADVANCED.defaultBlockState()

        helper.level.setBlockAndUpdate(absolute, state)
        ADVANCED.setPlacedBy(helper.level, absolute, state, null, drops.single())

        val placed = helper.getBlockEntity(target) as BatteryControllerBlockEntity

        checkThat(placed.cell.settings == changed) {
            "The settings became ${placed.cell.settings} instead of $changed"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun batteryControllerMenuShowsAndChangesTheSettings(helper: GameTestHelper) {
        val controller = helper.placeController(PRIMITIVE)
        val player = helper.placeServerPlayer(POSITION.south())
        val buffer = FriendlyByteBuf(Unpooled.buffer())
        val sample = BatterySample(250.0f, -12.0f, 0.4f)

        try {
            controller.cell.history.add(sample)
            controller.writeScreenData(buffer)

            val shown = BatteryControllerMenu.read(1, player.inventory, buffer)

            checkThat(buffer.readableBytes() == 0) { "${buffer.readableBytes()} bytes are left" }
            checkThat(shown.options === controller.cell.options) { "The menu shows the wrong controller" }
            checkThat(shown.settings == controller.cell.settings) { "The menu shows ${shown.settings}" }
            checkThat(shown.history.samples.toList() == listOf(sample)) { "The history is ${shown.history.samples}" }

            val menu = controller.createMenu(1, player.inventory, player)

            checkThat(menu.stillValid(player)) { "The menu closes at once" }

            menu.onSettings(
                controller.cell.settings
                    .with(BatterySetting.ChargePotential, 1e9)
                    .with(BatterySetting.ChargeCurrent, Double.NaN)
                    .with(BatterySetting.Reserve, 0.25),
                1
            )

            val settings = controller.cell.settings
            val rating = controller.cell.options.rating

            checkClose(rating.maxPotential, settings[BatterySetting.ChargePotential], 1e-9, "Charge potential")
            checkClose(0.0, settings[BatterySetting.ChargeCurrent], 1e-9, "Charge current")
            checkClose(0.25, settings[BatterySetting.Reserve], 1e-9, "Reserve")

            player.moveTo(player.x + 30.0, player.y, player.z)
            checkThat(!menu.stillValid(player)) { "The menu stays open far away" }
        }
        finally {
            player.leave()
        }

        helper.succeed()
    }
}
