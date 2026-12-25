package org.eln2.mc.client.handbook

import net.minecraft.world.level.material.Fluids
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.Temperature
import org.ageseries.libage.mathematics.smoothstep
import org.eln2.mc.client.handbook.HandbookDomain.*
import org.eln2.mc.common.content.FlywheelOptions
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.fluids.foundation.FluidTransformationManager
import kotlin.math.PI
import kotlin.math.min

object HandbookDiagrams {
    private const val CURVE_STEPS = 48
    private const val RADIANS_PER_SECOND_PER_RPM = 2.0 * PI / 60.0
    private const val FREEZING_POINT = 273.15
    private const val STEAM_POWER = 200_000.0
    private const val CABLE_LOAD = 24_000.0
    private const val CABLE_RESISTANCE = 0.05
    private const val CABLE_MIN_VOLTAGE = 60.0
    private const val CABLE_MAX_VOLTAGE = 540.0
    private const val DANGER_COLOR = 0xFF9C2B23.toInt()
    private const val GOOD_BAND_COLOR = 0x242F6E5B
    private const val BAD_BAND_COLOR = 0x24A6362B

    private val schematics: Map<String, () -> HandbookSchematic> = mapOf(
        "progression_roadmap" to {
            HandbookSchematic(
                title = "From the first shaft to the railgun",
                height = 144,
                nodes = listOf(
                    SchematicNode(0f, 2f, 21f, 42f, "Shafts", "Crusher, roller", Kinetic, "hand_crank"),
                    SchematicNode(26f, 2f, 21f, 42f, "Power", "Wires, motors", Electrical, "electrical_heat_engine"),
                    SchematicNode(52f, 2f, 21f, 42f, "Steel", "Coke, lathe", Thermal, "crucible_furnace"),
                    SchematicNode(78f, 2f, 22f, 42f, "Chemistry", "Resin, circuits", Fluid, "primitive_circuit"),
                    SchematicNode(78f, 56f, 22f, 42f, "Oil", "Fuel, plastics", Fluid, "pumpjack"),
                    SchematicNode(44f, 56f, 25f, 42f, "Silicon", "Crystals, MOSFETs", Electrical, "power_mosfet"),
                    SchematicNode(8f, 56f, 27f, 42f, "The far end", "Railgun, exoskeleton", Item, "railgun")
                ),
                edges = listOf(
                    SchematicEdge(listOf(21f to 23f, 26f to 23f), Neutral),
                    SchematicEdge(listOf(47f to 23f, 52f to 23f), Neutral),
                    SchematicEdge(listOf(73f to 23f, 78f to 23f), Neutral),
                    SchematicEdge(listOf(89f to 44f, 89f to 56f), Neutral),
                    SchematicEdge(listOf(78f to 77f, 69f to 77f), Neutral),
                    SchematicEdge(listOf(44f to 77f, 35f to 77f), Neutral)
                )
            )
        },

        "kinetic_drivetrain" to {
            HandbookSchematic(
                title = "A drivetrain",
                height = 116,
                nodes = listOf(
                    SchematicNode(0f, 4f, 16f, 54f, "Source", "Wheel, engine", Kinetic, "water_wheel"),
                    SchematicNode(21f, 4f, 16f, 54f, "Gearbox", "Speed or torque", Kinetic, "iron_gearbox_4"),
                    SchematicNode(42f, 4f, 16f, 54f, "Flywheel", "Steady speed", Kinetic, "iron_flywheel"),
                    SchematicNode(63f, 4f, 16f, 54f, "Clutch", "On and off", Kinetic, "friction_clutch"),
                    SchematicNode(84f, 4f, 16f, 54f, "Machine", "", Item, "primitive_kinetic_crusher")
                ),
                edges = listOf(
                    SchematicEdge(listOf(16f to 31f, 21f to 31f), Kinetic),
                    SchematicEdge(listOf(37f to 31f, 42f to 31f), Kinetic),
                    SchematicEdge(listOf(58f to 31f, 63f to 31f), Kinetic),
                    SchematicEdge(listOf(79f to 31f, 84f to 31f), Kinetic),
                    SchematicEdge(
                        listOf(71f to 90f, 71f to 58f),
                        Signal,
                        label = "Signal, 0 to 100 V",
                        labelX = 71f,
                        labelY = 88f
                    )
                ),
                legendDomains = listOf(Kinetic, Signal)
            )
        },

        "circuit_grounding" to {
            HandbookSchematic(
                title = "A circuit with two grounds",
                height = 140,
                nodes = listOf(
                    SchematicNode(2f, 2f, 24f, 44f, "Alternator", "240 V", Electrical, "alternator"),
                    SchematicNode(38f, 2f, 24f, 44f, "Fuse panel", "", Electrical, "fuse_panel"),
                    SchematicNode(74f, 2f, 24f, 44f, "Machine", "", Item, "assembler"),
                    SchematicNode(2f, 64f, 24f, 34f, "Ground", "", Neutral, "ground"),
                    SchematicNode(74f, 64f, 24f, 34f, "Ground", "", Neutral, "ground")
                ),
                edges = listOf(
                    SchematicEdge(listOf(26f to 24f, 38f to 24f), Electrical, label = "Plus", labelY = 12f),
                    SchematicEdge(listOf(62f to 24f, 74f to 24f), Electrical, label = "Plus", labelY = 12f),
                    SchematicEdge(listOf(86f to 46f, 86f to 64f), Neutral, label = "Minus"),
                    SchematicEdge(listOf(14f to 64f, 14f to 46f), Neutral, label = "Minus"),
                    SchematicEdge(listOf(74f to 81f, 26f to 81f), Neutral, label = "Through the earth", dashed = true)
                )
            )
        },

        "voltage_vs_current" to {
            val converter = "primitive_dc_to_dc_converter"

            HandbookSchematic(
                title = "Power over a long distance",
                height = 96,
                nodes = listOf(
                    SchematicNode(0f, 6f, 19f, 84f, "Source", "240 V", Electrical, "alternator"),
                    SchematicNode(24f, 6f, 19f, 84f, "Converter", "Raises it", Electrical, converter),
                    SchematicNode(57f, 6f, 19f, 84f, "Converter", "Lowers it", Electrical, converter),
                    SchematicNode(81f, 6f, 19f, 84f, "Workshop", "240 V", Item, "assembler")
                ),
                edges = listOf(
                    SchematicEdge(listOf(19f to 48f, 24f to 48f), Electrical),
                    SchematicEdge(listOf(43f to 48f, 57f to 48f), Electrical, label = "Long cable", labelY = 30f),
                    SchematicEdge(listOf(76f to 48f, 81f to 48f), Electrical)
                )
            )
        },

        "steam_power_plant" to {
            HandbookSchematic(
                title = "Pipes and shafts of a steam plant",
                height = 160,
                nodes = listOf(
                    SchematicNode(0f, 4f, 20f, 40f, "Burners", "8 to 10", Thermal, "fuel_burner"),
                    SchematicNode(32f, 4f, 22f, 40f, "Boiler", "", Fluid, "pressure_boiler"),
                    SchematicNode(76f, 4f, 24f, 40f, "Turbine", "", Kinetic, "steam_turbine"),
                    SchematicNode(76f, 66f, 24f, 32f, "Alternators", "One at each end", Electrical),
                    SchematicNode(0f, 66f, 24f, 32f, "Water", "Pump or tank", Fluid)
                ),
                edges = listOf(
                    SchematicEdge(listOf(20f to 24f, 32f to 24f), Thermal, label = "Heat", labelY = 11f),
                    SchematicEdge(listOf(54f to 14f, 76f to 14f), Fluid, label = "Steam"),
                    SchematicEdge(listOf(76f to 34f, 54f to 34f), Fluid, label = "Water"),
                    SchematicEdge(listOf(88f to 44f, 88f to 66f), Kinetic, label = "Shaft"),
                    SchematicEdge(
                        listOf(24f to 76f, 43f to 76f, 43f to 44f),
                        Fluid,
                        label = "First filling",
                        labelX = 43f,
                        labelY = 62f
                    ),
                    SchematicEdge(
                        listOf(24f to 90f, 70f to 90f, 70f to 54f, 80f to 54f, 80f to 44f),
                        Fluid,
                        label = "Cooling water",
                        labelX = 54f,
                        labelY = 90f,
                        dashed = true
                    )
                ),
                legendDomains = listOf(Thermal, Fluid, Kinetic, Electrical)
            )
        },

        "pipe_network" to {
            val extractionValve = "fluid_pipe_extraction_valve"
            val insertionValve = "fluid_pipe_insertion_valve"

            HandbookSchematic(
                title = "A pipe with a direction",
                height = 92,
                nodes = listOf(
                    SchematicNode(0f, 6f, 18f, 86f, "Tank", "", Fluid, "iron_tank"),
                    SchematicNode(25f, 6f, 22f, 86f, "Extraction valve", "Takes out", Neutral, extractionValve),
                    SchematicNode(54f, 6f, 22f, 86f, "Insertion valve", "Puts in", Neutral, insertionValve),
                    SchematicNode(83f, 6f, 17f, 86f, "Machine", "", Item, "stirred_reactor")
                ),
                edges = listOf(
                    SchematicEdge(listOf(18f to 49f, 25f to 49f), Fluid),
                    SchematicEdge(listOf(47f to 49f, 54f to 49f), Fluid),
                    SchematicEdge(listOf(76f to 49f, 83f to 49f), Fluid)
                )
            )
        },

        "chemistry_bakelite" to {
            HandbookSchematic(
                title = "The way to bakelite",
                height = 150,
                nodes = listOf(
                    SchematicNode(0f, 2f, 22f, 42f, "Methanol", "From wood gas", Fluid, "coke_oven"),
                    SchematicNode(29f, 2f, 24f, 42f, "Formaldehyde", "", Fluid, "stirred_reactor"),
                    SchematicNode(0f, 54f, 22f, 42f, "Creosote, lye", "From coal and brine", Fluid),
                    SchematicNode(29f, 54f, 24f, 42f, "Phenol", "", Fluid, "stirred_reactor"),
                    SchematicNode(60f, 28f, 18f, 42f, "Resin", "", Item, "phenolic_resin"),
                    SchematicNode(83f, 28f, 17f, 42f, "Bakelite", "", Item, "bakelite")
                ),
                edges = listOf(
                    SchematicEdge(listOf(22f to 23f, 29f to 23f), Fluid),
                    SchematicEdge(listOf(22f to 75f, 29f to 75f), Fluid),
                    SchematicEdge(listOf(53f to 23f, 57f to 23f, 57f to 40f, 60f to 40f), Fluid),
                    SchematicEdge(listOf(53f to 75f, 57f to 75f, 57f to 58f, 60f to 58f), Fluid),
                    SchematicEdge(listOf(78f to 49f, 83f to 49f), Item)
                ),
                legendDomains = listOf(Fluid, Item)
            )
        },

        "oil_fractionation" to {
            HandbookSchematic(
                title = "From the well to the products",
                height = 164,
                nodes = listOf(
                    SchematicNode(0f, 30f, 20f, 38f, "Pumpjack", "", Kinetic, "pumpjack"),
                    SchematicNode(30f, 4f, 20f, 90f, "Column", "", Thermal, "fractionating_tray"),
                    SchematicNode(62f, 0f, 38f, 21f, "Gas and naphtha", "Plastics and rubber", Fluid),
                    SchematicNode(62f, 26f, 38f, 21f, "Kerosene and diesel", "Engines and vehicles", Fluid),
                    SchematicNode(62f, 52f, 38f, 21f, "Lubricating oil", "Bearings", Fluid),
                    SchematicNode(62f, 78f, 38f, 21f, "Bitumen", "Asphalt", Fluid)
                ),
                edges = listOf(
                    SchematicEdge(listOf(20f to 49f, 30f to 49f), Fluid),
                    SchematicEdge(listOf(50f to 11f, 62f to 11f), Fluid),
                    SchematicEdge(listOf(50f to 37f, 62f to 37f), Fluid),
                    SchematicEdge(listOf(50f to 63f, 62f to 63f), Fluid),
                    SchematicEdge(listOf(50f to 88f, 62f to 88f), Fluid)
                )
            )
        },

        "silicon_refinement" to {
            val gasFurnace = "controlled_atmosphere_furnace"

            HandbookSchematic(
                title = "How silicon gets clean",
                height = 170,
                nodes = listOf(
                    SchematicNode(0f, 16f, 19f, 38f, "Arc furnace", "Raw silicon", Electrical, "arc_furnace"),
                    SchematicNode(26f, 16f, 20f, 38f, "Reactor", "", Fluid, "stirred_reactor"),
                    SchematicNode(53f, 16f, 20f, 38f, "Distillation", "", Thermal, "insulated_distillation_module"),
                    SchematicNode(80f, 16f, 20f, 38f, "Gas furnace", "Polysilicon", Electrical, gasFurnace),
                    SchematicNode(76f, 64f, 24f, 34f, "Crystal puller", "", Electrical, "crystal_puller"),
                    SchematicNode(42f, 64f, 24f, 34f, "Lathe", "Wafers", Kinetic, "silicon_wafer"),
                    SchematicNode(8f, 64f, 24f, 34f, "Electronics", "", Item, "power_module")
                ),
                edges = listOf(
                    SchematicEdge(listOf(19f to 35f, 26f to 35f), Item),
                    SchematicEdge(listOf(46f to 35f, 53f to 35f), Fluid),
                    SchematicEdge(listOf(73f to 35f, 80f to 35f), Fluid),
                    SchematicEdge(
                        listOf(90f to 16f, 90f to 6f, 36f to 6f, 36f to 16f),
                        Fluid,
                        label = "Hydrogen chloride",
                        labelX = 63f,
                        labelY = 6f,
                        dashed = true
                    ),
                    SchematicEdge(listOf(88f to 54f, 88f to 64f), Item),
                    SchematicEdge(listOf(76f to 81f, 66f to 81f), Item),
                    SchematicEdge(listOf(42f to 81f, 32f to 81f), Item)
                ),
                legendDomains = listOf(Item, Fluid)
            )
        },

        "signal_pid_loop" to {
            HandbookSchematic(
                title = "A controller holds the temperature",
                height = 132,
                nodes = listOf(
                    SchematicNode(0f, 6f, 23f, 46f, "Pyrometer", "Measures", Signal, "pyrometer"),
                    SchematicNode(38f, 6f, 24f, 46f, "PID controller", "Decides", Signal, "signal_pid"),
                    SchematicNode(77f, 6f, 23f, 46f, "Burner", "Heats", Thermal, "fuel_burner")
                ),
                edges = listOf(
                    SchematicEdge(listOf(23f to 29f, 38f to 29f), Signal, label = "Signal", labelY = 15f),
                    SchematicEdge(listOf(62f to 29f, 77f to 29f), Signal, label = "Signal", labelY = 15f),
                    SchematicEdge(
                        listOf(88f to 52f, 88f to 80f, 11f to 80f, 11f to 52f),
                        Thermal,
                        label = "The machine gets hotter or colder",
                        labelX = 50f,
                        labelY = 80f,
                        dashed = true
                    )
                ),
                legendDomains = listOf(Signal, Thermal)
            )
        }
    )

