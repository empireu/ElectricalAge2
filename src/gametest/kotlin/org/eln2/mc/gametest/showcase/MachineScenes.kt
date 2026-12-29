package org.eln2.mc.gametest.showcase

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.util.FakePlayerFactory
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.eln2.mc.LOG
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.ThermalJointBlockEntity
import org.eln2.mc.common.content.ThermalWireCell
import org.eln2.mc.common.content.fluid.FluidPipeBlockEntity
import org.eln2.mc.common.content.fluid.FluidPipeBlockEntity.ModuleType
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2InventoryPower
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.content.processing.AlloyingSmelterBlock
import org.eln2.mc.common.content.processing.BurnerBlock
import org.eln2.mc.gametest.MachinePorts
import org.eln2.mc.gametest.cellAs
import org.eln2.mc.gametest.graph
import org.eln2.mc.mathematics.FacingDirection

object MachineScenes {
    private const val PLOT_SIZE = 14
    private const val PLOTS_PER_ROW = 4
    private const val PLOTS_PER_SCENE = PLOTS_PER_ROW * PLOTS_PER_ROW
    private const val PLOT_CENTER = 7

    private val JOINT get() = Eln2Kinetic.PRIMITIVE_STANDARD_IRON_STRAIGHT_JOINT.partInfo
    private val PIPE get() = Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get()

    private val PORTS = MachinePorts.MACHINES.chunked(PLOTS_PER_SCENE).mapIndexed { sceneIndex, machines ->
        fun centerX(index: Int) = index % PLOTS_PER_ROW * PLOT_SIZE + PLOT_CENTER
        fun centerZ(index: Int) = index / PLOTS_PER_ROW * PLOT_SIZE + PLOT_CENTER

        val shots = machines.flatMapIndexed { index, machine ->
            val target = Vec3(centerX(index) + 0.5, 0.45, centerZ(index) + 0.5)
            val offset = Vec3(machine.cameraDistance, 0.5 + machine.cameraDistance * 0.25, machine.cameraDistance * 0.8)
            val delay = if (index == 0) 80 else 8

            listOf(
                Shot("${machine.name}_front", target.add(offset), target, delay),
                Shot("${machine.name}_back", target.add(-offset.x, offset.y, -offset.z), target, 8)
            )
        }

        Scene("ports_${sceneIndex + 1}", shots) {
            floor(PLOTS_PER_ROW * PLOT_SIZE, PLOTS_PER_ROW * PLOT_SIZE)

            machines.forEachIndexed { index, machine ->
                val center = position(centerX(index), 0, centerZ(index))

                machine.place(level, center)

                MachinePorts.survey(level, center).forEach { port ->
                    LOG.info("PORT ${machine.name} $port")
                }
            }

            return@Scene null
        }
    }

    private fun SceneBuilder.cellBlock(x: Int, y: Int, z: Int, state: BlockState) {
        MachinePorts.placeCellBlock(level, position(x, y, z), state)
    }

    private fun SceneBuilder.pipes(vararg positions: Triple<Int, Int, Int>) {
        positions.forEach { (x, y, z) ->
            level.setBlockAndUpdate(position(x, y, z), PIPE.defaultBlockState())
        }
    }

    private fun SceneBuilder.valve(x: Int, z: Int, side: Direction, module: ModuleType) {
        val pipe = level.getBlockEntity(position(x, 0, z)) as FluidPipeBlockEntity

        pipe.modules[side.get3DDataValue()] = module
        pipe.setChanged()
        level.sendBlockUpdated(pipe.blockPos, pipe.blockState, pipe.blockState, Block.UPDATE_ALL)
    }

