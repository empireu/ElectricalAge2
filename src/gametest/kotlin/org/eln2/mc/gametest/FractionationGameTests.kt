package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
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
import org.eln2.mc.common.fluids.foundation.IThermalFluidHandler
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object FractionationGameTests {
    private val BASE = BlockPos(8, 2, 8)
    private val AMBIENT = Quantity(293.15, KELVIN)

    private const val GAS_YIELD = 4.0
    private const val NAPHTHA_YIELD = 0.96 * 0.271
    private const val TOPPED_CRUDE_YIELD = 0.96 * 0.729
    private const val KEROSENE_YIELD = TOPPED_CRUDE_YIELD * 0.171
    private const val HEAVY_OIL_YIELD = TOPPED_CRUDE_YIELD * 0.829
    private const val DIESEL_YIELD = HEAVY_OIL_YIELD * 0.448
    private const val RESIDUE_YIELD = HEAVY_OIL_YIELD * 0.552
    private const val LUBRICATING_OIL_YIELD = RESIDUE_YIELD * 0.375
    private const val BITUMEN_YIELD = RESIDUE_YIELD * 0.625

    private val CRUDE_OIL get() = Eln2ForgeFluids.CRUDE_OIL.get()
    private val PETROLEUM_GAS get() = Eln2ForgeFluids.PETROLEUM_GAS.get()
    private val TOPPED_CRUDE get() = Eln2ForgeFluids.TOPPED_CRUDE.get()
    private val KEROSENE get() = Eln2ForgeFluids.KEROSENE.get()
    private val LUBRICATING_OIL get() = Eln2ForgeFluids.LUBRICATING_OIL.get()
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
            base.feedTank.add(fluid, amount, AMBIENT)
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

        checkThat(short.cuts.map { it.product } == listOf(NAPHTHA) && short.residue == TOPPED_CRUDE) {
            "Without trays, crude oil makes ${short.cuts.map { it.product }} and ${short.residue}"
        }

        checkClose(423.15, !short.baseTemperature, 1e-6, "Base temperature without trays")

        val tall = FractionationPlan.create(CRUDE_OIL, 5, AMBIENT) ?: gameTestFail("No plan for crude oil")

        val products = listOf(NAPHTHA, KEROSENE, DIESEL, LUBRICATING_OIL)

        checkThat(tall.cuts.map { it.product } == products && tall.residue == BITUMEN) {
            "With trays, crude oil makes ${tall.cuts.map { it.product }} and ${tall.residue}"
        }

        checkClose(NAPHTHA_YIELD, tall.cuts[0].yield, 1e-9, "Naphtha")
        checkClose(KEROSENE_YIELD, tall.cuts[1].yield, 1e-9, "Kerosene")
        checkClose(DIESEL_YIELD, tall.cuts[2].yield, 1e-9, "Diesel")
        checkClose(LUBRICATING_OIL_YIELD, tall.cuts[3].yield, 1e-9, "Lubricating oil")
        checkClose(BITUMEN_YIELD, tall.residueYield, 1e-9, "Bitumen")
        checkClose(653.15, !tall.baseTemperature, 1e-6, "Base temperature with trays")

        val condensed = tall.cuts.sumOf { it.yield }

        checkClose(condensed * 30000.0, !tall.condenserHeat, 1e-3, "Heat of vaporization")

        listOf(short, tall).forEach { plan ->
            val gas = plan.gas ?: gameTestFail("Crude oil gives no gas")

            checkThat(gas.product == PETROLEUM_GAS) {
                "The gas on top is ${gas.product.fluidType}"
            }

            checkClose(GAS_YIELD, gas.yield, 1e-9, "Gas")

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
        val power = 45000.0
        var hottest = 0.0
        var added = 0.0

        tower.setBaseTemperature(493.0)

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

                checkThat(hottest < 500.0) {
                    "The base reached $hottest K without anything controlling it"
                }

                checkHolds(tower.condenser!!.gasTank, PETROLEUM_GAS, GAS_YIELD * processed, 1e-3, "Top")
                checkHolds(tower.condenser.tank, NAPHTHA, NAPHTHA_YIELD * processed, 1e-3, "Condenser")
                checkHolds(tower.trays[0].tank, KEROSENE, KEROSENE_YIELD * processed, 1e-3, "Tray")
                checkHolds(tower.base.residueTank, HEAVY_OIL, HEAVY_OIL_YIELD * processed, 1e-3, "Base")

                fun checkOutlet(blockEntity: BlockEntity, side: Direction, expected: Double, label: String) {
                    val outlet = blockEntity.getCapability(ForgeCapabilities.FLUID_HANDLER, side).resolve().orElse(null)
                    val drained = (outlet as IThermalFluidHandler).drainThermal(1.0, IFluidHandler.FluidAction.EXECUTE)
                        ?: gameTestFail("$label gives nothing")

                    checkClose(expected, drained.temperature, 15.0, "Temperature of $label")
                }

                val (naphtha, kerosene) = plan.cuts

                checkOutlet(tower.base, Direction.WEST, !plan.baseTemperature, "the residue")
                checkOutlet(tower.trays[0], Direction.WEST, !kerosene.drawTemperature, "the kerosene")
                checkOutlet(tower.condenser, Direction.WEST, !naphtha.drawTemperature, "the naphtha")
                checkOutlet(tower.condenser, Direction.UP, !plan.condenserTemperature, "the gas")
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
                checkHolds(tower.condenser!!.tank, NAPHTHA, 11.25 * NAPHTHA_YIELD, 0.2, "Condenser")
                checkHolds(tower.trays[0].tank, KEROSENE, 11.25 * KEROSENE_YIELD, 0.2, "Tray")
                checkHolds(tower.base.residueTank, HEAVY_OIL, 11.25 * HEAVY_OIL_YIELD, 0.2, "Base")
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
        tower.trays[0].tank.add(KEROSENE, tower.trays[0].tank.capacity - 1.0, AMBIENT)

        helper.startSequence()
            .thenExecuteFor(150) {
                tower.setBaseTemperature(700.0)
                tower.holdCondenser(300.0)
            }
            .thenExecute {
                checkThat(tower.column.status == FractionatingColumn.Status.ProductFull) {
                    "The status is ${tower.column.status}"
                }

                checkThat(tower.column.fullProduct == KEROSENE) {
                    "The full product is ${tower.column.fullProduct}"
                }

                checkClose(500.0 - 1.0 / KEROSENE_YIELD, tower.base.feedTank.amount, 1e-3, "Feed left")

                checkThat(helper.getBlockState(BASE.above()).getValue(FractionatorSightGlass.LEVEL) == 4) {
                    "The sight glass of the full tray is not full"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun moreTraysMakeTheColumnFaster(helper: GameTestHelper) {
        val tower = helper.placeTower(6)

        tower.feed(500.0)

        helper.startSequence()
            .thenExecuteFor(100) {
                tower.setBaseTemperature(700.0)
                tower.holdCondenser(300.0)
            }
            .thenExecute {
                val rate = Eln2Processing.FRACTIONATION_OPTIONS.sectionRate

                checkClose(2.0 * rate, tower.column.maxRate, 1e-9, "Largest rate")

                val processed = 500.0 - tower.base.feedTank.amount

                checkThat(processed > 1.7 * rate * 100 * SECONDS_PER_TICK) {
                    "Six trays processed only $processed mB"
                }

                val products = listOf(LUBRICATING_OIL, LUBRICATING_OIL, DIESEL, DIESEL, KEROSENE, KEROSENE)

                checkThat(tower.trays.map { it.tank.fluid } == products && tower.trays.all { it.tank.amount > 0.3 }) {
                    "The trays hold ${tower.trays.map { "${it.tank.amount} of ${it.tank.fluid.fluidType}" }}"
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

                checkThat(plan.residue == TOPPED_CRUDE && tower.column.status == FractionatingColumn.Status.HeatingUp) {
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
            .thenExecuteAfter(4000) { tower.feed(300.0) }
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
        checkThat(it in 0.2..1.3) { "The column processes $it mB/s without a fan" }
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

                checkHolds(tower.condenser!!.tank, NAPHTHA, NAPHTHA_YIELD * processed, 0.5, "Condenser")
                checkHolds(tower.trays[0].tank, KEROSENE, KEROSENE_YIELD * processed, 0.5, "Tray")
                checkHolds(tower.base.residueTank, HEAVY_OIL, HEAVY_OIL_YIELD * processed, 0.5, "Residue")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun gasOnTopNeedsAWayOut(helper: GameTestHelper) {
        val tower = helper.placeTower(1)
        val condenser = tower.condenser!!

        fun drain(side: Direction) = condenser.getCapability(ForgeCapabilities.FLUID_HANDLER, side).resolve().get()
            .drain(100000, IFluidHandler.FluidAction.EXECUTE)

        fun hold() {
            tower.setBaseTemperature(700.0)
            tower.holdCondenser(300.0)
        }

        tower.feed(500.0)
        condenser.tank.add(NAPHTHA, 100.0, AMBIENT)
        condenser.gasTank.add(PETROLEUM_GAS, condenser.gasTank.capacity, AMBIENT)

        helper.startSequence()
            .thenExecuteFor(40) { hold() }
            .thenExecute {
                checkThat(tower.column.fullProduct == PETROLEUM_GAS && tower.base.feedTank.amount == 500.0) {
                    "The column went on with a full gas tank, ${tower.base.feedTank.amount} mB are left"
                }

                val gas = drain(Direction.UP)
                val naphtha = drain(Direction.WEST)

                checkThat(gas.fluid == PETROLEUM_GAS && naphtha.fluid == NAPHTHA) {
                    "The top gave ${gas.fluid.fluidType} and the side ${naphtha.fluid.fluidType}"
                }
            }
            .thenExecuteFor(40) { hold() }
            .thenExecute {
                checkThat(tower.base.feedTank.amount < 499.0) {
                    "The column did not start again"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun basePortsTakeFeedAndGiveResidue(helper: GameTestHelper) {
        val tower = helper.placeTower(1)

        tower.base.residueTank.add(BITUMEN, 100.0, AMBIENT)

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
        tower.base.residueTank.add(BITUMEN, 45.5, AMBIENT)
        tower.trays[0].tank.add(DIESEL, 67.75, Quantity(550.0, KELVIN))

        val baseTag = tower.base.saveWithoutMetadata()
        val trayTag = tower.trays[0].saveWithoutMetadata()

        tower.base.feedTank.fluids.clear()
        tower.base.residueTank.fluids.clear()
        tower.trays[0].tank.loadNbt(CompoundTag())
        tower.base.load(baseTag)
        tower.trays[0].load(trayTag)

        checkHolds(tower.base.feedTank, CRUDE_OIL, 123.25, 1e-9, "Feed")
        checkHolds(tower.base.residueTank, BITUMEN, 45.5, 1e-9, "Residue")
        checkHolds(tower.trays[0].tank, DIESEL, 67.75, 1e-9, "Tray")
        checkClose(550.0, !tower.trays[0].tank.temperature, 1e-9, "Temperature of the tray")
        helper.succeed()
    }
}
