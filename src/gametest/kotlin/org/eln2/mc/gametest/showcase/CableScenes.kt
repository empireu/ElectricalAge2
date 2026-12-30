package org.eln2.mc.gametest.showcase

import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.core.Direction
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.util.FakePlayerFactory
import org.ageseries.libage.mathematics.geometry.Rotation2d
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2Batteries
import org.eln2.mc.common.content.modules.Eln2Grid
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.grids.GridCableLaying
import org.eln2.mc.common.grids.GridConnectionManagerServer
import org.eln2.mc.common.grids.WallPoint
import org.eln2.mc.common.parts.PartRegistry
import org.eln2.mc.common.parts.foundation.CellPart
import org.eln2.mc.common.parts.foundation.GridCellPart
import org.eln2.mc.common.specs.foundation.SpecContainerPart
import org.eln2.mc.common.specs.foundation.SpecPlacementSnap
import org.eln2.mc.extensions.toVector3d
import org.eln2.mc.gametest.MachinePorts
import org.eln2.mc.gametest.firstPortSide
import org.eln2.mc.gametest.layCable
import org.eln2.mc.gametest.portHandle
import org.eln2.mc.gametest.setSourcePotential
import org.eln2.mc.gametest.terminalHandle

object CableScenes {
    private const val WALL_HEIGHT = 3
    private const val SOURCE_POTENTIAL = 48.0
    private const val CABLES_PER_SIDE = 3
    private const val LANE_WIDTH = 3.0 / 16.0

    private val CABLE_COLORS = listOf(
        DyeColor.RED, DyeColor.YELLOW, DyeColor.GREEN, DyeColor.BLUE, DyeColor.WHITE, DyeColor.BLACK
    )

    private fun SceneBuilder.backWall(width: Int) {
        for (x in 0 until width) {
            for (y in 0 until WALL_HEIGHT) {
                level.setBlockAndUpdate(position(x, y, 0), Blocks.STONE_BRICKS.defaultBlockState())
            }
        }
    }

    private fun SceneBuilder.box(
        x: Int,
        z: Int,
        item: PartRegistry.PartRegistryItem,
        y: Int = 0,
        face: Direction = Direction.UP
    ) = part(x, z, item, y = y, face = face) as GridCellPart<*>

    private fun SceneBuilder.anchor(x: Int, z: Int) {
        val fakePlayer = FakePlayerFactory.getMinecraft(level)
        val position = position(x, 0, z)
        val container = part(x, z, PartRegistry.SPEC_CONTAINER_PART) as SpecContainerPart

        fakePlayer.moveTo(position.x + 0.5, position.y + 1.0, position.z + 0.5, 0.0f, 90.0f)
        container.placeSpec(
            fakePlayer, Rotation2d.identity, SpecPlacementSnap.Free, Eln2Grid.MICRO_GRID_ANCHOR_SPEC.spec.get(),
            isFreshlyPlacedSpecContainer = true
        )
    }

    private fun SceneBuilder.corner(x: Double, y: Double, z: Double, face: Direction) =
        WallPoint(origin.toVector3d() + Vector3d(x, y, z), face)

    private fun playWith(stack: ItemStack): (Minecraft) -> Unit = { minecraft ->
        val player = checkNotNull(minecraft.singleplayerServer).playerList.players.first()

        minecraft.options.hideGui = false
        minecraft.toasts.clear()

        player.server.execute {
            player.setGameMode(GameType.SURVIVAL)
            player.setItemInHand(InteractionHand.MAIN_HAND, stack)
        }
    }

