@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.items.IItemHandler
import net.minecraftforge.items.ItemHandlerHelper
import net.minecraftforge.items.ItemStackHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.extensions.*
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.PI
import kotlin.math.cbrt
import kotlin.math.min

/**
 * @param reach The distance from which items are pulled at full power.
 * @param pullSpeed The speed of an item right before it is collected, in blocks per tick.
 * @param spinUpTime The time in which the fan reaches most of its speed.
 * */
data class SuctionCollectorOptions(
    val load: RemoteControlledLoadOptions,
    val reach: Double,
    val pullSpeed: Double,
    val spinUpTime: Quantity<Time>
)

enum class SuctionCollectorStatus(val translationKey: String) {
    SwitchedOff("switched_off"),
    NoPower("no_power"),
    ReversedPolarity("reversed_polarity"),
    Full("full"),
    Working("working");

    val component: Component get() = Component.translatable("waila.$MODID.suction_collector_status.$translationKey")

    companion object {
        fun of(fault: LoadFault) = when (fault) {
            LoadFault.SwitchedOff -> SwitchedOff
            LoadFault.NoPower -> NoPower
            LoadFault.ReversedPolarity -> ReversedPolarity
        }
    }
}

class SuctionCollectorCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    val options: SuctionCollectorOptions
) : RemoteControlledLoadCell(ci, electricalMap, signalMap, options.load) {
    @CrossThreadAccess @Volatile
    var airflow = 0.0
        private set

    override val demandedPower: Double
        get() = !loadOptions.ratedPower * powerCommand

    override fun consume(energy: Double, dt: Double) {
        val target = cbrt(energy / dt / !loadOptions.ratedPower).coerceIn(0.0, 1.0)

        airflow += (target - airflow) * min(1.0, dt / !options.spinUpTime)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? SuctionCollectorBlockEntity)?.update()
    }
}

class SuctionCollectorBlock : UprightHorizontalDirectionCellBlock<SuctionCollectorCell>() {
    override fun getCellProvider() = Eln2PowerDevices.SUCTION_COLLECTOR_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = SuctionCollectorBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        pTooltip.add(
            Component.translatable(
                "tooltip.$MODID.suction_collector.reach",
                Eln2PowerDevices.SUCTION_COLLECTOR_OPTIONS.reach.toInt()
            ).withStyle(ChatFormatting.GRAY)
        )

        pTooltip.add(Component.translatable("tooltip.$MODID.suction_collector.outlet").withStyle(ChatFormatting.GRAY))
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
        if (pHand != InteractionHand.MAIN_HAND || !pPlayer.getItemInHand(pHand).isEmpty) {
            return InteractionResult.PASS
        }

        val collector = pLevel.getBlockEntity(pPos) as? SuctionCollectorBlockEntity
            ?: return InteractionResult.PASS

        if (!pLevel.isClientSide) {
            collector.giveContents(pPlayer)
        }

