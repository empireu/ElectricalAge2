package org.eln2.mc.common.content.vehicles

import net.minecraft.ChatFormatting
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.ClipContext
import net.minecraft.world.level.Level
import net.minecraft.world.level.gameevent.GameEvent
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.HitResult
import net.minecraftforge.network.NetworkEvent
import org.eln2.mc.MODID
import org.eln2.mc.OnServerThread
import java.util.function.Supplier

class VehicleItem(
    private val entityType: Supplier<out EntityType<out VehicleEntity>>, private val tooltips: List<String>
) : Item(Properties().stacksTo(1)) {
    override fun use(pLevel: Level, pPlayer: Player, pUsedHand: InteractionHand): InteractionResultHolder<ItemStack> {
        val stack = pPlayer.getItemInHand(pUsedHand)
        val hit: BlockHitResult = getPlayerPOVHitResult(pLevel, pPlayer, ClipContext.Fluid.NONE)

        if (hit.type != HitResult.Type.BLOCK) {
            return InteractionResultHolder.pass(stack)
        }

        val vehicle = entityType.get().create(pLevel)
            ?: return InteractionResultHolder.fail(stack)

        vehicle.moveTo(hit.location.x, hit.location.y, hit.location.z, pPlayer.yRot, 0.0f)

        if (!pLevel.noCollision(vehicle, vehicle.boundingBox.deflate(1e-3))) {
            pPlayer.displayClientMessage(Component.translatable("message.$MODID.vehicle.no_space"), true)
            return InteractionResultHolder.fail(stack)
        }

        if (!pLevel.isClientSide) {
            stack.getTagElement(FUEL)?.let { vehicle.loadFuel(it) }
            stack.getTagElement(PARTS)?.let { vehicle.loadParts(it) }
            stack.getTagElement(MARKS)?.let { vehicle.loadMarks(it) }
            stack.getTagElement(ARMOR)?.let { vehicle.loadArmor(it) }

            if (stack.hasCustomHoverName()) {
                vehicle.customName = stack.hoverName
            }

            pLevel.addFreshEntity(vehicle)
            pLevel.gameEvent(pPlayer, GameEvent.ENTITY_PLACE, hit.location)

            if (!pPlayer.abilities.instabuild) {
                stack.shrink(1)
            }
        }

        return InteractionResultHolder.sidedSuccess(stack, pLevel.isClientSide)
    }

    override fun appendHoverText(
        pStack: ItemStack, pLevel: Level?, pTooltipComponents: MutableList<Component>, pIsAdvanced: TooltipFlag
    ) {
        tooltips.forEach {
            pTooltipComponents.add(Component.translatable("tooltip.$MODID.$it").withStyle(ChatFormatting.GRAY))
        }

        if (pStack.getTagElement(PARTS) != null) {
            pTooltipComponents.add(
                Component.translatable("tooltip.$MODID.vehicle.damaged").withStyle(ChatFormatting.RED)
            )
        }

        if (pStack.getTagElement(ARMOR) != null) {
            pTooltipComponents.add(
                Component.translatable("tooltip.$MODID.vehicle.armored").withStyle(ChatFormatting.AQUA)
            )
        }
    }

    companion object {
        const val FUEL = "fuel"
        const val PARTS = "parts"
        const val MARKS = "marks"
        const val ARMOR = "armor"
    }
}

enum class VehicleSwitch(val id: String) {
    Engine("engine"),
    Headlights("headlights")
}

class VehicleSwitchMessage(val switch: VehicleSwitch, val isOn: Boolean) {
    @OnServerThread
    fun apply(player: ServerPlayer) {
        val vehicle = player.vehicle as? VehicleEntity

        if (vehicle == null || vehicle.controllingPassenger !== player) {
            return
        }

        when (switch) {
            VehicleSwitch.Engine -> vehicle.setIgnition(isOn)
            VehicleSwitch.Headlights -> vehicle.setHeadlights(isOn)
        }
    }

    companion object {
        fun encode(message: VehicleSwitchMessage, buffer: FriendlyByteBuf) {
            buffer.writeEnum(message.switch)
            buffer.writeBoolean(message.isOn)
        }

        fun decode(buffer: FriendlyByteBuf) =
            VehicleSwitchMessage(buffer.readEnum(VehicleSwitch::class.java), buffer.readBoolean())

        fun handle(message: VehicleSwitchMessage, supplier: Supplier<NetworkEvent.Context>) {
            val context = supplier.get()

            context.enqueueWork {
                context.sender?.let { message.apply(it) }
            }

            context.packetHandled = true
        }
    }
}
