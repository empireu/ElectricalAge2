package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.FakePlayerFactory
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.blocks.foundation.MultipartBlockEntity
import org.eln2.mc.common.cells.foundation.Cell
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2Batteries
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.content.modules.Eln2FlowControl
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Hydrogen
import org.eln2.mc.common.content.modules.Eln2InventoryPower
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Metallurgy
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.content.modules.Eln2Thermal
import org.eln2.mc.common.content.modules.Eln2ThinFilms
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.parts.PartRegistry
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.extensions.destroyPart
import org.eln2.mc.mathematics.FacingDirection

class Machine(val name: String, val cameraDistance: Double, val place: (level: ServerLevel, position: BlockPos) -> Unit)

class MachinePort(
    val kind: String,
    val side: Direction,
    val offset: BlockPos,
    val position: BlockPos,
    val part: Part?
) {
    override fun toString() = "$kind on the $side of the block at ${offset.x} ${offset.z}"
}

object MachinePorts {
    private const val SURVEY_RADIUS = 5
    private const val SINGLE_BLOCK_CAMERA = 1.7

    private val WIRES get() = listOf(
        "thermal" to Eln2Wires.STANDARD_INSULATED_COPPER_THERMAL_WIRE.part,
        "electrical" to ELECTRICAL_WIRE_ITEM,
        "signal" to SIGNAL_WIRE_ITEM,
        "kinetic" to Eln2Kinetic.PRIMITIVE_STANDARD_IRON_STRAIGHT_JOINT.partInfo
    )

    private fun single(name: String, block: () -> Block) = Machine(name, SINGLE_BLOCK_CAMERA) { level, position ->
        placeCellBlock(level, position, block().defaultBlockState())
    }

    private fun big(name: String, cameraDistance: Double, item: () -> Item) =
        Machine(name, cameraDistance) { level, position ->
            placeBigBlock(level, position, item())
        }

    private fun small(name: String, item: () -> PartRegistry.PartRegistryItem) =
        Machine(name, SINGLE_BLOCK_CAMERA) { level, position ->
            placePart(level, position, item(), FacingDirection.NORTH)
        }

