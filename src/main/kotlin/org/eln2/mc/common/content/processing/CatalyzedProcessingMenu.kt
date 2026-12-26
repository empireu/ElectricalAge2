package org.eln2.mc.common.content.processing

import net.minecraft.world.SimpleContainer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.Level
import net.minecraftforge.items.ItemStackHandler
import org.eln2.mc.ClientOnly
import org.eln2.mc.ServerOnly
import org.eln2.mc.client.screens.ProgressSupplierMenu
import org.eln2.mc.common.containers.ContainerHelper
import org.eln2.mc.common.containers.ProgressContainerData
import org.eln2.mc.common.containers.SlotItemHandlerWithPlacePredicate
import org.eln2.mc.common.containers.SlotItemHandlerWithPlacePredicateAndSkipPickupCheck
import org.eln2.mc.common.recipes.foundation.CATALYST_SLOT
import org.eln2.mc.common.recipes.foundation.CatalyzedSimpleProcessingRecipe
import org.eln2.mc.common.recipes.foundation.INPUT_SLOT
import org.eln2.mc.common.recipes.foundation.OUTPUT_SLOT
import org.eln2.mc.common.recipes.foundation.isCatalyst
import org.eln2.mc.extensions.eln2StillValid
import org.eln2.mc.extensions.recipeExists

abstract class CatalyzedProcessingMenu private constructor(
    menuType: MenuType<*>,
    recipe: RecipeType<CatalyzedSimpleProcessingRecipe>,
    id: Int,
    inventory: Inventory,
    handler: ItemStackHandler,
    val containerData: ProgressContainerData,
    val access: ContainerLevelAccess,
    val level: Level,
    catalystX: Int,
    catalystY: Int
) : AbstractContainerMenu(menuType, id), ProgressSupplierMenu {
    @ServerOnly
    constructor(
        menuType: MenuType<*>,
        recipe: RecipeType<CatalyzedSimpleProcessingRecipe>,
        entity: SimpleProcessingMachineBlockEntity<*, CatalyzedSimpleProcessingRecipe>,
        id: Int,
        inventory: Inventory,
        catalystX: Int,
        catalystY: Int
    ) : this(
        menuType,
        recipe,
        id,
        inventory,
        entity.inventoryHandler,
        entity.data,
        ContainerLevelAccess.create(entity.level!!, entity.blockPos),
        entity.level!!,
        catalystX,
        catalystY
    )

    @ClientOnly
    constructor(
        menuType: MenuType<*>,
        recipe: RecipeType<CatalyzedSimpleProcessingRecipe>,
        id: Int,
        inventory: Inventory,
        catalystX: Int,
        catalystY: Int
    ) : this(
        menuType,
        recipe,
        id,
        inventory,
        ItemStackHandler(SLOT_COUNT),
        ProgressContainerData(),
        ContainerLevelAccess.NULL,
        inventory.player.level(),
        catalystX,
        catalystY
    )

    init {
        addSlot(
            SlotItemHandlerWithPlacePredicateAndSkipPickupCheck(handler, INPUT_SLOT, INPUT_X, ROW_Y) {
                val container = SimpleContainer(SLOT_COUNT)

                container.setItem(INPUT_SLOT, it)
                container.setItem(CATALYST_SLOT, handler.getStackInSlot(CATALYST_SLOT))

                level.recipeExists(recipe, container)
            }
        )

        addSlot(
            SlotItemHandlerWithPlacePredicate(handler, OUTPUT_SLOT, OUTPUT_X, ROW_Y) {
                false
            }
        )

        addSlot(
            SlotItemHandlerWithPlacePredicate(handler, CATALYST_SLOT, catalystX, catalystY) {
                level.isCatalyst(recipe, it)
            }
        )

        addDataSlots(containerData)

        ContainerHelper.addPlayerGrid(inventory, this::addSlot)
    }

    override fun getProgressForRender() = containerData.progress

    override fun stillValid(pPlayer: Player) = eln2StillValid<ProcessingMachineBlock<*, *>>(access, pPlayer)

    override fun quickMoveStack(pPlayer: Player, pIndex: Int) = ContainerHelper.quickMove(slots, pPlayer, pIndex)

    companion object {
        private const val SLOT_COUNT = 3
        private const val INPUT_X = 33
        private const val OUTPUT_X = 131
        const val ROW_Y = 35
    }
}