    private fun bar(label: String, temperature: Quantity<Temperature>, color: Int) =
        PlotBar(label, !temperature, HandbookValues.temperature(temperature), color)

    private fun sample(start: Double, end: Double, function: (Double) -> Double) = (0..CURVE_STEPS).map { step ->
        val position = start + (end - start) * step / CURVE_STEPS
        PlotPoint(position, function(position))
    }

    private fun flywheelCurve(options: FlywheelOptions): List<PlotPoint> {
        return sample(0.0, HandbookValues.rpm(options.burstAngularVelocity)) { rpm ->
            val angularVelocity = rpm * RADIANS_PER_SECOND_PER_RPM
            0.5 * !options.inertia * angularVelocity * angularVelocity / 1e6
        }
    }

    private fun outputPlot(
        title: String,
        maxSpeed: Double,
        maxPower: Double,
        maxTorque: Double,
        torque: (Double) -> Double,
        markers: List<PlotMarker>,
        bands: List<PlotBand>
    ) = HandbookPlot.LinePlot(
        title = title,
        xLabel = "Shaft speed (RPM)",
        yLabel = "",
        xMin = 0.0,
        xMax = maxSpeed,
        yMin = 0.0,
        yMax = maxPower,
        xUnit = "RPM",
        yUnit = "",
        series = listOf(
            PlotSeries("Power (kW)", Electrical.color, sample(0.0, maxSpeed) {
                torque(it * RADIANS_PER_SECOND_PER_RPM) * it * RADIANS_PER_SECOND_PER_RPM / 1000.0
            }),
            PlotSeries("Torque (% of the highest)", Kinetic.color, sample(0.0, maxSpeed) {
                torque(it * RADIANS_PER_SECOND_PER_RPM) / maxTorque * 100.0
            }, dashed = true)
        ),
        markers = markers,
        bands = bands,
        height = 148
    )

