package org.eln2.mc.gametest

import com.mojang.authlib.GameProfile
import io.netty.channel.embedded.EmbeddedChannel
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTestAssertException
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.Connection
import net.minecraft.network.protocol.PacketFlow
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.GameType
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.common.util.FakePlayerFactory
import net.minecraftforge.event.level.BlockEvent
import net.minecraftforge.eventbus.api.EventPriority
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.MultipartBlockEntity
import org.eln2.mc.common.cells.foundation.Cell
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.content.processing.ReactionTanks
import org.eln2.mc.common.parts.PartRegistry
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.common.parts.foundation.PartWithCell
import org.eln2.mc.extensions.destroyPart
import org.eln2.mc.mathematics.FacingDirection
import java.util.UUID
import java.util.function.Consumer
import kotlin.math.abs

const val ARENA = "arena"
const val ARENA_SIZE = 16
const val PART_LAYER = 2

/**
 * Simulated seconds that pass per server tick: 5 substeps of 0.01 seconds.
 * */
const val SECONDS_PER_TICK = CellGraph.SUBSTEPS * CellGraph.DT

fun gameTestFail(message: String): Nothing {
    throw GameTestAssertException(message)
}

fun checkThat(condition: Boolean, message: () -> String) {
    if (!condition) {
        gameTestFail(message())
    }
}

fun checkClose(expected: Double, actual: Double, tolerance: Double, label: String) {
    checkThat(abs(expected - actual) <= tolerance) {
        "$label: expected $expected within $tolerance, got $actual"
    }
}

fun checkProducts(tanks: ReactionTanks, expected: List<Pair<Fluid, Double>>) {
    val products = tanks.outputs.filterNot { it.isEmpty }

    checkThat(products.map { it.fluid } == expected.map { it.first }) {
        "The products are ${products.map { it.fluid.fluidType }}"
    }

    products.zip(expected).forEach { (tank, product) ->
        checkClose(product.second, tank.amount, 1e-3, "${product.first.fluidType}")
    }
}

fun arenaPosition(x: Int, z: Int) = BlockPos(x, PART_LAYER, z)

fun GameTestHelper.placeFloor() {
    val lastPosition = ARENA_SIZE - 1

    BlockPos.betweenClosed(arenaPosition(0, 0).below(), arenaPosition(lastPosition, lastPosition).below()).forEach {
        setBlock(it, Blocks.STONE)
    }
}

/**
 * Places a part in the multipart at [position] on the [face], creating a stone substrate behind it if there is none.
 * */
fun GameTestHelper.placePart(
    position: BlockPos,
    partItem: PartRegistry.PartRegistryItem,
    face: Direction = Direction.UP,
    facing: FacingDirection = FacingDirection.NORTH,
    player: Player = makeMockPlayer()
): Part {
    val substrate = position.relative(face.opposite)

    if (getBlockState(substrate).isAir) {
        setBlock(substrate, Blocks.STONE)
    }

    if (getBlockEntity(position) == null) {
        setBlock(position, BlockRegistry.MULTIPART_BLOCK.get())
    }

    val multipart = multipartAt(position)

    val isPlaced = multipart.place(
        player,
        absolutePos(position),
        face,
        partItem.part.get(),
        null,
        facing
    )

    checkThat(isPlaced) {
        "Could not place ${partItem.name} at $position on $face"
    }

    return multipart.getPart(face)
        ?: gameTestFail("Part ${partItem.name} missing after placement")
}

/**
 * Places a part on top of a stone block, at [x], [z] in the arena.
 * */
fun GameTestHelper.placePart(
    x: Int,
    z: Int,
    partItem: PartRegistry.PartRegistryItem,
    facing: FacingDirection = FacingDirection.NORTH
) = placePart(arenaPosition(x, z), partItem, Direction.UP, facing)

fun GameTestHelper.placeBigBlockFacingNorth(position: BlockPos, item: Item) =
    placeBigBlock(position, item, Direction.NORTH)

fun GameTestHelper.placeBigBlock(position: BlockPos, item: Item, facing: Direction) {
    val absolute = absolutePos(position)
    val floor = absolute.below()
    val player = FakePlayerFactory.getMinecraft(level)

    if (getBlockState(position.below()).isAir) {
        setBlock(position.below(), Blocks.STONE)
    }

    player.moveTo(absolute.x + 0.5, absolute.y + 4.0, absolute.z + 0.5, facing.toYRot(), 90.0f)
    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(item))

    val hit = BlockHitResult(Vec3.atCenterOf(floor).add(0.0, 0.5, 0.0), Direction.UP, floor, false)

    item.useOn(UseOnContext(player, InteractionHand.MAIN_HAND, hit))
}

