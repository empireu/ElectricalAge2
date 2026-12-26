package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.phys.AABB
import net.minecraft.world.entity.item.ItemEntity
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemHandlerHelper
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.classify
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.containers.ProgressContainerData
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.processing.ArcFurnaceBlockEntity
import org.eln2.mc.common.content.processing.ArcFurnaceCell
import org.eln2.mc.common.content.processing.ArcFurnaceInventory
import org.eln2.mc.common.content.processing.ArcFurnaceMenuData
import org.eln2.mc.common.content.processing.ArcFurnaceStatus
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object ArcFurnaceGameTests {
    private val POSITION = arenaPosition(8, 10)
    private const val OUTPUT = ArcFurnaceInventory.OUTPUT_SLOT

    private val OPTIONS get() = Eln2Processing.ARC_FURNACE_OPTIONS

    private fun GameTestHelper.placeFurnace(isHot: Boolean = true, hasElectrodes: Boolean = true): ArcFurnaceBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2Processing.ARC_FURNACE_BLOCK_ITEM.get())

        val furnace = getBlockEntity(POSITION) as? ArcFurnaceBlockEntity
            ?: gameTestFail("Could not place an arc furnace at $POSITION")

        if (hasElectrodes) {
            for (slot in ArcFurnaceInventory.ELECTRODE_SLOTS) {
                furnace.inventory.setStackInSlot(slot, ItemStack(Eln2Processing.GRAPHITE_ELECTRODE.get()))
            }
        }

        if (isHot) {
            furnace.cell.graph.runSuspended {
                furnace.cell.hearth.temperature = OPTIONS.workingTemperature
            }
        }

        return furnace
    }

    private fun GameTestHelper.connectSource(furnace: ArcFurnaceBlockEntity, potential: Double = 240.0) {
        val source = placePart(6, 10, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val positiveWire = placePart(7, 10, ELECTRICAL_WIRE_ITEM)
        val negativeWire = placePart(9, 10, ELECTRICAL_WIRE_ITEM)

        placePart(10, 10, GROUND_ITEM)

        listOf(positiveWire, negativeWire).forEach {
            checkThat(furnace.cell.connections.contains(it.cell())) {
                "The furnace is not connected to the wire at ${it.placement.position}"
            }
        }

        source.setSourcePotential(potential)
    }

    private fun ArcFurnaceBlockEntity.charge(vararg stacks: ItemStack) {
        stacks.forEachIndexed { index, stack -> inventory.setStackInSlot(index, stack) }
    }

    private fun ArcFurnaceBlockEntity.chargeSteel() = charge(
        ItemStack(Items.IRON_INGOT, 8),
        ItemStack(Eln2Ingredients.COKE.get())
    )

    private fun ArcFurnaceBlockEntity.checkOutput(item: Item, count: Int) {
        val stack = inventory.getStackInSlot(OUTPUT)

        checkThat(stack.`is`(item) && stack.count == count) {
            "The output is $stack instead of $count $item, status $status, progress ${cell.progress}, " +
                "power ${cell.inputPower.classify()}, temperature ${cell.hearth.temperature.classify()}"
        }
    }

    private fun ArcFurnaceBlockEntity.checkStatus(expected: ArcFurnaceStatus) {
        checkThat(status == expected) {
            "The status is $status instead of $expected"
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun arcFurnaceMakesSteel(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()

        helper.connectSource(furnace)
        furnace.chargeSteel()

        helper.startSequence()
            .thenExecuteAfter(150) {
                furnace.checkStatus(ArcFurnaceStatus.Melting)
                checkClose(30000.0, !furnace.cell.inputPower, 300.0, "Power while melting")
                checkClose(0.45, furnace.cell.progress, 0.06, "Progress after half the time")

                checkThat(furnace.inventory.getStackInSlot(0).count == 8) {
                    "The charge was used up before it was molten"
                }
            }
            .thenExecuteAfter(200) {
                furnace.checkOutput(Eln2Ingredients.STEEL_INGOT.get(), 8)
                furnace.checkStatus(ArcFurnaceStatus.NoCharge)

                checkThat(furnace.inventory.inputs.all { it.isEmpty }) {
                    "The charge is still there, ${furnace.inventory.inputs}"
                }

                checkClose(0.0, !furnace.cell.inputPower, 100.0, "Power without a charge")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun arcFurnaceNeverMeltsAnEmptyCharge(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()

        helper.connectSource(furnace)
        furnace.chargeSteel()

        helper.startSequence()
            .thenExecuteFor(350) {
                if (furnace.inventory.inputs.all { it.isEmpty }) {
                    furnace.checkStatus(ArcFurnaceStatus.NoCharge)
                }
            }
            .thenExecute {
                furnace.checkOutput(Eln2Ingredients.STEEL_INGOT.get(), 8)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun arcFurnaceHasToHeatUpFirst(helper: GameTestHelper) {
        val furnace = helper.placeFurnace(isHot = false)
        val initialTemperature = !furnace.cell.hearth.temperature

        helper.connectSource(furnace)
        furnace.chargeSteel()

        helper.startSequence()
            .thenExecuteAfter(100) {
                furnace.checkStatus(ArcFurnaceStatus.Heating)
                checkClose(110.0, !furnace.cell.hearth.temperature - initialTemperature, 12.0, "Temperature rise")
                checkClose(0.0, furnace.cell.progress, 1e-9, "Progress of a cold furnace")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun arcFurnaceGetsMoreOutOfOres(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()

        helper.connectSource(furnace)
        furnace.charge(ItemStack(Items.RAW_IRON, 5), ItemStack(Items.RAW_IRON, 5))

        helper.startSequence()
            .thenExecuteAfter(300) {
                furnace.checkOutput(Items.IRON_INGOT, 12)

                checkThat(furnace.inventory.inputs.sumOf { it.count } == 2) {
                    "The remaining ore is ${furnace.inventory.inputs}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun arcFurnaceMakesCalciumCarbide(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()

        helper.connectSource(furnace)
        furnace.charge(ItemStack(Items.DRIPSTONE_BLOCK, 8), ItemStack(Eln2Ingredients.COKE.get(), 5))

        helper.startSequence()
            .thenExecuteAfter(360) {
                furnace.checkOutput(Eln2Ingredients.CALCIUM_CARBIDE.get(), 8)

                checkThat(furnace.inventory.inputs.sumOf { it.count } == 1) {
                    "The remaining charge is ${furnace.inventory.inputs}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun arcFurnaceGetsMoreOutOfCrushedOres(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()

        helper.connectSource(furnace)
        furnace.charge(ItemStack(Eln2Ingredients.CRUSHED_COPPER_ORE.get(), 8))

        helper.startSequence()
            .thenExecuteAfter(300) {
                furnace.checkOutput(Items.COPPER_INGOT, 12)

                checkThat(furnace.inventory.inputs.all { it.isEmpty }) {
                    "The remaining ore is ${furnace.inventory.inputs}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun arcFurnaceNeedsElectrodesAndUsesThemUp(helper: GameTestHelper) {
        val furnace = helper.placeFurnace(hasElectrodes = false)

        helper.connectSource(furnace)
        furnace.chargeSteel()

        helper.startSequence()
            .thenExecuteAfter(10) {
                furnace.checkStatus(ArcFurnaceStatus.NoElectrodes)
                checkClose(0.0, !furnace.cell.inputPower, 100.0, "Power without electrodes")

                for (slot in ArcFurnaceInventory.ELECTRODE_SLOTS) {
                    furnace.inventory.setStackInSlot(slot, ItemStack(Eln2Processing.GRAPHITE_ELECTRODE.get()))
                }

                val tag = furnace.saveWithoutMetadata()

                tag.putDouble("electrodeWear", 0.998)
                furnace.load(tag)
            }
            .thenExecuteAfter(15) {
                checkThat(furnace.inventory.hasElectrodes) {
                    "An electrode burnt away too early"
                }

                checkClose(30000.0, !furnace.cell.inputPower, 300.0, "Power with electrodes")
            }
            .thenExecuteAfter(30) {
                val remaining = ArcFurnaceInventory.ELECTRODE_SLOTS.count {
                    !furnace.inventory.getStackInSlot(it).isEmpty
                }

                checkThat(remaining == 2) {
                    "There are $remaining electrodes left instead of 2"
                }

                furnace.checkStatus(ArcFurnaceStatus.NoElectrodes)

                checkThat(!furnace.cell.absorbedEnergy > 0.0) {
                    "The furnace lost its progress together with the electrode"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun arcFurnaceStopsWhenItsOutputIsFull(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()

        helper.connectSource(furnace)
        furnace.inventory.setStackInSlot(OUTPUT, ItemStack(Eln2Ingredients.STEEL_INGOT.get(), 60))
        furnace.chargeSteel()

        helper.startSequence()
            .thenExecuteAfter(20) {
                furnace.checkStatus(ArcFurnaceStatus.OutputFull)
                checkClose(0.0, !furnace.cell.inputPower, 100.0, "Power with a full output")
                furnace.inventory.extractItem(OUTPUT, 60, false)
            }
            .thenExecuteAfter(20) {
                furnace.checkStatus(ArcFurnaceStatus.Melting)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun signalSetsThePowerOfTheArcFurnace(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()
        val reference = helper.placePart(8, 11, Eln2Signal.SIGNAL_REFERENCE_PART)
        val referenceCell = reference.cellAs<SignalReferenceCell>()

        checkThat(furnace.cell.connections.contains(reference.cell())) {
            "The furnace is not connected to the signal"
        }

        helper.connectSource(furnace)
        furnace.chargeSteel()

        helper.startSequence()
            .thenExecuteAfter(20) {
                furnace.checkStatus(ArcFurnaceStatus.SwitchedOff)
                checkClose(0.0, !furnace.cell.inputPower, 100.0, "Power when switched off")
                furnace.cell.graph.runSuspended { referenceCell.value = 50.0 }
            }
            .thenExecuteAfter(20) {
                checkClose(15000.0, !furnace.cell.inputPower, 400.0, "Power at half the signal")
                furnace.checkStatus(ArcFurnaceStatus.Melting)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun machinesCanFillAndEmptyTheArcFurnace(helper: GameTestHelper) {
        val furnace = helper.placeFurnace(hasElectrodes = false)
        val vessel = helper.getBlockEntity(POSITION.offset(1, 1, -3))
            ?: gameTestFail("There is no block entity in the vessel")

        val handler: IItemHandler = vessel.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().orElse(null)
            ?: gameTestFail("The vessel does not accept items")

        fun insert(stack: ItemStack) = ItemHandlerHelper.insertItem(handler, stack, false).count

        checkThat(insert(ItemStack(Items.IRON_INGOT, 64)) == 0) { "The furnace does not accept iron" }
        checkThat(insert(ItemStack(Items.IRON_INGOT, 64)) == 64) { "Iron filled more than one slot" }
        checkThat(insert(ItemStack(Eln2Ingredients.COKE.get(), 4)) == 0) { "The furnace does not accept coke" }
        checkThat(insert(ItemStack(Items.DIRT, 4)) == 4) { "The furnace accepts dirt" }

        repeat(3) {
            checkThat(insert(ItemStack(Eln2Processing.GRAPHITE_ELECTRODE.get())) == 0) {
                "The furnace does not accept electrode number $it"
            }
        }

        checkThat(insert(ItemStack(Eln2Processing.GRAPHITE_ELECTRODE.get())) == 1) {
            "The furnace accepts a fourth electrode"
        }

        checkThat(furnace.inventory.hasElectrodes) { "The electrodes are missing" }

        val isAnythingExtracted = (0 until handler.slots).any { !handler.extractItem(it, 64, true).isEmpty }

        checkThat(!isAnythingExtracted) { "The charge can be extracted" }
        furnace.inventory.setStackInSlot(OUTPUT, ItemStack(Eln2Ingredients.STEEL_INGOT.get(), 8))

        checkThat(handler.extractItem(OUTPUT, 64, false).count == 8) { "The product cannot be extracted" }
        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun arcFurnaceKeepsAMeltWhenSavedButNotWhenTheChargeChanges(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()

        helper.connectSource(furnace)
        furnace.chargeSteel()

        helper.startSequence()
            .thenExecuteAfter(60) {
                val absorbedEnergy = !furnace.cell.absorbedEnergy
                val tag = furnace.cell.graph.runSuspended { furnace.cell.graph.toNbt() }
                val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
                val cell = restored.getCellByLocator(furnace.cell.locator) as ArcFurnaceCell

                checkThat(absorbedEnergy > 50000.0) { "The furnace only absorbed $absorbedEnergy J" }
                checkClose(absorbedEnergy, !cell.absorbedEnergy, 1000.0, "Restored melt")
                checkClose(!furnace.cell.hearth.temperature, !cell.hearth.temperature, 5.0, "Restored temperature")

                furnace.load(furnace.saveWithoutMetadata())
            }
            .thenExecuteAfter(5) {
                checkThat(furnace.cell.progress > 0.1) {
                    "The melt was discarded after loading, the progress is ${furnace.cell.progress}"
                }

                furnace.inventory.setStackInSlot(1, ItemStack.EMPTY)
            }
            .thenExecuteAfter(5) {
                furnace.checkStatus(ArcFurnaceStatus.NoCharge)
                checkClose(0.0, !furnace.cell.absorbedEnergy, 1e-9, "Energy of a removed charge")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun arcFurnaceDropsItsContents(helper: GameTestHelper) {
        val furnace = helper.placeFurnace()

        furnace.chargeSteel()
        helper.level.destroyBlock(helper.absolutePos(POSITION.offset(0, 1, -2)), false)

        val drops = helper.level.getEntitiesOfClass(
            ItemEntity::class.java,
            AABB(helper.absolutePos(POSITION)).inflate(5.0)
        ).map { it.item }

        fun count(item: Item) = drops.filter { it.`is`(item) }.sumOf { it.count }

        checkThat(count(Items.IRON_INGOT) == 8 && count(Eln2Processing.GRAPHITE_ELECTRODE.get()) == 3) {
            "The furnace dropped $drops"
        }

        val remains = BlockPos.betweenClosedStream(POSITION.offset(-1, 0, -3), POSITION.offset(1, 2, 0))
            .filter { !helper.getBlockState(it).isAir }
            .count()

        checkThat(remains == 0L) { "There are $remains blocks left of the furnace" }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun menuDataSurvivesTheNetwork(helper: GameTestHelper) {
        fun transmit(value: Int) = value.toShort().toInt()

        for (progress in listOf(0.0, 0.25, 0.5, 0.99, 1.0)) {
            val sent = ProgressContainerData().also { it.progress = progress.toFloat() }
            val received = ProgressContainerData().also { it.set(0, transmit(sent.get(0))) }

            checkClose(progress, received.progress.toDouble(), 1e-3, "Received progress")
        }

        val sent = ArcFurnaceMenuData().also {
            it.temperature = Quantity(1500.0, CELSIUS)
            it.progress = 1.0
            it.electrodeWear = 0.75
            it.status = ArcFurnaceStatus.Melting
        }

        val received = ArcFurnaceMenuData().also {
            for (index in 0 until it.count) {
                it.set(index, transmit(sent.get(index)))
            }
        }

        checkClose(1773.0, !received.temperature, 1.0, "Received temperature")
        checkClose(1.0, received.progress, 1e-3, "Received progress")
        checkClose(0.75, received.electrodeWear, 1e-3, "Received wear")
        checkThat(received.status == ArcFurnaceStatus.Melting) { "The received status is ${received.status}" }
        helper.succeed()
    }
}
