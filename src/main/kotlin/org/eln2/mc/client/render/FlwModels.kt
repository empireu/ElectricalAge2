package org.eln2.mc.client.render

import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.client.resources.model.BakedModel
import net.minecraftforge.server.ServerLifecycleHooks
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.client.render.foundation.PolarModel
import org.eln2.mc.client.render.foundation.WireConnectionModel
import org.eln2.mc.client.render.foundation.WirePatchPolarModel
import org.eln2.mc.client.render.foundation.WirePatchType
import org.eln2.mc.common.content.WireConnectionModelPartial
import org.eln2.mc.Average3d
import org.eln2.mc.resource
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

object FlwModels {
    //#region Wires

    val ELECTRICAL_WIRE_HUB = partialBlock(
        "wire/electrical/standard/insulated/hub"
    )

    val ELECTRICAL_WIRE_CONNECTION = wireConnection(
        "wire/electrical/standard/insulated/connection_hub",
        "wire/electrical/standard/insulated/connection_full"
    )

    val SILICONE_ELECTRICAL_WIRE_HUB = partialBlock(
        "wire/electrical/standard/silicone/hub"
    )

    val SILICONE_ELECTRICAL_WIRE_CONNECTION = wireConnection(
        "wire/electrical/standard/silicone/connection_hub",
        "wire/electrical/standard/silicone/connection_full"
    )

    val SIGNAL_WIRE_HUB = partialBlock(
        "wire/electrical/signal/hub"
    )

    val SIGNAL_WIRE_CONNECTION = wireConnection(
        "wire/electrical/signal/connection_hub",
        "wire/electrical/signal/connection_full"
    )

    val UNINSULATED_THERMAL_WIRE_HUB = partialBlock(
        "wire/thermal/standard/uninsulated/copper/hub"
    )

    val UNINSULATED_THERMAL_WIRE_CONNECTION = wireConnection(
        "wire/thermal/standard/uninsulated/copper/connection_hub",
        "wire/thermal/standard/uninsulated/copper/connection_full"
    )

    val INSULATED_THERMAL_WIRE_HUB = partialBlock(
        "wire/thermal/standard/insulated/copper/hub"
    )

    val INSULATED_THERMAL_WIRE_CONNECTION = wireConnection(
        "wire/thermal/standard/insulated/copper/connection_hub",
        "wire/thermal/standard/insulated/copper/connection_full"
    )

    //#endregion

    //#region Shafts

    val STANDARD_IRON_HUB_JOINT_HUB = partialBlock("joint/standard_iron_hub_joint/hub")
    val STANDARD_IRON_HUB_JOINT_SHAFT = partialBlock("joint/standard_iron_hub_joint/shaft")
    val STANDARD_IRON_HUB_JOINT_SHAFT_BODY = partialBlock("joint/standard_iron_hub_joint/shaft_body")

    val STANDARD_IRON_STRAIGHT_JOINT_BODY = partialBlock("joint/standard_iron_straight_joint/body")
    val STANDARD_IRON_STRAIGHT_JOINT_SHAFT = partialBlock("joint/standard_iron_straight_joint/shaft")
    val STANDARD_IRON_STRAIGHT_JOINT_SHAFT_BODY = partialBlock("joint/standard_iron_straight_joint/shaft_body")

    val IRON_GEARBOX_2_BODY = partialBlock("gearbox/iron_gearbox_2/body")
    val IRON_GEARBOX_2_SHAFT_FAST = partialBlock("gearbox/iron_gearbox_2/shaft_fast")
    val IRON_GEARBOX_2_SHAFT_SLOW = partialBlock("gearbox/iron_gearbox_2/shaft_slow")

    val IRON_GEARBOX_4_BODY = partialBlock("gearbox/iron_gearbox_4/body")
    val IRON_GEARBOX_4_SHAFT_FAST = partialBlock("gearbox/iron_gearbox_4/shaft_fast")
    val IRON_GEARBOX_4_SHAFT_SLOW = partialBlock("gearbox/iron_gearbox_4/shaft_slow")

    val STEEL_HUB_JOINT_HUB = partialBlock("joint/standard_steel_hub_joint/hub")
    val STEEL_HUB_JOINT_SHAFT = partialBlock("joint/standard_steel_hub_joint/shaft")
    val STEEL_HUB_JOINT_SHAFT_BODY = partialBlock("joint/standard_steel_hub_joint/shaft_body")

    val STEEL_STRAIGHT_JOINT_BODY = partialBlock("joint/standard_steel_straight_joint/body")
    val STEEL_STRAIGHT_JOINT_SHAFT = partialBlock("joint/standard_steel_straight_joint/shaft")
    val STEEL_STRAIGHT_JOINT_SHAFT_BODY = partialBlock("joint/standard_steel_straight_joint/shaft_body")

    val STEEL_GEARBOX_2_BODY = partialBlock("gearbox/steel_gearbox_2/body")
    val STEEL_GEARBOX_2_SHAFT_FAST = partialBlock("gearbox/steel_gearbox_2/shaft_fast")
    val STEEL_GEARBOX_2_SHAFT_SLOW = partialBlock("gearbox/steel_gearbox_2/shaft_slow")

    val STEEL_GEARBOX_4_BODY = partialBlock("gearbox/steel_gearbox_4/body")
    val STEEL_GEARBOX_4_SHAFT_FAST = partialBlock("gearbox/steel_gearbox_4/shaft_fast")
    val STEEL_GEARBOX_4_SHAFT_SLOW = partialBlock("gearbox/steel_gearbox_4/shaft_slow")

    val WOODEN_HUB_JOINT_HUB = partialBlock("joint/wooden_hub_joint/hub")
    val WOODEN_HUB_JOINT_SHAFT = partialBlock("joint/wooden_hub_joint/shaft")
    val WOODEN_HUB_JOINT_SHAFT_BODY = partialBlock("joint/wooden_hub_joint/shaft_body")

    val WOODEN_STRAIGHT_JOINT_BODY = partialBlock("joint/wooden_straight_joint/body")
    val WOODEN_STRAIGHT_JOINT_SHAFT = partialBlock("joint/wooden_straight_joint/shaft")
    val WOODEN_STRAIGHT_JOINT_SHAFT_BODY = partialBlock("joint/wooden_straight_joint/shaft_body")

    val WOODEN_GEARBOX_2_BODY = partialBlock("gearbox/wooden_gearbox_2/body")
    val WOODEN_GEARBOX_2_SHAFT_FAST = partialBlock("gearbox/wooden_gearbox_2/shaft_fast")
    val WOODEN_GEARBOX_2_SHAFT_SLOW = partialBlock("gearbox/wooden_gearbox_2/shaft_slow")

    val WOODEN_GEARBOX_4_BODY = partialBlock("gearbox/wooden_gearbox_4/body")
    val WOODEN_GEARBOX_4_SHAFT_FAST = partialBlock("gearbox/wooden_gearbox_4/shaft_fast")
    val WOODEN_GEARBOX_4_SHAFT_SLOW = partialBlock("gearbox/wooden_gearbox_4/shaft_slow")

