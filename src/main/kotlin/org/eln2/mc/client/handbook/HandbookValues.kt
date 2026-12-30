package org.eln2.mc.client.handbook

import org.ageseries.libage.data.AMPERE_HOUR
import org.ageseries.libage.data.AngularVelocity
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.METER
import org.ageseries.libage.data.Mass
import org.ageseries.libage.data.Potential
import org.ageseries.libage.data.Power
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.ScaleClassifier
import org.ageseries.libage.data.Temperature
import org.ageseries.libage.data.Torque
import org.ageseries.libage.data.VOLT
import org.ageseries.libage.data.WATT
import org.ageseries.libage.data.WATT_HOUR
import org.ageseries.libage.data.classify
import org.eln2.mc.Eln2Config
import org.eln2.mc.JOULES_PER_FE
import org.eln2.mc.LOG
import org.eln2.mc.client.guns.GunClient
import org.eln2.mc.common.content.FlywheelOptions
import org.eln2.mc.common.content.RemoteControlledLoadOptions
import org.eln2.mc.common.content.ResistanceHeaterOptions
import org.eln2.mc.common.content.guns.ArmorMaterial
import org.eln2.mc.common.content.guns.CartridgeItem
import org.eln2.mc.common.content.guns.FireControl
import org.eln2.mc.common.content.guns.GunNoise
import org.eln2.mc.common.content.guns.millimeters
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2Batteries
import org.eln2.mc.common.content.modules.Eln2Firearms
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.content.modules.Eln2Grid
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2HeatingElements
import org.eln2.mc.common.content.modules.Eln2Hydrogen
import org.eln2.mc.common.content.modules.Eln2InventoryPower
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Metallurgy
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Solar
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.content.modules.Eln2ThinFilms
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.content.processing.AirMachineOptions
import org.eln2.mc.common.content.processing.AirSeparatorBlockEntity
import org.eln2.mc.common.content.processing.CobblestoneGeneratorBlockEntity
import org.eln2.mc.common.content.processing.GasCompressorOptions
import org.eln2.mc.common.content.processing.LeadChamberBlockEntity
import org.eln2.mc.common.grids.GridRegistryItem
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.tan

object HandbookValues {
    private const val TICKS_PER_SECOND = 20.0
    /**
     * From the exhaust exchanger of the gas turbine through the heat port of the boiler into its tubes.
     * */
    private const val BOILER_PATH_CONDUCTANCE = 1500.0

    private const val ROOM_TEMPERATURE = 20.0
    private const val SECONDS_PER_MINUTE = 60.0
    private const val METERS_PER_KILOMETER = 1000.0
    private const val MILLIBUCKETS_PER_BUCKET = 1000.0
    private const val MISSING_VALUE = "?"

    private val PLACEHOLDER = Regex("\\{([^{}]+)}")
    private val TEMPERATURE = Regex("(-?\\d+(?:\\.\\d+)?) ([CK])")
    private val TRAILING_ZERO = Regex("\\.0(?= )")

