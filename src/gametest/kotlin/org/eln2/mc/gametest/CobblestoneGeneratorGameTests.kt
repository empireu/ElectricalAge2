package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.HandCrankCell
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.CobblestoneGeneratorBlockEntity
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object CobblestoneGeneratorGameTests {
    private const val MOTOR_POTENTIAL = 50.0
    private const val WARM_UP_TICKS = 100L
    private const val MEASURED_SECONDS = 8

    private val POSITION = arenaPosition(8, 8)

    private fun GameTestHelper.placeGenerator(machine: Eln2Processing.ProcessingMachineRegistryItem) =
        placeCellBlock(POSITION, machine.blockAndItem.block.get()) as? CobblestoneGeneratorBlockEntity<*>
            ?: gameTestFail("There is no cobblestone generator")

    private fun GameTestHelper.placeElectricGenerator(): CobblestoneGeneratorBlockEntity<*> {
        val generator = placeGenerator(Eln2Processing.COBBLESTONE_GENERATOR_BRUSHED_DC_MOTOR)
        val source = placePart(POSITION.x - 2, POSITION.z, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

        placePart(POSITION.x - 1, POSITION.z, ELECTRICAL_WIRE_ITEM)
        placePart(POSITION.x + 1, POSITION.z, ELECTRICAL_WIRE_ITEM)
        placePart(POSITION.x + 2, POSITION.z, GROUND_ITEM)
        source.setSourcePotential(MOTOR_POTENTIAL)

        return generator
    }

    private fun CobblestoneGeneratorBlockEntity<*>.stones() =
        inventory.getStackInSlot(CobblestoneGeneratorBlockEntity.OUTPUT_SLOT).count

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun motorDrillsAboutOneStonePerSecond(helper: GameTestHelper) {
        val generator = helper.placeElectricGenerator()
        var stonesBefore = 0

        helper.startSequence()
            .thenExecuteAfter(WARM_UP_TICKS.toInt()) {
                stonesBefore = generator.stones()
            }
            .thenExecuteAfter(MEASURED_SECONDS * 20) {
                val rate = (generator.stones() - stonesBefore) / MEASURED_SECONDS.toDouble()

                checkClose(1.0, rate, 0.3, "Stones per second")

                checkThat(generator.inventory.getStackInSlot(0).`is`(Items.COBBLESTONE)) {
                    "The generator made ${generator.inventory.getStackInSlot(0)}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun handCrankTurnsTheKineticGenerator(helper: GameTestHelper) {
        val generator = helper.placeGenerator(Eln2Processing.COBBLESTONE_GENERATOR_PRIMITIVE_KINETIC)
        val crank = helper.placePart(POSITION.x - 1, POSITION.z, Eln2Kinetic.HAND_CRANK_PART, FacingDirection.EAST)
        val outlet = POSITION.relative(generator.blockState.getValue(HorizontalDirectionalBlock.FACING))

        helper.setBlock(outlet, Blocks.BARREL)

        helper.startSequence()
            .thenExecuteFor(160) {
                crank.cellAs<HandCrankCell>().push(false)
            }
            .thenExecute {
                val barrel = helper.getBlockEntity(outlet)!!
                    .getCapability(ForgeCapabilities.ITEM_HANDLER)
                    .resolve()
                    .get()

                checkThat(barrel.getStackInSlot(0).`is`(Items.COBBLESTONE)) {
                    "The barrel holds ${barrel.getStackInSlot(0)}, the generator ${generator.stones()} stones"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun fullGeneratorStopsAndTakesNothing(helper: GameTestHelper) {
        val generator = helper.placeElectricGenerator()
        val almostFull = Items.COBBLESTONE.maxStackSize - 1

        generator.inventory.setStackInSlot(0, ItemStack(Items.COBBLESTONE, almostFull))

        val offered = ItemStack(Items.COBBLESTONE)

        checkThat(generator.inventory.insertItem(0, offered, false).count == offered.count) {
            "The generator takes items"
        }

        helper.startSequence()
            .thenExecuteAfter(WARM_UP_TICKS.toInt()) {
                checkThat(generator.stones() == Items.COBBLESTONE.maxStackSize) {
                    "The generator holds ${generator.stones()} stones"
                }

                checkThat(!generator.cell.isActive) {
                    "The full generator still runs"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun unloadedGeneratorUsesNoPower(helper: GameTestHelper) {
        val generator = helper.placeElectricGenerator()

        helper.startSequence()
            .thenExecuteAfter(20) {
                val cell = generator.cell

                checkThat(cell.isActive) {
                    "The generator does not run"
                }

                cell.onContainerUnloading()

                checkThat(!cell.isActive) {
                    "The generator goes on after its chunk unloads"
                }
            }
            .thenSucceed()
    }
}