    private val REMADE = Scene(
        "remade_machines",
        listOf(
            Shot("left", Vec3(1.4, 1.6, 7.6), Vec3(4.0, 0.5, 4.5), 80),
            Shot("right", Vec3(15.6, 1.6, 7.6), Vec3(12.5, 0.5, 4.5), 10),
            Shot("tower", Vec3(18.6, 2.4, 8.4), Vec3(16.5, 1.4, 4.5), 10),
            Shot("tanks", Vec3(24.4, 2.6, 8.0), Vec3(21.6, 0.8, 4.4), 10)
        )
    ) {
        floor(26, 12)

        val burner = Eln2Processing.BURNER_BLOCK.block.get().defaultBlockState()
            .setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH)

        val smelter = Eln2Processing.ALLOYING_SMELTER_BLOCK.block.get().defaultBlockState()
            .setValue(HorizontalDirectionalBlock.FACING, Direction.SOUTH)

        cellBlock(2, 0, 4, burner)
        cellBlock(4, 0, 4, burner.setValue(BurnerBlock.LIT, true))
        cellBlock(6, 0, 4, smelter)
        cellBlock(8, 0, 4, smelter.setValue(AlloyingSmelterBlock.LIT, true))
        cellBlock(10, 0, 4, Eln2Processing.HYDROGEN_REDUCTION_FURNACE_BLOCK.block.get().defaultBlockState())
        cellBlock(13, 0, 4, Eln2InventoryPower.POWER_CELL_CHARGER_BLOCK.block.get().defaultBlockState())

        part(11, 4, Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part)
        part(12, 4, Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part)
        part(14, 4, Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part)
        pipes(Triple(2, 0, 3), Triple(3, 0, 3), Triple(4, 0, 3), Triple(10, 0, 3))

        cellBlock(16, 0, 4, Eln2Processing.INSULATED_DISTILLATION_MODULE_BLOCK.block.get().defaultBlockState())
        cellBlock(16, 1, 4, Eln2Processing.DISTILLATION_COLUMN_BLOCK.block.get().defaultBlockState())
        cellBlock(16, 2, 4, Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK.block.get().defaultBlockState())
        part(16, 5, Eln2Wires.STANDARD_INSULATED_COPPER_THERMAL_WIRE.part)
        part(16, 6, Eln2Wires.STANDARD_INSULATED_COPPER_THERMAL_WIRE.part)
        pipes(Triple(17, 0, 4), Triple(17, 2, 4), Triple(18, 2, 4))

        for (x in 20..21) {
            for (y in 0..1) {
                cellBlock(x, y, 4, Eln2Processing.LEAD_CHAMBER_BLOCK.block.get().defaultBlockState())
            }
        }

        cellBlock(23, 0, 4, Eln2ForgeFluids.IRON_TANK.blockAndItem.block.get().defaultBlockState())
        pipes(Triple(22, 0, 4), Triple(24, 0, 4))

