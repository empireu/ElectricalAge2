package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.registries.ForgeRegistries
import org.ageseries.libage.data.Locator
import org.ageseries.libage.data.put
import org.ageseries.libage.data.requireLocator
import org.eln2.mc.LOG
import org.eln2.mc.Locators
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.foundation.CellBlock
import org.eln2.mc.common.blocks.foundation.MultipartBlockEntity
import org.eln2.mc.common.cells.foundation.Cell
import org.eln2.mc.common.cells.foundation.CellEnvironment
import org.eln2.mc.common.cells.foundation.CellLayer
import org.eln2.mc.common.cells.foundation.SidedKinetic
import org.eln2.mc.common.content.SteamTurbineKineticPortCell
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.parts.foundation.CellPart
import org.eln2.mc.common.parts.foundation.PartItem
import org.eln2.mc.common.parts.foundation.PartPlacementInfo
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.Base6Direction3dMask
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object ShaftConnectionGameTests {
    private val HUB_JOINT get() = Eln2Kinetic.PRIMITIVE_STANDARD_IRON_HUB_JOINT
    private val FAN get() = Eln2PowerDevices.KINETIC_COOLING_FAN_BLOCK.block.get()

    private fun createCell(level: ServerLevel, position: BlockPos, state: BlockState): Cell {
        val block = state.block as CellBlock<*>

        val locator = Locators.buildLocator {
            it.put(CELL_LAYER, CellLayer.Block)
            it.put(BLOCK, position)
            block.appendLocatorData(state, it)
        }

        return block.getCellProvider().create(locator, CellEnvironment.evaluate(level, locator))
    }

    private fun createJointCell(level: ServerLevel, position: BlockPos): Cell {
        val locator = Locators.buildLocator {
            it.put(CELL_LAYER, CellLayer.Part)
            it.put(BLOCK, position)
            it.put(CONVENTIONAL_FACING, FacingDirection.NORTH)
            it.put(SUBSTRATE_FACE, Direction.UP)
        }

        return HUB_JOINT.cell.get().create(locator, CellEnvironment.evaluate(level, locator))
    }

    private fun Locator.sideTowards(direction: Direction) = Base6Direction3d.fromForwardUp(
        requireLocator(Locators.CONVENTIONAL_FACING),
        requireLocator(Locators.SUBSTRATE_FACE),
        direction
    )

    private fun findWrongMask(level: ServerLevel, cell: Cell): String? {
        val position = cell.locator.requireLocator(Locators.BLOCK)
        val mask = cell.locator.get(Locators.PIPELIKE_MASK) ?: Base6Direction3dMask.EMPTY

        val shaftSides = Base6Direction3dMask.of(
            Direction.entries.filter { direction ->
                val joint = createJointCell(level, position.relative(direction))

                (cell as SidedKinetic<*>).getKineticSizeOnSide(cell.locator.sideTowards(direction), joint) != null
            }
        )

        val isCorrect = if (cell is SteamTurbineKineticPortCell) {
            mask != Base6Direction3dMask.EMPTY && shaftSides.hasAll(mask)
        }
        else {
            mask == shaftSides
        }

        return if (isCorrect) {
            null
        }
        else {
            "${cell.id} takes shafts on $shaftSides, but its mask is $mask"
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everyMachineWithAShaftIsPipelike(helper: GameTestHelper) {
        val position = helper.absolutePos(arenaPosition(6, 6))
        val failures = LinkedHashSet<String>()
        val machines = LinkedHashSet<Block>()

        ForgeRegistries.BLOCKS.values.filterIsInstance<CellBlock<*>>().forEach { block ->
            val states = if (block.defaultBlockState().hasProperty(HorizontalDirectionalBlock.FACING)) {
                Direction.Plane.HORIZONTAL.map {
                    block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, it)
                }
            }
            else {
                listOf(block.defaultBlockState())
            }

            states
                .map { createCell(helper.level, position, it) }
                .filter { it is SidedKinetic<*> }
                .forEach { cell ->
                    machines.add(block)
                    findWrongMask(helper.level, cell)?.let { failures.add(it) }
                }
        }

        LOG.info("Machines with shafts: {}", machines)
        checkThat(FAN in machines) { "The fan is missing from the machines with shafts" }
        checkThat(failures.isEmpty()) { failures.joinToString() }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everyPartWithAShaftIsPipelike(helper: GameTestHelper) {
        val firstPart = helper.placePart(arenaPosition(6, 6), HUB_JOINT.partInfo)
        val multipart = helper.getBlockEntity(arenaPosition(6, 6)) as MultipartBlockEntity
        val position = firstPart.placement.position
        val failures = LinkedHashSet<String>()
        val parts = LinkedHashSet<String>()

        ForgeRegistries.ITEMS.values.filterIsInstance<PartItem>().map { it.partProvider.value }.forEach { provider ->
            listOf(
                Direction.UP to FacingDirection.NORTH,
                Direction.UP to FacingDirection.EAST,
                Direction.WEST to FacingDirection.NORTH,
                Direction.DOWN to FacingDirection.WEST
            ).forEach { (face, facing) ->
                val part = provider.create(
                    PartPlacementInfo(position, face, facing, helper.level, multipart, provider)
                )

                if (part is CellPart<*>) {
                    val cell = part.provider.create(
                        part.locator,
                        CellEnvironment.evaluate(helper.level, part.locator)
                    )

                    if (cell is SidedKinetic<*>) {
                        parts.add(provider.id.path)
                        findWrongMask(helper.level, cell)?.let { failures.add(it) }
                    }
                }
            }
        }

        LOG.info("Parts with shafts: {}", parts)
        checkThat(HUB_JOINT.id in parts) { "The hub joint is missing from the parts with shafts" }
        checkThat(failures.isEmpty()) { failures.joinToString() }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun fanJoinsJointsOnEverySurface(helper: GameTestHelper) {
        listOf(Direction.UP, Direction.DOWN, Direction.NORTH, Direction.SOUTH).forEachIndexed { index, face ->
            val z = 1 + index * 3
            val firstFan = helper.placeCellBlock(arenaPosition(3, z), FAN)
            val firstJoint = helper.placePart(arenaPosition(4, z), HUB_JOINT.partInfo, face)

            checkThat(firstFan.cell.connections == listOf(firstJoint.cell())) {
                "The fan does not join a joint on $face that was placed after it"
            }

            val secondJoint = helper.placePart(arenaPosition(8, z), HUB_JOINT.partInfo, face)
            val secondFan = helper.placeCellBlock(arenaPosition(9, z), FAN)

            checkThat(secondFan.cell.connections == listOf(secondJoint.cell())) {
                "The fan does not join a joint on $face that was placed before it"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun jointsOnlyGoAroundAnEdgeThroughAThirdJoint(helper: GameTestHelper) {
        val top = helper.placePart(BlockPos(5, 3, 5), HUB_JOINT.partInfo, Direction.UP)
        val side = helper.placePart(BlockPos(6, 2, 5), HUB_JOINT.partInfo, Direction.EAST)

        checkNotConnected(top, side)

        val corner = helper.placePart(BlockPos(6, 3, 5), HUB_JOINT.partInfo, Direction.SOUTH)

        checkConnected(top, corner)
        checkConnected(side, corner)
        checkNotConnected(top, side)
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun turbineShaftJoinsAJointOnTheCeiling(helper: GameTestHelper) {
        val position = arenaPosition(6, 6)
        val turbine = MachinePorts.MACHINES.first { it.name == "steam_turbine" }

        BlockPos.betweenClosed(position.offset(-3, -1, -4), position.offset(4, -1, 2)).forEach {
            helper.setBlock(it, Blocks.STONE)
        }

        turbine.place(helper.level, helper.absolutePos(position))

        val joint = helper.placePart(position.offset(-2, 1, -1), HUB_JOINT.partInfo, Direction.DOWN)

        checkThat(joint.cell().connections.any { it is SteamTurbineKineticPortCell }) {
            "The joint on the ceiling does not join the shaft of the turbine"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun conduitsDoNotJoinShafts(helper: GameTestHelper) {
        listOf(
            Eln2Processing.STIRRED_REACTOR_BLOCK.block.get(),
            Eln2Kinetic.STIRLING_ENGINE_BLOCK.block.get()
        ).forEachIndexed { index, block ->
            val position = arenaPosition(3 + 5 * index, 6)
            val machine = helper.placeCellBlock(position, block)

            Direction.Plane.HORIZONTAL.forEach {
                helper.placeCellBlock(position.relative(it), Eln2Wires.THERMAL_CONDUIT_BLOCK.block.get())
            }

            checkThat(machine.cell.connections.isEmpty()) {
                "A conduit joins $block, which has no pipelike heat port"
            }
        }

        helper.succeed()
    }
}
