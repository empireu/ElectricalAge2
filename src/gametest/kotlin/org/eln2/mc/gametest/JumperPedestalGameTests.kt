package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.entity.Entity
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.Vec3
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.mathematics.approxEq
import org.eln2.mc.MODID
import org.eln2.mc.common.content.ResistanceHeaterBlockEntity
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.content.vehicles.CarEntity
import org.eln2.mc.common.content.vehicles.JumperPedestalBlockEntity
import org.eln2.mc.common.content.vehicles.VehicleEntity
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import kotlin.math.sqrt

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object JumperPedestalGameTests {
    private const val NORTH_YAW = 180.0f
    private const val RATED_POWER = 10000.0
    private const val POTENTIAL = 240.0

    private val PEDESTAL = arenaPosition(8, 8)
    private val PARKING_SPACE = arenaPosition(8, 4)
    private val DIESEL get() = Eln2ForgeFluids.DIESEL.get()
    private val OPTIONS get() = Eln2Vehicles.BUGGY_OPTIONS.vehicle

    private class Rig(val helper: GameTestHelper, resistance: Double, fuel: Int = 200) {
        val pedestal = helper.placeCellBlock(
            PEDESTAL, Eln2Vehicles.JUMPER_PEDESTAL_BLOCK.block.get()
        ) as JumperPedestalBlockEntity

        val buggy: CarEntity

        val player = helper.makeMockSurvivalPlayer()

        init {
            for (x in 0 until 16) {
                for (z in 0 until 16) {
                    helper.setBlock(arenaPosition(x, z).below(), Blocks.STONE)
                }
            }

            val load = helper.placeCellBlock(
                arenaPosition(6, 8), Eln2HeatGenerators.RHEOSTAT_BLOCK.block.get()
            ) as ResistanceHeaterBlockEntity

            listOf(5, 7, 9).forEach { helper.placePart(it, 8, ELECTRICAL_WIRE_ITEM) }
            listOf(4, 10).forEach { helper.placePart(it, 8, GROUND_ITEM) }
            load.cell.graph.runSuspended { load.cell.changeResistance(Quantity(resistance, OHM)) }

            buggy = checkNotNull(Eln2Vehicles.BUGGY_ENTITY.get().create(helper.level))
            buggy.park(PARKING_SPACE)
            buggy.tank.fill(FluidStack(DIESEL, fuel), IFluidHandler.FluidAction.EXECUTE)
            buggy.setIgnition(true)
            helper.level.addFreshEntity(buggy)
        }

        val power get() = !pedestal.cell.generatedPower

        val isPowerless get() = power.approxEq(0.0, 0.01)

        val potential
            get() = pedestal.cell.graph.runSuspended { pedestal.cell.electrical.generator.potential }

        val isAttached get() = helper.getBlockState(PEDESTAL).getValue(BlockStateProperties.ATTACHED)

        fun CarEntity.park(position: BlockPos) {
            val target = helper.absoluteVec(Vec3.atBottomCenterOf(position))

            moveTo(target.x, target.y, target.z, NORTH_YAW, 0.0f)
        }

        fun click() = pedestal.toggleClamps(player)
    }

    private fun fuelEnergy(vehicle: VehicleEntity) =
        !vehicle.fuelEnergy + vehicle.tank.fluidAmount * !FluidFuelManager.getFuel(DIESEL)!!.heatingValue

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun parkedCarSpeedsUpForItsLoad(helper: GameTestHelper) {
        val resistance = 8.0
        val rig = Rig(helper, resistance)
        var fuelBefore = 0.0

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkThat(rig.isPowerless && !rig.isAttached) {
                    "The pedestal delivers ${rig.power} W without a car"
                }

                rig.click()
            }
            .thenExecuteAfter(4) {
                checkThat(rig.isAttached && rig.potential in 60.0..180.0) {
                    "The voltage does not sag while the engine speeds up, it is ${rig.potential} V"
                }
            }
            .thenExecuteAfter(40) {
                fuelBefore = fuelEnergy(rig.buggy)
            }
            .thenExecuteAfter(40) {
                val used = fuelBefore - fuelEnergy(rig.buggy)
                val generator = OPTIONS.generator!!
                val heat = rig.power / generator.efficiency / OPTIONS.efficiency + !OPTIONS.idlePower

                checkClose(0.975 * POTENTIAL, rig.potential, 0.025 * POTENTIAL, "Voltage")
                checkClose(rig.potential * rig.potential / resistance, rig.power, 0.01 * RATED_POWER, "Power")
                checkClose(heat * 40 * SECONDS_PER_TICK, used, 0.02 * used, "Used fuel")

                checkThat(rig.buggy.generatorLoad > 0.7 && rig.buggy.engineLoad >= rig.buggy.generatorLoad) {
                    "The engine load is only ${rig.buggy.generatorLoad}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun overloadedCarStaysAtItsRatedPower(helper: GameTestHelper) {
        val resistance = 2.0
        val rig = Rig(helper, resistance)

        helper.startSequence()
            .thenExecuteAfter(5) { rig.click() }
            .thenExecuteAfter(40) {
                checkClose(RATED_POWER, rig.power, 0.02 * RATED_POWER, "Power of the overloaded car")
                checkClose(sqrt(RATED_POWER * resistance), rig.potential, 5.0, "Voltage of the overloaded car")
                rig.buggy.setIgnition(false)
            }
            .thenExecuteAfter(5) {
                checkThat(rig.isPowerless && rig.isAttached && rig.buggy.generatorLoad == 0.0) {
                    "The pedestal delivers ${rig.power} W while the engine is off"
                }

                rig.buggy.setIgnition(true)
            }
            .thenExecuteAfter(40) {
                checkClose(RATED_POWER, rig.power, 0.02 * RATED_POWER, "Power after the engine starts again")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun clampsComeOffWhenTheCarOrThePedestalIsGone(helper: GameTestHelper) {
        val rig = Rig(helper, 20.0)

        fun checkReleased(reason: String) = checkThat(
            rig.buggy.jumperPedestal == null && !rig.isAttached && rig.isPowerless
        ) {
            "The clamps do not come off after $reason"
        }

        helper.startSequence()
            .thenExecuteAfter(5) { rig.click() }
            .thenExecuteAfter(5) {
                checkThat(rig.power > 0.0) {
                    "The car gives no power"
                }

                rig.click()
            }
            .thenExecuteAfter(3) {
                checkReleased("the second click")
                rig.click()
            }
            .thenExecuteAfter(5) {
                with(rig) { buggy.park(arenaPosition(8, 1)) }
            }
            .thenExecuteAfter(3) {
                checkReleased("the car drove away")
                rig.click()

                checkThat(rig.buggy.jumperPedestal == null) {
                    "The clamps reach a car that is too far away"
                }

                with(rig) { buggy.park(PARKING_SPACE) }
                rig.click()
            }
            .thenExecuteAfter(5) {
                checkThat(rig.isAttached) {
                    "The clamps do not hold"
                }

                helper.level.destroyBlock(helper.absolutePos(PEDESTAL), false)
            }
            .thenExecuteAfter(3) {
                checkThat(rig.buggy.jumperPedestal == null) {
                    "The clamps stay on without a pedestal"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun connectedCarDeliversPowerAgainAfterItWasUnloaded(helper: GameTestHelper) {
        val rig = Rig(helper, 20.0)
        val saved = CompoundTag()

        helper.startSequence()
            .thenExecuteAfter(5) { rig.click() }
            .thenExecuteAfter(30) {
                checkThat(rig.power > 2500.0) {
                    "The car gives only ${rig.power} W"
                }

                rig.buggy.saveWithoutId(saved)
                rig.buggy.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK)
            }
            .thenExecuteAfter(4) {
                checkThat(rig.isPowerless && !rig.isAttached) {
                    "The pedestal delivers ${rig.power} W from a car that is not loaded"
                }

                val restored = checkNotNull(Eln2Vehicles.BUGGY_ENTITY.get().create(helper.level))

                restored.load(saved)
                helper.level.addFreshEntity(restored)
            }
            .thenExecuteAfter(30) {
                checkThat(rig.power > 2500.0 && rig.isAttached) {
                    "The restored car gives only ${rig.power} W"
                }
            }
            .thenSucceed()
    }
}
