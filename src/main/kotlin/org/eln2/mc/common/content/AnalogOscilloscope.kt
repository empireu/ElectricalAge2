package org.eln2.mc.common.content

import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.MenuProvider
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.item.ItemStack
import net.minecraftforge.network.NetworkHooks
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.Locator
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.VOLT
import org.ageseries.libage.data.classify
import org.ageseries.libage.mathematics.geometry.Rotation3d
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.ElectricalPin
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.*
import org.eln2.mc.client.render.foundation.*
import org.eln2.mc.common.blocks.foundation.AdditionalRenderingPart
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.grids.GridConnectionCell
import org.eln2.mc.common.grids.GridMaterialCategory
import org.eln2.mc.common.grids.GridNode
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.ServerSidePacketHandlerBuilder
import org.eln2.mc.common.parts.foundation.*
import org.eln2.mc.extensions.*
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d

class AnalogOscilloscopeObject(cell: AnalogOscilloscopeCell) : ElectricalObject<AnalogOscilloscopeCell>(cell) {
    val inputs = List(CHANNEL_COUNT) {
        Resistor().also { it.resistance = PRECISE_INPUT_RESISTANCE }
    }

    override fun offerPort(neighbor: Locator): ElectricalPin? =
        cell.findChannel(neighbor)?.let { inputs[it].positive }

    override fun offerTerminal(gc: GridConnectionCell, m0: GridConnectionCell.NodeInfo): ElectricalPin? =
        inputs.getOrNull(m0.terminal)?.positive

    override fun addComponents(circuit: ElectricalComponentSet) {
        inputs.forEach { circuit.add(it) }
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)
        inputs.forEach { map.ground(it.negative) }
    }

    companion object {
        const val CHANNEL_COUNT = 2
        const val INPUT_CORRECTION = 1.0 + SIGNAL_SERIES_RESISTANCE / PRECISE_INPUT_RESISTANCE
    }
}

fun interface AnalogOscilloscopeListener {
    fun accept(samples: List<ScopeSample>)
}

class AnalogOscilloscopeCell(
    ci: CellCreateInfo,
    private val channelMaps: List<MonopoleMap>
) : Cell(ci), SidedElectrical<AnalogOscilloscopeCell> {
    @SimObject
    val electrical = AnalogOscilloscopeObject(this)

    @Node
    val grid = GridNode(this)

    @CrossThreadAccess @Volatile
    var listener: AnalogOscilloscopeListener? = null

    private val batch = ArrayList<ScopeSample>(BATCH_SIZE)
    private var time = 0.0

    fun findChannel(neighbor: Locator) = channelMaps.indexOfFirst { it.evaluates(locator, neighbor) }.takeIf { it >= 0 }

    fun getPotential(channel: Int): Double {
        val potential = electrical.inputs[channel].potential * AnalogOscilloscopeObject.INPUT_CORRECTION

        return if (potential.isFinite()) {
            potential
        }
        else {
            0.0
        }
    }

    override fun getElectricalSizeOnSide(side: Base6Direction3d, neighbor: Locator) =
        if (findChannel(neighbor) != null) {
            ElectricalSize.Signal
        }
        else {
            null
        }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        super.subscribe(subscribers)
        subscribers.addPost(this::sample)
    }

    private fun sample(dt: Double, phase: SimulationPhase) {
        time += dt
        batch.add(ScopeSample(time, getPotential(0), getPotential(1)))

        if (batch.size >= BATCH_SIZE) {
            listener?.accept(batch.toList())
            batch.clear()
        }
    }

    companion object {
        private const val BATCH_SIZE = 5
    }
}

