package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.RedStoneWireBlock
import net.minecraft.world.level.block.RedstoneLampBlock
import net.minecraft.world.level.block.state.properties.RedstoneSide
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateBlockEntity
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.DieselEngineBlockEntity
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.FurnaceBlockEntity
import org.eln2.mc.common.content.InstrumentRange
import org.eln2.mc.common.content.MAX_REDSTONE_LEVEL
import org.eln2.mc.common.content.PyrometerCell
import org.eln2.mc.common.content.Pyrometry
import org.eln2.mc.common.content.RangedInstrumentCell
import org.eln2.mc.common.content.RedstoneEmitterCell
import org.eln2.mc.common.content.RedstoneReceiverCell
import org.eln2.mc.common.content.SignalOutputCell
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.TachometerCell
import org.eln2.mc.common.content.ThermalWireCell
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.content.processing.ArcFurnaceBlockEntity
import org.eln2.mc.common.content.processing.CrucibleFurnaceBlockEntity
import org.eln2.mc.common.content.processing.DiamondPressBlockEntity
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.PI
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object InstrumentGameTests {
    private fun <T> Part.read(action: () -> T) = graph().runSuspended { action() }

    private fun Part.signal() = read { cellAs<SignalOutputCell>().electrical.signalSource.signal }

    private fun Part.setRange(low: Double, high: Double) = read {
        cellAs<RangedInstrumentCell>().range = InstrumentRange(low, high)
    }

    private fun Part.setReference(value: Double) = read {
        cellAs<SignalReferenceCell>().value = value
    }

    private fun Part.setSpeed(speed: Double) = read {
        cellAs<FlywheelCell>().kinetic.node.angularVelocity = speed
    }

    private fun Part.emittedLevel() = read { cellAs<RedstoneEmitterCell>().redstoneLevel }

    private fun GameTestHelper.placeHotWire(x: Int, z: Int, celsius: Double): Part {
        val wire = placePart(x, z, Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part)

        wire.read {
            wire.cellAs<ThermalWireCell>().thermalWire.thermalBody.temperature = Quantity(celsius, CELSIUS)
        }

        return wire
    }

    private fun GameTestHelper.placeDust(x: Int, z: Int) {
        setBlock(arenaPosition(x, z).below(), Blocks.STONE)
        setBlock(arenaPosition(x, z), Blocks.REDSTONE_WIRE)
    }

    private fun GameTestHelper.dustPower(x: Int, z: Int): Int {
        val state = getBlockState(arenaPosition(x, z))

        checkThat(state.`is`(Blocks.REDSTONE_WIRE)) {
            "There is no redstone dust at $x, $z"
        }

        return state.getValue(RedStoneWireBlock.POWER)
    }

    private fun GameTestHelper.isLampLit(x: Int, z: Int) =
        getBlockState(arenaPosition(x, z)).getValue(RedstoneLampBlock.LIT)

    @GameTest(template = ARENA)
    @JvmStatic
    fun pyrometerMeasuresWhatItPointsAt(helper: GameTestHelper) {
        helper.placeHotWire(8, 5, 500.0)

        val pyrometer = helper.placePart(8, 8, Eln2Signal.PYROMETER_PART)
        val turnedAway = helper.placePart(6, 8, Eln2Signal.PYROMETER_PART, FacingDirection.SOUTH)
        val tooFar = helper.placePart(8, 11, Eln2Signal.PYROMETER_PART)

        helper.placeHotWire(6, 5, 500.0)

        helper.startSequence()
            .thenExecuteAfter(10) {
                checkClose(50.0, pyrometer.signal(), 0.5, "Signal at 500 C")

                checkThat(pyrometer.cellAs<PyrometerCell>().hasTarget) {
                    "The pyrometer does not see the hot wire"
                }

                for (blind in listOf(turnedAway, tooFar)) {
                    val cell = blind.cellAs<PyrometerCell>()

                    checkThat(!cell.hasTarget) {
                        "The pyrometer at ${blind.placement.position} sees a wire behind it or out of reach"
                    }

                    checkClose(
                        !cell.environmentData.ambientTemperature, !cell.temperature, 1e-6,
                        "Temperature without a target"
                    )
                }

                pyrometer.setRange(600.0, 400.0)
            }
            .thenExecuteAfter(5) {
                checkClose(50.0, pyrometer.signal(), 1.0, "Signal with a reversed range")
                pyrometer.setRange(450.0, 450.0)
            }
            .thenExecuteAfter(5) {
                checkClose(100.0, pyrometer.signal(), 1e-9, "Signal above a single switching temperature")
                pyrometer.setRange(550.0, 550.0)
            }
            .thenExecuteAfter(5) {
                checkClose(0.0, pyrometer.signal(), 1e-9, "Signal below a single switching temperature")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pyrometerCannotSeeThroughWalls(helper: GameTestHelper) {
        val pyrometer = helper.placePart(8, 8, Eln2Signal.PYROMETER_PART)

        helper.placeHotWire(8, 5, 500.0)
        helper.setBlock(arenaPosition(8, 6), Blocks.STONE)

        helper.startSequence()
            .thenExecuteAfter(10) {
                checkThat(!pyrometer.cellAs<PyrometerCell>().hasTarget) {
                    "The pyrometer sees through stone"
                }

                helper.setBlock(arenaPosition(8, 6), Blocks.AIR)
            }
            .thenExecuteAfter(5) {
                checkClose(50.0, pyrometer.signal(), 0.5, "Signal after removing the wall")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pyrometerMeasuresLava(helper: GameTestHelper) {
        val pyrometer = helper.placePart(8, 8, Eln2Signal.PYROMETER_PART)

        helper.setBlock(arenaPosition(8, 6).below(), Blocks.STONE)
        helper.setBlock(arenaPosition(8, 6), Blocks.LAVA)

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkClose(1300.0, !pyrometer.cellAs<PyrometerCell>().temperature, 1.0, "Temperature of lava")
                helper.setBlock(arenaPosition(8, 6), Blocks.AIR)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pyrometerMeasuresBigMachinesFromAnyBlock(helper: GameTestHelper) {
        helper.placeBigBlockFacingNorth(arenaPosition(8, 8), Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get())

        val engine = helper.getBlockEntity(arenaPosition(8, 8)) as? DieselEngineBlockEntity
            ?: gameTestFail("Could not place a diesel engine")

        engine.cell.graph.runSuspended {
            engine.cell.thermal.thermalBody.temperature = Quantity(400.0, KELVIN)
        }

        val delegates = BlockPos.betweenClosed(engine.blockPos.offset(-3, 0, -5), engine.blockPos.offset(3, 3, 5))
            .map { it.immutable() }
            .filter { helper.level.getBlockEntity(it) is MultiblockDelegateBlockEntity }

        checkThat(delegates.isNotEmpty()) {
            "The diesel engine has no delegates"
        }

        for (delegate in delegates) {
            val measurement = Pyrometry.measure(helper.level, delegate.above(), Direction.DOWN, 1)

            val target = measurement as? Pyrometry.Measurement.Target
                ?: gameTestFail("Measured $measurement at ${delegate.subtract(engine.blockPos)}")

            checkClose(400.0, !target.temperature, 1.0, "Temperature at ${delegate.subtract(engine.blockPos)}")
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pyrometerMeasuresTheHotPartOfFurnaces(helper: GameTestHelper) {
        val arcFurnacePosition = arenaPosition(4, 12)
        val pressPosition = arenaPosition(12, 12)
        val furnacePosition = arenaPosition(4, 4)
        val crucibleFurnacePosition = arenaPosition(12, 4)
        val temperature = Quantity(900.0, KELVIN)

        helper.placeBigBlockFacingNorth(arcFurnacePosition, Eln2Processing.ARC_FURNACE_BLOCK_ITEM.get())
        helper.placeBigBlockFacingNorth(pressPosition, Eln2Processing.DIAMOND_PRESS_BLOCK_ITEM.get())

        val arcFurnace = helper.getBlockEntity(arcFurnacePosition) as ArcFurnaceBlockEntity
        val press = helper.getBlockEntity(pressPosition) as DiamondPressBlockEntity

        val furnace = helper.placeCellBlock(
            furnacePosition, Eln2Processing.FURNACE_BLOCK.block.get()
        ) as FurnaceBlockEntity

        val crucibleFurnace = helper.placeCellBlock(
            crucibleFurnacePosition, Eln2Processing.CRUCIBLE_FURNACE_BLOCK.block.get()
        ) as CrucibleFurnaceBlockEntity

        val crucibleFurnaceTag = crucibleFurnace.saveWithoutMetadata()

        crucibleFurnaceTag.putDouble("temperature", !temperature)
        crucibleFurnace.load(crucibleFurnaceTag)
        arcFurnace.cell.graph.runSuspended { arcFurnace.cell.hearth.temperature = temperature }
        press.cell.graph.runSuspended { press.cell.capsule.temperature = temperature }
        furnace.cell.graph.runSuspended { furnace.cell.resistorThermalMass.temperature = temperature }

        val measurements = listOf(arcFurnace, press, furnace, crucibleFurnace).associate {
            val name = it.javaClass.simpleName
            val measurement = Pyrometry.measure(helper.level, it.blockPos.above(8), Direction.DOWN, 8)

            name to (measurement as? Pyrometry.Measurement.Target)?.temperature?.let { measured -> !measured }
        }

        val wrong = measurements.filterValues { it == null || abs(it - !temperature) > 5.0 }

        checkThat(wrong.isEmpty()) {
            "The machines have ${!temperature} K, but the pyrometer measures $measurements"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun tachometerMeasuresTheSpeedOfTheShaft(helper: GameTestHelper) {
        val flywheel = helper.placePart(8, 7, Eln2Kinetic.IRON_FLYWHEEL_PART)
        val tachometer = helper.placePart(8, 8, Eln2Signal.TACHOMETER_PART)
        val secondFlywheel = helper.placePart(8, 9, Eln2Kinetic.IRON_FLYWHEEL_PART)
        val speed = 20.0

        checkConnected(flywheel, tachometer)
        checkConnected(tachometer, secondFlywheel)

        flywheel.setSpeed(speed)

        helper.startSequence()
            .thenExecuteAfter(40) {
                val (first, second, measured) = tachometer.read {
                    Triple(
                        flywheel.cellAs<FlywheelCell>().kinetic.node.angularVelocity,
                        secondFlywheel.cellAs<FlywheelCell>().kinetic.node.angularVelocity,
                        tachometer.cellAs<TachometerCell>().measurement
                    )
                }

                checkClose(first, second, 0.1, "Speed on both sides of the tachometer")
                checkClose(first / (2.0 * PI), measured, 0.02, "Measured speed")

                checkThat(first > 0.4 * speed) {
                    "The tachometer slowed the shaft down to $first rad/s"
                }

                checkClose(measured / 50.0 * 100.0, tachometer.signal(), 0.05, "Signal")
                flywheel.setSpeed(-speed)
                secondFlywheel.setSpeed(-speed)
            }
            .thenExecuteAfter(10) {
                checkClose(speed / (2.0 * PI) / 50.0 * 100.0, tachometer.signal(), 0.3, "Signal of a reversed shaft")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun receiverTurnsRedstoneIntoASignal(helper: GameTestHelper) {
        val receiver = helper.placePart(8, 8, Eln2Signal.REDSTONE_RECEIVER_PART)

        helper.setBlock(arenaPosition(8, 7), Blocks.REDSTONE_BLOCK)

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkClose(0.0, receiver.signal(), 1e-9, "Signal with redstone on the wrong side")
                helper.setBlock(arenaPosition(8, 9), Blocks.REDSTONE_BLOCK)
            }
            .thenExecuteAfter(5) {
                checkClose(100.0, receiver.signal(), 1e-9, "Signal next to a redstone block")
                helper.setBlock(arenaPosition(8, 9), Blocks.AIR)
            }
            .thenExecuteAfter(5) {
                checkClose(0.0, receiver.signal(), 1e-9, "Signal after removing the redstone block")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun receiverReadsTheStrengthOfRedstoneDust(helper: GameTestHelper) {
        for (z in 9..12) {
            helper.placeDust(8, z)
        }

        helper.setBlock(arenaPosition(8, 13), Blocks.REDSTONE_BLOCK)

        val receiver = helper.placePart(8, 8, Eln2Signal.REDSTONE_RECEIVER_PART)

        helper.startSequence()
            .thenExecuteAfter(5) {
                val power = helper.dustPower(8, 9)

                checkThat(power == 12) {
                    "The dust next to the receiver has a power of $power"
                }

                checkClose(80.0, receiver.signal(), 1e-9, "Signal at a power of 12")

                val connection = helper.getBlockState(arenaPosition(8, 9)).getValue(RedStoneWireBlock.NORTH)

                checkThat(connection == RedstoneSide.SIDE) {
                    "The dust does not connect to the receiver, it is $connection"
                }

                helper.setBlock(arenaPosition(8, 13), Blocks.AIR)
            }
            .thenExecuteAfter(5) {
                checkClose(0.0, receiver.signal(), 1e-9, "Signal after the dust loses its power")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun emitterPowersRedstoneInFrontOfIt(helper: GameTestHelper) {
        val reference = helper.placePart(8, 9, Eln2Signal.SIGNAL_REFERENCE_PART)
        val emitter = helper.placePart(8, 8, Eln2Signal.REDSTONE_EMITTER_PART)

        checkConnected(reference, emitter)
        helper.placeDust(8, 7)
        helper.placeDust(8, 6)
        helper.placeDust(7, 8)
        reference.setReference(47.0)

        helper.startSequence()
            .thenExecuteAfter(10) {
                checkThat(helper.dustPower(8, 7) == 7 && helper.dustPower(8, 6) == 6) {
                    "The dust has a power of ${helper.dustPower(8, 7)} and ${helper.dustPower(8, 6)} at 47 V"
                }

                checkThat(helper.dustPower(7, 8) == 0) {
                    "The emitter powers the dust beside it"
                }

                reference.setReference(100.0)
            }
            .thenExecuteAfter(10) {
                checkThat(helper.dustPower(8, 7) == MAX_REDSTONE_LEVEL) {
                    "The dust has a power of ${helper.dustPower(8, 7)} at 100 V"
                }

                reference.setReference(-100.0)
            }
            .thenExecuteAfter(10) {
                checkThat(helper.dustPower(8, 7) == 0) {
                    "The dust has a power of ${helper.dustPower(8, 7)} at -100 V"
                }

                reference.setReference(100.0)
            }
            .thenExecuteAfter(10) {
                checkThat(helper.dustPower(8, 7) == MAX_REDSTONE_LEVEL) {
                    "The dust did not turn on again"
                }

                helper.breakPartAt(8, 8)
            }
            .thenExecuteAfter(5) {
                checkThat(helper.dustPower(8, 7) == 0) {
                    "The dust still has a power of ${helper.dustPower(8, 7)} after breaking the emitter"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun brokenEmitterReleasesRedstoneWhenOtherPartsStay(helper: GameTestHelper) {
        val reference = helper.placePart(8, 9, Eln2Signal.SIGNAL_REFERENCE_PART)

        helper.placePart(8, 8, Eln2Signal.REDSTONE_EMITTER_PART)
        helper.placePart(arenaPosition(8, 8), SIGNAL_WIRE_ITEM, Direction.DOWN)
        helper.setBlock(arenaPosition(8, 7), Blocks.REDSTONE_LAMP)
        reference.setReference(100.0)

        helper.startSequence()
            .thenExecuteAfter(10) {
                checkThat(helper.isLampLit(8, 7)) {
                    "The emitter does not light the lamp"
                }

                helper.breakPartAt(8, 8)

                checkThat(helper.partOrNullAt(arenaPosition(8, 8), Direction.DOWN) != null) {
                    "The other part broke too"
                }
            }
            .thenExecuteAfter(10) {
                checkThat(!helper.isLampLit(8, 7)) {
                    "The lamp stays lit without the emitter"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun redstoneSurvivesTheWayThroughASignalWire(helper: GameTestHelper) {
        val receiver = helper.placePart(8, 10, Eln2Signal.REDSTONE_RECEIVER_PART)
        val wire = helper.placePart(8, 9, SIGNAL_WIRE_ITEM)
        val emitter = helper.placePart(8, 8, Eln2Signal.REDSTONE_EMITTER_PART)

        checkConnected(receiver, wire)
        checkConnected(wire, emitter)

        val levels = (0..MAX_REDSTONE_LEVEL) + (MAX_REDSTONE_LEVEL downTo 0)
        val sequence = helper.startSequence()

        for (level in levels) {
            sequence
                .thenExecute {
                    receiver.cellAs<RedstoneReceiverCell>().redstoneLevel = level
                }
                .thenExecuteAfter(3) {
                    val emitted = emitter.emittedLevel()

                    checkThat(emitted == level) {
                        "A power of $level comes out as $emitted"
                    }
                }
        }

        sequence.thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun emitterDoesNotFlickerBetweenLevels(helper: GameTestHelper) {
        val reference = helper.placePart(8, 9, Eln2Signal.SIGNAL_REFERENCE_PART)
        val emitter = helper.placePart(8, 8, Eln2Signal.REDSTONE_EMITTER_PART)

        fun setExactLevel(level: Double) {
            reference.setReference(level / MAX_REDSTONE_LEVEL * 100.0 / signalAtInput(1.0))
        }

        fun checkLevel(expected: Int, label: String) {
            val level = emitter.emittedLevel()

            checkThat(level == expected) {
                "$label: expected $expected, got $level"
            }
        }

        setExactLevel(7.0)

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkLevel(7, "At 7.0")
                setExactLevel(7.55)
            }
            .thenExecuteAfter(5) {
                checkLevel(7, "Rising to 7.55")
                setExactLevel(7.7)
            }
            .thenExecuteAfter(5) {
                checkLevel(8, "Rising to 7.7")
                setExactLevel(7.45)
            }
            .thenExecuteAfter(5) {
                checkLevel(8, "Falling to 7.45")
                setExactLevel(7.3)
            }
            .thenExecuteAfter(5) {
                checkLevel(7, "Falling to 7.3")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun instrumentStateIsRestored(helper: GameTestHelper) {
        val pyrometer = helper.placePart(8, 8, Eln2Signal.PYROMETER_PART)
        val receiver = helper.placePart(4, 8, Eln2Signal.REDSTONE_RECEIVER_PART)
        val reference = helper.placePart(12, 9, Eln2Signal.SIGNAL_REFERENCE_PART)
        val emitter = helper.placePart(12, 8, Eln2Signal.REDSTONE_EMITTER_PART)

        helper.placeHotWire(8, 6, 500.0)
        helper.setBlock(arenaPosition(4, 9), Blocks.REDSTONE_BLOCK)
        pyrometer.setRange(100.0, 900.0)
        reference.setReference(60.0)

        fun restore(part: Part) = CellGraph
            .fromNbt(part.read { part.graph().toNbt() }, CellGraphManager(helper.level), helper.level)
            .getCellByLocator(part.cell().locator)

        helper.startSequence()
            .thenExecuteAfter(10) {
                val restoredPyrometer = restore(pyrometer) as PyrometerCell
                val restoredReceiver = restore(receiver) as RedstoneReceiverCell
                val restoredEmitter = restore(emitter) as RedstoneEmitterCell

                checkThat(restoredPyrometer.range == InstrumentRange(100.0, 900.0)) {
                    "The pyrometer came back with ${restoredPyrometer.range}"
                }

                checkClose(50.0, restoredPyrometer.signal, 0.5, "Restored pyrometer signal")
                checkClose(100.0, restoredReceiver.signal, 1e-9, "Restored receiver signal")

                checkThat(restoredEmitter.redstoneLevel == 9) {
                    "The emitter came back with a level of ${restoredEmitter.redstoneLevel}"
                }
            }
            .thenSucceed()
    }
}
