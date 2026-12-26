package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.RenderShape
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.extensions.common.IClientBlockExtensions
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.fluids.capability.templates.FluidTank
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.client.render.foundation.addScaledParticle
import org.eln2.mc.common.blocks.foundation.BigBlockRepresentativeBlockEntity
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateMap
import org.eln2.mc.common.blocks.foundation.ReplaceVanillaParticlesBlockExtension
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import org.eln2.mc.common.fluids.foundation.PhysicalFluidManager
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.joml.Quaternionf
import java.util.function.Consumer
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.sin

//#region Model

data class FlareStackOptions(
    val tankCapacity: Int,
    val burnedShare: Double,
    val fullFlamePower: Quantity<Power>
) {
    fun burnedAmount(stored: Int) = ceil(stored * burnedShare).toInt().coerceAtMost(stored)

    fun flameSize(power: Double) = (power / !fullFlamePower).coerceIn(0.0, 1.0).pow(FLAME_EXPONENT)

    companion object {
        private const val FLAME_EXPONENT = 0.4

        fun isBurnable(fluid: FluidStack) = !fluid.isEmpty &&
            PhysicalFluidManager.getPropertiesWithFallback(fluid.fluid).isGaseous &&
            FluidFuelManager.getFuel(fluid.fluid) != null
    }
}

data class FlareStackState(val flame: Double) {
    companion object {
        fun serialize(state: FlareStackState, buffer: FriendlyByteBuf) {
            buffer.writeFloat(state.flame.toFloat())
        }

        fun deserialize(buffer: FriendlyByteBuf) = FlareStackState(buffer.readFloat().toDouble())
    }
}

//#endregion

//#region Block

class FlareStackBlock : HorizontalDirectionalBlock(
    eln2StandardBlockProperties().noOcclusion().lightLevel {
        if (it.getValue(BlockStateProperties.LIT)) {
            LIGHT_LEVEL
        }
        else {
            0
        }
    }
), EntityBlock {
    init {
        registerDefaultState(
            stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(BlockStateProperties.LIT, false)
        )
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        pBuilder.add(FACING, BlockStateProperties.LIT)
    }

    override fun getStateForPlacement(pContext: BlockPlaceContext): BlockState =
        defaultBlockState().setValue(FACING, pContext.horizontalDirection)

    override fun initializeClient(consumer: Consumer<IClientBlockExtensions?>) {
        consumer.accept(ReplaceVanillaParticlesBlockExtension)
    }

    @Deprecated("Deprecated in Java")
    override fun getRenderShape(pState: BlockState) = RenderShape.INVISIBLE

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = FlareStackBlockEntity(pPos, pState)

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ) = BlockEntityTicker<T> { level, _, _, blockEntity ->
        if (level.isClientSide) {
            (blockEntity as? FlareStackBlockEntity)?.clientTick()
        }
        else {
            (blockEntity as? FlareStackBlockEntity)?.serverTick()
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "sides").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.flare_stack.$it").withStyle(ChatFormatting.GRAY))
        }
    }

    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block) && !pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? FlareStackBlockEntity)?.destroyDelegates()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }

    companion object {
        private const val LIGHT_LEVEL = 15
    }
}

