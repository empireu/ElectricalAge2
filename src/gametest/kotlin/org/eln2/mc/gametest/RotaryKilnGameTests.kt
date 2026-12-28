package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.classify
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.content.FuelBurnerBlockEntity
import org.eln2.mc.common.content.HandCrankCell
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.processing.ReactionInventory
import org.eln2.mc.common.content.processing.RotaryKilnBlockEntity
import org.eln2.mc.common.content.processing.ShaftDrivenReactionStatus
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object RotaryKilnGameTests {
    private val POSITION = arenaPosition(8, 10)

    private fun GameTestHelper.placeKiln(): RotaryKilnBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2Chemistry.ROTARY_KILN_BLOCK_ITEM.get())

        return getBlockEntity(POSITION) as? RotaryKilnBlockEntity
            ?: gameTestFail("Could not place the kiln")
    }

    private fun RotaryKilnBlockEntity.putInMagnetite() {
        inventory.setStackInSlot(ReactionInventory.INPUT, ItemStack(Eln2Ingredients.MAGNETITE_DUST.get(), 16))
        inventory.setStackInSlot(ReactionInventory.CATALYST, ItemStack(Eln2Ingredients.SODIUM_CARBONATE_DUST.get(), 2))
    }

    private fun RotaryKilnBlockEntity.heatTo(kelvin: Double) = cell.graph.runSuspended {
        cell.thermal.thermalBody.temperature = Quantity(kelvin, KELVIN)
    }

    private fun RotaryKilnBlockEntity.turnAtFullSpeed() = cell.graph.runSuspended {
        cell.kinetic.node.angularVelocity = !options.ratedAngularVelocity
    }

    private fun RotaryKilnBlockEntity.checkStatus(expected: ShaftDrivenReactionStatus) {
        checkThat(status == expected) {
            "The status is $status instead of $expected at ${cell.temperature.classify()}, progress $progress"
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun rotaryKilnNeedsAShaftAndHeat(helper: GameTestHelper) {
        val kiln = helper.placeKiln()
        val crank = helper.placePart(8, 11, Eln2Kinetic.HAND_CRANK_PART, FacingDirection.NORTH).cell() as HandCrankCell

        checkThat(kiln.cell.connections.contains(crank)) {
            "The shaft in front is not connected to the kiln"
        }

        helper.startSequence()
            .thenIdle(5)
            .thenExecute {
                kiln.checkStatus(ShaftDrivenReactionStatus.NoCharge)
                kiln.putInMagnetite()
            }
            .thenIdle(5)
            .thenExecute { kiln.checkStatus(ShaftDrivenReactionStatus.NotTurning) }
            .thenExecuteFor(20) { kiln.turnAtFullSpeed() }
            .thenExecute {
                kiln.checkStatus(ShaftDrivenReactionStatus.TooCold)
                kiln.heatTo(1150.0)
            }
            .thenExecuteFor(100) { kiln.turnAtFullSpeed() }
            .thenExecute {
                kiln.checkStatus(ShaftDrivenReactionStatus.Reacting)

                checkThat(kiln.progress in 0.07..0.09) {
                    "The progress after 5 seconds is ${kiln.progress}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 1500, batch = LONG_BATCH)
    @JvmStatic
    fun rotaryKilnRoastsMagnetite(helper: GameTestHelper) {
        val kiln = helper.placeKiln()

        kiln.putInMagnetite()

        helper.startSequence()
            .thenExecuteFor(1220) {
                kiln.turnAtFullSpeed()
                kiln.heatTo(1150.0)
            }
            .thenExecute {
                val inventory = kiln.inventory
                val product = inventory.getStackInSlot(ReactionInventory.OUTPUT)

                checkThat(product.`is`(Eln2Ingredients.VANADIUM_PENTOXIDE.get()) && product.count == 1) {
                    "The kiln made $product, ${kiln.status}, progress ${kiln.progress}"
                }

                checkThat(inventory.input.count == 8 && inventory.catalyst.count == 1) {
                    "${inventory.input} and ${inventory.catalyst} are left"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 3200, batch = LONG_BATCH)
    @JvmStatic
    fun fuelBurnerHeatsTheRotaryKiln(helper: GameTestHelper) {
        val kiln = helper.placeKiln()

        val burner = helper.placeCellBlock(
            POSITION.west(), Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get()
        ) as FuelBurnerBlockEntity

        checkThat(burner.cell.connections.contains(kiln.cell)) {
            "The burner does not reach the kiln"
        }

        burner.cell.graph.runSuspended {
            burner.cell.changeSetpoint(Quantity(1220.0, KELVIN))
            burner.cell.thermal.thermalBody.temperature = Quantity(800.0, KELVIN)
        }

        helper.startSequence()
            .thenExecuteFor(3000) {
                burner.tank.fill(FluidStack(Eln2ForgeFluids.HEAVY_OIL.get(), 100), IFluidHandler.FluidAction.EXECUTE)

                val temperature = !kiln.cell.temperature

                if (helper.tick % 400L == 0L) {
                    LOG.info("The kiln has $temperature K after ${helper.tick / 20} s")
                }

                checkThat(temperature < !kiln.options.breakdownTemperature) {
                    "The burner overheats the kiln to $temperature K"
                }
            }
            .thenExecute {
                checkThat(!kiln.cell.temperature in 1050.0..1250.0) {
                    "The kiln has ${kiln.cell.temperature.classify()} after 150 s"
                }
            }
            .thenSucceed()
    }
}