    private val values: Map<String, () -> String> = mapOf(
        "key.handbook" to { HandbookClient.OPEN_HANDBOOK.translatedKeyMessage.string },
        "key.gun_menu" to { GunClient.MENU.translatedKeyMessage.string },
        "key.gun_reload" to { GunClient.RELOAD.translatedKeyMessage.string },

        "load.max_voltage" to { short(Eln2Processing.ASSEMBLER_OPTIONS.load.breakdownPotential) },

        "circuit_breaker.min_current" to { short(Eln2BasicComponents.CIRCUIT_BREAKER_OPTIONS.minTripCurrent) },
        "circuit_breaker.max_current" to { short(Eln2BasicComponents.CIRCUIT_BREAKER_OPTIONS.maxTripCurrent) },
        "heat_valve.breakdown_temperature" to { temperature(Eln2Wires.HEAT_VALVE_OPTIONS.breakdownTemperature) },

        "strong_crusher.speed" to { Eln2Processing.STRONG_CRUSHER_SPEED.toInt().toString() },
        "primitive_box.speed" to { speed(Eln2Processing.PRIMITIVE_KINETIC_WORK_BOX_OPTIONS.nominalAngularVelocity) },
        "primitive_box.max_torque" to { short(Eln2Processing.PRIMITIVE_KINETIC_WORK_BOX_OPTIONS.maxTorque) },
        "steel_box.speed" to { speed(Eln2Processing.STEEL_KINETIC_WORK_BOX_OPTIONS.nominalAngularVelocity) },
        "steel_box.max_torque" to { short(Eln2Processing.STEEL_KINETIC_WORK_BOX_OPTIONS.maxTorque) },
        "motor_box.potential" to { short(Eln2Processing.INDUSTRIAL_DC_MOTOR_OPTIONS.ratedPotential) },
        "motor_box.power" to { short(Eln2Processing.INDUSTRIAL_DC_MOTOR_OPTIONS.ratedPower) },
        "motor_box.starting_current" to { short(Eln2Kinetic.INDUSTRIAL_DC_MOTOR_STARTER.maxCurrent) },

        "iron_flywheel.mass" to { mass(Eln2Kinetic.IRON_FLYWHEEL_OPTIONS.mass) },
        "iron_flywheel.max_torque" to { short(Eln2Kinetic.IRON_FLYWHEEL_OPTIONS.maxTorque) },
        "iron_flywheel.burst_speed" to { speed(Eln2Kinetic.IRON_FLYWHEEL_OPTIONS.burstAngularVelocity) },
        "iron_flywheel.burst_energy" to { burstEnergy(Eln2Kinetic.IRON_FLYWHEEL_OPTIONS) },
        "steel_flywheel.max_torque" to { short(Eln2Kinetic.STEEL_FLYWHEEL_OPTIONS.maxTorque) },
        "steel_flywheel.burst_speed" to { speed(Eln2Kinetic.STEEL_FLYWHEEL_OPTIONS.burstAngularVelocity) },
        "steel_flywheel.burst_energy" to { burstEnergy(Eln2Kinetic.STEEL_FLYWHEEL_OPTIONS) },

        "wooden_joint.max_torque" to { short(Eln2Kinetic.WOODEN_JOINT_MAX_TORQUE) },
        "wooden_joint.breakdown_speed" to { speed(Eln2Kinetic.WOODEN_JOINT_BREAKDOWN_VELOCITY) },
        "iron_joint.max_torque" to { short(Eln2Kinetic.IRON_JOINT_MAX_TORQUE) },
        "iron_joint.breakdown_speed" to { speed(Eln2Kinetic.IRON_JOINT_BREAKDOWN_VELOCITY) },
        "steel_joint.max_torque" to { short(Eln2Kinetic.STEEL_JOINT_MAX_TORQUE) },
        "steel_joint.breakdown_speed" to { speed(Eln2Kinetic.STEEL_JOINT_BREAKDOWN_VELOCITY) },

        "shaft_brake.sliding_torque" to { short(Eln2Kinetic.SHAFT_BRAKE_OPTIONS.slidingTorque) },
        "shaft_brake.holding_torque" to { short(Eln2Kinetic.SHAFT_BRAKE_OPTIONS.holdingTorque) },
        "shaft_brake.breakdown_speed" to { speed(Eln2Kinetic.SHAFT_BRAKE_OPTIONS.breakdownAngularVelocity) },
        "shaft_brake.breakdown_temperature" to { temperature(Eln2Kinetic.SHAFT_BRAKE_OPTIONS.breakdownTemperature) },

        "water_wheel.max_torque" to { short(Eln2Kinetic.WATER_WHEEL_OPTIONS.maxWaterTorque) },
        "water_wheel.breakdown_speed" to { speed(Eln2Kinetic.WATER_WHEEL_OPTIONS.breakdownAngularVelocity) },

        "alternator.voltage" to { short(Eln2Kinetic.ALTERNATOR_OPTIONS.defaultPotential) },
        "alternator.max_voltage" to { short(Eln2Kinetic.ALTERNATOR_OPTIONS.maxPotential) },
        "alternator.max_current" to { short(Eln2Kinetic.ALTERNATOR_OPTIONS.maxCurrent) },
        "alternator.power" to { short(Eln2Kinetic.ALTERNATOR_OPTIONS.nominalPower) },
        "alternator.max_power" to {
            val options = Eln2Kinetic.ALTERNATOR_OPTIONS
            short(Quantity(!options.maxCurrent * !options.maxPotential, WATT))
        },
        "alternator.regulated_speed" to { speed(Eln2Kinetic.ALTERNATOR_OPTIONS.regulatedAngularVelocity) },
        "alternator.breakdown_speed" to { speed(Eln2Kinetic.ALTERNATOR_OPTIONS.breakdownAngularVelocity) },
        "alternator.breakdown_temperature" to { temperature(Eln2Kinetic.ALTERNATOR_OPTIONS.breakdownTemperature) },

        "industrial_motor.potential" to { short(Eln2Kinetic.INDUSTRIAL_DC_MOTOR_POTENTIAL) },
        "industrial_motor.power" to { short(Eln2Kinetic.INDUSTRIAL_DC_MOTOR_POWER) },
        "industrial_motor.speed" to { speed(Eln2Kinetic.INDUSTRIAL_DC_MOTOR_SPEED) },
        "industrial_motor.starting_current" to { short(Eln2Kinetic.INDUSTRIAL_DC_MOTOR_STARTER.maxCurrent) },
        "industrial_motor.breakdown_temperature" to {
            temperature(Eln2Kinetic.INDUSTRIAL_DC_MOTOR_OPTIONS.breakdownTemperature)
        },

        "speed_motor.power" to { short(Eln2Kinetic.VARIABLE_SPEED_MOTOR_OPTIONS.load.ratedPower) },
        "speed_motor.max_torque" to { short(Eln2Kinetic.VARIABLE_SPEED_MOTOR_OPTIONS.maxTorque) },
        "speed_motor.speed" to { speed(Eln2Kinetic.VARIABLE_SPEED_MOTOR_OPTIONS.defaultAngularVelocity) },
        "speed_motor.derating_temperature" to {
            temperature(Eln2Kinetic.VARIABLE_SPEED_MOTOR_OPTIONS.deratingTemperature)
        },
        "speed_motor.shutdown_temperature" to {
            temperature(Eln2Kinetic.VARIABLE_SPEED_MOTOR_OPTIONS.shutdownTemperature)
        },
        "speed_motor.breakdown_temperature" to {
            temperature(Eln2Kinetic.VARIABLE_SPEED_MOTOR_OPTIONS.breakdownTemperature)
        },

        "basic_fuel_burner.tank" to { volume(Eln2HeatGenerators.BASIC_FUEL_BURNER_OPTIONS.tankCapacity.roundToInt()) },
        "basic_fuel_burner.breakdown_temperature" to {
            temperature(Eln2HeatGenerators.BASIC_FUEL_BURNER_OPTIONS.breakdownTemperature)
        },

        "fuel_burner.power" to { short(Eln2HeatGenerators.FUEL_BURNER_OPTIONS.ratedPower) },
        "fuel_burner.min_temperature" to { temperature(Eln2HeatGenerators.FUEL_BURNER_OPTIONS.minSetpoint) },
        "fuel_burner.max_temperature" to { temperature(Eln2HeatGenerators.FUEL_BURNER_OPTIONS.maxSetpoint) },
        "fuel_burner.default_temperature" to { temperature(Eln2HeatGenerators.FUEL_BURNER_OPTIONS.defaultSetpoint) },
        "fuel_burner.breakdown_temperature" to {
            temperature(Eln2HeatGenerators.FUEL_BURNER_OPTIONS.breakdownTemperature)
        },
        "fuel_burner.tank" to { volume(Eln2HeatGenerators.FUEL_BURNER_OPTIONS.tankCapacity.roundToInt()) },

        "rheostat.min_resistance" to { short(Eln2HeatGenerators.RHEOSTAT_OPTIONS.minResistance) },
        "rheostat.max_resistance" to { short(Eln2HeatGenerators.RHEOSTAT_OPTIONS.maxResistance) },
        "rheostat.power" to { short(steadyPower(Eln2HeatGenerators.RHEOSTAT_OPTIONS)) },
        "rheostat.breakdown_temperature" to {
            temperature(Eln2HeatGenerators.RHEOSTAT_OPTIONS.breakdownTemperature)
        },
        "resistance_heater.power" to { short(steadyPower(Eln2HeatGenerators.RESISTANCE_HEATER_OPTIONS)) },
        "resistance_heater.breakdown_temperature" to {
            temperature(Eln2HeatGenerators.RESISTANCE_HEATER_OPTIONS.breakdownTemperature)
        },
        "electric_heater.power" to { short(Eln2HeatGenerators.ELECTRIC_HEATER_OPTIONS.load.ratedPower) },
        "electric_heater.min_temperature" to { temperature(Eln2HeatGenerators.ELECTRIC_HEATER_OPTIONS.minSetpoint) },
        "electric_heater.max_temperature" to { temperature(Eln2HeatGenerators.ELECTRIC_HEATER_OPTIONS.maxSetpoint) },
        "electric_heater.default_temperature" to {
            temperature(Eln2HeatGenerators.ELECTRIC_HEATER_OPTIONS.defaultSetpoint)
        },
        "electric_heater.breakdown_temperature" to {
            temperature(Eln2HeatGenerators.ELECTRIC_HEATER_OPTIONS.breakdownTemperature)
        },

        "fan.power" to { short(Eln2PowerDevices.COOLING_FAN_OPTIONS.load.ratedPower) },
        "fan.reach" to { "${Eln2PowerDevices.COOLING_FAN_OPTIONS.stream.reach}" },
        "fan.cooling_reach" to { "${Eln2PowerDevices.COOLING_FAN_OPTIONS.stream.coolingReach}" },
        "fan.cooling_factor" to { "${1 + Eln2PowerDevices.COOLING_FAN_OPTIONS.stream.coolingFactor.roundToInt()}" },

        "kinetic_fan.power" to { short(Eln2PowerDevices.KINETIC_COOLING_FAN_OPTIONS.ratedPower) },
        "kinetic_fan.speed" to { speed(Eln2PowerDevices.KINETIC_COOLING_FAN_OPTIONS.ratedAngularVelocity) },

        "stirling.min_difference" to { "${Eln2Kinetic.STIRLING_ENGINE_OPTIONS.minDifference.roundToInt()} K" },
        "stirling.max_torque" to { short(Eln2Kinetic.STIRLING_ENGINE_OPTIONS.maxTorque) },
        "stirling.breakdown_speed" to { speed(Eln2Kinetic.STIRLING_ENGINE_OPTIONS.breakdownAngularVelocity) },
        "stirling.breakdown_temperature" to { temperature(Eln2Kinetic.STIRLING_ENGINE_OPTIONS.breakdownTemperature) },

        "boiler.water_capacity" to { volume(Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS.waterCapacity.roundToInt()) },
        "boiler.steam_capacity" to { volume(Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS.steamCapacity.roundToInt()) },
        "boiler.covered_fill" to { percent(Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS.coveredFill) },
        "boiler.safety_valve_temperature" to {
            temperature(Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS.safetyValveTemperature)
        },
        "boiler.softening_temperature" to {
            temperature(Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS.softeningTemperature)
        },
        "boiler.shock_temperature" to { temperature(Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS.shockTemperature) },
        "boiler.melting_temperature" to { temperature(Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS.meltingTemperature) },

        "turbine.speed" to { speed(Eln2SteamTurbine.STEAM_TURBINE_MODEL.ratedAngularVelocity) },
        "turbine.max_torque" to { short(Eln2SteamTurbine.STEAM_TURBINE_MODEL.maxTorque) },
        "turbine.max_flow" to { flow(Eln2SteamTurbine.STEAM_TURBINE_MODEL.maxFlowRate) },
        "turbine.governor_open_speed" to { speed(Eln2SteamTurbine.STEAM_TURBINE_MODEL.governorOpenAngularVelocity) },
        "turbine.governor_closed_speed" to {
            speed(Eln2SteamTurbine.STEAM_TURBINE_MODEL.governorClosedAngularVelocity)
        },
        "turbine.breakdown_speed" to { speed(Eln2SteamTurbine.STEAM_TURBINE_MODEL.breakdownAngularVelocity) },
        "turbine.throttle_temperature" to {
            temperature(Eln2SteamTurbine.STEAM_TURBINE_MODEL.regulatorOpenTemperature)
        },
        "turbine.breakdown_temperature" to { temperature(Eln2SteamTurbine.STEAM_TURBINE_MODEL.breakdownTemperature) },

        "pump.flow" to { flow(Eln2Kinetic.CENTRIFUGAL_PUMP_OPTIONS.ratedFlow) },
        "pump.speed" to { speed(Eln2Kinetic.CENTRIFUGAL_PUMP_OPTIONS.ratedAngularVelocity) },
        "pump.suction_lift" to { "${Eln2Kinetic.CENTRIFUGAL_PUMP_OPTIONS.maxSuctionLift}" },
        "pump.tank" to { volume(Eln2Kinetic.CENTRIFUGAL_PUMP_OPTIONS.tankCapacity.roundToInt()) },
        "pump.breakdown_speed" to { speed(Eln2Kinetic.CENTRIFUGAL_PUMP_OPTIONS.breakdownAngularVelocity) },

        "crucible.working_temperature" to { temperature(Eln2Processing.CRUCIBLE_FURNACE_OPTIONS.workingTemperature) },
        "crucible.speed" to { speed(Eln2Processing.CRUCIBLE_FURNACE_OPTIONS.ratedAngularVelocity) },
        "crucible.torque" to { short(Eln2Processing.CRUCIBLE_FURNACE_OPTIONS.blowerTorque) },

        "welder.power" to { short(Eln2Processing.HEAVY_ASSEMBLY_STATION_OPTIONS.load.ratedPower) },
        "welder.energy_per_rod" to { short(Eln2Processing.HEAVY_ASSEMBLY_STATION_OPTIONS.energyPerRod) },

        "arc_furnace.power" to { short(Eln2Processing.ARC_FURNACE_OPTIONS.load.ratedPower) },
        "arc_furnace.working_temperature" to { temperature(Eln2Processing.ARC_FURNACE_OPTIONS.workingTemperature) },
        "arc_furnace.electrode_life" to { short(Eln2Processing.ARC_FURNACE_OPTIONS.electrodeLife) },

        "press.power" to { short(Eln2Processing.DIAMOND_PRESS_OPTIONS.load.ratedPower) },
        "press.speed" to { speed(Eln2Processing.DIAMOND_PRESS_OPTIONS.minimumAngularVelocity) },
        "press.torque" to { short(Eln2Processing.DIAMOND_PRESS_OPTIONS.ratedTorque) },
        "press.pressure" to { short(Eln2Processing.DIAMOND_PRESS_OPTIONS.workingPressure) },
        "press.temperature" to { temperature(Eln2Processing.DIAMOND_PRESS_OPTIONS.workingTemperature) },
        "press.time" to { minutes(!Eln2Processing.DIAMOND_PRESS_OPTIONS.pressingTime) },

        "lead_chamber.rate" to {
            val rate = LeadChamberBlockEntity.LeadChamberSimulation.MAX_REACTION_RATE_MB_PER_TICK *
                TICKS_PER_SECOND * SECONDS_PER_MINUTE

            String.format(Locale.ROOT, "%.1f mB per minute", rate)
        },
        "lead_chamber.catalyst" to {
            percent(LeadChamberBlockEntity.LeadChamberSimulation.MAX_CATALYST_FRACTION)
        },

        "reactor.speed" to { speed(Eln2Processing.STIRRED_REACTOR_OPTIONS.ratedAngularVelocity) },
        "reactor.torque" to { short(Eln2Processing.STIRRED_REACTOR_OPTIONS.drivingTorque) },
        "reactor.minimum_stirring" to { percent(Eln2Processing.STIRRED_REACTOR_OPTIONS.minimumDrive) },
        "reactor.tank" to { volume(Eln2Processing.STIRRED_REACTOR_OPTIONS.tankCapacity.roundToInt()) },
        "reactor.breakdown_temperature" to { temperature(Eln2Processing.STIRRED_REACTOR_OPTIONS.breakdownTemperature) },

        "hydrogen_furnace.element_temperature" to {
            temperature(Eln2HeatingElements.LOW_VOLTAGE_IRON_HEATING_ELEMENT.get().maxTemperature)
        },

        "pumpjack.drilling_torque" to { short(Eln2Petroleum.PUMPJACK_OPTIONS.drillingTorque) },
        "pumpjack.turns_per_stroke" to { "${Eln2Petroleum.PUMPJACK_OPTIONS.shaftTurnsPerStroke}" },
        "pumpjack.oil_per_stroke" to { volume(Eln2Petroleum.PUMPJACK_OPTIONS.strokeVolume.roundToInt()) },
        "pumpjack.gas_per_stroke" to {
            val options = Eln2Petroleum.PUMPJACK_OPTIONS
            volume((options.strokeVolume * options.gasPerOil).roundToInt())
        },
        "gas_wellhead.max_flow" to { flow(Eln2Petroleum.GAS_WELLHEAD_OPTIONS.maxFlowRate) },

        "column.max_trays" to { "${Eln2Processing.FRACTIONATION_OPTIONS.maxTrays}" },
        "column.base_tank" to { volume(Eln2Processing.FRACTIONATION_OPTIONS.baseTankCapacity.roundToInt()) },
        "column.product_tank" to { volume(Eln2Processing.FRACTIONATION_OPTIONS.productTankCapacity.roundToInt()) },
        "column.breakdown_temperature" to { temperature(Eln2Processing.FRACTIONATION_OPTIONS.breakdownTemperature) },

        "diesel.max_torque" to { short(Eln2Petroleum.DIESEL_ENGINE_OPTIONS.peakTorque) },
        "diesel.max_torque_speed" to { speed(Eln2Petroleum.DIESEL_ENGINE_OPTIONS.peakTorqueAngularVelocity) },
        "diesel.ignition_speed" to { speed(Eln2Petroleum.DIESEL_ENGINE_OPTIONS.ignitionAngularVelocity) },
        "diesel.idle_speed" to { speed(Eln2Petroleum.DIESEL_ENGINE_OPTIONS.idleAngularVelocity) },
        "diesel.governed_speed" to { speed(Eln2Petroleum.DIESEL_ENGINE_OPTIONS.governedAngularVelocity) },
        "diesel.derating_temperature" to {
            temperature(Eln2Petroleum.DIESEL_ENGINE_OPTIONS.regulatorOpenTemperature)
        },
        "diesel.shutdown_temperature" to {
            temperature(Eln2Petroleum.DIESEL_ENGINE_OPTIONS.regulatorClosedTemperature)
        },
        "diesel.breakdown_temperature" to { temperature(Eln2Petroleum.DIESEL_ENGINE_OPTIONS.breakdownTemperature) },
        "diesel.tank" to { volume(Eln2Petroleum.DIESEL_ENGINE_OPTIONS.tankCapacity.roundToInt()) },

        "cobblestone_generator.rate" to {
            val stones = SECONDS_PER_MINUTE * TICKS_PER_SECOND / CobblestoneGeneratorBlockEntity.TICKS_PER_STONE
            "${stones.roundToInt()} stones per minute"
        },
        "cobblestone_generator.power" to { short(CobblestoneGeneratorBlockEntity.LOAD_POWER) },

        "gas_turbine.power" to { short(rounded(Eln2Petroleum.GAS_TURBINE_OPTIONS.ratedPower, 1000.0)) },
        "gas_turbine.efficiency" to {
            val options = Eln2Petroleum.GAS_TURBINE_OPTIONS
            percent(options.ratedCycle.netPower / options.ratedCycle.combustorPower * options.combustionEfficiency)
        },
        "gas_turbine.ignition_speed" to { speed(Eln2Petroleum.GAS_TURBINE_OPTIONS.ignitionAngularVelocity) },
        "gas_turbine.starting_torque" to {
            val options = Eln2Petroleum.GAS_TURBINE_OPTIONS
            val cycle = options.evaluateCycle(!options.ignitionAngularVelocity, 0.0)
            short(rounded(Quantity<Torque>(-options.torque(cycle)), 10.0))
        },
        "gas_turbine.rated_speed" to { speed(Eln2Petroleum.GAS_TURBINE_OPTIONS.ratedAngularVelocity) },
        "gas_turbine.breakdown_speed" to { speed(Eln2Petroleum.GAS_TURBINE_OPTIONS.breakdownAngularVelocity) },
        "gas_turbine.exhaust_temperature" to {
            temperature(Quantity(Eln2Petroleum.GAS_TURBINE_OPTIONS.ratedCycle.exhaust, KELVIN))
        },
        "gas_turbine.exhaust_heat" to {
            val options = Eln2Petroleum.GAS_TURBINE_OPTIONS
            val boilerTemperature = Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS.safetyValveTemperature
            val heat = options.heatIntoBoiler(options.ratedCycle, !boilerTemperature, BOILER_PATH_CONDUCTANCE)
            short(rounded(heat, 10000.0))
        },
        "gas_turbine.tank" to { volume(Eln2Petroleum.GAS_TURBINE_OPTIONS.tankCapacity.roundToInt()) },

        "cracker.tank" to { volume(Eln2Processing.STEAM_CRACKER_OPTIONS.tankCapacity.roundToInt()) },
        "cracker.breakdown_temperature" to { temperature(Eln2Processing.STEAM_CRACKER_OPTIONS.breakdownTemperature) },

        "gas_furnace.power" to { short(Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_OPTIONS.heater.load.ratedPower) },
        "gas_furnace.tank" to { volume(Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_OPTIONS.tankCapacity.roundToInt()) },
        "puller.power" to { short(Eln2Processing.CRYSTAL_PULLER_OPTIONS.heater.load.ratedPower) },

        "belt.travel" to { short(Eln2Kinetic.CONVEYOR_BELT_OPTIONS.travelPerRevolution) },
        "elevator.max_height" to { "${Eln2Kinetic.BUCKET_ELEVATOR_OPTIONS.maxHeight}" },
        "collector.power" to { short(Eln2PowerDevices.SUCTION_COLLECTOR_OPTIONS.load.ratedPower) },
        "collector.reach" to { blocks(Eln2PowerDevices.SUCTION_COLLECTOR_OPTIONS.reach) },

        "industrial_battery.energy" to {
            String.format(
                Locale.ROOT, "%.1f kWh", (Eln2Batteries.INDUSTRIAL_BATTERY_MODEL.nominalEnergy .. WATT_HOUR) / 1000.0
            )
        },
        "industrial_battery.capacity" to {
            "${(Eln2Batteries.INDUSTRIAL_BATTERY_MODEL.capacity .. AMPERE_HOUR).roundToInt()} Ah"
        },
        "primitive_battery_controller.power" to {
            short(Quantity(Eln2Batteries.PRIMITIVE_BATTERY_CONTROLLER_OPTIONS.rating.power, WATT))
        },
        "primitive_battery_controller.efficiency" to {
            percent(Eln2Batteries.PRIMITIVE_BATTERY_CONTROLLER_OPTIONS.rating.efficiency)
        },
        "battery_controller.power" to {
            short(Quantity(Eln2Batteries.BATTERY_CONTROLLER_OPTIONS.rating.power, WATT))
        },
        "battery_controller.efficiency" to {
            percent(Eln2Batteries.BATTERY_CONTROLLER_OPTIONS.rating.efficiency)
        },
        "battery_controller.max_voltage" to {
            short(Quantity(Eln2Batteries.BATTERY_CONTROLLER_OPTIONS.rating.maxPotential, VOLT))
        },

        "high_power_converter.power" to { short(Eln2PowerDevices.HIGH_POWER_CONVERTER_MODEL.powerRating) },
        "high_power_converter.max_output" to { short(Eln2PowerDevices.HIGH_POWER_CONVERTER_MODEL.potentialRating) },
        "grid_converter.power" to { short(Quantity(Eln2PowerDevices.GRID_CONVERTER_OPTIONS.rating.power, WATT)) },
        "grid_converter.efficiency" to { percent(Eln2PowerDevices.GRID_CONVERTER_OPTIONS.rating.efficiency) },
        "grid_converter.low_min" to {
            short(Quantity(Eln2PowerDevices.GRID_CONVERTER_OPTIONS.rating.low.minPotential, VOLT))
        },
        "grid_converter.low_max" to {
            short(Quantity(Eln2PowerDevices.GRID_CONVERTER_OPTIONS.rating.low.maxPotential, VOLT))
        },
        "grid_converter.high_min" to {
            short(Quantity(Eln2PowerDevices.GRID_CONVERTER_OPTIONS.rating.high.minPotential, VOLT))
        },
        "grid_converter.high_max" to {
            short(Quantity(Eln2PowerDevices.GRID_CONVERTER_OPTIONS.rating.high.maxPotential, VOLT))
        },
        "grid_converter.low_breakdown" to { short(Eln2PowerDevices.GRID_CONVERTER_OPTIONS.lowBreakdownPotential) },
        "bronze_pressure_tank.buckets" to { buckets(Eln2ForgeFluids.BRONZE_PRESSURE_TANK_OPTIONS.hull.capacity) },
        "steel_pressure_tank.buckets" to { buckets(Eln2ForgeFluids.STEEL_PRESSURE_TANK_OPTIONS.hull.capacity) },
        "aluminium_pressure_tank.buckets" to {
            buckets(Eln2ForgeFluids.ALUMINIUM_PRESSURE_TANK_OPTIONS.hull.capacity)
        },
        "large_pressure_tank.buckets" to { buckets(Eln2ForgeFluids.LARGE_PRESSURE_TANK_OPTIONS.hull.capacity) },
        "pressure_electrolyzer.power" to { short(Eln2Hydrogen.PRESSURE_ELECTROLYZER_OPTIONS.load.ratedPower) },
        "pressure_electrolyzer.flow" to { stationFlow(Eln2Hydrogen.PRESSURE_ELECTROLYZER_OPTIONS.flow(50.0)) },
        "hydrogen_fuel_cell.power" to { short(rounded(Eln2Hydrogen.HYDROGEN_FUEL_CELL_OPTIONS.ratedPower, 100.0)) },
        "hydrogen_fuel_cell.voltage" to {
            short(rounded(Eln2Hydrogen.HYDROGEN_FUEL_CELL_OPTIONS.ratedPotential, 1.0))
        },
        "hydrogen_fuel_cell.heat" to { short(rounded(Eln2Hydrogen.HYDROGEN_FUEL_CELL_OPTIONS.ratedHeat, 100.0)) },
        "hydrogen_fuel_cell.fuel" to { stationFlow(Eln2Hydrogen.HYDROGEN_FUEL_CELL_OPTIONS.ratedFuelFlow) },
        "hydrogen_fuel_cell.throttle" to { temperature(Eln2Hydrogen.HYDROGEN_FUEL_CELL_OPTIONS.throttleTemperature) },
        "hydrogen_fuel_cell.breakdown" to {
            temperature(Eln2Hydrogen.HYDROGEN_FUEL_CELL_OPTIONS.breakdownTemperature)
        },
        "hydrogen_fuel_cell.full_tank" to {
            val seconds = Eln2ForgeFluids.LARGE_LINED_PRESSURE_TANK_OPTIONS.hull.capacity /
                Eln2Hydrogen.HYDROGEN_FUEL_CELL_OPTIONS.ratedFuelFlow

            "${(seconds / SECONDS_PER_MINUTE).roundToInt()} minutes"
        },
        "methanol_fuel_cell.power" to { short(rounded(Eln2Hydrogen.METHANOL_FUEL_CELL_OPTIONS.ratedPower, 100.0)) },
        "methanol_fuel_cell.voltage" to {
            short(rounded(Eln2Hydrogen.METHANOL_FUEL_CELL_OPTIONS.ratedPotential, 1.0))
        },
        "methanol_fuel_cell.heat" to { short(rounded(Eln2Hydrogen.METHANOL_FUEL_CELL_OPTIONS.ratedHeat, 100.0)) },
        "methanol_fuel_cell.fuel" to {
            "%.1f mB/s".format(Eln2Hydrogen.METHANOL_FUEL_CELL_OPTIONS.ratedFuelFlow)
        },
        "strong_compressor.flow" to { "%.0f mB/s".format(Eln2Processing.GAS_COMPRESSOR_STEEL_KINETIC_OPTIONS.flow) },
        "strong_compressor.power" to { compressorPower(Eln2Processing.GAS_COMPRESSOR_STEEL_KINETIC_OPTIONS) },
        "crude_compressor.flow" to { "%.0f mB/s".format(Eln2Processing.GAS_COMPRESSOR_PRIMITIVE_KINETIC_OPTIONS.flow) },
        "crude_compressor.power" to {
            compressorPower(Eln2Processing.GAS_COMPRESSOR_PRIMITIVE_KINETIC_OPTIONS)
        },
        "small_compressor.flow" to { "%.0f mB/s".format(Eln2Processing.GAS_COMPRESSOR_BRUSHED_DC_MOTOR_OPTIONS.flow) },
        "small_compressor.power" to {
            compressorPower(Eln2Processing.GAS_COMPRESSOR_BRUSHED_DC_MOTOR_OPTIONS)
        },
        "steel_barrel.buckets" to { buckets(Eln2ForgeFluids.STEEL_BARREL_OPTIONS.volume.toDouble()) },
        "gas_cylinder.buckets" to {
            buckets(Eln2ForgeFluids.STEEL_GAS_CYLINDER_OPTIONS.let { it.volume * it.maxPressure })
        },
        "gas_cylinder.hydrogen_buckets" to {
            buckets(Eln2ForgeFluids.STEEL_GAS_CYLINDER_OPTIONS.let { it.volume * it.maxHydrogenPressure })
        },
        "crude_station.liquid" to { stationFlow(Eln2Processing.FILLING_STATION_PRIMITIVE_KINETIC_OPTIONS.liquidFlow) },
        "crude_station.gas" to { stationFlow(Eln2Processing.FILLING_STATION_PRIMITIVE_KINETIC_OPTIONS.gasFlow) },
        "small_station.liquid" to { stationFlow(Eln2Processing.FILLING_STATION_BRUSHED_DC_MOTOR_OPTIONS.liquidFlow) },
        "small_station.gas" to { stationFlow(Eln2Processing.FILLING_STATION_BRUSHED_DC_MOTOR_OPTIONS.gasFlow) },
        "strong_station.liquid" to { stationFlow(Eln2Processing.FILLING_STATION_STEEL_KINETIC_OPTIONS.liquidFlow) },
        "strong_station.gas" to { stationFlow(Eln2Processing.FILLING_STATION_STEEL_KINETIC_OPTIONS.gasFlow) },
        "large_steel_tank.buckets" to { buckets(Eln2ForgeFluids.LARGE_TANK_OPTIONS.capacity) },
        "grid_switch.max_voltage" to { short(Eln2PowerDevices.GRID_SWITCH_OPTIONS.breakdownPotential) },

        "primitive_rf_exporter.power" to { short(Eln2PowerDevices.PRIMITIVE_RF_EXPORTER_OPTIONS.charge.load.ratedPower) },
        "primitive_rf_exporter.output" to { "${Eln2PowerDevices.PRIMITIVE_RF_EXPORTER_OPTIONS.ratedOutput} FE" },
        "primitive_rf_exporter.efficiency" to { percent(Eln2PowerDevices.PRIMITIVE_RF_EXPORTER_OPTIONS.efficiency) },
        "rf_exporter.power" to { short(Eln2PowerDevices.RF_EXPORTER_OPTIONS.charge.load.ratedPower) },
        "rf_exporter.output" to { "${Eln2PowerDevices.RF_EXPORTER_OPTIONS.ratedOutput} FE" },
        "rf_exporter.efficiency" to { percent(Eln2PowerDevices.RF_EXPORTER_OPTIONS.efficiency) },
        "rf_exporter.joules_per_fe" to { short(Quantity(JOULES_PER_FE, JOULE)) },

        "assembler.power" to { short(Eln2Processing.ASSEMBLER_OPTIONS.load.ratedPower) },
        "assembler.energy_per_product" to { short(Eln2Processing.ASSEMBLER_OPTIONS.energyPerProduct) },
        "mining_rig.power" to { short(Eln2Processing.MINING_RIG_OPTIONS.load.ratedPower) },
        "mining_rig.area" to { area(Eln2Processing.MINING_RIG_OPTIONS.radius) },

        "birkeland_eyde.primitive_power" to { short(Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_OPTIONS.load.ratedPower) },
        "birkeland_eyde.primitive_rate" to { gasRate(Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_OPTIONS, 0) },
        "birkeland_eyde.power" to { short(Eln2Chemistry.BIRKELAND_EYDE_OPTIONS.load.ratedPower) },
        "birkeland_eyde.rate" to { gasRate(Eln2Chemistry.BIRKELAND_EYDE_OPTIONS, 0) },
        "birkeland_eyde.heat" to {
            short(
                Quantity<Power>(
                    !Eln2Chemistry.BIRKELAND_EYDE_OPTIONS.load.ratedPower * Eln2Chemistry.HOT_GAS_OPTIONS.powerShare
                )
            )
        },
        "birkeland_eyde.gas_temperature" to { temperature(Eln2Chemistry.HOT_GAS_OPTIONS.gasTemperature) },
        "birkeland_eyde.outlet_temperature" to { temperature(Eln2Chemistry.BIRKELAND_EYDE_OUTLET_TEMPERATURE) },
        "birkeland_eyde.max_voltage" to { short(Eln2Chemistry.BIRKELAND_EYDE_OPTIONS.load.breakdownPotential) },
        "air_separator.power" to { short(Eln2Chemistry.AIR_SEPARATOR_OPTIONS.load.ratedPower) },
        "air_separator.nitrogen" to { gasRate(Eln2Chemistry.AIR_SEPARATOR_OPTIONS, AirSeparatorBlockEntity.NITROGEN) },
        "air_separator.oxygen" to { gasRate(Eln2Chemistry.AIR_SEPARATOR_OPTIONS, AirSeparatorBlockEntity.OXYGEN) },
        "air_separator.argon" to { gasRate(Eln2Chemistry.AIR_SEPARATOR_OPTIONS, AirSeparatorBlockEntity.ARGON) },
        "rotary_kiln.speed" to { speed(Eln2Chemistry.ROTARY_KILN_OPTIONS.ratedAngularVelocity) },
        "rotary_kiln.torque" to { short(Eln2Chemistry.ROTARY_KILN_OPTIONS.drivingTorque) },
        "rotary_kiln.minimum_speed" to { speed(Eln2Chemistry.ROTARY_KILN_OPTIONS.minimumAngularVelocity) },
        "rotary_kiln.breakdown_temperature" to { temperature(Eln2Chemistry.ROTARY_KILN_OPTIONS.breakdownTemperature) },
        "wire.standard_temperature" to {
            temperature(Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.thermalProperties.temperatureThreshold)
        },
        "wire.standard_voltage" to {
            potential(Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.electricalProperties.breakdownPotential)
        },
        "wire.silicone_temperature" to {
            temperature(Eln2Wires.SILICONE_INSULATED_COPPER_ELECTRICAL_WIRE.thermalProperties.temperatureThreshold)
        },
        "wire.silicone_voltage" to {
            potential(Eln2Wires.SILICONE_INSULATED_COPPER_ELECTRICAL_WIRE.electricalProperties.breakdownPotential)
        },
        "micro_grid_cable.max_voltage" to { short(Eln2Grid.MICRO_GRID_BREAKDOWN_POTENTIAL) },
        "power_aluminium_cable.current" to { cableCurrent(Eln2Grid.POWER_GRID_CONNECT_ALUMINIUM) },
        "power_aluminium_cable.resistance" to { cableResistance(Eln2Grid.POWER_GRID_CONNECT_ALUMINIUM) },
        "power_copper_cable.current" to { cableCurrent(Eln2Grid.POWER_GRID_CONNECT_COPPER) },
        "power_copper_cable.resistance" to { cableResistance(Eln2Grid.POWER_GRID_CONNECT_COPPER) },
        "power_iron_cable.current" to { cableCurrent(Eln2Grid.POWER_GRID_CONNECT_IRON) },
        "power_iron_cable.resistance" to { cableResistance(Eln2Grid.POWER_GRID_CONNECT_IRON) },
        "micro_copper_cable.current" to { cableCurrent(Eln2Grid.MICRO_GRID_CONNECT_COPPER) },
        "micro_copper_cable.resistance" to { cableResistance(Eln2Grid.MICRO_GRID_CONNECT_COPPER) },
        "micro_iron_cable.current" to { cableCurrent(Eln2Grid.MICRO_GRID_CONNECT_IRON) },
        "micro_iron_cable.resistance" to { cableResistance(Eln2Grid.MICRO_GRID_CONNECT_IRON) },
        "catalytic_reactor.power" to { short(Eln2Chemistry.CATALYTIC_REACTOR_OPTIONS.heater.load.ratedPower) },
        "catalytic_reactor.tank" to { volume(Eln2Chemistry.CATALYTIC_REACTOR_OPTIONS.tankCapacity.roundToInt()) },
        "catalytic_reactor.max_voltage" to {
            short(Eln2Chemistry.CATALYTIC_REACTOR_OPTIONS.heater.load.breakdownPotential)
        },
        "acheson_furnace.power" to { short(Eln2Chemistry.ACHESON_FURNACE_OPTIONS.heater.load.ratedPower) },
        "acheson_furnace.power_at_240" to {
            short(rounded(powerAt(Eln2Chemistry.ACHESON_FURNACE_OPTIONS.heater.load, Quantity(240.0, VOLT)), 1000.0))
        },
        "acheson_furnace.max_voltage" to {
            short(Eln2Chemistry.ACHESON_FURNACE_OPTIONS.heater.load.breakdownPotential)
        },
        "coating_chamber.power" to { short(Eln2ThinFilms.COATING_CHAMBER_OPTIONS.heater.load.ratedPower) },
        "coating_chamber.tank" to { volume(Eln2ThinFilms.COATING_CHAMBER_OPTIONS.tankCapacity.roundToInt()) },
        "coating_chamber.max_voltage" to {
            short(Eln2ThinFilms.COATING_CHAMBER_OPTIONS.heater.load.breakdownPotential)
        },
        "solar.primitive" to { short(Eln2Solar.PHOTOVOLTAIC_PANEL_MODEL.peakPower) },
        "solar.coated" to { short(Eln2Solar.COATED_PHOTOVOLTAIC_PANEL_MODEL.peakPower) },
        "solar.passivated" to { short(Eln2Solar.PASSIVATED_PHOTOVOLTAIC_PANEL_MODEL.peakPower) },
        "solar.potential" to { short(Eln2Solar.PHOTOVOLTAIC_PANEL_MODEL.openCircuitPotential) },
        "hot_press.power" to { short(Eln2Chemistry.HOT_PRESS_OPTIONS.heater.load.ratedPower) },
        "hot_press.max_voltage" to { short(Eln2Chemistry.HOT_PRESS_OPTIONS.heater.load.breakdownPotential) },
        "molten_salt_pot.potential" to { short(Eln2Metallurgy.MOLTEN_SALT_POT_OPTIONS.ratedPotential) },
        "molten_salt_pot.current" to { short(Eln2Metallurgy.MOLTEN_SALT_POT_OPTIONS.ratedCurrent) },
        "molten_salt_pot.power" to { short(Eln2Metallurgy.MOLTEN_SALT_POT_OPTIONS.ratedPower) },
        "molten_salt_pot.holding_potential" to {
            short(Quantity<Potential>(ceil(!Eln2Metallurgy.MOLTEN_SALT_POT_OPTIONS.holdingPotential)))
        },
        "vacuum_arc_furnace.power" to { short(Eln2Metallurgy.VACUUM_ARC_FURNACE_OPTIONS.heater.load.ratedPower) },
        "vacuum_arc_furnace.power_at_240" to {
            val load = Eln2Metallurgy.VACUUM_ARC_FURNACE_OPTIONS.heater.load

            short(rounded(powerAt(load, Quantity(240.0, VOLT)), 1000.0))
        },
        "vacuum_arc_furnace.max_voltage" to {
            short(Eln2Metallurgy.VACUUM_ARC_FURNACE_OPTIONS.heater.load.breakdownPotential)
        },
        "absorption_column.tank" to { volume(Eln2Chemistry.ABSORPTION_COLUMN_CAPACITY.roundToInt()) },
        "fertilizer.power" to { short(Eln2Processing.FERTILIZER_PLANT_OPTIONS.load.ratedPower) },
        "fertilizer.ammonia" to { volume(Eln2Processing.FERTILIZER_PLANT_OPTIONS.ammonia.roundToInt()) },
        "fertilizer.acid" to { volume(Eln2Processing.FERTILIZER_PLANT_OPTIONS.acid.roundToInt()) },
        "fertilizer.count" to { "${Eln2Processing.FERTILIZER_PLANT_OPTIONS.fertilizer}" },
        "sprinkler.area" to { area(Eln2Processing.SPRINKLER_OPTIONS.radius) },
        "harvester.radius" to { blocks(Eln2Kinetic.HARVESTER_OPTIONS.radius) },
        "harvester.turns" to { "${Eln2Kinetic.HARVESTER_OPTIONS.shaftTurnsPerBoomTurn.roundToInt()}" },

        "vehicle.armor_plates" to { Eln2Vehicles.PLATES_PER_ARMOR_SLOT.toString() },
        "vehicle_interface.reach" to { blocks(!Eln2Vehicles.VEHICLE_INTERFACE_OPTIONS.reach) },
        "jumper_pedestal.reach" to { blocks(!Eln2Vehicles.JUMPER_PEDESTAL_OPTIONS.reach) },
        "buggy.generator_potential" to { short(Eln2Vehicles.BUGGY_OPTIONS.vehicle.generator!!.potential) },
        "buggy.generator_power" to { short(Eln2Vehicles.BUGGY_OPTIONS.vehicle.generator!!.ratedPower) },
        "armored_car.generator_potential" to { short(Eln2Vehicles.ARMORED_CAR_OPTIONS.vehicle.generator!!.potential) },
        "armored_car.generator_power" to { short(Eln2Vehicles.ARMORED_CAR_OPTIONS.vehicle.generator!!.ratedPower) },
        "motorbike.engine_power" to { short(Eln2Vehicles.MOTORBIKE_OPTIONS.enginePower) },
        "motorbike.mass" to { mass(Eln2Vehicles.MOTORBIKE_OPTIONS.mass) },
        "motorbike.tank" to { volume(Eln2Vehicles.MOTORBIKE_OPTIONS.vehicle.tankCapacity) },
        "buggy.engine_power" to { short(Eln2Vehicles.BUGGY_OPTIONS.enginePower) },
        "buggy.mass" to { mass(Eln2Vehicles.BUGGY_OPTIONS.mass) },
        "buggy.tank" to { volume(Eln2Vehicles.BUGGY_OPTIONS.vehicle.tankCapacity) },
        "helicopter.hover_power" to { short(Eln2Vehicles.HELICOPTER_OPTIONS.hoverPower) },
        "helicopter.mass" to { mass(Eln2Vehicles.HELICOPTER_OPTIONS.mass) },
        "helicopter.tank" to { volume(Eln2Vehicles.HELICOPTER_OPTIONS.vehicle.tankCapacity) },
        "armored_car.engine_power" to { short(Eln2Vehicles.ARMORED_CAR_OPTIONS.enginePower) },
        "armored_car.mass" to { mass(Eln2Vehicles.ARMORED_CAR_OPTIONS.mass) },
        "armored_car.tank" to { volume(Eln2Vehicles.ARMORED_CAR_OPTIONS.vehicle.tankCapacity) },

        "power_cell.capacity" to { short(Eln2InventoryPower.LEAD_ACID_POWER_CELL_MODEL.energyCapacity) },
        "power_cell.power" to { short(Eln2InventoryPower.LEAD_ACID_POWER_CELL_MODEL.maxPowerOutput) },
        "lithium_cobalt_power_cell.capacity" to {
            short(Eln2InventoryPower.LITHIUM_COBALT_POWER_CELL_MODEL.energyCapacity)
        },
        "lithium_cobalt_power_cell.power" to {
            short(Eln2InventoryPower.LITHIUM_COBALT_POWER_CELL_MODEL.maxPowerOutput)
        },
        "lithium_iron_phosphate_power_cell.capacity" to {
            short(Eln2InventoryPower.LITHIUM_IRON_PHOSPHATE_POWER_CELL_MODEL.energyCapacity)
        },
        "lithium_iron_phosphate_power_cell.power" to {
            short(Eln2InventoryPower.LITHIUM_IRON_PHOSPHATE_POWER_CELL_MODEL.maxPowerOutput)
        },
        "lithium_iron_phosphate_power_cell.input" to {
            short(Eln2InventoryPower.LITHIUM_IRON_PHOSPHATE_POWER_CELL_MODEL.maxPowerInput)
        },
        "voltaic_pile.capacity" to { short(Eln2InventoryPower.VOLTAIC_PILE_MODEL.energyCapacity) },
        "voltaic_pile.power" to { short(Eln2InventoryPower.VOLTAIC_PILE_MODEL.maxPowerOutput) },
        "miners_compass.range" to { blocks(Eln2Tools.MINERS_COMPASS.get().range) },
        "metal_detector.power" to { short(Eln2Tools.METAL_DETECTOR_MODEL.powerDemand) },
        "metal_detector.range" to { blocks(Eln2Tools.METAL_DETECTOR_MODEL.range) },
        "metal_detector.minutes" to {
            minutes(!Eln2InventoryPower.VOLTAIC_PILE_MODEL.energyCapacity / !Eln2Tools.METAL_DETECTOR_MODEL.powerDemand)
        },
        "drill.power" to { short(Eln2Tools.DRILL_MODEL.powerDemand) },
        "chainsaw.max_logs" to { "${Eln2Tools.CHAINSAW_OPTIONS.maximumLogs}" },
        "chainsaw.energy_per_block" to { short(Eln2Tools.CHAINSAW_OPTIONS.energyPerBlock) },
        "flashlight.power" to { short(Eln2Tools.FLASHLIGHT_MODEL.powerDemand) },
        "flashlight.range" to { blocks(Eln2Tools.FLASHLIGHT_MODEL.nominalRange.toDouble()) },

        "oxygen_tank.minutes" to {
            val options = Eln2Tools.OXYGEN_TANK_OPTIONS
            minutes(options.capacity * options.ticksPerMillibucket / TICKS_PER_SECOND)
        },
        "carbide_lamp.carbide_minutes" to {
            minutes(Eln2Tools.CARBIDE_LAMP_OPTIONS.ticksPerCarbide / TICKS_PER_SECOND)
        },
        "carbide_lamp.creosote_minutes" to {
            minutes(Eln2Tools.CARBIDE_LAMP_OPTIONS.ticksPerCreosote / TICKS_PER_SECOND)
        },
        "exoskeleton.speed" to { percent(Eln2Tools.EXOSKELETON_OPTIONS.speedBonus) },
        "exoskeleton.walking_power" to { short(Eln2Tools.EXOSKELETON_OPTIONS.walkingPower) },
        "exoskeleton.sprinting_power" to { short(Eln2Tools.EXOSKELETON_OPTIONS.sprintingPower) },

        "tesla_coil.power" to { short(Eln2PowerDevices.TESLA_COIL_OPTIONS.charge.load.ratedPower) },
        "tesla_coil.reach" to { blocks(Eln2PowerDevices.TESLA_COIL_OPTIONS.reach) },
        "transporter.base_energy" to { short(Eln2PowerDevices.TRANSPORTER_OPTIONS.baseEnergy) },
        "transporter.receiver_energy" to { short(Eln2PowerDevices.TRANSPORTER_OPTIONS.receptionEnergy) },

        "coilgun.energy_per_shot" to { short(Eln2Tools.ELECTRIC_COILGUN_OPTIONS.shotEnergy) },
        "coilgun.charging_power" to { short(Eln2Tools.ELECTRIC_COILGUN_OPTIONS.chargingPower) },
        "railgun.charging_power" to { short(Eln2Tools.ELECTRIC_RAILGUN_OPTIONS.chargingPower) },
        "coilgun.flat_range" to { blocks(!Eln2Tools.ELECTRIC_COILGUN_OPTIONS.ballistics.flatDistance) },
        "coilgun.piercing" to { "${Eln2Tools.ELECTRIC_COILGUN_OPTIONS.ballistics.maximumTargets}" },
        "target.plate" to { short(Eln2Tools.PLATE_OPTIONS.thickness) },
        "target.maximum_plates" to { "${Eln2Tools.BALLISTIC_TEST_TARGET_OPTIONS.maximumPlates}" },
        "plate.steel.strength" to { plateStrength(ArmorMaterial.Steel) },
        "plate.steel.mass" to { pairOfPlatesMass(ArmorMaterial.Steel) },
        "plate.titanium.strength" to { plateStrength(ArmorMaterial.Titanium) },
        "plate.titanium.mass" to { pairOfPlatesMass(ArmorMaterial.Titanium) },
        "plate.iron.strength" to { plateStrength(ArmorMaterial.Iron) },
        "plate.iron.mass" to { pairOfPlatesMass(ArmorMaterial.Iron) },
        "plate.aluminium.strength" to { plateStrength(ArmorMaterial.Aluminium) },
        "plate.aluminium.mass" to { pairOfPlatesMass(ArmorMaterial.Aluminium) },
        "plate.boron_carbide.strength" to { plateStrength(ArmorMaterial.BoronCarbide) },
        "plate.boron_carbide.mass" to { pairOfPlatesMass(ArmorMaterial.BoronCarbide) },
        "plate.silicon_carbide.strength" to { plateStrength(ArmorMaterial.SiliconCarbide) },
        "plate.silicon_carbide.mass" to { pairOfPlatesMass(ArmorMaterial.SiliconCarbide) },
        "plate.alumina.strength" to { plateStrength(ArmorMaterial.Alumina) },
        "plate.alumina.mass" to { pairOfPlatesMass(ArmorMaterial.Alumina) },
        "automatic_rifle.capacity" to { "${Eln2Firearms.AUTOMATIC_RIFLE.get().firearm.capacity}" },
        "automatic_rifle.rate" to {
            "${(TICKS_PER_SECOND / Eln2Firearms.AUTOMATIC_RIFLE.get().options.cooldownTicks).roundToInt()}"
        },
        "sniper_rifle.capacity" to { "${Eln2Firearms.SNIPER_RIFLE.get().firearm.capacity}" },
        "gun_turret.range" to { blocks(!Eln2Firearms.GUN_TURRET_OPTIONS.range) },
        "gun.hearing" to { hearingDistance(suppressed = false) },
        "gun.suppressed_hearing" to { hearingDistance(suppressed = true) },
        "rifle_cartridge.penetration" to { penetration(Eln2Firearms.RIFLE_CARTRIDGE.get()) },
        "rifle_cartridge.speed" to { muzzleSpeed(Eln2Firearms.RIFLE_CARTRIDGE.get()) },
        "subsonic_rifle_cartridge.penetration" to { penetration(Eln2Firearms.SUBSONIC_RIFLE_CARTRIDGE.get()) },
        "subsonic_rifle_cartridge.speed" to { muzzleSpeed(Eln2Firearms.SUBSONIC_RIFLE_CARTRIDGE.get()) },
        "armor_piercing_rifle_cartridge.penetration" to {
            penetration(Eln2Firearms.ARMOR_PIERCING_RIFLE_CARTRIDGE.get())
        },
        "armor_piercing_rifle_cartridge.speed" to { muzzleSpeed(Eln2Firearms.ARMOR_PIERCING_RIFLE_CARTRIDGE.get()) },
        "heavy_cartridge.penetration" to { penetration(Eln2Firearms.HEAVY_CARTRIDGE.get()) },
        "heavy_cartridge.speed" to { muzzleSpeed(Eln2Firearms.HEAVY_CARTRIDGE.get()) },
        "armor_piercing_heavy_cartridge.penetration" to {
            penetration(Eln2Firearms.ARMOR_PIERCING_HEAVY_CARTRIDGE.get())
        },
        "armor_piercing_heavy_cartridge.speed" to { muzzleSpeed(Eln2Firearms.ARMOR_PIERCING_HEAVY_CARTRIDGE.get()) },
        "depleted_uranium_cartridge.penetration" to { penetration(Eln2Firearms.DEPLETED_URANIUM_CARTRIDGE.get()) },
        "depleted_uranium_cartridge.speed" to { muzzleSpeed(Eln2Firearms.DEPLETED_URANIUM_CARTRIDGE.get()) },
        "rifle_cartridge.drops" to { drops(Eln2Firearms.RIFLE_CARTRIDGE.get()) },
        "subsonic_rifle_cartridge.drops" to { drops(Eln2Firearms.SUBSONIC_RIFLE_CARTRIDGE.get()) },
        "heavy_cartridge.drops" to { drops(Eln2Firearms.HEAVY_CARTRIDGE.get()) },
        "rangefinder.range" to {
            blocks(!checkNotNull(Eln2Tools.RANGEFINDER.get().attachment.rangefinder).maximumDistance)
        },
        "railgun.energy_per_shot" to { short(Eln2Tools.ELECTRIC_RAILGUN_OPTIONS.shotEnergy) },
        "railgun.piercing" to { "${Eln2Tools.ELECTRIC_RAILGUN_OPTIONS.ballistics.maximumTargets}" }
    )

