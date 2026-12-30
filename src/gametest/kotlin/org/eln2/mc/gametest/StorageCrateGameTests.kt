package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.chat.Component
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.StorageCrateBlock
import org.eln2.mc.common.content.StorageCrateBlockEntity
import org.eln2.mc.common.content.StorageCrateBlockItem
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Storage

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object StorageCrateGameTests {
    @GameTest(template = ARENA)
    @JvmStatic
    fun cratesHaveExpectedSlotsAndBlastResistance(helper: GameTestHelper) {
        val bronze = Eln2Storage.BRONZE_CRATE_BLOCK.get()
        val steel = Eln2Storage.STEEL_CABINET_BLOCK.get()

        checkThat(bronze.options.slotCount == 36) { "Bronze crate has ${bronze.options.slotCount} slots" }
        checkThat(steel.options.slotCount == 54) { "Steel cabinet has ${steel.options.slotCount} slots" }
        checkThat(steel.explosionResistance >= 1000.0f) { "Steel cabinet blast resistance is ${steel.explosionResistance}" }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun crateRetainsContentsAndStacksCorrectly(helper: GameTestHelper) {
        val pos = arenaPosition(6, 6)
        helper.setBlock(pos, Eln2Storage.BRONZE_CRATE_BLOCK.get())

        val blockEntity = helper.getBlockEntity(pos) as StorageCrateBlockEntity
        val emptyStack = ItemStack(Eln2Storage.BRONZE_CRATE_ITEM.get())

        checkThat(emptyStack.maxStackSize == 64) { "Empty crate maxStackSize is ${emptyStack.maxStackSize}" }

        blockEntity.inventory.setStackInSlot(0, ItemStack(Eln2Ingredients.BRONZE_INGOT.get(), 17))
        blockEntity.inventory.setStackInSlot(35, ItemStack(Items.COPPER_INGOT, 42))
        blockEntity.setCustomName(Component.literal("Parts Bin"))

        val dropped = ItemStack(Eln2Storage.BRONZE_CRATE_ITEM.get())
        blockEntity.writeToItemStack(dropped)

        checkThat(dropped.maxStackSize == 1) { "Filled crate maxStackSize is ${dropped.maxStackSize}" }
        checkThat(StorageCrateBlockItem.hasStoredItems(dropped)) { "Filled crate reports no stored items" }

        val targetPos = arenaPosition(8, 6)
        helper.setBlock(targetPos, Eln2Storage.BRONZE_CRATE_BLOCK.get())
        val restored = helper.getBlockEntity(targetPos) as StorageCrateBlockEntity
        restored.readFromItemStack(dropped)

        checkThat(restored.inventory.getStackInSlot(0).count == 17) { "Slot 0 count lost" }
        checkThat(restored.inventory.getStackInSlot(35).count == 42) { "Slot 35 count lost" }
        checkThat(restored.countFilledSlots() == 2) { "Expected 2 filled slots, got ${restored.countFilledSlots()}" }

        val emptied = ItemStack(Eln2Storage.BRONZE_CRATE_ITEM.get())
        restored.inventory.setStackInSlot(0, ItemStack.EMPTY)
        restored.inventory.setStackInSlot(35, ItemStack.EMPTY)
        restored.writeToItemStack(emptied)

        checkThat(emptied.maxStackSize == 64) { "Emptied crate maxStackSize is ${emptied.maxStackSize}" }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun crateForbidsNestingCratesAndShulkers(helper: GameTestHelper) {
        val pos = arenaPosition(6, 8)
        helper.setBlock(pos, Eln2Storage.STEEL_CABINET_BLOCK.get())

        val blockEntity = helper.getBlockEntity(pos) as StorageCrateBlockEntity
        val handler = blockEntity.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).resolve().orElseThrow()

        val forbidden = listOf(
            ItemStack(Eln2Storage.BRONZE_CRATE_ITEM.get()),
            ItemStack(Eln2Storage.STEEL_CABINET_ITEM.get()),
            ItemStack(Items.SHULKER_BOX),
            ItemStack(Items.BLUE_SHULKER_BOX)
        )

        forbidden.forEach { stack ->
            checkThat(!handler.isItemValid(0, stack)) { "Crate allowed ${stack.item}" }
            val remainder = handler.insertItem(0, stack, false)
            checkThat(remainder.count == stack.count) { "Crate accepted nested ${stack.item}" }
        }

        val allowed = ItemStack(Eln2Ingredients.STEEL_INGOT.get(), 8)
        checkThat(handler.insertItem(0, allowed, false).isEmpty) { "Crate rejected steel ingots" }
        checkThat(handler.extractItem(0, 8, false).count == 8) { "Could not extract steel ingots" }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun crateOpensWithSolidBlockAboveAndPersistsNbt(helper: GameTestHelper) {
        val pos = arenaPosition(10, 6)
        helper.setBlock(pos, Eln2Storage.BRONZE_CRATE_BLOCK.get())
        helper.setBlock(pos.above(), Blocks.STONE)

        val blockEntity = helper.getBlockEntity(pos) as StorageCrateBlockEntity
        blockEntity.inventory.setStackInSlot(4, ItemStack(Items.REDSTONE, 12))
        blockEntity.setCustomName(Component.literal("Redstone Drawer"))

        val saved = blockEntity.saveWithoutMetadata()

        val loaded = StorageCrateBlockEntity(helper.absolutePos(pos), blockEntity.blockState)
        loaded.load(saved)

        checkThat(loaded.inventory.getStackInSlot(4).count == 12) { "Inventory did not persist through NBT" }
        checkThat(loaded.customName?.string == "Redstone Drawer") { "Custom name did not persist through NBT" }

        val state = helper.getBlockState(pos)
        val hit = BlockHitResult(Vec3.atCenterOf(helper.absolutePos(pos)), Direction.NORTH, helper.absolutePos(pos), false)
        val result = (state.block as StorageCrateBlock).use(
            state, helper.level, helper.absolutePos(pos), helper.makeMockPlayer(), InteractionHand.MAIN_HAND, hit
        )

        checkThat(result.consumesAction()) { "Crate refused to open with a solid block above it" }
        helper.succeed()
    }
}