    private val WALL_CABLES = Scene(
        "wall_cables",
        listOf(
            Shot("room", Vec3(5.5, 3.2, 8.0), Vec3(5.5, 0.8, 1.5), 60),
            Shot("jump", Vec3(4.5, 1.6, 6.2), Vec3(4.5, 0.1, 4.5), 20),
            Shot("wall", Vec3(6.0, 1.8, 3.6), Vec3(8.0, 1.3, 1.0), 20),
            Shot("signal", Vec3(9.5, 1.4, 6.6), Vec3(9.5, 0.1, 5.0), 20)
        )
    ) {
        floor(12, 9)

        backWall(12)

        val copper = Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get()
        val iron = Eln2Grid.MICRO_GRID_CONNECT_IRON.item.get()
        val signal = Eln2Grid.SIGNAL_GRID_CONNECT.item.get()
        val first = box(1, 4, Eln2Grid.MICRO_GRID_INTERFACE_PART)
        val second = box(8, 4, Eln2Grid.MICRO_GRID_INTERFACE_PART)
        val lower = box(2, 7, Eln2Grid.MICRO_GRID_INTERFACE_PART)
        val upper = box(10, 1, Eln2Grid.MICRO_GRID_INTERFACE_PART, y = 1, face = Direction.SOUTH)

        part(4, 4, Eln2Signal.RELAY_PART)
        layCable(level, copper, first.terminalHandle(), second.terminalHandle())
        layCable(
            level, iron, lower.terminalHandle(), upper.terminalHandle(),
            listOf(corner(6.5, 0.0, 7.5, Direction.UP), corner(6.5, 1.5, 1.0, Direction.SOUTH))
        )

        val source = box(9, 6, Eln2Grid.SIGNAL_GRID_INTERFACE_PART)
        val probe = box(11, 4, Eln2Grid.SIGNAL_GRID_INTERFACE_PART)

        layCable(level, signal, source.terminalHandle(), probe.terminalHandle())

        return@Scene null
    }

    private val WALL_CABLE_PREVIEW = Scene(
        "wall_cable_preview",
        listOf(
            Shot("possible", Vec3(3.8, 2.4, 5.0), Vec3(5.5, 1.3, 1.0), 60),
            Shot("blocked", Vec3(7.6, 2.4, 5.5), Vec3(7.5, 0.0, 2.5), 20)
        )
    ) {
        floor(9, 9)

        backWall(9)

        for (z in 1..8) {
            level.setBlockAndUpdate(position(6, 0, z), Blocks.STONE_BRICK_WALL.defaultBlockState())
        }

        val start = box(2, 2, Eln2Grid.MICRO_GRID_INTERFACE_PART)
        val stack = ItemStack(Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get(), 64)
        val corner = corner(4.5, 0.0, 2.5, Direction.UP)

        GridCableLaying(start.terminalHandle().toNbt(), listOf(corner)).saveTo(stack)
        player.setItemInHand(InteractionHand.MAIN_HAND, stack)

        return@Scene null
    }

    private val MACHINE_CABLES = Scene(
        "machine_cables",
        listOf(
            Shot("machines", Vec3(4.5, 2.6, 8.0), Vec3(4.5, 0.2, 4.0), 60),
            Shot("behind", Vec3(4.5, 2.4, 1.2), Vec3(4.5, 0.1, 4.5), 20),
            Shot(
                "port", Vec3(4.2, 1.62, 6.0), Vec3(6.0, 0.15, 4.5), 40,
                playWith(ItemStack(Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get()))
            ),
            Shot("cable_values", Vec3(4.5, 1.62, 6.0), Vec3(4.5, 0.08, 4.15), 40, playWith(ItemStack.EMPTY))
        )
    ) {
        floor(10, 9)

        val source = part(2, 4, Eln2BasicComponents.VOLTAGE_SOURCE_PART) as CellPart<*>
        val heaterPosition = position(6, 0, 4)

        MachinePorts.placeCellBlock(
            level, heaterPosition, Eln2HeatGenerators.RESISTANCE_HEATER_BLOCK.block.get().defaultBlockState()
        )

        val heater = level.getBlockEntity(heaterPosition) as CellBlockEntity<*>
        val copper = Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get()

        part(7, 4, Eln2BasicComponents.GROUND_PART)
        source.setSourcePotential(SOURCE_POTENTIAL)
        layCable(level, copper, source.portHandle(source.firstPortSide()), heater.portHandle(Direction.WEST))

        return@Scene null
    }

    private val CABLE_COLOR_SCENE = Scene(
        "cable_colors",
        listOf(
            Shot("overview", Vec3(4.6, 4.2, 10.2), Vec3(4.6, 0.0, 5.2), 60) { it.options.hideGui = true },
            Shot("close", Vec3(4.0, 1.0, 6.8), Vec3(4.6, 0.0, 4.8), 20),
            Shot("box", Vec3(2.2, 0.9, 5.3), Vec3(1.6, 0.1, 4.5), 20)
        )
    ) {
        floor(11, 9)

        val copper = Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get()

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY)