    val keys: Set<String> get() = values.keys

    fun isKnown(placeholder: String) = TEMPERATURE.matches(placeholder) || placeholder in values

    fun placeholdersIn(text: String) = PLACEHOLDER.findAll(text).map { it.groupValues[1] }.toList()

    fun resolve(text: String): String {
        if (!text.contains('{')) {
            return text
        }

        return PLACEHOLDER.replace(text) { Regex.escapeReplacement(evaluate(it.groupValues[1])) }
    }

    fun strip(text: String) = PLACEHOLDER.replace(text, "")

    fun temperature(quantity: Quantity<Temperature>): String {
        val override = Eln2Config.clientConfig.getScaleOverride(Temperature::class.java)
            ?: return "${(!quantity).roundToInt()} K"

        val symbol = override.annotations.filterIsInstance<ScaleClassifier>().firstOrNull()?.symbol
            ?: return Eln2Config.clientConfig.classifyWithOverride(quantity)

        return "${override.call().scale.map(!quantity).roundToInt()} $symbol"
    }

    private fun evaluate(placeholder: String): String {
        val fixedTemperature = TEMPERATURE.matchEntire(placeholder)

        if (fixedTemperature != null) {
            val (value, unit) = fixedTemperature.destructured
            val scale = if (unit == "C") {
                CELSIUS
            }
            else {
                KELVIN
            }

            return temperature(Quantity(value.toDouble(), scale))
        }

        val provider = values[placeholder]

        if (provider == null) {
            LOG.warn("The handbook refers to the unknown value {}", placeholder)
            return MISSING_VALUE
        }

        return try {
            provider()
        }
        catch (exception: Exception) {
            LOG.error("Failed to look up the handbook value {}", placeholder, exception)
            MISSING_VALUE
        }
    }