    val MACHINES = listOf(
        single("primitive_burner") { Eln2HeatGenerators.PRIMITIVE_BURNER_BLOCK.block.get() },
        single("basic_fuel_burner") { Eln2HeatGenerators.BASIC_FUEL_BURNER_BLOCK.block.get() },
        single("fuel_burner") { Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get() },
        single("rheostat") { Eln2HeatGenerators.RHEOSTAT_BLOCK.block.get() },
        single("resistance_heater") { Eln2HeatGenerators.RESISTANCE_HEATER_BLOCK.block.get() },
        single("electric_heater") { Eln2HeatGenerators.ELECTRIC_HEATER_BLOCK.block.get() },
        single("power_cell_charger") { Eln2InventoryPower.POWER_CELL_CHARGER_BLOCK.block.get() },
        single("jumper_pedestal") { Eln2Vehicles.JUMPER_PEDESTAL_BLOCK.block.get() },
        single("centrifugal_pump") { Eln2Kinetic.CENTRIFUGAL_PUMP_BLOCK.block.get() },
        single("stirling_engine") { Eln2Kinetic.STIRLING_ENGINE_BLOCK.block.get() },
        single("bucket_elevator") { Eln2Kinetic.BUCKET_ELEVATOR_BLOCK.block.get() },
        single("conveyor_belt") { Eln2Kinetic.CONVEYOR_BELT_BLOCK.block.get() },
        single("sorting_belt") { Eln2Kinetic.SORTING_BELT_BLOCK.block.get() },
        single("dc_to_dc_converter") { Eln2PowerDevices.PRIMITIVE_DC_TO_DC_CONVERTER_BLOCK.block.get() },
        single("cooling_fan") { Eln2PowerDevices.COOLING_FAN_BLOCK.block.get() },
        single("kinetic_cooling_fan") { Eln2PowerDevices.KINETIC_COOLING_FAN_BLOCK.block.get() },
        single("suction_collector") { Eln2PowerDevices.SUCTION_COLLECTOR_BLOCK.block.get() },
        single("industrial_battery") { Eln2Batteries.INDUSTRIAL_BATTERY_BLOCK.block.get() },
        single("primitive_battery_controller") { Eln2Batteries.PRIMITIVE_BATTERY_CONTROLLER_BLOCK.block.get() },
        single("battery_controller") { Eln2Batteries.BATTERY_CONTROLLER_BLOCK.block.get() },
        single("pressure_electrolyzer") { Eln2Hydrogen.PRESSURE_ELECTROLYZER_BLOCK.block.get() },
        single("hydrogen_fuel_cell") { Eln2Hydrogen.HYDROGEN_FUEL_CELL_BLOCK.block.get() },
        single("primitive_rf_exporter") { Eln2PowerDevices.PRIMITIVE_RF_EXPORTER_BLOCK.block.get() },
        single("rf_exporter") { Eln2PowerDevices.RF_EXPORTER_BLOCK.block.get() },
        single("insulated_module") { Eln2Processing.INSULATED_DISTILLATION_MODULE_BLOCK.block.get() },
        single("condenser_module") { Eln2Processing.CONDENSER_DISTILLATION_MODULE_BLOCK.block.get() },
        single("fractionating_base") { Eln2Processing.FRACTIONATING_BASE_BLOCK.block.get() },
        single("fractionating_tray") { Eln2Processing.FRACTIONATING_TRAY_BLOCK.block.get() },
        single("fractionating_condenser") { Eln2Processing.FRACTIONATING_CONDENSER_BLOCK.block.get() },
        single("kinetic_crusher") { Eln2Processing.CRUSHER_PRIMITIVE_KINETIC.blockAndItem.block.get() },
        single("drain") { Eln2ForgeFluids.DRAIN_BLOCK.block.get() },
        single("gas_compressor") { Eln2Processing.GAS_COMPRESSOR_PRIMITIVE_KINETIC.blockAndItem.block.get() },
        single("oil_press") { Eln2Processing.OIL_PRESS_PRIMITIVE_KINETIC.blockAndItem.block.get() },
        single("kinetic_filling_station") {
            Eln2Processing.FILLING_STATION_PRIMITIVE_KINETIC.blockAndItem.block.get()
        },
        single("kinetic_cobblestone_generator") {
            Eln2Processing.COBBLESTONE_GENERATOR_PRIMITIVE_KINETIC.blockAndItem.block.get()
        },
        single("furnace") { Eln2Processing.FURNACE_BLOCK.block.get() },
        single("burner_reactor") { Eln2Processing.BURNER_BLOCK.block.get() },
        single("crucible_furnace") { Eln2Processing.CRUCIBLE_FURNACE_BLOCK.block.get() },
        single("stirred_reactor") { Eln2Processing.STIRRED_REACTOR_BLOCK.block.get() },
        single("controlled_atmosphere_furnace") { Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_BLOCK.block.get() },
        single("lead_chamber") { Eln2Processing.LEAD_CHAMBER_BLOCK.block.get() },
        single("hydrogen_furnace") { Eln2Processing.HYDROGEN_REDUCTION_FURNACE_BLOCK.block.get() },
        single("iron_tank") { Eln2ForgeFluids.IRON_TANK.blockAndItem.block.get() },
        single("signal_valve") { Eln2FlowControl.SIGNAL_VALVE_BLOCK.block.get() },
        single("flow_meter") { Eln2FlowControl.FLOW_METER_BLOCK.block.get() },
        single("flow_controller") { Eln2FlowControl.FLOW_CONTROLLER_BLOCK.block.get() },
        single("sprinkler") { Eln2Processing.SPRINKLER_BLOCK.block.get() },
        big("advanced_coal_burner", 3.4) { Eln2HeatGenerators.ADVANCED_COAL_BURNER_BLOCK_ITEM.get() },
        big("harvester", 3.4) { Eln2Kinetic.HARVESTER_BLOCK_ITEM.get() },
        big("pumpjack", 4.6) { Eln2Petroleum.PUMPJACK_BLOCK_ITEM.get() },
        big("diesel_engine", 3.4) { Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get() },
        big("gas_turbine", 3.4) { Eln2Petroleum.GAS_TURBINE_BLOCK_ITEM.get() },
        big("flare_stack", 5.6) { Eln2Petroleum.FLARE_STACK_BLOCK_ITEM.get() },
        big("steam_cracker", 3.0) { Eln2Processing.STEAM_CRACKER_BLOCK_ITEM.get() },
        big("crystal_puller", 3.4) { Eln2Processing.CRYSTAL_PULLER_BLOCK_ITEM.get() },
        big("gas_wellhead", 3.0) { Eln2Petroleum.GAS_WELLHEAD_BLOCK_ITEM.get() },
        big("tesla_coil", 3.4) { Eln2PowerDevices.TESLA_COIL_BLOCK_ITEM.get() },
        big("high_power_converter", 3.0) { Eln2PowerDevices.HIGH_POWER_CONVERTER_BLOCK_ITEM.get() },
        big("grid_converter", 4.2) { Eln2PowerDevices.GRID_CONVERTER_BLOCK_ITEM.get() },
        big("grid_switch", 4.0) { Eln2PowerDevices.GRID_SWITCH_BLOCK_ITEM.get() },
        big("large_steel_tank", 4.6) { Eln2ForgeFluids.LARGE_TANK_BLOCK_ITEM.get() },
        big("steel_pressure_tank", 3.4) { Eln2ForgeFluids.STEEL_PRESSURE_TANK_BLOCK_ITEM.get() },
        big("large_steel_pressure_tank", 5.2) { Eln2ForgeFluids.LARGE_PRESSURE_TANK_BLOCK_ITEM.get() },
        big("transporter", 3.8) { Eln2PowerDevices.TRANSPORTER_BLOCK_ITEM.get() },
        big("coke_oven", 3.8) { Eln2Processing.COKE_OVEN_BLOCK_ITEM.get() },
        big("vulcanizing_autoclave", 3.4) { Eln2Processing.VULCANIZING_AUTOCLAVE_BLOCK_ITEM.get() },
        big("electrolysis", 3.4) { Eln2Processing.ELECTROLYSIS_BLOCK_ITEM.get() },
        big("primitive_birkeland_eyde_furnace", 3.8) { Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_BLOCK_ITEM.get() },
        big("birkeland_eyde_furnace", 4.6) { Eln2Chemistry.BIRKELAND_EYDE_BLOCK_ITEM.get() },
        big("air_separator", 3.8) { Eln2Chemistry.AIR_SEPARATOR_BLOCK_ITEM.get() },
        big("absorption_column", 3.8) { Eln2Chemistry.ABSORPTION_COLUMN_BLOCK_ITEM.get() },
        big("hydrogen_chloride_oven", 3.0) { Eln2Chemistry.HYDROGEN_CHLORIDE_OVEN_BLOCK_ITEM.get() },
        big("rotary_kiln", 4.2) { Eln2Chemistry.ROTARY_KILN_BLOCK_ITEM.get() },
        big("catalytic_reactor", 3.8) { Eln2Chemistry.CATALYTIC_REACTOR_BLOCK_ITEM.get() },
        big("acheson_furnace", 4.4) { Eln2Chemistry.ACHESON_FURNACE_BLOCK_ITEM.get() },
        big("coating_chamber", 3.4) { Eln2ThinFilms.COATING_CHAMBER_BLOCK_ITEM.get() },
        big("hot_press", 3.8) { Eln2Chemistry.HOT_PRESS_BLOCK_ITEM.get() },
        big("molten_salt_pot", 3.8) { Eln2Metallurgy.MOLTEN_SALT_POT_BLOCK_ITEM.get() },
        big("vacuum_arc_furnace", 4.2) { Eln2Metallurgy.VACUUM_ARC_FURNACE_BLOCK_ITEM.get() },
        big("arc_furnace", 4.2) { Eln2Processing.ARC_FURNACE_BLOCK_ITEM.get() },
        big("assembler", 3.8) { Eln2Processing.ASSEMBLER_BLOCK_ITEM.get() },
        big("heavy_assembly_station", 4.6) { Eln2Processing.HEAVY_ASSEMBLY_STATION_BLOCK_ITEM.get() },
        big("fertilizer_plant", 3.8) { Eln2Processing.FERTILIZER_PLANT_BLOCK_ITEM.get() },
        big("diamond_press", 3.8) { Eln2Processing.DIAMOND_PRESS_BLOCK_ITEM.get() },
        big("mining_rig", 4.2) { Eln2Processing.MINING_RIG_BLOCK_ITEM.get() },
        big("pressure_boiler", 5.0) { Eln2SteamTurbine.PRESSURE_BOILER_BLOCK_ITEM.get() },
        big("steam_turbine", 4.6) { Eln2SteamTurbine.STEAM_TURBINE_BLOCK_ITEM.get() },
        small("dc_motor") { Eln2Kinetic.BASIC_DC_MOTOR_PART },
        small("industrial_dc_motor") { Eln2Kinetic.INDUSTRIAL_DC_MOTOR_PART },
        small("alternator") { Eln2Kinetic.ALTERNATOR_PART },
        small("variable_speed_motor") { Eln2Kinetic.VARIABLE_SPEED_MOTOR_PART },
        small("friction_clutch") { Eln2Kinetic.FRICTION_CLUTCH_PART },
        small("shaft_brake") { Eln2Kinetic.SHAFT_BRAKE_PART },
        small("circuit_breaker") { Eln2BasicComponents.CIRCUIT_BREAKER_PART },
        small("heat_valve") { Eln2Wires.HEAT_VALVE_PART },
        small("iron_gearbox_2") { Eln2Kinetic.IRON_GEARBOX_2.partInfo },
        small("steel_gearbox_4") { Eln2Kinetic.STEEL_GEARBOX_4.partInfo },
        small("steel_hub_joint") { Eln2Kinetic.STEEL_HUB_JOINT.partInfo },
        small("iron_flywheel") { Eln2Kinetic.IRON_FLYWHEEL_PART },
        small("tachometer") { Eln2Signal.TACHOMETER_PART },
        small("pyrometer") { Eln2Signal.PYROMETER_PART },
        small("potential_probe") { Eln2Signal.POTENTIAL_PROBE_PART },
        small("analog_oscilloscope") { Eln2Signal.ANALOG_OSCILLOSCOPE_PART },
        small("signal_pid") { Eln2Signal.SIGNAL_PID_PART },
        small("signal_capacitor") { Eln2Signal.SIGNAL_CAPACITOR_PART },
        small("signal_relay") { Eln2Signal.SIGNAL_RELAY_PART },
        small("heat_engine") { Eln2Thermal.ELECTRICAL_HEAT_ENGINE_PART },
        small("radiator") { Eln2Wires.THERMAL_RADIATOR_PART },
        small("battery") { Eln2Batteries.BATTERY_PART_12V },
        small("fuse_panel") { Eln2BasicComponents.FUSE_PANEL_PART }
    )

