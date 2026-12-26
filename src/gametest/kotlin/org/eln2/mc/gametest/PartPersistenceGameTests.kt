package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.mathematics.geometry.Rotation2d
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.blocks.foundation.MultipartBlockEntity
import org.eln2.mc.common.parts.PartRegistry
import org.eln2.mc.common.parts.foundation.PartWithCell
import org.eln2.mc.common.specs.SpecRegistry
import org.eln2.mc.common.specs.foundation.SpecContainerPart
import org.eln2.mc.common.specs.foundation.SpecPlacementSnap
import org.eln2.mc.common.specs.foundation.SpecWithCell
import org.eln2.mc.extensions.putBlockPos
import org.eln2.mc.extensions.putDirection
import org.eln2.mc.extensions.putHorizontalFacing
import org.eln2.mc.extensions.putResourceLocation
import org.eln2.mc.mathematics.FacingDirection
import java.util.UUID

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object PartPersistenceGameTests {
    private const val PARTS = "Parts"
    private const val CUSTOM_TAG = "CustomTag"
    private const val GRAPH_ID = "GraphID"
    private const val COMPOUND_TAG = 10

    private val POSITION = arenaPosition(8, 8)

    private fun createPartTag(id: ResourceLocation, position: BlockPos, face: Direction, graphId: UUID?) =
        CompoundTag().also {
            it.putResourceLocation("ID", id)
            it.putBlockPos("Pos", position)
            it.putDirection("Face", face)
            it.putHorizontalFacing("Facing", FacingDirection.NORTH)

            if (graphId != null) {
                it.put(CUSTOM_TAG, CompoundTag().also { customTag -> customTag.putUUID(GRAPH_ID, graphId) })
            }
        }

    private fun findTagsWithGraph(tag: Tag): List<CompoundTag> = when (tag) {
        is CompoundTag -> {
            listOf(tag).filter { it.contains(GRAPH_ID) } + tag.allKeys.flatMap { findTagsWithGraph(tag.get(it)!!) }
        }
        is ListTag -> tag.flatMap { findTagsWithGraph(it) }
        else -> emptyList()
    }

    private fun MultipartBlockEntity.savedGraphIds() =
        findTagsWithGraph(saveWithFullMetadata()).map { it.getUUID(GRAPH_ID) }

    private fun MultipartBlockEntity.partsWithACell() = parts.values.filter { it is PartWithCell<*> && it.hasCell }

    private fun GameTestHelper.loadMultipart(tag: CompoundTag): MultipartBlockEntity {
        val multipart = MultipartBlockEntity(
            absolutePos(POSITION), BlockRegistry.MULTIPART_BLOCK.get().defaultBlockState()
        )

        multipart.load(tag.copy())
        multipart.setLevel(level)

        return multipart
    }

    private fun GameTestHelper.findProblemsWithoutGraph(
        name: ResourceLocation,
        tag: CompoundTag,
        graphId: UUID
    ): List<String> {
        val problems = ArrayList<String>()

        fun guarded(stage: String, action: () -> Unit) {
            try {
                action()
            }
            catch (exception: Exception) {
                LOG.error("$name failed at $stage", exception)
                problems.add("$name at $stage: $exception")
            }
        }

        val multipart = loadMultipart(tag)

        guarded("saving") {
            checkThat(multipart.getCells().isEmpty() && multipart.savedGraphIds() == listOf(graphId)) {
                "The saved graphs are ${multipart.savedGraphIds()} instead of $graphId"
            }
        }

        guarded("synchronizing") {
            multipart.updateTag
            multipart.parts.values.forEach { it.setSyncDirty() }
            multipart.updatePacket
        }

        guarded("ticking") {
            MultipartBlockEntity.tick(level, multipart.blockPos, multipart.blockState, multipart)
        }

        guarded("unloading") {
            multipart.onChunkUnloaded()
        }

        guarded("breaking") {
            val broken = loadMultipart(tag)

            broken.parts.values.toList().forEach { broken.breakPart(it, CompoundTag()) }
        }

        return problems
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun partsWithoutTheirSavedGraphCanBeSavedTickedAndRemoved(helper: GameTestHelper) {
        val problems = ArrayList<String>()
        var checked = 0

        PartRegistry.PARTS.entries.forEach { entry ->
            val graphId = UUID.randomUUID()
            val partTags = ListTag()
            val tag = CompoundTag()

            partTags.add(createPartTag(entry.id!!, helper.absolutePos(POSITION), Direction.UP, graphId))
            tag.put(PARTS, partTags)

            if (helper.loadMultipart(tag).getPart(Direction.UP) is PartWithCell<*>) {
                problems.addAll(helper.findProblemsWithoutGraph(entry.id!!, tag, graphId))
                checked++
            }
        }

        checkThat(checked > 20 && problems.isEmpty()) {
            "${problems.size} problems with $checked parts, first: ${problems.take(3)}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun specsWithoutTheirSavedGraphCanBeSavedTickedAndRemoved(helper: GameTestHelper) {
        val player = helper.placeServerPlayer(POSITION)
        val problems = ArrayList<String>()
        var checked = 0

        player.moveTo(player.x, player.y + 1.0, player.z, 0.0f, 90.0f)

        SpecRegistry.SPECS.entries.forEach { entry ->
            val container = helper.placePart(POSITION, PartRegistry.SPEC_CONTAINER_PART) as SpecContainerPart

            val isPlaced = container.placeSpec(
                player, Rotation2d.identity, SpecPlacementSnap.Free, entry.get(), isFreshlyPlacedSpecContainer = true
            )

            val hasCell = container.specs.values.any { it is SpecWithCell<*> }
            val tag = helper.multipartAt(POSITION).saveWithFullMetadata()

            helper.breakPartAt(POSITION)

            if (!isPlaced) {
                problems.add("${entry.id} was not placed")
            }

            if (hasCell) {
                val graphId = UUID.randomUUID()

                findTagsWithGraph(tag).forEach { it.putUUID(GRAPH_ID, graphId) }
                problems.addAll(helper.findProblemsWithoutGraph(entry.id!!, tag, graphId))
                checked++
            }
        }

        player.leave()

        checkThat(checked > 0 && problems.isEmpty()) {
            "${problems.size} problems with $checked specs, first: ${problems.take(3)}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun aPartWithoutItsSavedGraphDoesNotAffectItsNeighbors(helper: GameTestHelper) {
        val position = helper.absolutePos(POSITION)
        val wire = helper.placePart(POSITION, ELECTRICAL_WIRE_ITEM)
        val graphId = wire.graph().id
        val missingGraphId = UUID.randomUUID()
        val multipart = helper.multipartAt(POSITION)
        val tag = multipart.saveWithFullMetadata()
        val partTags = ListTag()

        helper.setBlock(POSITION.south(), Blocks.STONE)

        partTags.add(createPartTag(wire.id, position, Direction.NORTH, missingGraphId))
        partTags.addAll(tag.getList(PARTS, COMPOUND_TAG))
        partTags.add(createPartTag(wire.id, position, Direction.SOUTH, null))
        tag.put(PARTS, partTags)

        val restored = MultipartBlockEntity(position, multipart.blockState)

        multipart.onChunkUnloaded()
        restored.load(tag)
        helper.level.setBlockEntity(restored)

        val loaded = runCatching {
            checkThat(restored.partsWithACell().map { it.placement.face } == listOf(Direction.UP)) {
                "The parts with a cell are ${restored.partsWithACell().map { it.placement.face }}"
            }

            checkThat(restored.savedGraphIds().toSet() == setOf(graphId, missingGraphId)) {
                "The saved graphs are ${restored.savedGraphIds()}"
            }

            checkThat(restored.getCells().size == 1) {
                "The multipart has ${restored.getCells().size} cells"
            }
        }

        val connected = runCatching {
            val neighbor = helper.placePart(POSITION.west(), ELECTRICAL_WIRE_ITEM)

            checkConnected(helper.partAt(POSITION), neighbor)
        }

        val removed = runCatching {
            helper.breakPartAt(POSITION, Direction.NORTH)
            helper.breakPartAt(POSITION, Direction.SOUTH)
            helper.breakPartAt(POSITION)
        }

        val problems = listOf(loaded, connected, removed).mapNotNull { it.exceptionOrNull() }

        problems.forEach { LOG.error("A part without its graph causes problems", it) }

        checkThat(problems.isEmpty()) {
            "Problems with a part without its graph: $problems"
        }

        helper.succeed()
    }
}
