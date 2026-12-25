package org.eln2.mc.client.handbook

import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.eln2.mc.Eln2Config
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.fluids.foundation.FluidTransformationManager
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.roundToInt

object HandbookDiagrams {
    private val schematics: Map<String, () -> HandbookSchematic> = mapOf(
        "progression_roadmap" to {
            HandbookSchematic(
                title = "Tech Progression Roadmap",
                height = 124,
                nodes = listOf(
                    SchematicNode(2f, 14f, 20f, 34f, "1. Kinetic", "Crank, Crusher", HandbookDomain.Kinetic, "hand_crank"),
                    SchematicNode(28f, 14f, 20f, 34f, "2. Early Power", "Plates, Wires, TEG", HandbookDomain.Electrical, "electrical_heat_engine"),
                    SchematicNode(54f, 14f, 20f, 34f, "3. Steel & Oil", "Crucible, Lathe", HandbookDomain.Thermal, "crucible_furnace"),
                    SchematicNode(80f, 14f, 18f, 34f, "4. Refining", "Pumpjack, Column", HandbookDomain.Fluid, "fractionating_base"),
                    SchematicNode(28f, 62f, 22f, 32f, "5. Chemistry", "Bakelite, Circuits", HandbookDomain.Signal, "primitive_circuit"),
                    SchematicNode(56f, 62f, 20f, 32f, "6. Silicon", "Boule, MOSFETs", HandbookDomain.Electrical, "power_mosfet"),
                    SchematicNode(80f, 62f, 18f, 32f, "7. Endgame", "Turbine, Railgun", HandbookDomain.Thermal, "railgun")
                ),
                edges = listOf(
                    SchematicEdge(listOf(22f to 31f, 28f to 31f), HandbookDomain.Kinetic),
                    SchematicEdge(listOf(48f to 31f, 54f to 31f), HandbookDomain.Electrical),
                    SchematicEdge(listOf(74f to 31f, 80f to 31f), HandbookDomain.Thermal),
                    SchematicEdge(listOf(89f to 48f, 89f to 55f, 39f to 55f, 39f to 62f), HandbookDomain.Fluid),
                    SchematicEdge(listOf(50f to 78f, 56f to 78f), HandbookDomain.Signal),
                    SchematicEdge(listOf(76f to 78f, 80f to 78f), HandbookDomain.Electrical)
                ),
                legendDomains = listOf(HandbookDomain.Kinetic, HandbookDomain.Electrical, HandbookDomain.Thermal, HandbookDomain.Fluid)
            )
        },

        "kinetic_drivetrain" to {
            HandbookSchematic(
                title = "Mechanical Drivetrain Flow",
                height = 104,
                nodes = listOf(
                    SchematicNode(2f, 24f, 19f, 44f, "Source", "Wheel / Engine", HandbookDomain.Kinetic, "water_wheel"),
                    SchematicNode(26f, 24f, 18f, 44f, "Gearbox", "Speed <-> Torque", HandbookDomain.Kinetic, "iron_gearbox_4"),
                    SchematicNode(49f, 24f, 16f, 44f, "Flywheel", "Smooths Load", HandbookDomain.Kinetic, "iron_flywheel"),
                    SchematicNode(70f, 24f, 14f, 44f, "Clutch", "Signal Gate", HandbookDomain.Signal, "friction_clutch"),
                    SchematicNode(88f, 24f, 11f, 44f, "Load", "Machine", HandbookDomain.Item)
                ),
                edges = listOf(
                    SchematicEdge(listOf(21f to 46f, 26f to 46f), HandbookDomain.Kinetic),
                    SchematicEdge(listOf(44f to 46f, 49f to 46f), HandbookDomain.Kinetic),
                    SchematicEdge(listOf(65f to 46f, 70f to 46f), HandbookDomain.Kinetic),
                    SchematicEdge(listOf(84f to 46f, 88f to 46f), HandbookDomain.Kinetic),
                    SchematicEdge(listOf(77f to 88f, 77f to 68f), HandbookDomain.Signal, label = "0-100 V", labelX = 77f, labelY = 82f)
                ),
                legendDomains = listOf(HandbookDomain.Kinetic, HandbookDomain.Signal)
            )
        },

        "circuit_grounding" to {
            HandbookSchematic(
                title = "Complete Electrical Loop & Ground Return",
                height = 114,
                nodes = listOf(
                    SchematicNode(4f, 24f, 23f, 40f, "Generator", "240 V Source", HandbookDomain.Electrical, "alternator"),
                    SchematicNode(36f, 14f, 22f, 28f, "Fuse Panel", "Protects Cable", HandbookDomain.Thermal, "fuse_panel"),
                    SchematicNode(68f, 24f, 26f, 40f, "Machine", "240 V Load", HandbookDomain.Electrical, "arc_furnace"),
                    SchematicNode(36f, 66f, 24f, 26f, "Ground Pin", "Common Return", HandbookDomain.Neutral, "ground")
                ),
                edges = listOf(
                    SchematicEdge(listOf(27f to 32f, 36f to 28f), HandbookDomain.Electrical, label = "+ 240 V", labelX = 31f, labelY = 18f),
                    SchematicEdge(listOf(58f to 28f, 68f to 32f), HandbookDomain.Electrical, label = "Live", labelX = 63f, labelY = 18f),
                    SchematicEdge(listOf(81f to 64f, 81f to 79f, 60f to 79f), HandbookDomain.Neutral, label = "- Return", labelX = 73f, labelY = 84f),
                    SchematicEdge(listOf(36f to 79f, 15f to 79f, 15f to 64f), HandbookDomain.Neutral, label = "Ground", labelX = 22f, labelY = 84f)
                ),
                legendDomains = listOf(HandbookDomain.Electrical, HandbookDomain.Thermal, HandbookDomain.Neutral)
            )
        },

        "voltage_vs_current" to {
            HandbookSchematic(
                title = "High-Voltage Long Distance Transmission",
                height = 104,
                nodes = listOf(
                    SchematicNode(2f, 22f, 20f, 46f, "Generator", "Low V / High A", HandbookDomain.Electrical, "alternator"),
                    SchematicNode(27f, 22f, 20f, 46f, "Step-Up", "DC-DC Converter", HandbookDomain.Electrical, "primitive_dc_to_dc_converter"),
                    SchematicNode(53f, 22f, 20f, 46f, "Step-Down", "Back to 240 V", HandbookDomain.Electrical, "primitive_dc_to_dc_converter"),
                    SchematicNode(78f, 22f, 20f, 46f, "Factory", "240 V Loads", HandbookDomain.Item, "assembler")
                ),
                edges = listOf(
                    SchematicEdge(listOf(22f to 45f, 27f to 45f), HandbookDomain.Thermal),
                    SchematicEdge(listOf(47f to 45f, 53f to 45f), HandbookDomain.Electrical, label = "2x V = 1/4 Heat", labelX = 50f, labelY = 14f),
                    SchematicEdge(listOf(73f to 45f, 78f to 45f), HandbookDomain.Electrical)
                ),
                legendDomains = listOf(HandbookDomain.Electrical, HandbookDomain.Thermal)
            )
        },

        "steam_power_plant" to {
            HandbookSchematic(
                title = "Closed-Loop High-Pressure Steam Plant",
                height = 128,
                nodes = listOf(
                    SchematicNode(2f, 12f, 22f, 34f, "8x Burners", "830 C Heat", HandbookDomain.Thermal, "fuel_burner"),
                    SchematicNode(30f, 12f, 24f, 34f, "Pressure Boiler", "4 MPa Steam", HandbookDomain.Thermal, "pressure_boiler"),
                    SchematicNode(62f, 12f, 26f, 34f, "Steam Turbine", "200 kW @ 1000 RPM", HandbookDomain.Kinetic, "steam_turbine"),
                    SchematicNode(62f, 62f, 26f, 30f, "2x Alternators", "Left + Right Shaft", HandbookDomain.Electrical, "alternator"),
                    SchematicNode(24f, 64f, 28f, 28f, "Water Pump", "Separate Coolant", HandbookDomain.Fluid, "centrifugal_pump")
                ),
                edges = listOf(
                    SchematicEdge(listOf(24f to 29f, 30f to 29f), HandbookDomain.Thermal, label = "Heat", labelX = 27f, labelY = 12f),
                    SchematicEdge(listOf(54f to 26f, 62f to 26f), HandbookDomain.Fluid, label = "HP Steam", labelX = 58f, labelY = 14f),
                    SchematicEdge(listOf(75f to 46f, 75f to 62f), HandbookDomain.Kinetic, label = "Shaft", labelX = 83f, labelY = 54f),
                    SchematicEdge(listOf(62f to 38f, 42f to 52f, 42f to 46f), HandbookDomain.Fluid, label = "Return Water", labelX = 50f, labelY = 54f),
                    SchematicEdge(listOf(52f to 76f, 60f to 76f, 60f to 42f, 62f to 42f), HandbookDomain.Fluid, label = "Cooling Pipe", labelX = 74f, labelY = 95f, dashed = true)
                ),
                legendDomains = listOf(HandbookDomain.Thermal, HandbookDomain.Fluid, HandbookDomain.Kinetic, HandbookDomain.Electrical)
            )
        },

        "pipe_network" to {
            HandbookSchematic(
                title = "Fluid Pipes, Valves, and Flow Rates",
                height = 104,
                nodes = listOf(
                    SchematicNode(2f, 22f, 20f, 46f, "Iron Tank", "Source", HandbookDomain.Fluid, "iron_tank"),
                    SchematicNode(28f, 28f, 16f, 34f, "Extract", "Valve", HandbookDomain.Item, "fluid_pipe_extraction_valve"),
                    SchematicNode(50f, 28f, 18f, 34f, "Fluid Pipe", "20 / 2000 mB/s", HandbookDomain.Fluid, "fluid_pipe"),
                    SchematicNode(74f, 22f, 24f, 46f, "Machine", "Insert Valve", HandbookDomain.Fluid, "fluid_pipe_insertion_valve")
                ),
                edges = listOf(
                    SchematicEdge(listOf(22f to 45f, 28f to 45f), HandbookDomain.Fluid),
                    SchematicEdge(listOf(44f to 45f, 50f to 45f), HandbookDomain.Fluid),
                    SchematicEdge(listOf(68f to 45f, 74f to 45f), HandbookDomain.Fluid)
                ),
                legendDomains = listOf(HandbookDomain.Fluid, HandbookDomain.Item)
            )
        },

        "electrolysis_flow" to {
            HandbookSchematic(
                title = "Separated Electrolysis Cell Flow",
                height = 114,
                nodes = listOf(
                    SchematicNode(2f, 32f, 21f, 36f, "240 V Power", "+ / - Supply", HandbookDomain.Electrical, "alternator"),
                    SchematicNode(29f, 18f, 28f, 60f, "Electrolysis", "Asbestos Sep.", HandbookDomain.Fluid, "electrolysis"),
                    SchematicNode(68f, 12f, 29f, 32f, "Anode Output", "O2 or Chlorine", HandbookDomain.Thermal),
                    SchematicNode(68f, 54f, 29f, 32f, "Cathode Output", "H2 (+ Lye/Brine)", HandbookDomain.Fluid)
                ),
                edges = listOf(
                    SchematicEdge(listOf(23f to 50f, 29f to 50f), HandbookDomain.Electrical),
                    SchematicEdge(listOf(57f to 34f, 68f to 28f), HandbookDomain.Thermal, label = "Right Side", labelX = 63f, labelY = 18f),
                    SchematicEdge(listOf(57f to 62f, 68f to 70f), HandbookDomain.Fluid, label = "Left Side", labelX = 63f, labelY = 82f)
                ),
                legendDomains = listOf(HandbookDomain.Electrical, HandbookDomain.Fluid, HandbookDomain.Thermal)
            )
        },

        "chemistry_bakelite" to {
            HandbookSchematic(
                title = "Bakelite & Circuit Board Synthesis",
                height = 122,
                nodes = listOf(
                    SchematicNode(2f, 10f, 22f, 32f, "8 Logs -> Coke", "Methanol Gas", HandbookDomain.Thermal, "coke_oven"),
                    SchematicNode(30f, 10f, 24f, 32f, "Formaldehyde", "From Methanol", HandbookDomain.Fluid),
                    SchematicNode(2f, 58f, 22f, 32f, "Creosote + Lye", "From Coal/Brine", HandbookDomain.Fluid),
                    SchematicNode(30f, 58f, 24f, 32f, "Phenol", "Stirred Reactor", HandbookDomain.Fluid, "stirred_reactor"),
                    SchematicNode(60f, 34f, 18f, 34f, "Resin", "Phenolic", HandbookDomain.Item, "phenolic_resin"),
                    SchematicNode(82f, 34f, 16f, 34f, "Bakelite", "Autoclave", HandbookDomain.Thermal, "bakelite")
                ),
                edges = listOf(
                    SchematicEdge(listOf(24f to 26f, 30f to 26f), HandbookDomain.Fluid),
                    SchematicEdge(listOf(24f to 74f, 30f to 74f), HandbookDomain.Fluid),
                    SchematicEdge(listOf(54f to 26f, 60f to 44f), HandbookDomain.Fluid),
                    SchematicEdge(listOf(54f to 74f, 60f to 56f), HandbookDomain.Fluid),
                    SchematicEdge(listOf(78f to 51f, 82f to 51f), HandbookDomain.Thermal)
                ),
                legendDomains = listOf(HandbookDomain.Thermal, HandbookDomain.Fluid, HandbookDomain.Item)
            )
        },

        "oil_fractionation" to {
            HandbookSchematic(
                title = "Crude Oil Refining & Petrochemicals",
                height = 128,
                nodes = listOf(
                    SchematicNode(2f, 34f, 20f, 36f, "Pumpjack", "Crude + CH4", HandbookDomain.Kinetic, "pumpjack"),
                    SchematicNode(28f, 16f, 24f, 70f, "Column", "Base+Trays+Top", HandbookDomain.Thermal, "fractionating_tray"),
                    SchematicNode(60f, 6f, 17f, 22f, "Gas / Naphtha", "Steam Cracker", HandbookDomain.Fluid, "steam_cracker"),
                    SchematicNode(60f, 34f, 17f, 22f, "Diesel / Kero", "Engines & Fuel", HandbookDomain.Fluid, "diesel_engine"),
                    SchematicNode(60f, 62f, 17f, 22f, "Lube / Bitumen", "Parts & Asphalt", HandbookDomain.Item, "asphalt"),
                    SchematicNode(82f, 14f, 16f, 32f, "Plastics", "PE & Rubber", HandbookDomain.Signal, "synthetic_rubber"),
                    SchematicNode(82f, 58f, 16f, 26f, "Flare Stack", "Burns Excess", HandbookDomain.Thermal, "flare_stack")
                ),
                edges = listOf(
                    SchematicEdge(listOf(22f to 52f, 28f to 52f), HandbookDomain.Fluid),
                    SchematicEdge(listOf(52f to 24f, 60f to 17f), HandbookDomain.Fluid),
                    SchematicEdge(listOf(52f to 45f, 60f to 45f), HandbookDomain.Fluid),
                    SchematicEdge(listOf(52f to 72f, 60f to 73f), HandbookDomain.Item),
                    SchematicEdge(listOf(77f to 17f, 82f to 26f), HandbookDomain.Fluid),
                    SchematicEdge(listOf(12f to 70f, 12f to 93f, 90f to 93f, 90f to 84f), HandbookDomain.Thermal, label = "Excess CH4", labelX = 50f, labelY = 93f, dashed = true)
                ),
                legendDomains = listOf(HandbookDomain.Fluid, HandbookDomain.Thermal, HandbookDomain.Signal)
            )
        },

        "silicon_refinement" to {
            HandbookSchematic(
                title = "Semiconductor Silicon Pipeline (HCl Recycle Loop)",
                height = 126,
                nodes = listOf(
                    SchematicNode(2f, 12f, 20f, 32f, "Arc Furnace", "Quartz + Coke", HandbookDomain.Electrical, "arc_furnace"),
                    SchematicNode(27f, 12f, 22f, 32f, "Reactor", "Si + HCl -> TCS", HandbookDomain.Fluid, "stirred_reactor"),
                    SchematicNode(54f, 12f, 20f, 32f, "Distill TCS", "Purify Gas", HandbookDomain.Thermal, "insulated_distillation_module"),
                    SchematicNode(78f, 12f, 20f, 32f, "CA Furnace", "Polysilicon", HandbookDomain.Electrical, "controlled_atmosphere_furnace"),
                    SchematicNode(72f, 62f, 26f, 30f, "Crystal Puller", "2 min @ 7 kW", HandbookDomain.Electrical, "crystal_puller"),
                    SchematicNode(38f, 62f, 28f, 30f, "Lathe + Wafer", "Dope & Pattern", HandbookDomain.Kinetic, "silicon_wafer"),
                    SchematicNode(4f, 62f, 28f, 30f, "MOSFET Module", "Endgame Power", HandbookDomain.Signal, "power_module")
                ),
                edges = listOf(
                    SchematicEdge(listOf(22f to 28f, 27f to 28f), HandbookDomain.Item),
                    SchematicEdge(listOf(49f to 28f, 54f to 28f), HandbookDomain.Fluid),
                    SchematicEdge(listOf(74f to 28f, 78f to 28f), HandbookDomain.Fluid),
                    SchematicEdge(listOf(88f to 12f, 88f to 3f, 38f to 3f, 38f to 12f), HandbookDomain.Fluid, label = "Recycle HCl", labelX = 63f, labelY = 4f, dashed = true),
                    SchematicEdge(listOf(88f to 44f, 85f to 62f), HandbookDomain.Item),
                    SchematicEdge(listOf(72f to 77f, 66f to 77f), HandbookDomain.Item),
                    SchematicEdge(listOf(38f to 77f, 32f to 77f), HandbookDomain.Signal)
                ),
                legendDomains = listOf(HandbookDomain.Electrical, HandbookDomain.Fluid, HandbookDomain.Item, HandbookDomain.Signal)
            )
        },

        "signal_pid_loop" to {
            HandbookSchematic(
                title = "0-100 V Closed-Loop Control System",
                height = 114,
                nodes = listOf(
                    SchematicNode(2f, 26f, 22f, 40f, "Sensor", "Pyro/Tach/Level", HandbookDomain.Signal, "pyrometer"),
                    SchematicNode(32f, 26f, 22f, 40f, "PID Controller", "Kp / Ki / Kd", HandbookDomain.Signal, "signal_pid"),
                    SchematicNode(62f, 26f, 22f, 40f, "Actuator", "Burner / Clutch", HandbookDomain.Thermal, "fuel_burner"),
                    SchematicNode(32f, 74f, 22f, 22f, "Radio / Nixie", "512 m / Readout", HandbookDomain.Signal, "nixie_display")
                ),
                edges = listOf(
                    SchematicEdge(listOf(24f to 46f, 32f to 46f), HandbookDomain.Signal, label = "Measured", labelX = 28f, labelY = 18f),
                    SchematicEdge(listOf(54f to 46f, 62f to 46f), HandbookDomain.Signal, label = "0-100 V", labelX = 58f, labelY = 18f),
                    SchematicEdge(listOf(73f to 26f, 73f to 8f, 13f to 8f, 13f to 26f), HandbookDomain.Neutral, label = "Physical Response", labelX = 43f, labelY = 8f, dashed = true),
                    SchematicEdge(listOf(43f to 66f, 43f to 74f), HandbookDomain.Signal)
                ),
                legendDomains = listOf(HandbookDomain.Signal, HandbookDomain.Thermal)
            )
        },

        "vehicle_subsystems" to {
            HandbookSchematic(
                title = "Vehicle Subsystems & Damage Flow",
                height = 110,
                nodes = listOf(
                    SchematicNode(2f, 24f, 22f, 44f, "Fuel Tank", "Diesel Bucket", HandbookDomain.Fluid),
                    SchematicNode(30f, 24f, 22f, 44f, "Engine", "Critical Part", HandbookDomain.Thermal, "diesel_engine"),
                    SchematicNode(58f, 12f, 20f, 32f, "4x Tires", "Flat = Slower", HandbookDomain.Kinetic),
                    SchematicNode(58f, 52f, 20f, 32f, "Body / Glass", "Stops Shots", HandbookDomain.Neutral, "armored_car"),
                    SchematicNode(82f, 24f, 16f, 44f, "Repair", "Wrench+Steel", HandbookDomain.Item, "wrench")
                ),
                edges = listOf(
                    SchematicEdge(listOf(24f to 46f, 30f to 46f), HandbookDomain.Fluid),
                    SchematicEdge(listOf(52f to 36f, 58f to 28f), HandbookDomain.Kinetic),
                    SchematicEdge(listOf(52f to 56f, 58f to 68f), HandbookDomain.Neutral),
                    SchematicEdge(listOf(82f to 46f, 78f to 46f), HandbookDomain.Item, dashed = true)
                ),
                legendDomains = listOf(HandbookDomain.Fluid, HandbookDomain.Kinetic, HandbookDomain.Item)
            )
        }
    )