    private val plots: Map<String, () -> HandbookPlot> = mapOf(
        "steam_turbine_curve" to {
            val model = Eln2SteamTurbine.STEAM_TURBINE_MODEL
            val governorStart = !model.governorOpenAngularVelocity
            val governorEnd = !model.governorClosedAngularVelocity

            outputPlot(
                title = "Steam turbine with steam for 200 kW",
                maxSpeed = HandbookValues.rpm(model.governorClosedAngularVelocity) * 1.1,
                maxPower = 220.0,
                maxTorque = !model.maxTorque,
                torque = { angularVelocity ->
                    val closing = smoothstep((angularVelocity - governorStart) / (governorEnd - governorStart))
                    val power = STEAM_POWER * (1.0 - closing) * model.torqueShare(angularVelocity)
                    min(power / !model.ratedAngularVelocity, !model.maxTorque)
                },
                markers = listOf(
                    PlotMarker(HandbookValues.rpm(model.ratedAngularVelocity), "Best speed", Signal.color)
                ),
                bands = listOf(
                    PlotBand(
                        HandbookValues.rpm(model.governorOpenAngularVelocity),
                        HandbookValues.rpm(model.governorClosedAngularVelocity),
                        "Governor",
                        BAD_BAND_COLOR
                    )
                )
            )
        },

        "pressure_boiler_envelope" to {
            val boiler = Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS

            HandbookPlot.BarPlot(
                title = "Temperature of the tubes",
                axisLabel = "",
                minValue = FREEZING_POINT,
                maxValue = !boiler.meltingTemperature,
                bars = listOf(
                    bar("Boiling water", Quantity(250.0, CELSIUS), Fluid.color),
                    bar("Safety valve opens", boiler.safetyValveTemperature, Signal.color),
                    bar("Tubes get soft", boiler.softeningTemperature, Electrical.color),
                    bar("Water bursts them", boiler.shockTemperature, Thermal.color),
                    bar("Tubes melt", boiler.meltingTemperature, DANGER_COLOR)
                ),
                height = 98
            )
        },

        "diesel_engine_curve" to {
            val engine = Eln2Petroleum.DIESEL_ENGINE_OPTIONS

            outputPlot(
                title = "Diesel engine",
                maxSpeed = HandbookValues.rpm(engine.cutoffAngularVelocity) * 1.08,
                maxPower = 110.0,
                maxTorque = !engine.peakTorque,
                torque = { engine.fullTorque(it) * engine.governorOpening(it) },
                markers = listOf(
                    PlotMarker(HandbookValues.rpm(engine.ignitionAngularVelocity), "Starts", Thermal.color)
                ),
                bands = listOf(
                    PlotBand(
                        HandbookValues.rpm(engine.idleAngularVelocity),
                        HandbookValues.rpm(engine.governedAngularVelocity),
                        "Runs here",
                        GOOD_BAND_COLOR
                    )
                )
            )
        },

        "crude_boiling_ladder" to {
            val products = listOf(
                Triple("Naphtha", Eln2ForgeFluids.NAPHTHA.get(), Fluid.color),
                Triple("Water, to compare", Fluids.WATER, Neutral.color),
                Triple("Kerosene", Eln2ForgeFluids.KEROSENE.get(), Signal.color),
                Triple("Diesel", Eln2ForgeFluids.DIESEL.get(), Electrical.color),
                Triple("Lubricating oil", Eln2ForgeFluids.LUBRICATING_OIL.get(), Item.color)
            )

            val bars = products.mapNotNull { (label, fluid, color) ->
                FluidTransformationManager.transformationsByFluid[fluid]?.boiling?.let {
                    bar(label, it.temperature, color)
                }
            }

            HandbookPlot.BarPlot(
                title = "Boiling points",
                axisLabel = "",
                minValue = FREEZING_POINT,
                maxValue = (bars.maxOfOrNull { it.value } ?: FREEZING_POINT) + 20.0,
                bars = bars,
                height = 98
            )
        },

        "cable_power_loss" to {
            HandbookPlot.LinePlot(
                title = "Power lost in a cable that feeds 24 kW",
                xLabel = "Voltage (V)",
                yLabel = "Loss in kW",
                xMin = CABLE_MIN_VOLTAGE,
                xMax = CABLE_MAX_VOLTAGE,
                yMin = 0.0,
                yMax = 8.5,
                xUnit = "V",
                yUnit = "kW",
                series = listOf(
                    PlotSeries("Loss at 0.05 ohms", Thermal.color, sample(CABLE_MIN_VOLTAGE, CABLE_MAX_VOLTAGE) {
                        val current = CABLE_LOAD / it
                        current * current * CABLE_RESISTANCE / 1000.0
                    })
                ),
                markers = listOf(
                    PlotMarker(120.0, "120 V loses 2 kW", Electrical.color),
                    PlotMarker(240.0, "240 V loses 0.5 kW", Signal.color)
                )
            )
        },

        "flywheel_energy" to {
            val steel = flywheelCurve(Eln2Kinetic.STEEL_FLYWHEEL_OPTIONS)
            val iron = flywheelCurve(Eln2Kinetic.IRON_FLYWHEEL_OPTIONS)

            HandbookPlot.LinePlot(
                title = "Energy in a flywheel",
                xLabel = "Shaft speed (RPM)",
                yLabel = "Energy in MJ",
                xMin = 0.0,
                xMax = steel.last().x * 1.03,
                yMin = 0.0,
                yMax = steel.last().y * 1.1,
                xUnit = "RPM",
                yUnit = "MJ",
                series = listOf(
                    PlotSeries("Steel", Electrical.color, steel),
                    PlotSeries("Iron", Kinetic.color, iron, dashed = true)
                ),
                markers = listOf(
                    PlotMarker(iron.last().x, "Iron bursts", Thermal.color),
                    PlotMarker(steel.last().x, "Steel bursts", DANGER_COLOR)
                )
            )
        }
    )

    val schematicIds: Set<String> get() = schematics.keys
    val plotIds: Set<String> get() = plots.keys

    fun resolveSchematic(id: String): HandbookSchematic {
        return schematics[id]?.invoke() ?: error("Unknown handbook schematic '$id'")
    }

    fun resolvePlot(id: String): HandbookPlot {
        return plots[id]?.invoke() ?: error("Unknown handbook plot '$id'")
    }
}