    val IRON_FLYWHEEL_BODY = partialBlock("flywheel/body")
    val IRON_FLYWHEEL_ROTOR = partialBlock("flywheel/rotor")
    val STEEL_FLYWHEEL_ROTOR = partialBlock("flywheel/steel_rotor")

    val SHAFT_BRAKE_BODY = partialBlock("brake/body")
    val SHAFT_BRAKE_DISC = partialBlock("brake/disc")
    val SHAFT_BRAKE_FRONT_PAD = partialBlock("brake/front_pad")
    val SHAFT_BRAKE_BACK_PAD = partialBlock("brake/back_pad")

    val FRICTION_CLUTCH_BODY = partialBlock("clutch/body")
    val FRICTION_CLUTCH_FRONT_SHAFT = partialBlock("clutch/front_shaft")
    val FRICTION_CLUTCH_BACK_SHAFT = partialBlock("clutch/back_shaft")
    val FRICTION_CLUTCH_PRESSURE_PLATE = partialBlock("clutch/pressure_plate")

    val HAND_CRANK_BODY = partialBlock("hand_crank/body")
    val HAND_CRANK_CRANK = partialBlock("hand_crank/crank")

    val WATER_WHEEL = partialBlock("water_wheel/wheel")

    val HARVESTER_BASE = partialBlock("harvester/base")
    val HARVESTER_SHAFT = partialBlock("harvester/shaft")
    val HARVESTER_HEAD = partialBlock("harvester/head")
    val HARVESTER_TRUSS = partialBlock("harvester/truss")
    val HARVESTER_REEL = partialBlock("harvester/reel")

    val BUCKET_ELEVATOR_BASE = partialBlock("bucket_elevator/base")
    val BUCKET_ELEVATOR_SHAFT = partialBlock("bucket_elevator/shaft")
    val BUCKET_ELEVATOR_HEAD = partialBlock("bucket_elevator/head")
    val BUCKET_ELEVATOR_CHAIN = partialBlock("bucket_elevator/chain")
    val BUCKET_ELEVATOR_BUCKET = partialBlock("bucket_elevator/bucket")

    val BUGGY_BODY = partialBlock("buggy/body")
    val BUGGY_WHEEL = partialBlock("buggy/wheel")
    val BUGGY_KNUCKLE_LEFT = partialBlock("buggy/knuckle_left")
    val BUGGY_KNUCKLE_RIGHT = partialBlock("buggy/knuckle_right")
    val BUGGY_TIE_ROD = partialBlock("buggy/tie_rod")

    val MOTORBIKE_BODY = partialBlock("motorbike/body")
    val MOTORBIKE_FORK = partialBlock("motorbike/fork")
    val MOTORBIKE_SLIDERS = partialBlock("motorbike/sliders")
    val MOTORBIKE_SWINGARM = partialBlock("motorbike/swingarm")
    val MOTORBIKE_FRONT_WHEEL = partialBlock("motorbike/front_wheel")
    val MOTORBIKE_REAR_WHEEL = partialBlock("motorbike/rear_wheel")
    val MOTORBIKE_KICKSTAND = partialBlock("motorbike/kickstand")

    val HELICOPTER_CABIN = partialBlock("helicopter/cabin")
    val HELICOPTER_GLASS = partialBlock("helicopter/glass")
    val HELICOPTER_BROKEN_GLASS = partialBlock("helicopter/broken_glass")
    val HELICOPTER_TAIL = partialBlock("helicopter/tail")
    val HELICOPTER_MAIN_ROTOR = partialBlock("helicopter/main_rotor")
    val HELICOPTER_TAIL_ROTOR = partialBlock("helicopter/tail_rotor")

    val ARMORED_CAR_HULL = partialBlock("armored_car/hull")
    val ARMORED_CAR_GLASS = partialBlock("armored_car/glass")
    val ARMORED_CAR_BROKEN_GLASS = partialBlock("armored_car/broken_glass")
    val ARMORED_CAR_WHEEL = partialBlock("armored_car/wheel")
    val ARMORED_CAR_KNUCKLE_LEFT = partialBlock("armored_car/knuckle_left")
    val ARMORED_CAR_KNUCKLE_RIGHT = partialBlock("armored_car/knuckle_right")
    val ARMORED_CAR_TIE_ROD = partialBlock("armored_car/tie_rod")

    val JUMPER_CLAMP_POSITIVE = partialBlock("jumper_pedestal/clamp_positive")
    val JUMPER_CLAMP_NEGATIVE = partialBlock("jumper_pedestal/clamp_negative")

    val ALTERNATOR_BODY = partialBlock("alternator/body")
    val ALTERNATOR_ROTOR = partialBlock("alternator/rotor")

    val CONVEYOR_BELT_SHAFT = partialBlock("conveyor_belt/shaft")
    val CONVEYOR_BELT_RIBS_MIDDLE = partialBlock("conveyor_belt/ribs_middle")
    val CONVEYOR_BELT_RIBS_FRONT = partialBlock("conveyor_belt/ribs_front")
    val CONVEYOR_BELT_RIBS_BACK = partialBlock("conveyor_belt/ribs_back")
    val CONVEYOR_BELT_RIBS_SINGLE = partialBlock("conveyor_belt/ribs_single")
    val CONVEYOR_BELT_RIBS_END = partialBlock("conveyor_belt/ribs_end")

    val VARIABLE_SPEED_MOTOR_BODY = partialBlock("variable_speed_motor/body")
    val VARIABLE_SPEED_MOTOR_ROTOR = partialBlock("variable_speed_motor/rotor")

    //#endregion

    //#region Batteries

    val LEAD_ACID_BATTERY = partialBlock("battery/lead_acid")
    val SPEC_LEAD_ACID_BATTERY = partialBlock("battery/spec_lead_acid_battery")

    //#endregion

    val VOLTAGE_SOURCE = partialBlock("voltage_source")
    val GROUND = partialBlock("ground_pin")
    val GROUND_MICRO_GRID = partialBlock("ground_pin_micro_grid")

    val RADIATOR = partialBlock("radiator")
    val THERMAL_RADIATOR_BLOCK = partialBlock("thermal_radiator_block/body")

    val SOLAR_PANEL_ONE_BLOCK = partialBlock("solar_panel_one_block")
    val COATED_PHOTOVOLTAIC_PANEL = partialBlock("coated_photovoltaic_panel")
    val PASSIVATED_PHOTOVOLTAIC_PANEL = partialBlock("passivated_photovoltaic_panel")

    val STANDARD_CONNECTION = patchPartial("standard_connection")

    val SPEC_PART_FRAME = partialBlock("spec_part_frame")

    //#region Grid Anchors and Interfaces

    val POWER_GRID_INTERFACE = partialBlock("grid/power_grid_interface")