        return InteractionResult.sidedSuccess(pLevel.isClientSide)
    }

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (!pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { _, _, _, blockEntity ->
            (blockEntity as? SuctionCollectorBlockEntity)?.clientTick()
        }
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
            (pLevel.getBlockEntity(pPos) as? SuctionCollectorBlockEntity)?.dropContents()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

class SuctionCollectorBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<SuctionCollectorCell>(pos, state, Eln2PowerDevices.SUCTION_COLLECTOR_BLOCK_ENTITY.get()),
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    private val options get() = Eln2PowerDevices.SUCTION_COLLECTOR_OPTIONS

    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    val inlet: Vec3 = Vec3.atLowerCornerOf(pos) + Vec3(0.5, 1.0, 0.5)

    val inventory = object : ItemStackHandler(SLOT_COUNT) {
        override fun onContentsChanged(slot: Int) = setChanged()
    }

    private val outlet = object : IItemHandler by inventory {
        override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean) = stack

        override fun isItemValid(slot: Int, stack: ItemStack) = false
    }

    private val itemLazy = LazyOptional.of { outlet }
    private var isFull = false
    private var sentAirflow = 0.0

    @ClientOnly
    var airflow = 0.0
        private set

    @ClientOnly
    var fanAngle = 0.0
        private set

    @ClientOnly
    var lastFanAngle = 0.0
        private set

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            itemLazy.cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        itemLazy.invalidate()
    }

    @ServerOnly
    fun update() {
        val airflow = cell.airflow

        isFull = false

        if (airflow > MIN_AIRFLOW) {
            findItems(options.reach * airflow).forEach {
                collect(it, airflow)
            }
        }

        if (level!!.gameTime % DELIVERY_INTERVAL == 0L) {
            inventory.deliverItems(level!!, blockPos.relative(facing), facing, 0 until SLOT_COUNT)
        }

        if (!airflow.approxEq(sentAirflow, AIRFLOW_TOLERANCE)) {
            sentAirflow = airflow
            sendAirflow()
        }
    }

    private fun findItems(reach: Double) = level!!
        .getEntitiesOfClass(ItemEntity::class.java, AABB.ofSize(inlet, 0.0, 0.0, 0.0).inflate(reach)) {
            it.isAlive && !it.persistentData.getBoolean(PREVENT_REMOTE_MOVEMENT) && it.position().closerThan(inlet, reach)
        }
        .sortedBy { it.distanceToSqr(inlet) }
        .take(MAX_ITEMS)
        .filter { isExposed(it) }

    private fun isExposed(item: ItemEntity): Boolean {
        val hit = level!!.clip(
            ClipContext(item.boundingBox.center, inlet, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, item)
        )

        return hit.type == HitResult.Type.MISS || hit.blockPos == blockPos
    }

    private fun collect(item: ItemEntity, airflow: Double) {
        val remainder = ItemHandlerHelper.insertItemStacked(inventory, item.item, true)

        if (remainder.count == item.item.count) {
            isFull = true
            return
        }

        if (!item.position().closerThan(inlet, COLLECTING_DISTANCE)) {
            pull(item, airflow)
            return
        }

        ItemHandlerHelper.insertItemStacked(inventory, item.item.copy(), false)

        if (remainder.isEmpty) {
            item.discard()
        }
        else {
            item.item = remainder
        }

        level!!.playSound(null, blockPos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.1f, 0.6f)
    }

    private fun pull(item: ItemEntity, airflow: Double) {
        val offset = inlet - item.position()
        val speed = options.pullSpeed * airflow * (1.0 - SPEED_LOSS * offset.length() / options.reach)
        val velocity = offset.normalize() * speed

        val lift = if (item.horizontalCollision) {
            LIFT
        }
        else {
            0.0
        }

        item.deltaMovement = Vec3(velocity.x, velocity.y + lift, velocity.z)

        if ((level!!.gameTime + item.id) % SYNCHRONIZATION_INTERVAL == 0L) {
            item.hasImpulse = true
        }
    }

    @ServerOnly
    fun giveContents(player: Player) {
        for (slot in 0 until SLOT_COUNT) {
            ItemHandlerHelper.giveItemToPlayer(player, inventory.extractItem(slot, Item.MAX_STACK_SIZE, false))
        }
    }

    @ServerOnly
    fun dropContents() {
        for (slot in 0 until SLOT_COUNT) {
            Containers.dropItemStack(
                level!!,
                blockPos.x.toDouble(), blockPos.y.toDouble(), blockPos.z.toDouble(),
                inventory.getStackInSlot(slot)
            )
        }
    }

    @ServerOnly
    private fun sendAirflow() {
        sendBulkPacket(AirflowPacket::serialize, AirflowPacket(sentAirflow))
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        sendAirflow()

        return super.getUpdateTag()
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<AirflowPacket>(AirflowPacket::deserialize) {
            airflow = it.airflow
        }
    }

    @ClientOnly
    fun clientTick() {
        lastFanAngle = fanAngle
        fanAngle += airflow * FAN_SPEED

        if (fanAngle > 2.0 * PI) {
            fanAngle -= 2.0 * PI
            lastFanAngle -= 2.0 * PI
        }
    }

    val status: SuctionCollectorStatus
        get() = cell.fault?.let { SuctionCollectorStatus.of(it) }
            ?: if (isFull) {
                SuctionCollectorStatus.Full
            }
            else {
                SuctionCollectorStatus.Working
            }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(INVENTORY, inventory.serializeNBT())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        inventory.deserializeNBT(pTag.getCompound(INVENTORY))
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)
        builder.quantityInput(cell.inputPower)
    }

    private data class AirflowPacket(val airflow: Double) {
        companion object {
            fun serialize(packet: AirflowPacket, buffer: FriendlyByteBuf) {
                buffer.writeFloat(packet.airflow.toFloat())
            }

            fun deserialize(buffer: FriendlyByteBuf) = AirflowPacket(buffer.readFloat().toDouble())
        }
    }

    companion object {
        const val SLOT_COUNT = 9
        private const val INVENTORY = "inventory"
        private const val PREVENT_REMOTE_MOVEMENT = "PreventRemoteMovement"
        private const val MIN_AIRFLOW = 0.1
        private const val AIRFLOW_TOLERANCE = 0.04
        private const val DELIVERY_INTERVAL = 4L
        private const val SYNCHRONIZATION_INTERVAL = 3L
        private const val MAX_ITEMS = 64
        private const val COLLECTING_DISTANCE = 1.35
        private const val SPEED_LOSS = 0.6
        private const val LIFT = 0.25
        private const val FAN_SPEED = 1.1
    }
}

class SuctionCollectorBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: SuctionCollectorBlockEntity,
    partialTick: Float
) : AnimatedMachineVisual<SuctionCollectorBlockEntity>(ctx, blockEntity, partialTick) {
    private val fan = createInstance(FlwModels.SUCTION_COLLECTOR_FAN)

    override val facing: Direction
        get() = blockEntity.facing

    init {
        createInstance(FlwModels.SUCTION_COLLECTOR_BODY).toMachineFrame().setChanged()
        pose()
    }

    override fun spannedSections(): LongSet {
        val result = LongOpenHashSet()

        BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1)).forEach {
            result.add(SectionPos.asLong(it))
        }

        return result
    }

    override fun pose() {
        val partialTick = Minecraft.getInstance().partialTick
        val angle = blockEntity.lastFanAngle + (blockEntity.fanAngle - blockEntity.lastFanAngle) * partialTick

        fan.toMachineFrame()
            .translate(0.5, 0.0, 0.5)
            .rotateY(angle.toFloat())
            .translate(-0.5, 0.0, -0.5)
            .setChanged()
    }
}
