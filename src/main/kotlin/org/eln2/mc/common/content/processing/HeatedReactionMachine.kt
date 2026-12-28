package org.eln2.mc.common.content.processing

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.ServerOnly
import org.eln2.mc.common.blocks.foundation.BigBlockRepresentativeBlockEntity
import org.eln2.mc.extensions.constructMenuHelper2
import org.eln2.mc.resource
import java.util.function.Supplier

/**
 * A heated machine of several blocks that only has the common controls.
 * @param name The name of the block, which also names its tooltips.
 * */
class HeatedReactionMachine(
    val name: String,
    val options: HeatedReactionOptions,
    val recipeType: RecipeType<ReactingRecipe>,
    private val block: Supplier<out Block>,
    private val menuType: Supplier<MenuType<HeatedReactionMenu>>,
    private val maxTemperature: Double,
    private val driveColor: Int
) {
    val title: Component get() = Component.translatable("block.$MODID.$name")

    private val texture get() = if (options.tankCapacity > 0.0) {
        resource("textures/gui/container/stirred_reactor.png")
    }
    else {
        resource("textures/gui/container/crystal_puller.png")
    }

    @ServerOnly
    fun createServerMenu(entity: HeatedReactionBlockEntity, id: Int, playerInventory: Inventory) = HeatedReactionMenu(
        menuType.get(),
        id,
        playerInventory,
        entity.inventory,
        entity.menuData,
        ContainerLevelAccess.create(entity.level!!, entity.blockPos),
        block.get()
    )

    @ClientOnly
    fun createClientMenu(id: Int, playerInventory: Inventory) = HeatedReactionMenu(
        menuType.get(),
        id,
        playerInventory,
        ReactionInventory({ ReactionProcess.recipes(playerInventory.player.level(), recipeType) }) { },
        ReactionMenuData(),
        ContainerLevelAccess.NULL,
        block.get()
    )

    @ClientOnly
    fun createScreen(menu: HeatedReactionMenu, playerInventory: Inventory, title: Component) = HeatedReactionScreen(
        menu,
        playerInventory,
        title,
        ReactionScreenOptions(texture, options.tankCapacity, maxTemperature, driveColor),
        options.heater.load.ratedPower
    )
}

class HeatedReactionMenu(
    type: MenuType<HeatedReactionMenu>,
    pContainerId: Int,
    playerInventory: Inventory,
    inventory: ReactionInventory,
    data: ReactionMenuData,
    private val access: ContainerLevelAccess,
    private val block: Block
) : ReactionMenu(type, pContainerId, playerInventory, inventory, data) {
    override fun stillValid(pPlayer: Player) = stillValid(access, pPlayer, block)
}

abstract class HeatedReactionMachineBlock(lightLevel: Int) : HeatedReactionBlock(lightLevel) {
    protected abstract val machine: HeatedReactionMachine

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "sides").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.${machine.name}.$it").withStyle(ChatFormatting.GRAY))
        }
    }

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult = pLevel.constructMenuHelper2<HeatedReactionBlockEntity>(
        pPos,
        pPlayer,
        machine.title,
        machine::createServerMenu
    )
}

abstract class HeatedReactionMachineBlockEntity<Self : HeatedReactionMachineBlockEntity<Self>>(
    pos: BlockPos,
    state: BlockState,
    type: BlockEntityType<*>,
    machine: HeatedReactionMachine
) : HeatedReactionBlockEntity(pos, state, type, machine.options, machine.recipeType),
    BigBlockRepresentativeBlockEntity<Self>
{
    @ServerOnly
    override fun onDestroyed() {
        super.onDestroyed()
        destroyDelegates()
    }
}