    private inline fun <reified T> short(quantity: Quantity<T>) = quantity.classify().replace(TRAILING_ZERO, "")

    private fun steadyPower(options: ResistanceHeaterOptions): Quantity<Power> {
        val rise = !options.breakdownTemperature - !Quantity(ROOM_TEMPERATURE, CELSIUS)

        return rounded(Quantity(!options.leakage.conductance * rise, WATT), 100.0)
    }

    private fun <T> rounded(quantity: Quantity<T>, step: Double) =
        Quantity<T>((!quantity / step).roundToInt() * step)

    fun rpm(quantity: Quantity<AngularVelocity>) = !quantity * SECONDS_PER_MINUTE / (2.0 * PI)

    private fun speed(quantity: Quantity<AngularVelocity>) = "${rpm(quantity).roundToInt()} RPM"

    private fun burstEnergy(options: FlywheelOptions) =
        short(Quantity(0.5 * !options.inertia * !options.burstAngularVelocity * !options.burstAngularVelocity, JOULE))

    private fun compressorPower(options: GasCompressorOptions): String {
        val power = !options.fullPower(50.0)

        return short(Quantity((power / 100.0).roundToInt() * 100.0, WATT))
    }

    private fun stationFlow(flow: Double) = "%.0f mB/s".format(flow)

