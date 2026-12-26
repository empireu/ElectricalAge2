package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.phys.AABB
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.items.ItemStackHandler
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.MODID
import org.eln2.mc.common.content.AdvancedCoalBurnerBlockEntity
import org.eln2.mc.common.content.BucketElevatorBlockEntity
import org.eln2.mc.common.content.FurnaceBlockEntity
import org.eln2.mc.common.content.GasWellheadBlockEntity
import org.eln2.mc.common.content.PowerCellChargerBlockEntity
import org.eln2.mc.common.content.PumpjackBlockEntity
import org.eln2.mc.common.content.SprinklerBlockEntity
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.AlloyingSmelterBlockEntity
import org.eln2.mc.common.content.processing.BurnerBlockEntity
import org.eln2.mc.common.content.processing.CokeOvenMainBlockEntity
import org.eln2.mc.common.content.processing.ElectrolysisMainBlockEntity
import org.eln2.mc.common.content.processing.HydrogenReductionFurnaceBlockEntity
import org.eln2.mc.common.content.processing.LeadChamberBlockEntity
import org.eln2.mc.common.content.processing.SimpleProcessingMachineBlockEntity
import org.eln2.mc.common.content.processing.VulcanizingAutoclaveMainBlockEntity
import org.eln2.mc.common.recipes.foundation.OUTPUT_SLOT

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object MachineInventoryGameTests {
    private const val ALLOYING_OUTPUT_SLOT = 5
    private const val SEARCH_RADIUS = 6.0
    private const val MIN_MACHINE_COUNT = 18
    private const val MIN_FLUID_MACHINE_COUNT = 15
    private const val DELEGATE_RADIUS = 3.0
    private const val FILLED_AMOUNT = 100
    private const val DRAINED_AMOUNT = 10
    private val POSITION = arenaPosition(8, 8)

    private class Storage(val inventory: ItemStackHandler, val products: Set<Int> = emptySet())

    private fun storageOf(blockEntity: BlockEntity?): Storage? = when (blockEntity) {
        is SimpleProcessingMachineBlockEntity<*, *> -> Storage(blockEntity.inventoryHandler, setOf(OUTPUT_SLOT))
        is FurnaceBlockEntity -> Storage(blockEntity.inventoryHandler, setOf(OUTPUT_SLOT))
        is AlloyingSmelterBlockEntity -> Storage(blockEntity.inventoryHandler, setOf(ALLOYING_OUTPUT_SLOT))
        is BurnerBlockEntity -> Storage(blockEntity.inventoryHandler, setOf(blockEntity.inventoryHandler.outputSlot))
        is CokeOvenMainBlockEntity -> Storage(
            blockEntity.inventoryHandler, blockEntity.inventoryHandler.outputRange.toSet()
        )
        is HydrogenReductionFurnaceBlockEntity -> Storage(
            blockEntity.inventoryHandler, setOf(HydrogenReductionFurnaceBlockEntity.InventoryHandler.OUTPUT_SLOT)
        )
        is ElectrolysisMainBlockEntity -> Storage(
            blockEntity.inventoryHandlerLazy.resolve().get() as ItemStackHandler
        )
        is VulcanizingAutoclaveMainBlockEntity -> Storage(blockEntity.inventoryHandler)
        is PowerCellChargerBlockEntity -> Storage(blockEntity.inventoryHandler)
        is AdvancedCoalBurnerBlockEntity -> Storage(blockEntity.fuelHandler)
        is PumpjackBlockEntity -> Storage(blockEntity.casings)
        is GasWellheadBlockEntity -> Storage(blockEntity.casings)
        is SprinklerBlockEntity -> Storage(blockEntity.inventory)
        is BucketElevatorBlockEntity -> Storage(blockEntity.inventory)
        else -> null
    }

    private fun GameTestHelper.machines(): List<BlockItem> {
        val position = absolutePos(POSITION)

        return ForgeRegistries.ITEMS.values.filterIsInstance<BlockItem>()
            .filter { ForgeRegistries.ITEMS.getKey(it)?.namespace == MODID }
            .filter {
                val block = it.block as? EntityBlock

                storageOf(block?.newBlockEntity(position, it.block.defaultBlockState())) != null
            }
    }

    private fun GameTestHelper.itemsAroundMachine() = level.getEntitiesOfClass(
        ItemEntity::class.java, AABB(absolutePos(POSITION)).inflate(SEARCH_RADIUS)
    )

    private fun GameTestHelper.breakMachine() = level.destroyBlock(absolutePos(POSITION), false)

    private fun GameTestHelper.checkEveryMachine(check: (BlockEntity, Storage) -> String?) {
        val machines = machines()
        val problems = ArrayList<String>()
        var sequence = startSequence()

        machines.forEach { item ->
            sequence = sequence.thenExecuteAfter(1) {
                placeBigBlockFacingNorth(POSITION, item)

                val blockEntity = getBlockEntity(POSITION)
                val storage = storageOf(blockEntity)

                if (blockEntity == null || storage == null) {
                    problems.add("$item could not be placed")
                }
                else {
                    for (slot in 0 until storage.inventory.slots) {
                        storage.inventory.setStackInSlot(slot, ItemStack(Items.STICK, slot + 1))
                    }

                    check(blockEntity, storage)?.also {
                        problems.add("$item $it")
                    }
                }

                breakMachine()
                itemsAroundMachine().forEach { it.discard() }
            }
        }

        sequence
            .thenExecute {
                checkThat(machines.size >= MIN_MACHINE_COUNT) {
                    "Only ${machines.size} machines were checked"
                }

                checkThat(problems.isEmpty()) {
                    "${problems.size} problems in ${machines.size} machines: $problems"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun brokenMachinesDropTheirItems(helper: GameTestHelper) = helper.checkEveryMachine { _, storage ->
        val stored = (0 until storage.inventory.slots).sumOf { storage.inventory.getStackInSlot(it).count }

        helper.breakMachine()

        val dropped = helper.itemsAroundMachine().sumOf { it.item.count }

        if (dropped == stored) {
            null
        }
        else {
            "dropped $dropped of $stored items"
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun hoppersOnlyTakeProducts(helper: GameTestHelper) = helper.checkEveryMachine { blockEntity, storage ->
        val reachable = (Direction.entries + null)
            .mapNotNull { blockEntity.getCapability(ForgeCapabilities.ITEM_HANDLER, it).resolve().orElse(null) }
            .flatMap { handler -> (0 until handler.slots).map { handler.extractItem(it, 64, true).count - 1 } }
            .filter { it >= 0 }
            .toSet()

        if (reachable == storage.products) {
            null
        }
        else {
            "lets hoppers take from the slots $reachable instead of ${storage.products}"
        }
    }

    private fun GameTestHelper.fluidHandlersAroundMachine() = BlockPos.betweenClosedStream(
        AABB(absolutePos(POSITION)).inflate(DELEGATE_RADIUS)
    )
        .map { level.getBlockEntity(it) }
        .toList()
        .filterNotNull()
        .flatMap { blockEntity ->
            (Direction.entries + null).mapNotNull {
                blockEntity.getCapability(ForgeCapabilities.FLUID_HANDLER, it).resolve().orElse(null)
            }
        }
        .distinct()

    private fun GameTestHelper.findUnsavedTransfer(): String? {
        val chunk = level.getChunkAt(absolutePos(POSITION))

        fun isSaved(transfer: () -> Boolean): Boolean {
            chunk.isUnsaved = false

            return !transfer() || chunk.isUnsaved
        }

        fluidHandlersAroundMachine().forEach { handler ->
            val stack = ForgeRegistries.FLUIDS.values
                .filter { it.isSource(it.defaultFluidState()) }
                .map { FluidStack(it, FILLED_AMOUNT) }
                .firstOrNull { handler.fill(it, FluidAction.SIMULATE) > 0 }

            if (stack != null) {
                val expectedFill = handler.fill(stack, FluidAction.SIMULATE)
                var fill = 0

                val isFillSaved = isSaved {
                    fill = handler.fill(stack, FluidAction.EXECUTE)

                    (0 until handler.tanks).any { !handler.getFluidInTank(it).isEmpty }
                }

                if (fill != expectedFill) {
                    return "takes $fill mB of ${stack.displayName.string} instead of the promised $expectedFill mB"
                }

                if (!isFillSaved) {
                    return "does not save ${stack.displayName.string} that flows in"
                }
            }

            if (!isSaved { !handler.drain(DRAINED_AMOUNT, FluidAction.EXECUTE).isEmpty }) {
                return "does not save what flows out"
            }
        }

        return null
    }

    @GameTest(template = ARENA, timeoutTicks = 1000, batch = LONG_BATCH)
    @JvmStatic
    fun fluidTransfersMarkMachinesForSaving(helper: GameTestHelper) {
        val machines = ForgeRegistries.ITEMS.values.filterIsInstance<BlockItem>()
            .filter { ForgeRegistries.ITEMS.getKey(it)?.namespace == MODID && it.block is EntityBlock }
        val problems = ArrayList<String>()
        var filledMachines = 0
        var sequence = helper.startSequence()

        machines.forEach { item ->
            sequence = sequence.thenExecuteAfter(1) {
                helper.placeBigBlockFacingNorth(POSITION, item)

                if (helper.fluidHandlersAroundMachine().isNotEmpty()) {
                    filledMachines++
                    helper.findUnsavedTransfer()?.also { problems.add("$item $it") }
                }

                helper.breakMachine()
                helper.itemsAroundMachine().forEach { it.discard() }
            }
        }

        sequence
            .thenExecute {
                checkThat(filledMachines >= MIN_FLUID_MACHINE_COUNT) {
                    "Only $filledMachines machines with fluids were checked"
                }

                checkThat(problems.isEmpty()) {
                    "${problems.size} problems in $filledMachines machines: $problems"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun reactionMarksALeadChamberForSaving(helper: GameTestHelper) {
        helper.setBlock(POSITION, Eln2Processing.LEAD_CHAMBER_BLOCK.block.get())

        val chamber = helper.getBlockEntity(POSITION) as LeadChamberBlockEntity
        val chunk = helper.level.getChunkAt(helper.absolutePos(POSITION))

        chamber.tank.steam = 1000.0
        chamber.tank.sulfurDioxide = 1000.0
        chamber.tank.nitrogenDioxide = 4000.0
        chunk.isUnsaved = false
        chamber.simulation.transformationReaction()
        chamber.simulation.setChangedIfRequired()

        checkThat(chamber.tank.sulfuricAcid > 0.0) {
            "The chamber made no acid"
        }

        checkThat(chunk.isUnsaved) {
            "The acid is not saved"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun drainingALeadChamberKeepsTheFraction(helper: GameTestHelper) {
        val tank = LeadChamberBlockEntity.FluidHandler(1000.0) { }

        tank.sulfuricAcid = 2.5

        val drained = tank.drain(10, FluidAction.EXECUTE)

        checkThat(drained.amount == 2) {
            "The chamber gave ${drained.amount} mB of 2.5 mB"
        }

        checkClose(0.5, tank.sulfuricAcid, 1e-9, "Acid left")
        tank.drain(FluidStack(drained.fluid, 10), FluidAction.EXECUTE)
        checkClose(0.5, tank.sulfuricAcid, 1e-9, "Acid left after asking for acid")
        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun brokenMachinesInvalidateTheirItemHandlers(helper: GameTestHelper) = helper.checkEveryMachine { blockEntity, _ ->
        val handlers = (Direction.entries + null)
            .map { blockEntity.getCapability(ForgeCapabilities.ITEM_HANDLER, it) }
            .filter { it.isPresent }

        helper.breakMachine()

        if (handlers.none { it.isPresent }) {
            null
        }
        else {
            "keeps its item handler after it is broken"
        }
    }
}
