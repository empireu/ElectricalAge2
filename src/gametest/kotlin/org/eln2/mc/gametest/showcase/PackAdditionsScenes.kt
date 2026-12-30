package org.eln2.mc.gametest.showcase

import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.fluids.capability.IFluidHandler
import org.eln2.mc.client.screens.StorageCrateScreen
import org.eln2.mc.common.content.StorageCrateBlockEntity
import org.eln2.mc.common.content.VoltageSourceCell
import org.eln2.mc.common.content.modules.Eln2Agriculture
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Storage
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.content.processing.OilPressBlockEntity
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.gametest.ENERGY_RECEIVER_BLOCK
import org.eln2.mc.gametest.cellAs
import org.eln2.mc.gametest.graph
import org.eln2.mc.mathematics.FacingDirection

object PackAdditionsScenes {
    private val WIRE get() = Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part

    private var bronzeCratePos = BlockPos.ZERO
    private var steelCabinetPos = BlockPos.ZERO
    private var oilPressPos = BlockPos.ZERO

    private fun openBlock(minecraft: Minecraft, position: BlockPos) {
        val server = minecraft.singleplayerServer!!

        server.execute {
            val level = server.overworld()
            val hit = BlockHitResult(Vec3.atCenterOf(position), Direction.UP, position, false)
            level.getBlockState(position).use(level, server.playerList.players.first(), InteractionHand.MAIN_HAND, hit)
        }
    }

