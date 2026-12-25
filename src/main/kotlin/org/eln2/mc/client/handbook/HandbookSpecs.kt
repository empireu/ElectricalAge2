package org.eln2.mc.client.handbook

import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.Temperature
import org.ageseries.libage.data.VOLT
import org.ageseries.libage.data.WATT_HOUR
import org.ageseries.libage.data.classify
import org.eln2.mc.Eln2Config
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
import org.eln2.mc.common.content.processing.LeadChamberBlockEntity
import java.util.Locale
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
        return String.format(Locale.ROOT, "%.1f rev/s (%s)", value, rpm(radPerSec))
    }

    private val providers: Map<String, () -> List<HandbookSpecRow>> = mapOf(
        "power_sources" to {
            val diesel = Eln2Petroleum.DIESEL_ENGINE_OPTIONS
            val turbine = Eln2SteamTurbine.STEAM_TURBINE_MODEL

            listOf(
                HandbookSpecRow("Hand Crank", "~180 W", "Manual, front shaft"),
                HandbookSpecRow("Water Wheel", "Up to ~2 kW", "High torque, slow front/back shaft"),
                HandbookSpecRow("Wind Turbine", "Weather-dependent", "Peaks during storms"),
                HandbookSpecRow("Stirling Engine", "Heat-driven", "Runs off a burner and radiator"),
                HandbookSpecRow(
                    "Diesel Engine",
                    "~40-44 kW",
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
            val iron = Eln2Kinetic.IRON_FLYWHEEL_OPTIONS
            val steel = Eln2Kinetic.STEEL_FLYWHEEL_OPTIONS
            val ironBurst = !iron.burstAngularVelocity
            val steelBurst = !steel.burstAngularVelocity
            val ironEnergy = Quantity(0.5 * !iron.inertia * ironBurst * ironBurst, JOULE)
            val steelEnergy = Quantity(0.5 * !steel.inertia * steelBurst * steelBurst, JOULE)

            listOf(
                HandbookSpecRow("Rotor Mass", iron.mass.classify(), "Same moment of inertia for both"),
                HandbookSpecRow("Iron Burst Speed", revPerSec(ironBurst), "Max stored: ${ironEnergy.classify()}"),
                HandbookSpecRow("Steel Burst Speed", revPerSec(steelBurst), "Max stored: ${steelEnergy.classify()}"),
                HandbookSpecRow("Steel Advantage", "3.6x energy", "Higher safe shaft speed"),
                HandbookSpecRow("Max Shaft Torque", iron.maxTorque.classify(), "Inline front/back shaft")
            )
        },

        "renewables" to {
            val wheel = Eln2Kinetic.WATER_WHEEL_OPTIONS

            listOf(
                HandbookSpecRow("Hand Crank", "~180 W peak", "Front shaft output"),
                HandbookSpecRow("Water Wheel Max Torque", wheel.maxWaterTorque.classify(), "Front/back shaft; needs flowing water"),
                HandbookSpecRow("Water Wheel Burst", revPerSec(!wheel.breakdownAngularVelocity), "Gear up with gearboxes"),
                HandbookSpecRow("Water Wheel Radius", wheel.paddleRadius.classify(), "12 paddle blocks around hub"),
                HandbookSpecRow("Wind Turbine", "Clearance & weather", "Keep air around blades clear")
            )
        },

        "motors_and_alternator" to {
            val alternator = Eln2Kinetic.ALTERNATOR_OPTIONS
            val motor = Eln2Kinetic.VARIABLE_SPEED_MOTOR_OPTIONS

            listOf(
                HandbookSpecRow(
                    "Alternator Output",
                    "60 kW @ ${alternator.defaultPotential.classify()} / 100 kW @ ${alternator.maxPotential.classify()}",
                    "Max ${alternator.maxCurrent.classify()}; adjust voltage with Screwdriver"
                ),
                HandbookSpecRow("Alternator Thermal Limit", temp(alternator.breakdownTemperature), "Add radiators and cooling fan"),
                HandbookSpecRow("Basic DC Motor", "Bi-directional, melts at 173 C", "No derate curve; light early loads"),
                HandbookSpecRow("Variable-Speed Motor", "${motor.load.ratedPower.classify()}, ${motor.maxTorque.classify()} max", "600 V max, default ${rpm(!motor.defaultAngularVelocity)}, has slip"),
                HandbookSpecRow("VS Motor Derate / Stop", "${temp(motor.deratingTemperature)} / ${temp(motor.shutdownTemperature)}", "Melts at ${temp(motor.breakdownTemperature)}"),
                HandbookSpecRow("Ports (All Three)", "Front shaft, Left (+), Right (-)", "Back signal on Alternator and VS Motor")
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
                HandbookSpecRow("Lead-Acid Battery (Part)", "12 V, ${Quantity(840.0, WATT_HOUR).classify()}", "Front (+), Back (-); max 100 A, 23 mOhm"),
                HandbookSpecRow("Micro-Grid Battery (Spec)", "12 V, ${Quantity(80.0, WATT_HOUR).classify()}", "Max 10 A, compact substrate"),
                HandbookSpecRow("Photovoltaic Panel", "${Quantity(32.0, VOLT).classify()} open-circuit", "1 m^2 active sunlight area"),
                HandbookSpecRow("DC-DC Converter (Spec)", "Up to 800 W", "Steps voltage up or down"),
                HandbookSpecRow("Primitive DC-DC Converter", "5 - 300 V setpoint", "Set output voltage with Screwdriver; 4 terminals")
            )
        },

        "burners" to {
            val fuel = Eln2HeatGenerators.FUEL_BURNER_OPTIONS

            listOf(
                HandbookSpecRow("Primitive Burner", "Coal only", "Light with flint & steel; Back heat; Screwdriver draft"),
                HandbookSpecRow("Advanced Coal Burner", "Coal & coke", "All side heat ports; Screwdriver PID temp"),
                HandbookSpecRow("Fuel Burner Rated Power", fuel.ratedPower.classify(), "Flame temp ${temp(fuel.flameTemperature)}"),
                HandbookSpecRow("Fuel Burner Thermostat", "${temp(fuel.minSetpoint)} - ${temp(fuel.maxSetpoint)}", "Default ${temp(fuel.defaultSetpoint)}; set with Screwdriver"),
                HandbookSpecRow("Fuel Burner Ports & Tank", "Front/Left/Right heat, Back signal", "${fuel.tankCapacity} mB tank; melts at ${temp(fuel.breakdownTemperature)}")
            )
        },

        "cooling_fan" to {
            val fan = Eln2PowerDevices.COOLING_FAN_OPTIONS

            listOf(
                HandbookSpecRow("Rated Power", fan.load.ratedPower.classify(), "Up to ${fan.load.breakdownPotential.classify()} (240 V standard)"),
                HandbookSpecRow("Cooling Boost", "${fan.coolingFactor.roundToInt()}x at 1 block -> 1.2x at ${fan.coolingReach} blocks", "Straight, unobstructed air stream"),
                HandbookSpecRow("Air Push Reach", "${fan.reach} blocks", "Right-click with empty hand to tilt"),
                HandbookSpecRow("Ports & Spin-Up", "Left (+), Right (-), Back signal", "Spin-up time ${fan.spinUpTime.classify()}")
            )
        },

        "stirling_engine" to {
            val stirling = Eln2Kinetic.STIRLING_ENGINE_OPTIONS

            listOf(
                HandbookSpecRow("Min Temp Difference", "${stirling.minDifference.roundToInt()} K", "Between Left (hot) and Right (cold) ports"),
                HandbookSpecRow("Max Thermal Temp", temp(stirling.breakdownTemperature), "Do not overheat hot side"),
                HandbookSpecRow("Max Shaft Speed", revPerSec(!stirling.breakdownAngularVelocity), "Max torque ${stirling.maxTorque.classify()}"),
                HandbookSpecRow("Ports & Efficiency", "Front shaft, Left hot, Right cold", "${(stirling.relativeEfficiency * 100.0).roundToInt()}% of Carnot")
            )
        },

        "pressure_boiler" to {
            val boiler = Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS

            listOf(
                HandbookSpecRow("Reference Pressure", boiler.workingPressure.classify(), "Rises exponentially with water temperature"),
                HandbookSpecRow("Heat Ports", "Up to 10 Fuel Burners (5 per long side)", "8 burners at 830 C tested to ~188 kW"),
                HandbookSpecRow("Water / Steam Tanks", "${boiler.waterCapacity.roundToInt()} mB / ${boiler.steamCapacity.roundToInt()} mB", "Keep fill above ${(boiler.coveredFill * 100).roundToInt()}%"),
                HandbookSpecRow("Ports & Comparator", "Back water in, Top steam out", "Front comparator reads floor(fill * 15)"),
                HandbookSpecRow("Safety Valve / Softening", "${temp(boiler.safetyValveTemperature)} / ${temp(boiler.softeningTemperature)}", "Vents excess steam; tubes weaken above softening"),
                HandbookSpecRow("Thermal Shock / Melting", "${temp(boiler.shockTemperature)} / ${temp(boiler.meltingTemperature)}", "Water added below 5% fill above shock temp cracks boiler in 1.5 s")
            )
        },

        "steam_turbine" to {
            val model = Eln2SteamTurbine.STEAM_TURBINE_MODEL

            listOf(
                HandbookSpecRow("Best Speed (Peak Power)", revPerSec(!model.ratedAngularVelocity), "Up to ~200 kW; set dual Alternators to 400 V"),
                HandbookSpecRow("Max Steam Flow", "${model.maxFlowRate.roundToInt()} mB/s", "Steam in at Left bottom delegate"),
                HandbookSpecRow("Exhaust Drain", "Right bottom delegate", "Drains water and uncondensed steam; throttles >75% full"),
                HandbookSpecRow("Shaft & Torque Cap", "Left and Right shafts", "Max torque ${model.maxTorque.classify()}"),
                HandbookSpecRow("Governor & Condenser", "${rpm(!model.governorOpenAngularVelocity)}-${rpm(!model.governorClosedAngularVelocity)} / ${temp(model.regulatorOpenTemperature)}-${temp(model.regulatorClosedTemperature)}", "Front coolant pipe + 2 rear copper heat ports"),
                HandbookSpecRow("Breakdown Limits", "${revPerSec(!model.breakdownAngularVelocity)} / ${temp(model.breakdownTemperature)}", "Blast radius ${model.breakdownExplosionRadius} blocks")
            )
        },

        "pipes" to {
            listOf(
                HandbookSpecRow("Default Connections", "Pull & push automatically", "Valves are optional directional gates"),
                HandbookSpecRow("Auto Pull Rate (Liquid)", "20 mB/s (1 mB/tick)", "Per connected source endpoint"),
                HandbookSpecRow("Auto Pull Rate (Gas)", "2000 mB/s (100 mB/tick)", "Scaled by fluid expansion factor"),
                HandbookSpecRow("Machine Push Rate", "Unlimited", "Extraction blocks in; Insertion blocks pull & push out")
            )
        },

        "centrifugal_pump" to {
            val pump = Eln2Kinetic.CENTRIFUGAL_PUMP_OPTIONS

            listOf(
                HandbookSpecRow("Rated Speed", revPerSec(!pump.ratedAngularVelocity), "Front shaft input"),
                HandbookSpecRow("Rated Flow", "${pump.ratedFlow.roundToInt()} mB/s", "Drops as suction lift increases"),
                HandbookSpecRow("Rated Head / Lift", "${pump.ratedHead.classify()} / ${pump.maxSuctionLift} blocks", "Hose drops straight down to water"),
                HandbookSpecRow("Outlets & Tank", "Top and Back faces", "${pump.tankCapacity.roundToInt()} mB tank; max ${revPerSec(!pump.breakdownAngularVelocity)}")
            )
        },

        "workshop_machines" to {
            listOf(
                HandbookSpecRow("Primitive Kinetic Box", "Left / Right through-shaft", "Crusher, Rolling Machine, Extruder, Lathe"),
                HandbookSpecRow("Brushed DC Motor Box", "50 V nominal, 750 W", "Left (+) / Right (-); do not feed 240 V"),
                HandbookSpecRow("Hot Ingots", "Rolling & Copper/Iron/Steel extruding", "Tin and Lead wire extrude cold ingots")
            )
        },

        "crucible_furnace" to {
            val crucible = Eln2Processing.CRUCIBLE_FURNACE_OPTIONS

            listOf(
                HandbookSpecRow("Working Temperature", temp(crucible.workingTemperature), "Peak blast ${temp(crucible.blastTemperature)}"),
                HandbookSpecRow("Blower Shaft Speed", revPerSec(!crucible.ratedAngularVelocity), "Front kinetic port; hand crank works"),
                HandbookSpecRow("Blower Torque", crucible.blowerTorque.classify(), "Higher speed heats faster"),
                HandbookSpecRow("Early Steel Recipe", "4 Iron + 2 Coke -> 2 Steel", "Half the iron burns off as slag")
            )
        },

        "heavy_assembly_station" to {
            val welder = Eln2Processing.HEAVY_ASSEMBLY_STATION_OPTIONS

            listOf(
                HandbookSpecRow("Rated Power", welder.load.ratedPower.classify(), "Up to ${welder.load.breakdownPotential.classify()} (240 V standard)"),
                HandbookSpecRow("Energy per Welding Rod", welder.energyPerRod.classify(), "Welding rods are consumed"),
                HandbookSpecRow("Ports", "Left (+), Right (-), Back signal", "Select job in menu, load parts + rods")
            )
        },

        "arc_furnace" to {
            val arc = Eln2Processing.ARC_FURNACE_OPTIONS

            listOf(
                HandbookSpecRow("Rated Power", arc.load.ratedPower.classify(), "Up to ${arc.load.breakdownPotential.classify()} (125 A at 240 V)"),
                HandbookSpecRow("Working Temperature", temp(arc.workingTemperature), "Melts steel, silicon, and carbide"),
                HandbookSpecRow("Graphite Electrodes", "3 required in GUI", "Life: ${arc.electrodeLife.classify()} each"),
                HandbookSpecRow("Steel / Ore Yield", "8 Iron + 1 Coke -> 8 Steel", "1/8 coke per steel vs Crucible; 8 Ore -> 12 Ingots"),
                HandbookSpecRow("Ports", "Left (+), Right (-), Back signal", "On the transformer cabinet block")
            )
        },

        "diamond_press" to {
            val press = Eln2Processing.DIAMOND_PRESS_OPTIONS

            listOf(
                HandbookSpecRow("Input & Time", "${press.cokePerDiamond} Coke -> 1 Diamond", "Pressing time: ${press.pressingTime.classify()} (pauses if cold/low)"),
                HandbookSpecRow("Working Pressure", press.workingPressure.classify(), "Relief valve at ${press.reliefPressure.classify()}"),
                HandbookSpecRow("Working Temperature", temp(press.workingTemperature), "Regulated around ${temp(press.regulatedTemperature)}"),
                HandbookSpecRow("Heater Power", press.load.ratedPower.classify(), "Up to ${press.load.breakdownPotential.classify()} (240 V standard)"),
                HandbookSpecRow("Shaft & Ports", "${revPerSec(!press.minimumAngularVelocity)}, ${press.ratedTorque.classify()}", "Front shaft, Left (+), Right (-), Back signal")
            )
        },

        "lead_chamber" to {
            val rate = LeadChamberBlockEntity.LeadChamberSimulation.MAX_REACTION_RATE_MB_PER_TICK * TICKS_PER_SECOND * 60.0
            val catalyst = (LeadChamberBlockEntity.LeadChamberSimulation.MAX_CATALYST_FRACTION * 100.0).roundToInt()

            listOf(
                HandbookSpecRow("Reaction", "SO2 + Steam -> Dilute H2SO4", "Needs NO2 catalyst gas"),
                HandbookSpecRow("Max Rate per Block", String.format(Locale.ROOT, "%.1f mB/min", rate), "Build larger chambers for more"),
                HandbookSpecRow("Optimal Catalyst Share", "$catalyst% NO2", "Caps at $catalyst%; catalyst is not consumed"),
                HandbookSpecRow("Fluid Ports", "Acid exits Bottom face only", "All other faces are input-only")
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
                HandbookSpecRow("Heating Element", "Low-Voltage Iron (required, slot 4)", "Max 1100 C; burns out if overheated or given raw 240 V"),
                HandbookSpecRow("Hydrogen Supply", String.format(Locale.ROOT, "%.0f mB/s", flow), "5000 mB H2 per tungsten filament"),
                HandbookSpecRow("Temperature Band", "750 C min / 900 C optimal", "Lower voltage or thermostat control protects element"),
                HandbookSpecRow("Primary Use", "Filament Paste -> Tungsten Filament", "No steel or circuits required")
            )
        },

        "oil_drilling" to {
            val pumpjack = Eln2Petroleum.PUMPJACK_OPTIONS
            val wellhead = Eln2Petroleum.GAS_WELLHEAD_OPTIONS
            val flare = Eln2Petroleum.FLARE_STACK_OPTIONS

            listOf(
                HandbookSpecRow("Pumpjack Stroke Output", "${pumpjack.strokeVolume.roundToInt()} mB Oil + ${(pumpjack.strokeVolume * pumpjack.gasPerOil).roundToInt()} mB CH4", "${pumpjack.shaftTurnsPerStroke} shaft turns per stroke"),
                HandbookSpecRow("Drilling Torque", pumpjack.drillingTorque.classify(), "Feed Well Casings until reservoir rock"),
                HandbookSpecRow("Gas Wellhead", "Up to ${wellhead.maxFlowRate.roundToInt()} mB/s CH4", "Front drill shaft; methane exits horizontal Left/Right sides"),
                HandbookSpecRow("Flare Stack Capacity", "Full flame at ${flare.fullFlamePower.classify()}", "Burns excess gas so wells keep running")
            )
        },

        "fractionating_column" to {
            val frac = Eln2Processing.FRACTIONATION_OPTIONS

            listOf(
                HandbookSpecRow("Column Layout", "Base + 0 to ${frac.maxTrays} Trays + Condenser", "Forms with 0+ trays (trays + 1 cuts); 3+ for full crude split"),
                HandbookSpecRow("Base & Condenser Tanks", "${frac.baseTankCapacity.roundToInt()} mB / ${frac.productTankCapacity.roundToInt()} mB", "Gas headspace ${frac.gasTankCapacity.roundToInt()} mB"),
                HandbookSpecRow("Bypass / Melt Temp", "${temp(frac.bypassTemperature)} / ${temp(frac.breakdownTemperature)}", "Heat base with Fuel Burner, cool top with Fan"),
                HandbookSpecRow("Crude Cuts (Top to Bottom)", "Gas, Naphtha, Kerosene, Diesel, Lube, Bitumen", "Top gas must always have an outlet")
            )
        },

        "diesel_engine" to {
            val diesel = Eln2Petroleum.DIESEL_ENGINE_OPTIONS

            listOf(
                HandbookSpecRow("Output Power", "~40-44 kW", "Peak torque ${diesel.peakTorque.classify()} at ${rpm(!diesel.peakTorqueAngularVelocity)}"),
                HandbookSpecRow("Crank / Idle Speed", "${rpm(!diesel.ignitionAngularVelocity)} / ${rpm(!diesel.idleAngularVelocity)}", "Spin Back shaft above crank speed to start"),
                HandbookSpecRow("Governed / Cutoff", "${rpm(!diesel.governedAngularVelocity)} / ${rpm(!diesel.cutoffAngularVelocity)}", "Matches Alternator operating speed"),
                HandbookSpecRow("Cooling Limit", "Derates ${temp(diesel.regulatorOpenTemperature)} - ${temp(diesel.regulatorClosedTemperature)}", "Breaks at ${temp(diesel.breakdownTemperature)}"),
                HandbookSpecRow("Ports & Tank", "Back shaft, Left coolant, Right throttle", "${diesel.tankCapacity} mB Diesel at rear port block")
            )
        },

        "steam_cracker" to {
            val cracker = Eln2Processing.STEAM_CRACKER_OPTIONS

            listOf(
                HandbookSpecRow("Operating Temp", "~830 C (1070 - 1130 K)", "Heat Left and Right sides with Fuel Burners"),
                HandbookSpecRow("Breakdown Temp", temp(cracker.breakdownTemperature), "Do not exceed coil limit"),
                HandbookSpecRow("Fluid Ports", "Facing feed in; CCW & CW products out", "Top face has no fluid port; ${cracker.tankCapacity} mB tank")
            )
        },

        "controlled_atmosphere_furnace" to {
            val furnace = Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_OPTIONS

            listOf(
                HandbookSpecRow("Heater Power", furnace.heater.load.ratedPower.classify(), "Up to ${furnace.heater.load.breakdownPotential.classify()} (240 V standard)"),
                HandbookSpecRow("Polysilicon Recipe", "1 Si + 900 mB TCS + 900 mB H2 -> 2 Poly-Si", "Returns 2700 mB HCl; 15 s at 1300 - 1450 K"),
                HandbookSpecRow("Ports & Tank", "Left (+), Right (-), Front signal", "${furnace.tankCapacity} mB gas tank")
            )
        },

        "crystal_puller" to {
            val puller = Eln2Processing.CRYSTAL_PULLER_OPTIONS

            listOf(
                HandbookSpecRow("Heater Power", "${puller.heater.load.ratedPower.classify()} rated (~7 kW holding)", "Up to ${puller.heater.load.breakdownPotential.classify()} (240 V standard)"),
                HandbookSpecRow("Recipe", "8 Polysilicon + 1 Phosphorus Dust -> 1 Boule", "Phosphorus dust is consumed; 120 s at 1687 - 1737 K"),
                HandbookSpecRow("Interruption Rule", "Immediate progress reset", "Any drop outside 1687 - 1737 K ruins the pull"),
                HandbookSpecRow("Ports", "Left (+), Right (-), Front signal", "Back up with batteries to prevent dips")
            )
        },

        "belts_and_elevators" to {
            val belt = Eln2Kinetic.CONVEYOR_BELT_OPTIONS
            val elevator = Eln2Kinetic.BUCKET_ELEVATOR_OPTIONS
            val collector = Eln2PowerDevices.SUCTION_COLLECTOR_OPTIONS

            listOf(
                HandbookSpecRow("Conveyor Belt Travel", "${belt.travelPerRevolution.classify()} per shaft turn", "Adjacent belts share rotation automatically"),
                HandbookSpecRow("Sorting Belt", "Diverts filtered item Right (Left fallback)", "Needs an adjacent belt or inventory on the side"),
                HandbookSpecRow("Bucket Elevator Max Height", "${elevator.maxHeight} blocks", "Extend with Bucket Elevator Frames"),
                HandbookSpecRow("Suction Collector", "${collector.load.ratedPower.classify()}, ${collector.reach.roundToInt()}-block reach", "Left (+), Right (-), Back signal; outputs Facing")
            )
        },

        "assembler" to {
            val assembler = Eln2Processing.ASSEMBLER_OPTIONS

            listOf(
                HandbookSpecRow("Rated Power", assembler.load.ratedPower.classify(), "Up to ${assembler.load.breakdownPotential.classify()} (240 V standard)"),
                HandbookSpecRow("Energy per Craft", assembler.energyPerProduct.classify(), "Press Set after laying out a crafting recipe"),
                HandbookSpecRow("Ports & Belts", "Left (+), Right (-), Back signal", "Clockwise side is output-only; other sides accept inputs")
            )
        },

        "mining_rig" to {
            val rig = Eln2Processing.MINING_RIG_OPTIONS

            listOf(
                HandbookSpecRow("Rated Power", rig.load.ratedPower.classify(), "Up to ${rig.load.breakdownPotential.classify()} (240 V standard)"),
                HandbookSpecRow("Well Casings", "1 per drilled block (required)", "Stops with Needs Casing when empty"),
                HandbookSpecRow("Mining Area", "${rig.radius * 2 + 1}x${rig.radius * 2 + 1} square at bore bottom", "Extracts ores on bore Y layer; stops on reservoir rock"),
                HandbookSpecRow("Energy per Block", "${rig.baseEnergy.classify()} + hardness & depth", "Retraction costs ${rig.retractionEnergy.classify()}/block"),
                HandbookSpecRow("Ports & Controls", "Left (+), Right (-), Back signal, Facing out", "Right-click collects; Shift+Right-click toggles retract")
            )
        },

        "farming" to {
            val plant = Eln2Processing.FERTILIZER_PLANT_OPTIONS
            val sprinkler = Eln2Processing.SPRINKLER_OPTIONS
            val harvester = Eln2Kinetic.HARVESTER_OPTIONS

            listOf(
                HandbookSpecRow("Fertilizer Plant", "${plant.hydrogen} mB H2 + ${plant.acid} mB Acid -> ${plant.fertilizer} Fertilizer", "${plant.load.ratedPower.classify()} (${plant.energy.classify()}/batch); Left (+), Right (-), rear fluids"),
                HandbookSpecRow("Sprinkler Coverage", "${sprinkler.radius * 2 + 1}x${sprinkler.radius * 2 + 1} blocks", "3x growth with fertilizer; pipe sides/bottom (not top)"),
                HandbookSpecRow("Harvester Radius", "${harvester.radius} blocks (own Y level)", "${harvester.shaftTurnsPerBoomTurn.roundToInt()} turns/sweep; 18-slot buffer; outputs right")
            )
        },

        "buggy" to {
            val buggy = Eln2Vehicles.BUGGY_OPTIONS

            listOf(
                HandbookSpecRow("Seats & Cargo", "2 seats + 27-slot trunk", "Sneak+Right-click opens trunk; passenger can shoot"),
                HandbookSpecRow("Engine Power & Mass", "${buggy.enginePower.classify()} / ${buggy.mass.classify()}", "Fast acceleration on asphalt"),
                HandbookSpecRow("Fuel Tank", "${buggy.vehicle.tankCapacity} mB Diesel", "Use diesel bucket on vehicle"),
                HandbookSpecRow("Headlights", "2 lamps, ${buggy.vehicle.headlights.range.roundToInt()} m range", "Toggle from driver dashboard"),
                HandbookSpecRow("Protection & Repairs", "~1 mm panels (coilguns penetrate)", "Wrench + Steel Plate repairs 1 part; Sneak+Wrench packs up")
            )
        },

        "armored_car" to {
            val car = Eln2Vehicles.ARMORED_CAR_OPTIONS

            listOf(
                HandbookSpecRow("Seats", "4 enclosed seats", "Occupants cannot shoot out"),
                HandbookSpecRow("Engine Power & Mass", "${car.enginePower.classify()} / ${car.mass.classify()}", "Heavy, steady off-road momentum"),
                HandbookSpecRow("Fuel Tank", "${car.vehicle.tankCapacity} mB Diesel", "Use diesel bucket on vehicle"),
                HandbookSpecRow("Protection", "12 mm hull + 40 mm glass", "Engine/fuel plates are 1 mm; railgun sabots penetrate hull"),
                HandbookSpecRow("Headlights & Repairs", "2 lamps, ${car.vehicle.headlights.range.roundToInt()} m range", "Body, Engine, and Fuel Tank are critical; Sneak+Wrench packs up")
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
                HandbookSpecRow("Oxygen Tank", "${oxy.capacity} mB O2", String.format(Locale.ROOT, "%.1f min underwater with Diving Helmet", diveMinutes)),
                HandbookSpecRow("Miner's Helmet (Carbide)", String.format(Locale.ROOT, "%.0f min per calcium carbide", carbideMin), "Full brightness, ${lamp.range.roundToInt()} m beam"),
                HandbookSpecRow("Miner's Helmet (Creosote)", String.format(Locale.ROOT, "%.0f min per creosote bottle", creosoteMin), "${(lamp.creosoteBrightness * 100).roundToInt()}% brightness")
            )
        },

        "tesla_and_transporter" to {
            val tesla = Eln2PowerDevices.TESLA_COIL_OPTIONS
            val tp = Eln2PowerDevices.TRANSPORTER_OPTIONS

            listOf(
                HandbookSpecRow("Tesla Coil Power", "${tesla.charge.load.ratedPower.classify()} charge, ${tesla.strikeEnergy.classify()}/zap", "Reaches ${tesla.reach.roundToInt()} blocks, jumps up to ${tesla.maxJumps}x"),
                HandbookSpecRow("Tesla Damage & Rods", "${tesla.damage.roundToInt()} HP primary", "Strikes lightning rods at >=95% charge when no monsters are near"),
                HandbookSpecRow("Transporter Buffer", "${tp.charge.capacity.classify()} (${tp.charge.load.ratedPower.classify()} charge)", "Left (+), Right (-), Back signal; 600 V max"),
                HandbookSpecRow("Teleport Cost", "${tp.baseEnergy.classify()} + ${tp.energyPerCubicMeter.classify()}/m^3 + ${tp.energyPerMeter.classify()}/m", "Destination must hold >= ${tp.receptionEnergy.classify()}; cross-dimension +${tp.dimensionDistance.roundToInt()} m")
            )
        },

        "guns" to {
            val coil = Eln2Tools.COILGUN_OPTIONS
            val rail = Eln2Tools.RAILGUN_OPTIONS

            listOf(
                HandbookSpecRow("Coilgun", "${coil.shotEnergy.classify()}/shot, ${coil.ballistics.damage.roundToInt()} dmg", "Ammo: Iron Nuggets, flat ${coil.ballistics.flatDistance.classify()}, pierces ${coil.ballistics.maximumTargets}"),
                HandbookSpecRow("Railgun", "${rail.shotEnergy.classify()}/shot, ${rail.ballistics.damage.roundToInt()} dmg", String.format(Locale.ROOT, "Ammo: Tungsten Sabot, %.2f s charge, breaks blocks", rail.sequenceTicks / TICKS_PER_SECOND)),
                HandbookSpecRow("Armor Penetration", "Coilgun ${coil.ballistics.penetration.classify()} / Railgun ${rail.ballistics.penetration.classify()}", "Railgun penetrates Armored Car hull; coilgun penetrates 1 mm plates"),
                HandbookSpecRow("Attachments (Gun Table)", "Sight + Side Rail", "Iron Sights, Scope, Flashlight, Laser Sight")
            )
        }
    )

    fun hasSpecTable(id: String): Boolean {
        return providers.containsKey(id)
    }

    fun evaluate(id: String): List<HandbookSpecRow> {
        val provider = providers[id]
            ?: return listOf(HandbookSpecRow("Missing spec table", id))

        return provider()
    }
}