        return@Scene null
    }

    private fun SceneBuilder.useWrench(position: BlockPos) {
        val player = FakePlayerFactory.getMinecraft(level)
        val hit = BlockHitResult(Vec3.atCenterOf(position), Direction.SOUTH, position, false)
        val wrench = ItemStack(Eln2Tools.WRENCH.get())

        player.setItemInHand(InteractionHand.MAIN_HAND, wrench)
        player.isShiftKeyDown = true
        wrench.useOn(UseOnContext(player, InteractionHand.MAIN_HAND, hit))
        player.isShiftKeyDown = false
    }

    private val REMADE_PROCESSING = Scene(
        "remade_processing",
        listOf(
            Shot("small", Vec3(4.4, 2.2, 8.2), Vec3(4.6, 0.8, 4.5), 100),
            Shot("burner", Vec3(0.4, 1.8, 7.0), Vec3(2.5, 1.0, 4.5), 10),
            Shot("sealer", Vec3(8.9, 1.5, 6.6), Vec3(7.5, 0.5, 4.5), 10),
            Shot("autoclaves", Vec3(13.6, 2.2, 8.4), Vec3(13.4, 0.6, 4.0), 10),
            Shot("inside", Vec3(16.0, 1.5, 7.2), Vec3(15.4, 0.6, 4.0), 10),
            Shot("oven", Vec3(19.0, 2.4, 8.4), Vec3(21.0, 0.8, 4.0), 10)
        )
    ) {
        floor(26, 12)

        bigBlock(2, 4, Eln2HeatGenerators.ADVANCED_COAL_BURNER_BLOCK_ITEM.get())
        cellBlock(5, 0, 4, Eln2PowerDevices.PRIMITIVE_DC_TO_DC_CONVERTER_BLOCK.block.get().defaultBlockState())
        bigBlock(7, 4, Eln2Processing.VACUUM_SEALING_BRUSHED_DC_MOTOR.blockAndItem.item.get())
        bigBlock(12, 4, Eln2Processing.VULCANIZING_AUTOCLAVE_BLOCK_ITEM.get())
        bigBlock(15, 4, Eln2Processing.VULCANIZING_AUTOCLAVE_BLOCK_ITEM.get())
        bigBlock(21, 4, Eln2Processing.COKE_OVEN_BLOCK_ITEM.get())

        part(3, 4, Eln2Wires.STANDARD_INSULATED_COPPER_THERMAL_WIRE.part)
        part(4, 4, Eln2Wires.SIGNAL_WIRE.part)
        part(8, 4, Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part)

        useWrench(position(15, 0, 4))

        return@Scene null
    }

    private val FITTINGS = Scene(
        "fittings",
        listOf(
            Shot("pipes", Vec3(7.6, 2.4, 8.6), Vec3(4.0, 0.5, 4.5), 80),
            Shot("valves", Vec3(1.2, 1.4, 7.4), Vec3(2.6, 0.5, 4.5), 10),
            Shot("joints", Vec3(14.4, 2.0, 7.6), Vec3(11.5, 0.4, 4.5), 23),
            Shot("hub", Vec3(10.2, 1.5, 6.4), Vec3(11.5, 0.4, 4.5), 7),
            Shot("radiators", Vec3(19.8, 1.9, 7.8), Vec3(17.5, 0.2, 4.5), 10)
        )
    ) {
        floor(22, 12)

        cellBlock(1, 0, 4, Eln2Processing.INSULATED_DISTILLATION_MODULE_BLOCK.block.get().defaultBlockState())
        cellBlock(6, 0, 4, Eln2Processing.INSULATED_DISTILLATION_MODULE_BLOCK.block.get().defaultBlockState())
        pipes(Triple(2, 0, 4), Triple(3, 0, 4), Triple(4, 0, 4), Triple(5, 0, 4))
        pipes(Triple(4, 0, 5), Triple(4, 0, 6), Triple(5, 0, 6), Triple(3, 1, 4), Triple(3, 2, 4), Triple(2, 2, 4))
        valve(2, 4, Direction.WEST, ModuleType.ExtractionValve)
        valve(5, 4, Direction.EAST, ModuleType.InsertionValve)

        part(11, 4, Eln2Kinetic.PRIMITIVE_STANDARD_IRON_HUB_JOINT.partInfo)
        part(11, 3, JOINT)
        part(11, 5, JOINT)
        part(10, 4, JOINT, FacingDirection.EAST)
        part(12, 4, JOINT, FacingDirection.EAST)

        val flywheel = part(11, 2, Eln2Kinetic.IRON_FLYWHEEL_PART)
        val flywheelCell = flywheel.cellAs<FlywheelCell>()

        val radiators = (16..18).map { part(it, 4, Eln2Wires.THERMAL_RADIATOR_PART) }

        part(16, 5, Eln2Wires.STANDARD_INSULATED_COPPER_THERMAL_WIRE.part)
        part(17, 5, Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part)
        part(15, 4, Eln2Wires.STANDARD_INSULATED_COPPER_THERMAL_WIRE.part)

        val hotRadiators = listOf(radiators.last(), part(18, 6, Eln2Wires.THERMAL_RADIATOR_PART))

        return@Scene {
            flywheelCell.graph.runSuspended {
                flywheelCell.kinetic.node.angularVelocity = 6.0
            }

            hotRadiators.forEach { radiator ->
                radiator.graph().runSuspended {
                    radiator.cellAs<ThermalWireCell>().thermalWire.thermalBody.temperature = Quantity(1000.0, KELVIN)
                }
            }
        }
    }

    private val HANGING_CONDUITS = Scene(
        "hanging_conduits",
        listOf(
            Shot("tower", Vec3(8.6, 4.2, 9.4), Vec3(4.6, 2.0, 4.5), 80),
            Shot("condenser", Vec3(6.4, 3.6, 6.8), Vec3(4.2, 2.4, 4.5), 10),
            Shot("floor", Vec3(13.6, 1.7, 7.6), Vec3(11.6, 0.9, 4.5), 10),
            Shot("elbow", Vec3(9.8, 1.2, 6.4), Vec3(11.0, 0.4, 4.5), 10),
            Shot("module", Vec3(18.4, 2.0, 7.4), Vec3(16.4, 0.8, 4.5), 10)
        )
    ) {
        floor(22, 12)

        val conduit = Eln2Wires.THERMAL_CONDUIT_BLOCK.block.get().defaultBlockState()
        val radiator = Eln2Wires.THERMAL_RADIATOR_BLOCK.block.get().defaultBlockState()

        cellBlock(3, 0, 4, Eln2Processing.FRACTIONATING_BASE_BLOCK.block.get().defaultBlockState())
        level.setBlockAndUpdate(position(3, 1, 4), Eln2Processing.FRACTIONATING_TRAY_BLOCK.block.get().defaultBlockState())
        cellBlock(3, 2, 4, Eln2Processing.FRACTIONATING_CONDENSER_BLOCK.block.get().defaultBlockState())
        cellBlock(4, 2, 4, conduit)
        cellBlock(5, 2, 4, conduit)
        cellBlock(5, 3, 4, conduit)
        cellBlock(6, 3, 4, radiator)
        cellBlock(7, 3, 4, radiator)

        part(10, 4, Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part)
        part(9, 4, Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part)
        cellBlock(11, 0, 4, conduit)
        cellBlock(11, 1, 4, conduit)
        cellBlock(12, 1, 4, conduit)
        cellBlock(13, 1, 4, radiator)

        cellBlock(15, 0, 4, Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK.block.get().defaultBlockState())
        cellBlock(16, 0, 4, radiator)

        return@Scene {
            val cell = (level.getBlockEntity(position(13, 1, 4)) as ThermalJointBlockEntity).cell

            cell.graph.runSuspended {
                cell.thermalWire.thermalBody.temperature = Quantity(1000.0, KELVIN)
            }
        }
    }

    private val WALL_SHAFTS = Scene(
        "wall_shafts",
        listOf(
            Shot("fan", Vec3(5.2, 1.9, 7.2), Vec3(4.0, 0.5, 4.5), 40),
            Shot("crusher", Vec3(9.2, 1.9, 7.2), Vec3(8.0, 0.5, 4.5), 10),
            Shot("edge", Vec3(14.6, 2.6, 7.4), Vec3(13.0, 0.9, 4.5), 10),
            Shot("corner", Vec3(19.6, 3.0, 7.4), Vec3(18.0, 1.1, 4.5), 10)
        )
    ) {
        floor(22, 12)

        val hubJoint = Eln2Kinetic.PRIMITIVE_STANDARD_IRON_HUB_JOINT.partInfo

        fun glass(x: Int, y: Int, z: Int) {
            level.setBlockAndUpdate(position(x, y, z), Blocks.GLASS.defaultBlockState())
        }

        glass(4, 0, 3)
        cellBlock(3, 0, 4, Eln2PowerDevices.KINETIC_COOLING_FAN_BLOCK.block.get().defaultBlockState())
        part(4, 4, hubJoint, face = Direction.SOUTH)

        glass(8, 0, 3)
        cellBlock(7, 0, 4, Eln2Processing.CRUSHER_PRIMITIVE_KINETIC.blockAndItem.block.get().defaultBlockState())
        part(8, 4, hubJoint, face = Direction.SOUTH)

        glass(12, 0, 4)
        part(12, 4, hubJoint, y = 1)
        part(13, 4, hubJoint, face = Direction.EAST)

        glass(17, 0, 4)
        glass(18, 1, 3)
        part(17, 4, hubJoint, y = 1)
        part(18, 4, hubJoint, face = Direction.EAST)
        part(18, 4, hubJoint, y = 1, face = Direction.SOUTH)

        return@Scene {}
    }

    private val WOODEN_SHAFTS = Scene(
        "wooden_shafts",
        listOf(
            Shot("line", Vec3(8.2, 3.2, 8.6), Vec3(4.4, 0.4, 4.6), 80),
            Shot("gearboxes", Vec3(6.6, 1.7, 6.4), Vec3(4.5, 0.5, 4.8), 20),
            Shot("hub", Vec3(6.4, 1.9, 1.2), Vec3(4.5, 0.5, 2.8), 20)
        )
    ) {
        floor(9, 9)

        part(4, 7, Eln2Kinetic.HAND_CRANK_PART)
        part(4, 6, Eln2Kinetic.WOODEN_GEARBOX_2.partInfo)
        part(4, 5, Eln2Kinetic.WOODEN_GEARBOX_4.partInfo, FacingDirection.SOUTH)
        part(4, 4, Eln2Kinetic.WOODEN_STRAIGHT_JOINT.partInfo)
        part(4, 3, Eln2Kinetic.WOODEN_HUB_JOINT.partInfo)
        part(4, 2, Eln2Kinetic.WOODEN_STRAIGHT_JOINT.partInfo)
        part(5, 3, Eln2Kinetic.WOODEN_STRAIGHT_JOINT.partInfo, FacingDirection.EAST)
        part(3, 3, JOINT, FacingDirection.EAST)

        return@Scene null
    }

    private val STEEL_SHAFTS = Scene(
        "steel_shafts",
        listOf(
            Shot("line", Vec3(8.6, 3.2, 8.6), Vec3(4.4, 0.4, 4.6), 80),
            Shot("comparison", Vec3(4.6, 2.6, 9.4), Vec3(4.6, 0.5, 4.6), 20)
        )
    ) {
        floor(9, 9)

        part(5, 7, Eln2Kinetic.STEEL_FLYWHEEL_PART)
        part(5, 6, Eln2Kinetic.STEEL_GEARBOX_2.partInfo)
        part(5, 5, Eln2Kinetic.STEEL_GEARBOX_4.partInfo, FacingDirection.SOUTH)
        part(5, 4, Eln2Kinetic.STEEL_STRAIGHT_JOINT.partInfo)
        part(5, 3, Eln2Kinetic.STEEL_HUB_JOINT.partInfo)
        part(5, 2, Eln2Kinetic.STEEL_STRAIGHT_JOINT.partInfo)

        part(3, 7, Eln2Kinetic.IRON_FLYWHEEL_PART)
        part(3, 6, Eln2Kinetic.IRON_GEARBOX_2.partInfo)
        part(3, 5, Eln2Kinetic.IRON_GEARBOX_4.partInfo, FacingDirection.SOUTH)
        part(3, 4, JOINT)
        part(3, 3, Eln2Kinetic.PRIMITIVE_STANDARD_IRON_HUB_JOINT.partInfo)
        part(3, 2, JOINT)

        return@Scene null
    }

    val ALL = PORTS + REMADE + REMADE_PROCESSING + FITTINGS + HANGING_CONDUITS + WALL_SHAFTS + WOODEN_SHAFTS +
        STEEL_SHAFTS
}
