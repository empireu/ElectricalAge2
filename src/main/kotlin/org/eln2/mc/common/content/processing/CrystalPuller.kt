package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import kotlin.math.PI
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import org.ageseries.libage.data.*
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.extensions.constructMenuHelper2
import org.joml.Quaternionf

//#region Block

class CrystalPullerBlock : HeatedReactionBlock(12) {
    override fun getCellProvider() = Eln2Processing.CRYSTAL_PULLER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = CrystalPullerBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "power", "sides").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.crystal_puller.$it").withStyle(ChatFormatting.GRAY))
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
    ): InteractionResult = pLevel.constructMenuHelper2<CrystalPullerBlockEntity>(
        pPos,
        pPlayer,
        Component.translatable("block.$MODID.crystal_puller"),
        ::CrystalPullerMenu
    )
}

class CrystalPullerBlockEntity(pos: BlockPos, state: BlockState) :
    HeatedReactionBlockEntity(
        pos,
        state,
        Eln2Processing.CRYSTAL_PULLER_BLOCK_ENTITY.get(),
        Eln2Processing.CRYSTAL_PULLER_OPTIONS,
        Eln2Processing.CRYSTAL_PULLING_RECIPE
    ),
    BigBlockRepresentativeBlockEntity<CrystalPullerBlockEntity>
{
    private var remainingLostTicks = 0

    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Processing.CRYSTAL_PULLER_DELEGATE_MAP.value

    @ClientOnly
    override val soundEvent: SoundEvent get() = Eln2Processing.CRYSTAL_PULLER_SOUND.get()

    override fun evaluateStatus(recipe: ReactingRecipe?, isReady: Boolean): HeatedReactionStatus {
        val status = super.evaluateStatus(recipe, isReady)

        if (remainingLostTicks == 0) {
            return status
        }

        remainingLostTicks--

        return if (status == HeatedReactionStatus.Reacting) {
            status
        }
        else {
            HeatedReactionStatus.Lost
        }
    }

    @ServerOnly
    override fun onInterrupted() {
        progress = 0.0
        remainingLostTicks = LOST_TICKS
        setChanged()

        level!!.playSound(null, blockPos, SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, LOST_VOLUME, LOST_PITCH)
    }

    @ServerOnly
    override fun onDestroyed() {
        super.onDestroyed()
        destroyDelegates()
    }

    companion object {
        private const val LOST_TICKS = 100
        private const val LOST_VOLUME = 0.8f
        private const val LOST_PITCH = 0.7f
    }
}

//#endregion

//#region Menu

class CrystalPullerMenu(
    pContainerId: Int,
    playerInventory: Inventory,
    inventory: ReactionInventory,
    data: ReactionMenuData,
    val access: ContainerLevelAccess
) : ReactionMenu(Eln2Processing.CRYSTAL_PULLER_MENU.get(), pContainerId, playerInventory, inventory, data) {
    @ServerOnly
    constructor(entity: CrystalPullerBlockEntity, id: Int, playerInventory: Inventory) : this(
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
            HeatedReactionBlockEntity.recipes(playerInventory.player.level(), Eln2Processing.CRYSTAL_PULLING_RECIPE)
        }) { },
        ReactionMenuData(),
        ContainerLevelAccess.NULL
    )

    override fun stillValid(pPlayer: Player) = stillValid(access, pPlayer, Eln2Processing.CRYSTAL_PULLER_BLOCK.get())
}

fun crystalPullerScreen(menu: CrystalPullerMenu, playerInventory: Inventory, title: Component) = HeatedReactionScreen(
    menu,
    playerInventory,
    title,
    ReactionScreenOptions(
        texture = resource("textures/gui/container/crystal_puller.png"),
        tankCapacity = Eln2Processing.CRYSTAL_PULLER_OPTIONS.tankCapacity,
        maxTemperature = 1873.15,
        driveColor = 0xFFFFC04A.toInt()
    ),
    Eln2Processing.CRYSTAL_PULLER_OPTIONS.heater.load.ratedPower
)

//#endregion

//#region Visual

class CrystalPullerBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: CrystalPullerBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<CrystalPullerBlockEntity>(ctx, blockEntity, partialTick) {
    private val crystal = createInstance(FlwModels.CRYSTAL_PULLER_CRYSTAL)
    private val shoulder = createInstance(FlwModels.CRYSTAL_PULLER_SHOULDER)
    private val rod = createInstance(FlwModels.CRYSTAL_PULLER_ROD)

    private val melt = ctx.instancerProvider()
        .instancer(
            InstanceTypes.TRANSFORMED,
            PartialModelHelper.applyMaterial(FlwModels.CRYSTAL_PULLER_MELT, FlwMaterials.GLOWING)
        )
        .createInstance()

    private var shownTemperature = blockEntity.state.temperature
    private var shownGrowth = blockEntity.state.progress
    private var angle = 0.0

    init {
        createInstance(FlwModels.CRYSTAL_PULLER_BODY).toMachineFrame().setChanged()
        pose()
    }

    override fun pose() {
        val state = blockEntity.state
        val glow = HeatGlow.evaluate(shownTemperature)

        shownTemperature += (state.temperature - shownTemperature) * SMOOTHING
        shownGrowth += (state.progress - shownGrowth) * SMOOTHING

        if (state.isReacting) {
            angle = (angle + ANGLE_STEP) % (2.0 * PI)
        }

        melt.toMachineFrame()
        melt.turn(-angle)
        melt.color(glow.x.toInt(), glow.y.toInt(), glow.z.toInt(), 0xFF).setChanged()

        val length = CRYSTAL_LENGTH * shownGrowth
        val top = MELT_HEIGHT + length

        if (length < MIN_LENGTH) {
            crystal.setZeroTransform().setChanged()
        }
        else {
            crystal.toMachineFrame()
            crystal.turn(angle)
            crystal.translate(0.0, MELT_HEIGHT, 0.0).scale(1.0f, (length / CRYSTAL_LENGTH).toFloat(), 1.0f).setChanged()
        }

        shoulder.toMachineFrame()
        shoulder.turn(angle)
        shoulder.translate(0.0, top, 0.0).setChanged()

        rod.toMachineFrame()
        rod.turn(angle)
        rod.translate(0.0, top, 0.0).scale(1.0f, (HEAD_HEIGHT - top).toFloat(), 1.0f).setChanged()
    }

    private fun TransformedInstance.turn(angle: Double) = this
        .translate(0.5, 0.0, 0.5)
        .rotate(Quaternionf().rotationY(angle.toFloat()))
        .translate(-0.5, 0.0, -0.5)

    override fun _delete() {
        super._delete()
        melt.delete()
    }

    companion object {
        private const val SMOOTHING = 0.05
        private const val ANGLE_STEP = 0.02
        private const val MELT_HEIGHT = 7.8 / 16.0
        private const val HEAD_HEIGHT = 27.2 / 16.0
        private const val CRYSTAL_LENGTH = 13.0 / 16.0
        private const val MIN_LENGTH = 0.05 / 16.0
    }
}

//#endregion