    val MICRO_GRID_INTERFACE = partialBlock("grid/micro_grid_interface")
    val MICRO_GRID_ANCHOR = partialBlock("grid/micro_grid_anchor")
    val GRID_PASS_POLE = partialBlock("grid_pass_pole")
    val DOUBLE_GRID_POLE = partialBlock("double_grid_pole")
    val LATTICE_TOWER = partialBlock("lattice_tower")

    val SIGNAL_GRID_INTERFACE = partialBlock("grid/signal_grid_interface")
    val SIGNAL_GRID_ANCHOR = partialBlock("grid/signal_grid_anchor")

    //#endregion

    //#region Lights

    val SMALL_WALL_LAMP_EMITTER = partialBlock("small_wall_lamp/emitter")
    val SMALL_WALL_LAMP_CAGE = partialBlock("small_wall_lamp/cage")
    val SMALL_WALL_LAMP_CAGE_MICRO_GRID = partialBlock("small_wall_lamp/cage_micro_grid")

    val SMALL_GARDEN_LIGHT = partialBlock("small_garden_light/full")
    val TALL_GARDEN_LIGHT_EMITTER = partialBlock("tall_garden_light/emitter")
    val TALL_GARDEN_LIGHT_CAGE = partialBlock("tall_garden_light/cage")

    val LAMP_POLE_BODY = partialBlock("lamp_pole/body")
    val LAMP_POLE_EMITTER = partialBlock("lamp_pole/emitter")

    //#endregion

    //#region Small Thermal Electric Generator

    val SMALL_THERMAL_ELECTRIC_GENERATOR_BODY = partialBlock("small_thermal_electric_generator/body")
    val SMALL_THERMAL_ELECTRIC_GENERATOR_COLD_SIDE = partialBlock("small_thermal_electric_generator/cold_side")
    val SMALL_THERMAL_ELECTRIC_GENERATOR_HOT_SIDE = partialBlock("small_thermal_electric_generator/hot_side")
    val SMALL_THERMAL_ELECTRIC_GENERATOR_FLYWHEELS = partialBlock("small_thermal_electric_generator/flywheels")

    //#endregion

    val SMALL_DC_TO_DC_CONVERTER = partialBlock("small_dc_to_dc_converter/full")

    val FLAT_OSCILLOSCOPE_PART = partialBlock("oscilloscopes/flat_oscilloscope_part")
    val ANALOG_OSCILLOSCOPE_BODY = partialBlock("analog_oscilloscope/body")

    val BASIC_SINGLE_CHANNEL_OSCILLOSCOPE_PART = partialBlock("oscilloscopes/flat_oscilloscope_part_single_channel")

    //#region Probes

    val POTENTIAL_PROBE_BODY = partialBlock("probes/potential/body")
    val POTENTIAL_PROBE_KNOB_INPUT_RANGE_MIN = partialBlock("probes/potential/knob_input_range_min")
    val POTENTIAL_PROBE_KNOB_INPUT_RANGE_MAX = partialBlock("probes/potential/knob_input_range_max")
    val POTENTIAL_PROBE_KNOB_OUTPUT_RANGE_MIN = partialBlock("probes/potential/knob_output_range_min")
    val POTENTIAL_PROBE_KNOB_OUTPUT_RANGE_MAX = partialBlock("probes/potential/knob_output_range_max")

    val CURRENT_PROBE_BODY = partialBlock("probes/current/body")

    //#endregion

    //#region Signal Ops

    val OPAMP_BODY = partialBlock("signal_opamp/body")
    val OPAMP_GAIN_KNOB = partialBlock("signal_opamp/gain_knob")

    val SIGNAL_REFERENCE_BODY = partialBlock("signal_reference/body")
    val SIGNAL_REFERENCE_VALUE_KNOB = partialBlock("signal_reference/value_knob")

    val SIGNAL_CAPACITOR_BODY = partialBlock("signal_capacitor/body")
    val SIGNAL_CAPACITOR_DIAL = partialBlock("signal_capacitor/dial")

    val SIGNAL_RELAY_BODY = partialBlock("signal_relay/body")
    val SIGNAL_RELAY_ARM = partialBlock("signal_relay/arm")
    val SIGNAL_RELAY_KNOB = partialBlock("signal_relay/knob")

    val PYROMETER_BODY = partialBlock("instrument/pyrometer/body")
    val PYROMETER_NEEDLE = partialBlock("instrument/pyrometer/needle")
    val PYROMETER_KNOB_LOW = partialBlock("instrument/pyrometer/knob_low")
    val PYROMETER_KNOB_HIGH = partialBlock("instrument/pyrometer/knob_high")

    val TACHOMETER_BODY = partialBlock("instrument/tachometer/body")
    val TACHOMETER_SHAFT = partialBlock("instrument/tachometer/shaft")
    val TACHOMETER_NEEDLE = partialBlock("instrument/tachometer/needle")
    val TACHOMETER_KNOB_LOW = partialBlock("instrument/tachometer/knob_low")
    val TACHOMETER_KNOB_HIGH = partialBlock("instrument/tachometer/knob_high")

    val REDSTONE_RECEIVER_BODY = partialBlock("instrument/redstone_receiver/body")
    val REDSTONE_RECEIVER_NEEDLE = partialBlock("instrument/redstone_receiver/needle")

    val REDSTONE_EMITTER_BODY = partialBlock("instrument/redstone_emitter/body")
    val REDSTONE_EMITTER_NEEDLE = partialBlock("instrument/redstone_emitter/needle")

    val NIXIE_DISPLAY_BODY = partialBlock("instrument/nixie_display/body")
    val NIXIE_DISPLAY_KNOB_LOW = partialBlock("instrument/nixie_display/knob_low")
    val NIXIE_DISPLAY_KNOB_HIGH = partialBlock("instrument/nixie_display/knob_high")
    val NIXIE_DISPLAY_DIGITS = List(10) { partialBlock("instrument/nixie_display/digit_$it") }
    val NIXIE_DISPLAY_MINUS = partialBlock("instrument/nixie_display/minus")
    val NIXIE_DISPLAY_POINT = partialBlock("instrument/nixie_display/point")

    val SIREN_BODY = partialBlock("instrument/siren/body")
    val SIREN_REFLECTOR = partialBlock("instrument/siren/reflector")
    val SIREN_LAMP = partialBlock("instrument/siren/lamp")
    val SIREN_BEAM = partialBlock("instrument/siren/beam")

    val LEVEL_SENSOR_BODY = partialBlock("instrument/level_sensor/body")
    val LEVEL_SENSOR_NEEDLE = partialBlock("instrument/level_sensor/needle")
    val LEVEL_SENSOR_KNOB_LOW = partialBlock("instrument/level_sensor/knob_low")
    val LEVEL_SENSOR_KNOB_HIGH = partialBlock("instrument/level_sensor/knob_high")

    val RADIO_TRANSMITTER_BODY = partialBlock("instrument/radio_transmitter/body")
    val RADIO_TRANSMITTER_NEEDLE = partialBlock("instrument/radio_transmitter/needle")
    val RADIO_TRANSMITTER_KNOB = partialBlock("instrument/radio_transmitter/knob")