fun GameTestHelper.placeBlock(position: BlockPos, block: Block): BlockEntity {
    setBlock(position, block)

    val absolute = absolutePos(position)

    block.setPlacedBy(level, absolute, level.getBlockState(absolute), makeMockPlayer(), ItemStack.EMPTY)

    return getBlockEntity(position) ?: gameTestFail("There is no block entity at $position")
}

fun GameTestHelper.placeCellBlock(position: BlockPos, block: Block) = placeBlock(position, block) as? CellBlockEntity<*>
    ?: gameTestFail("There is no cell at $position")

fun GameTestHelper.withProtectedBlock(position: BlockPos, action: () -> Unit) {
    val protected = absolutePos(position)

    val protection = Consumer<BlockEvent.BreakEvent> {
        if (it.pos == protected) {
            it.isCanceled = true
        }
    }

    MinecraftForge.EVENT_BUS.addListener(
        EventPriority.HIGHEST, false, BlockEvent.BreakEvent::class.java, protection
    )

    try {
        action()
    }
    finally {
        MinecraftForge.EVENT_BUS.unregister(protection)
    }
}

fun GameTestHelper.placeServerPlayer(position: BlockPos): ServerPlayer {
    val absolute = absoluteVec(Vec3.atBottomCenterOf(position))
    val connection = Connection(PacketFlow.SERVERBOUND)
    val player = ServerPlayer(level.server, level, GameProfile(UUID.randomUUID(), "test-player"))

    EmbeddedChannel(connection)
    level.server.playerList.placeNewPlayer(connection, player)
    player.setGameMode(GameType.CREATIVE)
    player.moveTo(absolute.x, absolute.y, absolute.z, 0.0f, 0.0f)

    return player
}

fun ServerPlayer.leave() {
    server.playerList.remove(this)
}

fun GameTestHelper.clickWithBucket(position: BlockPos, face: Direction): ItemStack {
    val player = placeServerPlayer(position.above(3))
    val target = absolutePos(position)
    val hand = InteractionHand.MAIN_HAND

    try {
        player.setGameMode(GameType.SURVIVAL)
        player.setItemInHand(hand, ItemStack(Items.BUCKET))

        player.gameMode.useItemOn(
            player, level, player.mainHandItem, hand, BlockHitResult(Vec3.atCenterOf(target), face, target, false)
        )

        return player.mainHandItem.copy()
    }
    finally {
        player.leave()
    }
}

fun GameTestHelper.multipartAt(position: BlockPos): MultipartBlockEntity =
    getBlockEntity(position) as? MultipartBlockEntity
        ?: gameTestFail("No multipart at $position")

fun GameTestHelper.partOrNullAt(position: BlockPos, face: Direction = Direction.UP): Part? =
    (getBlockEntity(position) as? MultipartBlockEntity)?.getPart(face)

fun GameTestHelper.partAt(position: BlockPos, face: Direction = Direction.UP): Part =
    partOrNullAt(position, face)
        ?: gameTestFail("No part at $position on $face")

fun GameTestHelper.partAt(x: Int, z: Int): Part = partAt(arenaPosition(x, z))

fun GameTestHelper.breakPartAt(position: BlockPos, face: Direction = Direction.UP) {
    level.destroyPart(partAt(position, face), false)
}

fun GameTestHelper.breakPartAt(x: Int, z: Int) = breakPartAt(arenaPosition(x, z))

@Suppress("UNCHECKED_CAST")
fun <C : Cell> Part.cellAs(): C {
    val partWithCell = this as? PartWithCell<*>
        ?: gameTestFail("$this does not have a cell")

    return partWithCell.cell as C
}

fun Part.cell(): Cell = cellAs()

fun Part.graph(): CellGraph = cell().graph

fun Part.isConnectedTo(other: Part) = cell().connections.contains(other.cell())

/**
 * Checks that the connection between the parts is present on both sides.
 * */
fun checkConnected(first: Part, second: Part) {
    checkThat(first.isConnectedTo(second) && second.isConnectedTo(first)) {
        "Expected ${first.cell().id} and ${second.cell().id} to be connected"
    }

    checkThat(first.graph() == second.graph()) {
        "Connected cells ${first.cell().id} and ${second.cell().id} are in different graphs"
    }
}

/**
 * Checks that there is no connection between the parts on either side.
 * */
fun checkNotConnected(first: Part, second: Part) {
    checkThat(!first.isConnectedTo(second) && !second.isConnectedTo(first)) {
        "Expected ${first.cell().id} and ${second.cell().id} not to be connected"
    }
}
