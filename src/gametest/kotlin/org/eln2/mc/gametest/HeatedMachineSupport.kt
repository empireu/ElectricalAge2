package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.classify
import org.eln2.mc.common.content.processing.HeatedReactionBlockEntity
import org.eln2.mc.common.content.processing.HeatedReactionStatus
import org.eln2.mc.common.content.processing.ReactionInventory
import org.eln2.mc.mathematics.FacingDirection

private const val MACHINE_ROW = 8

/**
 * Places a machine that is one block wide at its power terminals, between a voltage source and the ground.
 * */
fun GameTestHelper.placeHeatedMachine(item: Item, x: Int, potential: Double): HeatedReactionBlockEntity {
    val position = arenaPosition(x, MACHINE_ROW)

    placeBigBlockFacingNorth(position, item)

    val source = placePart(x - 2, MACHINE_ROW, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

    placePart(x - 1, MACHINE_ROW, ELECTRICAL_WIRE_ITEM)
    placePart(x + 1, MACHINE_ROW, ELECTRICAL_WIRE_ITEM)
    placePart(x + 2, MACHINE_ROW, GROUND_ITEM)
    source.setSourcePotential(potential)

    return getBlockEntity(position) as? HeatedReactionBlockEntity
        ?: gameTestFail("Could not place $item")
}

fun HeatedReactionBlockEntity.putIn(slot: Int, stack: ItemStack) {
    val rest = inventory.insertItem(slot, stack, false)

    checkThat(rest.isEmpty) {
        "$rest does not fit"
    }
}

fun HeatedReactionBlockEntity.fillWith(fluid: Fluid, amount: Int) {
    val filled = tanks.pipeHandler.fill(FluidStack(fluid, amount), IFluidHandler.FluidAction.EXECUTE)

    checkThat(filled == amount) {
        "Only $filled mB of $amount mB fit"
    }
}

fun HeatedReactionBlockEntity.heatTo(kelvin: Double) = cell.graph.runSuspended {
    cell.temperature = Quantity(kelvin, KELVIN)
}

/**
 * A whole batch takes minutes, so the test starts close to its end.
 * */
fun HeatedReactionBlockEntity.skipTo(progress: Double) {
    val tag = saveWithoutMetadata()

    tag.putDouble("progress", progress)
    load(tag)
}

fun HeatedReactionBlockEntity.checkStatus(expected: HeatedReactionStatus) {
    checkThat(status == expected) {
        "The status is $status instead of $expected at ${cell.temperature.classify()}, progress $progress"
    }
}

fun HeatedReactionBlockEntity.checkOutput(item: Item, count: Int) {
    val product = inventory.getStackInSlot(ReactionInventory.OUTPUT)

    checkThat(product.`is`(item) && product.count == count) {
        "The machine made $product, $status at ${cell.temperature.classify()}, progress $progress"
    }
}