    val RADIO_RECEIVER_BODY = partialBlock("instrument/radio_receiver/body")
    val RADIO_RECEIVER_NEEDLE = partialBlock("instrument/radio_receiver/needle")
    val RADIO_RECEIVER_KNOB = partialBlock("instrument/radio_receiver/knob")

    val SIGNAL_CLAMPER_BODY = partialBlock("signal_clamper/body")
    val SIGNAL_CLAMPER_MIN_KNOB = partialBlock("signal_clamper/min_knob")
    val SIGNAL_CLAMPER_MAX_KNOB = partialBlock("signal_clamper/max_knob")

    val SIGNAL_PID_BODY = partialBlock("signal_pid/body")
    val SIGNAL_PID_KP_KNOB = partialBlock("signal_pid/kp_knob")
    val SIGNAL_PID_KI_KNOB = partialBlock("signal_pid/ki_knob")
    val SIGNAL_PID_KD_KNOB = partialBlock("signal_pid/kd_knob")

    //#endregion

    val WORK_BOX_COMPOSITE_SHAFT = partialBlock("work_box_machine_composite/kinetic_shaft")
    val WORK_BOX_COMPOSITE_CABLE = partialBlock("work_box_machine_composite/electrical_cable")

    //#region Crusher

    val CRUSHER_BODY = partialBlock("crusher/body")
    val CRUSHER_GRINDER_0 = partialBlock("crusher/grinder0")
    val CRUSHER_GRINDER_1 = partialBlock("crusher/grinder1")

    //#endregion

    //#region Cobblestone Generator

    val COBBLESTONE_GENERATOR_BODY = partialBlock("cobblestone_generator/body")
    val COBBLESTONE_GENERATOR_DRILL = partialBlock("cobblestone_generator/drill")

    //#endregion

    //#region Extruder

    val EXTRUDER_BODY = partialBlock("extruder/body")
    val EXTRUDER_DIE = partialBlock("extruder/die")
    val EXTRUDER_SHAFT_A0 = partialBlock("extruder/shaft_a0")
    val EXTRUDER_SHAFT_A1 = partialBlock("extruder/shaft_a1")
    val EXTRUDER_SHAFT_B0 = partialBlock("extruder/shaft_b0")
    val EXTRUDER_SHAFT_B1 = partialBlock("extruder/shaft_b1")

    //#endregion

    //#region Lathe

    val LATHE_BODY = partialBlock("lathe/body")
    val LATHE_CHUCK = partialBlock("lathe/chuck")
    val LATHE_WORKPIECE = partialBlock("lathe/workpiece")
    val LATHE_CARRIAGE = partialBlock("lathe/carriage")
    val LATHE_TOOL = partialBlock("lathe/tool")

    //#endregion

    //#region Rolling Machine

    val ROLLING_MACHINE_BODY = partialBlock("rolling_machine/body")

    //#endregion

    //#region Motors and Generators

    val BASIC_DC_MOTOR_BODY = partialBlock("basic_dc_motor/body")
    val BASIC_DC_MOTOR_ROTOR = partialBlock("basic_dc_motor/rotor")
    val INDUSTRIAL_DC_MOTOR_BODY = partialBlock("industrial_dc_motor/body")
    val INDUSTRIAL_DC_MOTOR_ROTOR = partialBlock("industrial_dc_motor/rotor")

    //#endregion

    val DIODE = partialBlock("diode/diode")
    val SWITCH_BASE = partialBlock("switch/base")
    val SWITCH_LEVER = partialBlock("switch/lever")

    val FUSE_BASE = partialBlock("fuse/base")
    val FUSE_FUSE = partialBlock("fuse/fuse")

    val CIRCUIT_BREAKER_BODY = partialBlock("circuit_breaker/body")
    val CIRCUIT_BREAKER_LEVER = partialBlock("circuit_breaker/lever")
    val CIRCUIT_BREAKER_FLAG = partialBlock("circuit_breaker/flag")

    val HEAT_VALVE_BODY = partialBlock("heat_valve/body")
    val HEAT_VALVE_BRIDGE = partialBlock("heat_valve/bridge")

    val RELAY_BODY = partialBlock("relay/body")
    val RELAY_CONTACT = partialBlock("relay/contact")

    //#region Wind Turbines

    val BASIC_WIND_TURBINE_BASE = partialBlock("wind_turbine/basic/base")
    val BASIC_WIND_TURBINE_ROTOR = partialBlock("wind_turbine/basic/rotor")

    //#endregion

    val RUBBER_TAP = partialBlock("rubber_tap/rubber_tap")
    val RUBBER_TAP_LATEX = partialBlock("rubber_tap/latex")

    //#region Primitive Coal Burner

    val PRIMITIVE_COAL_BURNER_BODY = partialBlock("primitive_coal_burner/body")
    val PRIMITIVE_COAL_BURNER_HULL = partialBlock("primitive_coal_burner/hull_tintable")
    val PRIMITIVE_COAL_BURNER_CONDUIT = polarBlock("primitive_coal_burner/conduit")
    val PRIMITIVE_COAL_BURNER_DOOR = partialBlock("primitive_coal_burner/airflow_door")

    val ADVANCED_COAL_BURNER = partialBlock("advanced_coal_burner/advanced_coal_burner")

    //#endregion

    //#region Vulcanizing Autoclave

    val VULCANIZING_AUTOCLAVE_BODY = partialBlock("vulcanizing_autoclave/body")
    val VULCANIZING_AUTOCLAVE_DOOR = partialBlock("vulcanizing_autoclave/door")
    val VULCANIZING_AUTOCLAVE_INCANDESCENT = partialBlock("vulcanizing_autoclave/incandescent")

    val VULCANIZING_AUTOCLAVE_LATEX_SULFUR = partialBlock("vulcanizing_autoclave/latex_sulfur")
    val VULCANIZING_AUTOCLAVE_RUBBER = partialBlock("vulcanizing_autoclave/rubber")
    val VULCANIZING_AUTOCLAVE_BURNT = partialBlock("vulcanizing_autoclave/burnt")

    //#endregion

    val COKING_OVEN = partialBlock("coking_oven/coking_oven")

    //#region Fluid Pipe

    val FLUID_PIPE_EXPORT_GATE_MODULE = partialBlock("fluid_pipe/export_gate_module")
    val FLUID_PIPE_IMPORT_GATE_MODULE = partialBlock("fluid_pipe/import_gate_module")

    //#endregion

    //#region Distillation

    val CONDENSER_DISTILLATION_MODULE = partialBlock("distillation/condenser_distillation_module")
    val INSULATED_DISTILLATION_MODULE = partialBlock("distillation/insulated_distillation_module")

    //#endregion

    //#region Tanks

    val IRON_TANK = partialBlock("tanks/iron_tank")
    val LARGE_TANK_BODY = partialBlock("large_steel_tank/body")
    val LARGE_TANK_POINTER = partialBlock("large_steel_tank/pointer")

