package org.eln2.mc.client.handbook

import com.mojang.blaze3d.vertex.PoseStack
import com.mojang.math.Axis
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import net.minecraft.world.level.block.Block
import net.minecraft.world.phys.Vec3
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.vehicles.CarModel
import org.eln2.mc.client.vehicles.VehicleRenderer
import org.eln2.mc.common.content.PumpjackLinkage
import org.eln2.mc.common.content.modules.Eln2Grid
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.joml.Vector3f
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object Handbook3DScenes {
    private val FACE_LEFT = Vector3f(-1.0f, 0.0f, 0.0f)
    private val FACE_RIGHT = Vector3f(1.0f, 0.0f, 0.0f)
    private val FACE_TOP = Vector3f(0.0f, 1.0f, 0.0f)
    private val FACE_FRONT = Vector3f(0.0f, 0.0f, 1.0f)
    private val FACE_BACK = Vector3f(0.0f, 0.0f, -1.0f)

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
    ) = Handbook3DPart.PartialModelPart(
        x, y, z, model, scale, yaw, translucent, r, g, b, animation, worldX, worldY, worldZ
    )

    private fun block(x: Float, y: Float, z: Float, yaw: Float = 0.0f, block: () -> Block) =
        Handbook3DPart.BlockModelPart(x, y, z, { block().defaultBlockState() }, yawDegrees = yaw)

    private fun car(model: CarModel): List<Handbook3DPart> {
        val pixel = VehicleRenderer.PIXEL.toFloat() * model.scale

        fun piece(piece: PartialModel, offset: Vec3 = Vec3.ZERO, translucent: Boolean = false) = partial(
            { piece },
            x = offset.x.toFloat() * pixel,
            y = offset.y.toFloat() * pixel,
            z = offset.z.toFloat() * pixel,
            scale = model.scale,
            translucent = translucent
        )

        val wheels = model.wheels.flatMap { wheel ->
            val corner = wheel.pivot.subtract(8.0, 8.0, 8.0)

            listOfNotNull(
                wheel.knuckle?.let { piece(it, corner) },
                piece(model.wheel, corner.add(wheel.offset, 0.0, 0.0))
            )
        }

        return listOfNotNull(piece(model.body), model.tieRod?.let { piece(it) }) +
            wheels +
            listOfNotNull(model.glass?.let { piece(it.intact, translucent = true) })
    }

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
                    HandbookPortCallout(
                        -1.0f, 1.5f, -0.5f, HandbookDomain.Kinetic, "Shaft", "Turns an alternator", FACE_LEFT
                    ),
                    HandbookPortCallout(
                        3.0f, 1.5f, -0.5f, HandbookDomain.Kinetic, "Shaft", "Turns a second alternator", FACE_RIGHT
                    ),
                    HandbookPortCallout(
                        -1.0f, 0.5f, -0.5f, HandbookDomain.Fluid, "Steam in", "High-pressure steam", FACE_LEFT
                    ),
                    HandbookPortCallout(
                        3.0f, 0.5f, -0.5f, HandbookDomain.Fluid, "Water out", "Water and leftover steam", FACE_RIGHT
                    ),
                    HandbookPortCallout(
                        1.5f, 0.5f, 1.0f, HandbookDomain.Fluid, "Cooling water", "Evaporates in the turbine", FACE_FRONT
                    ),
                    HandbookPortCallout(
                        1.0f, 0.5f, -2.0f, HandbookDomain.Thermal, "Heat out", "Two ports for radiators", FACE_BACK
                    )
                ),
                defaultYaw = -32.0f,
                defaultPitch = 24.0f,
                height = 160
            )
        },

        "pressure_boiler" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.PRESSURE_BOILER_BODY }, x = -1.0f, z = -3.0f, scale = 2.0f),
                    partial(
                        { FlwModels.PRESSURE_BOILER_TUBES },
                        x = -1.0f,
                        z = -3.0f,
                        scale = 2.0f,
                        r = 1.0f,
                        g = 0.42f,
                        b = 0.16f
                    )
                ),
                callouts = listOf(
                    HandbookPortCallout(
                        0.5f, 3.0f, -1.5f, HandbookDomain.Fluid, "Steam out", "High-pressure steam", FACE_TOP
                    ),
                    HandbookPortCallout(
                        0.5f, 0.5f, -4.0f, HandbookDomain.Fluid, "Water in", "Pipe or pump", FACE_BACK
                    ),
                    HandbookPortCallout(
                        -1.0f, 0.5f, -1.5f, HandbookDomain.Thermal, "Burners", "Up to 5 on this side", FACE_LEFT
                    ),
                    HandbookPortCallout(
                        2.0f, 0.5f, -1.5f, HandbookDomain.Thermal, "Burners", "Up to 5 on this side", FACE_RIGHT
                    ),
                    HandbookPortCallout(
                        0.5f, 0.6f, 1.0f, HandbookDomain.Signal, "Comparator", "Reads the water level", FACE_FRONT
                    )
                ),
                defaultYaw = -38.0f,
                defaultPitch = 24.0f,
                height = 160
            )
        },

        "steam_plant_setup" to {
            val parts = ArrayList<Handbook3DPart>()
            val burner = { Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get() }

            parts.add(partial({ FlwModels.PRESSURE_BOILER_BODY }, x = -1.0f, z = -3.0f, scale = 2.0f))
            parts.add(
                partial(
                    { FlwModels.PRESSURE_BOILER_TUBES },
                    x = -1.0f,
                    z = -3.0f,
                    scale = 2.0f,
                    r = 1.0f,
                    g = 0.48f,
                    b = 0.18f
                )
            )

            for (z in -4..0) {
                parts.add(block(-2.0f, 0.0f, z.toFloat(), yaw = -90.0f, block = burner))
                parts.add(block(2.0f, 0.0f, z.toFloat(), yaw = 90.0f, block = burner))
            }

            parts.add(partial({ FlwModels.STEAM_TURBINE_BODY }, x = -1.0f, z = -2.0f, scale = 2.0f, worldX = 6.0f))
            parts.add(
                partial(
                    { FlwModels.STEAM_TURBINE_ROTOR },
                    x = -1.0f,
                    z = -2.0f,
                    scale = 2.0f,
                    animation = spinAroundX(1.5, -0.5, 4.5),
                    worldX = 6.0f
                )
            )

            for ((x, yaw) in listOf(4.0f to 90.0f, 9.0f to -90.0f)) {
                parts.add(partial({ FlwModels.ALTERNATOR_BODY }, worldX = x, worldY = 1.0f, worldZ = -1.0f, yaw = yaw))
                parts.add(
                    partial(
                        { FlwModels.ALTERNATOR_ROTOR },
                        worldX = x,
                        worldY = 1.0f,
                        worldZ = -1.0f,
                        yaw = yaw,
                        animation = spinAroundZ(0.5, 0.5, 4.5)
                    )
                )
            }

            Handbook3DScene(
                parts = parts,
                callouts = listOf(
                    HandbookPortCallout(
                        -2.0f, 0.8f, -2.0f, HandbookDomain.Thermal, "Burners", "Their back faces the boiler"
                    ),
                    HandbookPortCallout(
                        0.5f, 3.0f, -1.5f, HandbookDomain.Fluid, "Steam", "A pipe leads from here to the turbine"
                    ),
                    HandbookPortCallout(
                        7.0f, 2.2f, -0.5f, HandbookDomain.Kinetic, "Turbine", "Steam enters on the left, at the bottom"
                    ),
                    HandbookPortCallout(
                        9.5f, 1.5f, -0.5f, HandbookDomain.Electrical, "Alternators", "One at each end of the shaft"
                    )
                ),
                defaultYaw = -34.0f,
                defaultPitch = 28.0f,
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
                defaultYaw = -48.0f,
                defaultPitch = 20.0f,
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
                defaultYaw = -35.0f,
                defaultPitch = 22.0f,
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
                defaultYaw = -30.0f,
                defaultPitch = 18.0f,
                height = 152
            )
        },

        "fractionating_column" to {
            val parts = listOf(
                block(-1.0f, 0.0f, 0.0f, yaw = -90.0f) { Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get() },
                block(0.0f, 0.0f, 0.0f) { Eln2Processing.FRACTIONATING_BASE_BLOCK.block.get() },
                block(0.0f, 1.0f, 0.0f) { Eln2Processing.FRACTIONATING_TRAY_BLOCK.block.get() },
                block(0.0f, 2.0f, 0.0f) { Eln2Processing.FRACTIONATING_TRAY_BLOCK.block.get() },
                block(0.0f, 3.0f, 0.0f) { Eln2Processing.FRACTIONATING_TRAY_BLOCK.block.get() },
                block(0.0f, 4.0f, 0.0f) { Eln2Processing.FRACTIONATING_CONDENSER_BLOCK.block.get() },
                partial({ FlwModels.COOLING_FAN_STAND }, worldX = 2.0f, worldY = 4.0f, yaw = 90.0f),
                partial({ FlwModels.COOLING_FAN_HEAD }, worldX = 2.0f, worldY = 4.0f, yaw = 90.0f),
                partial(
                    { FlwModels.COOLING_FAN_BLADES },
                    worldX = 2.0f,
                    worldY = 4.0f,
                    yaw = 90.0f,
                    animation = spinAroundZ(0.5, 8.5 / 16.0, 9.0)
                )
            )

            Handbook3DScene(
                parts = parts,
                callouts = listOf(
                    HandbookPortCallout(
                        -0.5f, 0.5f, 0.5f, HandbookDomain.Thermal, "Fuel burner", "Its back faces the base"
                    ),
                    HandbookPortCallout(
                        0.5f, 0.5f, 0.5f, HandbookDomain.Fluid, "Base", "Crude oil goes in, bitumen comes out"
                    ),
                    HandbookPortCallout(
                        0.5f, 2.5f, 0.5f, HandbookDomain.Fluid, "Trays", "Lubricating oil, diesel and kerosene"
                    ),
                    HandbookPortCallout(
                        0.5f, 4.5f, 0.5f, HandbookDomain.Fluid, "Condenser", "Naphtha at the sides, gas at the top"
                    ),
                    HandbookPortCallout(
                        2.5f, 4.5f, 0.5f, HandbookDomain.Thermal, "Cooling fan", "Its back faces the condenser"
                    )
                ),
                defaultYaw = -30.0f,
                defaultPitch = 16.0f,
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
                defaultYaw = -38.0f,
                defaultPitch = 22.0f,
                height = 154
            )
        },

        "gas_turbine" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.GAS_TURBINE_BODY }, z = -1.0f),
                    partial({ FlwModels.GAS_TURBINE_SHAFT }, z = -1.0f, animation = spinAroundZ(0.5, 0.5, 6.0)),
                    partial(
                        { FlwModels.GAS_TURBINE_ROTOR },
                        y = 0.625f,
                        z = -1.0f,
                        animation = spinAroundZ(0.5, 0.5, -9.0)
                    ),
                    partial({ FlwModels.GAS_TURBINE_FLAME }, z = -1.0f, r = 0.5f, g = 0.66f, b = 0.95f)
                ),
                defaultYaw = -38.0f,
                defaultPitch = 22.0f,
                height = 154
            )
        },

        "steam_cracker" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.STEAM_CRACKER_BODY }),
                    partial({ FlwModels.STEAM_CRACKER_COIL }, r = 1.0f, g = 0.45f, b = 0.15f)
                ),
                defaultYaw = -35.0f,
                defaultPitch = 22.0f,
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
                defaultYaw = -40.0f,
                defaultPitch = 24.0f,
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
                defaultYaw = -42.0f,
                defaultPitch = 26.0f,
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
                defaultYaw = -34.0f,
                defaultPitch = 22.0f,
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
                defaultYaw = -36.0f,
                defaultPitch = 24.0f,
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
                defaultYaw = -36.0f,
                defaultPitch = 25.0f,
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
                defaultYaw = -35.0f,
                defaultPitch = 24.0f,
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
                defaultYaw = -35.0f,
                defaultPitch = 20.0f,
                height = 150
            )
        },

        "birkeland_eyde_furnaces" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.PRIMITIVE_BIRKELAND_EYDE_BASE }, worldX = -1.9f),
                    partial({ FlwModels.PRIMITIVE_BIRKELAND_EYDE_CHAMBER }, y = 1.0f, worldX = -1.9f),
                    partial(
                        { FlwModels.PRIMITIVE_BIRKELAND_EYDE_TUBES }, r = 0.75f, g = 0.47f, b = 1.0f, worldX = -1.9f
                    ),
                    partial(
                        { FlwModels.PRIMITIVE_BIRKELAND_EYDE_GLASS }, y = 1.0f, translucent = true, worldX = -1.9f
                    ),
                    partial({ FlwModels.BIRKELAND_EYDE_BASE }, worldX = 0.9f),
                    partial({ FlwModels.BIRKELAND_EYDE_CHAMBER }, y = 1.0f, z = -1.0f, worldX = 0.9f),
                    partial({ FlwModels.BIRKELAND_EYDE_TUBES }, r = 0.75f, g = 0.47f, b = 1.0f, worldX = 0.9f),
                    partial(
                        { FlwModels.BIRKELAND_EYDE_DISC }, y = 1.0f, z = -1.0f, translucent = true, worldX = 0.9f
                    ),
                    partial(
                        { FlwModels.BIRKELAND_EYDE_GLASS }, y = 1.0f, z = -1.0f, translucent = true, worldX = 0.9f
                    )
                ),
                defaultYaw = -24.0f,
                defaultPitch = 14.0f,
                height = 176
            )
        },

        "air_separator" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.AIR_SEPARATOR_COMPRESSOR }),
                    partial({ FlwModels.AIR_SEPARATOR_COLUMN }, y = 1.0f, z = -1.0f),
                    partial({ FlwModels.AIR_SEPARATOR_WHEEL }, animation = spinAroundZ(0.5, 0.5, 5.0))
                ),
                defaultYaw = -36.0f,
                defaultPitch = 18.0f,
                height = 164
            )
        },

        "absorption_column" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.ABSORPTION_COLUMN }),
                    partial({ FlwModels.ABSORPTION_COLUMN_GLASS }, translucent = true)
                ),
                defaultYaw = -24.0f,
                defaultPitch = 16.0f,
                height = 156
            )
        },

        "hydrogen_chloride_oven" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.HYDROGEN_CHLORIDE_OVEN_BODY }),
                    partial(
                        { FlwModels.HYDROGEN_CHLORIDE_OVEN_FLAME_OUTER }, y = 0.44f,
                        animation = spinAroundY(0.5, 0.5, 1.6)
                    ),
                    partial(
                        { FlwModels.HYDROGEN_CHLORIDE_OVEN_FLAME_INNER }, y = 0.44f,
                        animation = spinAroundY(0.5, 0.5, -1.6)
                    ),
                    partial({ FlwModels.HYDROGEN_CHLORIDE_OVEN_WINDOW }, translucent = true)
                ),
                defaultYaw = -24.0f,
                defaultPitch = 14.0f,
                height = 150
            )
        },

        "rotary_kiln" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.ROTARY_KILN_BODY }),
                    partial({ FlwModels.ROTARY_KILN_DRUM }, animation = spinAroundZ(0.5, 18.0 / 16.0, 0.8)),
                    partial(
                        { FlwModels.ROTARY_KILN_MOUTH }, r = 1.0f, g = 0.55f, b = 0.2f,
                        animation = spinAroundZ(0.5, 18.0 / 16.0, 0.8)
                    ),
                    partial({ FlwModels.ROTARY_KILN_DRIVE }, animation = spinAroundZ(0.5, 0.5, -3.0)),
                    partial({ FlwModels.ROTARY_KILN_WINDOW }, translucent = true)
                ),
                defaultYaw = -44.0f,
                defaultPitch = 22.0f,
                height = 158
            )
        },

        "acheson_furnace" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.ACHESON_FURNACE_BODY }),
                    partial({ FlwModels.ACHESON_FURNACE_CHARGE }),
                    partial({ FlwModels.ACHESON_FURNACE_CHARGE_GLOW }, r = 1.0f, g = 0.62f, b = 0.24f),
                    partial({ FlwModels.ACHESON_FURNACE_TUBE_GLOW }, r = 0.74f, g = 0.47f, b = 1.0f),
                    partial({ FlwModels.ACHESON_FURNACE_GLASS }, translucent = true)
                ),
                defaultYaw = -36.0f,
                defaultPitch = 24.0f,
                height = 158
            )
        },

        "coating_chamber" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.COATING_CHAMBER_BODY }),
                    partial({ FlwModels.COATING_CHAMBER_CARRIER }),
                    partial({ FlwModels.COATING_CHAMBER_WAFERS }, r = 0.2f, g = 0.33f, b = 0.69f),
                    partial({ FlwModels.COATING_CHAMBER_FILAMENT }, r = 1.0f, g = 0.86f, b = 0.6f),
                    partial({ FlwModels.COATING_CHAMBER_TUBE_GLOW }, r = 0.74f, g = 0.47f, b = 1.0f),
                    partial({ FlwModels.COATING_CHAMBER_TUBE_GLASS }, translucent = true),
                    partial({ FlwModels.COATING_CHAMBER_JAR }, translucent = true)
                ),
                defaultYaw = -24.0f,
                defaultPitch = 16.0f,
                height = 164
            )
        },

        "hot_press" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.HOT_PRESS_BODY }),
                    partial({ FlwModels.HOT_PRESS_RAM }),
                    partial({ FlwModels.HOT_PRESS_MOLD }),
                    partial({ FlwModels.HOT_PRESS_MOLD_GLOW }, r = 1.0f, g = 0.72f, b = 0.34f),
                    partial({ FlwModels.HOT_PRESS_TUBE_GLOW }, r = 0.74f, g = 0.47f, b = 1.0f),
                    partial({ FlwModels.HOT_PRESS_GLASS }, translucent = true)
                ),
                defaultYaw = -24.0f,
                defaultPitch = 16.0f,
                height = 164
            )
        },

        "molten_salt_pot" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.MOLTEN_SALT_POT_BODY }),
                    partial({ FlwModels.MOLTEN_SALT_POT_ANODES }),
                    partial({ FlwModels.MOLTEN_SALT_POT_OPEN_CRUST }),
                    partial({ FlwModels.MOLTEN_SALT_POT_BATH }, r = 1.0f, g = 0.6f, b = 0.22f)
                ),
                defaultYaw = -30.0f,
                defaultPitch = 26.0f,
                height = 158
            )
        },

        "vacuum_arc_furnace" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.VACUUM_ARC_FURNACE_BODY }),
                    partial({ FlwModels.VACUUM_ARC_FURNACE_RAM }),
                    partial({ FlwModels.VACUUM_ARC_FURNACE_ELECTRODE }),
                    partial({ FlwModels.VACUUM_ARC_FURNACE_POOL_GLOW }, r = 1.0f, g = 0.86f, b = 0.62f),
                    partial({ FlwModels.VACUUM_ARC_FURNACE_ARC }, r = 0.78f, g = 0.84f, b = 1.0f),
                    partial({ FlwModels.VACUUM_ARC_FURNACE_TUBE_GLOW }, r = 0.74f, g = 0.47f, b = 1.0f),
                    partial({ FlwModels.VACUUM_ARC_FURNACE_GLASS }, translucent = true)
                ),
                defaultYaw = -28.0f,
                defaultPitch = 12.0f,
                height = 172
            )
        },

        "catalytic_reactor" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.CATALYTIC_REACTOR_BODY }),
                    partial({ FlwModels.CATALYTIC_REACTOR_BEDS }, r = 0.95f, g = 0.52f, b = 0.18f),
                    partial({ FlwModels.CATALYTIC_REACTOR_TUBES }, r = 0.74f, g = 0.47f, b = 1.0f),
                    partial({ FlwModels.CATALYTIC_REACTOR_GLASS }, translucent = true)
                ),
                defaultYaw = -24.0f,
                defaultPitch = 16.0f,
                height = 164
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
                defaultYaw = -30.0f,
                defaultPitch = 22.0f,
                height = 142
            )
        },

        "motors_and_alternator" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.BASIC_DC_MOTOR_BODY }, worldX = -1.8f),
                    partial({ FlwModels.BASIC_DC_MOTOR_ROTOR }, worldX = -1.8f, animation = spinAroundZ(0.5, 0.5, 5.0)),
                    partial({ FlwModels.INDUSTRIAL_DC_MOTOR_BODY }, worldX = -0.6f),
                    partial(
                        { FlwModels.INDUSTRIAL_DC_MOTOR_ROTOR },
                        worldX = -0.6f,
                        animation = spinAroundZ(0.5, 0.5, 6.0)
                    ),
                    partial({ FlwModels.ALTERNATOR_BODY }, worldX = 0.6f),
                    partial({ FlwModels.ALTERNATOR_ROTOR }, worldX = 0.6f, animation = spinAroundZ(0.5, 0.5, 7.0)),
                    partial({ FlwModels.VARIABLE_SPEED_MOTOR_BODY }, worldX = 1.8f),
                    partial(
                        { FlwModels.VARIABLE_SPEED_MOTOR_ROTOR },
                        worldX = 1.8f,
                        animation = spinAroundZ(0.5, 0.5, 6.0)
                    )
                ),
                defaultYaw = -26.0f,
                defaultPitch = 24.0f,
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
                defaultYaw = -35.0f,
                defaultPitch = 24.0f,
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
                defaultYaw = -32.0f,
                defaultPitch = 20.0f,
                height = 140
            )
        },

        "hydrogen_fuel_cell" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.HYDROGEN_FUEL_CELL_BODY }),
                    partial({ FlwModels.HYDROGEN_FUEL_CELL_FAN }, animation = spinAroundZ(0.5, 7.4 / 16.0, 12.0))
                ),
                defaultYaw = -32.0f,
                defaultPitch = 24.0f,
                height = 140
            )
        },

        "flow_controller" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.FLOW_CONTROLLER_BODY }),
                    partial({ FlwModels.FLOW_CONTROLLER_NEEDLE }),
                    partial({ FlwModels.FLOW_CONTROLLER_STEM })
                ),
                defaultYaw = -30.0f,
                defaultPitch = 32.0f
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
                defaultYaw = -36.0f,
                defaultPitch = 20.0f,
                height = 144
            )
        },

        "cobblestone_generator" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.COBBLESTONE_GENERATOR_BODY }),
                    partial({ FlwModels.COBBLESTONE_GENERATOR_DRILL }, animation = spinAroundY(0.5, 0.5, 9.0)),
                    partial({ FlwModels.WORK_BOX_COMPOSITE_SHAFT }, animation = spinAroundX(0.5, 0.5, 6.0))
                ),
                defaultYaw = -34.0f,
                defaultPitch = 34.0f,
                height = 142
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
                defaultYaw = -34.0f,
                defaultPitch = 24.0f,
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
                defaultYaw = -40.0f,
                defaultPitch = 24.0f,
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
                defaultYaw = -35.0f,
                defaultPitch = 20.0f,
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
                defaultYaw = -38.0f,
                defaultPitch = 26.0f,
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
                defaultYaw = -40.0f,
                defaultPitch = 24.0f,
                height = 148
            )
        },

        "motorbike" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.MOTORBIKE_BODY }),
                    partial({ FlwModels.MOTORBIKE_FORK }),
                    partial({ FlwModels.MOTORBIKE_SLIDERS }),
                    partial({ FlwModels.MOTORBIKE_KICKSTAND }),
                    partial(
                        { FlwModels.MOTORBIKE_SWINGARM },
                        animation = { pose, _ ->
                            pose.rotateAround(Axis.XP.rotation(-0.1566f), 0.5f, 0.43125f, 0.3125f)
                        }
                    ),
                    partial({ FlwModels.MOTORBIKE_FRONT_WHEEL }, y = -0.15f, z = 0.71875f),
                    partial({ FlwModels.MOTORBIKE_REAR_WHEEL }, y = -0.1625f, z = -0.78125f)
                ),
                defaultYaw = -40.0f,
                defaultPitch = 18.0f,
                height = 152
            )
        },

        "buggy" to {
            Handbook3DScene(
                parts = car(Eln2Vehicles.createBuggyModel()),
                defaultYaw = -40.0f,
                defaultPitch = 20.0f,
                height = 152
            )
        },

        "helicopter" to {
            val scale = 0.85f
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.HELICOPTER_CABIN }, x = -0.5f, z = 0.6f, scale = scale),
                    partial({ FlwModels.HELICOPTER_GLASS }, x = -0.5f, z = 0.6f, scale = scale, translucent = true),
                    partial({ FlwModels.HELICOPTER_TAIL }, x = -0.5f, z = -1.26f, scale = scale),
                    partial({ FlwModels.HELICOPTER_MAIN_ROTOR }, x = -0.71f, y = 1.03f, z = 0.39f, scale = 1.3f)
                ),
                defaultYaw = -42.0f,
                defaultPitch = 22.0f,
                height = 176
            )
        },

        "armored_car" to {
            Handbook3DScene(
                parts = car(Eln2Vehicles.createArmoredCarModel()),
                defaultYaw = -42.0f,
                defaultPitch = 20.0f,
                height = 156
            )
        },

        "guns" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.COILGUN }, x = -0.7f, y = 0.25f, z = 0.0f, scale = 1.25f),
                    partial({ FlwModels.RAILGUN }, x = 0.35f, y = -0.25f, z = 0.0f, scale = 1.25f)
                ),
                defaultYaw = -65.0f,
                defaultPitch = 14.0f,
                height = 148
            )
        },

        "rifles" to {
            Handbook3DScene(
                parts = listOf(
                    FlwModels.AUTOMATIC_RIFLE, FlwModels.AUTOMATIC_RIFLE_BOLT, FlwModels.AUTOMATIC_RIFLE_MAGAZINE
                ).map { partial({ it }, x = -0.5f, y = 0.25f, z = 0.0f, scale = 1.25f) } + listOf(
                    FlwModels.SNIPER_RIFLE, FlwModels.SNIPER_RIFLE_BOLT, FlwModels.SNIPER_RIFLE_MAGAZINE
                ).map { partial({ it }, x = 0.4f, y = -0.35f, z = 0.0f, scale = 1.25f) },
                defaultYaw = -65.0f,
                defaultPitch = 14.0f,
                height = 148
            )
        },

        "power_poles" to {
            Handbook3DScene(
                parts = listOf(
                    block(-3.4f, 0.0f, 0.0f) { Eln2Grid.GRID_PASS_POLE_BLOCK.get() },
                    block(-1.2f, 0.0f, 0.0f) { Eln2Grid.DOUBLE_GRID_POLE_BLOCK.get() },
                    block(3.2f, 0.0f, 0.0f) { Eln2Grid.LATTICE_TOWER_BLOCK.get() }
                ),
                defaultYaw = 160.0f,
                defaultPitch = 8.0f,
                height = 190
            )
        },

        "tesla_and_transporter" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.TESLA_COIL }, x = -1.1f, y = 0.0f, z = 0.0f),
                    partial({ FlwModels.TRANSPORTER_CONSOLE }, x = 1.0f, y = 0.0f, z = 0.0f),
                    partial({ FlwModels.TRANSPORTER_PAD }, x = 1.0f, y = 0.0f, z = -1.5f)
                ),
                defaultYaw = -34.0f,
                defaultPitch = 22.0f,
                height = 152
            )
        },

        "electrolysis" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.ELECTROLYSIS })
                ),
                defaultYaw = -30.0f,
                defaultPitch = 24.0f,
                height = 144
            )
        },

        "lead_chamber" to {
            val parts = ArrayList<Handbook3DPart>()

            for (x in 0..2) {
                for (y in 0..1) {
                    parts.add(block(x.toFloat(), y.toFloat(), 0.0f) { Eln2Processing.LEAD_CHAMBER_BLOCK.block.get() })
                }
            }

            Handbook3DScene(
                parts = parts,
                callouts = listOf(
                    HandbookPortCallout(
                        0.5f, 1.5f, 1.0f, HandbookDomain.Fluid, "Gases in", "Any side except the bottom", FACE_FRONT
                    ),
                    HandbookPortCallout(
                        2.5f, 0.0f, 0.5f, HandbookDomain.Fluid, "Acid out", "Only at the bottom"
                    )
                ),
                defaultYaw = -32.0f,
                defaultPitch = 22.0f,
                height = 144
            )
        },

        "coke_oven" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.COKING_OVEN })
                ),
                callouts = listOf(
                    HandbookPortCallout(
                        0.5f, 1.5f, 2.0f, HandbookDomain.Fluid, "Gas out", "Pipe to a condenser module", FACE_FRONT
                    ),
                    HandbookPortCallout(
                        0.5f, 0.5f, 2.0f, HandbookDomain.Fluid, "Gas out", "Same gas as above", FACE_FRONT
                    )
                ),
                defaultYaw = -36.0f,
                defaultPitch = 24.0f,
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
                defaultYaw = -36.0f,
                defaultPitch = 24.0f,
                height = 144
            )
        },

        "water_wheel" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.WATER_WHEEL }, animation = spinAroundZ(0.5, 0.5, 1.4))
                ),
                defaultYaw = -32.0f,
                defaultPitch = 18.0f,
                height = 152
            )
        },

        "wind_turbine" to {
            Handbook3DScene(
                parts = listOf(
                    partial({ FlwModels.BASIC_WIND_TURBINE_BASE }),
                    partial({ FlwModels.BASIC_WIND_TURBINE_ROTOR }, animation = spinAroundY(0.0, 0.0, 2.2))
                ),
                defaultYaw = -35.0f,
                defaultPitch = 16.0f,
                height = 152
            )
        }
    )

    val sceneIds: Set<String> get() = scenes.keys

    fun resolve(id: String): Handbook3DScene {
        return scenes[id]?.invoke() ?: error("Unknown handbook scene '$id'")
    }
}