    private val plots: Map<String, () -> HandbookPlot> = mapOf(
        "steam_turbine_curve" to {
            val model = Eln2SteamTurbine.STEAM_TURBINE_MODEL
            val ratedSpeed = !model.ratedAngularVelocity
            val maxRpm = (2.1 * ratedSpeed * 60.0 / (2.0 * PI))
            val ratedRpm = ratedSpeed * 60.0 / (2.0 * PI)
            val govOpenRpm = !model.governorOpenAngularVelocity * 60.0 / (2.0 * PI)
            val govClosedRpm = !model.governorClosedAngularVelocity * 60.0 / (2.0 * PI)
            val maxTorque = !model.maxTorque
            val peakPowerKw = (maxTorque * 0.5 * ratedSpeed) / 1000.0

            val torquePoints = ArrayList<PlotPoint>()
            val powerPoints = ArrayList<PlotPoint>()
            val steps = 48

            for (step in 0..steps) {
                val rpm = maxRpm * step / steps.toDouble()
                val omega = rpm * 2.0 * PI / 60.0
                val gov = 1.0 - ((omega - !model.governorOpenAngularVelocity) / (!model.governorClosedAngularVelocity - !model.governorOpenAngularVelocity)).coerceIn(0.0, 1.0)
                val share = model.torqueShare(omega)
                val torque = (maxTorque * 0.5) * share * gov
                val powerKw = (torque * omega) / 1000.0

                torquePoints.add(PlotPoint(rpm, (torque / maxTorque) * 100.0))
                powerPoints.add(PlotPoint(rpm, (powerKw / max(1.0, peakPowerKw)) * 100.0))
            }

            HandbookPlot.LinePlot(
                title = "Steam Turbine Performance vs Shaft Speed",
                xLabel = "Shaft Speed (RPM)",
                yLabel = "% of Peak",
                xMin = 0.0,
                xMax = maxRpm,
                yMin = 0.0,
                yMax = 108.0,
                xFormatter = { "${it.roundToInt()} RPM" },
                yFormatter = { "${it.roundToInt()}%" },
                series = listOf(
                    PlotSeries("Power (~200 kW peak)", HandbookDomain.Electrical.color, powerPoints),
                    PlotSeries("Torque (${maxTorque.roundToInt()} N m max)", HandbookDomain.Kinetic.color, torquePoints, dashed = true)
                ),
                markers = listOf(
                    PlotMarker(ratedRpm, "Best ${ratedRpm.roundToInt()} RPM", HandbookDomain.Signal.color),
                    PlotMarker(govOpenRpm, "Governor", HandbookDomain.Thermal.color)
                ),
                bands = listOf(
                    PlotBand(ratedRpm * 0.85, ratedRpm * 1.15, "Sweet Spot", 0x24178566),
                    PlotBand(govOpenRpm, govClosedRpm, "Throttle", 0x24C43A2B)
                ),
                height = 144
            )
        },

        "pressure_boiler_envelope" to {
            val boiler = Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS
            val bars = listOf(
                PlotBar(
                    "Working Steam",
                    250.0,
                    Eln2Config.clientConfig.classifyWithOverride(Quantity(250.0, CELSIUS)),
                    HandbookDomain.Fluid.color
                ),
                PlotBar(
                    "Safety Valve",
                    !boiler.safetyValveTemperature - 273.15,
                    Eln2Config.clientConfig.classifyWithOverride(boiler.safetyValveTemperature),
                    HandbookDomain.Signal.color
                ),
                PlotBar(
                    "Tubes Soften",
                    !boiler.softeningTemperature - 273.15,
                    Eln2Config.clientConfig.classifyWithOverride(boiler.softeningTemperature),
                    HandbookDomain.Electrical.color
                ),
                PlotBar(
                    "Thermal Shock",
                    !boiler.shockTemperature - 273.15,
                    Eln2Config.clientConfig.classifyWithOverride(boiler.shockTemperature),
                    0xFFD94A26.toInt()
                ),
                PlotBar(
                    "Tubes Melt",
                    !boiler.meltingTemperature - 273.15,
                    Eln2Config.clientConfig.classifyWithOverride(boiler.meltingTemperature),
                    0xFFC62828.toInt()
                )
            )

            HandbookPlot.BarPlot(
                title = "Pressure Boiler Tube Temperature Limits",
                axisLabel = "Live Unit Display",
                minValue = 0.0,
                maxValue = 950.0,
                bars = bars,
                height = 114
            )
        },

        "diesel_engine_curve" to {
            val diesel = Eln2Petroleum.DIESEL_ENGINE_OPTIONS
            val maxRpm = (!diesel.cutoffAngularVelocity * 1.08) * 60.0 / (2.0 * PI)
            val governedRpm = !diesel.governedAngularVelocity * 60.0 / (2.0 * PI)
            val idleRpm = !diesel.idleAngularVelocity * 60.0 / (2.0 * PI)
            val crankRpm = !diesel.ignitionAngularVelocity * 60.0 / (2.0 * PI)

            val torquePoints = ArrayList<PlotPoint>()
            val powerPoints = ArrayList<PlotPoint>()
            var peakPower = 1.0
            val steps = 48

            for (step in 0..steps) {
                val rpm = maxRpm * step / steps.toDouble()
                val omega = rpm * 2.0 * PI / 60.0
                val torque = diesel.fullTorque(omega) * diesel.governorOpening(omega)
                val powerKw = torque * omega / 1000.0
                peakPower = max(peakPower, powerKw)
                torquePoints.add(PlotPoint(rpm, torque))
                powerPoints.add(PlotPoint(rpm, powerKw))
            }

            val normTorque = torquePoints.map { PlotPoint(it.x, (it.y / !diesel.peakTorque) * 100.0) }
            val normPower = powerPoints.map { PlotPoint(it.x, (it.y / peakPower) * 100.0) }

            HandbookPlot.LinePlot(
                title = "Diesel Engine Output vs Shaft Speed",
                xLabel = "Shaft Speed (RPM)",
                yLabel = "% of Peak",
                xMin = 0.0,
                xMax = maxRpm,
                yMin = 0.0,
                yMax = 108.0,
                xFormatter = { "${it.roundToInt()} RPM" },
                yFormatter = { "${it.roundToInt()}%" },
                series = listOf(
                    PlotSeries("Power (~${peakPower.roundToInt()} kW)", HandbookDomain.Electrical.color, normPower),
                    PlotSeries("Torque (${(!diesel.peakTorque).roundToInt()} N m)", HandbookDomain.Kinetic.color, normTorque, dashed = true)
                ),
                markers = listOf(
                    PlotMarker(crankRpm, "Crank", HandbookDomain.Thermal.color),
                    PlotMarker(idleRpm, "Idle", HandbookDomain.Fluid.color),
                    PlotMarker(governedRpm, "1000 RPM", HandbookDomain.Signal.color)
                ),
                bands = listOf(
                    PlotBand(idleRpm, governedRpm, "Working Band", 0x20178566)
                )
            )
        },

        "crude_boiling_ladder" to {
            val candidates = listOf(
                Triple("Naphtha", { Eln2ForgeFluids.NAPHTHA.get() }, 370.0),
                Triple("Water", { net.minecraft.world.level.material.Fluids.WATER }, 373.15),
                Triple("Kerosene", { Eln2ForgeFluids.KEROSENE.get() }, 470.0),
                Triple("Diesel", { Eln2ForgeFluids.DIESEL.get() }, 560.0),
                Triple("Lubricating Oil", { Eln2ForgeFluids.LUBRICATING_OIL.get() }, 650.0),
                Triple("Crude Oil (Start)", { Eln2ForgeFluids.CRUDE_OIL.get() }, 345.0)
            )

            val bars = candidates.map { (name, fluidSupplier, fallbackKelvin) ->
                val kelvin = try {
                    val fluid = fluidSupplier()
                    val boiling = FluidTransformationManager.transformationsByFluid[fluid]?.boiling?.temperature
                    if (boiling != null) {
                        !boiling
                    }
                    else {
                        fallbackKelvin
                    }
                }
                catch (_: Throwable) {
                    fallbackKelvin
                }

                PlotBar(
                    name,
                    kelvin - 273.15,
                    Eln2Config.clientConfig.classifyWithOverride(Quantity(kelvin, KELVIN)),
                    when (name) {
                        "Naphtha" -> 0xFF3993DD.toInt()
                        "Water" -> 0xFF2374AB.toInt()
                        "Kerosene" -> 0xFF178566.toInt()
                        "Diesel" -> 0xFFD07A12.toInt()
                        "Lubricating Oil" -> 0xFF8A5E34.toInt()
                        else -> 0xFF4F5A66.toInt()
                    }
                )
            }.sortedBy { it.value }

            val maxC = max(450.0, (bars.maxOfOrNull { it.value } ?: 450.0) * 1.1)

            HandbookPlot.BarPlot(
                title = "Boiling Points of Refinery Cuts",
                axisLabel = "Boiling Temp",
                minValue = 0.0,
                maxValue = maxC,
                bars = bars,
                height = 128
            )
        },

        "cable_power_loss" to {
            val loadPowerWatts = 24000.0
            val cableResistance = 0.05
            val currentPoints = ArrayList<PlotPoint>()
            val lossPoints = ArrayList<PlotPoint>()
            val steps = 40

            for (step in 0..steps) {
                val volts = 60.0 + 480.0 * step / steps.toDouble()
                val amps = loadPowerWatts / volts
                val lossKw = (amps * amps * cableResistance) / 1000.0
                currentPoints.add(PlotPoint(volts, (amps / 400.0) * 100.0))
                lossPoints.add(PlotPoint(volts, (lossKw / 8.0) * 100.0))
            }

            HandbookPlot.LinePlot(
                title = "Why Higher Voltage Saves Cables (24 kW Load)",
                xLabel = "Line Voltage (V)",
                yLabel = "Relative %",
                xMin = 60.0,
                xMax = 540.0,
                yMin = 0.0,
                yMax = 105.0,
                xFormatter = { "${it.roundToInt()} V" },
                yFormatter = { "${it.roundToInt()}%" },
                series = listOf(
                    PlotSeries("Cable Heat Loss (I^2 R)", HandbookDomain.Thermal.color, lossPoints),
                    PlotSeries("Cable Current (I = P / V)", HandbookDomain.Electrical.color, currentPoints, dashed = true)
                ),
                markers = listOf(
                    PlotMarker(240.0, "240 V Standard", HandbookDomain.Signal.color)
                )
            )
        },

        "flywheel_energy" to {
            val inertia = 0.5 * 1000.0 * 0.44 * 0.44
            val ironPoints = ArrayList<PlotPoint>()
            val steelPoints = ArrayList<PlotPoint>()

            for (step in 0..50) {
                val rps = 95.0 * step / 50.0
                val omega = rps * 2.0 * PI
                val megaJoules = (0.5 * inertia * omega * omega) / 1_000_000.0
                steelPoints.add(PlotPoint(rps, megaJoules))

                if (rps <= 50.0) {
                    ironPoints.add(PlotPoint(rps, megaJoules))
                }
            }

            val maxMj = (steelPoints.last().y * 1.08)

            HandbookPlot.LinePlot(
                title = "Flywheel Stored Energy vs Speed",
                xLabel = "Speed (rev/s)",
                yLabel = "MJ Stored",
                xMin = 0.0,
                xMax = 96.0,
                yMin = 0.0,
                yMax = maxMj,
                xFormatter = { "${it.roundToInt()} rev/s" },
                yFormatter = { "%.1f MJ".format(it) },
                series = listOf(
                    PlotSeries("Steel Flywheel", HandbookDomain.Electrical.color, steelPoints),
                    PlotSeries("Iron Flywheel", HandbookDomain.Kinetic.color, ironPoints, dashed = true)
                ),
                markers = listOf(
                    PlotMarker(50.0, "Iron Bursts", HandbookDomain.Thermal.color),
                    PlotMarker(95.0, "Steel Bursts", 0xFFC62828.toInt())
                )
            )
        }
    )

    fun hasSchematic(id: String): Boolean {
        return schematics.containsKey(id)
    }

    fun allSchematicIds(): Set<String> {
        return schematics.keys
    }

    fun resolveSchematic(id: String): HandbookSchematic {
        val provider = schematics[id]
            ?: return HandbookSchematic("Missing Schematic: $id", 60, emptyList(), emptyList())

        return provider()
    }

    fun hasPlot(id: String): Boolean {
        return plots.containsKey(id)
    }

    fun allPlotIds(): Set<String> {
        return plots.keys
    }

    fun resolvePlot(id: String): HandbookPlot {
        val provider = plots[id]
            ?: return HandbookPlot.BarPlot("Missing Plot: $id", "", 0.0, 1.0, emptyList(), 60)

        return provider()
    }
}
