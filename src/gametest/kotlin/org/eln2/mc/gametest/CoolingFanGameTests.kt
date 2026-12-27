package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.level.GameType
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.*
import org.eln2.mc.MODID
import org.eln2.mc.common.content.AirStream
import org.eln2.mc.common.content.CoolingFanBlockEntity
import org.eln2.mc.common.content.DieselEngineBlockEntity
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.KineticCoolingFanBlockEntity
import org.eln2.mc.common.content.ThermalWireCell
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection
import org.eln2.mc.mixin.AccessorServerGamePacketListener
import kotlin.math.exp
import kotlin.math.ln

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object CoolingFanGameTests {
    private val POSITION = arenaPosition(8, 10)
    private val OPTIONS get() = Eln2PowerDevices.COOLING_FAN_OPTIONS

    private fun GameTestHelper.placeFan(isPowered: Boolean = true): CoolingFanBlockEntity {
        val fan = placeCellBlock(
            POSITION, Eln2PowerDevices.COOLING_FAN_BLOCK.block.get()
        ) as CoolingFanBlockEntity

        if (isPowered) {
            val source = placePart(6, 10, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

            placePart(7, 10, ELECTRICAL_WIRE_ITEM)
            placePart(9, 10, ELECTRICAL_WIRE_ITEM)
            placePart(10, 10, GROUND_ITEM)
            source.setSourcePotential(240.0)
        }

        return fan
    }

    private fun GameTestHelper.placeRadiator(x: Int, z: Int) = placePart(x, z, Eln2Wires.THERMAL_RADIATOR_PART)

    private fun Part.body() = cellAs<ThermalWireCell>().thermalWire.thermalBody

    private fun Part.excessTemperature() = graph().runSuspended {
        !body().temperature - !cell().environmentData.ambientTemperature
    }

    private fun Part.heat(excessTemperature: Double) = graph().runSuspended {
        body().temperature = Quantity(!cell().environmentData.ambientTemperature + excessTemperature, KELVIN)
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun fanMultipliesTheHeatLossOfRadiators(helper: GameTestHelper) {
        val fan = helper.placeFan()
        val near = helper.placeRadiator(8, 9)
        val far = helper.placeRadiator(8, 7)
        val reference = helper.placeRadiator(3, 3)
        val radiators = listOf(near, far, reference)

        helper.startSequence()
            .thenExecuteAfter(120) {
                checkClose(1.0, fan.cell.airflow, 0.05, "Airflow at full power")
                radiators.forEach { it.heat(300.0) }
            }
            .thenExecuteAfter(200) {
                val (nearLoss, farLoss, naturalLoss) = radiators.map { -ln(it.excessTemperature() / 300.0) }

                checkThat(naturalLoss > 1e-3) { "The radiator does not cool down on its own" }

                checkClose(
                    1.0 + OPTIONS.stream.coolingAt(1),
                    nearLoss / naturalLoss,
                    0.4,
                    "Heat loss right in front of the fan"
                )
                checkClose(1.0 + OPTIONS.stream.coolingAt(3), farLoss / naturalLoss, 0.3, "Heat loss three blocks away")

                checkThat(!fan.coolingPower > 1000.0) { "The fan removes ${fan.coolingPower.classify()}" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun fanCoolsMultiblocksButNothingBehindAWall(helper: GameTestHelper) {
        val fan = helper.placeFan()
        val hidden = helper.placeRadiator(8, 6)

        helper.placeBigBlockFacingNorth(POSITION.north(), Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get())

        val engine = helper.getBlockEntity(POSITION.north()) as? DieselEngineBlockEntity
            ?: gameTestFail("Could not place a diesel engine")

        val body = engine.cell.thermal.thermalBody
        val ambientTemperature = !engine.cell.environmentData.ambientTemperature

        helper.startSequence()
            .thenExecuteAfter(60) {
                engine.cell.graph.runSuspended {
                    body.temperature = Quantity(ambientTemperature + 80.0, KELVIN)
                }

                hidden.heat(80.0)
            }
            .thenExecuteAfter(5) {
                val expectedPower = 20.0 * 80.0 * OPTIONS.stream.coolingAt(1)

                checkClose(expectedPower, !fan.coolingPower, 0.08 * expectedPower, "Heat removed from the engine")
                checkThat(hidden.excessTemperature() > 79.0) { "The fan blows through the engine" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun fanPushesItemsAndLiftsThemWhenTilted(helper: GameTestHelper) {
        BlockPos.betweenClosed(POSITION.offset(0, -1, -9), POSITION.offset(0, -1, 0)).forEach {
            helper.setBlock(it.immutable(), Blocks.STONE)
        }

        val fan = helper.placeFan()
        val origin = helper.absolutePos(POSITION)

        fun drop(height: Double, distance: Double) = ItemEntity(
            helper.level,
            origin.x + 0.5, origin.y + height, origin.z + 0.5 - distance,
            ItemStack(Items.STICK),
            0.0, 0.0, 0.0
        ).also { helper.level.addFreshEntity(it) }

        var item: ItemEntity? = null

        helper.startSequence()
            .thenExecuteAfter(60) { item = drop(0.1, 1.0) }
            .thenExecuteAfter(40) {
                val distance = origin.z + 0.5 - item!!.z

                checkThat(distance > 4.0) { "The item was only pushed $distance blocks away" }

                item!!.discard()
                fan.tilt()

                checkThat(fan.direction == Direction.UP) { "The fan blows towards ${fan.direction}" }

                item = drop(1.1, 0.0)
            }
            .thenExecuteAfter(60) {
                val height = item!!.y - origin.y

                checkThat(height > 2.0) { "The item only hovers at $height" }

                val restored = fan.saveWithoutMetadata()

                fan.tilt()
                fan.load(restored)

                checkThat(fan.isUpright) { "The tilt was not saved" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun hoveringPlayersAreNotKickedForFlying(helper: GameTestHelper) {
        val fan = helper.placeFan()
        val hovering = helper.placeServerPlayer(POSITION.above(3))
        val flying = helper.placeServerPlayer(POSITION.offset(-4, 3, -4))
        val players = listOf(hovering, flying)

        fun ServerPlayer.floatingTicks() =
            (connection as AccessorServerGamePacketListener).`eln2$getAboveGroundTickCount`()

        fun float(ticks: Int) = players.forEach {
            (it.connection as AccessorServerGamePacketListener).`eln2$setAboveGroundTickCount`(ticks)
        }

        helper.startSequence()
            .thenExecuteAfter(60) { float(70) }
            .thenExecuteAfter(5) {
                val horizontalTicks = hovering.floatingTicks()

                fan.tilt()

                checkThat(horizontalTicks == 70) { "A fan that does not lift the player changed the count" }
            }
            .thenExecuteAfter(5) {
                val ticks = players.map { it.floatingTicks() }

                players.forEach { it.leave() }
                checkThat(ticks == listOf(0, 70)) { "The players are floating for $ticks ticks" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun playersFallSoftlyIntoTheStreamUnlessTheySneak(helper: GameTestHelper) {
        val fan = helper.placeFan()
        val hovering = helper.placeServerPlayer(POSITION.above(3))
        val sneaking = helper.placeServerPlayer(POSITION.above(3))
        val players = listOf(hovering, sneaking)

        fan.tilt()

        players.forEach { it.setGameMode(GameType.SURVIVAL) }
        sneaking.isShiftKeyDown = true

        helper.startSequence()
            .thenExecuteAfter(60) {
                players.forEach { it.fallDistance = 20.0f }
            }
            .thenExecuteAfter(5) {
                val distances = players.map { it.fallDistance }

                players.forEach { it.leave() }

                checkThat(distances == listOf(0.0f, 20.0f)) {
                    "The hovering and the sneaking player still have a fall of $distances blocks"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun fanDoesNothingWithoutPower(helper: GameTestHelper) {
        val fan = helper.placeFan(isPowered = false)
        val radiator = helper.placeRadiator(8, 9)
        val reference = helper.placeRadiator(3, 3)

        radiator.heat(300.0)
        reference.heat(300.0)

        helper.startSequence()
            .thenExecuteAfter(100) {
                checkClose(reference.excessTemperature(), radiator.excessTemperature(), 0.1, "Temperature")
                checkThat(!fan.coolingPower == 0.0) { "The fan removes ${fan.coolingPower.classify()}" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun kineticFanFollowsTheSpeedOfItsShaft(helper: GameTestHelper) {
        val options = Eln2PowerDevices.KINETIC_COOLING_FAN_OPTIONS
        val ratedSpeed = !options.ratedAngularVelocity

        val fan = helper.placeCellBlock(
            POSITION, Eln2PowerDevices.KINETIC_COOLING_FAN_BLOCK.block.get()
        ) as KineticCoolingFanBlockEntity

        val flywheel = helper.placePart(POSITION.west(), Eln2Kinetic.IRON_FLYWHEEL_PART, facing = FacingDirection.EAST)
        val nextFlywheel = helper.placePart(
            POSITION.east(), Eln2Kinetic.IRON_FLYWHEEL_PART, facing = FacingDirection.EAST
        )
        val radiator = helper.placeRadiator(8, 9)

        checkThat(listOf(flywheel, nextFlywheel).all { fan.cell.connections.contains(it.cell()) }) {
            "The shaft does not go through the fan"
        }

        fun spin(speed: Double) = fan.cell.graph.runSuspended {
            flywheel.cellAs<FlywheelCell>().kinetic.node.angularVelocity = speed
            fan.cell.kinetic.node.angularVelocity = speed
            nextFlywheel.cellAs<FlywheelCell>().kinetic.node.angularVelocity = speed
        }

        fun checkFan(airflow: Double) {
            checkClose(airflow, fan.cell.airflow, 0.03, "Airflow")
            checkClose(!options.ratedPower * airflow * airflow * airflow, !fan.cell.inputPower, 80.0, "Shaft power")
        }

        var coolingPower = 0.0

        fun run(speed: Double) {
            spin(speed)
            radiator.heat(300.0)
        }

        helper.startSequence()
            .thenExecuteFor(20) { run(ratedSpeed) }
            .thenExecute {
                checkFan(1.0)
                coolingPower = !fan.coolingPower
                checkThat(coolingPower > 100.0) { "The fan only removes $coolingPower W" }
            }
            .thenExecuteFor(20) { run(-0.5 * ratedSpeed) }
            .thenExecute {
                checkFan(0.5)
                checkClose(0.5 * coolingPower, !fan.coolingPower, 0.05 * coolingPower, "Cooling power at half speed")
            }
            .thenExecuteFor(20) { run(0.0) }
            .thenExecute { checkThat(!fan.coolingPower == 0.0) { "The standing fan cools" } }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun coolingNeverGoesBelowTheAmbientTemperature(helper: GameTestHelper) {
        val radiator = helper.placeRadiator(8, 8)

        radiator.heat(100.0)

        radiator.graph().runSuspended {
            repeat(200) {
                AirStream.cool(radiator.cell(), 1e9, SECONDS_PER_TICK)
            }
        }

        checkClose(0.0, radiator.excessTemperature(), 100.0 * exp(-20.0) + 0.5, "Excess temperature")
        helper.succeed()
    }
}
