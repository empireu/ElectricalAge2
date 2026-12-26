package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.BlastFurnaceBlockEntity
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.capabilities.ICapabilityProvider
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.energy.EnergyStorage
import net.minecraftforge.event.AttachCapabilitiesEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import org.eln2.mc.MODID
import org.eln2.mc.resource

val ENERGY_RECEIVER_BLOCK get() = Blocks.BLAST_FURNACE

class TestEnergyStorage : EnergyStorage(Int.MAX_VALUE) {
    fun limitTo(capacity: Int) {
        this.capacity = capacity
    }
}

/**
 * Gives an energy storage to the [ENERGY_RECEIVER_BLOCK], because no block of the game or of the mod takes FE.
 * */
@Mod.EventBusSubscriber(modid = MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
object TestEnergyReceiver {
    @SubscribeEvent @JvmStatic
    fun attachStorage(event: AttachCapabilitiesEvent<BlockEntity>) {
        if (event.`object` !is BlastFurnaceBlockEntity) {
            return
        }

        val storage = LazyOptional.of { TestEnergyStorage() }

        event.addCapability(resource("test_energy"), object : ICapabilityProvider {
            override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
                if (cap == ForgeCapabilities.ENERGY) {
                    storage.cast()
                }
                else {
                    LazyOptional.empty()
                }
        })
    }

    fun storageOf(blockEntity: BlockEntity?) = blockEntity
        ?.getCapability(ForgeCapabilities.ENERGY)
        ?.resolve()
        ?.orElse(null) as? TestEnergyStorage
        ?: gameTestFail("$blockEntity has no energy storage")
}
