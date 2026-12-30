@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.tags.BlockTags
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.AgeableMob
import net.minecraft.world.entity.animal.Animal
import net.minecraft.world.entity.animal.Chicken
import net.minecraft.world.entity.animal.Cow
import net.minecraft.world.entity.animal.Pig
import net.minecraft.world.entity.animal.Sheep
import net.minecraft.world.item.BoneMealItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.ItemLike
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.BushBlock
import net.minecraft.world.level.block.CropBlock
import net.minecraft.world.level.block.FarmBlock
import net.minecraft.world.level.block.LevelEvent
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.VoxelShape
import net.minecraftforge.event.entity.player.PlayerInteractEvent
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Agriculture

class Eln2CropBlock(private val seedSupplier: () -> Item) :
    CropBlock(
        BlockBehaviour.Properties.copy(Blocks.WHEAT)
            .noCollission()
            .randomTicks()
            .instabreak()
            .sound(SoundType.CROP)
    )
{
    override fun getBaseSeedId(): ItemLike = seedSupplier()

    @Deprecated("Deprecated in Java")
    override fun getShape(
        pState: BlockState,
        pLevel: BlockGetter,
        pPos: BlockPos,
        pContext: CollisionContext
    ): VoxelShape = SHAPES[getAge(pState).coerceIn(0, SHAPES.lastIndex)]

    companion object {
        private val SHAPES = arrayOf(
            box(0.0, 0.0, 0.0, 16.0, 2.0, 16.0),
            box(0.0, 0.0, 0.0, 16.0, 4.0, 16.0),
            box(0.0, 0.0, 0.0, 16.0, 6.0, 16.0),
            box(0.0, 0.0, 0.0, 16.0, 8.0, 16.0),
            box(0.0, 0.0, 0.0, 16.0, 10.0, 16.0),
            box(0.0, 0.0, 0.0, 16.0, 12.0, 16.0),
            box(0.0, 0.0, 0.0, 16.0, 14.0, 16.0),
            box(0.0, 0.0, 0.0, 16.0, 16.0, 16.0)
        )
    }
}

class Eln2WildPlantBlock(private val allowAridSoil: Boolean = false) :
    BushBlock(
        BlockBehaviour.Properties.copy(Blocks.POPPY)
            .noCollission()
            .instabreak()
            .sound(SoundType.GRASS)
    )
{
    override fun mayPlaceOn(pState: BlockState, pLevel: BlockGetter, pPos: BlockPos): Boolean {
        if (super.mayPlaceOn(pState, pLevel, pPos)) {
            return true
        }

        if (allowAridSoil) {
            return pState.`is`(BlockTags.SAND) || pState.`is`(BlockTags.TERRACOTTA)
        }

        return false
    }

    @Deprecated("Deprecated in Java")
    override fun getShape(
        pState: BlockState,
        pLevel: BlockGetter,
        pPos: BlockPos,
        pContext: CollisionContext
    ): VoxelShape {
        val offset = pState.getOffset(pLevel, pPos)

        return SHAPE.move(offset.x, offset.y, offset.z)
    }

    companion object {
        private val SHAPE = box(2.0, 0.0, 2.0, 14.0, 13.0, 14.0)
    }
}

class PressCakeItem : Item(Properties()) {
    override fun getBurnTime(itemStack: ItemStack, recipeType: RecipeType<*>?) = BURN_TICKS

    override fun useOn(pContext: UseOnContext): InteractionResult {
        val level = pContext.level
        val player = pContext.player
            ?: return InteractionResult.PASS

        val target = if (level.getBlockState(pContext.clickedPos).block is FarmBlock) {
            pContext.clickedPos.above()
        }
        else {
            pContext.clickedPos
        }

        if (!BoneMealItem.applyBonemeal(pContext.itemInHand.copy(), level, target, player)) {
            return InteractionResult.PASS
        }

        if (!level.isClientSide) {
            level.levelEvent(LevelEvent.PARTICLES_AND_SOUND_PLANT_GROWTH, target, 0)

            if (!player.abilities.instabuild) {
                pContext.itemInHand.shrink(1)
            }
        }

        return InteractionResult.sidedSuccess(level.isClientSide)
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.press_cake.uses").withStyle(ChatFormatting.GRAY))
    }

    companion object {
        const val BURN_TICKS = 300
    }
}

object AgricultureEvents {
    fun onEntityInteract(event: PlayerInteractEvent.EntityInteract) {
        val stack = event.itemStack

        if (!stack.`is`(Eln2Agriculture.PRESS_CAKE.get())) {
            return
        }

        val animal = event.target as? Animal
            ?: return

        if (animal !is Cow && animal !is Pig && animal !is Sheep && animal !is Chicken) {
            return
        }

        val player = event.entity

        if (event.level.isClientSide) {
            event.isCanceled = true
            event.cancellationResult = if (animal.isBaby) {
                InteractionResult.SUCCESS
            }
            else {
                InteractionResult.CONSUME
            }

            return
        }

        when {
            animal.isBaby -> animal.ageUp(AgeableMob.getSpeedUpSecondsWhenFeeding(-animal.age), true)
            animal.age == 0 && animal.canFallInLove() -> animal.setInLove(player)
            else -> return
        }

        if (!player.abilities.instabuild) {
            stack.shrink(1)
        }

        event.isCanceled = true
        event.cancellationResult = InteractionResult.SUCCESS
    }
}
