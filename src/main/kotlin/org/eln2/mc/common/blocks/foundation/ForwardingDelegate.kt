package org.eln2.mc.common.blocks.foundation

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.registries.RegistryObject

class ForwardingDelegateBlock(
    private val blockEntityType: () -> RegistryObject<BlockEntityType<ForwardingDelegateBlockEntity>>
) : MultiblockDelegateBlock() {
    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) =
        ForwardingDelegateBlockEntity(pPos, pState, blockEntityType().get())
}

class ForwardingDelegateBlockEntity(
    position: BlockPos,
    state: BlockState,
    type: BlockEntityType<*>
) : MultiblockDelegateBlockEntity(position, state, type) {
    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> {
        val representativePos = this.representativePos
            ?: return super.getCapability(cap, side)

        val level = this.level
            ?: return super.getCapability(cap, side)

        if (!level.isLoaded(representativePos)) {
            return LazyOptional.empty()
        }

        val representative = level.getBlockEntity(representativePos)
            ?: return super.getCapability(cap, side)

        return (representative as? MultiblockRepresentative)?.getPortCapability(cap, side)
            ?: representative.getCapability(cap, side)
    }
}