class FlareStackBlockEntity(pos: BlockPos, state: BlockState) :
    BlockEntity(Eln2Petroleum.FLARE_STACK_BLOCK_ENTITY.get(), pos, state),
    BigBlockRepresentativeBlockEntity<FlareStackBlockEntity>,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Petroleum.FLARE_STACK_DELEGATE_MAP.value

    private val options get() = Eln2Petroleum.FLARE_STACK_OPTIONS

    val tank = object : FluidTank(options.tankCapacity, FlareStackOptions::isBurnable) {
        override fun onContentsChanged() {
            setChanged()
        }
    }

    private val fluidLazy = LazyOptional.of { FillOnlyHandler(tank) }

    private class FillOnlyHandler(private val tank: FluidTank) : IFluidHandler by tank {
        override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY

        override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY
    }

    var power = 0.0
        private set

    private var sentFlame = 0.0

    @ClientOnly
    var flame = 0.0
        private set

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<FlareStackBlockEntity>? = null

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.FLUID_HANDLER && side != Direction.UP) {
            fluidLazy.cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fluidLazy.invalidate()
    }

    @ServerOnly
    fun serverTick() {
        val heatingValue = FluidFuelManager.getFuel(tank.fluid.fluid)?.heatingValue
        val burned = tank.drain(options.burnedAmount(tank.fluidAmount), IFluidHandler.FluidAction.EXECUTE).amount

        val currentPower = if (heatingValue == null) {
            0.0
        }
        else {
            burned * !heatingValue * TICKS_PER_SECOND
        }

        power += (currentPower - power) * POWER_SMOOTHING

        if (power < MIN_POWER) {
            power = 0.0
        }

        updateFlame()
    }

    @ServerOnly
    private fun updateFlame() {
        val flame = options.flameSize(power)
        val isLit = flame > 0.0
        val hasChanged = isLit != blockState.getValue(BlockStateProperties.LIT)

        if (hasChanged) {
            level!!.setBlockAndUpdate(blockPos, blockState.setValue(BlockStateProperties.LIT, isLit))

            if (isLit) {
                level!!.playSound(
                    null, blockPos.above(TIP_HEIGHT), SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.7f, 0.7f
                )
            }
        }

        if (hasChanged || !flame.approxEq(sentFlame, FLAME_TOLERANCE)) {
            sentFlame = flame
            sendFlame()
        }
    }

    @ServerOnly
    private fun sendFlame() {
        sendBulkPacket(FlareStackState::serialize, FlareStackState(sentFlame))
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        sendFlame()

        return super.getUpdateTag()
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<FlareStackState>(FlareStackState::deserialize) {
            flame = it.flame
        }
    }

    @ClientOnly
    fun clientTick() {
        startSound()

        if (flame <= 0.0) {
            return
        }

        val random = level!!.random

        fun spread(size: Double) = (random.nextDouble() - 0.5) * size

        val tip = Vec3.atBottomCenterOf(blockPos).add(0.0, FLAME_BOTTOM, 0.0)
        val height = flameHeight(flame)

        if (random.nextDouble() < SMOKE_RATE * flame) {
            addScaledParticle(
                ParticleTypes.LARGE_SMOKE,
                tip.add(spread(0.4), height * (0.8 + 0.3 * random.nextDouble()), spread(0.4)),
                Vec3(spread(0.02), 0.06 + 0.05 * flame, spread(0.02)),
                (1.0 + 1.6 * flame).toFloat()
            )
        }

        if (random.nextDouble() < SPARK_RATE * flame) {
            addScaledParticle(
                ParticleTypes.FLAME,
                tip.add(spread(0.4), height * random.nextDouble(), spread(0.4)),
                Vec3(spread(0.05), 0.08 + 0.08 * flame, spread(0.05)),
                (0.8 + flame).toFloat()
            )
        }
    }

    @ClientOnly
    private fun startSound() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(this, Eln2Petroleum.FLARE_STACK_SOUND.get()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = if (flame > 0.0) {
                    SoundInfo(pitch = 1.15 - 0.3 * flame, volume = 0.3 + 0.9 * flame)
                }
                else {
                    SoundInfo.QUIET
                }
            }

            sound.registerOnAudioManager()
        }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(TANK, tank.writeToNBT(CompoundTag()))
        pTag.putDouble(POWER, power)
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        tank.readFromNBT(pTag.getCompound(TANK))
        power = pTag.getDouble(POWER)
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        val status = if (power > 0.0) {
            "burning"
        }
        else {
            "waiting"
        }

        builder.add(Component.translatable("waila.$MODID.flare_stack.$status"))

        if (power > 0.0) {
            builder.quantity(Quantity(power, WATT))
        }

        if (!tank.isEmpty) {
            builder.add(tank.fluid.displayName.copy().append(": ${tank.fluidAmount} / ${tank.capacity} mB"))
        }
    }

    companion object {
        const val TIP_HEIGHT = 4
        const val FLAME_BOTTOM = TIP_HEIGHT + 13.0 / 16.0

        private const val TANK = "tank"
        private const val POWER = "power"
        private const val TICKS_PER_SECOND = 20.0
        private const val POWER_SMOOTHING = 0.08
        private const val MIN_POWER = 20.0
        private const val FLAME_TOLERANCE = 0.02
        private const val SMOKE_RATE = 0.9
        private const val SPARK_RATE = 0.7

        fun flameHeight(flame: Double) = 0.5 + 2.8 * flame
    }
}

