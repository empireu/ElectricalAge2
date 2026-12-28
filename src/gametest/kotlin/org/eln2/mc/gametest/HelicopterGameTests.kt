package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.Vec3
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.*
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.content.vehicles.FlightConditions
import org.eln2.mc.common.content.vehicles.FlightState
import org.eln2.mc.common.content.vehicles.HelicopterEntity
import org.eln2.mc.common.content.vehicles.VehicleControls
import org.eln2.mc.common.content.vehicles.VehiclePartOptions
import java.util.UUID
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object HelicopterGameTests {
    private const val TICK = 0.05
    private const val ARENA_SIZE = 16
    private val OPTIONS get() = Eln2Vehicles.HELICOPTER_OPTIONS
    private val IN_THE_AIR get() = FlightConditions(1.0, OPTIONS.mass, isOnGround = false)

    private fun fly(
        seconds: Double,
        controls: VehicleControls?,
        conditions: FlightConditions = IN_THE_AIR,
        start: FlightState = FlightState()
    ): FlightState {
        var state = start

        repeat((seconds / TICK).toInt()) {
            state = OPTIONS.next(state, controls, conditions, TICK)
        }

        return state
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun helicopterFollowsItsControls(helper: GameTestHelper) {
        val hovering = fly(10.0, VehicleControls(0.0, 0.0))

        checkClose(0.0, hovering.verticalSpeed, 1e-6, "Vertical speed while hovering")
        checkClose(8.0, fly(4.0, VehicleControls(0.0, 0.0, 1.0)).verticalSpeed, 0.1, "Climbing speed")
        checkClose(-5.0, fly(4.0, VehicleControls(0.0, 0.0, -1.0)).verticalSpeed, 0.1, "Sinking speed")

        val fast = fly(60.0, VehicleControls(1.0, 0.0))

        checkThat(fast.forwardSpeed in 35.0..50.0 && fast.pitch < 0.0 && abs(fast.verticalSpeed) < 0.5) {
            "At full throttle the helicopter flies like this: $fast"
        }

        val stopping = fly(20.0, VehicleControls(0.0, 0.0), start = fast)

        checkThat(abs(stopping.forwardSpeed) < 3.0) {
            "After 20 seconds without throttle it still flies at ${stopping.forwardSpeed} m/s"
        }

        val turning = fly(3.0, VehicleControls(1.0, 1.0), start = fast)

        checkThat(turning.yawRate > 1.0 && turning.roll < -0.1) {
            "A turn to the left does not lean to the left: $turning"
        }

        val parked = fly(5.0, VehicleControls(1.0, 1.0), IN_THE_AIR.copy(isOnGround = true))

        checkThat(parked.verticalSpeed < 0.0 && parked.forwardSpeed == 0.0 && parked.yawRate == 0.0) {
            "On the ground, the throttle moves the helicopter: $parked"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun rotorAndWeightLimitTheFlight(helper: GameTestHelper) {
        val climb = VehicleControls(0.0, 0.0, 1.0)
        val heavy = Quantity(1.6 * !OPTIONS.mass, KILOGRAM)

        checkThat(fly(3.0, climb, FlightConditions(1.0, heavy, isOnGround = false)).verticalSpeed < -1.0) {
            "The helicopter climbs with too much weight"
        }

        checkThat(fly(3.0, climb, FlightConditions(0.5, OPTIONS.mass, isOnGround = false)).verticalSpeed < -1.0) {
            "The helicopter climbs with a slow rotor"
        }

        val windmill = fly(20.0, climb, FlightConditions(0.5, OPTIONS.mass, isOnGround = false))
        val broken = fly(20.0, climb, FlightConditions(1.0, OPTIONS.mass, isOnGround = false, hasRotor = false))

        checkThat(windmill.verticalSpeed in -12.0..-6.0 && broken.verticalSpeed < -30.0) {
            "It falls at ${windmill.verticalSpeed} m/s with a turning rotor and at ${broken.verticalSpeed} m/s without"
        }

        val spinning = fly(5.0, VehicleControls(0.0, 0.0), IN_THE_AIR.copy(hasTailRotor = false))

        checkThat(spinning.yawRate > 3.0) { "Without a tail rotor it turns at ${spinning.yawRate} rad/s" }

        var rotorSpeed = 1.0

        repeat(1200) {
            rotorSpeed = OPTIONS.nextRotorSpeed(rotorSpeed, false, -9.0, TICK)
        }

        checkClose(0.5, rotorSpeed, 1e-6, "Rotor speed in a long fall without engine")

        repeat(119) {
            rotorSpeed = OPTIONS.nextRotorSpeed(rotorSpeed, true, 0.0, TICK)
        }

        checkClose(1.0, rotorSpeed, 1e-6, "Rotor speed after the engine starts again")

        val hoverPower = !OPTIONS.requiredPower(FlightState(), IN_THE_AIR)
        val climbPower = !OPTIONS.requiredPower(FlightState(verticalSpeed = 8.0), IN_THE_AIR)

        checkClose(!OPTIONS.hoverPower, hoverPower, 1.0, "Power for hovering")
        checkThat(climbPower > 1.3 * hoverPower) { "Climbing takes only $climbPower W" }

        helper.succeed()
    }

    private fun GameTestHelper.placeHelicopter(height: Int): HelicopterEntity {
        for (x in 0 until ARENA_SIZE) {
            for (z in 0 until ARENA_SIZE) {
                setBlock(arenaPosition(x, z).below(), Blocks.STONE)
            }
        }

        val helicopter = checkNotNull(Eln2Vehicles.HELICOPTER_ENTITY.get().create(level))
        val position = absoluteVec(Vec3.atBottomCenterOf(arenaPosition(8, 8).above(height)))

        helicopter.moveTo(position.x, position.y, position.z, 0.0f, 0.0f)
        helicopter.tank.fill(FluidStack(Eln2ForgeFluids.KEROSENE.get(), 4000), IFluidHandler.FluidAction.EXECUTE)
        level.addFreshEntity(helicopter)

        return helicopter
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun helicopterWithoutPilotLandsSoftly(helper: GameTestHelper) {
        val helicopter = helper.placeHelicopter(8)

        helicopter.setIgnition(true)

        val fuel = helicopter.tank.fluidAmount

        helper.startSequence()
            .thenExecuteAfter(200) {
                checkThat(helicopter.isEngineRunning && helicopter.rotorSpeed == 1.0) {
                    "The rotor is at ${helicopter.rotorSpeed}"
                }

                checkThat(helicopter.onGround() && !helicopter.partHealth.isDamaged) {
                    "It is on the ground: ${helicopter.onGround()}, condition ${helicopter.partHealth.condition}"
                }

                checkThat(helicopter.tank.fluidAmount < fuel) { "The flight costs no fuel" }
                helicopter.discard()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun helicopterBurnsLiquidTurbineFuels(helper: GameTestHelper) {
        val tank = helper.placeHelicopter(0).tank

        fun accepts(fluid: Fluid) = tank.isFluidValid(FluidStack(fluid, 1))

        listOf(Eln2ForgeFluids.KEROSENE, Eln2ForgeFluids.DIESEL, Eln2ForgeFluids.NAPHTHA).forEach {
            checkThat(accepts(it.get())) { "The helicopter refuses ${it.id}" }
        }

        listOf(Eln2ForgeFluids.KEROSENE_GAS, Eln2ForgeFluids.HEAVY_OIL).forEach {
            checkThat(!accepts(it.get())) { "The helicopter accepts ${it.id}" }
        }

        checkThat(!accepts(Fluids.WATER)) { "The helicopter accepts water" }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun helicopterSavedInTheAirKeepsFlying(helper: GameTestHelper) {
        val helicopter = helper.placeHelicopter(8)

        helicopter.setIgnition(true)

        val restored = checkNotNull(Eln2Vehicles.HELICOPTER_ENTITY.get().create(helper.level))

        restored.load(helicopter.saveWithoutId(CompoundTag()))
        restored.setUUID(UUID.randomUUID())
        helicopter.discard()
        helper.level.addFreshEntity(restored)

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkThat(restored.isEngineRunning && restored.rotorSpeed == 1.0 && !restored.onGround()) {
                    "After loading, the rotor is at ${restored.rotorSpeed}"
                }

                checkThat(restored.flight.verticalSpeed in -5.1..0.0) {
                    "After loading, it moves at ${restored.flight.verticalSpeed} m/s"
                }

                restored.discard()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun hardImpactsAndObstaclesDamageAHelicopter(helper: GameTestHelper) {
        val helicopter = helper.placeHelicopter(0)

        helicopter.crash(5.0)
        checkThat(!helicopter.partHealth.isDamaged) { "A soft landing damages the helicopter" }
        helicopter.crash(Double.NaN)
        helicopter.crash(12.0)

        val afterCrash = helicopter.partHealth.fraction(VehiclePartOptions.BODY)

        checkThat(afterCrash < 0.95 && !helicopter.isBroken) { "A crash at 12 m/s leaves $afterCrash of the body" }
        helicopter.setIgnition(true)

        for (z in 0 until ARENA_SIZE) {
            helper.setBlock(arenaPosition(11, z).above(2), Blocks.STONE)
        }

        helper.startSequence()
            .thenExecuteAfter(90) {
                checkThat(helicopter.partHealth.isDestroyed(VehiclePartOptions.ROTOR) && !helicopter.isIgnitionOn) {
                    "The rotor is at ${helicopter.partHealth.fraction(VehiclePartOptions.ROTOR)} next to a wall"
                }

                helicopter.discard()
            }
            .thenSucceed()
    }
}