    val BRONZE_PRESSURE_TANK_BODY = partialBlock("bronze_pressure_tank/body")
    val BRONZE_PRESSURE_TANK_NEEDLE = partialBlock("bronze_pressure_tank/needle")
    val STEEL_PRESSURE_TANK_BODY = partialBlock("steel_pressure_tank/body")
    val STEEL_PRESSURE_TANK_NEEDLE = partialBlock("steel_pressure_tank/needle")
    val ALUMINIUM_PRESSURE_TANK_BODY = partialBlock("aluminium_pressure_tank/body")
    val ALUMINIUM_PRESSURE_TANK_NEEDLE = partialBlock("aluminium_pressure_tank/needle")

    val LARGE_PRESSURE_TANK_HALF = partialBlock("large_steel_pressure_tank/half")
    val LARGE_PRESSURE_TANK_DIAL = partialBlock("large_steel_pressure_tank/dial")
    val LARGE_PRESSURE_TANK_NEEDLE = partialBlock("large_steel_pressure_tank/needle")
    val LARGE_LINED_PRESSURE_TANK_HALF = partialBlock("large_lined_pressure_tank/half")
    val LARGE_LINED_PRESSURE_TANK_DIAL = partialBlock("large_lined_pressure_tank/dial")
    val LARGE_LINED_PRESSURE_TANK_NEEDLE = partialBlock("large_lined_pressure_tank/needle")

    val PRESSURE_ELECTROLYZER_BODY = partialBlock("pressure_electrolyzer/body")
    val HYDROGEN_FUEL_CELL_BODY = partialBlock("hydrogen_fuel_cell/body")
    val HYDROGEN_FUEL_CELL_FAN = partialBlock("hydrogen_fuel_cell/fan")
    val METHANOL_FUEL_CELL_BODY = partialBlock("methanol_fuel_cell/body")
    val METHANOL_FUEL_CELL_FAN = partialBlock("methanol_fuel_cell/fan")

    val GAS_COMPRESSOR_BODY = partialBlock("gas_compressor/body")
    val GAS_COMPRESSOR_WHEEL = partialBlock("gas_compressor/wheel")

    val OIL_PRESS_BODY = partialBlock("oil_press/body")
    val OIL_PRESS_SCREW = partialBlock("oil_press/screw")
    val OIL_PRESS_WHEEL = partialBlock("oil_press/wheel")

    val FILLING_STATION_BODY = partialBlock("filling_station/body")
    val FILLING_STATION_ARM = partialBlock("filling_station/arm")
    val FILLING_STATION_NOZZLE = partialBlock("filling_station/nozzle")

    private val BARREL_BAND = partialBlock("fluid_container/barrel_band")
    private val CYLINDER_BAND = partialBlock("fluid_container/cylinder_band")

    val SHOWN_FLUID_CONTAINERS = mapOf(
        "steel_barrel" to Pair(partialBlock("fluid_container/steel_barrel"), BARREL_BAND),
        "steel_gas_cylinder" to Pair(partialBlock("fluid_container/steel_gas_cylinder"), CYLINDER_BAND),
        "aluminium_gas_cylinder" to Pair(partialBlock("fluid_container/aluminium_gas_cylinder"), CYLINDER_BAND)
    )

    //#endregion

    //#region Vacuum Sealing

    val VACUUM_SEALING = partialBlock("vacuum_sealing/vacuum_sealing")

    //#endregion

    val STEAM_TURBINE_BODY = partialBlock("steam_turbine/body")
    val STEAM_TURBINE_ROTOR = partialBlock("steam_turbine/rotor")

    val PRESSURE_BOILER_BODY = partialBlock("pressure_boiler/body")
    val PRESSURE_BOILER_TUBES = partialBlock("pressure_boiler/tubes")

    //#region Pumpjack

    val PUMPJACK_BASE = partialBlock("pumpjack/base")
    val PUMPJACK_INPUT_SHAFT = partialBlock("pumpjack/input_shaft")
    val PUMPJACK_CRANK = partialBlock("pumpjack/crank")
    val PUMPJACK_PITMAN = partialBlock("pumpjack/pitman")
    val PUMPJACK_BEAM = partialBlock("pumpjack/beam")
    val PUMPJACK_ROD = partialBlock("pumpjack/rod")
    val PUMPJACK_CABLE = partialBlock("pumpjack/cable")

    val DIESEL_ENGINE_FRAME = partialBlock("diesel_engine/frame")
    val DIESEL_ENGINE_ENGINE = partialBlock("diesel_engine/engine")
    val DIESEL_ENGINE_FLYWHEEL = partialBlock("diesel_engine/flywheel")
    val DIESEL_ENGINE_FLAP = partialBlock("diesel_engine/flap")

    val GAS_TURBINE_BODY = partialBlock("gas_turbine/body")
    val GAS_TURBINE_ROTOR = partialBlock("gas_turbine/rotor")
    val GAS_TURBINE_SHAFT = partialBlock("gas_turbine/shaft")
    val GAS_TURBINE_FLAME = partialBlock("gas_turbine/flame")
    val GAS_TURBINE_EXHAUST_GLOW = partialBlock("gas_turbine/exhaust_glow")

    //#endregion

    val MINING_RIG_TOWER = partialBlock("mining_rig/tower")
    val MINING_RIG_HEAD = partialBlock("mining_rig/head")
    val MINING_RIG_STRING = partialBlock("mining_rig/string")
    val MINING_RIG_CABLE = partialBlock("mining_rig/cable")

    val CENTRIFUGAL_PUMP_BODY = partialBlock("centrifugal_pump/body")
    val CENTRIFUGAL_PUMP_ROTOR = partialBlock("centrifugal_pump/rotor")
    val CENTRIFUGAL_PUMP_HOSE = partialBlock("centrifugal_pump/hose")
    val CENTRIFUGAL_PUMP_STRAINER = partialBlock("centrifugal_pump/strainer")

    val ELECTROLYSIS = partialBlock("electrolysis_main/electrolysis_main")

    val PRIMITIVE_DC_TO_DC_CONVERTER = partialBlock("primitive_dc_to_dc_converter/primitive_dc_to_dc_converter")

    val HIGH_POWER_CONVERTER_BODY = partialBlock("high_power_converter/body")
    val HIGH_POWER_CONVERTER_GLOW = partialBlock("high_power_converter/glow")
    val HIGH_POWER_CONVERTER_GLASS = partialBlock("high_power_converter/glass")

    val GRID_CONVERTER_BODY = partialBlock("grid_converter/body")
    val GRID_CONVERTER_GLOW = partialBlock("grid_converter/glow")
    val GRID_CONVERTER_GLASS = partialBlock("grid_converter/glass")
    val GRID_CONVERTER_STEP_UP_LAMP = partialBlock("grid_converter/step_up_lamp")
    val GRID_CONVERTER_STEP_DOWN_LAMP = partialBlock("grid_converter/step_down_lamp")

