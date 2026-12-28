package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.core.particles.ParticleTypes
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
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidUtil
import org.ageseries.libage.data.*
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.client.render.foundation.addScaledParticle
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.fluid.PlayerFluidHandlerProvider
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.extensions.constructMenuHelper2
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.mathematics.Base6Direction3dMask
import org.joml.Quaternionf

//#region Block

class StirredReactorBlock : UprightHorizontalDirectionCellBlock<ShaftDrivenReactionCell>(
    eln2StandardBlockProperties().noOcclusion()
) {
    override val pipelikeMask get() = Base6Direction3dMask.FRONT

    override fun getCellProvider() = Eln2Processing.STIRRED_REACTOR_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = StirredReactorBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (!pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { _, _, _, blockEntity ->
            (blockEntity as? StirredReactorBlockEntity)?.clientTick()
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "sides", "bucket").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.stirred_reactor.$it").withStyle(ChatFormatting.GRAY))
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
    ): InteractionResult {
        val reactor = pLevel.getBlockEntity(pPos) as? StirredReactorBlockEntity
            ?: return InteractionResult.PASS

        if (FluidUtil.getFluidHandler(pPlayer.getItemInHand(pHand)).isPresent) {
            if (!pLevel.isClientSide) {
                FluidUtil.interactWithFluidHandler(pPlayer, pHand, reactor.tanks.playerHandler)
            }

            return InteractionResult.sidedSuccess(pLevel.isClientSide)
        }

        return pLevel.constructMenuHelper2<StirredReactorBlockEntity>(
            pPos,
            pPlayer,
            Component.translatable("block.$MODID.stirred_reactor"),
            ::StirredReactorMenu
        )
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block) && !pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? StirredReactorBlockEntity)?.onDestroyed()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

class StirredReactorBlockEntity(pos: BlockPos, state: BlockState) :
    ShaftDrivenReactionBlockEntity(
        pos,
        state,
        Eln2Processing.STIRRED_REACTOR_BLOCK_ENTITY.get(),
        Eln2Processing.STIRRED_REACTOR_OPTIONS,
        Eln2Processing.REACTING_RECIPE
    ),
    PlayerFluidHandlerProvider
{
    override val playerFluidHandler get() = tanks.playerHandler

    private val fluidLazy = LazyOptional.of { tanks.pipeHandler }
    private val gasLazy = LazyOptional.of { tanks.gasPipeHandler }
    private val liquidLazy = LazyOptional.of { tanks.liquidPipeHandler }

    @ClientOnly
    override val soundEvent: SoundEvent get() = Eln2Processing.STIRRED_REACTOR_SOUND.get()

    @ClientOnly
    override val soundInfo: SoundInfo
        get() {
            val isStirringFluid = this.state.drive > MIN_AUDIBLE_STIRRING && this.state.fill > 0.0

            return when {
                !isStirringFluid -> SoundInfo.QUIET
                this.state.isReacting -> SoundInfo(pitch = 0.85 + 0.25 * this.state.drive, volume = 0.9)
                else -> SoundInfo(pitch = 0.75 + 0.25 * this.state.drive, volume = 0.35 * this.state.drive)
            }
        }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.FLUID_HANDLER) {
            when (side) {
                null -> fluidLazy.cast()
                Direction.UP -> gasLazy.cast()
                else -> liquidLazy.cast()
            }
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fluidLazy.invalidate()
        gasLazy.invalidate()
        liquidLazy.invalidate()
    }

    @ServerOnly
    override fun onFinished() = level!!.playSound(
        null, blockPos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, FINISH_VOLUME, FINISH_PITCH
    )

    @ClientOnly
    override fun clientTick() {
        super.clientTick()

        if (this.state.isReacting) {
            emitBubbles()
        }
    }

    @ClientOnly
    private fun emitBubbles() {
        val random = level!!.random

        if (random.nextDouble() > BUBBLE_RATE * this.state.drive) {
            return
        }

        val position = Vec3.atBottomCenterOf(blockPos)
            .add(0.0, FLOOR_HEIGHT + CHARGE_HEIGHT * this.state.fill + BUBBLE_HEIGHT, 0.0)
            .add(Vec3.atLowerCornerOf(facing.opposite.normal).scale(0.1 + 0.2 * random.nextDouble()))
            .add(Vec3.atLowerCornerOf(facing.clockWise.normal).scale((random.nextDouble() - 0.5) * 0.4))

        addScaledParticle(ParticleTypes.BUBBLE_POP, position, Vec3(0.0, 0.004, 0.0), BUBBLE_SCALE)
    }

    companion object {
        const val FLOOR_HEIGHT = 3.2 / 16.0
        const val CHARGE_HEIGHT = 8.0 / 16.0

        private const val FINISH_VOLUME = 0.25f
        private const val FINISH_PITCH = 0.9f
        private const val BUBBLE_RATE = 1.0
        private const val BUBBLE_SCALE = 0.9f
        private const val BUBBLE_HEIGHT = 0.02
        private const val MIN_AUDIBLE_STIRRING = 0.03
    }
}

