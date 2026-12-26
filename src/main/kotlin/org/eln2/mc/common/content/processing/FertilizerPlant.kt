@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.fluids.capability.templates.FluidTank
import net.minecraftforge.items.ItemHandlerHelper
import net.minecraftforge.items.ItemStackHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.eln2.mc.*
import org.eln2.mc.client.ClientClock
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.content.BatchLoadCell
import org.eln2.mc.common.content.BatchMachine
import org.eln2.mc.common.content.LoadFault
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.deliverItems
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.PI
import kotlin.math.sin

/**
 * The amounts are for one batch. The hydrogen reacts with nitrogen from the air and then with the acid.
 * */
data class FertilizerPlantOptions(
    val load: RemoteControlledLoadOptions,
    val energy: Quantity<Energy>,
    val hydrogen: Int,
    val acid: Int,
    val fertilizer: Int,
    val hydrogenCapacity: Int,
    val acidCapacity: Int
)

enum class FertilizerPlantStatus(val translationKey: String) {
    NoHydrogen("no_hydrogen"),
    NoAcid("no_acid"),
    OutputFull("output_full"),
    SwitchedOff("switched_off"),
    NoPower("no_power"),
    ReversedPolarity("reversed_polarity"),
    Working("working");

    val component: Component get() = Component.translatable("waila.$MODID.fertilizer_plant_status.$translationKey")

    companion object {
        fun of(fault: LoadFault) = when (fault) {
            LoadFault.SwitchedOff -> SwitchedOff
            LoadFault.NoPower -> NoPower
            LoadFault.ReversedPolarity -> ReversedPolarity
        }
    }
}

/**
 * Fills each fluid into the tank that accepts it.
 * */
class FillOnlyTankGroup(private val tanks: List<FluidTank>) : IFluidHandler {
    override fun getTanks() = tanks.size

    override fun getFluidInTank(tank: Int): FluidStack = tanks[tank].fluid

    override fun getTankCapacity(tank: Int) = tanks[tank].capacity

    override fun isFluidValid(tank: Int, stack: FluidStack) = tanks[tank].isFluidValid(stack)

    override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction) =
        tanks.firstOrNull { it.isFluidValid(resource) }?.fill(resource, action) ?: 0

    override fun drain(resource: FluidStack, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY

    override fun drain(maxDrain: Int, action: IFluidHandler.FluidAction): FluidStack = FluidStack.EMPTY
}