    val GRID_SWITCH_BODY = partialBlock("grid_switch/body")
    val GRID_SWITCH_BLADE = partialBlock("grid_switch/blade")
    val GRID_SWITCH_CLOSED_LAMP = partialBlock("grid_switch/closed_lamp")
    val GRID_SWITCH_OPEN_LAMP = partialBlock("grid_switch/open_lamp")

    val TESLA_COIL = partialBlock("tesla_coil/tesla_coil")
    val ELECTRIC_ARC_SEGMENT = partialBlock("electric_arc/segment")

    val TRANSPORTER_CONSOLE = partialBlock("transporter/console")
    val TRANSPORTER_CONSOLE_LIGHT = partialBlock("transporter/console_light")
    val TRANSPORTER_PAD = partialBlock("transporter/pad")
    val TRANSPORTER_PAD_LIGHT = partialBlock("transporter/pad_light")

    val ARC_FURNACE_TRANSFORMER = partialBlock("arc_furnace/transformer")
    val ARC_FURNACE_VESSEL = partialBlock("arc_furnace/vessel")
    val ARC_FURNACE_ELECTRODES = partialBlock("arc_furnace/electrodes")
    val ARC_FURNACE_GLOW = partialBlock("arc_furnace/glow")

    val HEAVY_ASSEMBLY_STATION_CABINET = partialBlock("heavy_assembly_station/cabinet")
    val HEAVY_ASSEMBLY_STATION_TABLE = partialBlock("heavy_assembly_station/table")
    val HEAVY_ASSEMBLY_STATION_WORK = partialBlock("heavy_assembly_station/work")
    val HEAVY_ASSEMBLY_STATION_GANTRY = partialBlock("heavy_assembly_station/gantry")
    val HEAVY_ASSEMBLY_STATION_CARRIAGE = partialBlock("heavy_assembly_station/carriage")
    val HEAVY_ASSEMBLY_STATION_FLASH = partialBlock("heavy_assembly_station/flash")

    val STEAM_CRACKER_BODY = partialBlock("steam_cracker/body")
    val STEAM_CRACKER_COIL = partialBlock("steam_cracker/coil")

    val CONTROLLED_ATMOSPHERE_FURNACE_BODY = partialBlock("controlled_atmosphere_furnace/body")
    val CONTROLLED_ATMOSPHERE_FURNACE_TUBE = partialBlock("controlled_atmosphere_furnace/tube")
    val CONTROLLED_ATMOSPHERE_FURNACE_CHARGE = partialBlock("controlled_atmosphere_furnace/charge")
    val CONTROLLED_ATMOSPHERE_FURNACE_FLOAT = partialBlock("controlled_atmosphere_furnace/float")

    val CRYSTAL_PULLER_BODY = partialBlock("crystal_puller/body")
    val CRYSTAL_PULLER_MELT = partialBlock("crystal_puller/melt")
    val CRYSTAL_PULLER_CRYSTAL = partialBlock("crystal_puller/crystal")
    val CRYSTAL_PULLER_SHOULDER = partialBlock("crystal_puller/shoulder")
    val CRYSTAL_PULLER_ROD = partialBlock("crystal_puller/rod")

    val PRIMITIVE_BIRKELAND_EYDE_BASE = partialBlock("birkeland_eyde_furnace/primitive_base")
    val PRIMITIVE_BIRKELAND_EYDE_CHAMBER = partialBlock("birkeland_eyde_furnace/primitive_chamber")
    val PRIMITIVE_BIRKELAND_EYDE_GLASS = partialBlock("birkeland_eyde_furnace/primitive_glass")
    val PRIMITIVE_BIRKELAND_EYDE_TUBES = partialBlock("birkeland_eyde_furnace/primitive_tubes")

    val BIRKELAND_EYDE_BASE = partialBlock("birkeland_eyde_furnace/base")
    val BIRKELAND_EYDE_CHAMBER = partialBlock("birkeland_eyde_furnace/chamber")
    val BIRKELAND_EYDE_GLASS = partialBlock("birkeland_eyde_furnace/glass")
    val BIRKELAND_EYDE_TUBES = partialBlock("birkeland_eyde_furnace/tubes")
    val BIRKELAND_EYDE_DISC = partialBlock("birkeland_eyde_furnace/disc")

    val AIR_SEPARATOR_COMPRESSOR = partialBlock("air_separator/compressor")
    val AIR_SEPARATOR_COLUMN = partialBlock("air_separator/column")
    val AIR_SEPARATOR_WHEEL = partialBlock("air_separator/wheel")

    val ABSORPTION_COLUMN = partialBlock("absorption_column/column")
    val ABSORPTION_COLUMN_DROP = partialBlock("absorption_column/drop")
    val ABSORPTION_COLUMN_GLASS = partialBlock("absorption_column/glass")

    val HYDROGEN_CHLORIDE_OVEN_BODY = partialBlock("hydrogen_chloride_oven/body")
    val HYDROGEN_CHLORIDE_OVEN_WINDOW = partialBlock("hydrogen_chloride_oven/window")
    val HYDROGEN_CHLORIDE_OVEN_FLAME_OUTER = partialBlock("hydrogen_chloride_oven/flame_outer")
    val HYDROGEN_CHLORIDE_OVEN_FLAME_INNER = partialBlock("hydrogen_chloride_oven/flame_inner")

    val CATALYTIC_REACTOR_BODY = partialBlock("catalytic_reactor/body")
    val CATALYTIC_REACTOR_BEDS = partialBlock("catalytic_reactor/beds")
    val CATALYTIC_REACTOR_GLASS = partialBlock("catalytic_reactor/glass")
    val CATALYTIC_REACTOR_TUBES = partialBlock("catalytic_reactor/tube_glow")

    val ACHESON_FURNACE_BODY = partialBlock("acheson_furnace/body")
    val ACHESON_FURNACE_CHARGE = partialBlock("acheson_furnace/charge")
    val ACHESON_FURNACE_CHARGE_GLOW = partialBlock("acheson_furnace/charge_glow")
    val ACHESON_FURNACE_CORE_GLOW = partialBlock("acheson_furnace/core_glow")
    val ACHESON_FURNACE_GLASS = partialBlock("acheson_furnace/tube_glass")
    val ACHESON_FURNACE_TUBE_GLOW = partialBlock("acheson_furnace/tube_glow")
    val MACHINE_FLAME = partialBlock("acheson_furnace/flame")

    val MOLTEN_SALT_POT_BODY = partialBlock("molten_salt_pot/body")
    val MOLTEN_SALT_POT_ANODES = partialBlock("molten_salt_pot/anodes")
    val MOLTEN_SALT_POT_SOLID_CRUST = partialBlock("molten_salt_pot/solid_crust")
    val MOLTEN_SALT_POT_OPEN_CRUST = partialBlock("molten_salt_pot/open_crust")
    val MOLTEN_SALT_POT_BATH = partialBlock("molten_salt_pot/bath")

