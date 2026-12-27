package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.registries.ForgeRegistries
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.eln2.mc.Locators
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.ThermalConduitCell
import org.eln2.mc.common.content.ThermalJoint
import org.eln2.mc.common.content.ThermalJointBlock
import org.eln2.mc.common.content.ThermalJointBlockEntity
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.content.processing.FractionatorCondenserCell
import org.eln2.mc.mathematics.Base6Direction3dMask

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object ThermalJointGameTests {
    private const val HOT_TEMPERATURE = 500.0

    private val CONDUIT get() = Eln2Wires.THERMAL_CONDUIT_BLOCK.block.get()
    private val RADIATOR get() = Eln2Wires.THERMAL_RADIATOR_BLOCK.block.get()

    private fun GameTestHelper.placeJoint(position: BlockPos, block: Block = CONDUIT) =
        placeCellBlock(position, block) as ThermalJointBlockEntity

    private fun GameTestHelper.jointAt(position: BlockPos) = getBlockEntity(position) as? ThermalJointBlockEntity
        ?: gameTestFail("No conduit at $position")

    private fun GameTestHelper.checkJoints(position: BlockPos, vararg expected: Pair<Direction, ThermalJoint>) {
        val state = getBlockState(position)
        val actual = ThermalJointBlock.JOINTS
            .mapValues { state.getValue(it.value) }
            .filterValues { it != ThermalJoint.None }

        checkThat(actual == expected.toMap()) {
            "The block at $position shows the joints $actual instead of ${expected.toMap()}"
        }
    }

    private fun CellBlockEntity<*>.isConnectedTo(other: CellBlockEntity<*>) = cell.connections.contains(other.cell)

    private val ThermalJointBlockEntity.temperature
        get() = cell.graph.runSuspended { !cell.thermalWire.thermalBody.temperature }

    private fun ThermalJointBlockEntity.heat() = cell.graph.runSuspended {
        cell.thermalWire.thermalBody.temperature = Quantity(HOT_TEMPERATURE, KELVIN)
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun conduitsCarryHeatUpThroughTheAir(helper: GameTestHelper) {
        val positions = (1..3).map { arenaPosition(6, 6).above(it) }
        val conduits = positions.map { helper.placeJoint(it) }
        val initial = conduits.last().temperature

        helper.checkJoints(positions[0], Direction.UP to ThermalJoint.Center)
        helper.checkJoints(positions[1], Direction.UP to ThermalJoint.Center, Direction.DOWN to ThermalJoint.Center)
        helper.checkJoints(positions[2], Direction.DOWN to ThermalJoint.Center)
        conduits.first().heat()

        helper.startSequence()
            .thenExecuteAfter(40) {
                checkThat(conduits.last().temperature > initial + 20.0) {
                    "The upper conduit only went from $initial K to ${conduits.last().temperature} K"
                }

                helper.setBlock(positions[1], Blocks.AIR)
                helper.checkJoints(positions[0])
                helper.checkJoints(positions[2])
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun conduitsJoinTheMachinesWithThePipelikeMask(helper: GameTestHelper) {
        val center = arenaPosition(6, 6)

        listOf(
            Eln2Processing.INSULATED_DISTILLATION_MODULE_BLOCK,
            Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK,
            Eln2Processing.FRACTIONATING_BASE_BLOCK,
            Eln2Processing.FRACTIONATING_CONDENSER_BLOCK
        ).forEach { machineBlock ->
            val machine = helper.placeCellBlock(center, machineBlock.block.get())!!

            Direction.Plane.HORIZONTAL.forEach { side ->
                val position = center.relative(side)
                val conduit = helper.placeJoint(position)

                checkThat(conduit.isConnectedTo(machine) && machine.isConnectedTo(conduit)) {
                    "${machineBlock.name} does not take a conduit on its $side side"
                }

                helper.checkJoints(position, side.opposite to ThermalJoint.Floor)
                helper.setBlock(position, Blocks.AIR)
            }

            val top = helper.placeJoint(center.above())

            checkThat(!top.isConnectedTo(machine)) {
                "${machineBlock.name} takes a conduit on its top"
            }

            helper.setBlock(center.above(), Blocks.AIR)
            helper.setBlock(center, Blocks.AIR)
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun onlyMachinesThatTakeConduitsHaveThePipelikeMask(helper: GameTestHelper) {
        val expected = listOf(
            Eln2Processing.INSULATED_DISTILLATION_MODULE_BLOCK,
            Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK,
            Eln2Processing.FRACTIONATING_BASE_BLOCK,
            Eln2Processing.FRACTIONATING_CONDENSER_BLOCK
        ).map { it.block.get() }.toSet()

        val actual = ForgeRegistries.BLOCKS.values
            .filterIsInstance<UprightHorizontalDirectionCellBlock<*>>()
            .filter { block ->
                val locator = Locators.buildLocator { block.appendLocatorData(block.defaultBlockState(), it) }

                locator.get(Locators.PIPELIKE_MASK) == Base6Direction3dMask.HORIZONTALS
            }
            .toSet()

        checkThat(actual == expected) { "The blocks with the mask are $actual" }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun conduitJoinsAFloorConduitButNoOtherMachine(helper: GameTestHelper) {
        val conduit = helper.placeJoint(arenaPosition(6, 6))
        val floorConduit = helper.placePart(5, 6, Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part)
        val electricalWire = helper.placePart(6, 5, Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part)
        val burner = helper.placeCellBlock(
            arenaPosition(7, 6), Eln2HeatGenerators.BASIC_FUEL_BURNER_BLOCK.block.get()
        )!!

        checkThat(conduit.cell.connections.contains(floorConduit.cell())) {
            "The conduit does not join the one on the floor"
        }

        checkThat(!conduit.cell.connections.contains(electricalWire.cell())) {
            "The conduit joins an electrical wire"
        }

        checkThat(!conduit.isConnectedTo(burner)) {
            "The conduit joins a burner that has no pipelike heat port"
        }

        helper.checkJoints(arenaPosition(6, 6), Direction.WEST to ThermalJoint.Floor)
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun placedConduitsOnlyJoinTheClickedBlock(helper: GameTestHelper) {
        val player = helper.placeServerPlayer(arenaPosition(9, 9))
        val first = arenaPosition(3, 6)
        val second = first.east()
        val upper = second.above()
        val third = second.east()
        val separate = third.south()

        fun placeAgainst(position: BlockPos, face: Direction, item: ItemStack) {
            val target = helper.absolutePos(position)
            val hit = BlockHitResult(Vec3.atCenterOf(target).relative(face, 0.15), face, target, false)

            player.setItemInHand(InteractionHand.MAIN_HAND, item)
            player.gameMode.useItemOn(player, helper.level, player.mainHandItem, InteractionHand.MAIN_HAND, hit)
        }

        fun wrench(position: BlockPos, side: Direction, distance: Double): InteractionResult {
            val target = helper.absolutePos(position)
            val hit = BlockHitResult(Vec3.atCenterOf(target).relative(side, distance), side, target, false)

            return helper.jointAt(position).applyWrench(
                Eln2Tools.WRENCH.get(), UseOnContext(player, InteractionHand.MAIN_HAND, hit)
            )
        }

        val conduitItem = Eln2Wires.THERMAL_CONDUIT_BLOCK.item.get()
        val radiatorItem = Eln2Wires.THERMAL_RADIATOR_BLOCK.item.get()

        helper.placeJoint(first)
        helper.setBlock(second.south(), Blocks.STONE)
        placeAgainst(first, Direction.EAST, ItemStack(conduitItem))
        placeAgainst(second, Direction.UP, ItemStack(radiatorItem))
        placeAgainst(second.south(), Direction.EAST, ItemStack(conduitItem))
        placeAgainst(second, Direction.EAST, ItemStack(conduitItem))

        helper.checkJoints(first, Direction.EAST to ThermalJoint.Center)
        helper.checkJoints(
            second,
            Direction.WEST to ThermalJoint.Center,
            Direction.UP to ThermalJoint.Center,
            Direction.EAST to ThermalJoint.Center
        )
        helper.checkJoints(upper, Direction.DOWN to ThermalJoint.Center)
        helper.checkJoints(third, Direction.WEST to ThermalJoint.Center)
        helper.checkJoints(separate)

        checkThat(wrench(second, Direction.UP, 0.4).consumesAction()) {
            "The wrench does not close the joint"
        }

        checkThat(!helper.jointAt(second).isConnectedTo(helper.jointAt(upper))) {
            "The blocks are still connected after using the wrench"
        }

        helper.checkJoints(upper)

        checkThat(wrench(upper, Direction.DOWN, 0.375).consumesAction()) {
            "The wrench does not open the joint"
        }

        helper.checkJoints(upper, Direction.DOWN to ThermalJoint.Center)
        player.leave()
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun joinedConduitsAreSavedWithTheirClosedSides(helper: GameTestHelper) {
        val conduit = helper.placeJoint(arenaPosition(6, 6))
        val module = helper.placeCellBlock(
            arenaPosition(7, 6), Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK.block.get()
        )!!

        checkThat(conduit.isConnectedTo(module)) { "The conduit does not join the module" }
        conduit.cell.setSideOpen(Direction.UP, false)

        val graph = conduit.cell.graph
        val restored = CellGraph.fromNbt(graph.runSuspended { graph.toNbt() }, CellGraphManager(helper.level), helper.level)
        val restoredConduit = restored.getCellByLocator(conduit.cell.locator) as ThermalConduitCell
        val restoredModule = restored.getCellByLocator(module.cell.locator)

        checkThat(restoredConduit.connections.contains(restoredModule)) {
            "The loaded conduit does not join the module"
        }

        checkThat(!restoredConduit.setSideOpen(Direction.UP, false) && restoredConduit.setSideOpen(Direction.DOWN, false)) {
            "The loaded conduit does not have the same open sides"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun radiatorInTheAirCoolsTheTopOfTheTower(helper: GameTestHelper) {
        val block = Eln2Processing.FRACTIONATING_CONDENSER_BLOCK.block.get()
        val cooled = helper.placeCellBlock(arenaPosition(3, 6), block)!!.cell as FractionatorCondenserCell
        val alone = helper.placeCellBlock(arenaPosition(10, 6), block)!!.cell as FractionatorCondenserCell
        val radiatorPosition = arenaPosition(4, 6).above(2)

        helper.placeJoint(arenaPosition(4, 6))
        helper.placeJoint(arenaPosition(4, 6).above())
        val radiator = helper.placeJoint(radiatorPosition, RADIATOR)
        val ambient = radiator.temperature

        listOf(cooled, alone).forEach {
            it.graph.runSuspended {
                it.thermal.thermalBody.temperature = Quantity(HOT_TEMPERATURE, KELVIN)
            }
        }

        fun temperatureOf(cell: FractionatorCondenserCell) = cell.graph.runSuspended {
            !cell.thermal.thermalBody.temperature
        }

        helper.startSequence()
            .thenExecuteAfter(150) {
                val lossWithRadiator = HOT_TEMPERATURE - temperatureOf(cooled)
                val lossAlone = HOT_TEMPERATURE - temperatureOf(alone)

                checkThat(radiator.temperature > ambient + 5.0) {
                    "The radiator only has ${radiator.temperature} K"
                }

                checkThat(lossWithRadiator > 2.0 * lossAlone) {
                    "The condenser cooled down by $lossWithRadiator K with the radiator and by $lossAlone K without it"
                }
            }
            .thenSucceed()
    }
}
