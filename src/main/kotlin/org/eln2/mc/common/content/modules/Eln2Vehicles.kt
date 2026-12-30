@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import net.minecraft.core.Direction
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.MobCategory
import net.minecraft.world.phys.Vec3
import net.minecraftforge.client.event.EntityRenderersEvent
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.vehicles.CarModel
import org.eln2.mc.client.vehicles.CarRenderer
import org.eln2.mc.client.vehicles.CarWheel
import org.eln2.mc.client.vehicles.HelicopterModel
import org.eln2.mc.client.vehicles.HelicopterRenderer
import org.eln2.mc.client.vehicles.MotorbikeRenderer
import org.eln2.mc.client.vehicles.VehicleGlass
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.content.guns.ArmorMaterial
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.vehicles.CarEntity
import org.eln2.mc.common.content.vehicles.CarOptions
import org.eln2.mc.common.content.vehicles.HelicopterEntity
import org.eln2.mc.common.content.vehicles.HelicopterOptions
import org.eln2.mc.common.content.vehicles.JumperPedestalBlock
import org.eln2.mc.common.content.vehicles.JumperPedestalBlockEntity
import org.eln2.mc.common.content.vehicles.JumperPedestalCell
import org.eln2.mc.common.content.vehicles.JumperPedestalOptions
import org.eln2.mc.common.content.vehicles.MotorbikeEntity
import org.eln2.mc.common.content.vehicles.VehicleArmorOptions
import org.eln2.mc.common.content.vehicles.VehicleArmorSlot
import org.eln2.mc.common.content.vehicles.VehicleBox
import org.eln2.mc.common.content.vehicles.VehicleColliderSource
import org.eln2.mc.common.content.vehicles.VehicleFuel
import org.eln2.mc.common.content.vehicles.VehicleGeneratorOptions
import org.eln2.mc.common.content.vehicles.VehicleHeadlights
import org.eln2.mc.common.content.vehicles.VehicleInterfaceBlock
import org.eln2.mc.common.content.vehicles.VehicleInterfaceBlockEntity
import org.eln2.mc.common.content.vehicles.VehicleInterfaceOptions
import org.eln2.mc.common.content.vehicles.VehicleItem
import org.eln2.mc.common.content.vehicles.VehicleOptions
import org.eln2.mc.common.content.vehicles.VehiclePartOptions
import org.eln2.mc.common.content.vehicles.VehiclePartOptions.Companion.BODY
import org.eln2.mc.common.content.vehicles.VehiclePartOptions.Companion.ENGINE
import org.eln2.mc.common.content.vehicles.VehiclePartOptions.Companion.FUEL_TANK
import org.eln2.mc.common.content.vehicles.VehiclePartOptions.Companion.ROTOR
import org.eln2.mc.common.content.vehicles.VehiclePartOptions.Companion.TAIL_ROTOR
import org.eln2.mc.common.content.vehicles.VehiclePartOptions.Companion.WHEELS
import org.eln2.mc.common.content.vehicles.VehiclePartOptions.Companion.WHEEL_FRONT
import org.eln2.mc.common.content.vehicles.VehiclePartOptions.Companion.WHEEL_FRONT_LEFT
import org.eln2.mc.common.content.vehicles.VehiclePartOptions.Companion.WHEEL_FRONT_RIGHT
import org.eln2.mc.common.content.vehicles.VehiclePartOptions.Companion.WHEEL_REAR
import org.eln2.mc.common.content.vehicles.VehiclePartOptions.Companion.WHEEL_REAR_LEFT
import org.eln2.mc.common.content.vehicles.VehiclePartOptions.Companion.WHEEL_REAR_RIGHT
import org.eln2.mc.common.content.vehicles.VehiclePartOptions.Companion.WINDOWS
import org.eln2.mc.common.content.vehicles.VehicleSeat
import org.eln2.mc.common.entities.EntityRegistry
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.common.items.ItemRegistry.item
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.resource

object Eln2Vehicles : ContentModule() {
    val STARTER_SOUND = soundEventVariableRange("vehicle.starter")
    val STARTER_FAILURE_SOUND = soundEventVariableRange("vehicle.starter_failure")
    val BREAKDOWN_SOUND = soundEventVariableRange("vehicle.breakdown")
    val REFUEL_SOUND = soundEventVariableRange("vehicle.refuel")
    val PLATE_SOUND = soundEventVariableRange("vehicle.plate")
    val HELICOPTER_SOUND = soundEventVariableRange("vehicle.helicopter")

    const val PLATES_PER_ARMOR_SLOT = 4

