package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.items.ItemHandlerHelper
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.AlloyingRecipe
import org.eln2.mc.common.content.processing.ChargeInventory
import org.eln2.mc.common.content.processing.ChargeItemHandler
import org.eln2.mc.common.content.processing.HeavyAssemblyStationBlockEntity
import org.eln2.mc.common.content.processing.HeavyAssemblyStationStatus
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object HeavyAssemblyStationGameTests {
    private val POSITION = arenaPosition(8, 9)

    private val OPTIONS get() = Eln2Processing.HEAVY_ASSEMBLY_STATION_OPTIONS
    private val STEEL_FRAME get() = Eln2Ingredients.STEEL_FRAME.get()
    private val PRESSURE_VESSEL get() = Eln2Ingredients.PRESSURE_VESSEL.get()

    private fun GameTestHelper.placeStation(): HeavyAssemblyStationBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2Processing.HEAVY_ASSEMBLY_STATION_BLOCK_ITEM.get())

        val station = getBlockEntity(POSITION) as? HeavyAssemblyStationBlockEntity
            ?: gameTestFail("Could not place a heavy assembly station at $POSITION")

        val source = placePart(6, 9, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val wire = placePart(7, 9, ELECTRICAL_WIRE_ITEM)

        placePart(9, 9, ELECTRICAL_WIRE_ITEM)
        placePart(10, 9, GROUND_ITEM)

        checkThat(station.cell.connections.contains(wire.cell())) {
            "The station is not connected to the wire"
        }

        source.setSourcePotential(240.0)

        return station
    }

    private fun GameTestHelper.insert(item: Item, count: Int): Int {
        val port = getBlockEntity(POSITION.north().west())
            ?: gameTestFail("The table has no port")

        val handler = port.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.WEST).resolve().get()

        return ItemHandlerHelper.insertItemStacked(handler, ItemStack(item, count), false).count
    }

    private fun GameTestHelper.jobFor(product: Item): AlloyingRecipe =
        HeavyAssemblyStationBlockEntity.jobs(level).firstOrNull { it.output.`is`(product) }
            ?: gameTestFail("There is no welding recipe for $product")

    private fun HeavyAssemblyStationBlockEntity.select(job: AlloyingRecipe) {
        checkThat(selectJob(HeavyAssemblyStationBlockEntity.jobs(level!!).indexOf(job))) {
            "The station refused ${job.recipeId}"
        }
    }

    private fun HeavyAssemblyStationBlockEntity.checkStatus(expected: HeavyAssemblyStationStatus) {
        checkThat(status == expected) {
            "The status is $status instead of $expected, progress ${cell.progress}"
        }
    }

    private val HeavyAssemblyStationBlockEntity.product get() = inventory.getStackInSlot(inventory.outputSlot)

    @GameTest(template = ARENA)
    @JvmStatic
    fun weldingGivesTheEmptyBucketBack(helper: GameTestHelper) {
        val engine = Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get()
        val inventory = ChargeInventory(HeavyAssemblyStationBlockEntity.INPUT_COUNT) { }
        val job = helper.jobFor(engine)

        job.inputItems.requirements.forEachIndexed { slot, requirement ->
            val option = requirement.options.first()

            inventory.setStackInSlot(
                slot, option.ingredient.items.first().copyWithCount(requirement.requiredValue / option.value)
            )
        }

        checkThat(inventory.hasMaterials(job)) {
            "The materials of the diesel engine are not complete, ${inventory.inputs}"
        }

        val leftovers = inventory.convert(job)
        val remaining = inventory.inputs.filter { !it.isEmpty }

        checkThat(leftovers.isEmpty() && remaining.size == 1 && remaining.first().`is`(Items.BUCKET)) {
            "Expected only an empty bucket, got $remaining and $leftovers"
        }

        checkThat(inventory.getStackInSlot(inventory.outputSlot).`is`(engine)) {
            "There is no engine"
        }

        val pipe = ChargeItemHandler(inventory) {
            ChargeItemHandler.isIngredient(helper.level, Eln2Processing.WELDING_RECIPE, it)
        }

        checkThat(inventory.inputSlots.any { pipe.extractItem(it, 1, false).`is`(Items.BUCKET) }) {
            "A pipe can not take the bucket out"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, batch = LONG_BATCH, timeoutTicks = 1600)
    @JvmStatic
    fun stationWeldsAFrameAndUsesUpRods(helper: GameTestHelper) {
        val station = helper.placeStation()
        val job = helper.jobFor(STEEL_FRAME)
        val rodCount = OPTIONS.rodsNeeded(job) + 1

        checkThat(helper.insert(Eln2Ingredients.STEEL_TUBE.get(), 8) == 8) {
            "The station took parts without a job"
        }

        station.select(job)

        helper.startSequence()
            .thenExecuteAfter(5) {
                val left = helper.insert(Eln2Ingredients.STEEL_TUBE.get(), 8) +
                    helper.insert(Eln2Ingredients.STEEL_PLATE.get(), 4)

                checkThat(left == 0) {
                    "The station left $left parts"
                }
            }
            .thenExecuteAfter(5) {
                station.checkStatus(HeavyAssemblyStationStatus.NoRods)
                checkClose(0.0, !station.cell.inputPower, 1.0, "Power without rods")
                helper.insert(Eln2Processing.WELDING_ROD.get(), rodCount)
            }
            .thenExecuteAfter(20) {
                station.checkStatus(HeavyAssemblyStationStatus.Welding)
                checkClose(!OPTIONS.load.ratedPower, !station.cell.inputPower, 60.0, "Power while welding")
            }
            .thenExecuteAfter(job.duration + 20) {
                checkThat(station.product.`is`(STEEL_FRAME) && station.product.count == job.output.count) {
                    "The output is ${station.product}, progress ${station.cell.progress}"
                }

                checkThat(station.inventory.inputs.all { it.isEmpty }) {
                    "The parts left are ${station.inventory.inputs}"
                }

                val rodsLeft = station.rods.getStackInSlot(0).count

                checkThat(rodsLeft in 1..2) {
                    "$rodsLeft of $rodCount rods are left"
                }

                station.checkStatus(HeavyAssemblyStationStatus.MissingParts)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun stationStartsOverWithAnotherJob(helper: GameTestHelper) {
        val station = helper.placeStation()

        station.select(helper.jobFor(STEEL_FRAME))
        helper.insert(Eln2Ingredients.STEEL_TUBE.get(), 9)
        helper.insert(Eln2Ingredients.STEEL_PLATE.get(), 10)
        helper.insert(Eln2Processing.WELDING_ROD.get(), 8)

        helper.startSequence()
            .thenExecuteAfter(40) {
                station.checkStatus(HeavyAssemblyStationStatus.Welding)

                checkThat(station.cell.progress > 0.0) {
                    "The station did not weld"
                }

                station.select(helper.jobFor(PRESSURE_VESSEL))

                checkThat(station.cell.progress == 0.0) {
                    "The new job starts with ${station.cell.progress}"
                }
            }
            .thenExecuteAfter(20) {
                station.checkStatus(HeavyAssemblyStationStatus.Welding)

                checkThat(station.job?.output?.`is`(PRESSURE_VESSEL) == true) {
                    "The job is ${station.job?.recipeId}"
                }
            }
            .thenSucceed()
    }
}