    private fun buckets(capacity: Double) = "${(capacity / MILLIBUCKETS_PER_BUCKET).toInt()}"

    private fun mass(quantity: Quantity<Mass>) = "${(!quantity).roundToInt()} kg"

    private fun penetration(cartridge: CartridgeItem) =
        "${millimeters(cartridge.ballistics.penetration)} of steel"

    private fun drops(cartridge: CartridgeItem) = listOf(100.0, 200.0, 300.0).joinToString(", ") {
        String.format(Locale.ROOT, "%.1f", it * tan(FireControl.findElevation(cartridge.ballistics, it)))
    }

    private fun muzzleSpeed(cartridge: CartridgeItem) = cartridge.ballistics.muzzleSpeed.classify()

    private fun hearingDistance(suppressed: Boolean): String {
        val report = Eln2Firearms.AUTOMATIC_RIFLE.get().options.sounds.findReport(suppressed)

        return blocks(GunNoise.findHearingDistance(report))
    }

    private fun plateStrength(material: ArmorMaterial) =
        "${millimeters(Quantity(!Eln2Tools.PLATE_OPTIONS.thickness * material.steelFactor, METER))} of steel"

    private fun pairOfPlatesMass(material: ArmorMaterial): String {
        val kind = Eln2Tools.PLATE_OPTIONS.kinds.first { it.material == material }

        return String.format(Locale.ROOT, "%.1f kg", 2.0 * !Eln2Tools.PLATE_CARRIER_OPTIONS.massOf(kind))
    }