    private val CAR_SPEEDOMETER_RANGE = Quantity(25.0, METER_PER_SECOND)
    private val CAR_CAMERA_DISTANCE = Quantity(4.0, METER)
    private val CAR_GENERATOR_POTENTIAL = Quantity(240.0, VOLT)
    private const val CAR_GENERATOR_EFFICIENCY = 0.9

    //#region Jumper Pedestal

    val JUMPER_PEDESTAL_OPTIONS = JumperPedestalOptions(
        outputResistance = Quantity(0.02, OHM),
        breakdownPotential = Quantity(1000.0, VOLT),
        reach = Quantity(4.0, METER),
        releaseDistance = Quantity(5.0, METER)
    )

    val JUMPER_PEDESTAL_CELL = cellMemoize("jumper_pedestal") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)

        CellFactory {
            JumperPedestalCell(it, electricalMap, JUMPER_PEDESTAL_OPTIONS)
        }
    }

    val JUMPER_PEDESTAL_BLOCK = blockAndItem("jumper_pedestal", ::JumperPedestalBlock)
        .withSelfDrop()

    val JUMPER_PEDESTAL_BLOCK_ENTITY = blockEntityOnly(
        "jumper_pedestal",
        JUMPER_PEDESTAL_BLOCK,
        ::JumperPedestalBlockEntity
    )

    //#endregion

    //#region Vehicle Interface

    val VEHICLE_INTERFACE_OPTIONS = VehicleInterfaceOptions(reach = Quantity(3.0, METER))

    val VEHICLE_INTERFACE_BLOCK = blockAndItem("vehicle_interface", ::VehicleInterfaceBlock)
        .withSelfDrop()

    val VEHICLE_INTERFACE_BLOCK_ENTITY = blockEntityOnly(
        "vehicle_interface",
        VEHICLE_INTERFACE_BLOCK,
        ::VehicleInterfaceBlockEntity
    )

    //#endregion

    //#region Buggy

    const val BUGGY_SCALE = 1.2f

    val BUGGY_OPTIONS = CarOptions(
        vehicle = VehicleOptions(
            id = resource("buggy"),
            seats = listOf(
                VehicleSeat(Vec3(0.3, 0.34, -0.2), canShoot = false),
                VehicleSeat(Vec3(-0.3, 0.34, -0.2), canShoot = true)
            ),
            boxes = listOf(
                VehicleBox(offset = 1.05, width = 1.4f, height = 1.0f),
                VehicleBox(offset = -1.05, width = 1.6f, height = 1.5f)
            ),
            parts = listOf(
                VehiclePartOptions(BODY, health = 200.0, isCritical = true, damageFactor = 0.3),
                VehiclePartOptions(ENGINE, health = 60.0, isCritical = true),
                VehiclePartOptions(FUEL_TANK, health = 40.0, isCritical = true)
            ) + WHEELS.map { VehiclePartOptions(it, health = 30.0, isCritical = false) },
            armor = VehicleArmorOptions(
                plates = Eln2Tools.PLATE_OPTIONS,
                platesPerSlot = PLATES_PER_ARMOR_SLOT,
                slots = listOf(
                    VehicleArmorSlot("front", Direction.SOUTH, Vec3(-0.31, 0.47, 1.3), Vec3(0.31, 0.77, 1.33)),
                    VehicleArmorSlot("left", Direction.EAST, Vec3(0.75, 0.42, -0.45), Vec3(0.78, 1.02, 0.42)),
                    VehicleArmorSlot("right", Direction.WEST, Vec3(-0.78, 0.42, -0.45), Vec3(-0.75, 1.02, 0.42)),
                    VehicleArmorSlot("rear", Direction.NORTH, Vec3(-0.44, 0.44, -1.42), Vec3(0.36, 0.88, -1.39))
                )
            ),
            fuel = VehicleFuel.Diesel,
            tankCapacity = 2000,
            efficiency = 0.42,
            idlePower = Quantity(4.0, KILO * WATT),
            headlights = VehicleHeadlights(
                lamps = listOf(Vec3(0.46, 0.61, 1.42), Vec3(-0.46, 0.61, 1.42)),
                intensity = 0.65f,
                range = 40.0f,
                halfAngle = 32.0f,
                drop = 0.06
            ),
            exhaust = Vec3(0.45, 0.5, -1.6),
            engine = Vec3(0.0, 0.85, -1.1),
            dismountDistance = 1.7,
            maxHeadAngle = 120.0f,
            blastFactor = 1.0,
            meleeFactor = 1.0,
            engineSound = { Eln2Petroleum.DIESEL_ENGINE_SOUND.get() },
            enginePitch = 1.0,
            speedometerRange = CAR_SPEEDOMETER_RANGE,
            cameraDistance = CAR_CAMERA_DISTANCE,
            generator = VehicleGeneratorOptions(
                potential = CAR_GENERATOR_POTENTIAL,
                ratedPower = Quantity(10.0, KILO * WATT),
                efficiency = CAR_GENERATOR_EFFICIENCY,
                positiveClamp = Vec3(0.2, 0.78, -1.38),
                negativeClamp = Vec3(-0.2, 0.78, -1.38),
                clampDirection = Vec3(0.0, 0.25, -1.0)
            )
        ),
        mass = Quantity(800.0, KILOGRAM),
        enginePower = Quantity(40.0, KILO * WATT),
        dragFactor = 4.0,
        rollingFactor = 1.0,
        reverseSpeed = Quantity(5.0, METER_PER_SECOND),
        wheelbase = Quantity(2.0, METER),
        track = Quantity(1.5, METER),
        wheelRadius = Quantity(0.41, METER),
        maxSteeringAngle = 0.55,
        steeringRate = 2.5
    )

    val BUGGY_ENTITY: RegistryObject<EntityType<CarEntity>> = EntityRegistry.entity(
        "buggy", MobCategory.MISC, { type, level -> CarEntity(type, level, BUGGY_OPTIONS) { BUGGY_ITEM.get() } }
    ) {
        it.sized(1.7f, 1.95f).clientTrackingRange(10).updateInterval(2)
    }

    val BUGGY_ITEM: RegistryObject<VehicleItem> = item("buggy") {
        VehicleItem(BUGGY_ENTITY, listOf("buggy.purpose", "vehicle.use", "vehicle.fuel", "vehicle.wrench"))
    }

    val BUGGY_COLLIDERS = VehicleColliderSource(resource("buggy"), "block/buggy/body", BUGGY_SCALE.toDouble()) {
        plate("engine", ENGINE, ArmorMaterial.Steel, 1.0)
        plate("fuel_tank", FUEL_TANK, ArmorMaterial.SheetMetal, 1.0)
        plate("axle", BODY, ArmorMaterial.Steel, 8.0)
        plate("pan", BODY, ArmorMaterial.SheetMetal, 2.0)
        plate("bumper", BODY, ArmorMaterial.Steel, 3.0)
        plate("post", BODY, ArmorMaterial.Steel, 2.0)
        plate("rail", BODY, ArmorMaterial.Steel, 2.0)
        plate("bar", BODY, ArmorMaterial.Steel, 2.0)
        plate("seat", BODY, ArmorMaterial.SheetMetal, 1.0)
        plate("dashboard", BODY, ArmorMaterial.SheetMetal, 1.0)
        plate("hood", BODY, ArmorMaterial.SheetMetal, 1.2)
        plate("side", BODY, ArmorMaterial.SheetMetal, 1.2)
        plate("step", BODY, ArmorMaterial.SheetMetal, 1.2)
        plate("roof", BODY, ArmorMaterial.SheetMetal, 1.0)
        plate("trunk", BODY, ArmorMaterial.SheetMetal, 1.0)
        skip("scoop", "grille", "lamp", "gauge_panel", "steering", "fuel_cap", "tail_lamp", "exhaust")
        wheel("wheel_front_right", WHEEL_FRONT_RIGHT, Vec3(-5.0, 5.5, 22.0), radius = 5.0, width = 4.4)
        wheel("wheel_front_left", WHEEL_FRONT_LEFT, Vec3(21.0, 5.5, 22.0), radius = 5.0, width = 4.4)
        wheel("wheel_rear_right", WHEEL_REAR_RIGHT, Vec3(-5.0, 5.5, -5.0), radius = 5.0, width = 4.4)
        wheel("wheel_rear_left", WHEEL_REAR_LEFT, Vec3(21.0, 5.5, -5.0), radius = 5.0, width = 4.4)
    }

    //#endregion

    //#region Motorbike

    val MOTORBIKE_SOUND = soundEventVariableRange("vehicle.motorbike")

    val MOTORBIKE_OPTIONS = CarOptions(
        vehicle = VehicleOptions(
            id = resource("motorbike"),
            seats = listOf(VehicleSeat(Vec3(0.0, 0.69, -0.17), canShoot = false)),
            boxes = listOf(
                VehicleBox(offset = 0.7, width = 0.7f, height = 1.35f),
                VehicleBox(offset = -0.7, width = 0.7f, height = 1.1f)
            ),
            parts = listOf(
                VehiclePartOptions(BODY, health = 60.0, isCritical = true, damageFactor = 0.3),
                VehiclePartOptions(ENGINE, health = 40.0, isCritical = true),
                VehiclePartOptions(FUEL_TANK, health = 25.0, isCritical = true)
            ) + MotorbikeEntity.WHEELS.map { VehiclePartOptions(it, health = 20.0, isCritical = false) },
            armor = VehicleArmorOptions(
                plates = Eln2Tools.PLATE_OPTIONS,
                platesPerSlot = PLATES_PER_ARMOR_SLOT,
                slots = emptyList()
            ),
            fuel = VehicleFuel.Petrol,
            tankCapacity = 200,
            efficiency = 0.3,
            idlePower = Quantity(1.5, KILO * WATT),
            headlights = VehicleHeadlights(
                lamps = listOf(Vec3(0.0, 1.04, 0.6)),
                intensity = 0.55f,
                range = 32.0f,
                halfAngle = 30.0f,
                drop = 0.08
            ),
            exhaust = Vec3(-0.22, 0.9, -1.0),
            engine = Vec3(0.0, 0.6, 0.0),
            dismountDistance = 1.0,
            maxHeadAngle = 110.0f,
            blastFactor = 1.0,
            meleeFactor = 1.0,
            engineSound = { MOTORBIKE_SOUND.get() },
            enginePitch = 1.0,
            speedometerRange = CAR_SPEEDOMETER_RANGE,
            cameraDistance = CAR_CAMERA_DISTANCE,
            enginePitchRange = 1.1,
            hasTrunk = false
        ),
        mass = Quantity(130.0, KILOGRAM),
        enginePower = Quantity(9.0, KILO * WATT),
        dragFactor = 1.4,
        rollingFactor = 1.2,
        reverseSpeed = Quantity(1.5, METER_PER_SECOND),
        wheelbase = Quantity(1.5, METER),
        track = Quantity(0.1, METER),
        wheelRadius = Quantity(0.35, METER),
        maxSteeringAngle = 0.6,
        steeringRate = 2.5,
        rollDampingRatio = 0.8
    )

    val MOTORBIKE_ENTITY: RegistryObject<EntityType<MotorbikeEntity>> = EntityRegistry.entity(
        "motorbike", MobCategory.MISC,
        { type, level -> MotorbikeEntity(type, level, MOTORBIKE_OPTIONS) { MOTORBIKE_ITEM.get() } }
    ) {
        it.sized(0.9f, 1.4f).clientTrackingRange(10).updateInterval(2)
    }

    val MOTORBIKE_ITEM: RegistryObject<VehicleItem> = item("motorbike") {
        VehicleItem(
            MOTORBIKE_ENTITY, listOf("motorbike.purpose", "motorbike.use", "motorbike.fuel", "vehicle.wrench")
        )
    }

    val MOTORBIKE_COLLIDERS = VehicleColliderSource(resource("motorbike"), "block/motorbike/body", 1.0) {
        attach("block/motorbike/fork", Vec3.ZERO)
        attach("block/motorbike/sliders", Vec3.ZERO)

        listOf(
            "head_tube", "down_tube", "skid_plate", "beam", "pivot", "cradle", "seat_rail", "seat_stay", "shock",
            "tube", "clamp", "slider"
        ).forEach {
            plate(it, BODY, ArmorMaterial.Steel, 2.0)
        }

        listOf("crankcase", "sprocket_cover", "clutch_cover", "ignition_cover", "cylinder").forEach {
            plate(it, ENGINE, ArmorMaterial.Aluminium, 4.0)
        }

        plate("tank", FUEL_TANK, ArmorMaterial.SheetMetal, 1.0)
        plate("seat", BODY, ArmorMaterial.SheetMetal, 1.0)

        skip(
            "peg", "fin", "carburetor", "air_box", "shift", "brake", "kick_starter", "exhaust", "silencer", "fuel_cap",
            "shroud", "number_plate", "side_panel", "tail", "rear_fender", "riser", "fender", "mask", "headlight",
            "gauge", "bar", "grip", "lever", "hand_guard", "lug", "slider_guard", "axle", "caliper"
        )

        wheel("wheel_front", WHEEL_FRONT, Vec3(8.0, 5.6, 19.5), radius = 5.3, width = 2.2)
        wheel("wheel_rear", WHEEL_REAR, Vec3(8.0, 5.4, -4.5), radius = 5.1, width = 2.6)
    }

    //#endregion

    //#region Armored Car

    const val ARMORED_CAR_SCALE = 1.5f

    val ARMORED_CAR_OPTIONS = CarOptions(
        vehicle = VehicleOptions(
            id = resource("armored_car"),
            seats = listOf(
                VehicleSeat(Vec3(0.2625, 0.67, 0.05), canShoot = false),
                VehicleSeat(Vec3(-0.2625, 0.67, 0.05), canShoot = false),
                VehicleSeat(Vec3(0.2625, 0.67, -1.17), canShoot = false),
                VehicleSeat(Vec3(-0.2625, 0.67, -1.17), canShoot = false)
            ),
            boxes = listOf(
                VehicleBox(offset = 1.3, width = 2.0f, height = 1.6f),
                VehicleBox(offset = -1.2, width = 2.1f, height = 2.2f)
            ),
            parts = listOf(
                VehiclePartOptions(BODY, health = 900.0, isCritical = true, damageFactor = 0.3),
                VehiclePartOptions(ENGINE, health = 100.0, isCritical = true),
                VehiclePartOptions(FUEL_TANK, health = 90.0, isCritical = true),
                VehiclePartOptions(WINDOWS, health = 120.0, isCritical = false)
            ) + WHEELS.map { VehiclePartOptions(it, health = 60.0, isCritical = false) },
            armor = VehicleArmorOptions(
                plates = Eln2Tools.PLATE_OPTIONS,
                platesPerSlot = PLATES_PER_ARMOR_SLOT,
                slots = listOf(
                    VehicleArmorSlot("front", Direction.SOUTH, Vec3(-0.37, 0.84, 1.91), Vec3(0.37, 1.15, 1.94)),
                    VehicleArmorSlot("left", Direction.EAST, Vec3(0.98, 1.08, -0.76), Vec3(1.01, 1.53, 0.04)),
                    VehicleArmorSlot("right", Direction.WEST, Vec3(-1.01, 1.08, -0.76), Vec3(-0.98, 1.53, 0.04)),
                    VehicleArmorSlot("rear", Direction.NORTH, Vec3(-0.44, 0.72, -1.97), Vec3(0.44, 1.0, -1.94))
                )
            ),
            fuel = VehicleFuel.Diesel,
            tankCapacity = 4000,
            efficiency = 0.4,
            idlePower = Quantity(12.0, KILO * WATT),
            headlights = VehicleHeadlights(
                lamps = listOf(Vec3(0.55, 1.01, 1.91), Vec3(-0.55, 1.01, 1.91)),
                intensity = 0.7f,
                range = 48.0f,
                halfAngle = 32.0f,
                drop = 0.08
            ),
            exhaust = Vec3(-0.97, 1.2, -2.15),
            engine = Vec3(0.0, 1.5, 1.35),
            dismountDistance = 2.0,
            maxHeadAngle = 150.0f,
            blastFactor = 0.25,
            meleeFactor = 0.1,
            engineSound = { Eln2Petroleum.DIESEL_ENGINE_SOUND.get() },
            enginePitch = 0.72,
            speedometerRange = CAR_SPEEDOMETER_RANGE,
            cameraDistance = CAR_CAMERA_DISTANCE,
            generator = VehicleGeneratorOptions(
                potential = CAR_GENERATOR_POTENTIAL,
                ratedPower = Quantity(25.0, KILO * WATT),
                efficiency = CAR_GENERATOR_EFFICIENCY,
                positiveClamp = Vec3(0.2, 1.36, 1.4),
                negativeClamp = Vec3(-0.2, 1.36, 1.4),
                clampDirection = Vec3(0.0, 1.0, 0.45),
                bodyEdge = Vec3(0.0, -0.21, 0.6)
            )
        ),
        mass = Quantity(4500.0, KILOGRAM),
        enginePower = Quantity(110.0, KILO * WATT),
        dragFactor = 14.0,
        rollingFactor = 0.5,
        reverseSpeed = Quantity(4.0, METER_PER_SECOND),
        wheelbase = Quantity(2.7, METER),
        track = Quantity(1.725, METER),
        wheelRadius = Quantity(0.506, METER),
        maxSteeringAngle = 0.5,
        steeringRate = 1.6
    )

    val ARMORED_CAR_ENTITY: RegistryObject<EntityType<CarEntity>> = EntityRegistry.entity(
        "armored_car", MobCategory.MISC,
        { type, level -> CarEntity(type, level, ARMORED_CAR_OPTIONS) { ARMORED_CAR_ITEM.get() } }
    ) {
        it.sized(2.1f, 2.2f).clientTrackingRange(10).updateInterval(2)
    }

    val ARMORED_CAR_ITEM: RegistryObject<VehicleItem> = item("armored_car") {
        VehicleItem(
            ARMORED_CAR_ENTITY, listOf("armored_car.purpose", "vehicle.use", "vehicle.fuel", "vehicle.wrench")
        )
    }

    private const val PLATE = 12.0
    private const val TINTED_GLASS = 40.0

    val ARMORED_CAR_COLLIDERS = VehicleColliderSource(
        resource("armored_car"), "block/armored_car/hull", ARMORED_CAR_SCALE.toDouble()
    ) {
        plate("engine_grille", BODY, ArmorMaterial.Steel, 4.0)
        plate("engine", ENGINE, ArmorMaterial.Steel, 1.0)
        plate("fuel_tank", FUEL_TANK, ArmorMaterial.Steel, 1.0)

        listOf(
            "floor", "belly", "sponson", "side", "fender", "window", "door_right", "door_left", "roof", "hatch_ring",
            "screen", "glacis", "nose", "bumper", "rear_low", "rear_middle", "rear_high", "rear_door_top",
            "rear_door_post"
        ).forEach {
            plate(it, BODY, ArmorMaterial.Steel, PLATE)
        }

        plate("axle", BODY, ArmorMaterial.Steel, 20.0)
        plate("differential", BODY, ArmorMaterial.Steel, 20.0)
        plate("firewall", BODY, ArmorMaterial.Steel, 4.0)
        plate("seat", BODY, ArmorMaterial.SheetMetal, 1.0)
        plate("dashboard", BODY, ArmorMaterial.SheetMetal, 1.0)

        skip(
            "cabin", "step", "door_handle", "stowage", "mirror", "hatch", "periscope", "vent", "antenna", "lamp",
            "tow_hook", "winch", "rear_door", "rear_step", "tail_lamp", "can", "exhaust", "gauge_panel", "steering"
        )

        glass("block/armored_car/glass", WINDOWS, TINTED_GLASS)
        wheel("wheel_front_right", WHEEL_FRONT_RIGHT, Vec3(-1.2, 5.4, 21.2), radius = 4.9, width = 4.0)
        wheel("wheel_front_left", WHEEL_FRONT_LEFT, Vec3(17.2, 5.4, 21.2), radius = 4.9, width = 4.0)
        wheel("wheel_middle_right", BODY, Vec3(-1.2, 5.4, 4.2), radius = 4.9, width = 4.0)
        wheel("wheel_middle_left", BODY, Vec3(17.2, 5.4, 4.2), radius = 4.9, width = 4.0)
        wheel("wheel_rear_right", WHEEL_REAR_RIGHT, Vec3(-1.2, 5.4, -7.6), radius = 4.9, width = 4.0)
        wheel("wheel_rear_left", WHEEL_REAR_LEFT, Vec3(17.2, 5.4, -7.6), radius = 4.9, width = 4.0)
    }

    //#endregion

    //#region Helicopter

    const val HELICOPTER_SCALE = 1.5f

    private val HELICOPTER_TAIL_SHIFT = Vec3(0.0, 0.0, -35.0)

    val HELICOPTER_OPTIONS = HelicopterOptions(
        vehicle = VehicleOptions(
            id = resource("helicopter"),
            seats = listOf(
                VehicleSeat(Vec3(0.37, 0.47, 0.75), canShoot = false),
                VehicleSeat(Vec3(-0.37, 0.47, 0.75), canShoot = false),
                VehicleSeat(Vec3(0.37, 0.47, -0.48), canShoot = true),
                VehicleSeat(Vec3(-0.37, 0.47, -0.48), canShoot = true)
            ),
            boxes = listOf(
                VehicleBox(offset = 1.5, width = 1.7f, height = 2.2f),
                VehicleBox(offset = -1.9, width = 1.6f, height = 2.2f),
                VehicleBox(offset = -3.5, width = 1.7f, height = 2.0f),
                VehicleBox(offset = -5.0, width = 1.4f, height = 3.0f)
            ),
            parts = listOf(
                VehiclePartOptions(BODY, health = 300.0, isCritical = true, damageFactor = 0.3),
                VehiclePartOptions(ENGINE, health = 80.0, isCritical = true),
                VehiclePartOptions(FUEL_TANK, health = 60.0, isCritical = true),
                VehiclePartOptions(ROTOR, health = 60.0, isCritical = true),
                VehiclePartOptions(TAIL_ROTOR, health = 30.0, isCritical = false),
                VehiclePartOptions(WINDOWS, health = 40.0, isCritical = false)
            ),
            armor = VehicleArmorOptions(
                plates = Eln2Tools.PLATE_OPTIONS,
                platesPerSlot = PLATES_PER_ARMOR_SLOT,
                slots = listOf(
                    VehicleArmorSlot("left", Direction.EAST, Vec3(0.84, 0.58, 0.56), Vec3(0.87, 1.0, 1.58)),
                    VehicleArmorSlot("right", Direction.WEST, Vec3(-0.87, 0.58, 0.56), Vec3(-0.84, 1.0, 1.58)),
                    VehicleArmorSlot("engine_left", Direction.EAST, Vec3(0.47, 2.15, -1.4), Vec3(0.5, 2.54, -0.3)),
                    VehicleArmorSlot("engine_right", Direction.WEST, Vec3(-0.5, 2.15, -1.4), Vec3(-0.47, 2.54, -0.3))
                )
            ),
            fuel = VehicleFuel.Turbine,
            tankCapacity = 12000,
            efficiency = 0.28,
            idlePower = Quantity(60.0, KILO * WATT),
            headlights = VehicleHeadlights(
                lamps = listOf(Vec3(0.0, 0.61, 2.16)),
                intensity = 0.9f,
                range = 64.0f,
                halfAngle = 26.0f,
                drop = 0.3
            ),
            exhaust = Vec3(0.22, 2.34, -1.8),
            engine = Vec3(0.0, 2.4, -0.6),
            dismountDistance = 1.7,
            maxHeadAngle = 130.0f,
            blastFactor = 0.8,
            meleeFactor = 0.6,
            engineSound = { HELICOPTER_SOUND.get() },
            enginePitch = 0.72,
            speedometerRange = Quantity(50.0, METER_PER_SECOND),
            cameraDistance = Quantity(11.0, METER)
        ),
        mass = Quantity(1200.0, KILOGRAM),
        hoverPower = Quantity(190.0, KILO * WATT),
        thrustFactor = 1.45,
        dragFactor = 2.1,
        maximumTilt = 0.35,
        tiltRate = 0.9,
        turnRate = 1.4,
        climbSpeed = Quantity(8.0, METER_PER_SECOND),
        descentSpeed = Quantity(5.0, METER_PER_SECOND),
        rotorRadius = Quantity(3.3, METER),
        rotorHeight = Quantity(2.95, METER),
        spinUpTime = Quantity(6.0, SECOND),
        spinDownTime = Quantity(9.0, SECOND)
    )

    val HELICOPTER_ENTITY: RegistryObject<EntityType<HelicopterEntity>> = EntityRegistry.entity(
        "helicopter", MobCategory.MISC,
        { type, level -> HelicopterEntity(type, level, HELICOPTER_OPTIONS) { HELICOPTER_ITEM.get() } }
    ) {
        it.sized(2.0f, 2.7f).clientTrackingRange(16).updateInterval(2)
    }

    val HELICOPTER_ITEM: RegistryObject<VehicleItem> = item("helicopter") {
        VehicleItem(
            HELICOPTER_ENTITY, listOf("helicopter.purpose", "vehicle.use", "helicopter.fuel", "vehicle.wrench")
        )
    }

    val HELICOPTER_COLLIDERS = VehicleColliderSource(
        resource("helicopter"), "block/helicopter/cabin", HELICOPTER_SCALE.toDouble()
    ) {
        attach("block/helicopter/tail", HELICOPTER_TAIL_SHIFT)

        listOf(
            "belly", "floor", "nose_low", "nose_tip", "nose_pan", "door", "roof", "bulkhead", "fairing", "tail_root",
            "boom", "fin", "stabilizer"
        ).forEach {
            plate(it, BODY, ArmorMaterial.Aluminium, 1.5)
        }

        listOf("skid", "strut", "door_post", "door_top", "rear_post", "rail", "screen").forEach {
            plate(it, BODY, ArmorMaterial.Steel, 1.5)
        }

        plate("seat", BODY, ArmorMaterial.SheetMetal, 1.0)
        plate("bench", BODY, ArmorMaterial.SheetMetal, 1.0)
        plate("dashboard", BODY, ArmorMaterial.SheetMetal, 1.0)
        plate("engine", ENGINE, ArmorMaterial.Aluminium, 2.0)
        plate("intake", ENGINE, ArmorMaterial.Aluminium, 2.0)
        plate("fuel_tank", FUEL_TANK, ArmorMaterial.Aluminium, 1.5)
        plate("mast", ROTOR, ArmorMaterial.Steel, 6.0)
        plate("tail_gearbox", TAIL_ROTOR, ArmorMaterial.Steel, 3.0)
        plate("tail_shaft", TAIL_ROTOR, ArmorMaterial.Steel, 3.0)

        skip(
            "lamp", "gauge_panel", "stick", "door_handle", "engine_grille", "exhaust", "fuel_cap", "stripe",
            "tail_lamp"
        )

        glass("block/helicopter/glass", WINDOWS, 4.0)
    }

    //#endregion

    val COLLIDER_SOURCES = listOf(
        MOTORBIKE_COLLIDERS, BUGGY_COLLIDERS, ARMORED_CAR_COLLIDERS, HELICOPTER_COLLIDERS
    )

    init {
        assignCategory(ItemCategory.Gear, MOTORBIKE_ITEM, BUGGY_ITEM, ARMORED_CAR_ITEM, HELICOPTER_ITEM)
    }

    fun createBuggyModel() = CarModel(
        body = FlwModels.BUGGY_BODY,
        glass = null,
        wheel = FlwModels.BUGGY_WHEEL,
        tieRod = FlwModels.BUGGY_TIE_ROD,
        steeringArm = 3.1,
        wheels = listOf(
            CarWheel(WHEEL_FRONT_RIGHT, Vec3(-1.6, 5.5, 22.0), -3.4, FlwModels.BUGGY_KNUCKLE_RIGHT),
            CarWheel(WHEEL_FRONT_LEFT, Vec3(17.6, 5.5, 22.0), 3.4, FlwModels.BUGGY_KNUCKLE_LEFT),
            CarWheel(WHEEL_REAR_RIGHT, Vec3(-5.0, 5.5, -5.0), 0.0, null),
            CarWheel(WHEEL_REAR_LEFT, Vec3(21.0, 5.5, -5.0), 0.0, null)
        ),
        scale = BUGGY_SCALE,
        shadow = 1.1f
    )

    fun createArmoredCarModel() = CarModel(
        body = FlwModels.ARMORED_CAR_HULL,
        glass = VehicleGlass(FlwModels.ARMORED_CAR_GLASS, FlwModels.ARMORED_CAR_BROKEN_GLASS),
        wheel = FlwModels.ARMORED_CAR_WHEEL,
        tieRod = FlwModels.ARMORED_CAR_TIE_ROD,
        steeringArm = 3.1,
        wheels = listOf(
            CarWheel(WHEEL_FRONT_RIGHT, Vec3(2.2, 5.4, 21.2), -3.4, FlwModels.ARMORED_CAR_KNUCKLE_RIGHT),
            CarWheel(WHEEL_FRONT_LEFT, Vec3(13.8, 5.4, 21.2), 3.4, FlwModels.ARMORED_CAR_KNUCKLE_LEFT),
            CarWheel(null, Vec3(-1.2, 5.4, 4.2), 0.0, null),
            CarWheel(null, Vec3(17.2, 5.4, 4.2), 0.0, null),
            CarWheel(WHEEL_REAR_RIGHT, Vec3(-1.2, 5.4, -7.6), 0.0, null),
            CarWheel(WHEEL_REAR_LEFT, Vec3(17.2, 5.4, -7.6), 0.0, null)
        ),
        scale = ARMORED_CAR_SCALE,
        shadow = 1.6f
    )

    private fun createHelicopterModel() = HelicopterModel(
        cabin = FlwModels.HELICOPTER_CABIN,
        glass = VehicleGlass(FlwModels.HELICOPTER_GLASS, FlwModels.HELICOPTER_BROKEN_GLASS),
        tail = FlwModels.HELICOPTER_TAIL,
        mainRotor = FlwModels.HELICOPTER_MAIN_ROTOR,
        tailRotor = FlwModels.HELICOPTER_TAIL_ROTOR,
        tailShift = HELICOPTER_TAIL_SHIFT,
        mast = Vec3(8.0, 31.4, 8.0),
        tailRotorHub = Vec3(11.2, 19.4, -49.0),
        mainRotorScale = 1.5f,
        scale = HELICOPTER_SCALE,
        shadow = 2.0f
    )

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerEntityRenderer(MOTORBIKE_ENTITY.get()) { MotorbikeRenderer(it) }
        event.registerEntityRenderer(BUGGY_ENTITY.get()) { CarRenderer(it, createBuggyModel()) }
        event.registerEntityRenderer(ARMORED_CAR_ENTITY.get()) { CarRenderer(it, createArmoredCarModel()) }
        event.registerEntityRenderer(HELICOPTER_ENTITY.get()) { HelicopterRenderer(it, createHelicopterModel()) }
    }
}
