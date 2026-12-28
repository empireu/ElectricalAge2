package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import kotlin.math.sin
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.ServerOnly
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.common.blocks.foundation.BigBlockRepresentativeBlockEntity
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateMap
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.joml.Quaternionf

class HydrogenChlorideOvenBlock : LitMachineBlock(lightLevel = 15) {
    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = HydrogenChlorideOvenBlockEntity(pPos, pState)

    override fun serverTick(blockEntity: BlockEntity) {
        (blockEntity as? HydrogenChlorideOvenBlockEntity)?.serverTick()
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "sides", "lighting").forEach {
            pTooltip.add(
                Component.translatable("tooltip.$MODID.hydrogen_chloride_oven.$it").withStyle(ChatFormatting.GRAY)
            )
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
        val oven = pLevel.getBlockEntity(pPos) as? HydrogenChlorideOvenBlockEntity
            ?: return InteractionResult.PASS

        return oven.interact(pPlayer, pHand)
    }
}

/**
 * Burns hydrogen in chlorine. The flame has to be lit by hand and goes out when it gets no gas for a while.
 * */
class HydrogenChlorideOvenBlockEntity(pos: BlockPos, state: BlockState) :
    FluidReactorBlockEntity(
        pos,
        state,
        Eln2Chemistry.HYDROGEN_CHLORIDE_OVEN_BLOCK_ENTITY.get(),
        Eln2Chemistry.GAS_BURNING_RECIPE,
        Eln2Chemistry.HYDROGEN_CHLORIDE_OVEN_CAPACITY
    ),
    BigBlockRepresentativeBlockEntity<HydrogenChlorideOvenBlockEntity>
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Chemistry.HYDROGEN_CHLORIDE_OVEN_DELEGATE_MAP.value

    private var remainingFlameTicks = 0

    val isBurning get() = remainingFlameTicks > 0

    @ClientOnly
    val hasFlame get() = indicator.isLit

    @ClientOnly
    private val sound = MachineSound(this, { Eln2Chemistry.HYDROGEN_CHLORIDE_OVEN_SOUND.get() }) {
        if (hasFlame) {
            SoundInfo(pitch = 1.0, volume = 0.9)
        }
        else {
            SoundInfo.QUIET
        }
    }

    override fun onDelegateUse(
        delegate: BlockEntity,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ) = interact(pPlayer, pHand)

    fun interact(player: Player, hand: InteractionHand): InteractionResult {
        val stack = player.getItemInHand(hand)

        if (!stack.`is`(Items.FLINT_AND_STEEL)) {
            return InteractionResult.PASS
        }

        val level = this.level!!

        if (!level.isClientSide) {
            level.playSound(null, blockPos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0f, 1.0f)
            stack.hurtAndBreak(1, player) { it.broadcastBreakEvent(hand) }
            ignite()
        }

        return InteractionResult.sidedSuccess(level.isClientSide)
    }

    @ServerOnly
    fun ignite() {
        if (status != GasMachineStatus.NotLit) {
            return
        }

        remainingFlameTicks = FLAME_TICKS
        setChanged()
        level!!.playSound(null, blockPos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.6f, 1.3f)
    }

    @ServerOnly
    override fun serverTick() {
        super.serverTick()

        if (!isBurning) {
            return
        }

        if (status == GasMachineStatus.Working) {
            remainingFlameTicks = FLAME_TICKS

            return
        }

        remainingFlameTicks--

        if (!isBurning) {
            level!!.playSound(null, blockPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4f, 1.2f)
        }
    }

    override fun evaluateStatus(): GasMachineStatus {
        val status = super.evaluateStatus()

        return if (status == GasMachineStatus.Working && !isBurning) {
            GasMachineStatus.NotLit
        }
        else {
            status
        }
    }

    @ClientOnly
    override fun clientTick() = sound.tick()

    @ServerOnly
    override fun onDestroyed() = destroyDelegates()

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.putInt(REMAINING_FLAME_TICKS, remainingFlameTicks)
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        remainingFlameTicks = pTag.getInt(REMAINING_FLAME_TICKS)
    }

    companion object {
        private const val REMAINING_FLAME_TICKS = "remainingFlameTicks"
        private const val FLAME_TICKS = 100
    }
}

class HydrogenChlorideOvenBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: HydrogenChlorideOvenBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<HydrogenChlorideOvenBlockEntity>(ctx, blockEntity, partialTick) {
    private val strength = FramerateIndependentSmoother1d(FLAME_SMOOTHING)

    private val flames = listOf(
        FlwModels.HYDROGEN_CHLORIDE_OVEN_FLAME_OUTER, FlwModels.HYDROGEN_CHLORIDE_OVEN_FLAME_INNER
    ).map { createEffect(ctx, it, FlwMaterials.GLOWING) }

    private val window = createEffect(
        ctx, FlwModels.HYDROGEN_CHLORIDE_OVEN_WINDOW, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT
    )

    init {
        createInstance(FlwModels.HYDROGEN_CHLORIDE_OVEN_BODY).toMachineFrame().setChanged()
        window.toMachineFrame().setChanged()
        pose()
    }

    override fun pose() {
        strength.update(
            if (blockEntity.hasFlame) {
                1.0
            }
            else {
                0.0
            }
        )

        val time = (level.gameTime % TIME_PERIOD + Minecraft.getInstance().partialTick) / 20.0

        flames.forEachIndexed { index, flame ->
            if (strength.value < MIN_FLAME) {
                flame.setZeroTransform().setChanged()

                return@forEachIndexed
            }

            val phase = time + 3.0 * index
            val flicker = 1.0 + 0.08 * sin(phase * 17.0) + 0.05 * sin(phase * 29.3 + 1.1)
            val height = (strength.value * flicker).toFloat()
            val width = (strength.value * (1.08 - 0.08 * flicker)).toFloat()

            flame.toMachineFrame()
                .translate(0.5, FLAME_BOTTOM, 0.5)
                .rotate(Quaternionf().rotationY((time * FLAME_TURN * (1.0 - 2.0 * index)).toFloat()))
                .scale(width, height, width)
                .translate(-0.5, 0.0, -0.5)
                .setChanged()
        }
    }

    override fun _delete() {
        super._delete()
        flames.forEach { it.delete() }
        window.delete()
    }

    companion object {
        private const val FLAME_BOTTOM = 7.0 / 16.0
        private const val FLAME_SMOOTHING = 0.25
        private const val FLAME_TURN = 1.6
        private const val MIN_FLAME = 0.02
        private const val TIME_PERIOD = 24000L
    }
}
