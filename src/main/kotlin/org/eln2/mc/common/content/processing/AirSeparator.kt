package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import kotlin.math.PI
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.eln2.mc.ClientOnly
import org.eln2.mc.MODID
import org.eln2.mc.ServerOnly
import org.eln2.mc.client.ClientClock
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.addScaledParticle
import org.eln2.mc.common.blocks.foundation.BigBlockRepresentativeBlockEntity
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateMap
import org.eln2.mc.common.content.ContinuousLoadCell
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.sounds.foundation.SoundInfo

class AirSeparatorBlock : LitCellMachineBlock<ContinuousLoadCell>(lightLevel = 0) {
    override fun getCellProvider() = Eln2Chemistry.AIR_SEPARATOR_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = AirSeparatorBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "sides", "outputs").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.air_separator.$it").withStyle(ChatFormatting.GRAY))
        }
    }
}

/**
 * Cools air until it is liquid and splits it by the boiling points of its gases.
 * */
class AirSeparatorBlockEntity(pos: BlockPos, state: BlockState) :
    AirMachineBlockEntity(
        pos,
        state,
        Eln2Chemistry.AIR_SEPARATOR_BLOCK_ENTITY.get(),
        Eln2Chemistry.AIR_SEPARATOR_OPTIONS
    ),
    BigBlockRepresentativeBlockEntity<AirSeparatorBlockEntity>
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Chemistry.AIR_SEPARATOR_DELEGATE_MAP.value

    @ClientOnly
    val isRunning get() = indicator.isLit

    @ClientOnly
    private val sound = MachineSound(this, { Eln2Chemistry.AIR_SEPARATOR_SOUND.get() }) {
        if (isRunning) {
            SoundInfo(pitch = 1.0, volume = 0.8)
        }
        else {
            SoundInfo.QUIET
        }
    }

    override fun findOutput(side: Direction?) = when (side) {
        null, Direction.UP -> NITROGEN
        representativeFacing.clockWise -> OXYGEN
        representativeFacing.counterClockWise -> ARGON
        else -> null
    }

    @ClientOnly
    override fun clientTick() {
        sound.tick()

        val random = level!!.random

        if (!isRunning || random.nextDouble() > FROST_RATE) {
            return
        }

        val side = if (random.nextBoolean()) {
            FROST_DISTANCE
        }
        else {
            -FROST_DISTANCE
        }

        val position = Vec3.atBottomCenterOf(blockPos.relative(representativeFacing))
            .add(Vec3.atLowerCornerOf(representativeFacing.clockWise.normal).scale(side))
            .add(0.0, FROST_BOTTOM + FROST_HEIGHT * random.nextDouble(), (random.nextDouble() - 0.5) * 0.3)

        addScaledParticle(ParticleTypes.CLOUD, position, Vec3(0.0, -0.012, 0.0), FROST_SCALE)
    }

    @ServerOnly
    override fun onDestroyed() = destroyDelegates()

    companion object {
        const val NITROGEN = 0
        const val OXYGEN = 1
        const val ARGON = 2

        private const val FROST_RATE = 0.1
        private const val FROST_DISTANCE = 0.46
        private const val FROST_BOTTOM = 0.5
        private const val FROST_HEIGHT = 1.6
        private const val FROST_SCALE = 0.3f
    }
}

class AirSeparatorBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: AirSeparatorBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<AirSeparatorBlockEntity>(ctx, blockEntity, partialTick) {
    private val wheel = createInstance(FlwModels.AIR_SEPARATOR_WHEEL)
    private val speed = FramerateIndependentSmoother1d(SPEED_SMOOTHING)
    private var angle = 0.0
    private var previousTime = ClientClock.milliseconds

    init {
        createInstance(FlwModels.AIR_SEPARATOR_COMPRESSOR).toMachineFrame().setChanged()
        createInstance(FlwModels.AIR_SEPARATOR_COLUMN).toMachineFrame().translate(0.0, 1.0, -1.0).setChanged()
        pose()
    }

    override fun pose() {
        val time = ClientClock.milliseconds

        speed.update(
            if (blockEntity.isRunning) {
                RATED_SPEED
            }
            else {
                0.0
            }
        )

        angle = (angle + speed.value * (time - previousTime) / 1000.0) % (2.0 * PI)
        previousTime = time

        wheel.toMachineFrame().turnWithShaft(Direction.SOUTH, angle).setChanged()
    }

    companion object {
        private const val SPEED_SMOOTHING = 1.2
        private const val RATED_SPEED = 9.0
    }
}