    val VACUUM_ARC_FURNACE_BODY = partialBlock("vacuum_arc_furnace/body")
    val VACUUM_ARC_FURNACE_RAM = partialBlock("vacuum_arc_furnace/ram")
    val VACUUM_ARC_FURNACE_ELECTRODE = partialBlock("vacuum_arc_furnace/electrode")
    val VACUUM_ARC_FURNACE_POOL_GLOW = partialBlock("vacuum_arc_furnace/pool_glow")
    val VACUUM_ARC_FURNACE_ARC = partialBlock("vacuum_arc_furnace/arc")
    val VACUUM_ARC_FURNACE_GLASS = partialBlock("vacuum_arc_furnace/glass")
    val VACUUM_ARC_FURNACE_TUBE_GLOW = partialBlock("vacuum_arc_furnace/tube_glow")

    val COATING_CHAMBER_BODY = partialBlock("coating_chamber/body")
    val COATING_CHAMBER_CARRIER = partialBlock("coating_chamber/carrier")
    val COATING_CHAMBER_WAFERS = partialBlock("coating_chamber/wafers")
    val COATING_CHAMBER_FILAMENT = partialBlock("coating_chamber/filament")
    val COATING_CHAMBER_PLASMA = partialBlock("coating_chamber/plasma")
    val COATING_CHAMBER_JAR = partialBlock("coating_chamber/jar")
    val COATING_CHAMBER_TUBE_GLASS = partialBlock("coating_chamber/tube_glass")
    val COATING_CHAMBER_TUBE_GLOW = partialBlock("coating_chamber/tube_glow")

    val HOT_PRESS_BODY = partialBlock("hot_press/body")
    val HOT_PRESS_RAM = partialBlock("hot_press/ram")
    val HOT_PRESS_MOLD = partialBlock("hot_press/mold")
    val HOT_PRESS_MOLD_GLOW = partialBlock("hot_press/mold_glow")
    val HOT_PRESS_GLASS = partialBlock("hot_press/tube_glass")
    val HOT_PRESS_TUBE_GLOW = partialBlock("hot_press/tube_glow")

    val ROTARY_KILN_BODY = partialBlock("rotary_kiln/body")
    val ROTARY_KILN_DRUM = partialBlock("rotary_kiln/drum")
    val ROTARY_KILN_MOUTH = partialBlock("rotary_kiln/mouth")
    val ROTARY_KILN_WINDOW = partialBlock("rotary_kiln/window")
    val ROTARY_KILN_DRIVE = partialBlock("rotary_kiln/drive")
    val ROTARY_KILN_ROLLER = partialBlock("rotary_kiln/roller")

    val STIRRED_REACTOR_BODY = partialBlock("stirred_reactor/body")
    val STIRRED_REACTOR_DRIVE = partialBlock("stirred_reactor/drive")
    val STIRRED_REACTOR_IMPELLER = partialBlock("stirred_reactor/impeller")
    val STIRRED_REACTOR_CHARGE = partialBlock("stirred_reactor/charge")

    val SIGNAL_VALVE_BODY = partialBlock("signal_valve/body")
    val SIGNAL_VALVE_STEM = partialBlock("signal_valve/stem")

    val FLOW_METER_BODY = partialBlock("flow_meter/body")
    val FLOW_METER_NEEDLE = partialBlock("flow_meter/needle")

    val FLOW_CONTROLLER_BODY = partialBlock("flow_controller/body")
    val FLOW_CONTROLLER_NEEDLE = partialBlock("flow_controller/needle")
    val FLOW_CONTROLLER_STEM = partialBlock("flow_controller/stem")

    val GAS_WELLHEAD_BODY = partialBlock("gas_wellhead/body")
    val GAS_WELLHEAD_SHAFT = partialBlock("gas_wellhead/shaft")
    val GAS_WELLHEAD_TABLE = partialBlock("gas_wellhead/table")
    val GAS_WELLHEAD_NEEDLE = partialBlock("gas_wellhead/needle")

    val FLARE_STACK_BASE = partialBlock("flare_stack/base")
    val FLARE_STACK_SEGMENT = partialBlock("flare_stack/segment")
    val FLARE_STACK_TIP = partialBlock("flare_stack/tip")
    val FLARE_STACK_FLAME_OUTER = partialBlock("flare_stack/flame_outer")
    val FLARE_STACK_FLAME_INNER = partialBlock("flare_stack/flame_inner")

    val CRUCIBLE_FURNACE_BODY = partialBlock("crucible_furnace/body")
    val CRUCIBLE_FURNACE_FAN = partialBlock("crucible_furnace/fan")
    val CRUCIBLE_FURNACE_FIRE = partialBlock("crucible_furnace/fire")
    val CRUCIBLE_FURNACE_MELT = partialBlock("crucible_furnace/melt")

    val ASSEMBLER_CABINET = partialBlock("assembler/cabinet")
    val ASSEMBLER_TABLE = partialBlock("assembler/table")
    val ASSEMBLER_CARRIAGE = partialBlock("assembler/carriage")
    val ASSEMBLER_TOOL = partialBlock("assembler/tool")

    val STIRLING_ENGINE_BODY = partialBlock("stirling_engine/body")
    val STIRLING_ENGINE_HEATER = partialBlock("stirling_engine/heater")
    val STIRLING_ENGINE_ROTOR = partialBlock("stirling_engine/rotor")
    val STIRLING_ENGINE_YOKE = partialBlock("stirling_engine/yoke")

    val COOLING_FAN_STAND = partialBlock("cooling_fan/stand")
    val COOLING_FAN_HEAD = partialBlock("cooling_fan/head")
    val COOLING_FAN_BLADES = partialBlock("cooling_fan/blades")

    val KINETIC_COOLING_FAN_STAND = partialBlock("kinetic_cooling_fan/stand")
    val KINETIC_COOLING_FAN_SHAFT = partialBlock("kinetic_cooling_fan/shaft")
    val KINETIC_COOLING_FAN_HEAD = partialBlock("kinetic_cooling_fan/head")
    val KINETIC_COOLING_FAN_BLADES = partialBlock("kinetic_cooling_fan/blades")

    val SUCTION_COLLECTOR_BODY = partialBlock("suction_collector/body")
    val SUCTION_COLLECTOR_FAN = partialBlock("suction_collector/fan")

    val RF_EXPORTER_BODY = partialBlock("rf_exporter/body")
    val RF_EXPORTER_CRYSTAL = partialBlock("rf_exporter/crystal")
    val RF_EXPORTER_RING = partialBlock("rf_exporter/ring")
    val RF_EXPORTER_CONDUITS = partialBlock("rf_exporter/conduits")
    val RF_EXPORTER_GAUGE = partialBlock("rf_exporter/gauge")

    val PRIMITIVE_RF_EXPORTER_BODY = partialBlock("primitive_rf_exporter/body")
    val PRIMITIVE_RF_EXPORTER_ROTOR = partialBlock("primitive_rf_exporter/rotor")
    val PRIMITIVE_RF_EXPORTER_GLOW = partialBlock("primitive_rf_exporter/glow")
    val PRIMITIVE_RF_EXPORTER_GAUGE = partialBlock("primitive_rf_exporter/gauge")