    private val PACK_ADDITIONS = Scene(
        "pack_additions",
        listOf(
            Shot("ground_pins", Vec3(4.5, 2.8, 9.2), Vec3(4.5, 0.2, 4.5), 40),
            Shot("exporters", Vec3(12.2, 2.1, 8.6), Vec3(10.5, 0.5, 5.5), 60),
            Shot("crates_and_press", Vec3(17.5, 2.4, 9.2), Vec3(16.5, 0.7, 5.5), 60),
            Shot("crops_and_wild", Vec3(10.5, 3.8, 17.6), Vec3(10.5, 0.5, 11.2), 20)
        )
    ) {
        floor(22, 18)

        part(3, 4, Eln2BasicComponents.GROUND_PART)
        part(2, 4, WIRE)

        part(5, 4, Eln2BasicComponents.GROUND_PART)
        part(5, 3, WIRE)
        part(5, 5, WIRE)
        part(4, 4, WIRE)
        part(6, 4, WIRE)

        val primitivePos = position(9, 0, 5)
        level.setBlockAndUpdate(
            primitivePos,
            Eln2PowerDevices.PRIMITIVE_RF_EXPORTER_BLOCK.block.get().defaultBlockState()
        )
        level.setBlockAndUpdate(position(9, 0, 4), ENERGY_RECEIVER_BLOCK.defaultBlockState())
        val source48 = part(7, 5, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)
        part(8, 5, WIRE)
        part(10, 5, WIRE)
        part(11, 5, Eln2BasicComponents.GROUND_PART)
        source48.graph().runSuspended {
            source48.cellAs<VoltageSourceCell>().voltageSource.source.potential = 48.0
        }

        val fullPos = position(12, 0, 5)
        level.setBlockAndUpdate(fullPos, Eln2PowerDevices.RF_EXPORTER_BLOCK.block.get().defaultBlockState())
        level.setBlockAndUpdate(position(12, 0, 4), ENERGY_RECEIVER_BLOCK.defaultBlockState())

        val bronzePos = position(15, 0, 5)
        val steelPos = position(17, 0, 5)
        level.setBlockAndUpdate(
            bronzePos,
            Eln2Storage.BRONZE_CRATE_BLOCK.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH)
        )
        level.setBlockAndUpdate(
            steelPos,
            Eln2Storage.STEEL_CABINET_BLOCK.get().defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH)
        )

        val pressPos = position(19, 0, 5)
        level.setBlockAndUpdate(
            pressPos,
            Eln2Processing.OIL_PRESS_BRUSHED_DC_MOTOR.blockAndItem.block.get().defaultBlockState()
        )
        val pressEntity = level.getBlockEntity(pressPos) as? OilPressBlockEntity<*>
        pressEntity?.inventory?.insertItem(
            OilPressBlockEntity.INPUT_SLOT,
            ItemStack(Eln2Agriculture.RAPESEED.get(), 16),
            false
        )

        val crops = Eln2Agriculture.ALL_CROPS.map { it.get() }
        val wilds = Eln2Agriculture.ALL_WILD_PLANTS.map { it.get() }

        crops.forEachIndexed { index, crop ->
            val x = 6 + index * 2
            level.setBlockAndUpdate(position(x, -1, 10), Blocks.FARMLAND.defaultBlockState())
            level.setBlockAndUpdate(position(x, 0, 10), crop.getStateForAge(crop.maxAge))
        }

        wilds.forEachIndexed { index, wild ->
            val x = 6 + index * 2
            level.setBlockAndUpdate(position(x, -1, 12), Blocks.GRASS_BLOCK.defaultBlockState())
            level.setBlockAndUpdate(position(x, 0, 12), wild.defaultBlockState())
        }

        return@Scene null
    }

    private val STORAGE_CRATE_GUI = Scene(
        "storage_crate_gui",
        listOf(
            Shot("bronze_open", Vec3(5.5, 2.5, 8.5), Vec3(5.5, 0.5, 5.5), 30) {
                openBlock(it, bronzeCratePos)
            },
            Shot("bronze_search", Vec3(5.5, 2.5, 8.5), Vec3(5.5, 0.5, 5.5), 10) { minecraft ->
                (minecraft.screen as? StorageCrateScreen)?.setSearchQuery("copper")
            },
            Shot("steel_search", Vec3(5.5, 2.5, 8.5), Vec3(5.5, 0.5, 5.5), 25) { minecraft ->
                openBlock(minecraft, steelCabinetPos)
            },
            Shot("steel_tag_filter", Vec3(5.5, 2.5, 8.5), Vec3(5.5, 0.5, 5.5), 10) { minecraft ->
                (minecraft.screen as? StorageCrateScreen)?.setSearchQuery("#forge:ingots")
            },
            Shot("oil_press_gui", Vec3(5.5, 2.5, 8.5), Vec3(5.5, 0.5, 5.5), 25) { minecraft ->
                openBlock(minecraft, oilPressPos)
            }
        )
    ) {
        floor(11, 11)

        bronzeCratePos = position(4, 0, 5)
        steelCabinetPos = position(6, 0, 5)
        oilPressPos = position(8, 0, 5)

        level.setBlockAndUpdate(bronzeCratePos, Eln2Storage.BRONZE_CRATE_BLOCK.get().defaultBlockState())
        level.setBlockAndUpdate(steelCabinetPos, Eln2Storage.STEEL_CABINET_BLOCK.get().defaultBlockState())
        level.setBlockAndUpdate(
            oilPressPos,
            Eln2Processing.OIL_PRESS_BRUSHED_DC_MOTOR.blockAndItem.block.get().defaultBlockState()
                .setValue(HorizontalDirectionalBlock.FACING, Direction.EAST)
        )

        val sampleItems = listOf(
            ItemStack(Items.COPPER_INGOT, 32),
            ItemStack(Eln2Ingredients.COPPER_COIL.get(), 16),
            ItemStack(Eln2Ingredients.COPPER_WIRE.get(), 48),
            ItemStack(Eln2Ingredients.BRONZE_INGOT.get(), 24),
            ItemStack(Eln2Ingredients.STEEL_INGOT.get(), 64),
            ItemStack(Eln2Ingredients.IRON_PLATE.get(), 32),
            ItemStack(Eln2Ingredients.CAPACITOR.get(), 12),
            ItemStack(Eln2Ingredients.CARBON_BRUSH.get(), 8),
            ItemStack(Eln2Agriculture.COFFEE_THERMOS.get(), 1),
            ItemStack(Eln2Agriculture.EPHEDRA_THERMOS.get(), 1),
            ItemStack(Eln2Agriculture.DYNAMITE.get(), 16),
            ItemStack(Eln2Agriculture.FLAX_CLOTH.get(), 12),
            ItemStack(Eln2Agriculture.RAPESEED.get(), 64),
            ItemStack(Eln2Agriculture.PRESS_CAKE.get(), 20),
            ItemStack(Eln2Ingredients.QUICKLIME.get(), 16),
            ItemStack(Items.REDSTONE, 64)
        )

        (level.getBlockEntity(bronzeCratePos) as StorageCrateBlockEntity).also { crate ->
            sampleItems.forEachIndexed { index, stack ->
                crate.inventory.setStackInSlot(index * 2, stack.copy())
            }
        }

        (level.getBlockEntity(steelCabinetPos) as StorageCrateBlockEntity).also { cabinet ->
            sampleItems.forEachIndexed { index, stack ->
                cabinet.inventory.setStackInSlot(index * 3, stack.copy())
            }
        }

        val pressSource = part(8, 7, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.NORTH)
        part(8, 6, WIRE)
        part(8, 4, Eln2BasicComponents.GROUND_PART)
        pressSource.graph().runSuspended {
            pressSource.cellAs<VoltageSourceCell>().voltageSource.source.potential = 48.0
        }

        (level.getBlockEntity(oilPressPos) as OilPressBlockEntity<*>).also { press ->
            press.inventory.setStackInSlot(OilPressBlockEntity.INPUT_SLOT, ItemStack(Eln2Agriculture.RAPESEED.get(), 32))
            press.inventory.setStackInSlot(OilPressBlockEntity.OUTPUT_SLOT, ItemStack(Eln2Agriculture.PRESS_CAKE.get(), 6))
            press.tank.fillFractional(
                FractionalFluidStack(Eln2ForgeFluids.PLANT_OIL.get(), 2400.0),
                IFluidHandler.FluidAction.EXECUTE
            )
        }

        return@Scene null
    }

    private fun holdUse(minecraft: Minecraft) {
        minecraft.options.keyUse.isDown = true
        KeyMapping.click(minecraft.options.keyUse.key)
    }

    private val THERMOS = Scene(
        "thermos",
        listOf(
            Shot("ready", Vec3(4.5, 1.62, 7.0), Vec3(4.5, 1.6, 1.0), 20) { minecraft ->
                val player = minecraft.singleplayerServer!!.playerList.players.first()

                minecraft.setScreen(null)
                minecraft.options.hideGui = false

                player.server.execute {
                    player.setGameMode(GameType.SURVIVAL)
                    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Agriculture.COFFEE_THERMOS.get()))
                }
            },
            Shot("drinking", Vec3(4.5, 1.62, 7.0), Vec3(4.5, 1.6, 1.0), 20, ::holdUse),
            Shot("drunk_and_held", Vec3(4.5, 1.62, 7.0), Vec3(4.5, 1.6, 1.0), 40) { },
            Shot("released", Vec3(4.5, 1.62, 7.0), Vec3(4.5, 1.6, 1.0), 10) { it.options.keyUse.isDown = false },
            Shot("pressed_again", Vec3(4.5, 1.62, 7.0), Vec3(4.5, 1.6, 1.0), 10, ::holdUse),
            Shot("end", Vec3(4.5, 1.62, 7.0), Vec3(4.5, 1.6, 1.0), 5) { it.options.keyUse.isDown = false }
        )
    ) {
        floor(9, 9)

        return@Scene null
    }

    val ALL = listOf(PACK_ADDITIONS, STORAGE_CRATE_GUI, THERMOS)
}
