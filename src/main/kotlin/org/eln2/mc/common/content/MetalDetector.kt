package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundSource
import net.minecraft.tags.TagKey
import net.minecraft.util.Mth
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.phys.Vec3
import net.minecraftforge.registries.ForgeRegistries
import org.ageseries.libage.data.*
import org.eln2.mc.Eln2Config
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.resource
import java.util.UUID
import kotlin.math.ceil

data class MetalDetectorModel(val powerDemand: Quantity<Power>, val range: Double) {
    fun getProximity(distance: Double) = (1.0 - distance / range).coerceIn(0.0, 1.0)

    fun getBeepInterval(distance: Double) =
        Mth.lerp(getProximity(distance), SLOWEST_BEEP_INTERVAL, FASTEST_BEEP_INTERVAL).toInt()

    companion object {
        private const val SLOWEST_BEEP_INTERVAL = 24.0
        private const val FASTEST_BEEP_INTERVAL = 2.0
    }
}

class MetalDetectorSession(val player: ServerPlayer, val model: MetalDetectorModel) : InventoryPowerConsumer {
    override val priority = InventoryPowerPriority.Normal

    var oreDistance: Double? = null
        private set

    var isPowered = false
        private set

    var beepCount = 0
        private set

    private var receivedEnergy = 0.0
    private var hasReportedLackOfPower = false
    private var ticksUntilSearch = 0
    private var ticksSinceBeep = 0

    override fun powerDemand() = model.powerDemand

    override fun receivePower(granted: Quantity<Energy>): Quantity<Energy> {
        receivedEnergy += !granted

        return granted
    }

    override fun preTick() {
        receivedEnergy = 0.0
    }

    override fun postTick(dt: Double) {
        isPowered = receivedEnergy >= !model.powerDemand * dt * MINIMUM_POWER_FRACTION
    }

    fun update() {
        if (!isPowered) {
            oreDistance = null
            ticksUntilSearch = 0
            reportLackOfPower()

            return
        }

        hasReportedLackOfPower = false
        ticksSinceBeep++

        if (ticksUntilSearch-- <= 0) {
            ticksUntilSearch = SEARCH_INTERVAL
            oreDistance = findOreDistance()
        }

        val distance = oreDistance ?: return

        if (ticksSinceBeep >= model.getBeepInterval(distance)) {
            ticksSinceBeep = 0
            beep(distance)
        }
    }

    private fun findOreDistance(): Double? {
        val origin = player.eyePosition
        val ore = OreSearch.findNearest(player.level(), origin, model.range, MetalDetectorItem.METAL_ORES)
            ?: return null

        return Vec3.atCenterOf(ore).distanceTo(origin)
    }

    private fun beep(distance: Double) {
        beepCount++

        player.level().playSound(
            null, player.x, player.y, player.z, Eln2Tools.METAL_DETECTOR_SOUND.get(), SoundSource.PLAYERS,
            VOLUME, Mth.lerp(model.getProximity(distance), LOWEST_PITCH, HIGHEST_PITCH).toFloat()
        )
    }

    private fun reportLackOfPower() {
        if (hasReportedLackOfPower) {
            return
        }

        hasReportedLackOfPower = true

        player.displayClientMessage(
            Component.translatable("message.$MODID.metal_detector.no_power").withStyle(ChatFormatting.RED), true
        )
    }

    companion object {
        private const val SEARCH_INTERVAL = 5
        private const val MINIMUM_POWER_FRACTION = 0.5
        private const val VOLUME = 0.3f
        private const val LOWEST_PITCH = 0.8
        private const val HIGHEST_PITCH = 1.6
    }
}

class MetalDetectorItem(val model: MetalDetectorModel) : Item(Properties().stacksTo(1)) {
    override fun isBarVisible(pStack: ItemStack): Boolean {
        val player = Minecraft.getInstance().player ?: return false

        return findBestBatteryCharge(player) != null
    }

    override fun getBarWidth(pStack: ItemStack): Int {
        val player = Minecraft.getInstance().player ?: return 0
        val charge = findBestBatteryCharge(player) ?: return 0

        return ceil(charge * MAX_BAR_WIDTH).toInt().coerceIn(0, MAX_BAR_WIDTH)
    }

    override fun getBarColor(pStack: ItemStack) = BAR_COLOR

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltipComponents, pIsAdvanced)

        pTooltipComponents.add(
            Component.translatable("tooltip.$MODID.metal_detector.purpose", model.range.toInt())
                .withStyle(ChatFormatting.GRAY)
        )

        pTooltipComponents.add(
            Component.translatable("tooltip.$MODID.metal_detector.power")
                .append(": ")
                .append(
                    Component.literal(Eln2Config.clientConfig.classifyWithOverride(model.powerDemand))
                        .withStyle(ChatFormatting.GRAY)
                )
                .withStyle(ChatFormatting.YELLOW)
        )
    }

    companion object {
        private const val MAX_BAR_WIDTH = 13
        private const val BAR_COLOR = 0x60C4E8

        val METAL_ORES: TagKey<Block> = TagKey.create(ForgeRegistries.BLOCKS.registryKey, resource("metal_ores"))

        private val sessions = HashMap<UUID, MetalDetectorSession>()

        fun getSession(player: ServerPlayer) = sessions[player.uuid]

        fun clearAll() = sessions.clear()

        fun clearPlayer(uuid: UUID) {
            sessions.remove(uuid)
        }

        private fun findHeldModel(player: Player) =
            (player.mainHandItem.item as? MetalDetectorItem ?: player.offhandItem.item as? MetalDetectorItem)?.model

        fun onPlayerTickEnd(player: ServerPlayer) {
            val model = findHeldModel(player)
            val session = sessions[player.uuid]

            if (session != null && session.model === model) {
                session.update()

                return
            }

            if (session != null) {
                sessions.remove(player.uuid)
                PlayerPowerManager.unregisterConsumer(player, session)
            }

            if (model != null) {
                sessions[player.uuid] = MetalDetectorSession(player, model).also {
                    PlayerPowerManager.registerConsumer(player, it)
                }
            }
        }
    }
}
