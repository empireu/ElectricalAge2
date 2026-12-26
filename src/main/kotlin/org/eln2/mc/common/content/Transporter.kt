@file:Suppress("unused", "MemberVisibilityCanBePrivate")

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
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.resources.ResourceKey
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.server.level.TicketType
import net.minecraft.sounds.SoundEvent
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.HangingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.event.entity.EntityTeleportEvent
import org.ageseries.libage.data.*
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.ElectricArc
import org.eln2.mc.client.render.foundation.ElectricArcRenderer
import org.eln2.mc.client.render.foundation.ElectricArcs
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.extensions.minus
import org.eln2.mc.extensions.plus
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.PI
import kotlin.math.sin

//#region Model

data class TransporterOptions(
    val charge: ChargeableLoadOptions,
    val baseEnergy: Quantity<Energy>,
    val energyPerCubicMeter: Quantity<Energy>,
    val energyPerMeter: Quantity<Energy>,
    val dimensionDistance: Double,
    val receptionEnergy: Quantity<Energy>,
    val duration: Int
) {
    fun transportEnergy(volume: Double, distance: Double) =
        !baseEnergy + !energyPerCubicMeter * volume + !energyPerMeter * distance
}

data class TransporterAddress(val dimension: ResourceKey<Level>, val position: BlockPos) {
    fun distanceTo(other: TransporterAddress, dimensionDistance: Double) = if (dimension == other.dimension) {
        Vec3.atCenterOf(position).distanceTo(Vec3.atCenterOf(other.position))
    }
    else {
        dimensionDistance
    }

    fun describe(): MutableComponent = Component.translatable(
        "text.$MODID.transporter_address",
        position.x, position.y, position.z, dimension.location().path.replace('_', ' ')
    )

    fun saveNbt() = CompoundTag().also {
        it.putString(DIMENSION, dimension.location().toString())
        it.putLong(POSITION, position.asLong())
    }

    companion object {
        private const val DIMENSION = "dimension"
        private const val POSITION = "position"

        fun loadNbt(tag: CompoundTag): TransporterAddress? {
            val dimension = ResourceLocation.tryParse(tag.getString(DIMENSION))

            if (dimension == null || !tag.contains(POSITION)) {
                return null
            }

            return TransporterAddress(
                ResourceKey.create(Registries.DIMENSION, dimension),
                BlockPos.of(tag.getLong(POSITION))
            )
        }
    }
}

data class TransporterDestination(val address: TransporterAddress, val name: String?) {
    fun describe(): MutableComponent = if (name == null) {
        address.describe()
    }
    else {
        Component.literal(name)
    }

    fun saveNbt() = CompoundTag().also {
        it.put(ADDRESS, address.saveNbt())

        if (name != null) {
            it.putString(NAME, name)
        }
    }

    companion object {
        private const val ADDRESS = "address"
        private const val NAME = "name"

        fun loadNbt(tag: CompoundTag): TransporterDestination? {
            val address = TransporterAddress.loadNbt(tag.getCompound(ADDRESS))
                ?: return null

            val name = if (tag.contains(NAME)) {
                tag.getString(NAME)
            }
            else {
                null
            }

            return TransporterDestination(address, name)
        }
    }
}

enum class TransporterOutcome(val translationKey: String) {
    Started("started"),
    Busy("busy"),
    NoDestination("no_destination"),
    Empty("empty"),
    NotEnoughEnergy("not_enough_energy"),
    DestinationMissing("destination_missing"),
    DestinationUnpowered("destination_unpowered"),
    DestinationBlocked("destination_blocked"),
    Completed("completed");
}

enum class TransporterState(val color: Int) {
    NoDestination(0xE04030),
    Charging(0xF0A020),
    Ready(0x30E0C0),
    Working(0xC0F0FF);

    companion object {
        fun serialize(state: TransporterState, buffer: FriendlyByteBuf) {
            buffer.writeEnum(state)
        }

        fun deserialize(buffer: FriendlyByteBuf): TransporterState = buffer.readEnum(TransporterState::class.java)
    }
}

//#endregion

//#region Cell

class TransporterCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    val options: TransporterOptions
) : ChargeableLoadCell(ci, electricalMap, signalMap, options.charge) {
    private var wasTriggered: Boolean? = null

    override val powerCommand get() = 1.0

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        val isTriggered = electrical.isRemoteControlled && electrical.command > TRIGGER_COMMAND
        val isRisingEdge = isTriggered && wasTriggered == false

        wasTriggered = isTriggered

        val blockEntity = container as? TransporterBlockEntity
            ?: return

        if (isRisingEdge) {
            blockEntity.activate()
        }

        blockEntity.serverTick()
    }

    companion object {
        private const val TRIGGER_COMMAND = 0.5
    }
}

//#endregion

//#region Card

class TransporterCardItem : Item(Properties().stacksTo(1)) {
    override fun useOn(pContext: UseOnContext): InteractionResult {
        val transporter = TransporterBlockEntity.find(pContext.level, pContext.clickedPos)
            ?: return InteractionResult.PASS

        if (pContext.level.isClientSide) {
            return InteractionResult.SUCCESS
        }

        record(pContext.itemInHand, transporter, pContext.player)

        return InteractionResult.CONSUME
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        val address = getAddress(pStack)

        val lines = if (address == null) {
            listOf(Component.translatable("tooltip.$MODID.transporter_card.blank"))
        }
        else {
            listOf(
                address.describe(),
                Component.translatable("tooltip.$MODID.transporter_card.select"),
                Component.translatable("tooltip.$MODID.transporter_card.record")
            )
        }

        lines.forEach { pTooltipComponents.add(it.withStyle(ChatFormatting.GRAY)) }
    }

    companion object {
        private const val ADDRESS = "address"

        fun getAddress(stack: ItemStack): TransporterAddress? =
            stack.getTagElement(ADDRESS)?.let { TransporterAddress.loadNbt(it) }

        @ServerOnly
        fun record(stack: ItemStack, transporter: TransporterBlockEntity, player: Player?) {
            stack.addTagElement(ADDRESS, transporter.address.saveNbt())
            player?.displayClientMessage(Component.translatable("message.$MODID.transporter_card.recorded"), true)
        }
    }
}

//#endregion

//#region Block

class TransporterBlock : UprightHorizontalDirectionCellBlock<TransporterCell>() {
    override fun getCellProvider() = Eln2PowerDevices.TRANSPORTER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = TransporterBlockEntity(pPos, pState)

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
            (blockEntity as? TransporterBlockEntity)?.clientTick()
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "destination", "trigger").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.transporter.$it").withStyle(ChatFormatting.GRAY))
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
        val blockEntity = pLevel.getBlockEntity(pPos) as? TransporterBlockEntity
            ?: return InteractionResult.PASS

        return blockEntity.interact(pPlayer, pHand)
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
            (pLevel.getBlockEntity(pPos) as? TransporterBlockEntity)?.destroyDelegates()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

class TransporterBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<TransporterCell>(pos, state, Eln2PowerDevices.TRANSPORTER_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<TransporterBlockEntity>,
    BulkPacketHandlerBlockEntity,
    ChargeLevelConsumer,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2PowerDevices.TRANSPORTER_DELEGATE_MAP.value

    private val options get() = Eln2PowerDevices.TRANSPORTER_OPTIONS

    val address get() = TransporterAddress(level!!.dimension(), blockPos)

    val padCenter: Vec3 = Vec3.atBottomCenterOf(pos) + Vec3.atLowerCornerOf(representativeFacing.normal).scale(PAD_DISTANCE)

    private val padVolume: AABB = AABB.ofSize(
        padCenter.add(0.0, DECK_HEIGHT + PAD_HEADROOM / 2.0, 0.0),
        PAD_SIZE, PAD_HEADROOM + 2.0 * DECK_MARGIN, PAD_SIZE
    )

    @ServerOnly
    var destination: TransporterDestination? = null
        private set

    @ServerOnly
    var outcome: TransporterOutcome? = null
        private set

    @ServerOnly
    private var remainingTicks = 0

    @ServerOnly
    private var waitingTicks = 0

    var state = TransporterState.NoDestination
        private set

    @ClientOnly
    var charge = ChargeLevel.EMPTY
        private set

    @ClientOnly
    var stateTime = 0L
        private set

    @ClientOnly
    val arcs = ElectricArcs()

    override fun onDelegateUse(
        delegate: BlockEntity,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ) = if (pPlayer.getItemInHand(pHand).item is TransporterCardItem) {
        interact(pPlayer, pHand)
    }
    else {
        InteractionResult.PASS
    }

    fun interact(player: Player, hand: InteractionHand): InteractionResult {
        val stack = player.getItemInHand(hand)
        val isCard = stack.item is TransporterCardItem

        if (!isCard && (!stack.isEmpty || hand != InteractionHand.MAIN_HAND)) {
            return InteractionResult.PASS
        }

        if (level!!.isClientSide) {
            return InteractionResult.SUCCESS
        }

        if (isCard) {
            insertCard(stack, player)
        }
        else {
            activate()
        }

        return InteractionResult.CONSUME
    }

    @ServerOnly
    private fun insertCard(stack: ItemStack, player: Player) {
        val address = TransporterCardItem.getAddress(stack)

        if (address == null) {
            TransporterCardItem.record(stack, this, player)
            return
        }

        if (address == this.address) {
            player.displayClientMessage(Component.translatable("message.$MODID.transporter_card.same"), true)
            return
        }

        val name = if (stack.hasCustomHoverName()) {
            stack.hoverName.string
        }
        else {
            null
        }

        selectDestination(TransporterDestination(address, name))

        player.displayClientMessage(
            Component.translatable("message.$MODID.transporter_card.selected", destination!!.describe()),
            true
        )
    }

    @ServerOnly
    fun selectDestination(destination: TransporterDestination) {
        this.destination = destination
        setChanged()
    }

    @ServerOnly
    fun findPassengers(): List<Entity> = level!!.getEntities(null as Entity?, padVolume) {
        it.isAlive && !it.isSpectator && it !is HangingEntity && padVolume.contains(it.position())
    }

    private fun requiredEnergy(passengers: List<Entity>, destination: TransporterDestination) = options.transportEnergy(
        passengers.sumOf { it.bbWidth.toDouble() * it.bbWidth * it.bbHeight },
        address.distanceTo(destination.address, options.dimensionDistance)
    )

    @ServerOnly
    fun activate() {
        if (remainingTicks > 0) {
            report(TransporterOutcome.Busy)
            return
        }

        val destination = this.destination

        if (destination == null) {
            report(TransporterOutcome.NoDestination)
            return
        }

        val passengers = findPassengers()

        if (passengers.isEmpty()) {
            report(TransporterOutcome.Empty)
            return
        }

        if (!checkEnergy(passengers, destination)) {
            return
        }

        val destinationLevel = getLevel(destination.address)

        if (destinationLevel == null) {
            report(TransporterOutcome.DestinationMissing)
            return
        }

        remainingTicks = options.duration
        waitingTicks = 0

        destinationLevel.chunkSource.addRegionTicket(
            TicketType.PORTAL,
            ChunkPos(destination.address.position),
            DESTINATION_TICKET_RADIUS,
            destination.address.position
        )

        play(Eln2PowerDevices.TRANSPORTER_START_SOUND.get())
        report(TransporterOutcome.Started)
        updateState()
    }

    private fun checkEnergy(passengers: List<Entity>, destination: TransporterDestination): Boolean {
        val energy = requiredEnergy(passengers, destination)

        if (!cell.storedEnergy >= energy) {
            return true
        }

        report(
            TransporterOutcome.NotEnoughEnergy,
            Quantity<Energy>(energy).classify(),
            cell.storedEnergy.classify()
        )

        return false
    }

    private fun getLevel(address: TransporterAddress) = (level as ServerLevel).server.getLevel(address.dimension)

    @ServerOnly
    fun serverTick() {
        if (remainingTicks > 1) {
            remainingTicks--
        }
        else if (remainingTicks == 1) {
            complete()
        }

        if (level!!.gameTime % STATE_INTERVAL == 0L) {
            updateState()
        }
    }

    @ServerOnly
    private fun complete() {
        val destination = this.destination
        val destinationLevel = destination?.let { getLevel(it.address) }

        if (destination == null || destinationLevel == null) {
            abort(TransporterOutcome.DestinationMissing)
            return
        }

        val isDestinationActive = destinationLevel.isPositionEntityTicking(destination.address.position)

        if (!isDestinationActive && waitingTicks < MAX_WAITING_TICKS) {
            waitingTicks++
            return
        }

        val receiver = if (isDestinationActive) {
            destinationLevel.getBlockEntity(destination.address.position) as? TransporterBlockEntity
        }
        else {
            null
        }

        if (receiver == null || !receiver.hasCell) {
            abort(TransporterOutcome.DestinationMissing)
            return
        }

        if (receiver.cell.storedEnergy < options.receptionEnergy) {
            abort(TransporterOutcome.DestinationUnpowered)
            return
        }

        val passengers = findPassengers()

        if (passengers.isEmpty()) {
            abort(TransporterOutcome.Empty)
            return
        }

        remainingTicks = 0

        if (!checkEnergy(passengers, destination)) {
            updateState()
            return
        }

        val targets = passengers.associateWith { receiver.arrivalPosition(this, it) }

        if (targets.any { (entity, target) -> !receiver.hasRoomFor(entity, target) }) {
            abort(TransporterOutcome.DestinationBlocked)
            return
        }

        passengers.forEach { it.unRide() }

        val departures = passengers
            .filter { it.canChangeDimensions() }
            .map { EntityTeleportEvent(it, targets[it]!!.x, targets[it]!!.y, targets[it]!!.z) }
            .filter { !MinecraftForge.EVENT_BUS.post(it) }

        if (departures.isEmpty()) {
            abort(TransporterOutcome.Empty)
            return
        }

        cell.store(-requiredEnergy(departures.map { it.entity }, destination))
        receiver.cell.store(-!options.receptionEnergy)
        transport(departures, receiver)
        updateState()
    }

    private fun abort(outcome: TransporterOutcome) {
        remainingTicks = 0
        report(outcome)
        updateState()
    }

    private fun arrivalPosition(origin: TransporterBlockEntity, entity: Entity): Vec3 {
        val offset = entity.position() - origin.padCenter

        return padCenter + offset.yRot(-turnFrom(origin) * (PI / 180.0).toFloat()).add(0.0, DECK_MARGIN, 0.0)
    }

    private fun turnFrom(origin: TransporterBlockEntity) =
        representativeFacing.toYRot() - origin.representativeFacing.toYRot()

    private fun hasRoomFor(entity: Entity, position: Vec3) =
        level!!.noCollision(entity, entity.boundingBox.move(position - entity.position()))

    @ServerOnly
    private fun transport(departures: List<EntityTeleportEvent>, receiver: TransporterBlockEntity) {
        val receiverLevel = receiver.level as ServerLevel
        val turn = receiver.turnFrom(this)

        showFlash()
        play(Eln2PowerDevices.TRANSPORTER_RELEASE_SOUND.get())
        report(TransporterOutcome.Completed)

        for (event in departures) {
            val entity = event.entity

            entity.deltaMovement = Vec3.ZERO
            entity.resetFallDistance()

            entity.teleportTo(
                receiverLevel,
                event.targetX, event.targetY, event.targetZ,
                emptySet(),
                entity.yRot + turn,
                entity.xRot
            )

            if (entity is ServerPlayer) {
                Milestone.Transported.reach(entity)
            }
        }

        receiver.showFlash()
        receiver.play(Eln2PowerDevices.TRANSPORTER_RELEASE_SOUND.get())
    }

    @ServerOnly
    private fun showFlash() {
        (level as ServerLevel).sendParticles(
            ParticleTypes.END_ROD,
            padCenter.x, padCenter.y + 1.4, padCenter.z,
            FLASH_PARTICLES,
            0.7, 0.8, 0.7,
            0.06
        )
    }

    @ServerOnly
    private fun play(sound: SoundEvent) {
        level!!.playSound(null, padCenter.x, padCenter.y + 1.0, padCenter.z, sound, SoundSource.BLOCKS, 1.0f, 1.0f)
    }

    @ServerOnly
    private fun report(outcome: TransporterOutcome, vararg arguments: Any) {
        this.outcome = outcome

        val message = Component.translatable("message.$MODID.transporter.${outcome.translationKey}", *arguments)

        (level as ServerLevel).players()
            .filter { it.position().closerThan(padCenter, MESSAGE_RADIUS) }
            .forEach { it.displayClientMessage(message, true) }
    }

    @ServerOnly
    private fun updateState() {
        val destination = this.destination

        val state = when {
            remainingTicks > 0 -> TransporterState.Working
            destination == null -> TransporterState.NoDestination
            !cell.storedEnergy < requiredEnergy(findPassengers(), destination) -> TransporterState.Charging
            else -> TransporterState.Ready
        }

        if (state != this.state) {
            this.state = state
            sendState()
        }
    }

    @ServerOnly
    private fun sendState() {
        sendBulkPacket(TransporterState::serialize, state)
    }

    @ServerOnly
    override fun sendChargeLevel(level: ChargeLevel) {
        sendBulkPacket(ChargeLevel::serialize, level)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendChargeLevel(cell.chargeLevel)
            sendState()
        }

        return super.getUpdateTag()
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<ChargeLevel>(ChargeLevel::deserialize) {
            charge = it
        }

        handler.withHandler<TransporterState>(TransporterState::deserialize) {
            state = it
            stateTime = level!!.gameTime
        }
    }

    @ClientOnly
    fun workingProgress(partialTick: Double) = if (state == TransporterState.Working) {
        ((level!!.gameTime - stateTime + partialTick) / options.duration).coerceIn(0.0, 1.0)
    }
    else {
        0.0
    }

    @ClientOnly
    fun clientTick() {
        val level = this.level!!
        val random = level.random

        arcs.removeExpired(level.gameTime)

        val progress = workingProgress(0.0)

        if (progress <= 0.0) {
            return
        }

        if (random.nextDouble() < ARC_RATE * (0.3 + progress)) {
            val corner = Vec3.atLowerCornerOf(blockPos)
            val center = padCenter - corner

            val start = center.add(
                if (random.nextBoolean()) EMITTER_DISTANCE else -EMITTER_DISTANCE,
                EMITTER_HEIGHT,
                if (random.nextBoolean()) EMITTER_DISTANCE else -EMITTER_DISTANCE
            )

            val end = center.add(
                (random.nextDouble() - 0.5) * 1.6,
                DECK_HEIGHT + random.nextDouble() * 1.8,
                (random.nextDouble() - 0.5) * 1.6
            )

            arcs.add(ElectricArc(listOf(start, end), ARC_THICKNESS, level.gameTime, ARC_LIFETIME))
        }

        if (random.nextDouble() < PARTICLE_RATE * progress) {
            level.addParticle(
                ParticleTypes.END_ROD,
                padCenter.x + (random.nextDouble() - 0.5) * 2.0,
                padCenter.y + DECK_HEIGHT,
                padCenter.z + (random.nextDouble() - 0.5) * 2.0,
                0.0, 0.05 + 0.15 * progress, 0.0
            )
        }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)

        destination?.also {
            pTag.put(DESTINATION, it.saveNbt())
        }
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        destination = TransporterDestination.loadNbt(pTag.getCompound(DESTINATION))
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        val destination = this.destination

        builder.add(
            Component.translatable("waila.$MODID.transporter_destination").append(": ").append(
                destination?.describe() ?: Component.translatable("waila.$MODID.transporter_destination.none")
            )
        )

        builder.charge(cell.chargeLevel.fraction)
        builder.quantityInput(cell.inputPower)

        if (destination != null) {
            builder.translateRow(
                "transporter_energy",
                Quantity<Energy>(requiredEnergy(findPassengers(), destination)).classify()
            )
        }

        cell.fault?.also {
            builder.add(Component.translatable("waila.$MODID.load_fault.${it.translationKey}"))
        }
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        const val PAD_DISTANCE = 2.0
        const val PAD_SIZE = 2.9
        const val PAD_HEADROOM = 2.5
        const val DECK_HEIGHT = 0.5
        const val EMITTER_DISTANCE = 0.88
        const val EMITTER_HEIGHT = 2.49

        private const val DECK_MARGIN = 0.02
        private const val DESTINATION = "destination"
        private const val DESTINATION_TICKET_RADIUS = 3
        private const val MAX_WAITING_TICKS = 200
        private const val STATE_INTERVAL = 10
        private const val MESSAGE_RADIUS = 8.0
        private const val FLASH_PARTICLES = 16
        private const val ARC_RATE = 0.6
        private const val ARC_THICKNESS = 0.03
        private const val ARC_LIFETIME = 4
        private const val PARTICLE_RATE = 0.4

        fun find(level: Level, position: BlockPos): TransporterBlockEntity? {
            val blockEntity = level.getBlockEntity(position)

            return blockEntity as? TransporterBlockEntity
                ?: (blockEntity as? MultiblockDelegateBlockEntity)?.representativePos?.let {
                    level.getBlockEntity(it) as? TransporterBlockEntity
                }
        }
    }
}

