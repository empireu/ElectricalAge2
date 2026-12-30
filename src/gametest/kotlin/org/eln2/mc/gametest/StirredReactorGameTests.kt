package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.content.HandCrankCell
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.ReactionInventory
import org.eln2.mc.common.content.processing.ShaftDrivenReactionStatus
import org.eln2.mc.common.content.processing.StirredReactorBlockEntity
import org.eln2.mc.common.fluids.foundation.fractional
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object StirredReactorGameTests {
    private const val REACTING_TICKS = 260
    private val POSITION = arenaPosition(8, 8)

    private fun GameTestHelper.placeReactor() = placeCellBlock(
        POSITION, Eln2Processing.STIRRED_REACTOR_BLOCK.block.get()
    ) as StirredReactorBlockEntity

    private val StirredReactorBlockEntity.pipe: IFluidHandler
        get() = getCapability(ForgeCapabilities.FLUID_HANDLER).resolve().orElse(null)
            ?: gameTestFail("The reactor has no tanks")

    private fun StirredReactorBlockEntity.fill(fluid: Fluid, amount: Int) =
        pipe.fill(FluidStack(fluid, amount), IFluidHandler.FluidAction.EXECUTE)

    private fun StirredReactorBlockEntity.heatTo(kelvin: Double) = cell.graph.runSuspended {
        cell.thermal.thermalBody.temperature = Quantity(kelvin, KELVIN)
    }

    private fun StirredReactorBlockEntity.checkStatus(expected: ShaftDrivenReactionStatus) {
        checkThat(status == expected) {
            "The status is $status instead of $expected at ${cell.temperature}, progress $progress"
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun hydrofluoricAcidEtchesWafersInTheCold(helper: GameTestHelper) {
        val reactor = helper.placeReactor()

        reactor.fill(Eln2ForgeFluids.HYDROFLUORIC_ACID.get(), 30)
        reactor.inventory.setStackInSlot(
            ReactionInventory.INPUT, ItemStack(Eln2Ingredients.PATTERNED_WAFER.get(), 6)
        )

        helper.startSequence()
            .thenExecuteFor(REACTING_TICKS) {
                reactor.cell.graph.runSuspended {
                    reactor.cell.kinetic.node.angularVelocity = !reactor.options.ratedAngularVelocity
                }
            }
            .thenExecute {
                val product = reactor.inventory.getStackInSlot(ReactionInventory.OUTPUT)

                checkThat(product.`is`(Eln2Ingredients.ETCHED_WAFER.get()) && product.count == 4) {
                    "The reactor made $product, ${reactor.status}, progress ${reactor.progress}"
                }

                checkClose(25.0, reactor.tanks.inputs.sumOf { it.amount }, 1e-6, "Acid that is left")
            }
            .thenSucceed()
    }

    private fun GameTestHelper.checkReaction(
        temperature: Double,
        inputs: List<Pair<Fluid, Int>>,
        item: ItemStack,
        catalyst: ItemStack,
        check: (StirredReactorBlockEntity) -> Unit
    ) {
        val reactor = placeReactor()

        inputs.forEach { (fluid, amount) ->
            checkThat(reactor.fill(fluid, amount) == amount) {
                "The reactor does not take ${fluid.fluidType}"
            }
        }

        reactor.inventory.setStackInSlot(ReactionInventory.INPUT, item)
        reactor.inventory.setStackInSlot(ReactionInventory.CATALYST, catalyst)

        startSequence()
            .thenExecuteFor(REACTING_TICKS) {
                reactor.heatTo(temperature)
                reactor.cell.graph.runSuspended {
                    reactor.cell.kinetic.node.angularVelocity = !reactor.options.ratedAngularVelocity
                }
            }
            .thenExecute {
                checkThat(reactor.tanks.inputs.all { it.isEmpty } && reactor.inventory.input.isEmpty) {
                    "Something is left in the reactor, ${reactor.status}, progress ${reactor.progress}"
                }

                check(reactor)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun twoHalvesOfTheAcidBecomeNylon(helper: GameTestHelper) = helper.checkReaction(
        540.0,
        listOf(Eln2ForgeFluids.HEXAMETHYLENEDIAMINE.get() to 10),
        ItemStack(Eln2Ingredients.ADIPIC_ACID.get()),
        ItemStack.EMPTY
    ) { reactor ->
        val product = reactor.inventory.getStackInSlot(ReactionInventory.OUTPUT)

        checkThat(product.`is`(Eln2Ingredients.NYLON.get()) && product.count == 4) {
            "The reactor made $product"
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun carbideAndColdWaterMakeAcetylene(helper: GameTestHelper) = helper.checkReaction(
        290.0,
        listOf(Fluids.WATER to 20),
        ItemStack(Eln2Ingredients.CALCIUM_CARBIDE.get(), 2),
        ItemStack.EMPTY
    ) { reactor ->
        val product = reactor.tanks.outputs.first()

        checkThat(product.fluid == Eln2ForgeFluids.ACETYLENE.get()) {
            "The reactor made ${product.fluid.fluidType}"
        }

        checkClose(1000.0, product.amount, 1e-6, "Acetylene")
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun copperJoinsSiliconAndChloromethane(helper: GameTestHelper) = helper.checkReaction(
        585.0,
        listOf(Eln2ForgeFluids.CHLOROMETHANE.get() to 2000),
        ItemStack(Eln2Ingredients.SILICON.get()),
        ItemStack(Eln2Ingredients.COPPER_DUST.get())
    ) { reactor ->
        val product = reactor.tanks.outputs.first()

        checkThat(product.fluid == Eln2ForgeFluids.DIMETHYLDICHLOROSILANE.get()) {
            "The reactor made ${product.fluid.fluidType}"
        }

        checkClose(10.0, product.amount, 1e-6, "Dimethyldichlorosilane")

        checkThat(reactor.inventory.catalyst.count == 1) {
            "The copper was used up"
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun stirredReactorNeedsStirringAndHeat(helper: GameTestHelper) {
        val reactor = helper.placeReactor()
        val crankPart = helper.placePart(8, 7, Eln2Kinetic.HAND_CRANK_PART, FacingDirection.SOUTH)
        val crank = crankPart.cell() as HandCrankCell
        val coil = ItemStack(Eln2Ingredients.COPPER_COIL.get())

        checkThat(reactor.cell.connections.contains(crank)) {
            "The crank is not connected to the reactor"
        }

        checkThat(reactor.fill(Eln2ForgeFluids.METHANOL.get(), 100) == 100) {
            "The reactor does not take methanol"
        }

        reactor.inventory.setStackInSlot(ReactionInventory.CATALYST, coil)

        helper.startSequence()
            .thenIdle(10)
            .thenExecute { reactor.checkStatus(ShaftDrivenReactionStatus.NotTurning) }
            .thenExecuteFor(40) { crank.push(false) }
            .thenExecute {
                reactor.checkStatus(ShaftDrivenReactionStatus.TooCold)
                reactor.heatTo(620.0)
            }
            .thenExecuteFor(REACTING_TICKS) { crank.push(false) }
            .thenExecute {
                val methanol = reactor.tanks.inputs.sumOf { it.amount }
                val formaldehyde = reactor.tanks.outputs.sumOf { it.amount }

                checkThat(formaldehyde >= 10.0) {
                    "The reactor made only $formaldehyde mB of formaldehyde, ${reactor.status}"
                }

                checkClose(100.0, methanol + formaldehyde, 1e-6, "Methanol and formaldehyde")

                checkThat(reactor.inventory.catalyst.count == 1) {
                    "The catalyst was used up"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun stirredReactorKeepsItsFluidsApart(helper: GameTestHelper) {
        val reactor = helper.placeReactor()

        checkThat(reactor.fill(Fluids.LAVA, 100) == 0) {
            "The reactor takes lava"
        }

        reactor.fill(Eln2ForgeFluids.CREOSOTE.get(), 100)
        reactor.fill(Eln2ForgeFluids.SODIUM_HYDROXIDE_SOLUTION.get(), 50)
        reactor.fill(Eln2ForgeFluids.CREOSOTE.get(), 100)

        checkThat(reactor.tanks.inputs.map { it.amount } == listOf(200.0, 50.0)) {
            "The tanks hold ${reactor.tanks.inputs.map { it.amount }}"
        }

        checkThat(reactor.fill(Eln2ForgeFluids.METHANOL.get(), 100) == 0) {
            "The reactor takes a third fluid"
        }

        checkThat(reactor.pipe.drain(100, IFluidHandler.FluidAction.EXECUTE).isEmpty) {
            "A pipe took the charge out again"
        }

        checkThat(reactor.tanks.playerHandler.drain(200, IFluidHandler.FluidAction.EXECUTE).amount == 200) {
            "A bucket can not empty the reactor"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun gasLeavesTheReactorAtTheTopAndLiquidBelow(helper: GameTestHelper) {
        val reactor = helper.placeReactor()
        val gas = FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 1000)
        val liquid = FluidStack(Eln2ForgeFluids.CRUDE_TRICHLOROSILANE.get(), 100)

        fun port(side: Direction) = reactor.getCapability(ForgeCapabilities.FLUID_HANDLER, side).resolve().orElse(null)
            ?: gameTestFail("The reactor has no port at $side")

        reactor.tanks.outputs[0].content = liquid.fractional()
        reactor.tanks.outputs[1].content = gas.fractional()

        listOf(Direction.UP to gas, Direction.DOWN to liquid, Direction.NORTH to liquid).forEach { (side, expected) ->
            val given = port(side).drain(10, IFluidHandler.FluidAction.SIMULATE)

            checkThat(given.isFluidEqual(expected)) {
                "The port at $side gives out ${given.displayName.string}"
            }

            listOf(gas, liquid).forEach { product ->
                val isGiven = !port(side).drain(product, IFluidHandler.FluidAction.SIMULATE).isEmpty

                checkThat(isGiven == product.isFluidEqual(expected)) {
                    "The answer of the port at $side to a request for ${product.displayName.string} is wrong"
                }
            }

            checkThat(port(side).fill(FluidStack(gas, 100), IFluidHandler.FluidAction.SIMULATE) == 100) {
                "The port at $side does not take an ingredient"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun bucketTakesTheChargeOutOfTheReactor(helper: GameTestHelper) {
        val reactor = helper.placeReactor()

        reactor.fill(Eln2ForgeFluids.CREOSOTE.get(), 1500)

        val held = helper.clickWithBucket(POSITION, Direction.NORTH)

        checkThat(held.item == Eln2ForgeFluids.CREOSOTE.bucket.get()) {
            "The player holds $held after using a bucket on the reactor"
        }

        checkThat(reactor.tanks.inputs[0].amount == 500.0) {
            "There are ${reactor.tanks.inputs[0].amount} mB left in the reactor"
        }

        helper.succeed()
    }
}
