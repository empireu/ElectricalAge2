package org.eln2.mc.client.handbook

import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.Quantity
import org.eln2.mc.Eln2Config
import org.eln2.mc.LOG
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.fluids.foundation.FluidTransformationManager
import org.ageseries.libage.mathematics.smoothstep
import java.util.Locale
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object HandbookDiagrams {
    private fun risingRamp(value: Double, start: Double, end: Double): Double {
        return smoothstep((value - start) / (end - start))
    }

    private val schematics: Map<String, () -> HandbookSchematic> = mapOf(
        "progression_roadmap" to {
            HandbookSchematic(
                title = "Tech Progression Roadmap",
                height = 124,
                nodes = listOf(
                    SchematicNode(2f, 14f, 20f, 34f, "1. Kinetic", "Crank, Crusher", HandbookDomain.Kinetic, "hand_crank"),
                    SchematicNode(28f, 14f, 20f, 34f, "2. Power", "Wires & TEG", HandbookDomain.Electrical, "electrical_heat_engine"),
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
                    SchematicNode(26f, 24f, 18f, 44f, "Gearbox", "Speed / Torque", HandbookDomain.Kinetic, "iron_gearbox_4"),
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
                    SchematicEdge(listOf(58f to 28f, 68f to 32f), HandbookDomain.Electrical, label = "+ Supply", labelX = 63f, labelY = 18f),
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
                    SchematicNode(2f, 12f, 22f, 34f, "8-10 Burners", "830 C Setpoint", HandbookDomain.Thermal, "fuel_burner"),
                    SchematicNode(30f, 12f, 24f, 34f, "Pressure Boiler", "HP Steam", HandbookDomain.Thermal, "pressure_boiler"),
                    SchematicNode(62f, 12f, 26f, 34f, "Steam Turbine", "Up to 200 kW", HandbookDomain.Kinetic, "steam_turbine"),
                    SchematicNode(62f, 62f, 26f, 30f, "2x Alternators", "400 V for 200 kW", HandbookDomain.Electrical, "alternator"),
                    SchematicNode(8f, 64f, 28f, 28f, "Water Pump", "Cold Water", HandbookDomain.Fluid, "centrifugal_pump")
                ),
                edges = listOf(
                    SchematicEdge(listOf(24f to 29f, 30f to 29f), HandbookDomain.Thermal, label = "Heat", labelX = 27f, labelY = 12f),
                    SchematicEdge(listOf(54f to 26f, 62f to 26f), HandbookDomain.Fluid, label = "HP Steam", labelX = 58f, labelY = 14f),
                    SchematicEdge(listOf(75f to 46f, 75f to 62f), HandbookDomain.Kinetic, label = "Shaft", labelX = 83f, labelY = 54f),
                    SchematicEdge(listOf(62f to 38f, 42f to 52f, 42f to 46f), HandbookDomain.Fluid, label = "Return Water", labelX = 50f, labelY = 54f),
                    SchematicEdge(listOf(36f to 76f, 56f to 76f, 56f to 42f, 62f to 42f), HandbookDomain.Fluid, label = "Cooling Pipe", labelX = 47f, labelY = 89f, dashed = true)
                ),
                legendDomains = listOf(HandbookDomain.Thermal, HandbookDomain.Fluid, HandbookDomain.Kinetic, HandbookDomain.Electrical)
            )
        },

        "pipe_network" to {
            HandbookSchematic(
                title = "Fluid Pipes and Optional Direction Valves",
                height = 104,
                nodes = listOf(
                    SchematicNode(2f, 22f, 20f, 46f, "Iron Tank", "Source", HandbookDomain.Fluid, "iron_tank"),
                    SchematicNode(28f, 28f, 16f, 34f, "Extract", "Optional Gate", HandbookDomain.Item, "fluid_pipe_extraction_valve"),
                    SchematicNode(50f, 28f, 18f, 34f, "Fluid Pipe", "20 / 2000 mB/s", HandbookDomain.Fluid, "fluid_pipe"),
                    SchematicNode(74f, 22f, 24f, 46f, "Machine", "Insert Gate", HandbookDomain.Fluid, "fluid_pipe_insertion_valve")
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
                title = "Electrolysis Cell Ports (Two Side Port Blocks)",
                height = 114,
                nodes = listOf(
                    SchematicNode(2f, 32f, 22f, 36f, "DC Power", "Resistive Load", HandbookDomain.Electrical, "alternator"),
                    SchematicNode(29f, 18f, 29f, 60f, "Electrolysis", "2x Graphite + Sep.", HandbookDomain.Fluid, "electrolysis"),
                    SchematicNode(67f, 12f, 31f, 32f, "Top Face (UP)", "Gas Out (H2 / O2 / Cl2)", HandbookDomain.Thermal),
                    SchematicNode(67f, 54f, 31f, 32f, "Front / Back / Down", "Liquid In/Out & Solids", HandbookDomain.Fluid)
                ),
                edges = listOf(
                    SchematicEdge(listOf(24f to 50f, 29f to 50f), HandbookDomain.Electrical),
                    SchematicEdge(listOf(58f to 34f, 67f to 28f), HandbookDomain.Thermal, label = "Top", labelX = 63f, labelY = 18f),
                    SchematicEdge(listOf(58f to 62f, 67f to 70f), HandbookDomain.Fluid, label = "Sides", labelX = 63f, labelY = 82f)
                ),
                legendDomains = listOf(HandbookDomain.Electrical, HandbookDomain.Fluid, HandbookDomain.Thermal)
            )
        },

        "chemistry_bakelite" to {
            HandbookSchematic(
                title = "Bakelite & Circuit Board Synthesis",
                height = 122,
                nodes = listOf(
                    SchematicNode(2f, 10f, 22f, 32f, "8 Logs -> Charcoal", "Wood Gas -> MeOH", HandbookDomain.Thermal, "coke_oven"),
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
                    SchematicNode(72f, 62f, 26f, 30f, "Crystal Puller", "8 Si + P Dust, 2m", HandbookDomain.Electrical, "crystal_puller"),
                    SchematicNode(38f, 62f, 28f, 30f, "Lathe + Wafer", "Clean & Dope", HandbookDomain.Kinetic, "silicon_wafer"),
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
                title = "0-100 V Control Loop",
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
                title = "Vehicle Parts and Repairs",
                height = 110,
                nodes = listOf(
                    SchematicNode(2f, 24f, 22f, 44f, "Fuel Tank", "Diesel Bucket", HandbookDomain.Fluid),
                    SchematicNode(30f, 24f, 22f, 44f, "Engine", "Critical Part", HandbookDomain.Thermal, "diesel_engine"),
                    SchematicNode(58f, 12f, 20f, 32f, "4x Tires", "Flat = Slower", HandbookDomain.Kinetic),
                    SchematicNode(58f, 52f, 20f, 32f, "Body / Glass", "Critical Hull", HandbookDomain.Neutral, "armored_car"),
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
            val referenceSteamPowerWatts = 200_000.0

            val torquePoints = ArrayList<PlotPoint>()
            val powerPoints = ArrayList<PlotPoint>()
            val steps = 48

            for (step in 0..steps) {
                val rpm = maxRpm * step / steps.toDouble()
                val omega = rpm * 2.0 * PI / 60.0
                val gov = 1.0 - risingRamp(omega, !model.governorOpenAngularVelocity, !model.governorClosedAngularVelocity)
                val availablePower = referenceSteamPowerWatts * gov
                val torque = min(availablePower * model.torqueShare(omega) / ratedSpeed, maxTorque)
                val powerKw = (torque * omega) / 1000.0

                torquePoints.add(PlotPoint(rpm, (torque / maxTorque) * 100.0))
                powerPoints.add(PlotPoint(rpm, (powerKw / 200.0) * 100.0))
            }

            HandbookPlot.LinePlot(
                title = "Steam Turbine Performance (at 200 kW Steam Supply)",
                xLabel = "Shaft Speed (RPM)",
                yLabel = "% of Rated",
                xMin = 0.0,
                xMax = maxRpm,
                yMin = 0.0,
                yMax = 120.0,
                xFormatter = { "${it.roundToInt()} RPM" },
                yFormatter = { "${it.roundToInt()}%" },
                series = listOf(
                    PlotSeries("Power (200 kW ref)", HandbookDomain.Electrical.color, powerPoints),
                    PlotSeries("Torque (${maxTorque.roundToInt()} N m cap)", HandbookDomain.Kinetic.color, torquePoints, dashed = true)
                ),
                markers = listOf(
                    PlotMarker(ratedRpm, "Best ${ratedRpm.roundToInt()} RPM", HandbookDomain.Signal.color),
                    PlotMarker(govOpenRpm, "Governor", HandbookDomain.Thermal.color)
                ),
                bands = listOf(
                    PlotBand(ratedRpm * 0.85, ratedRpm * 1.15, "Sweet Spot", 0x242F6E5B),
                    PlotBand(govOpenRpm, govClosedRpm, "Throttle", 0x24A6362B)
                ),
                height = 148
            )
        },

        "pressure_boiler_envelope" to {
            val boiler = Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS
            val workingSteamTemp = Quantity(250.0, CELSIUS)
            val bars = listOf(
                PlotBar(
                    "Working Steam",
                    !workingSteamTemp,
                    Eln2Config.clientConfig.classifyWithOverride(workingSteamTemp),
                    HandbookDomain.Fluid.color
                ),
                PlotBar(
                    "Safety Valve",
                    !boiler.safetyValveTemperature,
                    Eln2Config.clientConfig.classifyWithOverride(boiler.safetyValveTemperature),
                    HandbookDomain.Signal.color
                ),
                PlotBar(
                    "Tubes Soften",
                    !boiler.softeningTemperature,
                    Eln2Config.clientConfig.classifyWithOverride(boiler.softeningTemperature),
                    HandbookDomain.Electrical.color
                ),
                PlotBar(
                    "Thermal Shock",
                    !boiler.shockTemperature,
                    Eln2Config.clientConfig.classifyWithOverride(boiler.shockTemperature),
                    0xFFB84928.toInt()
                ),
                PlotBar(
                    "Tubes Melt",
                    !boiler.meltingTemperature,
                    Eln2Config.clientConfig.classifyWithOverride(boiler.meltingTemperature),
                    0xFF9C2B23.toInt()
                )
            )

            HandbookPlot.BarPlot(
                title = "Pressure Boiler Tube Temperature Limits",
                axisLabel = "Temperature",
                minValue = 273.15,
                maxValue = !boiler.meltingTemperature + 50.0,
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
                yMax = 120.0,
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
                    PlotBand(idleRpm, governedRpm, "Working Band", 0x202F6E5B)
                )
            )
        },

        "crude_boiling_ladder" to {
            val candidates = listOf(
                Triple("Crude Oil (Start)", { Eln2ForgeFluids.CRUDE_OIL.get() }, 333.15),
                Triple("Naphtha", { Eln2ForgeFluids.NAPHTHA.get() }, 350.0),
                Triple("Water", { net.minecraft.world.level.material.Fluids.WATER }, 373.15),
                Triple("Kerosene", { Eln2ForgeFluids.KEROSENE.get() }, 425.0),
                Triple("Diesel", { Eln2ForgeFluids.DIESEL.get() }, 450.0),
                Triple("Lubricating Oil", { Eln2ForgeFluids.LUBRICATING_OIL.get() }, 600.0)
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
                catch (exception: Throwable) {
                    LOG.debug("Boiling point lookup fell back for {}: {}", name, exception.message)
                    fallbackKelvin
                }

                PlotBar(
                    name,
                    kelvin,
                    Eln2Config.clientConfig.classifyWithOverride(Quantity(kelvin, KELVIN)),
                    when (name) {
                        "Naphtha" -> 0xFF3E78A3.toInt()
                        "Water" -> 0xFF27638C.toInt()
                        "Kerosene" -> 0xFF2F6E5B.toInt()
                        "Diesel" -> 0xFFB06210.toInt()
                        "Lubricating Oil" -> 0xFF7D5834.toInt()
                        else -> 0xFF525860.toInt()
                    }
                )
            }.sortedBy { it.value }

            val maxKelvin = max(700.0, (bars.maxOfOrNull { it.value } ?: 700.0) + 40.0)

            HandbookPlot.BarPlot(
                title = "Boiling Points of Refinery Cuts",
                axisLabel = "Boiling Temp",
                minValue = 273.15,
                maxValue = maxKelvin,
                bars = bars,
                height = 128
            )
        },

        "cable_power_loss" to {
            val loadPowerWatts = 24000.0
            val cableResistance = 0.05
            val lossPoints = ArrayList<PlotPoint>()
            val steps = 40

            for (step in 0..steps) {
                val volts = 60.0 + 480.0 * step / steps.toDouble()
                val amps = loadPowerWatts / volts
                val lossKw = (amps * amps * cableResistance) / 1000.0
                lossPoints.add(PlotPoint(volts, lossKw))
            }

            HandbookPlot.LinePlot(
                title = "Cable Heat Loss vs Voltage (24 kW Load, 0.05 Ohm Line)",
                xLabel = "Line Voltage (V)",
                yLabel = "Loss (kW)",
                xMin = 60.0,
                xMax = 540.0,
                yMin = 0.0,
                yMax = 8.4,
                xFormatter = { "${it.roundToInt()} V" },
                yFormatter = { String.format(Locale.ROOT, "%.2f kW", it) },
                series = listOf(
                    PlotSeries("Cable Heat Loss (I^2 R)", HandbookDomain.Thermal.color, lossPoints)
                ),
                markers = listOf(
                    PlotMarker(120.0, "120 V (2.0 kW)", HandbookDomain.Electrical.color),
                    PlotMarker(240.0, "240 V (0.5 kW)", HandbookDomain.Signal.color)
                )
            )
        },

        "flywheel_energy" to {
            val ironOptions = Eln2Kinetic.IRON_FLYWHEEL_OPTIONS
            val steelOptions = Eln2Kinetic.STEEL_FLYWHEEL_OPTIONS
            val ironBurstRps = !ironOptions.burstAngularVelocity / (2.0 * PI)
            val steelBurstRps = !steelOptions.burstAngularVelocity / (2.0 * PI)
            val ironInertia = !ironOptions.inertia
            val steelInertia = !steelOptions.inertia
            val ironPoints = ArrayList<PlotPoint>()
            val steelPoints = ArrayList<PlotPoint>()

            for (step in 0..50) {
                val rps = steelBurstRps * step / 50.0
                val omega = rps * 2.0 * PI
                val steelMj = (0.5 * steelInertia * omega * omega) / 1_000_000.0
                steelPoints.add(PlotPoint(rps, steelMj))

                if (rps <= ironBurstRps) {
                    val ironMj = (0.5 * ironInertia * omega * omega) / 1_000_000.0
                    ironPoints.add(PlotPoint(rps, ironMj))
                }
            }

            val maxMj = (steelPoints.last().y * 1.12)

            HandbookPlot.LinePlot(
                title = "Flywheel Stored Energy vs Speed",
                xLabel = "Speed (rev/s)",
                yLabel = "MJ Stored",
                xMin = 0.0,
                xMax = steelBurstRps + 1.0,
                yMin = 0.0,
                yMax = maxMj,
                xFormatter = { "${it.roundToInt()} rev/s" },
                yFormatter = { String.format(Locale.ROOT, "%.1f MJ", it) },
                series = listOf(
                    PlotSeries("Steel Flywheel", HandbookDomain.Electrical.color, steelPoints),
                    PlotSeries("Iron Flywheel", HandbookDomain.Kinetic.color, ironPoints, dashed = true)
                ),
                markers = listOf(
                    PlotMarker(ironBurstRps, "Iron Bursts", HandbookDomain.Thermal.color),
                    PlotMarker(steelBurstRps, "Steel Bursts", 0xFF9C2B23.toInt())
                )
            )
        }
    )

    fun hasSchematic(id: String): Boolean {
        return schematics.containsKey(id)
    }

    fun resolveSchematic(id: String): HandbookSchematic {
        val provider = schematics[id]
            ?: return HandbookSchematic("Missing Schematic: $id", 60, emptyList(), emptyList())

        return provider()
    }

    fun hasPlot(id: String): Boolean {
        return plots.containsKey(id)
    }

    fun resolvePlot(id: String): HandbookPlot {
        val provider = plots[id]
            ?: return HandbookPlot.BarPlot("Missing Plot: $id", "", 0.0, 1.0, emptyList(), 60)

        return provider()
    }
}
