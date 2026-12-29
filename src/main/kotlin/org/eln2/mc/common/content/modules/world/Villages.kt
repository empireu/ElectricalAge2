package org.eln2.mc.common.content.modules.world

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraftforge.fluids.FluidStack
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockOnly
import org.eln2.mc.common.content.SetPowerCellChargeFunction
import org.eln2.mc.common.content.StagedItem
import org.eln2.mc.common.content.StagedVehicle
import org.eln2.mc.common.content.StagingBlock
import org.eln2.mc.common.content.StagingBlockEntity
import org.eln2.mc.common.content.modules.ContentModule
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Lights
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.loot.LootModifierRegistry.lootFunction

object Eln2Villages : ContentModule() {
    private const val WORKSHOP_FUEL = 10

    val VILLAGE_WORKSHOP_STAGING_BLOCK = blockOnly("village_workshop_staging") {
        StagingBlock {
            listOf(
                StagedVehicle(BlockPos.ZERO, Direction.SOUTH, Eln2Vehicles.MOTORBIKE_ENTITY) {
                    FluidStack(Eln2ForgeFluids.NAPHTHA.get(), WORKSHOP_FUEL)
                },
                StagedItem(
                    BlockPos(-1, 0, -2), Direction.NORTH, Eln2Processing.CRUSHER_PRIMITIVE_KINETIC.blockAndItem.item
                ),
                StagedItem(BlockPos(-2, 0, -2), Direction.EAST, Eln2Kinetic.HAND_CRANK_PART.item),
                StagedItem(BlockPos(-2, 0, 4), Direction.SOUTH, Eln2Lights.TALL_GARDEN_LIGHT.item),
                StagedItem(BlockPos(2, 0, 4), Direction.SOUTH, Eln2Lights.TALL_GARDEN_LIGHT.item)
            )
        }
    }

    val STAGING_BLOCK_ENTITY = blockEntityOnly("staging_block", VILLAGE_WORKSHOP_STAGING_BLOCK, ::StagingBlockEntity)

    val SET_POWER_CELL_CHARGE = lootFunction("set_power_cell_charge") { SetPowerCellChargeFunction.Serializer() }
}