    private fun volume(milliBuckets: Int) = String.format(Locale.ROOT, "%,d mB", milliBuckets)

    private fun flow(milliBucketsPerSecond: Double) = "${milliBucketsPerSecond.roundToInt()} mB/s"

    private fun gasRate(options: AirMachineOptions, product: Int) = flow(options.rate(options.products[product]))

    private fun powerAt(load: RemoteControlledLoadOptions, potential: Quantity<Potential>) = minOf(
        load.ratedPower,
        Quantity(!potential * !potential / !load.minEquivalentResistance, WATT)
    )

    private fun potential(volts: Double) = "${volts.roundToInt()} V"

    private fun cableCurrent(cable: GridRegistryItem) = short(rounded(cable.material.ratedCurrent, 10.0))

    private fun cableResistance(cable: GridRegistryItem) =
        "%.2f ohms".format(Locale.ROOT, cable.material.resistancePerMeter * METERS_PER_KILOMETER)

    private fun percent(fraction: Double) = "${(fraction * 100.0).roundToInt()}%"

    private fun minutes(seconds: Double) = "${(seconds / SECONDS_PER_MINUTE).toInt()} minutes"

    private fun area(radius: Int) = "${2 * radius + 1}x${2 * radius + 1} blocks"

    private fun blocks(distance: Double) = "${distance.toString().removeSuffix(".0")} blocks"
}