//#endregion

//#region Visual

class TransporterBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: TransporterBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<TransporterBlockEntity>(ctx, blockEntity, partialTick) {
    private val arcs = ElectricArcRenderer(ctx.instancerProvider(), Vec3.atLowerCornerOf(visualPosition))
    private val consoleLight = createGlow(FlwModels.TRANSPORTER_CONSOLE_LIGHT)
    private val padLight = createGlow(FlwModels.TRANSPORTER_PAD_LIGHT)

    private val beams = List(BEAM_COUNT) {
        ctx.instancerProvider()
            .instancer(
                InstanceTypes.TRANSFORMED,
                PartialModelHelper.applyMaterial(FlwModels.ELECTRIC_ARC_SEGMENT, FlwMaterials.LIGHT_BEAM)
            )
            .createInstance()
    }

    init {
        createInstance(FlwModels.TRANSPORTER_CONSOLE).toMachineFrame().setChanged()
        createInstance(FlwModels.TRANSPORTER_PAD).toPadFrame().setChanged()
        consoleLight.toMachineFrame().setChanged()
        padLight.toPadFrame().setChanged()
        pose()
    }

    private fun TransformedInstance.toPadFrame() =
        this.toMachineFrame().translate(0.0, PAD_LIFT, -TransporterBlockEntity.PAD_DISTANCE)

