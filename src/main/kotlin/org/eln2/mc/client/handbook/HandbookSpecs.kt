package org.eln2.mc.client.handbook

import org.ageseries.libage.data.AMPERE
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.KILO
import org.ageseries.libage.data.NEWTON_METER
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.REVOLUTION_PER_SECOND
import org.ageseries.libage.data.Temperature
import org.ageseries.libage.data.VOLT
import org.ageseries.libage.data.WATT
import org.ageseries.libage.data.WATT_HOUR
import org.ageseries.libage.data.classify
import org.eln2.mc.Eln2Config
import org.eln2.mc.common.content.processing.LeadChamberBlockEntity
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2InventoryPower
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.content.processing.HydrogenReductionFurnaceBlockEntity
import kotlin.math.PI
import kotlin.math.roundToInt

object HandbookSpecs {
    private const val TICKS_PER_SECOND = 20.0

    private fun temp(quantity: Quantity<Temperature>): String {
        return Eln2Config.clientConfig.classifyWithOverride(quantity)
    }

    private fun rpm(radPerSec: Double): String {
        val value = (radPerSec * 60.0 / (2.0 * PI)).roundToInt()
        return "$value RPM"
    }

    private fun revPerSec(radPerSec: Double): String {
        val value = radPerSec / (2.0 * PI)
        return "%.1f rev/s (%s)".format(value, rpm(radPerSec))
    }

