package org.eln2.mc.client.handbook

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.world.item.ItemStack
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.common.content.PumpjackLinkage
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Processing
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object Handbook3DScenes {
    private fun spinAroundX(pivotY: Double, pivotZ: Double, radiansPerSecond: Double): (PoseStack, Float) -> Unit {
        return { pose, seconds ->
            pose.translate(0.0, pivotY, pivotZ)
            pose.mulPose(Axis.XP.rotation((seconds * radiansPerSecond).toFloat()))
            pose.translate(0.0, -pivotY, -pivotZ)
        }
    }

    private fun spinAroundY(pivotX: Double, pivotZ: Double, radiansPerSecond: Double): (PoseStack, Float) -> Unit {
        return { pose, seconds ->
            pose.translate(pivotX, 0.0, pivotZ)
            pose.mulPose(Axis.YP.rotation((seconds * radiansPerSecond).toFloat()))
            pose.translate(-pivotX, 0.0, -pivotZ)
        }
    }

    private fun spinAroundZ(pivotX: Double, pivotY: Double, radiansPerSecond: Double): (PoseStack, Float) -> Unit {
        return { pose, seconds ->
            pose.translate(pivotX, pivotY, 0.0)
            pose.mulPose(Axis.ZP.rotation((seconds * radiansPerSecond).toFloat()))
            pose.translate(-pivotX, -pivotY, 0.0)
        }
    }

    private fun partial(
        model: () -> PartialModel,
        x: Float = 0.0f,
        y: Float = 0.0f,
        z: Float = 0.0f,
        scale: Float = 1.0f,
        yaw: Float = 0.0f,
        translucent: Boolean = false,
        r: Float = 1.0f,
        g: Float = 1.0f,
        b: Float = 1.0f,
        animation: ((PoseStack, Float) -> Unit)? = null,
        worldX: Float = 0.0f,
        worldY: Float = 0.0f,
        worldZ: Float = 0.0f
    ) = Handbook3DPart.PartialModelPart(x, y, z, model, scale, yaw, translucent, r, g, b, animation, worldX, worldY, worldZ)

    private val scenes: Map<String, () -> Handbook3DScene> = mapOf(
        "steam_turbine" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.STEAM_TURBINE_BODY }, x = -1.0f, z = -2.0f, scale = 2.0f),
                    partial(
                        { FlwModels.STEAM_TURBINE_ROTOR },
                        x = -1.0f,
                        z = -2.0f,
                        scale = 2.0f,
                        animation = spinAroundX(1.5, -0.5, 4.5)
                    )
                ),
                callouts = listOf(
                    HandbookPortCallout(-1.0f, 1.5f, -0.5f, HandbookDomain.Kinetic, "Shaft L", "Connect alternator or shaft on West side"),
                    HandbookPortCallout(3.0f, 1.5f, -0.5f, HandbookDomain.Kinetic, "Shaft R", "Connect second alternator on East side"),
                    HandbookPortCallout(-1.0f, 0.5f, -0.5f, HandbookDomain.Fluid, "Steam In", "High-pressure steam inlet from boiler"),
                    HandbookPortCallout(3.0f, 0.5f, -0.5f, HandbookDomain.Fluid, "Water Out", "Condensed return water back to boiler"),
                    HandbookPortCallout(1.5f, 0.5f, 1.0f, HandbookDomain.Fluid, "Coolant In", "Separate cold water supply pipe"),
                    HandbookPortCallout(1.0f, 0.5f, -2.0f, HandbookDomain.Thermal, "Heat Out", "Two rear copper ports for radiators")
                ),
                center = Vector3f(1.0f, 1.3f, -0.5f),
                defaultYaw = -32.0f,
                defaultPitch = 24.0f,
                defaultScale = 26.0f,
                height = 160
            )
        },

        "pressure_boiler" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.PRESSURE_BOILER_BODY }, x = -1.0f, z = -3.0f, scale = 2.0f),
                    partial({ FlwModels.PRESSURE_BOILER_TUBES }, x = -1.0f, z = -3.0f, scale = 2.0f, r = 1.0f, g = 0.42f, b = 0.16f)
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 3.0f, -1.5f, HandbookDomain.Fluid, "Steam Out", "Top center port outputs high-pressure steam"),
                    HandbookPortCallout(0.5f, 0.5f, -4.0f, HandbookDomain.Fluid, "Water In", "Back port takes feedwater (keep full!)"),
                    HandbookPortCallout(-1.0f, 0.5f, -1.5f, HandbookDomain.Thermal, "Burners L", "Place up to 4 Fuel Burners along this side"),
                    HandbookPortCallout(2.0f, 0.5f, -1.5f, HandbookDomain.Thermal, "Burners R", "Place up to 4 Fuel Burners along this side"),
                    HandbookPortCallout(0.5f, 0.6f, 1.0f, HandbookDomain.Signal, "Comparator", "Redstone comparator reads water level at front")
                ),
                center = Vector3f(0.5f, 1.3f, -1.5f),
                defaultYaw = -38.0f,
                defaultPitch = 24.0f,
                defaultScale = 23.0f,
                height = 160
            )
        },

        "steam_plant_setup" to {
            val parts = ArrayList<Handbook3DPart>()

            parts.add(partial({ FlwModels.PRESSURE_BOILER_BODY }, x = -1.0f, z = -3.0f, scale = 2.0f))
            parts.add(partial({ FlwModels.PRESSURE_BOILER_TUBES }, x = -1.0f, z = -3.0f, scale = 2.0f, r = 1.0f, g = 0.48f, b = 0.18f))

            for (z in -3..0) {
                parts.add(Handbook3DPart.BlockModelPart(-2.0f, 0.0f, z.toFloat(), { Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get().defaultBlockState() }, yawDegrees = 90.0f))
                parts.add(Handbook3DPart.BlockModelPart(2.0f, 0.0f, z.toFloat(), { Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get().defaultBlockState() }, yawDegrees = -90.0f))
            }

            parts.add(partial({ FlwModels.STEAM_TURBINE_BODY }, x = -1.0f, z = -2.0f, scale = 2.0f, worldX = 5.0f))
            parts.add(
                partial(
                    { FlwModels.STEAM_TURBINE_ROTOR },
                    x = -1.0f,
                    z = -2.0f,
                    scale = 2.0f,
                    animation = spinAroundX(1.5, -0.5, 4.5),
                    worldX = 5.0f
                )
            )
            parts.add(partial({ FlwModels.ALTERNATOR_BODY }, worldX = 8.0f, worldY = 1.0f, worldZ = -1.0f, yaw = -90.0f))
            parts.add(partial({ FlwModels.ALTERNATOR_ROTOR }, worldX = 8.0f, worldY = 1.0f, worldZ = -1.0f, yaw = -90.0f, animation = spinAroundZ(0.5, 0.5, 4.5)))

            Handbook3DScene(
                parts = parts,
                callouts = listOf(
                    HandbookPortCallout(-2.0f, 0.8f, -1.5f, HandbookDomain.Thermal, "8x Burners", "Four fuel burners on each long side of boiler"),
                    HandbookPortCallout(0.5f, 3.0f, -1.5f, HandbookDomain.Fluid, "Steam Line", "Pipe top steam port to turbine West inlet"),
                    HandbookPortCallout(6.0f, 2.2f, -0.5f, HandbookDomain.Kinetic, "Turbine", "Runs best at 1000 RPM (up to 200 kW)"),
                    HandbookPortCallout(8.5f, 1.5f, -0.5f, HandbookDomain.Electrical, "Alternators", "Mount one alternator on each shaft end")
                ),
                center = Vector3f(3.0f, 1.2f, -1.2f),
                defaultYaw = -34.0f,
                defaultPitch = 28.0f,
                defaultScale = 14.5f,
                height = 160
            )
        },

        "pumpjack" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.PUMPJACK_BASE }, z = -3.0f, scale = 2.0f),
                    partial(
                        { FlwModels.PUMPJACK_INPUT_SHAFT },
                        z = -3.0f,
                        scale = 2.0f,
                        animation = spinAroundX(0.5, 0.5, 3.2)
                    ),
                    partial(
                        { FlwModels.PUMPJACK_CRANK },
                        z = -3.0f,
                        scale = 2.0f,
                        animation = spinAroundX(PumpjackLinkage.CRANK_Y, PumpjackLinkage.CRANK_Z, 1.1)
                    ),
                    partial(
                        { FlwModels.PUMPJACK_PITMAN },
                        z = -3.0f,
                        scale = 2.0f,
                        animation = { pose, seconds ->
                            val angle = seconds * 1.1
                            pose.translate(
                                0.0,
                                PumpjackLinkage.pinY(angle) - PumpjackLinkage.CRANK_Y,
                                PumpjackLinkage.pinZ(angle) - PumpjackLinkage.CRANK_Z
                            )
                            pose.translate(0.0, PumpjackLinkage.CRANK_Y, PumpjackLinkage.CRANK_Z)
                            pose.mulPose(Axis.XP.rotation(PumpjackLinkage.pitmanAngle(angle).toFloat()))
                            pose.translate(0.0, -PumpjackLinkage.CRANK_Y, -PumpjackLinkage.CRANK_Z)
                        }
                    ),
                    partial(
                        { FlwModels.PUMPJACK_BEAM },
                        z = -3.0f,
                        scale = 2.0f,
                        animation = { pose, seconds ->
                            val angle = seconds * 1.1
                            pose.translate(0.0, PumpjackLinkage.PIVOT_Y, PumpjackLinkage.PIVOT_Z)
                            pose.mulPose(Axis.XP.rotation((-PumpjackLinkage.beamElevation(angle)).toFloat()))
                            pose.translate(0.0, -PumpjackLinkage.PIVOT_Y, -PumpjackLinkage.PIVOT_Z)
                        }
                    ),
                    partial(
                        { FlwModels.PUMPJACK_ROD },
                        z = -3.0f,
                        scale = 2.0f,
                        animation = { pose, seconds ->
                            val displacement = PumpjackLinkage.rodDisplacement(seconds * 1.1)
                            pose.translate(0.0, displacement, 0.0)
                        }
                    )
                ),
                callouts = listOf(
                    HandbookPortCallout(1.2f, 0.5f, 0.5f, HandbookDomain.Kinetic, "Drive Shaft", "Connect kinetic power to left or right side"),
                    HandbookPortCallout(0.5f, 0.5f, -2.5f, HandbookDomain.Fluid, "Wellhead", "Crude oil out; side port vents methane gas")
                ),
                center = Vector3f(0.5f, 1.7f, -1.0f),
                defaultYaw = -48.0f,
                defaultPitch = 20.0f,
                defaultScale = 22.0f,
                height = 160
            )
        },

        "gas_wellhead" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.GAS_WELLHEAD_BODY }),
                    partial({ FlwModels.GAS_WELLHEAD_SHAFT }, animation = spinAroundZ(0.5, 0.5, 2.4)),
                    partial({ FlwModels.GAS_WELLHEAD_TABLE }, animation = spinAroundY(0.5, 0.5, 1.2)),
                    partial({ FlwModels.GAS_WELLHEAD_NEEDLE })
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 0.5f, 1.0f, HandbookDomain.Kinetic, "Drill Shaft", "Turn shaft while inserting Well Casings"),
                    HandbookPortCallout(0.5f, 1.6f, 0.5f, HandbookDomain.Fluid, "Methane Out", "Flows on its own once gas rock is reached")
                ),
                center = Vector3f(0.5f, 1.0f, 0.5f),
                defaultYaw = -35.0f,
                defaultPitch = 22.0f,
                defaultScale = 36.0f,
                height = 148
            )
        },

        "flare_stack" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.FLARE_STACK_BASE }),
                    partial({ FlwModels.FLARE_STACK_SEGMENT }, y = 1.0f),
                    partial({ FlwModels.FLARE_STACK_SEGMENT }, y = 2.0f),
                    partial({ FlwModels.FLARE_STACK_TIP }, y = 3.0f),
                    partial({ FlwModels.FLARE_STACK_FLAME_OUTER }, y = 3.0f, r = 1.0f, g = 0.55f, b = 0.15f),
                    partial({ FlwModels.FLARE_STACK_FLAME_INNER }, y = 3.0f, r = 1.0f, g = 0.9f, b = 0.5f)
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 0.4f, 1.0f, HandbookDomain.Fluid, "Gas Inlet", "Pipe unwanted methane or fuel gas here")
                ),
                center = Vector3f(0.5f, 2.1f, 0.5f),
                defaultYaw = -30.0f,
                defaultPitch = 18.0f,
                defaultScale = 24.0f,
                height = 152
            )
        },

        "fractionating_column" to {
            val parts = listOf(
                Handbook3DPart.BlockModelPart(-1.0f, 0.0f, 0.0f, { Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get().defaultBlockState() }, yawDegrees = 90.0f),
                Handbook3DPart.BlockModelPart(0.0f, 0.0f, 0.0f, { Eln2Processing.FRACTIONATING_BASE_BLOCK.block.get().defaultBlockState() }),
                Handbook3DPart.BlockModelPart(0.0f, 1.0f, 0.0f, { Eln2Processing.FRACTIONATING_TRAY_BLOCK.block.get().defaultBlockState() }),
                Handbook3DPart.BlockModelPart(0.0f, 2.0f, 0.0f, { Eln2Processing.FRACTIONATING_TRAY_BLOCK.block.get().defaultBlockState() }),
                Handbook3DPart.BlockModelPart(0.0f, 3.0f, 0.0f, { Eln2Processing.FRACTIONATING_TRAY_BLOCK.block.get().defaultBlockState() }),
                Handbook3DPart.BlockModelPart(0.0f, 4.0f, 0.0f, { Eln2Processing.FRACTIONATING_CONDENSER_BLOCK.block.get().defaultBlockState() }),
                partial({ FlwModels.COOLING_FAN_STAND }, worldX = 1.5f, worldY = 4.0f, worldZ = 0.0f, yaw = -90.0f),
                partial({ FlwModels.COOLING_FAN_HEAD }, worldX = 1.5f, worldY = 4.0f, worldZ = 0.0f, yaw = -90.0f),
                partial({ FlwModels.COOLING_FAN_BLADES }, worldX = 1.5f, worldY = 4.0f, worldZ = 0.0f, yaw = -90.0f, animation = spinAroundZ(0.5, 8.5 / 16.0, 9.0))
            )

            Handbook3DScene(
                parts = parts,
                callouts = listOf(
                    HandbookPortCallout(-0.5f, 0.5f, 0.5f, HandbookDomain.Thermal, "Fuel Burner", "Heats the base block to boil crude oil"),
                    HandbookPortCallout(0.5f, 0.5f, 1.0f, HandbookDomain.Fluid, "Base", "Crude oil in; heavy residue/bitumen drains here"),
                    HandbookPortCallout(0.5f, 2.5f, 1.0f, HandbookDomain.Fluid, "3+ Trays", "Side cuts: lube oil, diesel, kerosene"),
                    HandbookPortCallout(0.5f, 4.5f, 1.0f, HandbookDomain.Fluid, "Condenser", "Naphtha out sides; gas MUST leave at top"),
                    HandbookPortCallout(1.8f, 4.5f, 0.5f, HandbookDomain.Thermal, "Cooling Fan", "Keeps top condenser cool for steady output")
                ),
                center = Vector3f(0.5f, 2.5f, 0.5f),
                defaultYaw = -30.0f,
                defaultPitch = 16.0f,
                defaultScale = 21.0f,
                height = 164
            )
        },

        "diesel_engine" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.DIESEL_ENGINE_FRAME }, z = -1.0f),
                    partial({ FlwModels.DIESEL_ENGINE_ENGINE }, z = -1.0f),
                    partial({ FlwModels.DIESEL_ENGINE_FLYWHEEL }, z = -1.0f, animation = spinAroundZ(0.5, 0.5, 6.0)),
                    partial({ FlwModels.DIESEL_ENGINE_FLAP }, z = -1.0f)
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 0.5f, 1.0f, HandbookDomain.Kinetic, "Shaft", "Crank to start; drives 40 kW alternator"),
                    HandbookPortCallout(-0.2f, 0.6f, 0.2f, HandbookDomain.Thermal, "Coolant", "Left side thermal port for radiators"),
                    HandbookPortCallout(1.2f, 0.6f, 0.2f, HandbookDomain.Signal, "Throttle", "Right side 0-100 V throttle signal"),
                    HandbookPortCallout(0.5f, 0.5f, -2.0f, HandbookDomain.Fluid, "Diesel In", "Rear fluid port accepts diesel fuel")
                ),
                center = Vector3f(0.5f, 0.8f, -0.5f),
                defaultYaw = -38.0f,
                defaultPitch = 22.0f,
                defaultScale = 34.0f,
                height = 154
            )
        },

        "steam_cracker" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.STEAM_CRACKER_BODY }),
                    partial({ FlwModels.STEAM_CRACKER_COIL }, r = 1.0f, g = 0.45f, b = 0.15f)
                ),
                callouts = listOf(
                    HandbookPortCallout(-0.1f, 0.5f, 0.5f, HandbookDomain.Thermal, "Heat L/R", "Heat sides to ~830 C with Fuel Burners"),
                    HandbookPortCallout(0.5f, 1.5f, 0.5f, HandbookDomain.Fluid, "Steam + Feed", "Pipe steam and gas/naphtha/methane")
                ),
                center = Vector3f(0.5f, 1.0f, 0.5f),
                defaultYaw = -35.0f,
                defaultPitch = 22.0f,
                defaultScale = 36.0f,
                height = 148
            )
        },

        "arc_furnace" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.ARC_FURNACE_TRANSFORMER }),
                    partial({ FlwModels.ARC_FURNACE_VESSEL }, y = 0.0f, z = -2.0f),
                    partial(
                        { FlwModels.ARC_FURNACE_ELECTRODES },
                        y = 0.0f,
                        z = -2.0f,
                        animation = { pose, seconds ->
                            val bob = 0.08 * sin(seconds * 2.0)
                            pose.translate(0.0, bob, 0.0)
                        }
                    ),
                    partial({ FlwModels.ARC_FURNACE_GLOW }, y = 0.0f, z = -2.0f, r = 1.0f, g = 0.72f, b = 0.3f)
                ),
                callouts = listOf(
                    HandbookPortCallout(-0.1f, 0.6f, 0.5f, HandbookDomain.Electrical, "240 V +", "30 kW electrical feed (Left + / Right -)"),
                    HandbookPortCallout(0.5f, 0.6f, 1.1f, HandbookDomain.Signal, "Signal", "Optional back signal input"),
                    HandbookPortCallout(0.5f, 1.8f, -1.5f, HandbookDomain.Item, "3 Electrodes", "Load 3 Graphite Electrodes inside")
                ),
                center = Vector3f(0.5f, 1.1f, -0.7f),
                defaultYaw = -40.0f,
                defaultPitch = 24.0f,
                defaultScale = 27.0f,
                height = 156
            )
        },

        "heavy_assembly_station" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.HEAVY_ASSEMBLY_STATION_CABINET }),
                    partial({ FlwModels.HEAVY_ASSEMBLY_STATION_TABLE }, z = -1.0f),
                    partial({ FlwModels.HEAVY_ASSEMBLY_STATION_WORK }, z = -1.0f),
                    partial(
                        { FlwModels.HEAVY_ASSEMBLY_STATION_GANTRY },
                        z = -1.0f,
                        animation = { pose, seconds ->
                            pose.translate(0.28 * sin(seconds * 1.4), 0.0, 0.0)
                        }
                    ),
                    partial(
                        { FlwModels.HEAVY_ASSEMBLY_STATION_CARRIAGE },
                        z = -1.0f,
                        animation = { pose, seconds ->
                            pose.translate(0.28 * sin(seconds * 1.4), 0.0, 0.22 * cos(seconds * 2.1))
                        }
                    )
                ),
                callouts = listOf(
                    HandbookPortCallout(-0.1f, 0.5f, 0.5f, HandbookDomain.Electrical, "240 V", "Left (+) and Right (-) electrical input"),
                    HandbookPortCallout(0.5f, 0.6f, -1.0f, HandbookDomain.Item, "Weld Table", "Pick job in menu, load parts + welding rods")
                ),
                center = Vector3f(0.5f, 0.9f, -0.5f),
                defaultYaw = -42.0f,
                defaultPitch = 26.0f,
                defaultScale = 28.0f,
                height = 152
            )
        },

        "diamond_press" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.DIAMOND_PRESS_BODY }),
                    partial(
                        { FlwModels.DIAMOND_PRESS_RAM },
                        animation = { pose, seconds ->
                            val stroke = 0.08 * (0.5 + 0.5 * sin(seconds * 1.6))
                            pose.translate(0.0, -stroke, 0.0)
                        }
                    ),
                    partial({ FlwModels.DIAMOND_PRESS_ROTOR }, animation = spinAroundZ(0.5, 0.5, 5.0)),
                    partial({ FlwModels.DIAMOND_PRESS_CAPSULE }, r = 1.0f, g = 0.52f, b = 0.16f),
                    partial({ FlwModels.DIAMOND_PRESS_NEEDLE })
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 0.5f, 1.0f, HandbookDomain.Kinetic, "Shaft", "Hold >= 3.2 rev/s against 250 N m"),
                    HandbookPortCallout(-0.1f, 0.6f, 0.5f, HandbookDomain.Electrical, "8 kW Heater", "240 V power heats capsule to 1700 K")
                ),
                center = Vector3f(0.5f, 1.0f, 0.5f),
                defaultYaw = -34.0f,
                defaultPitch = 22.0f,
                defaultScale = 32.0f,
                height = 152
            )
        },

        "crucible_furnace" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.CRUCIBLE_FURNACE_BODY }),
                    partial({ FlwModels.CRUCIBLE_FURNACE_FAN }, animation = spinAroundZ(0.5, 0.5, 6.0)),
                    partial({ FlwModels.CRUCIBLE_FURNACE_FIRE }, r = 1.0f, g = 0.5f, b = 0.12f),
                    partial({ FlwModels.CRUCIBLE_FURNACE_MELT }, r = 1.0f, g = 0.68f, b = 0.25f)
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 0.5f, 1.0f, HandbookDomain.Kinetic, "Blower Shaft", "Turn with hand crank or motor to blast air")
                ),
                center = Vector3f(0.5f, 0.6f, 0.5f),
                defaultYaw = -36.0f,
                defaultPitch = 24.0f,
                defaultScale = 52.0f,
                height = 142
            )
        },

        "stirred_reactor" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.STIRRED_REACTOR_BODY }),
                    partial({ FlwModels.STIRRED_REACTOR_DRIVE }, animation = spinAroundZ(0.5, 0.5, 4.0)),
                    partial({ FlwModels.STIRRED_REACTOR_IMPELLER }, animation = spinAroundY(0.5, 0.5, 4.0)),
                    partial({ FlwModels.STIRRED_REACTOR_CHARGE }, translucent = true, r = 0.35f, g = 0.72f, b = 0.9f)
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 0.5f, 1.0f, HandbookDomain.Kinetic, "Stirrer Shaft", "Needs steady rotation to mix reactants"),
                    HandbookPortCallout(-0.1f, 0.5f, 0.5f, HandbookDomain.Thermal, "Heat L/R", "Heat from left or right to reaction temp")
                ),
                center = Vector3f(0.5f, 0.6f, 0.5f),
                defaultYaw = -36.0f,
                defaultPitch = 25.0f,
                defaultScale = 52.0f,
                height = 142
            )
        },

        "controlled_atmosphere_furnace" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.CONTROLLED_ATMOSPHERE_FURNACE_BODY }),
                    partial({ FlwModels.CONTROLLED_ATMOSPHERE_FURNACE_TUBE }, r = 1.0f, g = 0.48f, b = 0.2f),
                    partial({ FlwModels.CONTROLLED_ATMOSPHERE_FURNACE_CHARGE }),
                    partial({ FlwModels.CONTROLLED_ATMOSPHERE_FURNACE_FLOAT })
                ),
                callouts = listOf(
                    HandbookPortCallout(-0.1f, 0.5f, 0.5f, HandbookDomain.Electrical, "8 kW Power", "Left (+) and Right (-) 240 V"),
                    HandbookPortCallout(0.5f, 0.8f, 0.5f, HandbookDomain.Fluid, "Gas Loop", "Feed TCS + H2; pipe returned HCl back")
                ),
                center = Vector3f(0.5f, 0.55f, 0.5f),
                defaultYaw = -35.0f,
                defaultPitch = 24.0f,
                defaultScale = 52.0f,
                height = 142
            )
        },

        "crystal_puller" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.CRYSTAL_PULLER_BODY }),
                    partial({ FlwModels.CRYSTAL_PULLER_MELT }, r = 1.0f, g = 0.62f, b = 0.22f),
                    partial({ FlwModels.CRYSTAL_PULLER_CRYSTAL }, animation = spinAroundY(0.5, 0.5, 1.5)),
                    partial({ FlwModels.CRYSTAL_PULLER_SHOULDER }, animation = spinAroundY(0.5, 0.5, 1.5)),
                    partial({ FlwModels.CRYSTAL_PULLER_ROD }, animation = spinAroundY(0.5, 0.5, 1.5))
                ),
                callouts = listOf(
                    HandbookPortCallout(-0.1f, 0.5f, 0.5f, HandbookDomain.Electrical, "240 V", "Needs uninterrupted 7 kW for 2 minutes"),
                    HandbookPortCallout(0.5f, 1.3f, 0.5f, HandbookDomain.Item, "Crystal", "Pulls 1 pure Silicon Boule per run")
                ),
                center = Vector3f(0.5f, 0.9f, 0.5f),
                defaultYaw = -35.0f,
                defaultPitch = 20.0f,
                defaultScale = 38.0f,
                height = 150
            )
        },

        "flywheels" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.IRON_FLYWHEEL_BODY }, worldX = -0.6f),
                    partial({ FlwModels.IRON_FLYWHEEL_ROTOR }, worldX = -0.6f, animation = spinAroundZ(0.5, 0.5, 5.0)),
                    partial({ FlwModels.IRON_FLYWHEEL_BODY }, worldX = 0.7f),
                    partial({ FlwModels.STEEL_FLYWHEEL_ROTOR }, worldX = 0.7f, animation = spinAroundZ(0.5, 0.5, 9.0))
                ),
                callouts = listOf(
                    HandbookPortCallout(-0.1f, 0.95f, 0.5f, HandbookDomain.Kinetic, "Iron (50 rev/s)", "Bursts above 3000 RPM"),
                    HandbookPortCallout(1.2f, 0.95f, 0.5f, HandbookDomain.Kinetic, "Steel (95 rev/s)", "Holds 3.6x more energy before bursting")
                ),
                center = Vector3f(0.55f, 0.55f, 0.5f),
                defaultYaw = -30.0f,
                defaultPitch = 22.0f,
                defaultScale = 44.0f,
                height = 142
            )
        },

        "motors_and_alternator" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.BASIC_DC_MOTOR_BODY }, worldX = -1.2f),
                    partial({ FlwModels.BASIC_DC_MOTOR_ROTOR }, worldX = -1.2f, animation = spinAroundZ(0.5, 0.45, 5.0)),
                    partial({ FlwModels.ALTERNATOR_BODY }),
                    partial({ FlwModels.ALTERNATOR_ROTOR }, animation = spinAroundZ(0.5, 0.45, 7.0)),
                    partial({ FlwModels.VARIABLE_SPEED_MOTOR_BODY }, worldX = 1.2f),
                    partial({ FlwModels.VARIABLE_SPEED_MOTOR_ROTOR }, worldX = 1.2f, animation = spinAroundZ(0.5, 0.45, 6.0))
                ),
                callouts = listOf(
                    HandbookPortCallout(-0.7f, 0.85f, 0.5f, HandbookDomain.Electrical, "DC Motor", "Simple motor or light generator"),
                    HandbookPortCallout(0.5f, 0.85f, 0.5f, HandbookDomain.Electrical, "Alternator", "Regulated 240 V up to 40+ kW"),
                    HandbookPortCallout(1.7f, 0.85f, 0.5f, HandbookDomain.Kinetic, "VS Motor", "45 kW regulated shaft drive")
                ),
                center = Vector3f(0.5f, 0.5f, 0.5f),
                defaultYaw = -26.0f,
                defaultPitch = 24.0f,
                defaultScale = 36.0f,
                height = 142
            )
        },

        "stirling_engine" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.STIRLING_ENGINE_BODY }),
                    partial({ FlwModels.STIRLING_ENGINE_HEATER }, r = 1.0f, g = 0.42f, b = 0.14f),
                    partial({ FlwModels.STIRLING_ENGINE_ROTOR }, animation = spinAroundZ(0.5, 0.5, 4.5)),
                    partial(
                        { FlwModels.STIRLING_ENGINE_YOKE },
                        animation = { pose, seconds ->
                            pose.translate((1.6 / 16.0) * cos(seconds * 4.5), 0.0, 0.0)
                        }
                    )
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 0.5f, 1.0f, HandbookDomain.Kinetic, "Shaft Out", "Front mechanical shaft output"),
                    HandbookPortCallout(-0.1f, 0.5f, 0.5f, HandbookDomain.Thermal, "Hot Side", "Connect burner or thermal conduit"),
                    HandbookPortCallout(1.1f, 0.5f, 0.5f, HandbookDomain.Thermal, "Cold Side", "Attach radiator for bigger temp drop")
                ),
                center = Vector3f(0.5f, 0.5f, 0.5f),
                defaultYaw = -35.0f,
                defaultPitch = 24.0f,
                defaultScale = 54.0f,
                height = 142
            )
        },

        "cooling_fan" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.COOLING_FAN_STAND }),
                    partial({ FlwModels.COOLING_FAN_HEAD }),
                    partial({ FlwModels.COOLING_FAN_BLADES }, animation = spinAroundZ(0.5, 8.5 / 16.0, 12.0))
                ),
                callouts = listOf(
                    HandbookPortCallout(-0.1f, 0.35f, 0.5f, HandbookDomain.Electrical, "1 kW Power", "Left (+) and Right (-) 240 V"),
                    HandbookPortCallout(0.5f, 0.55f, 1.0f, HandbookDomain.Thermal, "Air Stream", "6x cooling up to 5 blocks ahead")
                ),
                center = Vector3f(0.5f, 0.55f, 0.5f),
                defaultYaw = -32.0f,
                defaultPitch = 20.0f,
                defaultScale = 54.0f,
                height = 140
            )
        },

        "centrifugal_pump" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.CENTRIFUGAL_PUMP_BODY }),
                    partial({ FlwModels.CENTRIFUGAL_PUMP_ROTOR }, animation = spinAroundZ(0.5, 0.5, 8.0)),
                    partial({ FlwModels.CENTRIFUGAL_PUMP_HOSE }, y = -1.0f),
                    partial({ FlwModels.CENTRIFUGAL_PUMP_STRAINER }, y = -1.0f)
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 0.5f, 1.0f, HandbookDomain.Kinetic, "Drive Shaft", "Rated at 8 rev/s (480 RPM)"),
                    HandbookPortCallout(0.5f, -0.5f, 0.5f, HandbookDomain.Fluid, "Suction Hose", "Lifts water up to 8 blocks from below")
                ),
                center = Vector3f(0.5f, 0.1f, 0.5f),
                defaultYaw = -36.0f,
                defaultPitch = 20.0f,
                defaultScale = 40.0f,
                height = 144
            )
        },

        "lathe" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.LATHE_BODY }),
                    partial({ FlwModels.LATHE_CHUCK }, animation = spinAroundX(0.5, 0.5, 6.0)),
                    partial({ FlwModels.LATHE_WORKPIECE }, animation = spinAroundX(0.5, 0.5, 6.0)),
                    partial(
                        { FlwModels.LATHE_CARRIAGE },
                        animation = { pose, seconds ->
                            pose.translate(0.18 * sin(seconds * 1.4), 0.0, 0.0)
                        }
                    ),
                    partial(
                        { FlwModels.LATHE_TOOL },
                        animation = { pose, seconds ->
                            pose.translate(0.18 * sin(seconds * 1.4), 0.0, 0.0)
                        }
                    )
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 0.6f, 0.5f, HandbookDomain.Item, "Cutting Tool", "Carbide cuts 2x faster; diamond saw cuts wafers")
                ),
                center = Vector3f(0.5f, 0.55f, 0.5f),
                defaultYaw = -34.0f,
                defaultPitch = 24.0f,
                defaultScale = 52.0f,
                height = 142
            )
        },

        "assembler" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.ASSEMBLER_CABINET }),
                    partial({ FlwModels.ASSEMBLER_TABLE }, z = -1.0f),
                    partial(
                        { FlwModels.ASSEMBLER_CARRIAGE },
                        z = -1.0f,
                        animation = { pose, seconds ->
                            pose.translate(0.2 * sin(seconds * 2.0), 0.0, 0.0)
                        }
                    ),
                    partial(
                        { FlwModels.ASSEMBLER_TOOL },
                        z = -1.0f,
                        animation = { pose, seconds ->
                            pose.translate(0.2 * sin(seconds * 2.0), -0.15 * (0.5 + 0.5 * sin(seconds * 6.0)), 0.0)
                        }
                    )
                ),
                callouts = listOf(
                    HandbookPortCallout(-0.1f, 0.5f, 0.5f, HandbookDomain.Electrical, "2 kW Power", "Left (+) and Right (-) 240 V"),
                    HandbookPortCallout(0.5f, 0.7f, -0.5f, HandbookDomain.Item, "Auto-Crafter", "Lay out recipe, press Set, feed with belts")
                ),
                center = Vector3f(0.5f, 0.8f, -0.2f),
                defaultYaw = -40.0f,
                defaultPitch = 24.0f,
                defaultScale = 34.0f,
                height = 148
            )
        },

        "mining_rig" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.MINING_RIG_TOWER }, y = 1.0f),
                    partial(
                        { FlwModels.MINING_RIG_HEAD },
                        y = 1.0f,
                        animation = { pose, seconds ->
                            val drop = 0.45 * (0.5 + 0.5 * sin(seconds * 1.2))
                            pose.translate(0.0, -drop, 0.0)
                        }
                    ),
                    partial(
                        { FlwModels.MINING_RIG_STRING },
                        y = 1.0f,
                        animation = spinAroundY(0.5, 0.5, 4.0)
                    )
                ),
                callouts = listOf(
                    HandbookPortCallout(-0.1f, 0.5f, 0.5f, HandbookDomain.Electrical, "5 kW Power", "240 V feed powers drill head"),
                    HandbookPortCallout(0.5f, 2.0f, 0.5f, HandbookDomain.Item, "5-Block Radius", "Drills vertically and mines ores around well")
                ),
                center = Vector3f(0.5f, 1.8f, 0.5f),
                defaultYaw = -35.0f,
                defaultPitch = 20.0f,
                defaultScale = 23.0f,
                height = 156
            )
        },

        "harvester" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.HARVESTER_BASE }),
                    partial({ FlwModels.HARVESTER_SHAFT }, animation = spinAroundZ(0.5, 0.5, 5.0)),
                    partial({ FlwModels.HARVESTER_HEAD }, animation = spinAroundY(0.5, 0.5, 0.7)),
                    partial({ FlwModels.HARVESTER_TRUSS }, animation = spinAroundY(0.5, 0.5, 0.7)),
                    partial({ FlwModels.HARVESTER_REEL }, animation = spinAroundY(0.5, 0.5, 0.7))
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 0.4f, 1.0f, HandbookDomain.Kinetic, "Drive Shaft", "64 shaft turns per full boom sweep"),
                    HandbookPortCallout(1.2f, 0.5f, 0.5f, HandbookDomain.Item, "Output Right", "Drops harvest on right side for a belt")
                ),
                center = Vector3f(0.5f, 0.8f, 0.5f),
                defaultYaw = -38.0f,
                defaultPitch = 26.0f,
                defaultScale = 26.0f,
                height = 150
            )
        },

        "fertilizer_plant" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.FERTILIZER_PLANT_COMPRESSOR }),
                    partial({ FlwModels.FERTILIZER_PLANT_REACTOR }, z = -1.0f),
                    partial(
                        { FlwModels.FERTILIZER_PLANT_PISTON },
                        animation = { pose, seconds ->
                            pose.translate(0.0, (1.2 / 16.0) * sin(seconds * 6.0), 0.0)
                        }
                    ),
                    partial(
                        { FlwModels.FERTILIZER_PLANT_PISTON },
                        x = 6.0f / 16.0f,
                        animation = { pose, seconds ->
                            pose.translate(0.0, (1.2 / 16.0) * sin(seconds * 6.0 + PI), 0.0)
                        }
                    )
                ),
                callouts = listOf(
                    HandbookPortCallout(-0.1f, 0.5f, 0.5f, HandbookDomain.Electrical, "4 kW Power", "Left (+) and Right (-) 240 V"),
                    HandbookPortCallout(0.5f, 0.8f, -0.5f, HandbookDomain.Fluid, "H2 + Acid", "Pipe Hydrogen and Dilute Sulfuric Acid")
                ),
                center = Vector3f(0.5f, 0.8f, -0.2f),
                defaultYaw = -40.0f,
                defaultPitch = 24.0f,
                defaultScale = 34.0f,
                height = 148
            )
        },

        "buggy" to {
            val scale = 1.15f
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.BUGGY_BODY }, x = -0.5f, scale = scale),
                    partial({ FlwModels.BUGGY_WHEEL }, x = -0.95f, y = 0.0f, z = 0.8f, scale = scale),
                    partial({ FlwModels.BUGGY_WHEEL }, x = 0.1f, y = 0.0f, z = 0.8f, scale = scale),
                    partial({ FlwModels.BUGGY_WHEEL }, x = -0.95f, y = 0.0f, z = -0.8f, scale = scale),
                    partial({ FlwModels.BUGGY_WHEEL }, x = 0.1f, y = 0.0f, z = -0.8f, scale = scale)
                ),
                callouts = listOf(
                    HandbookPortCallout(0.35f, 0.7f, -0.1f, HandbookDomain.Neutral, "Driver", "Right-click to open Dashboard"),
                    HandbookPortCallout(-0.35f, 0.7f, -0.1f, HandbookDomain.Neutral, "Passenger", "Can shoot while riding"),
                    HandbookPortCallout(0.0f, 0.85f, -1.0f, HandbookDomain.Fluid, "Engine & Tank", "Fill with diesel bucket on any side")
                ),
                center = Vector3f(0.0f, 0.7f, 0.0f),
                defaultYaw = -40.0f,
                defaultPitch = 20.0f,
                defaultScale = 28.0f,
                height = 152
            )
        },

        "armored_car" to {
            val scale = 1.3f
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.ARMORED_CAR_HULL }, x = -0.5f, scale = scale),
                    partial({ FlwModels.ARMORED_CAR_GLASS }, x = -0.5f, scale = scale, translucent = true),
                    partial({ FlwModels.ARMORED_CAR_WHEEL }, x = -1.1f, y = 0.0f, z = 1.2f, scale = scale),
                    partial({ FlwModels.ARMORED_CAR_WHEEL }, x = 0.2f, y = 0.0f, z = 1.2f, scale = scale),
                    partial({ FlwModels.ARMORED_CAR_WHEEL }, x = -1.1f, y = 0.0f, z = -0.8f, scale = scale),
                    partial({ FlwModels.ARMORED_CAR_WHEEL }, x = 0.2f, y = 0.0f, z = -0.8f, scale = scale)
                ),
                callouts = listOf(
                    HandbookPortCallout(0.0f, 1.35f, 0.3f, HandbookDomain.Neutral, "40 mm Glass", "Stops arrows and coilgun slugs"),
                    HandbookPortCallout(-0.8f, 1.0f, -0.5f, HandbookDomain.Neutral, "12 mm Steel", "Repair damaged plates with wrench + steel")
                ),
                center = Vector3f(0.0f, 1.0f, 0.0f),
                defaultYaw = -42.0f,
                defaultPitch = 20.0f,
                defaultScale = 23.0f,
                height = 156
            )
        },

        "guns" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.COILGUN }, x = -0.7f, y = 0.25f, z = 0.0f, scale = 1.25f),
                    partial({ FlwModels.RAILGUN }, x = 0.35f, y = -0.25f, z = 0.0f, scale = 1.25f)
                ),
                callouts = listOf(
                    HandbookPortCallout(-0.2f, 0.75f, 0.4f, HandbookDomain.Electrical, "Coilgun", "2 kJ/shot, iron nuggets, pierces 3 targets"),
                    HandbookPortCallout(0.85f, 0.2f, 0.4f, HandbookDomain.Electrical, "Railgun", "50 kJ/shot, tungsten sabots, punches armor")
                ),
                center = Vector3f(0.3f, 0.45f, 0.35f),
                defaultYaw = -65.0f,
                defaultPitch = 14.0f,
                defaultScale = 44.0f,
                height = 148
            )
        },

        "tesla_and_transporter" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.TESLA_COIL }, x = -1.1f, y = 0.0f, z = 0.0f),
                    partial({ FlwModels.TRANSPORTER_CONSOLE }, x = 1.0f, y = 0.0f, z = 0.0f),
                    partial({ FlwModels.TRANSPORTER_PAD }, x = 1.0f, y = 0.0f, z = -1.5f)
                ),
                callouts = listOf(
                    HandbookPortCallout(-0.6f, 1.8f, 0.5f, HandbookDomain.Electrical, "Tesla Coil", "Zaps monsters within 10 blocks"),
                    HandbookPortCallout(1.5f, 1.0f, 0.5f, HandbookDomain.Electrical, "Transporter", "Insert destination card, stand on pad")
                ),
                center = Vector3f(0.4f, 1.0f, -0.3f),
                defaultYaw = -34.0f,
                defaultPitch = 22.0f,
                defaultScale = 27.0f,
                height = 152
            )
        },

        "electrolysis" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.ELECTROLYSIS })
                ),
                callouts = listOf(
                    HandbookPortCallout(-0.3f, 0.5f, 0.5f, HandbookDomain.Electrical, "240 V + / -", "Electrical terminals on Left and Right"),
                    HandbookPortCallout(1.3f, 0.7f, 0.5f, HandbookDomain.Fluid, "Anode Gas", "Check side pipes when using separator"),
                    HandbookPortCallout(-0.3f, 0.7f, 0.5f, HandbookDomain.Fluid, "Cathode Gas", "Hydrogen / Alkali side")
                ),
                center = Vector3f(0.5f, 0.6f, 0.5f),
                defaultYaw = -30.0f,
                defaultPitch = 24.0f,
                defaultScale = 36.0f,
                height = 144
            )
        },

        "coke_oven" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.COKING_OVEN })
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 1.4f, 0.5f, HandbookDomain.Fluid, "Coke Gas Out", "Cool gas in a condenser to capture Coal Tar"),
                    HandbookPortCallout(0.5f, 0.6f, 1.0f, HandbookDomain.Item, "Coal / Logs", "Bakes coal -> coke or logs -> methanol gas")
                ),
                center = Vector3f(0.5f, 0.9f, 0.5f),
                defaultYaw = -36.0f,
                defaultPitch = 24.0f,
                defaultScale = 30.0f,
                height = 148
            )
        },

        "autoclave" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.VULCANIZING_AUTOCLAVE_BODY }),
                    partial({ FlwModels.VULCANIZING_AUTOCLAVE_DOOR }),
                    partial({ FlwModels.VULCANIZING_AUTOCLAVE_INCANDESCENT }, r = 1.0f, g = 0.45f, b = 0.15f)
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 0.5f, -0.6f, HandbookDomain.Thermal, "Thermal In", "Rear heat port; stay in temperature band!"),
                    HandbookPortCallout(0.5f, 0.6f, 1.0f, HandbookDomain.Item, "Chamber", "Cures rubber, Bakelite, and circuit boards")
                ),
                center = Vector3f(0.5f, 0.6f, 0.2f),
                defaultYaw = -36.0f,
                defaultPitch = 24.0f,
                defaultScale = 40.0f,
                height = 144
            )
        },

        "water_wheel" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.WATER_WHEEL }, animation = spinAroundZ(0.5, 0.5, 1.4))
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 0.5f, 1.0f, HandbookDomain.Kinetic, "Center Hub", "Slow, massive torque; gear up with gearboxes")
                ),
                center = Vector3f(0.5f, 0.5f, 0.5f),
                defaultYaw = -32.0f,
                defaultPitch = 18.0f,
                defaultScale = 22.0f,
                height = 152
            )
        },

        "wind_turbine" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.BASIC_WIND_TURBINE_BASE }),
                    partial({ FlwModels.BASIC_WIND_TURBINE_ROTOR }, animation = spinAroundZ(0.5, 0.5, 2.2))
                ),
                callouts = listOf(
                    HandbookPortCallout(0.5f, 0.3f, 0.5f, HandbookDomain.Kinetic, "Shaft Out", "Produces more power in high wind and storms")
                ),
                center = Vector3f(0.5f, 0.6f, 0.5f),
                defaultYaw = -35.0f,
                defaultPitch = 16.0f,
                defaultScale = 22.0f,
                height = 152
            )
        }
    )

    fun hasNamedScene(id: String): Boolean {
        return scenes.containsKey(id)
    }

    fun allNamedSceneIds(): Set<String> {
        return scenes.keys
    }

    fun resolve(id: String, itemLookup: HandbookItemLookup): Handbook3DScene {
        val direct = scenes[id]

        if (direct != null) {
            return direct()
        }

        val itemId = id.removePrefix("item:")
        val stack = itemLookup.resolveItemStack(itemId)

        return itemPreviewScene(stack)
    }

    fun itemPreviewScene(stack: ItemStack): Handbook3DScene {
        return Handbook3DScene(
            parts = listOf(
                Handbook3DPart.ItemModelPart(0.5f, 0.5f, 0.5f, { stack }, scale = 1.45f)
            ),
            center = Vector3f(0.5f, 0.5f, 0.5f),
            defaultYaw = -32.0f,
            defaultPitch = 24.0f,
            defaultScale = 52.0f,
            height = 128
        )
    }
}