    fun placeCellBlock(level: ServerLevel, position: BlockPos, state: BlockState) {
        level.setBlockAndUpdate(position, state)
        state.block.setPlacedBy(level, position, state, null, ItemStack.EMPTY)
    }

    private fun placeBigBlock(level: ServerLevel, position: BlockPos, item: Item) {
        val floor = position.below()
        val player = FakePlayerFactory.getMinecraft(level)

        player.moveTo(position.x + 0.5, position.y + 4.0, position.z + 0.5, 180.0f, 90.0f)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(item))

        val hit = BlockHitResult(Vec3.atCenterOf(floor).add(0.0, 0.5, 0.0), Direction.UP, floor, false)

        item.useOn(UseOnContext(player, InteractionHand.MAIN_HAND, hit))
    }

    private fun placePart(
        level: ServerLevel,
        position: BlockPos,
        item: PartRegistry.PartRegistryItem,
        facing: FacingDirection
    ): Part {
        if (level.getBlockEntity(position) == null) {
            level.setBlockAndUpdate(position, BlockRegistry.MULTIPART_BLOCK.get().defaultBlockState())
        }

        val multipart = level.getBlockEntity(position) as MultipartBlockEntity
        val player = FakePlayerFactory.getMinecraft(level)

        check(multipart.place(player, position, Direction.UP, item.part.get(), null, facing)) {
            "Could not place ${item.name} at $position on ${level.getBlockState(position.below())}"
        }

        return checkNotNull(multipart.getPart(Direction.UP)) {
            "Part ${item.name} is missing after placement"
        }
    }

    fun remove(level: ServerLevel, position: BlockPos) {
        val multipart = level.getBlockEntity(position) as? MultipartBlockEntity
        val part = multipart?.getPart(Direction.UP)

        if (part != null) {
            level.destroyPart(part, false)
        }
        else {
            level.destroyBlock(position, false)
        }
    }

    private fun facingOf(direction: Direction) = when (direction) {
        Direction.SOUTH -> FacingDirection.SOUTH
        Direction.WEST -> FacingDirection.WEST
        Direction.EAST -> FacingDirection.EAST
        else -> FacingDirection.NORTH
    }

    fun isConnectedToMachine(part: Part, probeCells: Set<Cell>) = part.cell().connections.any { it !in probeCells }

    fun occupiedPositions(level: ServerLevel, center: BlockPos): List<BlockPos> = BlockPos.betweenClosed(
        center.offset(-SURVEY_RADIUS, 0, -SURVEY_RADIUS),
        center.offset(SURVEY_RADIUS, 0, SURVEY_RADIUS)
    )
        .map { it.immutable() }
        .filter { !level.getBlockState(it).isAir }

    fun survey(level: ServerLevel, center: BlockPos): List<MachinePort> {
        val ports = ArrayList<MachinePort>()
        val probeCells = HashSet<Cell>()

        occupiedPositions(level, center).forEach { block ->
            Direction.Plane.HORIZONTAL.forEach { side ->
                val outside = block.relative(side)

                if (level.getBlockState(outside).isAir) {
                    probe(level, block, side, probeCells)?.let { (kind, part) ->
                        ports.add(MachinePort(kind, side, block.subtract(center), outside, part))
                    }
                }
            }
        }

        return ports
    }

    private fun probe(
        level: ServerLevel,
        block: BlockPos,
        side: Direction,
        probeCells: HashSet<Cell>
    ): Pair<String, Part?>? {
        val outside = block.relative(side)

        WIRES.forEach { (kind, item) ->
            val part = placePart(level, outside, item, facingOf(side))

            if (isConnectedToMachine(part, probeCells)) {
                probeCells.add(part.cell())

                return kind to part
            }

            level.destroyPart(part, false)
        }

        val handler = level.getBlockEntity(block)?.getCapability(ForgeCapabilities.FLUID_HANDLER, side)

        if (handler == null || !handler.isPresent) {
            return null
        }

        level.setBlockAndUpdate(outside, Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get().defaultBlockState())

        return "fluid" to null
    }
}
