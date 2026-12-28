package org.eln2.mc.common.content.guns

import net.minecraft.core.BlockPos
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.util.Mth
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import net.minecraftforge.network.NetworkEvent
import org.eln2.mc.client.guns.GunEffects
import org.eln2.mc.client.guns.GunMounts
import java.util.function.Supplier

private fun FriendlyByteBuf.writeGun(gun: GunItem) {
    writeId(BuiltInRegistries.ITEM, gun)
}

private fun FriendlyByteBuf.readGun() = readById<Item>(BuiltInRegistries.ITEM) as GunItem

private fun FriendlyByteBuf.writeShot(shot: GunShot) {
    writeGun(shot.gun)
    writeId(BuiltInRegistries.ITEM, shot.ammunition)
    writeBoolean(shot.isSuppressed)
}

private fun FriendlyByteBuf.readShot() =
    GunShot(readGun(), checkNotNull(readById<Item>(BuiltInRegistries.ITEM)), readBoolean())

private fun FriendlyByteBuf.writeVector(vector: Vec3) {
    writeDouble(vector.x)
    writeDouble(vector.y)
    writeDouble(vector.z)
}

private fun FriendlyByteBuf.readVector() = Vec3(readDouble(), readDouble(), readDouble())

private inline fun Supplier<NetworkEvent.Context>.handleOnMainThread(
    crossinline action: (NetworkEvent.Context) -> Unit
) {
    val context = get()

    context.enqueueWork { action(context) }
    context.packetHandled = true
}

class GunTriggerMessage(val isBeginning: Boolean, val yaw: Float, val pitch: Float, val pulse: Float) {
    companion object {
        fun encode(message: GunTriggerMessage, buffer: FriendlyByteBuf) {
            buffer.writeBoolean(message.isBeginning)
            buffer.writeFloat(message.yaw)
            buffer.writeFloat(message.pitch)
            buffer.writeFloat(message.pulse)
        }

        fun decode(buffer: FriendlyByteBuf) = GunTriggerMessage(
            buffer.readBoolean(), buffer.readFloat(), buffer.readFloat(), buffer.readFloat()
        )

        fun handle(message: GunTriggerMessage, supplier: Supplier<NetworkEvent.Context>) =
            supplier.handleOnMainThread { context ->
                val player = context.sender

                if (player != null && message.yaw.isFinite() && message.pitch.isFinite() && message.pulse.isFinite()) {
                    if (message.isBeginning) {
                        GunShooters.beginSequence(player)
                    }
                    else {
                        val pitch = Mth.clamp(message.pitch, -90.0f, 90.0f)
                        val direction = Vec3.directionFromRotation(pitch, Mth.wrapDegrees(message.yaw))

                        GunShooters.fire(player, direction, message.pulse.toDouble().coerceIn(0.0, 1.0))
                    }
                }
            }
    }
}

class GunSwitchMessage(val slot: AttachmentSlot, val isOn: Boolean) {
    companion object {
        fun encode(message: GunSwitchMessage, buffer: FriendlyByteBuf) {
            buffer.writeEnum(message.slot)
            buffer.writeBoolean(message.isOn)
        }

        fun decode(buffer: FriendlyByteBuf) =
            GunSwitchMessage(buffer.readEnum(AttachmentSlot::class.java), buffer.readBoolean())

        fun handle(message: GunSwitchMessage, supplier: Supplier<NetworkEvent.Context>) =
            supplier.handleOnMainThread { context ->
                val stack = context.sender?.mainHandItem

                if (stack?.item is GunItem) {
                    GunAttachments.setSwitchedOn(stack, message.slot, message.isOn)
                }
            }
    }
}

/**
 * Asks the server to reload the held gun.
 * */
object GunReloadRequest {
    fun encode(message: GunReloadRequest, buffer: FriendlyByteBuf) { }

    fun decode(buffer: FriendlyByteBuf) = GunReloadRequest

    fun handle(message: GunReloadRequest, supplier: Supplier<NetworkEvent.Context>) =
        supplier.handleOnMainThread { context ->
            context.sender?.let { GunShooters.beginReload(it) }
        }
}

