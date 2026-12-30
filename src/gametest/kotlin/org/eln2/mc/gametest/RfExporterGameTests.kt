package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.energy.IEnergyStorage
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.JOULES_PER_FE
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.RfExporterBlockEntity
import org.eln2.mc.common.content.RfExporterCell
import org.eln2.mc.common.content.RfExporterStatus
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object RfExporterGameTests {
    private const val SETTLING_TICKS = 60
    private const val MEASURED_TICKS = 100

    private val POSITION = arenaPosition(8, 8)
    private val RECEIVER = POSITION.north()
    private val OPTIONS get() = Eln2PowerDevices.RF_EXPORTER_OPTIONS
    private val RATED_POWER get() = !OPTIONS.charge.load.ratedPower

    private fun GameTestHelper.placeExporter(isPowered: Boolean = true): RfExporterBlockEntity {
        val exporter = placeCellBlock(
            POSITION, Eln2PowerDevices.RF_EXPORTER_BLOCK.block.get()
        ) as RfExporterBlockEntity

        if (isPowered) {
            val source = placePart(6, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

            placePart(7, 8, ELECTRICAL_WIRE_ITEM)
            placePart(9, 8, ELECTRICAL_WIRE_ITEM)
            placePart(10, 8, GROUND_ITEM)
            source.setSourcePotential(240.0)
        }

        return exporter
    }

    private fun GameTestHelper.placeReceiver(position: BlockPos = RECEIVER): TestEnergyStorage {
        setBlock(position, ENERGY_RECEIVER_BLOCK)

        return TestEnergyReceiver.storageOf(getBlockEntity(position))
    }

    private fun RfExporterBlockEntity.setStoredEnergy(energy: Double) = cell.graph.runSuspended {
        cell.store(-!cell.storedEnergy)
        cell.store(energy)
    }

    private fun RfExporterBlockEntity.storageAt(side: Direction?): IEnergyStorage? =
        getCapability(ForgeCapabilities.ENERGY, side).resolve().orElse(null)

    @GameTest(template = ARENA)
    @JvmStatic
    fun rfExporterIsRatedForWhatItsPowerIsWorth(helper: GameTestHelper) {
        checkThat(OPTIONS.ratedOutput == 180 && OPTIONS.capacity == 7200) {
            "The exporter gives ${OPTIONS.ratedOutput} FE per tick and stores ${OPTIONS.capacity} FE"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun rfExporterFillsTheBlockBehindItAtItsRatedPower(helper: GameTestHelper) {
        val exporter = helper.placeExporter()
        val storage = helper.placeReceiver()
        var energyBefore = 0

        helper.startSequence()
            .thenExecuteAfter(SETTLING_TICKS) {
                energyBefore = storage.energyStored
            }
            .thenExecuteAfter(MEASURED_TICKS) {
                val exported = storage.energyStored - energyBefore
                val expected = OPTIONS.ratedOutput * MEASURED_TICKS

                checkClose(expected.toDouble(), exported.toDouble(), 0.02 * expected, "FE in $MEASURED_TICKS ticks")
                checkClose(RATED_POWER, !exporter.cell.inputPower, 0.01 * RATED_POWER, "Input power")

                checkThat(exporter.status == RfExporterStatus.Exporting) {
                    "The status is ${exporter.status}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun rfExporterTakesNoPowerWhenTheReceiverIsFull(helper: GameTestHelper) {
        val exporter = helper.placeExporter()
        val storage = helper.placeReceiver()

        storage.limitTo(1001)

        helper.startSequence()
            .thenExecuteAfter(300) {
                checkThat(storage.energyStored == 1001) { "The receiver has ${storage.energyStored} FE" }
                checkClose(0.0, !exporter.cell.inputPower, 1.0, "Input power")

                checkThat(exporter.status == RfExporterStatus.Waiting) {
                    "The status is ${exporter.status}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun rfExporterPaysForEveryFeItGives(helper: GameTestHelper) {
        val exporter = helper.placeExporter(isPowered = false)
        val storage = helper.placeReceiver()
        val energy = 1000.0
        val expected = (energy * OPTIONS.efficiency / JOULES_PER_FE).toInt()

        exporter.setStoredEnergy(energy)

        helper.startSequence()
            .thenExecuteAfter(5) {
                val remainder = exporter.cell.graph.runSuspended { !exporter.cell.storedEnergy }

                checkThat(storage.energyStored == expected) {
                    "$energy J became ${storage.energyStored} FE instead of $expected FE"
                }

                checkClose(energy - expected * OPTIONS.energyPerFe, remainder, 1e-6, "Energy left in the exporter")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun rfExporterOnlyGivesEnergyAtItsBack(helper: GameTestHelper) {
        val exporter = helper.placeExporter()
        val storages = listOf(POSITION.south(), POSITION.above()).map { helper.placeReceiver(it) }

        helper.startSequence()
            .thenExecuteAfter(SETTLING_TICKS) {
                checkThat(exporter.cell.storedFe > 0) { "The exporter has nothing to give" }

                checkThat(storages.all { it.energyStored == 0 }) {
                    "The exporter gave ${storages.map { it.energyStored }} FE to the wrong sides"
                }

                checkThat(exporter.status == RfExporterStatus.NoReceiver) {
                    "The status is ${exporter.status}"
                }

                val sides = Direction.values().filter { exporter.storageAt(it) != null }

                checkThat(sides == listOf(Direction.NORTH)) { "The exporter has outputs at $sides" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun otherBlocksCanDrawFromTheRfExporter(helper: GameTestHelper) {
        val exporter = helper.placeExporter(isPowered = false)
        val output = exporter.storageAt(Direction.NORTH) ?: gameTestFail("The exporter has no output")

        exporter.setStoredEnergy(1000.0)

        helper.startSequence()
            .thenExecuteAfter(2) {
                checkThat(output.energyStored == 360) { "The exporter offers ${output.energyStored} FE" }
                checkThat(output.receiveEnergy(100, false) == 0) { "The exporter takes FE" }
                checkThat(output.extractEnergy(100, true) == 100 && output.energyStored == 360) {
                    "A simulated draw changed the energy to ${output.energyStored} FE"
                }

                checkThat(output.extractEnergy(300, false) == 300 && output.extractEnergy(300, false) == 60) {
                    "The exporter gave the wrong amount, ${output.energyStored} FE are left"
                }
            }
            .thenExecuteAfter(2) {
                val remainder = exporter.cell.graph.runSuspended { !exporter.cell.storedEnergy }

                checkThat(output.energyStored == 0) { "The exporter offers ${output.energyStored} FE again" }
                checkClose(0.0, remainder, 1e-6, "Energy left in the exporter")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun signalLimitsTheRfExporter(helper: GameTestHelper) {
        val exporter = helper.placeExporter()
        val reference = helper.placePart(8, 9, Eln2Signal.SIGNAL_REFERENCE_PART)

        helper.placeReceiver()

        checkThat(exporter.cell.connections.contains(reference.cell())) {
            "The exporter is not connected to the signal"
        }

        helper.startSequence()
            .thenExecuteAfter(SETTLING_TICKS) {
                checkThat(exporter.status == RfExporterStatus.SwitchedOff && exporter.exportedFe == 0) {
                    "The status is ${exporter.status} with ${exporter.exportedFe} FE per tick"
                }

                exporter.cell.graph.runSuspended { reference.cellAs<SignalReferenceCell>().value = 50.0 }
            }
            .thenExecuteAfter(SETTLING_TICKS) {
                checkClose(0.5 * RATED_POWER, !exporter.cell.inputPower, 0.03 * RATED_POWER, "Input power at half signal")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun rfExporterKeepsItsEnergyWhenSaved(helper: GameTestHelper) {
        val exporter = helper.placeExporter(isPowered = false)

        exporter.setStoredEnergy(1234.5)

        val graph = exporter.cell.graph
        val tag = graph.runSuspended { graph.toNbt() }
        val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
        val cell = restored.getCellByLocator(exporter.cell.locator) as RfExporterCell

        checkClose(1234.5, !cell.storedEnergy, 1e-6, "Energy after loading")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun primitiveRfExporterIsRatedForTwoKilowatts(helper: GameTestHelper) {
        val options = Eln2PowerDevices.PRIMITIVE_RF_EXPORTER_OPTIONS

        checkThat(options.ratedOutput == 30 && options.capacity == 1200) {
            "The primitive exporter gives ${options.ratedOutput} FE per tick and stores ${options.capacity} FE"
        }

        helper.succeed()
    }

    private fun GameTestHelper.placePrimitiveExporter(voltage: Double): RfExporterBlockEntity {
        val exporter = placeCellBlock(
            POSITION, Eln2PowerDevices.PRIMITIVE_RF_EXPORTER_BLOCK.block.get()
        ) as RfExporterBlockEntity

        val source = placePart(6, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        placePart(7, 8, ELECTRICAL_WIRE_ITEM)
        placePart(9, 8, ELECTRICAL_WIRE_ITEM)
        placePart(10, 8, GROUND_ITEM)
        source.setSourcePotential(voltage)

        return exporter
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun primitiveRfExporterWorksAt48V(helper: GameTestHelper) {
        val options = Eln2PowerDevices.PRIMITIVE_RF_EXPORTER_OPTIONS
        val exporter = helper.placePrimitiveExporter(48.0)
        val storage = helper.placeReceiver()
        var energyBefore = 0

        helper.startSequence()
            .thenExecuteAfter(SETTLING_TICKS) {
                energyBefore = storage.energyStored
            }
            .thenExecuteAfter(MEASURED_TICKS) {
                val exported = storage.energyStored - energyBefore
                val expected = options.ratedOutput * MEASURED_TICKS

                checkClose(expected.toDouble(), exported.toDouble(), 0.03 * expected, "FE at 48 V")
                checkThat(exporter.status == RfExporterStatus.Exporting) {
                    "The status at 48 V is ${exporter.status}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun primitiveRfExporterWorksAt240VAndIgnoresSignals(helper: GameTestHelper) {
        val options = Eln2PowerDevices.PRIMITIVE_RF_EXPORTER_OPTIONS
        val exporter = helper.placePrimitiveExporter(240.0)
        val reference = helper.placePart(8, 9, Eln2Signal.SIGNAL_REFERENCE_PART)
        val storage = helper.placeReceiver()
        var energyBefore = 0

        checkThat(!exporter.cell.connections.contains(reference.cell())) {
            "The primitive exporter must not connect to signals"
        }

        helper.startSequence()
            .thenExecuteAfter(SETTLING_TICKS) {
                energyBefore = storage.energyStored
            }
            .thenExecuteAfter(MEASURED_TICKS) {
                val exported = storage.energyStored - energyBefore
                val expected = options.ratedOutput * MEASURED_TICKS

                checkClose(expected.toDouble(), exported.toDouble(), 0.03 * expected, "FE at 240 V with signal nearby")
                checkClose(
                    !options.charge.load.ratedPower,
                    !exporter.cell.inputPower,
                    0.02 * !options.charge.load.ratedPower,
                    "Input power at 240 V"
                )
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun primitiveRfExporterStillExportsAt24V(helper: GameTestHelper) {
        val exporter = helper.placePrimitiveExporter(24.0)
        val storage = helper.placeReceiver()

        helper.startSequence()
            .thenExecuteAfter(SETTLING_TICKS) {
                checkThat(storage.energyStored > 0) {
                    "The primitive exporter did not export FE at 24 V"
                }

                checkThat(exporter.status == RfExporterStatus.Exporting) {
                    "The status at 24 V is ${exporter.status}"
                }
            }
            .thenSucceed()
    }
}