class AnalogOscilloscopePart(
    ci: PartCreateInfo,
    provider: RegistryObject<CellProvider<AnalogOscilloscopeCell>>
) : GridCellPart<AnalogOscilloscopeCell>(ci, provider.get()),
    AdditionalRenderingPart,
    ConnectedPart,
    ComponentDisplay,
    MenuProvider
{
    val firstInput = defineInput(2.6, Eln2Signal.OSCILLOSCOPE_FIRST_COLOR)
    val secondInput = defineInput(5.8, Eln2Signal.OSCILLOSCOPE_SECOND_COLOR)

    @ServerOnly @CrossThreadAccess @Volatile
    var serverSettings = ScopeSettings()
        private set

    @ClientOnly
    val beam by lazy { ScopeBeam() }

    @ClientOnly
    private val playback by lazy { ScopePlayback(beam) }

    @ClientOnly
    private var lastFrame = System.nanoTime()

    @ClientOnly
    private var lastChange = Long.MIN_VALUE

    @ClientOnly
    private val connectedRenderStateImplementation = ConnectedPartRenderStateImpl.createIfApplicable(this)

    @ClientOnly
    override val connectedRenderState: ConnectedPartRenderState
        get() = connectedRenderStateImplementation!!

    private fun defineInput(x: Double, color: MyColor) = defineCellBoxTerminalBB(
        x, 1.6, 14.0,
        1.6, 1.6, 1.0,
        highlightColor = color,
        categories = listOf(GridMaterialCategory.SignalGrid)
    )

    override fun getSyncTag() = ConnectedPart.pack(this)

    @ClientOnly
    override fun handleSyncTag(tag: CompoundTag) {
        connectedRenderStateImplementation!!.set(getConnectedPartsFromTag(tag))
    }

    override fun onConnectivityChanged() = this.setSyncDirty()

    @ServerOnly
    override fun getServerSaveTag(): CompoundTag = super.getServerSaveTag().also {
        it.putByteArray(SETTINGS, serverSettings.pack())
    }

    @ServerOnly
    override fun loadServerSaveTag(tag: CompoundTag) {
        super.loadServerSaveTag(tag)
        ScopeSettings.unpack(tag.getByteArray(SETTINGS))?.let { serverSettings = it }
    }

    @ServerOnly
    override fun onCellAcquired() {
        super.onCellAcquired()
        cell.listener = AnalogOscilloscopeListener {
            sendBulkPacket(SamplePacket::serialize, SamplePacket(serverSettings, it))
        }
    }

    @ServerOnly
    override fun onCellReleased() {
        super.onCellReleased()
        cell.listener = null
    }

    @ClientOnly
    override fun setupPacketsOnClient(builder: ClientSidePacketHandlerBuilder) {
        super.setupPacketsOnClient(builder)

        builder.withHandler<SamplePacket>(SamplePacket::deserialize) { packet ->
            if (System.nanoTime() - lastChange > SETTINGS_HOLD) {
                beam.settings = packet.settings
            }

            packet.samples.forEach(playback::enqueue)
        }
    }

    @ServerOnly
    override fun setupPacketsOnServer(builder: ServerSidePacketHandlerBuilder) {
        builder.withHandler(SettingsPacket::deserialize) { packet, sender ->
            if (isAllowedToSendGUIChanges(sender)) {
                serverSettings = packet.settings
                setSaveDirty()
            }
        }
    }

    @ClientOnly
    fun changeSettings(settings: ScopeSettings) {
        val sanitized = settings.sanitized()

        lastChange = System.nanoTime()
        beam.settings = sanitized
        sendPacketToServer(SettingsPacket::serialize, SettingsPacket(sanitized))
    }

    @ClientOnly
    fun updateBeam(): Double {
        val now = System.nanoTime()

        playback.advance((now - lastFrame) * 1e-9)
        lastFrame = now

        return playback.time
    }

    @ClientOnly
    override fun levelRender(context: AdditionalRenderingPart.Context) {
        val time = updateBeam()

        if (time.isNaN()) {
            return
        }

        val poseStack = context.poseStack
        val (x, y, z) = partOffsetTable[placement.face.get3DDataValue()]

        poseStack.pushPose()
        poseStack.translate(x, y, z)
        poseStack.mulPose(placement.face.rotationFast)
        poseStack.mulPose(Rotation3d.exp(Vector3d.unitY * placement.facing.angle))
        poseStack.translate((SCREEN_LEFT - 8.0) / 16.0, SCREEN_BOTTOM / 16.0, (SCREEN_FRONT - 8.0) / 16.0)
        ScopeBeamRenderer.drawInWorld(beam, time, poseStack.last().pose(), (SCREEN_DIVISION / 16.0).toFloat())
        poseStack.popPose()
    }

    override fun onUsedBy(context: PartUseInfo): InteractionResult {
        if (context.hand != InteractionHand.MAIN_HAND || !context.player.mainHandItem.isEmpty) {
            return InteractionResult.FAIL
        }

        if (placement.level.isClientSide) {
            return InteractionResult.PASS
        }

        NetworkHooks.openScreen(context.player as ServerPlayer, this) { this.eln2WritePartGuiData(it) }

        return InteractionResult.SUCCESS
    }

    override fun getDisplayName(): Component = Component.translatable("item.$MODID.analog_oscilloscope")

    override fun createMenu(pContainerId: Int, pPlayerInventory: Inventory, pPlayer: Player): AbstractContainerMenu =
        AnalogOscilloscopeMenu(pContainerId, this)

    override fun submitDisplay(builder: ComponentDisplayList) {
        for (channel in 0 until AnalogOscilloscopeObject.CHANNEL_COUNT) {
            val potential = Quantity(cell.getPotential(channel), VOLT).classify()

            builder.add(Component.translatable("waila.$MODID.analog_oscilloscope.input", channel + 1, potential))
        }
    }

    private class SamplePacket(val settings: ScopeSettings, val samples: List<ScopeSample>) {
        companion object {
            private const val MAX_SAMPLES = 64

            fun serialize(packet: SamplePacket, buffer: FriendlyByteBuf) {
                buffer.writeByteArray(packet.settings.pack())
                buffer.writeVarInt(packet.samples.size)

                packet.samples.forEach {
                    buffer.writeDouble(it.time)
                    buffer.writeFloat(it.first.toFloat())
                    buffer.writeFloat(it.second.toFloat())
                }
            }

            fun deserialize(buffer: FriendlyByteBuf): SamplePacket {
                val settings = readSettings(buffer)
                val count = buffer.readVarInt()

                require(count in 0..MAX_SAMPLES) { "Invalid number of samples $count" }

                return SamplePacket(settings, List(count) {
                    ScopeSample(buffer.readDouble(), buffer.readFloat().toDouble(), buffer.readFloat().toDouble())
                })
            }
        }
    }

    class SettingsPacket(val settings: ScopeSettings) {
        companion object {
            fun serialize(packet: SettingsPacket, buffer: FriendlyByteBuf) {
                buffer.writeByteArray(packet.settings.pack())
            }

            fun deserialize(buffer: FriendlyByteBuf) = SettingsPacket(readSettings(buffer))
        }
    }

    companion object {
        private const val SETTINGS = "settings"
        private const val SETTINGS_HOLD = 500_000_000L
        private const val SCREEN_LEFT = 2.3
        private const val SCREEN_BOTTOM = 4.2
        private const val SCREEN_FRONT = 14.13
        private const val SCREEN_DIVISION = 0.7

        private fun readSettings(buffer: FriendlyByteBuf) = requireNotNull(
            ScopeSettings.unpack(buffer.readByteArray(ScopeSettings.PACKED_SIZE))
        ) { "Invalid settings of an oscilloscope" }
    }
}

class AnalogOscilloscopeMenu(
    pContainerId: Int,
    val part: AnalogOscilloscopePart?
) : AbstractContainerMenu(Eln2Signal.ANALOG_OSCILLOSCOPE_MENU.get(), pContainerId) {
    override fun quickMoveStack(pPlayer: Player, pIndex: Int): ItemStack = ItemStack.EMPTY

    override fun stillValid(pPlayer: Player) = part.stillValid(pPlayer)
}
