package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2HeatingElements
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.processing.HydrogenReductionFurnaceBlockEntity
import org.eln2.mc.common.content.processing.VulcanizingAutoclaveMainBlockEntity

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object HeatedProcessingGameTests {
    private const val DOOR_TICKS = 85
    private const val VULCANIZING_TEMPERATURE = 420.0
    private const val ROOM_TEMPERATURE = 300.0
    private const val REDUCTION_TEMPERATURE = 1150.0
    private val POSITION = arenaPosition(8, 8)

    private fun VulcanizingAutoclaveMainBlockEntity.hold(kelvin: Double) = cell.graph.runSuspended {
        cell.heatPort.thermalWire.thermalBody.temperature = Quantity(kelvin, KELVIN)
    }

    private fun GameTestHelper.turnDoor(autoclave: VulcanizingAutoclaveMainBlockEntity) {
        val position = absolutePos(POSITION)
        val hit = BlockHitResult(Vec3.atCenterOf(position), Direction.UP, position, false)
        val context = UseOnContext(makeMockPlayer(), InteractionHand.MAIN_HAND, hit)

        autoclave.applyWrench(Eln2Tools.WRENCH.get(), context)
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun coldAutoclaveStopsWorking(helper: GameTestHelper) {
        helper.placeBigBlockFacingNorth(POSITION, Eln2Processing.VULCANIZING_AUTOCLAVE_BLOCK_ITEM.get())

        val autoclave = helper.getBlockEntity(POSITION) as VulcanizingAutoclaveMainBlockEntity
        val player = helper.makeMockPlayer()

        helper.startSequence()
            .thenExecuteAfter(2) { helper.turnDoor(autoclave) }
            .thenExecuteAfter(DOOR_TICKS) {
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Ingredients.RUBBER_COMPOUND.get()))
                autoclave.onUseByPlayer(player)
                helper.turnDoor(autoclave)
            }
            .thenIdle(DOOR_TICKS)
            .thenExecuteFor(10) { autoclave.hold(VULCANIZING_TEMPERATURE) }
            .thenExecute {
                checkThat(autoclave.cell.isOperating) {
                    "The hot autoclave does not work"
                }
            }
            .thenExecuteFor(5) { autoclave.hold(ROOM_TEMPERATURE) }
            .thenExecute {
                checkThat(!autoclave.cell.isOperating) {
                    "The autoclave still works after it went cold"
                }
            }
            .thenExecuteFor(5) { autoclave.hold(VULCANIZING_TEMPERATURE) }
            .thenExecute {
                checkThat(autoclave.cell.isOperating) {
                    "The autoclave does not continue after it is hot again"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun nichromeElementHoldsTheGridVoltage(helper: GameTestHelper) {
        val furnace = helper.placeCellBlock(
            POSITION, Eln2Processing.HYDROGEN_REDUCTION_FURNACE_BLOCK.block.get()
        ) as HydrogenReductionFurnaceBlockEntity

        val element = Eln2HeatingElements.NICHROME_HEATING_ELEMENT.get()
        val leakage = !furnace.cell.leakageParameters.conductance

        fun balance(potential: Double, temperature: Double) =
            potential * potential / element.resistanceAt(Quantity(temperature, KELVIN)) -
                leakage * (temperature - !STANDARD_TEMPERATURE)

        checkThat(balance(240.0, 1173.0) > 0.0) { "The furnace does not reach its best temperature at 240 V" }

        checkThat(balance(255.0, !element.maxTemperature) < 0.0) { "The element burns out at 255 V" }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun hydrogenFurnaceOnlyTakesProcessHeatWithHydrogen(helper: GameTestHelper) {
        val furnace = helper.placeCellBlock(
            POSITION, Eln2Processing.HYDROGEN_REDUCTION_FURNACE_BLOCK.block.get()
        ) as HydrogenReductionFurnaceBlockEntity

        furnace.inventoryHandler.setStackInSlot(
            0, ItemStack(Eln2Ingredients.FILAMENT_SHAPED_TUNGSTEN_TRIOXIDE_PASTE.get())
        )

        fun hold() = furnace.cell.graph.runSuspended {
            furnace.cell.thermalBody.temperature = Quantity(REDUCTION_TEMPERATURE, KELVIN)
        }

        helper.startSequence()
            .thenExecuteFor(5) { hold() }
            .thenExecute {
                checkClose(0.0, furnace.cell.processMaxPower, 0.0, "Process power without hydrogen")
                furnace.tank.hydrogen = 500.0
            }
            .thenExecuteFor(5) { hold() }
            .thenExecute {
                checkThat(furnace.cell.processMaxPower > 0.0 && furnace.tank.hydrogen < 500.0) {
                    "The process takes ${furnace.cell.processMaxPower} W with ${furnace.tank.hydrogen} mB of hydrogen"
                }
            }
            .thenSucceed()
    }
}
