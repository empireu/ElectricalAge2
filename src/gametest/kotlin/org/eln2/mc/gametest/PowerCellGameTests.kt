package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.Quantity
import org.eln2.mc.JOULES_PER_FE
import org.eln2.mc.MODID
import org.eln2.mc.common.content.PowerCellChargerBlockEntity
import org.eln2.mc.common.content.PowerCellItem
import org.eln2.mc.common.content.modules.Eln2InventoryPower

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object PowerCellGameTests {
    private const val TOLERANCE = 1e-6
    private val POSITION = arenaPosition(8, 8)
    private val POWER_CELL: PowerCellItem get() = Eln2InventoryPower.LEAD_ACID_POWER_CELL.get()
    private val CAPACITY get() = !POWER_CELL.powerCellModel.energyCapacity
    private val EFFICIENCY get() = POWER_CELL.powerCellModel.efficiency

    private fun powerCell(energy: Double) = ItemStack(POWER_CELL).also {
        POWER_CELL.setEnergy(it, Quantity(energy, JOULE))
    }

    private fun GameTestHelper.placeCharger() = placeCellBlock(
        POSITION, Eln2InventoryPower.POWER_CELL_CHARGER_BLOCK.block.get()
    ) as PowerCellChargerBlockEntity

    @GameTest(template = ARENA)
    @JvmStatic
    fun lastDrawFromAPowerCellPaysTheLosses(helper: GameTestHelper) {
        val stack = powerCell(1.0)
        val delivered = POWER_CELL.drawEnergy(stack, Quantity(5.0, JOULE))

        checkClose(EFFICIENCY, !delivered, TOLERANCE, "Energy from a cell with 1 J")
        checkClose(0.0, !POWER_CELL.getEnergy(stack), TOLERANCE, "Energy left in the cell")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun powerCellCanBeChargedCompletely(helper: GameTestHelper) {
        val stack = powerCell(CAPACITY - 1.0)
        val accepted = POWER_CELL.chargeEnergy(stack, Quantity(5.0, JOULE))

        checkClose(1.0 / EFFICIENCY, !accepted, TOLERANCE, "Energy taken for the last 1 J")
        checkClose(CAPACITY, !POWER_CELL.getEnergy(stack), TOLERANCE, "Energy in the charged cell")
        helper.succeed()
    }

    private fun forgeStorage(stack: ItemStack) = POWER_CELL.getStorage(stack)
        ?: gameTestFail("The power cell has no energy storage")

    @GameTest(template = ARENA)
    @JvmStatic
    fun otherModsDischargeAPowerCellInWholeFe(helper: GameTestHelper) {
        val stack = powerCell(5.0)
        val storage = forgeStorage(stack)

        checkThat(storage.maxEnergyStored == 288000) { "A full power cell has ${storage.maxEnergyStored} FE" }
        checkThat(storage.extractEnergy(100, true) == 1) { "5 J are offered as ${storage.extractEnergy(100, true)} FE" }
        checkClose(5.0, !POWER_CELL.getEnergy(stack), TOLERANCE, "Energy after a simulated draw")
        checkThat(storage.extractEnergy(100, false) == 1) { "The power cell did not give 1 FE" }
        checkClose(5.0 - JOULES_PER_FE / EFFICIENCY, !POWER_CELL.getEnergy(stack), TOLERANCE, "Energy left in the cell")
        checkThat(storage.extractEnergy(100, false) == 0) { "The power cell gave FE that it doesn't have" }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun otherModsDischargeAPowerCellAtItsRatedPower(helper: GameTestHelper) {
        val storage = forgeStorage(powerCell(CAPACITY))
        val extracted = List(3) { storage.extractEnergy(3, false) }

        checkThat(extracted == listOf(3, 1, 0)) { "The power cell gave $extracted FE in one tick" }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun otherModsChargeAPowerCellCompletely(helper: GameTestHelper) {
        val stack = powerCell(CAPACITY - 3.0)
        val storage = forgeStorage(stack)

        checkThat(storage.energyStored < storage.maxEnergyStored) { "The power cell is full already" }

        val received = List(2) { storage.receiveEnergy(100, false) }
        val paid = received.sum() * JOULES_PER_FE

        checkThat(paid >= 3.0 / EFFICIENCY) { "3 J were stored for only $paid J" }
        checkClose(CAPACITY, !POWER_CELL.getEnergy(stack), TOLERANCE, "Energy in the charged cell")

        checkThat(storage.energyStored == storage.maxEnergyStored) {
            "The charged cell shows ${storage.energyStored} of ${storage.maxEnergyStored} FE"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun chargerForgetsEnergyWithoutACellToCharge(helper: GameTestHelper) {
        val charger = helper.placeCharger()

        fun setPendingEnergy() = charger.cell.graph.runSuspended {
            charger.cell.pendingChargeEnergy = 3.0
        }

        fun checkPendingEnergy(label: String) = checkClose(
            0.0, charger.cell.graph.runSuspended { charger.cell.pendingChargeEnergy }, TOLERANCE, label
        )

        setPendingEnergy()

        helper.startSequence()
            .thenExecuteAfter(3) {
                checkPendingEnergy("Pending energy of an empty charger")
                charger.inventoryHandler.setStackInSlot(0, powerCell(CAPACITY))
                setPendingEnergy()
            }
            .thenExecuteAfter(3) {
                checkPendingEnergy("Pending energy with a full cell")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun hoppersOnlyTakeFullPowerCells(helper: GameTestHelper) {
        val charger = helper.placeCharger()
        val handler = charger.getCapability(ForgeCapabilities.ITEM_HANDLER, null).resolve().get()

        charger.inventoryHandler.setStackInSlot(0, powerCell(CAPACITY / 2.0))

        checkThat(handler.extractItem(0, 1, true).isEmpty) {
            "A hopper can take a power cell that is still charging"
        }

        charger.inventoryHandler.setStackInSlot(0, powerCell(CAPACITY))

        checkThat(!handler.extractItem(0, 1, true).isEmpty) {
            "A hopper can't take a full power cell"
        }

        helper.succeed()
    }
}
