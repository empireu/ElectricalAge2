package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.classify
import org.ageseries.libage.sim.ThermalMass
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.content.FuelBurnerBlockEntity
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.content.processing.FractionatingColumn
import org.eln2.mc.common.content.processing.FractionationPlan
import org.eln2.mc.common.content.processing.FractionatorBaseBlockEntity
import org.eln2.mc.common.content.processing.FractionatorCondenserBlockEntity
import org.eln2.mc.common.content.processing.FractionatorSightGlass
import org.eln2.mc.common.content.processing.FractionatorTrayBlockEntity
import org.eln2.mc.common.content.processing.SingleFluidTank
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object FractionationGameTests {
    private val BASE = BlockPos(8, 2, 8)
    private val AMBIENT = Quantity(293.15, KELVIN)

    private val CRUDE_OIL get() = Eln2ForgeFluids.CRUDE_OIL.get()
    private val HEAVY_OIL get() = Eln2ForgeFluids.HEAVY_OIL.get()
    private val NAPHTHA get() = Eln2ForgeFluids.NAPHTHA.get()
    private val DIESEL get() = Eln2ForgeFluids.DIESEL.get()
    private val BITUMEN get() = Eln2ForgeFluids.BITUMEN.get()

    private class Tower(
        val base: FractionatorBaseBlockEntity,
        val trays: List<FractionatorTrayBlockEntity>,
        val condenser: FractionatorCondenserBlockEntity?
    ) {
        val column get() = base.column

        fun feed(amount: Double, fluid: Fluid = CRUDE_OIL) {
            base.feedTank.add(fluid, amount)
        }

        private fun edit(blockEntityGraph: () -> Unit) {
            base.cell.graph.runSuspended(blockEntityGraph)
        }

        fun setBaseTemperature(temperature: Double) = edit {
            base.cell.thermal.thermalBody.temperature = Quantity(temperature, KELVIN)
        }

        fun heat(energy: Double) = edit {
            base.cell.thermal.thermalBody.energy += Quantity(energy, JOULE)
        }

        fun holdCondenser(temperature: Double) {
            condenser!!.cell.graph.runSuspended {
                condenser.cell.thermal.thermalBody.temperature = Quantity(temperature, KELVIN)
            }
        }
    }

    private fun GameTestHelper.placeBlock(position: BlockPos, block: Block): BlockEntity {
        setBlock(position, block)

        val absolute = absolutePos(position)

        block.setPlacedBy(level, absolute, level.getBlockState(absolute), makeMockPlayer(), ItemStack.EMPTY)

        return getBlockEntity(position) ?: gameTestFail("No block entity at $position")
    }

    private fun GameTestHelper.placeTower(trayCount: Int, withCondenser: Boolean = true): Tower {
        val base = placeBlock(BASE, Eln2Processing.FRACTIONATING_BASE_BLOCK.block.get())

        val trays = List(trayCount) {
            placeBlock(BASE.above(it + 1), Eln2Processing.FRACTIONATING_TRAY_BLOCK.block.get())
        }

        val condenser = if (withCondenser) {
            placeBlock(BASE.above(trayCount + 1), Eln2Processing.FRACTIONATING_CONDENSER_BLOCK.block.get())
        }
        else {
            null
        }

        return Tower(
            base as FractionatorBaseBlockEntity,
            trays.map { it as FractionatorTrayBlockEntity },
            condenser as FractionatorCondenserBlockEntity?
        )
    }

    private fun checkHolds(tank: SingleFluidTank, fluid: Fluid, amount: Double, tolerance: Double, label: String) {
        checkThat(tank.fluids.size == 1 && tank.fluid == fluid) {
            "$label holds ${tank.fluids.map { "${it.amount} of ${it.fluid.fluidType}" }}"
        }

        checkClose(amount, tank.amount, tolerance, label)
    }

    private fun energyOf(body: ThermalMass) = !body.energy

    @GameTest(template = ARENA)
    @JvmStatic
    fun planFollowsTheDistillationDataForAnyHeight(helper: GameTestHelper) {
        val short = FractionationPlan.create(CRUDE_OIL, 1, AMBIENT) ?: gameTestFail("No plan for crude oil")

        checkThat(short.cuts.map { it.product } == listOf(NAPHTHA) && short.residue == HEAVY_OIL) {
            "Without trays, crude oil makes ${short.cuts.map { it.product }} and ${short.residue}"
        }

        checkClose(423.15, !short.baseTemperature, 1e-6, "Base temperature without trays")

        val tall = FractionationPlan.create(CRUDE_OIL, 5, AMBIENT) ?: gameTestFail("No plan for crude oil")

        checkThat(tall.cuts.map { it.product } == listOf(NAPHTHA, DIESEL) && tall.residue == BITUMEN) {
            "With trays, crude oil makes ${tall.cuts.map { it.product }} and ${tall.residue}"
        }

        checkClose(0.4, tall.cuts[0].yield, 1e-9, "Naphtha")
        checkClose(0.36, tall.cuts[1].yield, 1e-9, "Diesel")
        checkClose(0.24, tall.residueYield, 1e-9, "Bitumen")
        checkClose(573.15, !tall.baseTemperature, 1e-6, "Base temperature with trays")
        checkClose(12000.0 + 0.6 * 18000.0, !tall.condenserHeat, 1e-3, "Heat of vaporization")

        listOf(short, tall).forEach { plan ->
            checkThat(!plan.baseHeat >= !plan.condenserHeat) {
                "The column gives off ${!plan.condenserHeat} J/mB and takes only ${!plan.baseHeat} J/mB"
            }
        }

        checkThat(!FractionationPlan.canFractionate(Fluids.WATER) && !FractionationPlan.canFractionate(DIESEL)) {
            "Pure fluids cannot be fractionated"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun columnRefinesContinuouslyWithoutTemperatureControl(helper: GameTestHelper) {
        val tower = helper.placeTower(1)
        val power = 50000.0
        var hottest = 0.0
        var added = 0.0

        tower.setBaseTemperature(573.0)

        helper.startSequence()
            .thenExecuteFor(300) {
                val missing = 1000.0 - tower.base.feedTank.amount

                tower.feed(missing)
                added += missing
                tower.heat(power * SECONDS_PER_TICK)
                tower.holdCondenser(300.0)
                hottest = maxOf(hottest, tower.base.cell.graph.runSuspended { !tower.base.cell.thermal.thermalBody.temperature })
            }
            .thenExecute {
                val processed = added - tower.base.feedTank.amount
                val plan = tower.column.plan ?: gameTestFail("The column has no plan")
                val expected = power * 300 * SECONDS_PER_TICK / !plan.baseHeat

                checkClose(expected, processed, 0.06 * expected, "Processed crude oil")

                checkThat(hottest < 580.0) {
                    "The base reached $hottest K without anything controlling it"
                }

                checkHolds(tower.condenser!!.tank, NAPHTHA, 0.4 * processed, 1e-3, "Condenser")
                checkHolds(tower.trays[0].tank, DIESEL, 0.36 * processed, 1e-3, "Tray")
                checkHolds(tower.base.residueTank, BITUMEN, 0.24 * processed, 1e-3, "Base")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun veryColdCondenserDoesNotSpoilTheProducts(helper: GameTestHelper) {
        val tower = helper.placeTower(1)

        tower.feed(20.0)

        helper.startSequence()
            .thenExecuteFor(150) {
                tower.setBaseTemperature(700.0)
                tower.holdCondenser(150.0)
            }
            .thenExecute {
                checkHolds(tower.condenser!!.tank, NAPHTHA, 11.25 * 0.4, 0.2, "Condenser")
                checkHolds(tower.trays[0].tank, DIESEL, 11.25 * 0.36, 0.2, "Tray")
                checkHolds(tower.base.residueTank, BITUMEN, 11.25 * 0.24, 0.2, "Base")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun columnWithoutCoolingWaitsInsteadOfBreaking(helper: GameTestHelper) {
        val tower = helper.placeTower(1)

        tower.feed(1000.0)
        tower.setBaseTemperature(850.0)

        helper.startSequence()
            .thenExecuteFor(200) {
                tower.heat(100000.0 * SECONDS_PER_TICK)
                tower.holdCondenser(360.0)
            }
            .thenExecute {
                val temperature = tower.base.cell.graph.runSuspended { !tower.base.cell.thermal.thermalBody.temperature }

                checkThat(temperature < 1010.0) {
                    "The base is at $temperature K"
                }

                checkThat(tower.column.status == FractionatingColumn.Status.LimitedByCooling) {
                    "The status is ${tower.column.status}"
                }

                checkClose(1000.0, tower.base.feedTank.amount, 1e-6, "Feed")
                helper.assertBlockPresent(Eln2Processing.FRACTIONATING_BASE_BLOCK.block.get(), BASE)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun columnMovesItsHeatFromTheBaseToTheCondenser(helper: GameTestHelper) {
        val tower = helper.placeTower(1)
        val condenserBody = tower.condenser!!.cell.thermal.thermalBody
        val baseBody = tower.base.cell.thermal.thermalBody
        val condenserLeakage = !tower.base.cell.options.condenserLeakage.conductance

        tower.feed(500.0)
        tower.setBaseTemperature(600.0)

        var initialBase = 0.0
        var initialCondenser = 0.0

        helper.startSequence()
            .thenExecute {
                initialBase = energyOf(baseBody)
                initialCondenser = energyOf(condenserBody)
            }
            .thenExecuteAfter(60) {
                val plan = tower.column.plan ?: gameTestFail("The column has no plan")
                val processed = 500.0 - tower.base.feedTank.amount
                val taken = initialBase - energyOf(baseBody)
                val given = energyOf(condenserBody) - initialCondenser

                checkThat(processed > 1.0) {
                    "Only $processed mB were processed"
                }

                val leaked = 60 * SECONDS_PER_TICK * condenserLeakage * 60.0

                checkClose(processed * !plan.baseHeat, taken, 0.05 * taken, "Heat taken from the base")

                checkThat(given < processed * !plan.condenserHeat * 1.001) {
                    "The condenser gained $given J from ${processed * !plan.condenserHeat} J"
                }

                checkThat(given > processed * !plan.condenserHeat - leaked) {
                    "The condenser gained only $given J from ${processed * !plan.condenserHeat} J"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun fullTrayStopsTheColumnAndNamesTheProduct(helper: GameTestHelper) {
        val tower = helper.placeTower(1)

        tower.feed(500.0)
        tower.trays[0].tank.add(DIESEL, tower.trays[0].tank.capacity - 1.0)

        helper.startSequence()
            .thenExecuteFor(150) {
                tower.setBaseTemperature(700.0)
                tower.holdCondenser(300.0)
            }
            .thenExecute {
                checkThat(tower.column.status == FractionatingColumn.Status.ProductFull) {
                    "The status is ${tower.column.status}"
                }

                checkThat(tower.column.fullProduct == DIESEL) {
                    "The full product is ${tower.column.fullProduct}"
                }

                checkClose(500.0 - 1.0 / 0.36, tower.base.feedTank.amount, 1e-3, "Feed left")

                checkThat(helper.getBlockState(BASE.above()).getValue(FractionatorSightGlass.LEVEL) == 4) {
                    "The sight glass of the full tray is not full"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun moreTraysMakeTheColumnFaster(helper: GameTestHelper) {
        val tower = helper.placeTower(3)

        tower.feed(500.0)

        helper.startSequence()
            .thenExecuteFor(100) {
                tower.setBaseTemperature(700.0)
                tower.holdCondenser(300.0)
            }
            .thenExecute {
                val rate = Eln2Processing.FRACTIONATION_OPTIONS.sectionRate

                checkClose(3.0 * rate, tower.column.maxRate, 1e-9, "Largest rate")

                val processed = 500.0 - tower.base.feedTank.amount

                checkThat(processed > 2.5 * rate * 100 * SECONDS_PER_TICK) {
                    "Three trays processed only $processed mB"
                }

                val diesel = tower.trays.sumOf { it.tank.amount }

                checkThat(tower.trays.all { it.tank.fluid == DIESEL && it.tank.amount > 0.2 * diesel }) {
                    "The trays hold ${tower.trays.map { it.tank.amount }}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun columnNeedsACondenserAndNoticesNewSections(helper: GameTestHelper) {
        val tower = helper.placeTower(0, withCondenser = false)

        tower.feed(100.0)

        helper.startSequence()
            .thenExecuteAfter(20) {
                checkThat(tower.column.status == FractionatingColumn.Status.Incomplete) {
                    "The status is ${tower.column.status}"
                }

                helper.placeBlock(BASE.above(), Eln2Processing.FRACTIONATING_CONDENSER_BLOCK.block.get())
            }
            .thenExecuteAfter(20) {
                val plan = tower.column.plan ?: gameTestFail("The column has no plan")

                checkThat(plan.residue == HEAVY_OIL && tower.column.status == FractionatingColumn.Status.HeatingUp) {
                    "The residue is ${plan.residue} and the status is ${tower.column.status}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun thermalPartsConnectToTheBaseAndTheCondenser(helper: GameTestHelper) {
        val tower = helper.placeTower(1)
        val conduit = helper.placePart(BASE.west(), Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part)
        val radiator = helper.placePart(BASE.above(2).east(), Eln2Wires.THERMAL_RADIATOR_PART)

        checkThat(tower.base.cell.connections.contains(conduit.cell())) {
            "The thermal conduit did not connect to the base"
        }

        checkThat(tower.condenser!!.cell.connections.contains(radiator.cell())) {
            "The radiator did not connect to the condenser"
        }

        helper.succeed()
    }

    private fun GameTestHelper.measureSteadyRate(hasFan: Boolean, check: (Double) -> Unit) {
        val burner = placeCellBlock(
            BASE.west(), Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get()
        ) as FuelBurnerBlockEntity

        val tower = placeTower(1)

        if (hasFan) {
            val position = BASE.above(2).south()

            placeCellBlock(position, Eln2PowerDevices.COOLING_FAN_BLOCK.block.get())

            val source = placePart(position.west(2), VOLTAGE_SOURCE_ITEM, Direction.UP, FacingDirection.EAST)

            placePart(position.west(), ELECTRICAL_WIRE_ITEM)
            placePart(position.east(), ELECTRICAL_WIRE_ITEM)
            placePart(position.east(2), GROUND_ITEM)
            source.setSourcePotential(240.0)
        }

        burner.tank.fill(FluidStack(HEAVY_OIL, 200), IFluidHandler.FluidAction.EXECUTE)
        tower.feed(200.0)

        var initialAmount = 0.0

        startSequence()
            .thenExecuteAfter(4000) { tower.feed(200.0) }
            .thenExecuteAfter(1000) { initialAmount = tower.base.feedTank.amount }
            .thenExecuteAfter(2000) {
                val rate = (initialAmount - tower.base.feedTank.amount) / (2000 * SECONDS_PER_TICK)

                LOG.info(
                    "The column processes $rate mB/s with a fan: $hasFan, the condenser has " +
                        tower.condenser!!.cell.thermal.thermalBody.temperature.classify()
                )

                check(rate)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 7100, batch = LONG_BATCH)
    @JvmStatic
    fun coolingFanKeepsTheColumnAtFullSpeed(helper: GameTestHelper) = helper.measureSteadyRate(hasFan = true) {
        checkThat(it > 1.3) { "The column only processes $it mB/s with a fan" }
    }

    @GameTest(template = ARENA, timeoutTicks = 7100, batch = LONG_BATCH)
    @JvmStatic
    fun warmCondenserSlowsTheColumnDown(helper: GameTestHelper) = helper.measureSteadyRate(hasFan = false) {
        checkThat(it in 0.2..1.0) { "The column processes $it mB/s without a fan" }
    }

    @GameTest(template = ARENA, timeoutTicks = 4100, batch = LONG_BATCH)
    @JvmStatic
    fun fuelBurnerRunsTheColumnWithoutAnyControl(helper: GameTestHelper) {
        val burner = helper.placeCellBlock(
            BASE.west(), Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get()
        ) as FuelBurnerBlockEntity

        val tower = helper.placeTower(1)

        checkThat(burner.cell.connections.contains(tower.base.cell)) {
            "The burner did not connect to the base"
        }

        burner.tank.fill(FluidStack(HEAVY_OIL, 100), IFluidHandler.FluidAction.EXECUTE)
        tower.feed(200.0)

        helper.startSequence()
            .thenExecuteAfter(4000) {
                val processed = 200.0 - tower.base.feedTank.amount

                checkThat(processed > 50.0) {
                    "The column processed only $processed mB, it is ${tower.column.status}"
                }

                checkHolds(tower.condenser!!.tank, NAPHTHA, 0.4 * processed, 0.5, "Condenser")
                checkHolds(tower.trays[0].tank, DIESEL, 0.36 * processed, 0.5, "Tray")
                checkHolds(tower.base.residueTank, BITUMEN, 0.24 * processed, 0.5, "Residue")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun basePortsTakeFeedAndGiveResidue(helper: GameTestHelper) {
        val tower = helper.placeTower(1)

        tower.base.residueTank.add(BITUMEN, 100.0)

        val handler = tower.base.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.WEST).resolve().orElse(null)
            ?: gameTestFail("The base has no fluid handler")

        fun fill(fluid: Fluid) = handler.fill(FluidStack(fluid, 50), IFluidHandler.FluidAction.EXECUTE)

        checkThat(fill(Fluids.WATER) == 0 && fill(DIESEL) == 0) {
            "The base takes fluids it cannot separate"
        }

        checkThat(fill(CRUDE_OIL) == 50) {
            "The base does not take crude oil"
        }

        checkThat(fill(Eln2ForgeFluids.COAL_TAR.get()) == 0) {
            "The base mixes coal tar into crude oil"
        }

        val drained = handler.drain(1000, IFluidHandler.FluidAction.EXECUTE)

        checkThat(drained.fluid == BITUMEN && drained.amount == 100) {
            "The base gave ${drained.amount} mB of ${drained.fluid.fluidType}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun columnKeepsItsFluidsWhenSaved(helper: GameTestHelper) {
        val tower = helper.placeTower(1)

        tower.feed(123.25)
        tower.base.residueTank.add(BITUMEN, 45.5)
        tower.trays[0].tank.add(DIESEL, 67.75)

        val baseTag = tower.base.saveWithoutMetadata()
        val trayTag = tower.trays[0].saveWithoutMetadata()

        tower.base.feedTank.fluids.clear()
        tower.base.residueTank.fluids.clear()
        tower.trays[0].tank.fluids.clear()
        tower.base.load(baseTag)
        tower.trays[0].load(trayTag)

        checkHolds(tower.base.feedTank, CRUDE_OIL, 123.25, 1e-9, "Feed")
        checkHolds(tower.base.residueTank, BITUMEN, 45.5, 1e-9, "Residue")
        checkHolds(tower.trays[0].tank, DIESEL, 67.75, 1e-9, "Tray")
        helper.succeed()
    }
}