        CABLE_COLORS.chunked(CABLES_PER_SIDE).forEachIndexed { group, colors ->
            val middle = CABLES_PER_SIDE * group + 3
            val start = box(1, middle, Eln2Grid.MICRO_GRID_INTERFACE_PART)

            colors.forEachIndexed { index, color ->
                val row = middle + index - 1
                val end = box(8 - row % 2, row, Eln2Grid.MICRO_GRID_INTERFACE_PART)
                val lane = middle + 0.5 + (index - 1) * LANE_WIDTH
                val corners = listOf(corner(5.5, 0.0, lane, Direction.UP), corner(5.5, 0.0, row + 0.5, Direction.UP))
                val connection = layCable(
                    level, copper, start.terminalHandle(), end.terminalHandle(), corners.distinct()
                )

                GridConnectionManagerServer.getOwner(level, connection.netID)!!.dye(color)
            }
        }

        return@Scene null
    }

    private fun click(minecraft: Minecraft) {
        KeyMapping.click(minecraft.options.keyUse.key)
    }

    private val WALL_CABLE_LAYING = Scene(
        "wall_cable_laying",
        listOf(
            Shot(
                "port", Vec3(4.2, 1.62, 6.0), Vec3(6.0, 0.15, 4.5), 40,
                playWith(ItemStack(Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get(), 64))
            ),
            Shot("port_started", Vec3(4.2, 1.62, 6.0), Vec3(6.0, 0.15, 4.5), 20, ::click),
            Shot("port_floor", Vec3(4.2, 1.62, 6.0), Vec3(4.4, 0.0, 3.6), 20),
            Shot("port_wall", Vec3(4.2, 1.62, 3.4), Vec3(3.4, 1.2, 1.0), 20),
            Shot(
                "box", Vec3(3.4, 1.62, 6.0), Vec3(2.5, 0.05, 4.5), 40,
                playWith(ItemStack(Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get(), 64))
            ),
            Shot("box_started", Vec3(3.4, 1.62, 6.0), Vec3(2.5, 0.05, 4.5), 20, ::click),
            Shot("box_floor", Vec3(3.4, 1.62, 6.0), Vec3(4.4, 0.0, 3.6), 20),
            Shot(
                "battery", Vec3(10.4, 1.62, 7.0), Vec3(11.5, 0.15, 5.0), 40,
                playWith(ItemStack(Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get(), 64))
            ),
            Shot("battery_started", Vec3(10.4, 1.62, 7.0), Vec3(11.5, 0.15, 5.0), 20, ::click),
            Shot("battery_floor", Vec3(10.4, 1.62, 7.0), Vec3(10.4, 0.0, 5.6), 20),
            Shot(
                "anchor", Vec3(7.6, 1.62, 8.0), Vec3(8.5, 0.05, 6.5), 40,
                playWith(ItemStack(Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get(), 64))
            ),
            Shot("anchor_started", Vec3(7.6, 1.62, 8.0), Vec3(8.5, 0.05, 6.5), 20, ::click),
            Shot("anchor_floor", Vec3(7.6, 1.62, 8.0), Vec3(9.4, 0.0, 5.6), 20)
        )
    ) {
        floor(14, 9)
        backWall(14)

        MachinePorts.placeCellBlock(
            level, position(6, 0, 4), Eln2HeatGenerators.RESISTANCE_HEATER_BLOCK.block.get().defaultBlockState()
        )
        box(2, 4, Eln2Grid.MICRO_GRID_INTERFACE_PART)
        MachinePorts.placeCellBlock(
            level, position(11, 0, 4), Eln2Batteries.INDUSTRIAL_BATTERY_BLOCK.block.get().defaultBlockState()
        )
        anchor(8, 6)

        return@Scene null
    }

    val ALL = listOf(WALL_CABLES, WALL_CABLE_PREVIEW, WALL_CABLE_LAYING, CABLE_COLOR_SCENE, MACHINE_CABLES)
}