//#endregion

//#region Menu

class StirredReactorMenu(
    pContainerId: Int,
    playerInventory: Inventory,
    inventory: ReactionInventory,
    data: ReactionMenuData,
    val access: ContainerLevelAccess
) : ReactionMenu(Eln2Processing.STIRRED_REACTOR_MENU.get(), pContainerId, playerInventory, inventory, data) {
    @ServerOnly
    constructor(entity: StirredReactorBlockEntity, id: Int, playerInventory: Inventory) : this(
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
            ReactionProcess.recipes(playerInventory.player.level(), Eln2Processing.REACTING_RECIPE)
        }) { },
        ReactionMenuData(),
        ContainerLevelAccess.NULL
    )

    override fun stillValid(pPlayer: Player) =
        stillValid(access, pPlayer, Eln2Processing.STIRRED_REACTOR_BLOCK.block.get())
}

fun stirredReactorScreen(menu: StirredReactorMenu, playerInventory: Inventory, title: Component) =
    ShaftDrivenReactionScreen(
        menu,
        playerInventory,
        title,
        ReactionScreenOptions(
            texture = resource("textures/gui/container/stirred_reactor.png"),
            tankCapacity = Eln2Processing.STIRRED_REACTOR_OPTIONS.tankCapacity,
            maxTemperature = 973.15,
            driveColor = 0xFF7FB3D1.toInt()
        ),
        Eln2Processing.STIRRED_REACTOR_OPTIONS
    )

//#endregion

//#region Visual

class StirredReactorBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: StirredReactorBlockEntity,
    partialTick: Float
) : AnimatedMachineVisual<StirredReactorBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)
    private val drive = createInstance(FlwModels.STIRRED_REACTOR_DRIVE)
    private val impeller = createInstance(FlwModels.STIRRED_REACTOR_IMPELLER)

    private val charge = ctx.instancerProvider()
        .instancer(
            InstanceTypes.TRANSFORMED,
            PartialModelHelper.applyMaterial(
                FlwModels.STIRRED_REACTOR_CHARGE, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT
            )
        )
        .createInstance()

    override val facing: Direction
        get() = blockEntity.facing

    init {
        createInstance(FlwModels.STIRRED_REACTOR_BODY).toMachineFrame().setChanged()
        pose()
    }

    override fun spannedSections(): LongSet {
        val result = LongOpenHashSet()

        result.add(SectionPos.asLong(pos))

        Direction.entries.forEach {
            result.add(SectionPos.asLong(pos.relative(it)))
        }

        return result
    }

    override fun pose() {
        val angle = rotation.update()

        drive.toMachineFrame()
            .turnWithShaft(Direction.NORTH, angle)
            .setChanged()

        impeller.toMachineFrame()
            .translate(0.5, 0.0, STIRRER_Z)
            .rotate(Quaternionf().rotationY(angle.toFloat()))
            .translate(-0.5, 0.0, -STIRRER_Z)
            .setChanged()

        poseCharge()
    }

    private fun poseCharge() {
        val state = blockEntity.state

        if (state.fluid.isEmpty || state.fill <= 0.0) {
            charge.setZeroTransform().setChanged()

            return
        }

        val tint = IClientFluidTypeExtensions.of(state.fluid.fluid).tintColor

        charge.toMachineFrame()
            .translate(0.0, StirredReactorBlockEntity.FLOOR_HEIGHT, 0.0)
            .scale(1.0f, state.fill.coerceIn(MIN_FILL, 1.0).toFloat(), 1.0f)
            .translate(0.0, -StirredReactorBlockEntity.FLOOR_HEIGHT, 0.0)

        charge.color(tint shr 16 and 0xFF, tint shr 8 and 0xFF, tint and 0xFF, CHARGE_ALPHA).setChanged()
    }

    override fun _delete() {
        super._delete()
        charge.delete()
    }

    companion object {
        private const val STIRRER_Z = 9.4 / 16.0
        private const val MIN_FILL = 0.04
        private const val CHARGE_ALPHA = 0xB8
    }
}

//#endregion
