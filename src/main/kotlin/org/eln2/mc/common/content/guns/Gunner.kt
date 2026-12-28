package org.eln2.mc.common.content.guns

import net.minecraft.core.BlockPos
import net.minecraft.core.Holder
import net.minecraft.core.registries.Registries
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.damagesource.DamageType
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.Vec3
import org.eln2.mc.MODID

/**
 * Names a gunner in messages and in the effects of the client.
 * */
sealed interface GunnerReference {
    data class Creature(val entityId: Int) : GunnerReference

    data class Mount(val position: BlockPos) : GunnerReference
}

val Entity.gunnerReference: GunnerReference get() = GunnerReference.Creature(id)

fun FriendlyByteBuf.writeGunner(reference: GunnerReference) {
    when (reference) {
        is GunnerReference.Creature -> {
            writeBoolean(true)
            writeVarInt(reference.entityId)
        }
        is GunnerReference.Mount -> {
            writeBoolean(false)
            writeBlockPos(reference.position)
        }
    }
}

fun FriendlyByteBuf.readGunner() = if (readBoolean()) {
    GunnerReference.Creature(readVarInt())
}
else {
    GunnerReference.Mount(readBlockPos())
}

/**
 * Whoever shoots a gun, a player or a machine.
 * */
interface Gunner {
    val level: ServerLevel

    /**
     * Where the projectiles start.
     * */
    val origin: Vec3

    val velocity: Vec3

    val reference: GunnerReference

    /**
     * The player who is responsible for the shots. Without one, they don't break blocks.
     * */
    val player: ServerPlayer?

    /**
     * Checks if the projectiles pass through the [entity], because it belongs to the gunner.
     * */
    fun owns(entity: Entity): Boolean

    /**
     * Limits how often the monsters around the gunner are searched.
     * */
    fun tryAlert(interval: Int): Boolean

    fun createDamageSource(type: Holder<DamageType>): DamageSource
}

fun Gunner.createDamageSource(type: ResourceKey<DamageType>): DamageSource =
    createDamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type))

class PlayerGunner(override val player: ServerPlayer) : Gunner {
    override val level: ServerLevel = player.serverLevel()

    override val origin: Vec3 get() = player.eyePosition

    override val velocity get() = GunShooters.trackerOf(player).velocity

    override val reference get() = player.gunnerReference

    override fun owns(entity: Entity) = entity.rootVehicle === player.rootVehicle

    override fun tryAlert(interval: Int) = GunShooters.trackerOf(player).tryAlert(interval)

    override fun createDamageSource(type: Holder<DamageType>) = DamageSource(type, player)
}

/**
 * Damage from a machine that nobody controls.
 * */
class MachineDamageSource(type: Holder<DamageType>, private val machineName: Component) : DamageSource(type) {
    override fun getLocalizedDeathMessage(pLivingEntity: LivingEntity): Component =
        Component.translatable("death.attack.$MODID.machine", pLivingEntity.displayName, machineName)
}

/**
 * Implemented by the block entities that carry a gun and aim it.
 * */
interface GunMount {
    val gunStack: ItemStack

    /**
     * The point that the gun turns around.
     * */
    val pivot: Vec3

    val isGone: Boolean

    fun findDirection(partialTick: Float): Vec3
}
