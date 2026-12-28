package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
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
import net.minecraftforge.items.ItemStackHandler
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.ElectrolysisMainBlockEntity
import org.eln2.mc.common.content.processing.ElectrolysisMainBlockEntity.ElectrolysisInventoryHandler.Companion.ANODE_OUTPUT_SLOT
import org.eln2.mc.common.content.processing.ElectrolysisMainBlockEntity.ElectrolysisInventoryHandler.Companion.CATHODE_OUTPUT_SLOT
import org.eln2.mc.common.content.processing.ElectrolysisProxyBlockEntity
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.MultipleFractionalFluidTank
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object ElectrolysisGameTests {
    private const val SPLITTING_TICKS = 200
    private val POSITION = arenaPosition(8, 8)

    private fun GameTestHelper.placeCell(): ElectrolysisMainBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2Processing.ELECTROLYSIS_BLOCK_ITEM.get())

        val cell = getBlockEntity(POSITION) as? ElectrolysisMainBlockEntity
            ?: gameTestFail("Could not place an electrolysis cell at $POSITION")

        val source = placePart(5, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

        placePart(6, 8, ELECTRICAL_WIRE_ITEM)
        placePart(10, 8, ELECTRICAL_WIRE_ITEM)
        placePart(11, 8, GROUND_ITEM)
        source.setSourcePotential(240.0)

        return cell
    }

    private fun GameTestHelper.fill(position: BlockPos, fluid: Fluid, amount: Int): Int {
        val port = getBlockEntity(position)
            ?: gameTestFail("There is no port at $position")

        return Direction.Plane.HORIZONTAL.sumOf { side ->
            port.getCapability(ForgeCapabilities.FLUID_HANDLER, side).resolve()
                .map { it.fill(FluidStack(fluid, amount), IFluidHandler.FluidAction.EXECUTE) }
                .orElse(0)
        }
    }

    private fun MultipleFractionalFluidTank.amountOf(fluid: Fluid) =
        fluids.filter { it.fluid.isSame(fluid) }.sumOf { it.amount }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun brineGivesLyeAndChlorine(helper: GameTestHelper) {
        val cell = helper.placeCell()
        val inventory = cell.inventoryHandlerLazy.resolve().get()
        val electrode = ItemStack(Eln2Processing.GRAPHITE_ELECTRODE.get())

        inventory.insertItem(0, electrode.copy(), false)
        inventory.insertItem(1, electrode.copy(), false)
        inventory.insertItem(2, ItemStack(Eln2Processing.ASBESTOS_SEPARATOR.get()), false)

        val ports = listOf(POSITION.west(), POSITION.east())

        val (anodePorts, cathodePorts) = ports.partition {
            (helper.getBlockEntity(it) as ElectrolysisProxyBlockEntity).isLeftDelegate()
        }

        checkThat(helper.fill(anodePorts.single(), Eln2ForgeFluids.BRINE.get(), 100) == 100) {
            "The cell does not take brine"
        }

        checkThat(helper.fill(cathodePorts.single(), Fluids.WATER, 100) == 100) {
            "The cell does not take water"
        }

        helper.startSequence()
            .thenExecuteAfter(SPLITTING_TICKS) {
                val anode = cell.fluidHandler.anode
                val cathode = cell.fluidHandler.cathode
                val chlorine = anode.outputGasTank.amountOf(Eln2ForgeFluids.CHLORINE.get())
                val hydrogen = cathode.outputGasTank.amountOf(Eln2ForgeFluids.HYDROGEN.get())
                val lye = cathode.outputLiquidTank.amountOf(Eln2ForgeFluids.SODIUM_HYDROXIDE_SOLUTION.get())
                val brine = anode.inputLiquidTank.amountOf(Eln2ForgeFluids.BRINE.get())

                checkThat(lye >= 3.0) {
                    "The cell made only $lye mB of lye at ${cell.cell.lastPower} W"
                }

                checkClose(lye * 100.0, chlorine, 1e-6, "Chlorine")
                checkClose(lye * 100.0, hydrogen, 1e-6, "Hydrogen")
                checkClose(100.0 - lye, brine, 1e-6, "Brine")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun brineIsSplitEveryTickUntilItIsGone(helper: GameTestHelper) {
        val cell = helper.placeCell()
        val lye = Eln2ForgeFluids.SODIUM_HYDROXIDE_SOLUTION.get()
        val brineTank = cell.fluidHandler.anode.inputLiquidTank
        val lyeTank = cell.fluidHandler.cathode.outputLiquidTank
        var previousLye = 0.0

        helper.startSplitting(cell, Eln2ForgeFluids.BRINE.get())
        brineTank.drainFractional(97.5, IFluidHandler.FluidAction.EXECUTE)

        helper.startSequence()
            .thenIdle(20)
            .thenExecute { previousLye = lyeTank.amountOf(lye) }
            .thenIdle(1)
            .thenExecuteFor(20) {
                val made = lyeTank.amountOf(lye) - previousLye

                checkThat(made > 0.0 && made < 0.1) {
                    "The cell made $made mB of lye in one tick at ${cell.cell.lastPower} W, " +
                        "${brineTank.amount} mB of brine are left"
                }

                previousLye += made
            }
            .thenWaitUntil { checkThat(brineTank.fluids.isEmpty()) { "${brineTank.amount} mB of brine are left" } }
            .thenIdle(5)
            .thenExecute {
                checkClose(2.5, lyeTank.amountOf(lye), 1e-6, "Lye")
                checkClose(0.0, cell.cell.lastPower, 1e-6, "Power without brine")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun ptfeSeparatorTakesMorePower(helper: GameTestHelper) {
        val cell = helper.placeCell()
        val inventory = cell.inventoryHandlerLazy.resolve().get() as ItemStackHandler
        var asbestosPower = 0.0

        helper.startSplitting(cell, Fluids.WATER)

        helper.startSequence()
            .thenExecuteAfter(20) {
                asbestosPower = cell.cell.lastPower
                inventory.setStackInSlot(2, ItemStack(Eln2Processing.PTFE_SEPARATOR.get()))
            }
            .thenExecuteAfter(20) {
                val ratio = cell.cell.lastPower / asbestosPower

                checkThat(ratio in 1.4..1.7) {
                    "The PTFE separator takes $ratio times the power, which is ${cell.cell.lastPower} W"
                }
            }
            .thenSucceed()
    }

    private fun GameTestHelper.startSplitting(cell: ElectrolysisMainBlockEntity, anodeFluid: Fluid) {
        val inventory = cell.inventoryHandlerLazy.resolve().get()
        val electrode = ItemStack(Eln2Processing.GRAPHITE_ELECTRODE.get())

        inventory.insertItem(0, electrode.copy(), false)
        inventory.insertItem(1, electrode.copy(), false)
        inventory.insertItem(2, ItemStack(Eln2Processing.ASBESTOS_SEPARATOR.get()), false)

        cell.fluidHandler.anode.inputLiquidTank.fillFractional(
            FractionalFluidStack(anodeFluid, 100.0), IFluidHandler.FluidAction.EXECUTE
        )
        cell.fluidHandler.cathode.inputLiquidTank.fillFractional(
            FractionalFluidStack(Fluids.WATER, 100.0), IFluidHandler.FluidAction.EXECUTE
        )
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun graphiteAnodeWearsAwayAndIsReplacedFromBelow(helper: GameTestHelper) {
        val cell = helper.placeCell()
        val inventory = cell.inventoryHandlerLazy.resolve().get() as ItemStackHandler
        val electrode = ItemStack(Eln2Processing.GRAPHITE_ELECTRODE.get())

        helper.startSplitting(cell, Fluids.WATER)
        inventory.setStackInSlot(0, electrode.copy().also { it.damageValue = it.maxDamage - 2 })

        val anodePort = listOf(POSITION.west(), POSITION.east())
            .map { helper.getBlockEntity(it) as ElectrolysisProxyBlockEntity }
            .single { it.isLeftDelegate() }

        helper.startSequence()
            .thenExecuteAfter(140) {
                checkThat(inventory.getStackInSlot(0).isEmpty) {
                    "The anode is still there, with ${inventory.getStackInSlot(0).damageValue} operations"
                }

                checkThat(inventory.getStackInSlot(1).damageValue == 0) { "The cathode wears away" }
                checkClose(0.0, cell.cell.lastPower, 1e-6, "Power without an anode")

                val port = anodePort.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.DOWN).resolve().get()

                checkThat((0 until port.slots).any { port.insertItem(it, electrode.copy(), false).isEmpty }) {
                    "The port below does not take an electrode"
                }

                checkThat((0 until port.slots).all { port.extractItem(it, 1, true).isEmpty }) {
                    "The port below gives the electrode back"
                }
            }
            .thenExecuteAfter(20) {
                checkThat(cell.cell.lastPower > 1000.0) { "The device takes ${cell.cell.lastPower} W with a new anode" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun metalOxideAnodeLastsAndSavesEnergy(helper: GameTestHelper) {
        val cell = helper.placeCell()
        val inventory = cell.inventoryHandlerLazy.resolve().get() as ItemStackHandler

        helper.startSplitting(cell, Fluids.WATER)
        inventory.setStackInSlot(0, ItemStack(Eln2Processing.METAL_OXIDE_ELECTRODE.get()))

        helper.startSequence()
            .thenExecuteAfter(SPLITTING_TICKS) {
                val hydrogen = cell.fluidHandler.cathode.outputGasTank.amountOf(Eln2ForgeFluids.HYDROGEN.get())
                val energy = cell.cell.lastPower * SPLITTING_TICKS / 20.0

                checkThat(!inventory.getStackInSlot(0).isDamaged) { "The metal oxide anode wears away" }

                // An operation gives 200 mB and takes 10 kJ with a graphite anode.
                checkThat(hydrogen in 0.8 * energy / 7500.0 * 200.0..energy / 7500.0 * 200.0) {
                    "The device made $hydrogen mB of hydrogen out of $energy J"
                }

                checkThat(hydrogen > energy / 10000.0 * 200.0) { "The device does not save energy" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun cobaltGrowsOnTheCathode(helper: GameTestHelper) {
        val cell = helper.placeCell()
        val inventory = cell.inventoryHandlerLazy.resolve().get()
        val electrode = ItemStack(Eln2Processing.GRAPHITE_ELECTRODE.get())

        inventory.insertItem(0, electrode.copy(), false)
        inventory.insertItem(1, electrode.copy(), false)

        cell.fluidHandler.anode.inputLiquidTank.fillFractional(
            FractionalFluidStack(Eln2ForgeFluids.COBALT_SULFATE_SOLUTION.get(), 40.0), IFluidHandler.FluidAction.EXECUTE
        )

        helper.startSequence()
            .thenExecuteAfter(280) {
                val cobalt = inventory.getStackInSlot(CATHODE_OUTPUT_SLOT)

                checkThat(cobalt.`is`(Eln2Ingredients.COBALT_INGOT.get()) && cobalt.count == 1) {
                    "There is $cobalt at the cathode, the device takes ${cell.cell.lastPower} W"
                }

                checkClose(
                    20.0,
                    cell.fluidHandler.anode.outputLiquidTank.amountOf(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get()),
                    1e-6,
                    "Acid that comes back"
                )
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun sodiumTungstateGivesTungsticAcid(helper: GameTestHelper) {
        val cell = helper.placeCell()
        val inventory = cell.inventoryHandlerLazy.resolve().get() as ItemStackHandler
        val product = Eln2Ingredients.TUNGSTIC_ACID.get()

        helper.startSplitting(cell, Eln2ForgeFluids.SODIUM_TUNGSTATE_SOLUTION.get())
        inventory.setStackInSlot(ANODE_OUTPUT_SLOT, ItemStack(product, product.maxStackSize))

        helper.startSequence()
            .thenExecuteAfter(100) {
                checkClose(
                    100.0,
                    cell.fluidHandler.anode.inputLiquidTank.amountOf(Eln2ForgeFluids.SODIUM_TUNGSTATE_SOLUTION.get()),
                    1e-6,
                    "Solution while the output is full"
                )

                inventory.setStackInSlot(ANODE_OUTPUT_SLOT, ItemStack.EMPTY)
            }
            .thenExecuteAfter(SPLITTING_TICKS) {
                val output = inventory.getStackInSlot(ANODE_OUTPUT_SLOT)

                checkThat(output.item == product && output.count >= 2) {
                    "The cell made $output at ${cell.cell.lastPower} W"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun acidicWaterIsConcentratedToDiluteAcid(helper: GameTestHelper) {
        val cell = helper.placeCell()
        val acidicWater = Eln2ForgeFluids.ACIDIC_WATER.get()

        helper.startSplitting(cell, acidicWater)

        helper.startSequence()
            .thenExecuteAfter(SPLITTING_TICKS) {
                val anode = cell.fluidHandler.anode
                val acid = anode.outputLiquidTank.amountOf(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get())

                checkThat(acid >= 3.0) {
                    "The cell made only $acid mB of acid at ${cell.cell.lastPower} W"
                }

                checkClose(100.0 - 10.0 * acid, anode.inputLiquidTank.amountOf(acidicWater), 1e-6, "Acidic water")
                checkClose(100.0 * acid, anode.outputGasTank.amountOf(Eln2ForgeFluids.OXYGEN.get()), 1e-6, "Oxygen")
                checkClose(
                    200.0 * acid,
                    cell.fluidHandler.cathode.outputGasTank.amountOf(Eln2ForgeFluids.HYDROGEN.get()),
                    1e-6,
                    "Hydrogen"
                )
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun fullCellContinuesAfterItsOutputIsDrained(helper: GameTestHelper) {
        val cell = helper.placeCell()
        val output = cell.fluidHandler.cathode.outputLiquidTank
        val brine = Eln2ForgeFluids.BRINE.get()
        val lye = Eln2ForgeFluids.SODIUM_HYDROXIDE_SOLUTION.get()

        helper.startSplitting(cell, brine)
        output.fillFractional(
            FractionalFluidStack(lye, ElectrolysisMainBlockEntity.TANK_CAPACITY), IFluidHandler.FluidAction.EXECUTE
        )

        helper.startSequence()
            .thenExecuteAfter(100) {
                checkClose(100.0, cell.fluidHandler.anode.inputLiquidTank.amountOf(brine), 1e-6, "Brine while full")

                output.drainFractional(1000.0, IFluidHandler.FluidAction.EXECUTE)
            }
            .thenExecuteAfter(SPLITTING_TICKS) {
                val remaining = cell.fluidHandler.anode.inputLiquidTank.amountOf(brine)

                checkThat(remaining < 99.0) {
                    "The cell did not continue, it still has $remaining mB of brine"
                }
            }
            .thenSucceed()
    }
}
