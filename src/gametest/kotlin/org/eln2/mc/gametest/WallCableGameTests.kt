package org.eln2.mc.gametest

import net.minecraft.commands.arguments.EntityAnchorArgument
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.minecraftforge.event.entity.player.PlayerInteractEvent
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.cells.foundation.CellCreateInfo
import org.eln2.mc.common.content.GridInterfaceCell
import org.eln2.mc.common.content.GridInterfacePart
import org.eln2.mc.common.content.GridPoleBlockEntity
import org.eln2.mc.common.content.VoltageSourceCell
import org.eln2.mc.common.content.modules.Eln2Batteries
import org.eln2.mc.common.content.modules.Eln2Grid
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.grids.GridCableDyeing
import org.eln2.mc.common.grids.GridCableLaying
import org.eln2.mc.common.grids.GridConnection
import org.eln2.mc.common.grids.GridConnectionCell
import org.eln2.mc.common.grids.GridConnectionManagerServer
import org.eln2.mc.common.grids.GridTerminalHandle
import org.eln2.mc.common.grids.WallCable
import org.eln2.mc.common.grids.WallPoint
import org.eln2.mc.common.parts.PartRegistry
import org.eln2.mc.common.parts.foundation.CellPart
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.common.specs.foundation.SpecContainerPart
import org.eln2.mc.extensions.cast
import org.eln2.mc.extensions.toVec3
import org.eln2.mc.extensions.vector3d
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object WallCableGameTests {
    private const val STACK_SIZE = 64
    private const val EYE_DISTANCE = 2.0
    private const val LANE_WIDTH = 3.0 / 16.0

    private val CABLE get() = Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get()
    private val INTERFACE get() = Eln2Grid.MICRO_GRID_INTERFACE_PART

    private fun GameTestHelper.withElectrician(action: (ServerPlayer) -> Unit) {
        val player = placeServerPlayer(arenaPosition(8, 8))

        try {
            player.setGameMode(GameType.SURVIVAL)
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(CABLE, STACK_SIZE))
            action(player)
        }
        finally {
            player.leave()
        }
    }

    private fun ServerPlayer.click(target: Vec3, face: Direction = Direction.UP, isSneaking: Boolean = false): Boolean {
        val eyes = target.add(Vec3.atLowerCornerOf(face.normal).scale(EYE_DISTANCE))

        moveTo(eyes.x, eyes.y - eyeHeight, eyes.z, 0.0f, 0.0f)
        lookAt(EntityAnchorArgument.Anchor.EYES, target)
        isShiftKeyDown = isSneaking

        val result = mainHandItem.use(level(), this, InteractionHand.MAIN_HAND)

        isShiftKeyDown = false
        setItemInHand(InteractionHand.MAIN_HAND, result.`object`)

        return result.result.consumesAction()
    }

    private fun ServerPlayer.click(part: Part) = click(
        (part as GridInterfacePart).terminal.get().gridEndpointInfo.attachment.toVec3(), part.placement.face
    )

    private fun ServerPlayer.click(port: GridTerminalHandle, side: Direction) = click(
        port.terminal.gridEndpointInfo.attachment.toVec3(), side
    )

    private fun GridConnection.tint(level: ServerLevel) =
        GridConnectionManagerServer.getHandle(level, netID)!!.options.tint

    private fun GameTestHelper.point(x: Double, y: Double, z: Double) = absoluteVec(Vec3(x, PART_LAYER + y, z))

    private fun Part.connectionCells() = cellAs<GridInterfaceCell>().connections.filterIsInstance<GridConnectionCell>()

    private fun Part.wallCable() = connectionCells().singleOrNull()?.state?.connection?.cable as? WallCable
        ?: gameTestFail("There is no wall cable on $this")

    private fun GameTestHelper.findDroppedCables(position: BlockPos) = level
        .getEntitiesOfClass(ItemEntity::class.java, AABB(absolutePos(position)).inflate(3.0))
        .filter { it.item.`is`(CABLE) }
        .sumOf { it.item.count }

    @GameTest(template = ARENA, timeoutTicks = 100)
    @JvmStatic
    fun aCableOnTheFloorCarriesCurrentAndCostsItems(helper: GameTestHelper) {
        helper.placeFloor()
        val source = helper.placePart(2, 6, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val first = helper.placePart(3, 6, INTERFACE)
        val second = helper.placePart(10, 6, INTERFACE)

        helper.placePart(11, 6, GROUND_ITEM)
        source.setSourcePotential(0.01)

        helper.withElectrician { player ->
            checkThat(player.click(first) && player.click(second)) {
                "The cable could not be laid"
            }

            val cable = first.wallCable()

            checkThat(player.mainHandItem.count == STACK_SIZE - CABLE.getNumberOfItems(cable.arcLength)) {
                "${player.mainHandItem.count} cables are left after ${cable.arcLength} m"
            }

            checkThat(!player.mainHandItem.hasTag()) {
                "The cable item still remembers the first terminal"
            }

            checkClose(7.0, cable.arcLength, 0.2, "Length of the cable")
        }

        helper.startSequence()
            .thenExecuteAfter(15) {
                val current = source.graph().runSuspended {
                    abs(source.cellAs<VoltageSourceCell>().voltageSource.source.current)
                }

                checkThat(current > 1.0) {
                    "The cable carries only $current A"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    @JvmStatic
    fun aCableConnectsTwoMachinesWithoutAWire(helper: GameTestHelper) {
        helper.placeFloor()
        val source = helper.placePart(3, 6, VOLTAGE_SOURCE_ITEM) as CellPart<*>
        val position = helper.absolutePos(arenaPosition(9, 6))

        MachinePorts.placeCellBlock(
            helper.level, position, Eln2HeatGenerators.RESISTANCE_HEATER_BLOCK.block.get().defaultBlockState()
        )

        val heater = helper.level.getBlockEntity(position) as CellBlockEntity<*>
        val sourceSide = source.firstPortSide()

        source.setSourcePotential(24.0)
        helper.placePart(10, 6, GROUND_ITEM)

        helper.withElectrician { player ->
            checkThat(player.click(source.portHandle(sourceSide), sourceSide)) {
                "The terminal of the source could not be used"
            }

            checkThat(player.click(heater.portHandle(Direction.WEST), Direction.WEST)) {
                "The terminal of the heater could not be used"
            }
        }

        helper.startSequence()
            .thenExecuteAfter(15) {
                val cable = heater.cell.connections.filterIsInstance<GridConnectionCell>().single()
                val current = cable.graph.runSuspended { abs(cable.electrical.resistor.current) }

                checkThat(current > 0.1) {
                    "The heater gets only $current A"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun dyesColorTheInsulation(helper: GameTestHelper) {
        helper.placeFloor()
        val first = helper.placePart(3, 6, INTERFACE)
        val second = helper.placePart(10, 6, INTERFACE)

        helper.withElectrician { player ->
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack(Items.RED_DYE, 2))
            player.click(first)
            player.click(second)

            val cell = first.connectionCells().single()
            val connection = cell.state.connection
            val red = connection.tint(helper.level)

            checkThat(player.offhandItem.count == 1 && red.r > red.b) {
                "The dye in the other hand gave $red and ${player.offhandItem.count} dyes are left"
            }

            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Items.BLUE_DYE, 2))
            player.click(helper.point(6.5, 0.06, 6.5))

            repeat(2) {
                val event = PlayerInteractEvent.RightClickItem(player, InteractionHand.MAIN_HAND)

                GridCableDyeing.onRightClickItem(event)

                checkThat(event.isCanceled) {
                    "The dye was not used on the cable"
                }
            }

            val blue = connection.tint(helper.level)

            checkThat(player.mainHandItem.count == 1 && blue.b > blue.r) {
                "The dye gave $blue and ${player.mainHandItem.count} dyes are left"
            }

            val copy = GridConnectionCell(CellCreateInfo(cell.locator, cell.id, cell.environmentData))
            val tag = cell.graph.runSuspended { cell.createTag() }

            copy.loadTag(tag)

            checkThat(copy.createTag() == tag) {
                "The loaded cable differs from the saved one"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun cornersLeadTheCableUpAWall(helper: GameTestHelper) {
        helper.placeFloor()
        for (x in 2..10) {
            for (y in 0..2) {
                helper.setBlock(BlockPos(x, PART_LAYER + y, 3), Blocks.STONE)
            }
        }

        val first = helper.placePart(3, 6, INTERFACE)
        val second = helper.placePart(9, 6, INTERFACE)

        helper.withElectrician { player ->
            player.click(first)
            player.click(helper.point(4.5, 1.5, 4.0), Direction.SOUTH)
            player.click(helper.point(8.5, 1.5, 4.0), Direction.SOUTH)
            player.click(second)
        }

        val highest = first.wallCable().vertices.maxOf { it.y } - helper.point(0.0, 0.0, 0.0).y

        checkClose(1.5, highest, 0.1, "Height of the cable on the wall")
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun sneakingTakesBackCornersAndThenTheCable(helper: GameTestHelper) {
        helper.placeFloor()
        val first = helper.placePart(3, 6, INTERFACE)

        helper.withElectrician { player ->
            val corner = helper.point(6.5, 0.0, 6.5)

            player.click(first)
            player.click(corner)

            val target = helper.point(6.5, 0.0, 9.5)

            player.click(target)

            for (expected in listOf(2, 1, 0)) {
                val laying = GridCableLaying.load(player.mainHandItem)
                    ?: gameTestFail("The cable item forgot the laying")

                checkThat(laying.corners.size == expected) {
                    "There are ${laying.corners.size} corners instead of $expected"
                }

                player.click(target, isSneaking = true)
            }

            checkThat(!player.mainHandItem.hasTag()) {
                "The cable was not put away"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun cablesJumpOverPartsAndOtherCables(helper: GameTestHelper) {
        helper.placeFloor()
        val first = helper.placePart(3, 6, INTERFACE)
        val second = helper.placePart(10, 6, INTERFACE)
        val obstacle = helper.placePart(5, 6, Eln2Signal.RELAY_PART)
        val north = helper.placePart(8, 3, INTERFACE)
        val south = helper.placePart(8, 9, INTERFACE)

        helper.withElectrician { player ->
            player.click(first)
            player.click(second)
            player.click(north)
            player.click(south)
        }

        val along = first.wallCable()
        val across = north.wallCable()
        val part = obstacle.worldBoundingBox.cast()

        checkThat(along.boxes.none { it intersectsWith part }) {
            "The cable goes through the relay"
        }

        checkThat(along.boxes.none { box -> across.boxes.any { it intersectsWith box } }) {
            "The two cables go through each other"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun aTerminalTakesSeveralCables(helper: GameTestHelper) {
        helper.placeFloor()
        val hub = helper.placePart(6, 6, INTERFACE)
        val others = listOf(
            helper.placePart(2, 6, INTERFACE), helper.placePart(10, 6, INTERFACE), helper.placePart(6, 10, INTERFACE),
            helper.placePart(2, 9, INTERFACE)
        )

        helper.withElectrician { player ->
            others.forEach {
                checkThat(player.click(hub) && player.click(it)) {
                    "The cable to ${it.placement.position} could not be laid"
                }
            }

            checkThat(player.click(hub) && !player.click(others.first())) {
                "The same terminals were connected twice"
            }
        }

        checkThat(hub.connectionCells().size == others.size) {
            "The terminal has ${hub.connectionCells().size} cables"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun cablesLeaveAJunctionBoxSideBySide(helper: GameTestHelper) {
        helper.placeFloor()
        val hub = helper.placePart(7, 7, INTERFACE) as GridInterfacePart

        for (side in Direction.Plane.HORIZONTAL) {
            val across = side.clockWise

            for (lane in -1..1) {
                val end = arenaPosition(7, 7).relative(side, 6 - abs(lane)).relative(across, 2 * lane)
                val part = helper.placePart(end.x, end.z, INTERFACE) as GridInterfacePart
                val corner = hub.terminalHandle().terminal.gridEndpointInfo.attachment +
                    side.vector3d * 3.0 + across.vector3d * (lane * LANE_WIDTH)
                val floor = Vector3d(corner.x, helper.absolutePos(end).y.toDouble(), corner.z)

                layCable(
                    helper.level, CABLE, hub.terminalHandle(), part.terminalHandle(),
                    listOf(WallPoint(floor, Direction.UP))
                )
            }
        }

        val floorHeight = helper.absolutePos(arenaPosition(0, 0)).y
        val height = hub.terminalHandle().terminal.gridEndpointInfo.attachment.y - floorHeight

        for (cell in hub.connectionCells()) {
            val highest = (cell.state.connection.cable as WallCable).vertices.maxOf { it.y } - floorHeight

            checkClose(height, highest, 1e-3, "Height of the cable to ${cell.state.pair}")
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun aBlockInTheWayIsRefusedForFree(helper: GameTestHelper) {
        helper.placeFloor()
        val first = helper.placePart(3, 6, INTERFACE)
        val second = helper.placePart(7, 6, INTERFACE)

        helper.setBlock(arenaPosition(5, 6), Blocks.OAK_SLAB)
        helper.setBlock(arenaPosition(5, 6).above(), Blocks.OAK_SLAB)

        helper.withElectrician { player ->
            player.click(first)

            checkThat(!player.click(second) && player.mainHandItem.count == STACK_SIZE) {
                "The cable was laid although slabs are in the way"
            }
        }

        checkThat(first.connectionCells().isEmpty()) {
            "The refused cable exists"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    @JvmStatic
    fun breakingTheWallDropsTheWholeCable(helper: GameTestHelper) {
        helper.placeFloor()
        val first = helper.placePart(3, 6, INTERFACE)
        val second = helper.placePart(10, 6, INTERFACE)
        val support = arenaPosition(6, 6).below()
        var numberOfItems = 0

        helper.withElectrician { player ->
            player.click(first)
            player.click(second)
            numberOfItems = STACK_SIZE - player.mainHandItem.count
        }

        helper.startSequence()
            .thenExecuteAfter(5) {
                helper.setBlock(support.below(), Blocks.STONE)

                checkThat(first.connectionCells().size == 1) {
                    "The cable fell although its wall is still there"
                }

                for (broken in listOf(support, support.east(), support.west())) {
                    helper.level.destroyBlock(helper.absolutePos(broken), false)
                }
            }
            .thenExecuteAfter(5) {
                checkThat(first.connectionCells().isEmpty() && second.connectionCells().isEmpty()) {
                    "The cable stays without a wall"
                }

                val dropped = helper.findDroppedCables(support)

                checkThat(dropped == numberOfItems) {
                    "$dropped of $numberOfItems cables dropped"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun cablesOnPolesStillHang(helper: GameTestHelper) {
        helper.placeFloor()
        val position = arenaPosition(4, 4)

        helper.placeBigBlock(position, Eln2Grid.DOUBLE_GRID_POLE_BLOCK_ITEM.get(), Direction.NORTH)

        val pole = helper.getBlockEntity(position) as? GridPoleBlockEntity
            ?: gameTestFail("Could not place a pole")
        val part = helper.placePart(10, 6, INTERFACE) as GridInterfacePart
        val start = GridTerminalHandle.BlockEntityHandle(pole.gridTerminalSystem.instances.getValue(0), pole)
        val connection = layCable(helper.level, CABLE, start, part.terminalHandle())

        checkThat(connection.cable !is WallCable) {
            "The cable of a pole follows the wall"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun aWallCableSurvivesSaving(helper: GameTestHelper) {
        helper.placeFloor()
        val first = helper.placePart(3, 6, INTERFACE) as GridInterfacePart
        val second = helper.placePart(10, 6, INTERFACE) as GridInterfacePart

        layCable(helper.level, CABLE, first.terminalHandle(), second.terminalHandle())

        val cell = first.connectionCells().single()
        val copy = GridConnectionCell(CellCreateInfo(cell.locator, cell.id, cell.environmentData))

        copy.loadTag(cell.graph.runSuspended { cell.createTag() })

        val loaded = copy.state.connection.cable as? WallCable
            ?: gameTestFail("The loaded cable does not follow the wall")

        checkThat(loaded.vertices == first.wallCable().vertices) {
            "The loaded cable takes another way"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun theClientLearnsTheContainerOfEveryTerminal(helper: GameTestHelper) {
        val battery = helper.placeCellBlock(arenaPosition(4, 6), Eln2Batteries.INDUSTRIAL_BATTERY_BLOCK.block.get())!!
        val container = helper.placePart(8, 6, PartRegistry.SPEC_CONTAINER_PART) as SpecContainerPart
        val box = helper.placePart(12, 6, INTERFACE) as GridInterfacePart

        listOf(
            battery.containerID to battery.updateTag,
            container.containerID to container.getClientSaveTag(),
            box.containerID to box.getClientSaveTag()
        ).forEach { (containerID, tag) ->
            checkThat(tag.allKeys.any { tag.hasUUID(it) && tag.getUUID(it) == containerID }) {
                "The client does not learn the container $containerID from ${tag.allKeys}"
            }
        }

        helper.succeed()
    }
}
