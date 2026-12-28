package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.HeatedReactionBlockEntity
import org.eln2.mc.common.content.processing.HeatedReactionStatus
import org.eln2.mc.common.content.processing.ReactionInventory
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object HeatedReactionGameTests {
    private const val POLYSILICON_TICKS = 330
    private const val WAFER_TICKS = 430
    private const val PROGRESS_KEY = "progress"
    private val POSITION: BlockPos = arenaPosition(8, 8)

    private class Setup(val machine: HeatedReactionBlockEntity, val source: Part) {
        fun fill(fluid: Fluid, amount: Int) =
            machine.tanks.pipeHandler.fill(FluidStack(fluid, amount), IFluidHandler.FluidAction.EXECUTE)

        fun insert(input: Item, count: Int, additive: Item? = null) {
            machine.inventory.setStackInSlot(ReactionInventory.INPUT, ItemStack(input, count))
            additive?.also { machine.inventory.setStackInSlot(ReactionInventory.CATALYST, ItemStack(it, 4)) }
        }

        fun heatTo(kelvin: Double) = machine.cell.graph.runSuspended {
            machine.cell.temperature = Quantity(kelvin, KELVIN)
        }

        fun checkStatus(expected: HeatedReactionStatus) {
            checkThat(machine.status == expected) {
                "The status is ${machine.status} instead of $expected at ${machine.cell.temperature}, " +
                    "progress ${machine.progress}"
            }
        }

        fun checkOutput(item: Item, count: Int) {
            val output = machine.inventory.getStackInSlot(ReactionInventory.OUTPUT)

            checkThat(output.`is`(item) && output.count == count) {
                "The output is $output instead of $count $item, ${machine.status} at ${machine.cell.temperature}, " +
                    "progress ${machine.progress}"
            }
        }
    }

    private fun GameTestHelper.connect(machine: HeatedReactionBlockEntity): Setup {
        val source = placePart(6, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val wires = listOf(placePart(7, 8, ELECTRICAL_WIRE_ITEM), placePart(9, 8, ELECTRICAL_WIRE_ITEM))

        placePart(10, 8, GROUND_ITEM)

        wires.forEach {
            checkThat(machine.cell.connections.contains(it.cell())) {
                "The machine is not connected to the wire at ${it.placement.position}"
            }
        }

        source.setSourcePotential(240.0)

        return Setup(machine, source)
    }

    private fun GameTestHelper.placeFurnace() = connect(
        placeCellBlock(
            POSITION, Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_BLOCK.block.get()
        ) as HeatedReactionBlockEntity
    )

    private fun GameTestHelper.placePuller(): Setup {
        placeBigBlockFacingNorth(POSITION, Eln2Processing.CRYSTAL_PULLER_BLOCK_ITEM.get())

        return connect(
            getBlockEntity(POSITION) as? HeatedReactionBlockEntity
                ?: gameTestFail("Could not place a crystal puller at $POSITION")
        )
    }

    @GameTest(template = ARENA, timeoutTicks = 900)
    @JvmStatic
    fun nickelBecomesAGasAndComesBack(helper: GameTestHelper) {
        val setup = helper.placeFurnace()
        val tanks = setup.machine.tanks

        setup.insert(Eln2Ingredients.CRUDE_NICKEL.get(), 4)
        setup.fill(Eln2ForgeFluids.CARBON_MONOXIDE.get(), 4000)

        helper.startSequence()
            .thenIdle(5)
            .thenExecute { setup.heatTo(335.0) }
            .thenIdle(330)
            .thenExecute {
                val gas = tanks.outputs.single { it.fluid == Eln2ForgeFluids.NICKEL_CARBONYL.get() }

                setup.checkOutput(Eln2Ingredients.NICKEL_RESIDUE.get(), 1)
                checkClose(1000.0, gas.amount, 1e-6, "Nickel carbonyl")
                setup.machine.inventory.setStackInSlot(ReactionInventory.OUTPUT, ItemStack.EMPTY)
                tanks.pipeHandler.drain(8000, IFluidHandler.FluidAction.EXECUTE)
                setup.fill(Eln2ForgeFluids.NICKEL_CARBONYL.get(), 1000)
            }
            .thenIdle(5)
            .thenExecute { setup.heatTo(500.0) }
            .thenIdle(330)
            .thenExecute {
                val gas = tanks.outputs.single { it.fluid == Eln2ForgeFluids.CARBON_MONOXIDE.get() }

                setup.checkOutput(Eln2Ingredients.NICKEL_INGOT.get(), 4)
                checkClose(4000.0, gas.amount, 1e-6, "Carbon monoxide that comes back")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun controlledAtmosphereFurnaceGrowsPolysilicon(helper: GameTestHelper) {
        val setup = helper.placeFurnace()

        helper.startSequence()
            .thenIdle(10)
            .thenExecute {
                setup.checkStatus(HeatedReactionStatus.NoCharge)

                checkThat(!setup.machine.cell.inputPower < 1.0) {
                    "An empty furnace takes ${setup.machine.cell.inputPower}"
                }

                setup.insert(Eln2Ingredients.SILICON.get(), 1)
                setup.fill(Eln2ForgeFluids.TRICHLOROSILANE_GAS.get(), 900)
                setup.fill(Eln2ForgeFluids.HYDROGEN.get(), 900)
            }
            .thenIdle(20)
            .thenExecute {
                setup.checkStatus(HeatedReactionStatus.Heating)

                checkThat(!setup.machine.cell.temperature > 290.0) {
                    "The furnace does not heat up, it is at ${setup.machine.cell.temperature}"
                }

                setup.heatTo(1375.0)
            }
            .thenIdle(POLYSILICON_TICKS)
            .thenExecute {
                setup.checkOutput(Eln2Ingredients.POLYSILICON.get(), 2)

                val hydrogenChloride = setup.machine.tanks.outputs.sumOf { it.amount }

                checkThat(hydrogenChloride == 2700.0 && setup.machine.tanks.inputs.all { it.isEmpty }) {
                    "The furnace gave $hydrogenChloride mB of hydrogen chloride back"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun boraxMakesAJunctionInsteadOfAnOxideLayer(helper: GameTestHelper) {
        val setup = helper.placeFurnace()

        setup.insert(Eln2Ingredients.SILICON_WAFER.get(), 4, Eln2Ingredients.BORAX_DUST.get())
        setup.fill(Eln2ForgeFluids.OXYGEN.get(), 4000)
        setup.heatTo(1345.0)

        helper.startSequence()
            .thenIdle(WAFER_TICKS)
            .thenExecute {
                setup.checkOutput(Eln2Ingredients.JUNCTION_WAFER.get(), 4)

                checkThat(setup.machine.inventory.catalyst.count == 3) {
                    "${setup.machine.inventory.catalyst} is left of 4 borax dust"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun silaneAndAmmoniaCoatFourWafers(helper: GameTestHelper) {
        val setup = helper.placeFurnace()

        setup.insert(Eln2Ingredients.JUNCTION_WAFER.get(), 5)
        setup.fill(Eln2ForgeFluids.SILANE.get(), 300)
        setup.fill(Eln2ForgeFluids.AMMONIA.get(), 400)
        setup.heatTo(1050.0)

        helper.startSequence()
            .thenIdle(330)
            .thenExecute {
                setup.checkOutput(Eln2Ingredients.COATED_WAFER.get(), 4)
                checkClose(1200.0, setup.machine.tanks.outputs.sumOf { it.amount }, 1e-6, "Hydrogen")

                checkThat(setup.machine.inventory.input.count == 1) {
                    "${setup.machine.inventory.input} is left"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun crystalIsLostWithoutPower(helper: GameTestHelper) {
        val setup = helper.placePuller()

        setup.insert(Eln2Ingredients.POLYSILICON.get(), 8, Eln2Ingredients.PHOSPHORUS_DUST.get())
        setup.heatTo(1712.0)

        helper.startSequence()
            .thenIdle(60)
            .thenExecute {
                setup.checkStatus(HeatedReactionStatus.Reacting)
                setup.source.setSourcePotential(0.0)
            }
            .thenIdle(10)
            .thenExecute { setup.source.setSourcePotential(240.0) }
            .thenIdle(40)
            .thenExecute {
                setup.checkStatus(HeatedReactionStatus.Reacting)

                checkThat(setup.machine.progress > 0.03) {
                    "Half a second without power reset the crystal to ${setup.machine.progress}"
                }

                setup.source.setSourcePotential(0.0)
            }
            .thenIdle(80)
            .thenExecute {
                setup.checkStatus(HeatedReactionStatus.Lost)

                checkThat(setup.machine.progress == 0.0 && setup.machine.inventory.input.count == 8) {
                    "The progress is ${setup.machine.progress} with ${setup.machine.inventory.input}"
                }
            }
            .thenIdle(120)
            .thenExecute { setup.checkStatus(HeatedReactionStatus.NoPower) }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun crystalPullerFinishesASavedCrystal(helper: GameTestHelper) {
        val setup = helper.placePuller()

        setup.insert(Eln2Ingredients.POLYSILICON.get(), 8, Eln2Ingredients.PHOSPHORUS_DUST.get())
        setup.heatTo(1712.0)

        helper.startSequence()
            .thenIdle(20)
            .thenExecute {
                setup.checkStatus(HeatedReactionStatus.Reacting)

                val saved = setup.machine.saveWithoutMetadata()

                checkThat(saved.getDouble(PROGRESS_KEY) > 0.0) {
                    "The progress was not saved"
                }

                saved.putDouble(PROGRESS_KEY, 0.98)
                setup.machine.load(saved)
            }
            .thenIdle(80)
            .thenExecute {
                setup.checkOutput(Eln2Ingredients.SILICON_BOULE.get(), 1)

                checkThat(setup.machine.inventory.input.isEmpty && setup.machine.inventory.catalyst.count == 3) {
                    "${setup.machine.inventory.input} and ${setup.machine.inventory.catalyst} are left"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun photomaskStaysInTheCraftingGrid(helper: GameTestHelper) {
        val photomask = ItemStack(Eln2Ingredients.PHOTOMASK.get())

        checkThat(ItemStack.isSameItemSameTags(photomask.craftingRemainingItem, photomask)) {
            "Crafting leaves ${photomask.craftingRemainingItem} of a photomask"
        }

        helper.succeed()
    }
}