    private val providers: Map<String, () -> List<HandbookSpecRow>> = mapOf(
        "power_sources" to {
            val diesel = Eln2Petroleum.DIESEL_ENGINE_OPTIONS
            val turbine = Eln2SteamTurbine.STEAM_TURBINE_MODEL

            listOf(
                HandbookSpecRow("Hand Crank", "~180 W", "Manual, works anywhere"),
                HandbookSpecRow("Water Wheel", "Up to ~2 kW", "High torque, very slow shaft"),
                HandbookSpecRow("Wind Turbine", "Weather-dependent", "Peaks during storms"),
                HandbookSpecRow("Stirling Engine", "Heat-driven", "Runs directly off a burner"),
                HandbookSpecRow(
                    "Diesel Engine",
                    "~40 kW",
                    "Governed at ${rpm(!diesel.governedAngularVelocity)}"
                ),
                HandbookSpecRow(
                    "Steam Turbine",
                    "Up to ~200 kW",
                    "Best speed ${rpm(!turbine.ratedAngularVelocity)}"
                )
            )
        },

        "flywheels" to {
            val ironBurst = 50.0 * 2.0 * PI
            val steelBurst = 95.0 * 2.0 * PI
            val inertia = 0.5 * 1000.0 * 0.44 * 0.44
            val ironEnergy = Quantity(0.5 * inertia * ironBurst * ironBurst, JOULE)
            val steelEnergy = Quantity(0.5 * inertia * steelBurst * steelBurst, JOULE)

            listOf(
                HandbookSpecRow("Rotor Mass", "1000 kg", "Same moment of inertia for both"),
                HandbookSpecRow("Iron Burst Speed", "50 rev/s (3000 RPM)", "Max stored: ${ironEnergy.classify()}"),
                HandbookSpecRow("Steel Burst Speed", "95 rev/s (5700 RPM)", "Max stored: ${steelEnergy.classify()}"),
                HandbookSpecRow("Steel Advantage", "3.6x energy", "Safe up to much faster shafts"),
                HandbookSpecRow("Max Shaft Torque", Quantity(6000.0, NEWTON_METER).classify(), "Inline front/back shaft")
            )
        },

        "renewables" to {
            val wheel = Eln2Kinetic.WATER_WHEEL_OPTIONS

            listOf(
                HandbookSpecRow("Hand Crank", "~180 W peak", "Front shaft output"),
                HandbookSpecRow("Water Wheel Max Torque", wheel.maxWaterTorque.classify(), "Strong but slow"),
                HandbookSpecRow("Water Wheel Burst", revPerSec(!wheel.breakdownAngularVelocity), "Gear up with gearboxes"),
                HandbookSpecRow("Water Wheel Radius", wheel.paddleRadius.classify(), "Use falling or flowing water"),
                HandbookSpecRow("Wind Turbine", "Height & weather", "Clear space around blades")
            )
        },

        "motors_and_alternator" to {
            val alternator = Eln2Kinetic.ALTERNATOR_OPTIONS
            val motor = Eln2Kinetic.VARIABLE_SPEED_MOTOR_OPTIONS

            listOf(
                HandbookSpecRow("Alternator Default Voltage", alternator.defaultPotential.classify(), "Adjustable up to ${alternator.maxPotential.classify()}"),
                HandbookSpecRow("Alternator Max Current", alternator.maxCurrent.classify(), "Carries full 40 kW diesel output"),
                HandbookSpecRow("Alternator Thermal Limit", temp(alternator.breakdownTemperature), "Add radiators and fan"),
                HandbookSpecRow("Variable-Speed Motor Power", motor.load.ratedPower.classify(), "600 V max input"),
                HandbookSpecRow("Variable-Speed Motor Torque", motor.maxTorque.classify(), "Default ${rpm(!motor.defaultAngularVelocity)}"),
                HandbookSpecRow("Variable-Speed Derate / Stop", "${temp(motor.deratingTemperature)} / ${temp(motor.shutdownTemperature)}", "Melts at ${temp(motor.breakdownTemperature)}")
            )
        },

        "fuses" to {
            listOf(
                HandbookSpecRow("Tin Fuses", "1 A / 5 A", "Low-power circuits and lighting"),
                HandbookSpecRow("Lead Fuses", "10 A / 25 A", "Small workshop branch circuits"),
                HandbookSpecRow("Bronze Fuse", "50 A", "Medium 240 V feeds (up to ~12 kW)"),
                HandbookSpecRow("Copper Fuses", "100 A / 150 A", "Heavy 240 V trunks (up to ~36 kW)"),
                HandbookSpecRow("Voltage Rule", "I = P / V", "Double voltage halves current")
            )
        },

        "batteries_and_solar" to {
            listOf(
                HandbookSpecRow("Lead-Acid Battery (Part)", "12 V, ${Quantity(840.0, WATT_HOUR).classify()}", "Max 100 A, 23 mOhm internal"),
                HandbookSpecRow("Micro-Grid Battery (Spec)", "12 V, ${Quantity(80.0, WATT_HOUR).classify()}", "Max 10 A, compact substrate"),
                HandbookSpecRow("Photovoltaic Panel", "${Quantity(32.0, VOLT).classify()} open-circuit", "1 m^2 active sunlight area"),
                HandbookSpecRow("DC-DC Converter (Spec)", "Up to 800 W", "Steps voltage up or down"),
                HandbookSpecRow("Primitive DC-DC Converter", "Block-scale", "Set output ratio with screwdriver")
            )
        },

        "burners" to {
            val fuel = Eln2HeatGenerators.FUEL_BURNER_OPTIONS

            listOf(
                HandbookSpecRow("Fuel Burner Rated Power", fuel.ratedPower.classify(), "Flame temp ${temp(fuel.flameTemperature)}"),
                HandbookSpecRow("Thermostat Range", "${temp(fuel.minSetpoint)} - ${temp(fuel.maxSetpoint)}", "Default ${temp(fuel.defaultSetpoint)}"),
                HandbookSpecRow("Fuel Burner Tank", "${fuel.tankCapacity} mB", "Accepts fuel gas, oil, tar, etc."),
                HandbookSpecRow("Fuel Burner Melt Temp", temp(fuel.breakdownTemperature), "Controlled by signal or thermostat"),
                HandbookSpecRow("Primitive / Adv. Coal Burner", "Solid coal & coke", "Airflow controlled via door or signal")
            )
        },

        "cooling_fan" to {
            val fan = Eln2PowerDevices.COOLING_FAN_OPTIONS

            listOf(
                HandbookSpecRow("Rated Power", fan.load.ratedPower.classify(), "240 V nominal, ${fan.load.breakdownPotential.classify()} max"),
                HandbookSpecRow("Cooling Factor", "${fan.coolingFactor.roundToInt()}x heat loss", "Boosts radiators and hot machines"),
                HandbookSpecRow("Cooling Reach", "${fan.coolingReach} blocks", "Air push reaches ${fan.reach} blocks"),
                HandbookSpecRow("Spin-Up Time", fan.spinUpTime.classify(), "Signal controls speed (0-100 V)")
            )
        },

        "stirling_engine" to {
            val stirling = Eln2Kinetic.STIRLING_ENGINE_OPTIONS

            listOf(
                HandbookSpecRow("Min Temp Difference", "${stirling.minDifference.roundToInt()} K", "Between hot and cold thermal ports"),
                HandbookSpecRow("Max Thermal Temp", temp(stirling.breakdownTemperature), "Do not overheat hot side"),
                HandbookSpecRow("Max Shaft Speed", revPerSec(!stirling.breakdownAngularVelocity), "Max torque ${stirling.maxTorque.classify()}"),
                HandbookSpecRow("Relative Efficiency", "${(stirling.relativeEfficiency * 100.0).roundToInt()}% of Carnot", "Cool the cold side for more power")
            )
        },

        "pressure_boiler" to {
            val boiler = Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS

            listOf(
                HandbookSpecRow("Working Pressure", boiler.workingPressure.classify(), "Produces high-pressure steam"),
                HandbookSpecRow("Water / Steam Tanks", "${boiler.waterCapacity.roundToInt()} mB / ${boiler.steamCapacity.roundToInt()} mB", "Keep fill above ${(boiler.coveredFill * 100).roundToInt()}%"),
                HandbookSpecRow("Safety Valve Opens", "${temp(boiler.safetyValveTemperature)} - ${temp(boiler.safetyValveOpenTemperature)}", "Vents excess steam automatically"),
                HandbookSpecRow("Tube Softening Temp", temp(boiler.softeningTemperature), "Tubes weaken above this point"),
                HandbookSpecRow("Thermal Shock Temp", temp(boiler.shockTemperature), "Cold water bursts glowing tubes"),
                HandbookSpecRow("Tube Melting / Burst", "${temp(boiler.meltingTemperature)} / ${boiler.burstPressure.classify()}", "Blast radius up to ${boiler.maxBlastRadius.roundToInt()} blocks")
            )
        },

        "steam_turbine" to {
            val model = Eln2SteamTurbine.STEAM_TURBINE_MODEL

            listOf(
                HandbookSpecRow("Best Speed (Peak Power)", revPerSec(!model.ratedAngularVelocity), "Up to ~200 kW with 8 fuel burners"),
                HandbookSpecRow("Max Steam Flow", "${model.maxFlowRate.roundToInt()} mB/s", "High-pressure steam in at West bottom"),
                HandbookSpecRow("Standstill Torque", model.maxTorque.classify(), "Drops linearly to 0 at 2x best speed"),
                HandbookSpecRow("Governor Band", "${rpm(!model.governorOpenAngularVelocity)} - ${rpm(!model.governorClosedAngularVelocity)}", "Throttles inlet to stop runaway"),
                HandbookSpecRow("Condenser Cooling Band", "${temp(model.regulatorOpenTemperature)} - ${temp(model.regulatorClosedTemperature)}", "Needs cooling water + radiators"),
                HandbookSpecRow("Breakdown Limits", "${revPerSec(!model.breakdownAngularVelocity)} / ${temp(model.breakdownTemperature)}", "Explosion radius ${model.breakdownExplosionRadius} blocks")
            )
        },

        "pipes" to {
            listOf(
                HandbookSpecRow("Pipe Pull Rate (Liquid)", "20 mB/s (1 mB/tick)", "Per connected input face"),
                HandbookSpecRow("Pipe Pull Rate (Gas)", "2000 mB/s (100 mB/tick)", "Per connected input face"),
                HandbookSpecRow("Machine Push Rate", "Unlimited", "Pumps push without pipe cap"),
                HandbookSpecRow("Valves", "Extraction / Insertion", "Install directly on pipe faces")
            )
        },

        "centrifugal_pump" to {
            val pump = Eln2Kinetic.CENTRIFUGAL_PUMP_OPTIONS

            listOf(
                HandbookSpecRow("Rated Speed", revPerSec(!pump.ratedAngularVelocity), "Front shaft input"),
                HandbookSpecRow("Rated Flow", "${pump.ratedFlow.roundToInt()} mB/tick", "${(pump.ratedFlow * TICKS_PER_SECOND).roundToInt()} mB/s water"),
                HandbookSpecRow("Rated Head / Lift", "${pump.ratedHead.classify()} / ${pump.maxSuctionLift} blocks", "Hose drops down to water below"),
                HandbookSpecRow("Internal Tank", "${pump.tankCapacity.roundToInt()} mB", "Max speed ${revPerSec(!pump.breakdownAngularVelocity)}")
            )
        },

        "crucible_furnace" to {
            val crucible = Eln2Processing.CRUCIBLE_FURNACE_OPTIONS

            listOf(
                HandbookSpecRow("Working Temperature", temp(crucible.workingTemperature), "Peak blast ${temp(crucible.blastTemperature)}"),
                HandbookSpecRow("Blower Shaft Speed", revPerSec(!crucible.ratedAngularVelocity), "Even a hand crank gets it hot"),
                HandbookSpecRow("Blower Torque", crucible.blowerTorque.classify(), "Front kinetic port"),
                HandbookSpecRow("Early Steel Recipe", "4 Iron + 2 Coke -> 2 Steel", "Half the iron burns off as slag")
            )
        },

        "heavy_assembly_station" to {
            val welder = Eln2Processing.HEAVY_ASSEMBLY_STATION_OPTIONS

            listOf(
                HandbookSpecRow("Rated Power", welder.load.ratedPower.classify(), "240 V nominal, ${welder.load.breakdownPotential.classify()} max"),
                HandbookSpecRow("Energy per Welding Rod", welder.energyPerRod.classify(), "Welding rods are consumed"),
                HandbookSpecRow("Electrical Ports", "Left (+) / Right (-)", "Control signal on Back")
            )
        },

        "arc_furnace" to {
            val arc = Eln2Processing.ARC_FURNACE_OPTIONS

            listOf(
                HandbookSpecRow("Rated Power", arc.load.ratedPower.classify(), "240 V nominal, ${arc.load.breakdownPotential.classify()} max"),
                HandbookSpecRow("Working Temperature", temp(arc.workingTemperature), "Melts steel, silicon, and carbide"),
                HandbookSpecRow("Graphite Electrodes", "3 required", "Life: ${arc.electrodeLife.classify()} each"),
                HandbookSpecRow("Steel / Ore Yield", "8 Iron + 1 Coke -> 8 Steel", "8 Ore -> 12 Ingots (1.5x)")
            )
        },

        "diamond_press" to {
            val press = Eln2Processing.DIAMOND_PRESS_OPTIONS

            listOf(
                HandbookSpecRow("Input & Time", "${press.cokePerDiamond} Coke -> 1 Diamond", "Pressing time: ${press.pressingTime.classify()}"),
                HandbookSpecRow("Working Pressure", press.workingPressure.classify(), "Relief valve at ${press.reliefPressure.classify()}"),
                HandbookSpecRow("Working Temperature", temp(press.workingTemperature), "Regulated around ${temp(press.regulatedTemperature)}"),
                HandbookSpecRow("Heater Power", press.load.ratedPower.classify(), "240 V nominal"),
                HandbookSpecRow("Min Shaft Speed & Torque", "${revPerSec(!press.minimumAngularVelocity)}", "Up to ${press.ratedTorque.classify()} load")
            )
        },

        "lead_chamber" to {
            val rate = LeadChamberBlockEntity.LeadChamberSimulation.MAX_REACTION_RATE_MB_PER_TICK * TICKS_PER_SECOND * 60.0
            val catalyst = (LeadChamberBlockEntity.LeadChamberSimulation.MAX_CATALYST_FRACTION * 100.0).roundToInt()

            listOf(
                HandbookSpecRow("Reaction", "SO2 + Steam -> Dilute H2SO4", "Needs NO2 catalyst gas"),
                HandbookSpecRow("Max Rate per Block", "%.1f mB/min".format(rate), "Build larger chambers for more"),
                HandbookSpecRow("Optimal Catalyst Share", "$catalyst% NO2", "Catalyst is not consumed")
            )
        },

        "stirred_reactor" to {
            val reactor = Eln2Processing.STIRRED_REACTOR_OPTIONS

            listOf(
                HandbookSpecRow("Rated Stirring Speed", revPerSec(!reactor.ratedAngularVelocity), "Needs ${(reactor.minimumStirring * 100).roundToInt()}% min speed"),
                HandbookSpecRow("Stirring Torque", reactor.stirringTorque.classify(), "Front kinetic shaft"),
                HandbookSpecRow("Thermal Ports", "Left and Right sides", "Max safe temp ${temp(reactor.breakdownTemperature)}"),
                HandbookSpecRow("Fluid Capacity", "${reactor.tankCapacity} mB", "Mixes fluids, solids, and catalysts")
            )
        },

        "hydrogen_reduction" to {
            val flow = HydrogenReductionFurnaceBlockEntity.HYDROGEN_FLOW_RATE * TICKS_PER_SECOND

            listOf(
                HandbookSpecRow("Hydrogen Flow Rate", "%.0f mB/s".format(flow), "Pipe H2 from electrolysis"),
                HandbookSpecRow("Primary Use", "Tungsten Trioxide -> Filament", "Key early step before vacuum tubes"),
                HandbookSpecRow("Heating", "Electric (240 V)", "Works faster at optimal temperature")
            )
        },

        "oil_drilling" to {
            val pumpjack = Eln2Petroleum.PUMPJACK_OPTIONS
            val wellhead = Eln2Petroleum.GAS_WELLHEAD_OPTIONS
            val flare = Eln2Petroleum.FLARE_STACK_OPTIONS

            listOf(
                HandbookSpecRow("Pumpjack Stroke Output", "${pumpjack.strokeVolume.roundToInt()} mB Oil + ${(pumpjack.strokeVolume * pumpjack.gasPerOil).roundToInt()} mB CH4", "${pumpjack.shaftTurnsPerStroke} shaft turns per stroke"),
                HandbookSpecRow("Drilling Torque", pumpjack.drillingTorque.classify(), "Feed Well Casings until rock reached"),
                HandbookSpecRow("Gas Wellhead Flow", "Up to ${wellhead.maxFlowRate.roundToInt()} mB/s CH4", "Self-pressurized after drilling"),
                HandbookSpecRow("Flare Stack Capacity", "Full flame at ${flare.fullFlamePower.classify()}", "Burns excess gas so pumpjack stays running")
            )
        },

        "fractionating_column" to {
            val frac = Eln2Processing.FRACTIONATION_OPTIONS

            listOf(
                HandbookSpecRow("Column Layout", "Base + 3 to ${frac.maxTrays} Trays + Condenser", "More trays = more cuts and higher speed"),
                HandbookSpecRow("Base & Condenser Tanks", "${frac.baseTankCapacity.roundToInt()} mB / ${frac.productTankCapacity.roundToInt()} mB", "Gas headspace ${frac.gasTankCapacity.roundToInt()} mB"),
                HandbookSpecRow("Bypass / Melt Temp", "${temp(frac.bypassTemperature)} / ${temp(frac.breakdownTemperature)}", "Heat base with Fuel Burner, cool top with Fan"),
                HandbookSpecRow("Crude Cuts (Top to Bottom)", "Gas, Naphtha, Kerosene, Diesel, Lube, Bitumen", "Top gas must always have an outlet")
            )
        },

        "diesel_engine" to {
            val diesel = Eln2Petroleum.DIESEL_ENGINE_OPTIONS

            listOf(
                HandbookSpecRow("Output Power", "~40 kW", "Peak torque ${diesel.peakTorque.classify()} at ${rpm(!diesel.peakTorqueAngularVelocity)}"),
                HandbookSpecRow("Crank / Idle Speed", "${rpm(!diesel.ignitionAngularVelocity)} / ${rpm(!diesel.idleAngularVelocity)}", "Spin shaft above crank speed to start"),
                HandbookSpecRow("Governed / Cutoff", "${rpm(!diesel.governedAngularVelocity)} / ${rpm(!diesel.cutoffAngularVelocity)}", "Matches Alternator operating speed"),
                HandbookSpecRow("Cooling Limit", "Derates ${temp(diesel.regulatorOpenTemperature)} - ${temp(diesel.regulatorClosedTemperature)}", "Breaks at ${temp(diesel.breakdownTemperature)}"),
                HandbookSpecRow("Fuel Tank", "${diesel.tankCapacity} mB Diesel", "Fuel port at rear; throttle signal on right")
            )
        },

        "steam_cracker" to {
            val cracker = Eln2Processing.STEAM_CRACKER_OPTIONS

            listOf(
                HandbookSpecRow("Operating Temp", "~830 C (~1100 K)", "Heat from Left/Right with Fuel Burner"),
                HandbookSpecRow("Breakdown Temp", temp(cracker.breakdownTemperature), "Do not exceed coil limit"),
                HandbookSpecRow("Tank Capacity", "${cracker.tankCapacity} mB", "Feedstock + Steam in -> Cracked products out")
            )
        },

        "controlled_atmosphere_furnace" to {
            val furnace = Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_OPTIONS

            listOf(
                HandbookSpecRow("Heater Power", furnace.heater.load.ratedPower.classify(), "240 V nominal, ${furnace.heater.load.breakdownPotential.classify()} max"),
                HandbookSpecRow("Gas Tank Capacity", "${furnace.tankCapacity} mB", "Feeds trichlorosilane + H2, returns HCl"),
                HandbookSpecRow("Ports", "Left (+), Right (-), Front (Signal)", "Pipes connect for gas supply and return")
            )
        },

        "crystal_puller" to {
            val puller = Eln2Processing.CRYSTAL_PULLER_OPTIONS

            listOf(
                HandbookSpecRow("Max Heater Power", puller.heater.load.ratedPower.classify(), "Draws ~7 kW steady during pull"),
                HandbookSpecRow("Pull Duration", "~2 minutes continuous", "Produces 1 Silicon Boule per run"),
                HandbookSpecRow("Power Outage Limit", "2 seconds max", "Back up with a battery or dedicated feed")
            )
        },

        "belts_and_elevators" to {
            val belt = Eln2Kinetic.CONVEYOR_BELT_OPTIONS
            val elevator = Eln2Kinetic.BUCKET_ELEVATOR_OPTIONS
            val collector = Eln2PowerDevices.SUCTION_COLLECTOR_OPTIONS

            listOf(
                HandbookSpecRow("Conveyor Belt Travel", "${belt.travelPerRevolution.classify()} per shaft turn", "Adjacent belts share rotation automatically"),
                HandbookSpecRow("Bucket Elevator Max Height", "${elevator.maxHeight} blocks", "Extend with Bucket Elevator Frames"),
                HandbookSpecRow("Suction Collector", "${collector.load.ratedPower.classify()}, ${collector.reach.roundToInt()}-block reach", "Pulls loose items off the ground")
            )
        },

        "assembler" to {
            val assembler = Eln2Processing.ASSEMBLER_OPTIONS

            listOf(
                HandbookSpecRow("Rated Power", assembler.load.ratedPower.classify(), "240 V nominal, ${assembler.load.breakdownPotential.classify()} max"),
                HandbookSpecRow("Energy per Craft", assembler.energyPerProduct.classify(), "Press Set after laying out a crafting recipe"),
                HandbookSpecRow("Automation", "Conveyor belt compatible", "Feeds parts in and outputs crafted items")
            )
        },

        "mining_rig" to {
            val rig = Eln2Processing.MINING_RIG_OPTIONS

            listOf(
                HandbookSpecRow("Rated Power", rig.load.ratedPower.classify(), "240 V nominal, ${rig.load.breakdownPotential.classify()} max"),
                HandbookSpecRow("Mining Radius", "${rig.radius} blocks around shaft", "Drills down, then extracts surrounding ores"),
                HandbookSpecRow("Energy per Block", "${rig.baseEnergy.classify()} + hardness & depth", "Retraction costs ${rig.retractionEnergy.classify()}/block")
            )
        },

        "farming" to {
            val plant = Eln2Processing.FERTILIZER_PLANT_OPTIONS
            val sprinkler = Eln2Processing.SPRINKLER_OPTIONS
            val harvester = Eln2Kinetic.HARVESTER_OPTIONS

            listOf(
                HandbookSpecRow("Fertilizer Plant", "${plant.hydrogen} mB H2 + ${plant.acid} mB Acid -> ${plant.fertilizer} Fertilizer", "${plant.load.ratedPower.classify()} (${plant.energy.classify()}/batch)"),
                HandbookSpecRow("Sprinkler Coverage", "${sprinkler.radius * 2 + 1}x${sprinkler.radius * 2 + 1} blocks", "3x crop growth with fertilizer (${sprinkler.waterPerCycle} mB/s water)"),
                HandbookSpecRow("Harvester Radius", "${harvester.radius} blocks", "${harvester.shaftTurnsPerBoomTurn.roundToInt()} shaft turns per boom turn; outputs right")
            )
        },

        "buggy" to {
            val buggy = Eln2Vehicles.BUGGY_OPTIONS

            listOf(
                HandbookSpecRow("Seats & Cargo", "2 seats + trunk", "Passenger can shoot from the buggy"),
                HandbookSpecRow("Engine Power & Mass", "${buggy.enginePower.classify()} / ${buggy.mass.classify()}", "Fast acceleration on asphalt"),
                HandbookSpecRow("Fuel Tank", "${buggy.vehicle.tankCapacity} mB Diesel", "Use diesel bucket on any side"),
                HandbookSpecRow("Headlights", "2 lamps, ${buggy.vehicle.headlights.range.roundToInt()} m range", "Toggle from driver dashboard"),
                HandbookSpecRow("Armor", "Open frame", "Bullets pass through gaps; wrench + steel plates repair")
            )
        },

        "armored_car" to {
            val car = Eln2Vehicles.ARMORED_CAR_OPTIONS

            listOf(
                HandbookSpecRow("Seats", "4 enclosed seats", "Occupants cannot shoot out"),
                HandbookSpecRow("Engine Power & Mass", "${car.enginePower.classify()} / ${car.mass.classify()}", "Heavy, steady, great off-road momentum"),
                HandbookSpecRow("Fuel Tank", "${car.vehicle.tankCapacity} mB Diesel", "Use diesel bucket on any side"),
                HandbookSpecRow("Protection", "12 mm steel + 40 mm glass", "Stops arrows and coilgun slugs; railgun sabots penetrate"),
                HandbookSpecRow("Headlights", "2 lamps, ${car.vehicle.headlights.range.roundToInt()} m range", "Toggle from driver dashboard")
            )
        },

        "power_tools" to {
            val cell = Eln2InventoryPower.LEAD_ACID_POWER_CELL_MODEL
            val drill = Eln2Tools.DRILL_MODEL
            val saw = Eln2Tools.CHAINSAW_OPTIONS
            val light = Eln2Tools.FLASHLIGHT_MODEL

            listOf(
                HandbookSpecRow("Lead-Acid Power Cell", cell.energyCapacity.classify(), "Charges at ${cell.maxPowerInput.classify()}, outputs ${cell.maxPowerOutput.classify()}"),
                HandbookSpecRow("Electric Drill", drill.powerDemand.classify(), "1x1, 3x3 (2x power), or 5x5 modes"),
                HandbookSpecRow("Chainsaw", "${saw.storeCapacity.classify()} buffer, ${saw.energyPerBlock.classify()}/log", "Fells up to ${saw.maximumLogs} connected logs; sneak for 1"),
                HandbookSpecRow("Flashlight", light.powerDemand.classify(), "${light.nominalRange.roundToInt()} m dynamic beam")
            )
        },

        "wearables" to {
            val exo = Eln2Tools.EXOSKELETON_OPTIONS
            val oxy = Eln2Tools.OXYGEN_TANK_OPTIONS
            val lamp = Eln2Tools.CARBIDE_LAMP_OPTIONS
            val diveMinutes = (oxy.capacity * oxy.ticksPerMillibucket) / (TICKS_PER_SECOND * 60.0)
            val carbideMin = lamp.ticksPerCarbide / (TICKS_PER_SECOND * 60.0)
            val creosoteMin = lamp.ticksPerCreosote / (TICKS_PER_SECOND * 60.0)

            listOf(
                HandbookSpecRow("Exoskeleton Power", "${exo.walkingPower.classify()} walk / ${exo.sprintingPower.classify()} sprint", "+${(exo.speedBonus * 100).roundToInt()}% speed, absorbs fall damage"),
                HandbookSpecRow("Oxygen Tank", "${oxy.capacity} mB O2", "%.1f min underwater with Diving Helmet".format(diveMinutes)),
                HandbookSpecRow("Miner's Helmet (Carbide)", "%.0f min per calcium carbide".format(carbideMin), "Full brightness, ${lamp.range.roundToInt()} m beam"),
                HandbookSpecRow("Miner's Helmet (Creosote)", "%.0f min per creosote bottle".format(creosoteMin), "${(lamp.creosoteBrightness * 100).roundToInt()}% brightness")
            )
        },

        "tesla_and_transporter" to {
            val tesla = Eln2PowerDevices.TESLA_COIL_OPTIONS
            val tp = Eln2PowerDevices.TRANSPORTER_OPTIONS

            listOf(
                HandbookSpecRow("Tesla Coil Power", "${tesla.charge.load.ratedPower.classify()} charge, ${tesla.strikeEnergy.classify()}/zap", "Reaches ${tesla.reach.roundToInt()} blocks, jumps up to ${tesla.maxJumps}x"),
                HandbookSpecRow("Tesla Damage", "${tesla.damage.roundToInt()} HP primary", "Hits lightning rods when no monsters are near"),
                HandbookSpecRow("Transporter Buffer", "${tp.charge.capacity.classify()} (${tp.charge.load.ratedPower.classify()} charge)", "240 V nominal, 600 V max"),
                HandbookSpecRow("Teleport Cost", "${tp.baseEnergy.classify()} base + ${tp.energyPerMeter.classify()}/m", "Cross-dimension adds ${tp.dimensionDistance.roundToInt()} m equivalent")
            )
        },

        "guns" to {
            val coil = Eln2Tools.COILGUN_OPTIONS
            val rail = Eln2Tools.RAILGUN_OPTIONS

            listOf(
                HandbookSpecRow("Coilgun", "${coil.shotEnergy.classify()}/shot, ${coil.ballistics.damage.roundToInt()} dmg", "Ammo: Iron Nuggets, flat ${coil.ballistics.flatDistance.classify()}, pierces ${coil.ballistics.maximumTargets}"),
                HandbookSpecRow("Railgun", "${rail.shotEnergy.classify()}/shot, ${rail.ballistics.damage.roundToInt()} dmg", "Ammo: Tungsten Sabot, ${"%.2f".format(rail.sequenceTicks / TICKS_PER_SECOND)} s charge, breaks blocks"),
                HandbookSpecRow("Armor Penetration", "Coilgun ${coil.ballistics.penetration.classify()} / Railgun ${rail.ballistics.penetration.classify()}", "Railgun punches through Armored Car plates"),
                HandbookSpecRow("Attachments (Gun Table)", "Sight + Side Rail", "Iron Sights, Scope, Flashlight, Laser Sight")
            )
        }
    )

    fun hasSpecTable(id: String): Boolean {
        return providers.containsKey(id)
    }

    fun allSpecTableIds(): Set<String> {
        return providers.keys
    }

    fun evaluate(id: String): List<HandbookSpecRow> {
        val provider = providers[id]
            ?: return listOf(HandbookSpecRow("Missing spec table", id))

        return provider()
    }
}