    private fun createGlow(model: PartialModel) = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, PartialModelHelper.applyMaterial(model, FlwMaterials.GLOWING))
        .createInstance()

    private fun TransformedInstance.glow(color: Int, brightness: Double) {
        val red = (color shr 16) and 0xFF
        val green = (color shr 8) and 0xFF
        val blue = color and 0xFF

        this.color((red * brightness).toInt(), (green * brightness).toInt(), (blue * brightness).toInt(), 0xFF)
            .setChanged()
    }

    override fun pose() {
        val partialTick = Minecraft.getInstance().partialTick.toDouble()
        val time = level.gameTime + partialTick
        val progress = blockEntity.workingProgress(partialTick)
        val pulse = 0.5 + 0.5 * sin(time * (0.08 + 0.5 * progress))

        consoleLight.glow(blockEntity.state.color, 0.75 + 0.25 * pulse)

        padLight.glow(
            PAD_COLOR,
            (0.12 + 0.5 * blockEntity.charge.fraction + 0.1 * pulse + 0.4 * progress).coerceIn(0.0, 1.0)
        )

        arcs.pose(blockEntity.arcs.active, level.gameTime)
        poseBeams(progress, time)
    }

    private fun poseBeams(progress: Double, time: Double) {
        if (progress <= 0.0) {
            beams.forEach { it.setZeroTransform().setChanged() }
            return
        }

        val center = Vec3.atLowerCornerOf(visualPosition) + blockEntity.padCenter - Vec3.atLowerCornerOf(pos)
        val bottom = center.y + TransporterBlockEntity.DECK_HEIGHT

        beams.forEachIndexed { index, beam ->
            if (index == 0) {
                val alpha = (0x60 * progress * progress).toInt()

                poseBeam(beam, center, bottom, 1.0 + 0.9 * progress, TransporterBlockEntity.PAD_HEADROOM, alpha)
            }
            else {
                val phase = (time * (0.01 + 0.03 * progress) + index.toDouble() / (BEAM_COUNT - 1)).mod(1.0)
                val alpha = (0xB0 * progress * sin(phase * PI)).toInt()

                poseBeam(
                    beam, center,
                    bottom + phase * TransporterBlockEntity.PAD_HEADROOM,
                    2.2 - 0.5 * phase, SLICE_HEIGHT, alpha
                )
            }
        }
    }

    private fun poseBeam(
        beam: TransformedInstance,
        center: Vec3,
        bottom: Double,
        width: Double,
        height: Double,
        alpha: Int
    ) {
        beam.setIdentityTransform()
            .translate(center.x.toFloat(), bottom.toFloat(), center.z.toFloat())
            .scale(width.toFloat(), height.toFloat(), width.toFloat())
            .translate(-0.5f, 0.0f, -0.5f)
            .colorArgb((alpha.coerceIn(0, 0xFF) shl 24) or BEAM_COLOR)
            .setChanged()
    }

    override fun _delete() {
        super._delete()
        arcs.delete()
        consoleLight.delete()
        padLight.delete()
        beams.forEach { it.delete() }
    }

    companion object {
        private const val PAD_LIFT = 1.0
        private const val PAD_COLOR = 0x70E8FF
        private const val BEAM_COLOR = 0x70C8FF
        private const val BEAM_COUNT = 8
        private const val SLICE_HEIGHT = 0.04
    }
}

//#endregion
