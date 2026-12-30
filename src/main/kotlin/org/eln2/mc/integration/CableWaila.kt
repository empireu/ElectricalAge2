package org.eln2.mc.integration

import net.minecraft.client.Minecraft
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.Level
import net.minecraft.world.phys.HitResult
import net.minecraftforge.fml.ModList
import org.eln2.mc.MODID
import org.eln2.mc.common.grids.GridCableInfoMessage
import org.eln2.mc.common.grids.GridCableInfoRequest
import org.eln2.mc.common.grids.GridCollisions
import org.eln2.mc.common.grids.GridConnection
import org.eln2.mc.common.grids.GridMaterials
import org.eln2.mc.common.network.Networking
import org.eln2.mc.resource
import snownee.jade.api.Accessor
import snownee.jade.api.AccessorImpl
import snownee.jade.api.IJadeProvider
import snownee.jade.api.ITooltip
import snownee.jade.api.IWailaClientRegistration
import snownee.jade.api.config.IWailaConfig
import snownee.jade.api.theme.IThemeHelper
import snownee.jade.api.ui.IElement
import snownee.jade.api.ui.IElementHelper
import java.util.function.Function

/**
 * A cable that the player looks at. Cables are neither blocks nor entities, which are all that Jade knows.
 * */
class CableAccessor(
    level: Level,
    player: Player,
    hit: HitResult,
    isServerConnected: Boolean,
    showsDetails: Boolean,
    val cable: GridConnection
) : AccessorImpl<HitResult>(level, player, CompoundTag(), { hit }, isServerConnected, showsDetails) {
    override fun getPickedResult() = ItemStack(GridMaterials.getGridConnectOrNull(cable.material)!!.get())

    override fun getTarget() = cable

    override fun getAccessorType() = CableAccessor::class.java

    override fun toNetwork(buffer: FriendlyByteBuf) {
        buffer.writeInt(cable.netID)
    }

    override fun verifyData(data: CompoundTag) = CableAccessorHandler.findValues(cable) != null
}

object CableAccessorHandler : Accessor.ClientHandler<CableAccessor>, IJadeProvider {
    private var registration: IWailaClientRegistration? = null

    /**
     * The last answer of the server. It is not in the data of Jade, because the block behind the cable clears that.
     * */
    private var lastMessage: GridCableInfoMessage? = null

    override fun getUid() = resource("grid_cable")

    fun register(registration: IWailaClientRegistration) {
        this.registration = registration
        registration.registerAccessorHandler(CableAccessor::class.java, this)
        registration.addRayTraceCallback { hit, accessor, _ -> findCable(registration, hit) ?: accessor }
    }

    private fun findCable(registration: IWailaClientRegistration, hit: HitResult): CableAccessor? {
        val player = Minecraft.getInstance().player ?: return null
        val cable = GridCollisions.pickVisible(player.level(), player) ?: return null

        if (GridMaterials.getGridConnectOrNull(cable.material) == null) {
            return null
        }

        return CableAccessor(
            player.level(),
            player,
            hit,
            registration.isServerConnected,
            registration.isShowDetailsPressed,
            cable
        )
    }

    fun receive(message: GridCableInfoMessage) {
        lastMessage = message
        registration?.serverData = CompoundTag()
    }

    fun findValues(cable: GridConnection) = lastMessage?.takeIf { it.id == cable.netID }?.components

    override fun shouldDisplay(accessor: CableAccessor) = IWailaConfig.get().general.displayBlocks

    override fun shouldRequestData(accessor: CableAccessor) = true

    override fun requestData(accessor: CableAccessor) = Networking.sendToServer(
        GridCableInfoRequest(accessor.cable.netID)
    )

    override fun getIcon(accessor: CableAccessor): IElement = IElementHelper.get().item(accessor.pickedResult)

    override fun gatherComponents(accessor: CableAccessor, tooltips: Function<IJadeProvider, ITooltip>) {
        val tooltip = tooltips.apply(this)
        val modName = ModList.get().getModContainerById(MODID).get().modInfo.displayName

        tooltip.add(IThemeHelper.get().title(accessor.pickedResult.hoverName))

        findValues(accessor.cable)?.let { unpackComponentList(it).forEach(tooltip::add) }

        tooltip.add(Component.literal(IWailaConfig.get().formatting.modName.format(modName)))
    }
}