class FertilizerPlantBlock : UprightHorizontalDirectionCellBlock<BatchLoadCell>() {
    override fun getCellProvider() = Eln2Processing.FERTILIZER_PLANT_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = FertilizerPlantBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        pTooltip.add(Component.translatable("tooltip.$MODID.fertilizer_plant.purpose").withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.fertilizer_plant.sides").withStyle(ChatFormatting.GRAY))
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
        val plant = pLevel.getBlockEntity(pPos) as? FertilizerPlantBlockEntity
            ?: return InteractionResult.PASS

        return plant.takeFertilizer(pPlayer, pHand)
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
            (pLevel.getBlockEntity(pPos) as? FertilizerPlantBlockEntity)?.also {
                Containers.dropItemStack(
                    pLevel,
                    pPos.x.toDouble(), pPos.y.toDouble(), pPos.z.toDouble(),
                    it.inventory.getStackInSlot(0)
                )

                it.destroyDelegates()
            }
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

class FertilizerPlantBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<BatchLoadCell>(pos, state, Eln2Processing.FERTILIZER_PLANT_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<FertilizerPlantBlockEntity>,
    BatchMachine,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    private val options get() = Eln2Processing.FERTILIZER_PLANT_OPTIONS

    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Processing.FERTILIZER_PLANT_DELEGATE_MAP.value

    val hydrogenTank = createTank(options.hydrogenCapacity) { it.fluid.isSame(Eln2ForgeFluids.HYDROGEN.get()) }
    val acidTank = createTank(options.acidCapacity) { it.fluid.isSame(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get()) }

    val inventory = object : ItemStackHandler(1) {
        override fun onContentsChanged(slot: Int) = setChanged()

        override fun isItemValid(slot: Int, stack: ItemStack) = false
    }

    var status = FertilizerPlantStatus.NoHydrogen
        private set

    private var sentWorking = false

    @ClientOnly
    var isWorking = false
        private set

    private val fluidLazy = LazyOptional.of { FillOnlyTankGroup(listOf(hydrogenTank, acidTank)) }
    private val itemLazy = LazyOptional.of { inventory }

    private val outputSide get() = representativeFacing.clockWise

    private fun createTank(capacity: Int, validator: (FluidStack) -> Boolean) =
        object : FluidTank(capacity, validator) {
            override fun onContentsChanged() = setChanged()
        }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> = when (cap) {
        ForgeCapabilities.FLUID_HANDLER -> fluidLazy.cast()
        ForgeCapabilities.ITEM_HANDLER -> itemLazy.cast()
        else -> super.getCapability(cap, side)
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fluidLazy.invalidate()
        itemLazy.invalidate()
    }

    override fun onDelegateUse(
        delegate: BlockEntity,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ) = takeFertilizer(pPlayer, pHand)

    fun takeFertilizer(player: Player, hand: InteractionHand): InteractionResult {
        if (hand != InteractionHand.MAIN_HAND || !player.getItemInHand(hand).isEmpty) {
            return InteractionResult.PASS
        }

        if (!level!!.isClientSide) {
            ItemHandlerHelper.giveItemToPlayer(player, inventory.extractItem(0, MAX_STACK_SIZE, false))
        }

        return InteractionResult.sidedSuccess(level!!.isClientSide)
    }

    private val hasSpace get() = inventory.getStackInSlot(0).count + options.fertilizer <= MAX_STACK_SIZE

    @ServerOnly
    override fun update() {
        val obstacle = when {
            !hasSpace -> FertilizerPlantStatus.OutputFull
            hydrogenTank.fluidAmount < options.hydrogen -> FertilizerPlantStatus.NoHydrogen
            acidTank.fluidAmount < options.acid -> FertilizerPlantStatus.NoAcid
            else -> null
        }

        cell.isReady = obstacle == null

        if (obstacle == null && cell.isFinished) {
            finishBatch()
        }

        if (level!!.gameTime % DELIVERY_INTERVAL == 0L) {
            inventory.deliverItems(
                level!!,
                blockPos.relative(representativeFacing).relative(outputSide),
                outputSide,
                listOf(0)
            )
        }

        status = obstacle
            ?: cell.fault?.let { FertilizerPlantStatus.of(it) }
            ?: FertilizerPlantStatus.Working

        sendState()
    }

    private fun finishBatch() {
        hydrogenTank.drain(options.hydrogen, IFluidHandler.FluidAction.EXECUTE)
        acidTank.drain(options.acid, IFluidHandler.FluidAction.EXECUTE)

        inventory.setStackInSlot(
            0,
            ItemStack(Eln2Processing.FERTILIZER.get(), inventory.getStackInSlot(0).count + options.fertilizer)
        )

        cell.startOver()

        level!!.playSound(null, blockPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.15f, 0.7f)
    }

    @ServerOnly
    private fun sendState() {
        val isWorking = status == FertilizerPlantStatus.Working

        if (isWorking != sentWorking) {
            sentWorking = isWorking
            sendBulkPacket(WorkingPacket::serialize, WorkingPacket(isWorking))
        }
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        sendBulkPacket(WorkingPacket::serialize, WorkingPacket(sentWorking))

        return super.getUpdateTag()
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<WorkingPacket>(WorkingPacket::deserialize) {
            isWorking = it.isWorking
        }
    }

    override fun getRenderBoundingBox(): AABB =
        AABB(blockPos).minmax(AABB(blockPos.relative(representativeFacing).above()))

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(HYDROGEN, hydrogenTank.writeToNBT(CompoundTag()))
        pTag.put(ACID, acidTank.writeToNBT(CompoundTag()))
        pTag.put(INVENTORY, inventory.serializeNBT())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        hydrogenTank.readFromNBT(pTag.getCompound(HYDROGEN))
        acidTank.readFromNBT(pTag.getCompound(ACID))
        inventory.deserializeNBT(pTag.getCompound(INVENTORY))
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)
        builder.quantityInput(cell.inputPower)

        listOf(hydrogenTank, acidTank).filter { !it.isEmpty }.forEach {
            builder.add(it.fluid.displayName.copy().append(": ${it.fluidAmount} / ${it.capacity} mB"))
        }

        if (status == FertilizerPlantStatus.Working) {
            builder.progress(cell.progress)
        }
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    private data class WorkingPacket(val isWorking: Boolean) {
        companion object {
            fun serialize(packet: WorkingPacket, buffer: FriendlyByteBuf) {
                buffer.writeBoolean(packet.isWorking)
            }

            fun deserialize(buffer: FriendlyByteBuf) = WorkingPacket(buffer.readBoolean())
        }
    }

    companion object {
        private const val HYDROGEN = "hydrogen"
        private const val ACID = "acid"
        private const val INVENTORY = "inventory"
        private const val MAX_STACK_SIZE = 64
        private const val DELIVERY_INTERVAL = 4L
    }
}

class FertilizerPlantBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: FertilizerPlantBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<FertilizerPlantBlockEntity>(ctx, blockEntity, partialTick) {
    private val pistons = List(PISTON_COUNT) { createInstance(FlwModels.FERTILIZER_PLANT_PISTON) }
    private val activity = FramerateIndependentSmoother1d(ACTIVITY_SMOOTHING)

    init {
        createInstance(FlwModels.FERTILIZER_PLANT_COMPRESSOR).toMachineFrame().setChanged()
        createInstance(FlwModels.FERTILIZER_PLANT_REACTOR).toMachineFrame().translate(0.0, 0.0, -1.0).setChanged()
        pose()
    }

    override fun pose() {
        activity.update(
            if (blockEntity.isWorking) {
                1.0
            }
            else {
                0.0
            }
        )

        val phase = 2.0 * PI * (ClientClock.milliseconds % PERIOD) / PERIOD

        pistons.forEachIndexed { index, piston ->
            val stroke = activity.value * STROKE * sin(phase + index * PI)

            piston.toMachineFrame()
                .translate(index * PISTON_SPACING, stroke, 0.0)
                .setChanged()
        }
    }

    companion object {
        private const val PISTON_COUNT = 2
        private const val PISTON_SPACING = 6.0 / 16.0
        private const val PERIOD = 900L
        private const val STROKE = 1.2 / 16.0
        private const val ACTIVITY_SMOOTHING = 0.3
    }
}
