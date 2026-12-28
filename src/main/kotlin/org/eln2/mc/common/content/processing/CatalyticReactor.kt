package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.extensions.constructMenuHelper2

//#region Block

class CatalyticReactorBlock : HeatedReactionBlock(4) {
    override fun getCellProvider() = Eln2Chemistry.CATALYTIC_REACTOR_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = CatalyticReactorBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "sides").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.catalytic_reactor.$it").withStyle(ChatFormatting.GRAY))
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
    ): InteractionResult = pLevel.constructMenuHelper2<CatalyticReactorBlockEntity>(
        pPos,
        pPlayer,
        Component.translatable("block.$MODID.catalytic_reactor"),
        ::CatalyticReactorMenu
    )
}

class CatalyticReactorBlockEntity(pos: BlockPos, state: BlockState) :
    HeatedReactionBlockEntity(
        pos,
        state,
        Eln2Chemistry.CATALYTIC_REACTOR_BLOCK_ENTITY.get(),
        Eln2Chemistry.CATALYTIC_REACTOR_OPTIONS,
        Eln2Chemistry.CATALYSIS_RECIPE
    ),
    BigBlockRepresentativeBlockEntity<CatalyticReactorBlockEntity>
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Chemistry.CATALYTIC_REACTOR_DELEGATE_MAP.value

    override val visibleCharge: ItemStack get() = inventory.catalyst

    @ClientOnly
    override val soundEvent: SoundEvent get() = Eln2Chemistry.CATALYTIC_REACTOR_SOUND.get()

    @ServerOnly
    override fun onDestroyed() {
        super.onDestroyed()
        destroyDelegates()
    }
}

//#endregion

//#region Menu

class CatalyticReactorMenu(
    pContainerId: Int,
    playerInventory: Inventory,
    inventory: ReactionInventory,
    data: ReactionMenuData,
    val access: ContainerLevelAccess
) : ReactionMenu(Eln2Chemistry.CATALYTIC_REACTOR_MENU.get(), pContainerId, playerInventory, inventory, data) {
    @ServerOnly
    constructor(entity: CatalyticReactorBlockEntity, id: Int, playerInventory: Inventory) : this(
        id,
        playerInventory,
        entity.inventory,
        entity.menuData,
        ContainerLevelAccess.create(entity.level!!, entity.blockPos)
    )

    constructor(pContainerId: Int, playerInventory: Inventory) : this(
        pContainerId,
        playerInventory,
        ReactionInventory({
            ReactionProcess.recipes(playerInventory.player.level(), Eln2Chemistry.CATALYSIS_RECIPE)
        }) { },
        ReactionMenuData(),
        ContainerLevelAccess.NULL
    )

    override fun stillValid(pPlayer: Player) =
        stillValid(access, pPlayer, Eln2Chemistry.CATALYTIC_REACTOR_BLOCK.get())
}

fun catalyticReactorScreen(menu: CatalyticReactorMenu, playerInventory: Inventory, title: Component) =
    HeatedReactionScreen(
        menu,
        playerInventory,
        title,
        ReactionScreenOptions(
            texture = resource("textures/gui/container/stirred_reactor.png"),
            tankCapacity = Eln2Chemistry.CATALYTIC_REACTOR_OPTIONS.tankCapacity,
            maxTemperature = 1273.15,
            driveColor = 0xFFFFC04A.toInt()
        ),
        Eln2Chemistry.CATALYTIC_REACTOR_OPTIONS.heater.load.ratedPower
    )

//#endregion

//#region Visual

class CatalyticReactorBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: CatalyticReactorBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<CatalyticReactorBlockEntity>(ctx, blockEntity, partialTick) {
    private val beds = createInstance(FlwModels.CATALYTIC_REACTOR_BEDS)
    private val glass = createEffect(ctx, FlwModels.CATALYTIC_REACTOR_GLASS, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT)
    private val tubes = createEffect(ctx, FlwModels.CATALYTIC_REACTOR_TUBES, FlwMaterials.GLOWING)
    private val warmth = FramerateIndependentSmoother1d(WARMTH_SMOOTHING)

    init {
        createInstance(FlwModels.CATALYTIC_REACTOR_BODY).toMachineFrame().translate(0.0, 1.0, 0.0).setChanged()
        glass.toMachineFrame().translate(0.0, 1.0, 0.0).setChanged()
        tubes.toMachineFrame().translate(0.0, 1.0, 0.0)
        pose()
    }

    override fun pose() {
        val state = blockEntity.state

        tubes.glowLikeTubes(state.temperature > WARM_TEMPERATURE).setChanged()

        warmth.update(
            if (state.isReacting) {
                1.0
            }
            else {
                0.0
            }
        )

        if (!state.hasCharge) {
            beds.setZeroTransform().setChanged()

            return
        }

        val color = Eln2Chemistry.catalystColor(state.charge)

        fun mix(cold: Int, hot: Int) = (cold + (hot - cold) * WARMTH_SHARE * warmth.value).toInt()

        beds.toMachineFrame().translate(0.0, 1.0, 0.0)
        beds.color(mix(color.r, 255), mix(color.g, 120), mix(color.b, 40), 0xFF).setChanged()
    }

    override fun _delete() {
        super._delete()
        glass.delete()
        tubes.delete()
    }

    companion object {
        private const val WARMTH_SMOOTHING = 1.0
        private const val WARMTH_SHARE = 0.55
        private const val WARM_TEMPERATURE = 320.0
    }
}

//#endregion