//#endregion

//#region Visual

class FlareStackBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: FlareStackBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<FlareStackBlockEntity>(ctx, blockEntity, partialTick) {
    private val outerFlame = createFlame(ctx, FlwModels.FLARE_STACK_FLAME_OUTER)
    private val innerFlame = createFlame(ctx, FlwModels.FLARE_STACK_FLAME_INNER)
    private var shownFlame = blockEntity.flame

    init {
        createInstance(FlwModels.FLARE_STACK_BASE).toMachineFrame().setChanged()
        createInstance(FlwModels.FLARE_STACK_TIP)
            .toMachineFrame()
            .translate(0.0, FlareStackBlockEntity.TIP_HEIGHT.toDouble(), 0.0)
            .setChanged()

        for (height in 1 until FlareStackBlockEntity.TIP_HEIGHT) {
            createInstance(FlwModels.FLARE_STACK_SEGMENT)
                .toMachineFrame()
                .translate(0.0, height.toDouble(), 0.0)
                .setChanged()
        }

        pose()
    }

    private fun createFlame(ctx: VisualizationContext, model: PartialModel) = ctx.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, PartialModelHelper.applyMaterial(model, FlwMaterials.GLOWING))
        .createInstance()

    override fun pose() {
        shownFlame += (blockEntity.flame - shownFlame) * FLAME_SMOOTHING

        val time = (level.gameTime % TIME_PERIOD + Minecraft.getInstance().partialTick) / 20.0

        poseFlame(outerFlame, 1.0, time, 1.7)
        poseFlame(innerFlame, 0.62, time + 11.0, -2.6)
    }

    private fun poseFlame(flame: TransformedInstance, share: Double, time: Double, turnSpeed: Double) {
        if (shownFlame < MIN_FLAME) {
            flame.setZeroTransform().setChanged()

            return
        }

        val flicker = 1.0 + 0.1 * sin(time * 13.0) + 0.07 * sin(time * 23.7 + 1.1)
        val height = FlareStackBlockEntity.flameHeight(shownFlame) * share * flicker
        val width = (0.55 + 1.0 * shownFlame) * (2.0 - flicker)

        flame.toMachineFrame()
            .translate(0.5, FlareStackBlockEntity.FLAME_BOTTOM - FLAME_OVERLAP, 0.5)
            .rotate(
                Quaternionf()
                    .rotationXYZ(
                        (0.07 * sin(time * 2.1)).toFloat(),
                        (time * turnSpeed).toFloat(),
                        (0.07 * sin(time * 2.9 + 0.8)).toFloat()
                    )
            )
            .scale(width.toFloat(), height.toFloat(), width.toFloat())
            .translate(-0.5, 0.0, -0.5)
            .setChanged()
    }

    override fun _delete() {
        super._delete()
        outerFlame.delete()
        innerFlame.delete()
    }

    companion object {
        private const val FLAME_SMOOTHING = 0.06
        private const val FLAME_OVERLAP = 0.08
        private const val MIN_FLAME = 0.02
        private const val TIME_PERIOD = 24000L
    }
}

//#endregion
