package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.classify
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.processing.CatalyticReactorBlockEntity
import org.eln2.mc.common.content.processing.HeatedReactionStatus
import org.eln2.mc.common.content.processing.ReactionInventory
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object CatalyticReactorGameTests {
    private val POSITION = arenaPosition(8, 8)

    private fun GameTestHelper.placeReactor(): CatalyticReactorBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2Chemistry.CATALYTIC_REACTOR_BLOCK_ITEM.get())

        val reactor = getBlockEntity(POSITION) as? CatalyticReactorBlockEntity
            ?: gameTestFail("Could not place the reactor")

        val source = placePart(6, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

        placePart(7, 8, ELECTRICAL_WIRE_ITEM)
        placePart(9, 8, ELECTRICAL_WIRE_ITEM)
        placePart(10, 8, GROUND_ITEM)
        source.setSourcePotential(240.0)

        return reactor
    }

    private fun GameTestHelper.vessel(): IFluidHandler = getBlockEntity(POSITION.above(2))
        ?.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP)?.resolve()?.orElse(null)
        ?: gameTestFail("The vessel has no fluid port")

    private fun CatalyticReactorBlockEntity.putInCatalyst(item: Item) {
        val rest = inventory.insertItem(ReactionInventory.CATALYST, ItemStack(item, 2), false)

        checkThat(rest.count == 1) {
            "$rest of the catalyst is left"
        }
    }

    private fun CatalyticReactorBlockEntity.checkStatus(expected: HeatedReactionStatus) {
        checkThat(status == expected) {
            "The status is $status instead of $expected at ${cell.temperature.classify()}, progress $progress"
        }
    }

    private fun CatalyticReactorBlockEntity.heatTo(kelvin: Double) = cell.graph.runSuspended {
        cell.temperature = Quantity(kelvin, KELVIN)
    }

    private fun IFluidHandler.fill(fluid: Fluid, amount: Int) =
        fill(FluidStack(fluid, amount), IFluidHandler.FluidAction.EXECUTE)

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun platinumGauzeBurnsAmmonia(helper: GameTestHelper) {
        val reactor = helper.placeReactor()
        val vessel = helper.vessel()

        vessel.fill(Eln2ForgeFluids.AMMONIA.get(), 2000)
        vessel.fill(Eln2ForgeFluids.OXYGEN.get(), 3500)
        reactor.putInCatalyst(Eln2Ingredients.PLATINUM_GAUZE.get())

        helper.startSequence()
            .thenIdle(20)
            .thenExecute { reactor.heatTo(1125.0) }
            .thenIdle(60)
            .thenExecute {
                val gas = reactor.tanks.outputs.single { it.fluid == Eln2ForgeFluids.NITROGEN_DIOXIDE.get() }

                reactor.checkStatus(HeatedReactionStatus.Reacting)

                checkClose(1500.0, gas.amount, 60.0, "Nitrogen dioxide")
                checkClose(2000.0, reactor.tanks.inputs[0].amount + gas.amount, 1e-6, "Nitrogen atoms")

                checkThat(!reactor.cell.temperature > 1060.0) {
                    "The reactor cools down to ${reactor.cell.temperature} with ${reactor.cell.inputPower}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun ironCatalystMakesAmmonia(helper: GameTestHelper) {
        val reactor = helper.placeReactor()
        val vessel = helper.vessel()

        vessel.fill(Eln2ForgeFluids.NITROGEN.get(), 2000)
        vessel.fill(Eln2ForgeFluids.HYDROGEN.get(), 6000)

        helper.startSequence()
            .thenIdle(10)
            .thenExecute {
                reactor.checkStatus(HeatedReactionStatus.NoCharge)
                reactor.putInCatalyst(Eln2Ingredients.IRON_CATALYST.get())
            }
            .thenIdle(20)
            .thenExecute {
                reactor.checkStatus(HeatedReactionStatus.Heating)
                reactor.heatTo(700.0)
            }
            .thenIdle(100)
            .thenExecute {
                val ammonia = reactor.tanks.outputs[0]
                val power = !reactor.cell.inputPower

                reactor.checkStatus(HeatedReactionStatus.Reacting)

                checkThat(ammonia.fluid == Eln2ForgeFluids.AMMONIA.get()) {
                    "The reactor made ${ammonia.fluid.fluidType}"
                }

                checkClose(1250.0, ammonia.amount, 40.0, "Ammonia")
                checkClose(2000.0 - ammonia.amount / 2.0, reactor.tanks.inputs[0].amount, 1e-6, "Nitrogen")
                checkClose(6000.0 - ammonia.amount * 1.5, reactor.tanks.inputs[1].amount, 1e-6, "Hydrogen")

                checkThat(reactor.inventory.catalyst.count == 1) {
                    "The catalyst was used up"
                }

                checkThat(power in 15000.0..22000.0) {
                    "The reactor takes $power W to stay hot"
                }

                val made = ammonia.content.roundedAmount
                val stack = vessel.drain(8000, IFluidHandler.FluidAction.EXECUTE)

                checkThat(stack.fluid == Eln2ForgeFluids.AMMONIA.get() && stack.amount == made) {
                    "${stack.amount} mB of ${stack.displayName.string} come out"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun catalystDecidesWhatTheReactorMakes(helper: GameTestHelper) {
        val reactor = helper.placeReactor()
        val vessel = helper.vessel()

        vessel.fill(Eln2ForgeFluids.SULFUR_DIOXIDE.get(), 2000)
        vessel.fill(Eln2ForgeFluids.OXYGEN.get(), 1000)
        reactor.putInCatalyst(Eln2Ingredients.IRON_CATALYST.get())

        helper.startSequence()
            .thenIdle(10)
            .thenExecute {
                reactor.checkStatus(HeatedReactionStatus.NoCharge)
                reactor.inventory.setStackInSlot(ReactionInventory.CATALYST, ItemStack.EMPTY)
                reactor.putInCatalyst(Eln2Ingredients.VANADIUM_PENTOXIDE.get())
                reactor.heatTo(720.0)
            }
            .thenIdle(90)
            .thenExecute {
                val product = reactor.tanks.outputs[0]

                checkThat(product.fluid == Eln2ForgeFluids.SULFUR_TRIOXIDE.get()) {
                    "The reactor made ${product.fluid.fluidType}, ${reactor.status}"
                }

                checkClose(2000.0, product.amount, 1e-3, "Sulfur trioxide")
            }
            .thenSucceed()
    }

    private fun GameTestHelper.checkReaction(
        catalyst: Item,
        temperature: Double,
        inputs: List<Pair<Fluid, Int>>,
        outputs: List<Pair<Fluid, Double>>
    ) {
        val reactor = placeReactor()
        val vessel = vessel()

        inputs.forEach { (fluid, amount) ->
            checkThat(vessel.fill(fluid, amount) == amount) {
                "The reactor does not take ${fluid.fluidType}"
            }
        }

        reactor.putInCatalyst(catalyst)
        reactor.heatTo(temperature)

        startSequence()
            .thenIdle(150)
            .thenExecute {
                checkProducts(reactor.tanks, outputs)

                checkThat(reactor.tanks.inputs.all { it.isEmpty }) {
                    "${reactor.tanks.inputs.map { it.amount }} mB are left"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun charcoalMakesChloroform(helper: GameTestHelper) = helper.checkReaction(
        Items.CHARCOAL, 660.0,
        listOf(Eln2ForgeFluids.METHANE.get() to 1000, Eln2ForgeFluids.CHLORINE.get() to 3000),
        listOf(Eln2ForgeFluids.CHLOROFORM.get() to 10.0, Eln2ForgeFluids.HYDROGEN_CHLORIDE.get() to 3000.0)
    )

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun chromiumOxideFluorinatesChloroform(helper: GameTestHelper) = helper.checkReaction(
        Eln2Ingredients.CHROMIUM_OXIDE.get(), 560.0,
        listOf(Eln2ForgeFluids.CHLOROFORM.get() to 10, Eln2ForgeFluids.HYDROGEN_FLUORIDE.get() to 2000),
        listOf(
            Eln2ForgeFluids.CHLORODIFLUOROMETHANE.get() to 1000.0,
            Eln2ForgeFluids.HYDROGEN_CHLORIDE.get() to 2000.0
        )
    )

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun copperGivesChlorineBack(helper: GameTestHelper) = helper.checkReaction(
        Eln2Ingredients.COPPER_DUST.get(), 720.0,
        listOf(Eln2ForgeFluids.HYDROGEN_CHLORIDE.get() to 2000, Eln2ForgeFluids.OXYGEN.get() to 500),
        listOf(Eln2ForgeFluids.CHLORINE.get() to 1000.0, Fluids.WATER to 10.0)
    )

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun goldJoinsAcetyleneAndHydrogenChloride(helper: GameTestHelper) = helper.checkReaction(
        Eln2Ingredients.GOLD_CATALYST.get(), 450.0,
        listOf(Eln2ForgeFluids.ACETYLENE.get() to 1000, Eln2ForgeFluids.HYDROGEN_CHLORIDE.get() to 1000),
        listOf(Eln2ForgeFluids.VINYL_CHLORIDE.get() to 1000.0)
    )

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun platinumTurnsNaphthaIntoBenzene(helper: GameTestHelper) = helper.checkReaction(
        Eln2Ingredients.PLATINUM_GAUZE.get(), 790.0,
        listOf(Eln2ForgeFluids.NAPHTHA.get() to 50),
        listOf(Eln2ForgeFluids.BENZENE.get() to 40.0, Eln2ForgeFluids.HYDROGEN.get() to 3000.0)
    )

    @GameTest(template = ARENA, timeoutTicks = 700)
    @JvmStatic
    fun catalyticReactorHeatsItself(helper: GameTestHelper) {
        val reactor = helper.placeReactor()
        val vessel = helper.vessel()

        vessel.fill(Eln2ForgeFluids.NITROGEN.get(), 2000)
        vessel.fill(Eln2ForgeFluids.HYDROGEN.get(), 6000)
        reactor.putInCatalyst(Eln2Ingredients.IRON_CATALYST.get())

        helper.startSequence()
            .thenIdle(20)
            .thenExecute {
                val power = !reactor.cell.inputPower
                val rated = !reactor.options.heater.load.ratedPower

                checkThat(power > 0.9 * rated && power < 1.05 * rated) {
                    "The cold reactor takes $power W"
                }
            }
            .thenWaitUntil {
                reactor.checkStatus(HeatedReactionStatus.Reacting)
            }
            .thenSucceed()
    }
}