    val INDUSTRIAL_BATTERY_RACK = partialBlock("industrial_battery/rack")
    val INDUSTRIAL_BATTERY_CASES = partialBlock("industrial_battery/cases")

    val BATTERY_CONTROLLER_BAR = partialBlock("battery_controller/bar")
    val BATTERY_CONTROLLER_CHARGING_LAMP = partialBlock("battery_controller/charging_lamp")
    val BATTERY_CONTROLLER_DISCHARGING_LAMP = partialBlock("battery_controller/discharging_lamp")
    val BATTERY_CONTROLLER_FAULT_LAMP = partialBlock("battery_controller/fault_lamp")
    val PRIMITIVE_BATTERY_CONTROLLER_BODY = partialBlock("battery_controller/primitive_body")
    val PRIMITIVE_BATTERY_CONTROLLER_GLOW = partialBlock("battery_controller/primitive_glow")
    val PRIMITIVE_BATTERY_CONTROLLER_GLASS = partialBlock("battery_controller/primitive_glass")
    val BATTERY_CONTROLLER_BODY = partialBlock("battery_controller/body")
    val BATTERY_CONTROLLER_GLOW = partialBlock("battery_controller/glow")

    val DIAMOND_PRESS_BODY = partialBlock("diamond_press/body")
    val DIAMOND_PRESS_RAM = partialBlock("diamond_press/ram")
    val DIAMOND_PRESS_CAPSULE = partialBlock("diamond_press/capsule")
    val DIAMOND_PRESS_ROTOR = partialBlock("diamond_press/rotor")
    val DIAMOND_PRESS_NEEDLE = partialBlock("diamond_press/needle")

    val FERTILIZER_PLANT_COMPRESSOR = partialBlock("fertilizer_plant/compressor")
    val FERTILIZER_PLANT_REACTOR = partialBlock("fertilizer_plant/reactor")
    val FERTILIZER_PLANT_PISTON = partialBlock("fertilizer_plant/piston")

    val COILGUN = partialBlock("gun/coilgun")
    val COILGUN_LAMPS = List(3) { partialBlock("gun/coilgun_lamp_$it") }
    val RAILGUN = partialBlock("gun/railgun")
    val RAILGUN_LAMPS = List(4) { partialBlock("gun/railgun_lamp_$it") }
    val AUTOMATIC_RIFLE = partialBlock("gun/automatic_rifle")
    val AUTOMATIC_RIFLE_BOLT = partialBlock("gun/automatic_rifle_bolt")
    val AUTOMATIC_RIFLE_MAGAZINE = partialBlock("gun/automatic_rifle_magazine")
    val SNIPER_RIFLE = partialBlock("gun/sniper_rifle")
    val SNIPER_RIFLE_BOLT = partialBlock("gun/sniper_rifle_bolt")
    val SNIPER_RIFLE_MAGAZINE = partialBlock("gun/sniper_rifle_magazine")
    val SUPPRESSOR = partialBlock("gun/suppressor")
    val GUN_TURRET_YOKE = partialBlock("gun/gun_turret_yoke")
    val GUN_TURRET_CRADLE = partialBlock("gun/gun_turret_cradle")
    val IRON_SIGHTS = partialBlock("gun/iron_sights")
    val SCOPE = partialBlock("gun/scope")
    val GUN_FLASHLIGHT = partialBlock("gun/flashlight")
    val LASER_SIGHT = partialBlock("gun/laser_sight")
    val RANGEFINDER = partialBlock("gun/rangefinder")
    val BALLISTIC_TEST_TARGET_STEEL = partialBlock("gun/ballistic_test_target_steel")
    val BALLISTIC_TEST_TARGET_IRON = partialBlock("gun/ballistic_test_target_iron")
    val BALLISTIC_TEST_TARGET_BORON_CARBIDE = partialBlock("gun/ballistic_test_target_boron_carbide")
    val BALLISTIC_TEST_TARGET_SILICON_CARBIDE = partialBlock("gun/ballistic_test_target_silicon_carbide")
    val BALLISTIC_TEST_TARGET_ALUMINA = partialBlock("gun/ballistic_test_target_alumina")
    val BALLISTIC_TEST_TARGET_ALUMINIUM = partialBlock("gun/ballistic_test_target_aluminium")
    val BALLISTIC_TEST_TARGET_TITANIUM = partialBlock("gun/ballistic_test_target_titanium")

    fun partialBlock(path: String): PartialModel = PartialModel.of(resource("block/$path"))
    fun polarBlock(path: String): PolarModel = PolarModel(resource("block/$path"))

    fun wireConnection(connectionHub: String, connectionFull: String): WireConnectionModel {
        val hubResourceLocation = resource("block/$connectionHub")
        val fullResourceLocation = resource("block/$connectionFull")

       return WireConnectionModel(
            PolarModel(hubResourceLocation),
            WirePatchPolarModel(hubResourceLocation, WirePatchType.Inner),
            WirePatchPolarModel(hubResourceLocation, WirePatchType.Wrapped),
           PolarModel(fullResourceLocation),
           WirePatchPolarModel(fullResourceLocation, WirePatchType.Inner),
            WirePatchPolarModel(fullResourceLocation, WirePatchType.Wrapped)
        )
    }

    fun patchPartial(connection: String): WireConnectionModelPartial {
        val resourceLocation = resource("block/$connection")

        return WireConnectionModelPartial(
            PolarModel(resourceLocation),
            WirePatchPolarModel(resourceLocation, WirePatchType.Inner),
            WirePatchPolarModel(resourceLocation, WirePatchType.Wrapped)
        )
    }

    fun initialize() {
        ServerLifecycleHooks.getCurrentServer()?.also { server ->
            require(!server.isSameThread) {
                "Initializing partial models in server thread"
            }
        }
    }

    private val modelCentersCache = ConcurrentHashMap<BakedModel, Vector3d>()

    fun iterateVertexPositions(model: BakedModel, consumer: (Vector3d) -> Unit) {
        @Suppress("NULLABILITY_MISMATCH_BASED_ON_JAVA_ANNOTATIONS", "DEPRECATION")
        model.getQuads(null, null, null).forEach { quad ->
            require(quad.vertices.size == 32)

            val buffer = ByteBuffer.allocate(32)
            val intView = buffer.asIntBuffer()

            for (i in 0 until 4) {
                intView.clear()
                intView.put(quad.vertices, i * 8, 8)

                consumer(
                    Vector3d(
                        buffer.getFloat(0).toDouble(),
                        buffer.getFloat(4).toDouble(),
                        buffer.getFloat(8).toDouble()
                    )
                )
            }
        }
    }

    fun getModelCenter(model: BakedModel) : Vector3d = modelCentersCache.computeIfAbsent(model) {
        val accumulator = Average3d()

        iterateVertexPositions(model) {
            accumulator.add(it)
        }

        accumulator.average
    }

    fun getModelCenter(model: PartialModel) : Vector3d = getModelCenter(
        model.get() ?: error(
            "Tried to get partial model $model center before baked models were available"
        )
    )
}