class GunReloadMessage(val gunner: GunnerReference, val gun: GunItem, val isStarted: Boolean) {
    companion object {
        fun encode(message: GunReloadMessage, buffer: FriendlyByteBuf) {
            buffer.writeGunner(message.gunner)
            buffer.writeGun(message.gun)
            buffer.writeBoolean(message.isStarted)
        }

        fun decode(buffer: FriendlyByteBuf) =
            GunReloadMessage(buffer.readGunner(), buffer.readGun(), buffer.readBoolean())

        fun handle(message: GunReloadMessage, supplier: Supplier<NetworkEvent.Context>) =
            supplier.handleOnMainThread { GunEffects.onReload(message) }
    }
}

class GunSequenceMessage(val gunner: GunnerReference, val gun: GunItem, val isStarted: Boolean) {
    companion object {
        fun encode(message: GunSequenceMessage, buffer: FriendlyByteBuf) {
            buffer.writeGunner(message.gunner)
            buffer.writeGun(message.gun)
            buffer.writeBoolean(message.isStarted)
        }

        fun decode(buffer: FriendlyByteBuf) =
            GunSequenceMessage(buffer.readGunner(), buffer.readGun(), buffer.readBoolean())

        fun handle(message: GunSequenceMessage, supplier: Supplier<NetworkEvent.Context>) =
            supplier.handleOnMainThread { GunEffects.onSequence(message) }
    }
}

class GunShotMessage(
    val gunner: GunnerReference,
    val projectileId: Int,
    val shot: GunShot,
    val start: Vec3,
    val velocity: Vec3
) {
    companion object {
        fun encode(message: GunShotMessage, buffer: FriendlyByteBuf) {
            buffer.writeGunner(message.gunner)
            buffer.writeVarInt(message.projectileId)
            buffer.writeShot(message.shot)
            buffer.writeVector(message.start)
            buffer.writeVector(message.velocity)
        }

        fun decode(buffer: FriendlyByteBuf) = GunShotMessage(
            buffer.readGunner(), buffer.readVarInt(), buffer.readShot(), buffer.readVector(), buffer.readVector()
        )

        fun handle(message: GunShotMessage, supplier: Supplier<NetworkEvent.Context>) =
            supplier.handleOnMainThread { GunEffects.onShot(message) }
    }
}

/**
 * Turns the gun of a mount.
 * */
class GunAimMessage(val position: BlockPos, val yaw: Float, val pitch: Float) {
    companion object {
        fun encode(message: GunAimMessage, buffer: FriendlyByteBuf) {
            buffer.writeBlockPos(message.position)
            buffer.writeFloat(message.yaw)
            buffer.writeFloat(message.pitch)
        }

        fun decode(buffer: FriendlyByteBuf) =
            GunAimMessage(buffer.readBlockPos(), buffer.readFloat(), buffer.readFloat())

        fun handle(message: GunAimMessage, supplier: Supplier<NetworkEvent.Context>) =
            supplier.handleOnMainThread { GunMounts.onAim(message) }
    }
}

class GunImpactMessage(
    val projectileId: Int,
    val gun: GunItem,
    val position: Vec3,
    val normal: Vec3,
    val kind: ImpactKind,
    val state: BlockState?,
    val isFinal: Boolean,
    val throwsBurningMetal: Boolean,
    val velocity: Vec3?
) {
    val isPierced get() = !isFinal && velocity == null && (kind == ImpactKind.Metal || kind == ImpactKind.Glass)

    companion object {
        fun encode(message: GunImpactMessage, buffer: FriendlyByteBuf) {
            buffer.writeVarInt(message.projectileId)
            buffer.writeGun(message.gun)
            buffer.writeVector(message.position)
            buffer.writeVector(message.normal)
            buffer.writeEnum(message.kind)
            buffer.writeNullable(message.state) { target, state -> target.writeVarInt(Block.getId(state)) }
            buffer.writeBoolean(message.isFinal)
            buffer.writeBoolean(message.throwsBurningMetal)
            buffer.writeNullable(message.velocity) { target, velocity -> target.writeVector(velocity) }
        }

        fun decode(buffer: FriendlyByteBuf) = GunImpactMessage(
            buffer.readVarInt(),
            buffer.readGun(),
            buffer.readVector(),
            buffer.readVector(),
            buffer.readEnum(ImpactKind::class.java),
            buffer.readNullable { Block.stateById(it.readVarInt()) },
            buffer.readBoolean(),
            buffer.readBoolean(),
            buffer.readNullable { it.readVector() }
        )

        fun handle(message: GunImpactMessage, supplier: Supplier<NetworkEvent.Context>) =
            supplier.handleOnMainThread { GunEffects.onImpact(message) }
    }
}
