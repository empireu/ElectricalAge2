package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.parts.PartRegistry
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object MachinePortGameTests {
    private const val TICKS_PER_MACHINE = 2

    private val POSITION = arenaPosition(6, 6)
    private val THERMAL_WIRE get() = Eln2Wires.STANDARD_INSULATED_COPPER_THERMAL_WIRE.part
    private val JOINT get() = Eln2Kinetic.PRIMITIVE_STANDARD_IRON_STRAIGHT_JOINT.partInfo

    private fun machine(name: String) = MachinePorts.MACHINES.first { it.name == name }

    private fun GameTestHelper.placeFloor() {
        BlockPos.betweenClosed(POSITION.offset(-5, -1, -5), POSITION.offset(5, -1, 5)).forEach {
            setBlock(it, Blocks.STONE)
        }
    }

    private fun GameTestHelper.placeMachine(machine: Machine) {
        machine.place(level, absolutePos(POSITION))
    }

    private fun GameTestHelper.findPortsThatDependOnOrder(machine: Machine): List<String> {
        val center = absolutePos(POSITION)

        LOG.info("Testing the ports of ${machine.name} at $center")
        placeMachine(machine)

        val ports = MachinePorts.survey(level, center)

        if (ports.isEmpty()) {
            return listOf("${machine.name} has no ports")
        }

        MachinePorts.remove(level, center)
        placeMachine(machine)

        val probeCells = ports.mapNotNull { it.part?.cell() }.toSet()

        val failures = ports
            .filter { it.part != null && !MachinePorts.isConnectedToMachine(it.part, probeCells) }
            .map { "${machine.name} $it" }

        MachinePorts.remove(level, center)
        ports.forEach { MachinePorts.remove(level, it.position) }

        val leftovers = MachinePorts.occupiedPositions(level, center)

        checkThat(leftovers.isEmpty()) {
            "${machine.name} left blocks behind at $leftovers"
        }

        return failures
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun machinesConnectToCablesThatWerePlacedFirst(helper: GameTestHelper) {
        val failures = ArrayList<String>()

        helper.placeFloor()

        MachinePorts.MACHINES.forEachIndexed { index, machine ->
            helper.runAtTickTime((index + 1L) * TICKS_PER_MACHINE) {
                failures.addAll(helper.findPortsThatDependOnOrder(machine))
            }
        }

        helper.runAtTickTime((MachinePorts.MACHINES.size + 1L) * TICKS_PER_MACHINE) {
            checkThat(failures.isEmpty()) {
                "Ports that only connect to cables placed later: ${failures.joinToString()}"
            }

            helper.succeed()
        }
    }

    private fun GameTestHelper.checkConnectsInBothOrders(
        machine: Machine,
        position: BlockPos,
        item: PartRegistry.PartRegistryItem,
        facing: FacingDirection = FacingDirection.NORTH
    ) {
        fun checkConnected(part: Part, order: String) {
            checkThat(part.cell().connections.isNotEmpty()) {
                "${item.name} at $position doesn't connect to ${machine.name}, $order"
            }
        }

        placeMachine(machine)

        val part = placePart(position, item, Direction.UP, facing)

        checkConnected(part, "placed after it")
        MachinePorts.remove(level, absolutePos(POSITION))
        placeMachine(machine)
        checkConnected(part, "placed before it")
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun autoclaveTakesHeatAtItsRearEnd(helper: GameTestHelper) {
        helper.placeFloor()
        helper.checkConnectsInBothOrders(machine("vulcanizing_autoclave"), POSITION.north(2), THERMAL_WIRE)

        val besideThePort = helper.placePart(POSITION.north().west(), THERMAL_WIRE)

        checkThat(besideThePort.cell().connections.isEmpty()) {
            "The conduit beside the autoclave is connected, but there is no port"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pressureBoilerTakesHeatAlongBothSides(helper: GameTestHelper) {
        helper.placeFloor()

        listOf(POSITION.east(2), POSITION.west(2), POSITION.east(2).north(4), POSITION.west(2).north(4)).forEach {
            helper.setBlock(it.below(), Blocks.STONE)
            helper.checkConnectsInBothOrders(machine("pressure_boiler"), it, THERMAL_WIRE)
            MachinePorts.remove(helper.level, helper.absolutePos(POSITION))
            MachinePorts.remove(helper.level, helper.absolutePos(it))
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun steamTurbineConnectsToShaftsThatWerePlacedFirst(helper: GameTestHelper) {
        val shaftPosition = POSITION.offset(-2, 1, -1)

        helper.placeFloor()
        helper.setBlock(shaftPosition.below(), Blocks.STONE)
        helper.checkConnectsInBothOrders(machine("steam_turbine"), shaftPosition, JOINT, FacingDirection.EAST)
        helper.succeed()
    }
}
