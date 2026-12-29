@file:Suppress("unused", "RedundantSamConstructor")

package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraft.tags.BlockTags
import net.minecraft.world.level.block.Block
import net.minecraft.world.phys.AABB
import net.minecraftforge.client.event.EntityRenderersEvent
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.geometry.BoundingBox3d
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.ageseries.libage.sim.ChemicalElement
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.Material
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.utils.addUnique
import org.eln2.mc.FrictionNodeDescription
import org.eln2.mc.NodeFrictionDescription
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import org.eln2.mc.client.render.foundation.FlwVisualizerRegistry.setPartVisualizer
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockItemOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockOnly
import org.eln2.mc.common.blocks.BlockRegistry.defineDelegateMap
import org.eln2.mc.common.blocks.foundation.BigBlockItem
import org.eln2.mc.common.cells.CellRegistry
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.cells.foundation.CellProvider
import org.eln2.mc.common.cells.foundation.ElectricalSize
import org.eln2.mc.common.cells.foundation.KineticSize
import org.eln2.mc.common.content.*
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.modules.ContentManager.withTagDatagen
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.common.parts.PartRegistry
import org.eln2.mc.common.parts.PartRegistry.partImmediateBB
import org.eln2.mc.common.parts.PartRegistry.partMemoizeBB
import org.eln2.mc.common.parts.foundation.PartFactory
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.extensions.data3D
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.Base6Direction3dMask
import org.eln2.mc.monopolarMapPlanar
import java.util.function.Supplier

object Eln2Kinetic : ContentModule() {
    //#region Registration Helpers

    class JointInfo(
        val id: String,
        val cell: RegistryObject<CellProvider<MultiJointCell>>,
        val partInfo: PartRegistry.PartRegistryItem,
        val model: Supplier<JointPartModel>
    )

    private val JOINTS_FOR_VISUALIZER_REGISTRY = LinkedHashSet<JointInfo>()

    class JointBuilder {
        var baseThermalData = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(40.0, KILOGRAM)
        )

        /**
         * Calculated from the model's 7, 1.4, 1.4 size with iron's density:
         * */
        var shaftMass = Quantity(26.37482, KILOGRAM)

        var mask = Base6Direction3dMask.EMPTY

        val ratios = DoubleArray(6) { 0.0 }

        var kineticSize = KineticSize.Standard

        /**
         * Calculated like the thermal data above:
         * */
        var inertia = Quantity(0.03365, KILOGRAM_METER2)

        var friction = NodeFrictionDescription(
            0.01,
            Quantity(1e-5, NEWTON_METER),
            Quantity(0.1, NEWTON_METER)
        )

        var maxTorque = IRON_JOINT_MAX_TORQUE

        var breakdownVelocity = IRON_JOINT_BREAKDOWN_VELOCITY

        var cooling = ConnectionParameters.DEFAULT

        /**
         * If true, all shafts will be instanced and displayed.
         * */
        var alwaysInstanceShafts = false

        fun withShaft(direction: Base6Direction3d, ratio: Double) {
            mask += direction
            ratios[direction.data3D] = ratio
        }

        class Finished(val modelSupplier: Supplier<JointPartModel>)

        fun finish(modelSupplier: Supplier<JointPartModel>) = Finished(modelSupplier)
    }

    fun joint(id: String, size: Vector3d, build: JointBuilder.() -> JointBuilder.Finished) : JointInfo {
        val builder = JointBuilder()
        val data = build(builder)

        val cell = CellRegistry.cellImmediate(id) { ci ->
            MultiJointCell(
                ci,
                builder.baseThermalData,
                builder.shaftMass,
                builder.mask,
                builder.ratios,
                builder.kineticSize,
                FrictionNodeDescription(
                    builder.inertia,
                    builder.friction
                ),
                builder.breakdownVelocity,
                builder.maxTorque,
                builder.alwaysInstanceShafts,
                builder.cooling
            )
        }

        val part = partImmediateBB(id, size) { ci ->
            JointPart(ci, cell, builder.mask)
        }

        val obj = JointInfo(id, cell, part, data.modelSupplier)
        JOINTS_FOR_VISUALIZER_REGISTRY.addUnique(obj)
        assignCategory(ItemCategory.Machines, part.item)

        return obj
    }

    private fun registerJointVisualizers() {
        JOINTS_FOR_VISUALIZER_REGISTRY.forEach {
            setPartVisualizer<JointPart>(it.partInfo.part.get()) { ctx, part ->
                JointPartVisual(ctx, part, it.model.get())
            }
        }
    }

    //#endregion

    override fun registerBlockEntityVisualizers() {
        VisualizerRegistry.setVisualizer(
            WIND_TURBINE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::WindTurbineBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            CENTRIFUGAL_PUMP_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::CentrifugalPumpBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            STIRLING_ENGINE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::StirlingEngineBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            WATER_WHEEL_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::WaterWheelBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            HARVESTER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::HarvesterBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            BUCKET_ELEVATOR_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::BucketElevatorVisual) { false }
        )

        VisualizerRegistry.setVisualizer(
            CONVEYOR_BELT_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::ConveyorBeltBlockEntityVisual) { false }
        )

        VisualizerRegistry.setVisualizer(
            SORTING_BELT_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::ConveyorBeltBlockEntityVisual) { false }
        )
    }

    override fun registerPartVisualizers() {
        registerJointVisualizers()
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(
            WIND_TURBINE_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            CENTRIFUGAL_PUMP_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            STIRLING_ENGINE_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            WATER_WHEEL_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(HARVESTER_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
        event.registerBlockEntityRenderer(BUCKET_ELEVATOR_BLOCK_ENTITY.get(), ::BucketElevatorRenderer)
        event.registerBlockEntityRenderer(CONVEYOR_BELT_BLOCK_ENTITY.get(), ::ConveyorBeltRenderer)
        event.registerBlockEntityRenderer(SORTING_BELT_BLOCK_ENTITY.get(), ::SortingBeltRenderer)
    }

    //#region Joints

    val JOINT_SOUND = soundEventVariableRange("shaft")

    val IRON_JOINT_MAX_TORQUE = Quantity(3000.0, NEWTON_METER)
    val IRON_JOINT_BREAKDOWN_VELOCITY = Quantity(50.0, REVOLUTION_PER_SECOND)
    val STEEL_JOINT_MAX_TORQUE = Quantity(10_000.0, NEWTON_METER)
    val STEEL_JOINT_BREAKDOWN_VELOCITY = Quantity(100.0, REVOLUTION_PER_SECOND)

    /**
     * Standard straight shaft. Not dynamically instanced, for visual purposes.
     * */
    val PRIMITIVE_STANDARD_IRON_STRAIGHT_JOINT = joint("primitive_standard_iron_straight_joint", Vector3d(6.0, 10.0, 16.0)) {
        withShaft(Base6Direction3d.Front, 1.0)
        withShaft(Base6Direction3d.Back, 1.0)

        alwaysInstanceShafts = true

        finish {
            JointPartModel.homogenous(
                FlwModels.STANDARD_IRON_STRAIGHT_JOINT_BODY,
                FlwModels.STANDARD_IRON_STRAIGHT_JOINT_SHAFT,
                FlwModels.STANDARD_IRON_STRAIGHT_JOINT_SHAFT_BODY
            )
        }
    }

    /**
     * Dynamic 5-ended joint. The mother of all kinetic joints.
     * It is not 6-ended because the part attaches to the substrate via a pedestal, so the system looks more rugged.
     * */
    val PRIMITIVE_STANDARD_IRON_HUB_JOINT = joint("primitive_standard_iron_hub_joint", Vector3d(16.0, 10.0, 16.0)) {
        withShaft(Base6Direction3d.Front, 1.0)
        withShaft(Base6Direction3d.Back, 1.0)
        withShaft(Base6Direction3d.Left, -1.0)
        withShaft(Base6Direction3d.Right, -1.0)
        withShaft(Base6Direction3d.Up, 1.0)

        finish {
            JointPartModel.build(FlwModels.STANDARD_IRON_HUB_JOINT_HUB) {
                Base6Direction3dMask.HORIZONTALS.forEach {
                    withModel(
                        it,
                        FlwModels.STANDARD_IRON_HUB_JOINT_SHAFT,
                        FlwModels.STANDARD_IRON_HUB_JOINT_SHAFT_BODY
                    )
                }

                withModel(
                    Base6Direction3d.Up,
                    FlwModels.STANDARD_IRON_HUB_JOINT_SHAFT,
                    null
                )
            }
        }
    }

    private fun gearbox(
        id: String,
        ratio: Double,
        body: PartialModel,
        fastShaft: PartialModel,
        slowShaft: PartialModel,
        customize: JointBuilder.() -> Unit = { }
    ) = joint(id, Vector3d(12.0, 13.5, 16.0)) {
        withShaft(Base6Direction3d.Front, ratio)
        withShaft(Base6Direction3d.Back, 1.0)

        baseThermalData = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(120.0, KILOGRAM)
        )

        inertia = Quantity(0.1, KILOGRAM_METER2)

        friction = NodeFrictionDescription(
            0.02,
            Quantity(0.25, NEWTON_METER),
            Quantity(0.5, NEWTON_METER)
        )

        alwaysInstanceShafts = true
        customize()

        finish {
            JointPartModel.build(body) {
                withModel(Base6Direction3d.Front, fastShaft, null)
                withModel(Base6Direction3d.Back, slowShaft, null)
            }
        }
    }

    val IRON_GEARBOX_2 = gearbox(
        "iron_gearbox_2",
        2.0,
        FlwModels.IRON_GEARBOX_2_BODY,
        FlwModels.IRON_GEARBOX_2_SHAFT_FAST,
        FlwModels.IRON_GEARBOX_2_SHAFT_SLOW
    )

    val IRON_GEARBOX_4 = gearbox(
        "iron_gearbox_4",
        4.0,
        FlwModels.IRON_GEARBOX_4_BODY,
        FlwModels.IRON_GEARBOX_4_SHAFT_FAST,
        FlwModels.IRON_GEARBOX_4_SHAFT_SLOW
    )

    private fun JointBuilder.makeOfSteel(wear: NodeFrictionDescription) {
        friction = wear
        maxTorque = STEEL_JOINT_MAX_TORQUE
        breakdownVelocity = STEEL_JOINT_BREAKDOWN_VELOCITY
    }

    private val BALL_BEARING_FRICTION = NodeFrictionDescription(
        0.006,
        Quantity(1e-5, NEWTON_METER),
        Quantity(0.05, NEWTON_METER)
    )

    private val STEEL_GEAR_FRICTION = NodeFrictionDescription(
        0.015,
        Quantity(0.15, NEWTON_METER),
        Quantity(0.3, NEWTON_METER)
    )

    val STEEL_STRAIGHT_JOINT = joint("steel_straight_joint", Vector3d(6.0, 10.0, 16.0)) {
        withShaft(Base6Direction3d.Front, 1.0)
        withShaft(Base6Direction3d.Back, 1.0)
        makeOfSteel(BALL_BEARING_FRICTION)

        alwaysInstanceShafts = true

        finish {
            JointPartModel.homogenous(
                FlwModels.STEEL_STRAIGHT_JOINT_BODY,
                FlwModels.STEEL_STRAIGHT_JOINT_SHAFT,
                FlwModels.STEEL_STRAIGHT_JOINT_SHAFT_BODY
            )
        }
    }

    val STEEL_HUB_JOINT = joint("steel_hub_joint", Vector3d(16.0, 10.0, 16.0)) {
        withShaft(Base6Direction3d.Front, 1.0)
        withShaft(Base6Direction3d.Back, 1.0)
        withShaft(Base6Direction3d.Left, -1.0)
        withShaft(Base6Direction3d.Right, -1.0)
        withShaft(Base6Direction3d.Up, 1.0)
        makeOfSteel(BALL_BEARING_FRICTION)

        finish {
            JointPartModel.build(FlwModels.STEEL_HUB_JOINT_HUB) {
                Base6Direction3dMask.HORIZONTALS.forEach {
                    withModel(it, FlwModels.STEEL_HUB_JOINT_SHAFT, FlwModels.STEEL_HUB_JOINT_SHAFT_BODY)
                }

                withModel(Base6Direction3d.Up, FlwModels.STEEL_HUB_JOINT_SHAFT, null)
            }
        }
    }

    val STEEL_GEARBOX_2 = gearbox(
        "steel_gearbox_2",
        2.0,
        FlwModels.STEEL_GEARBOX_2_BODY,
        FlwModels.STEEL_GEARBOX_2_SHAFT_FAST,
        FlwModels.STEEL_GEARBOX_2_SHAFT_SLOW
    ) {
        makeOfSteel(STEEL_GEAR_FRICTION)
    }

    val STEEL_GEARBOX_4 = gearbox(
        "steel_gearbox_4",
        4.0,
        FlwModels.STEEL_GEARBOX_4_BODY,
        FlwModels.STEEL_GEARBOX_4_SHAFT_FAST,
        FlwModels.STEEL_GEARBOX_4_SHAFT_SLOW
    ) {
        makeOfSteel(STEEL_GEAR_FRICTION)
    }

    private val HARDWOOD = Material(
        "Hardwood",
        Quantity(Double.POSITIVE_INFINITY),
        Quantity(0.17, WATT_PER_METER_KELVIN),
        Quantity(1700.0, JOULE_PER_KILOGRAM_KELVIN),
        Quantity(750.0, KILOGRAM_PER_METER3)
    )

    val WOODEN_JOINT_MAX_TORQUE = Quantity(1000.0, NEWTON_METER)
    val WOODEN_JOINT_BREAKDOWN_VELOCITY = Quantity(15.0, REVOLUTION_PER_SECOND)

    private fun JointBuilder.makeOfHardwood(mass: Quantity<Mass>, wear: NodeFrictionDescription) {
        baseThermalData = ThermalMassDefinition(HARDWOOD, mass = mass)
        shaftMass = Quantity(4.0, KILOGRAM)
        friction = wear
        maxTorque = WOODEN_JOINT_MAX_TORQUE
        breakdownVelocity = WOODEN_JOINT_BREAKDOWN_VELOCITY
    }

    private val WOODEN_BEARING_FRICTION = NodeFrictionDescription(
        0.02,
        Quantity(0.1, NEWTON_METER),
        Quantity(0.3, NEWTON_METER)
    )

    private val WOODEN_GEAR_FRICTION = NodeFrictionDescription(
        0.035,
        Quantity(0.5, NEWTON_METER),
        Quantity(1.0, NEWTON_METER)
    )

    val WOODEN_STRAIGHT_JOINT = joint("wooden_straight_joint", Vector3d(7.0, 10.0, 16.0)) {
        withShaft(Base6Direction3d.Front, 1.0)
        withShaft(Base6Direction3d.Back, 1.0)
        makeOfHardwood(Quantity(12.0, KILOGRAM), WOODEN_BEARING_FRICTION)

        alwaysInstanceShafts = true

        finish {
            JointPartModel.homogenous(
                FlwModels.WOODEN_STRAIGHT_JOINT_BODY,
                FlwModels.WOODEN_STRAIGHT_JOINT_SHAFT,
                FlwModels.WOODEN_STRAIGHT_JOINT_SHAFT_BODY
            )
        }
    }

    val WOODEN_HUB_JOINT = joint("wooden_hub_joint", Vector3d(16.0, 10.0, 16.0)) {
        withShaft(Base6Direction3d.Front, 1.0)
        withShaft(Base6Direction3d.Back, 1.0)
        withShaft(Base6Direction3d.Left, -1.0)
        withShaft(Base6Direction3d.Right, -1.0)
        withShaft(Base6Direction3d.Up, 1.0)
        makeOfHardwood(Quantity(20.0, KILOGRAM), WOODEN_BEARING_FRICTION)

        finish {
            JointPartModel.build(FlwModels.WOODEN_HUB_JOINT_HUB) {
                Base6Direction3dMask.HORIZONTALS.forEach {
                    withModel(it, FlwModels.WOODEN_HUB_JOINT_SHAFT, FlwModels.WOODEN_HUB_JOINT_SHAFT_BODY)
                }

                withModel(Base6Direction3d.Up, FlwModels.WOODEN_HUB_JOINT_SHAFT, null)
            }
        }
    }

    val WOODEN_GEARBOX_2 = gearbox(
        "wooden_gearbox_2",
        2.0,
        FlwModels.WOODEN_GEARBOX_2_BODY,
        FlwModels.WOODEN_GEARBOX_2_SHAFT_FAST,
        FlwModels.WOODEN_GEARBOX_2_SHAFT_SLOW
    ) {
        makeOfHardwood(Quantity(35.0, KILOGRAM), WOODEN_GEAR_FRICTION)
    }

    val WOODEN_GEARBOX_4 = gearbox(
        "wooden_gearbox_4",
        4.0,
        FlwModels.WOODEN_GEARBOX_4_BODY,
        FlwModels.WOODEN_GEARBOX_4_SHAFT_FAST,
        FlwModels.WOODEN_GEARBOX_4_SHAFT_SLOW
    ) {
        makeOfHardwood(Quantity(40.0, KILOGRAM), WOODEN_GEAR_FRICTION)
    }

    //#endregion

    //#region Flywheel, Clutch and Hand Crank

    val INLINE_SHAFT_MAP = directionPoleMapPlanar(Base6Direction3d.Back, Base6Direction3d.Front)
    val INLINE_SHAFT_MASK = Base6Direction3d.Front + Base6Direction3d.Back

    private fun flywheelOptions(
        burstAngularVelocity: Quantity<AngularVelocity>,
        maxTorque: Quantity<Torque>
    ): FlywheelOptions {
        val mass = Quantity(1000.0, KILOGRAM)

        return FlywheelOptions(
            mass,
            Quantity(0.44, METER),
            NodeFrictionDescription(
                0.02,
                Quantity(0.5, NEWTON_METER),
                Quantity(1.0, NEWTON_METER)
            ),
            maxTorque,
            burstAngularVelocity,
            ThermalMassDefinition(ChemicalElement.Iron.asMaterial, mass = mass),
            ConnectionParameters.DEFAULT
        )
    }

    val IRON_FLYWHEEL_OPTIONS = flywheelOptions(IRON_JOINT_BREAKDOWN_VELOCITY, IRON_JOINT_MAX_TORQUE)
    val STEEL_FLYWHEEL_OPTIONS = flywheelOptions(Quantity(95.0, REVOLUTION_PER_SECOND), STEEL_JOINT_MAX_TORQUE)

    private fun flywheelCell(id: String, options: FlywheelOptions) = cellMemoize(id) {
        CellFactory {
            FlywheelCell(it, INLINE_SHAFT_MAP, options)
        }
    }

    val IRON_FLYWHEEL_CELL = flywheelCell("iron_flywheel", IRON_FLYWHEEL_OPTIONS)

    val IRON_FLYWHEEL_PART = partImmediateBB("iron_flywheel", 14.0, 15.0, 16.0) {
        FlywheelPart(it, IRON_FLYWHEEL_CELL, INLINE_SHAFT_MASK, FlwModels.IRON_FLYWHEEL_ROTOR)
    }

    val STEEL_FLYWHEEL_CELL = flywheelCell("steel_flywheel", STEEL_FLYWHEEL_OPTIONS)

    val STEEL_FLYWHEEL_PART = partImmediateBB("steel_flywheel", 14.0, 15.0, 16.0) {
        FlywheelPart(it, STEEL_FLYWHEEL_CELL, INLINE_SHAFT_MASK, FlwModels.STEEL_FLYWHEEL_ROTOR)
    }

    val HAND_CRANK_CELL = cellMemoize("hand_crank") {
        val map = monopolarMapPlanar(Base6Direction3d.Front)

        val options = HandCrankOptions(
            FrictionNodeDescription(
                Quantity(0.5, KILOGRAM_METER2),
                0.05,
                Quantity(1.5, NEWTON_METER),
                Quantity(2.5, NEWTON_METER)
            ),
            Quantity(40.0, NEWTON_METER),
            Quantity(18.0, RADIAN_PER_SECOND),
            Quantity(10.0, REVOLUTION_PER_SECOND),
            Quantity(0.4, SECOND),
            0.02f
        )

        CellFactory {
            HandCrankCell(it, map, options)
        }
    }

    val HAND_CRANK_PART = partImmediateBB("hand_crank", 8.0, 10.0, 14.0) {
        HandCrankPart(it, HAND_CRANK_CELL, Base6Direction3dMask.ofRelative(Base6Direction3d.Front))
    }

    val FRICTION_CLUTCH_SIGNAL_DIRECTION = Base6Direction3d.Right

    val FRICTION_CLUTCH_CONNECTION_MODELS = mapOf(
        FRICTION_CLUTCH_SIGNAL_DIRECTION to FlwModels.SIGNAL_WIRE_CONNECTION.hub
    )

    val FRICTION_CLUTCH_CELL = cellMemoize("friction_clutch") {
        val signalMap = monopolarMapPlanar(FRICTION_CLUTCH_SIGNAL_DIRECTION)

        val options = ClutchOptions(
            FrictionNodeDescription(
                Quantity(0.5, KILOGRAM_METER2),
                0.01,
                Quantity(0.1, NEWTON_METER),
                Quantity(0.2, NEWTON_METER)
            ),
            Quantity(800.0, NEWTON_METER),
            Quantity(600.0, NEWTON_METER),
            20.0,
            Quantity(80.0, REVOLUTION_PER_SECOND),
            Quantity(450.0, CELSIUS),
            ThermalMassDefinition(
                ChemicalElement.Iron.asMaterial,
                mass = Quantity(20.0, KILOGRAM)
            ),
            ConnectionParameters(conductance = Quantity(10.0, WATT_PER_KELVIN))
        )

        CellFactory {
            ClutchCell(it, INLINE_SHAFT_MAP, signalMap, options)
        }
    }

    val FRICTION_CLUTCH_PART = partImmediateBB("friction_clutch", 11.0, 13.0, 16.0) {
        ClutchPart(it, FRICTION_CLUTCH_CELL, INLINE_SHAFT_MASK)
    }

    val SHAFT_BRAKE_OPTIONS = ShaftBrakeOptions(
        FrictionNodeDescription(
            Quantity(2.0, KILOGRAM_METER2),
            0.01,
            Quantity(0.1, NEWTON_METER),
            Quantity(0.2, NEWTON_METER)
        ),
        Quantity(2000.0, NEWTON_METER),
        Quantity(1500.0, NEWTON_METER),
        100.0,
        Quantity(100.0, REVOLUTION_PER_SECOND),
        Quantity(600.0, CELSIUS),
        ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(60.0, KILOGRAM)
        ),
        ConnectionParameters(conductance = Quantity(15.0, WATT_PER_KELVIN))
    )

    val SHAFT_BRAKE_HEAT_DIRECTION = Base6Direction3d.Left
    val SHAFT_BRAKE_SIGNAL_DIRECTION = Base6Direction3d.Right

    val SHAFT_BRAKE_CONNECTION_MODELS = mapOf(
        SHAFT_BRAKE_SIGNAL_DIRECTION to FlwModels.SIGNAL_WIRE_CONNECTION.hub
    )

    val SHAFT_BRAKE_CELL = cellMemoize("shaft_brake") {
        val thermalMap = monopolarMapPlanar(SHAFT_BRAKE_HEAT_DIRECTION)
        val signalMap = monopolarMapPlanar(SHAFT_BRAKE_SIGNAL_DIRECTION)

        CellFactory {
            ShaftBrakeCell(it, INLINE_SHAFT_MAP, thermalMap, signalMap, SHAFT_BRAKE_OPTIONS)
        }
    }

    val SHAFT_BRAKE_PART = partImmediateBB("shaft_brake", 14.0, 14.0, 16.0) {
        ShaftBrakePart(it, SHAFT_BRAKE_CELL, INLINE_SHAFT_MASK)
    }

    //#endregion

    //#region Motors

    val MOTOR_KINETIC_SOUND = soundEventVariableRange("motor.kinetic")
    val MOTOR_ELECTROMAGNETIC_SOUND = soundEventVariableRange("motor.electromagnetic")

    val WIND_TURBINE_WIND_SOUND = soundEventVariableRange("turbine.wind")
    val WIND_TURBINE_ROTATION_SOUND = soundEventVariableRange("turbine.wind_rotation")

    val BASIC_DC_MOTOR_CELL_DIRECTION = Base6Direction3d.Front

    val BASIC_DC_MOTOR_CELL = cellMemoize("basic_dc_motor") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val kineticMap = monopolarMapPlanar(BASIC_DC_MOTOR_CELL_DIRECTION)

        val electricalSize = ElectricalSize.Standard
        val kineticSize = KineticSize.Standard

        val model = DcMotorOptions(
            FrictionNodeDescription(
                Quantity(3.1278, KILOGRAM_METER2),
                0.01,
                Quantity(1.0),
                Quantity(0.1)
            ),
            1e-6,
            Quantity(0.0667, OHM),
            Quantity(1.25, MILLI * HENRY),
            Quantity(2.05, VOLT_PER_RADIAN_PER_SECOND),
            Quantity(2.05, NEWTON_METER_PER_AMPERE),
            Quantity(100.0, REVOLUTION_PER_SECOND),
            Quantity(781.691, VOLT),
            Quantity(173.25, CELSIUS)
        )

        val thermalDef = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(2.1451, KILOGRAM) // Mass of the wiring itself. Not the entire rotor.
        )

        val leakage = ConnectionParameters.DEFAULT

        CellFactory {
            DcMotorCell(it,
                electricalMap, kineticMap,
                electricalSize, kineticSize,
                model,
                thermalDef, leakage
            )
        }
    }

    val BASIC_DC_MOTOR_PART = partMemoizeBB("basic_dc_motor", 16.0, 13.4, 16.0) {
        val soundOptions = DcMotorSoundOptions(
            Quantity(10.0, REVOLUTION_PER_SECOND),
            Quantity(12.0, KILO * WATT)
        )

        PartFactory {
            DcMotorPart(
                it,
                soundOptions,
                BASIC_DC_MOTOR_CELL,
                Base6Direction3dMask.ofRelative(BASIC_DC_MOTOR_CELL_DIRECTION)
            )
        }
    }

    val INDUSTRIAL_DC_MOTOR_POTENTIAL = Quantity(240.0, VOLT)
    val INDUSTRIAL_DC_MOTOR_POWER = Quantity(40.0, KILO * WATT)
    val INDUSTRIAL_DC_MOTOR_SPEED = Quantity(15.0, REVOLUTION_PER_SECOND)
    val INDUSTRIAL_DC_MOTOR_STARTER = MotorStarter(Quantity(240.0, AMPERE), INDUSTRIAL_DC_MOTOR_POTENTIAL, 6)

    val INDUSTRIAL_DC_MOTOR_OPTIONS = DcMotorOptions.create(
        INDUSTRIAL_DC_MOTOR_POTENTIAL,
        INDUSTRIAL_DC_MOTOR_POWER,
        INDUSTRIAL_DC_MOTOR_SPEED,
        0.92,
        Quantity(3.0, SECOND),
        INDUSTRIAL_DC_MOTOR_STARTER
    )

    val INDUSTRIAL_DC_MOTOR_CELL = cellMemoize("industrial_dc_motor") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val kineticMap = monopolarMapPlanar(Base6Direction3d.Front)
        val thermalDefinition = ThermalMassDefinition(
            ChemicalElement.Copper.asMaterial,
            mass = Quantity(80.0, KILOGRAM)
        )
        val leakage = ConnectionParameters(conductance = Quantity(70.0, WATT_PER_KELVIN))

        CellFactory {
            DcMotorCell(
                it,
                electricalMap, kineticMap,
                ElectricalSize.Standard, KineticSize.Standard,
                INDUSTRIAL_DC_MOTOR_OPTIONS,
                thermalDefinition, leakage
            )
        }
    }

    val INDUSTRIAL_DC_MOTOR_PART = partMemoizeBB("industrial_dc_motor", 16.0, 16.0, 16.0) {
        val soundOptions = DcMotorSoundOptions(INDUSTRIAL_DC_MOTOR_SPEED, INDUSTRIAL_DC_MOTOR_POWER)

        PartFactory {
            IndustrialDcMotorPart(
                it,
                soundOptions,
                INDUSTRIAL_DC_MOTOR_CELL,
                Base6Direction3dMask.ofRelative(Base6Direction3d.Front)
            )
        }
    }

    val ALTERNATOR_OPTIONS = AlternatorOptions(
        node = FrictionNodeDescription(
            Quantity(8.0, KILOGRAM_METER2),
            0.06,
            Quantity(1.0, NEWTON_METER),
            Quantity(2.0, NEWTON_METER)
        ),
        regulatedAngularVelocity = Quantity(85.0, RADIAN_PER_SECOND),
        breakdownAngularVelocity = Quantity(40.0, REVOLUTION_PER_SECOND),
        armatureResistance = Quantity(0.03, OHM),
        armatureInductance = Quantity(5.0, MILLI * HENRY),
        rectifierResistance = Quantity(0.002, OHM),
        fieldTimeConstant = Quantity(0.2, SECOND),
        maxCurrent = Quantity(250.0, AMPERE),
        defaultPotential = Quantity(240.0, VOLT),
        maxPotential = Quantity(400.0, VOLT),
        breakdownPotential = Quantity(800.0, VOLT),
        breakdownTemperature = Quantity(155.0, CELSIUS),
        thermalDefinition = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial.copy(thermalConductivity = Quantity(3000.0, WATT_PER_METER_KELVIN)),
            mass = Quantity(120.0, KILOGRAM)
        ),
        leakage = ConnectionParameters(conductance = Quantity(40.0, WATT_PER_KELVIN))
    )

    val ALTERNATOR_CELL = cellMemoize("alternator") {
        val kineticMap = monopolarMapPlanar(Base6Direction3d.Front)
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            AlternatorCell(it, kineticMap, electricalMap, signalMap, ALTERNATOR_OPTIONS)
        }
    }

    val ALTERNATOR_PART = partImmediateBB("alternator", 16.0, 16.0, 16.0) {
        AlternatorPart(it, ALTERNATOR_CELL, Base6Direction3dMask.ofRelative(Base6Direction3d.Front))
    }

    val VARIABLE_SPEED_MOTOR_OPTIONS = VariableSpeedMotorOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(45.0, KILO * WATT),
            inputResistance = Quantity(0.015, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(0.95, OHM),
            breakdownPotential = Quantity(600.0, VOLT)
        ),
        node = FrictionNodeDescription(
            Quantity(5.0, KILOGRAM_METER2),
            0.04,
            Quantity(0.5, NEWTON_METER),
            Quantity(1.0, NEWTON_METER)
        ),
        maxTorque = Quantity(600.0, NEWTON_METER),
        slip = Quantity(5.0, RADIAN_PER_SECOND),
        driveEfficiency = 0.95,
        windingLoss = Quantity(3.0, KILO * WATT),
        linkCapacity = Quantity(9.0, KILO * JOULE),
        defaultAngularVelocity = Quantity(104.72, RADIAN_PER_SECOND),
        maxAngularVelocity = Quantity(20.0, REVOLUTION_PER_SECOND),
        breakdownAngularVelocity = Quantity(40.0, REVOLUTION_PER_SECOND),
        deratingTemperature = Quantity(110.0, CELSIUS),
        shutdownTemperature = Quantity(140.0, CELSIUS),
        breakdownTemperature = Quantity(155.0, CELSIUS),
        thermalDefinition = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial.copy(thermalConductivity = Quantity(3000.0, WATT_PER_METER_KELVIN)),
            mass = Quantity(100.0, KILOGRAM)
        ),
        leakage = ConnectionParameters(conductance = Quantity(40.0, WATT_PER_KELVIN))
    )

    val VARIABLE_SPEED_MOTOR_CELL = cellMemoize("variable_speed_motor") {
        val kineticMap = monopolarMapPlanar(Base6Direction3d.Front)
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            VariableSpeedMotorCell(it, kineticMap, electricalMap, signalMap, VARIABLE_SPEED_MOTOR_OPTIONS)
        }
    }

    val VARIABLE_SPEED_MOTOR_PART = partImmediateBB("variable_speed_motor", 16.0, 16.0, 16.0) {
        VariableSpeedMotorPart(it, VARIABLE_SPEED_MOTOR_CELL, Base6Direction3dMask.ofRelative(Base6Direction3d.Front))
    }

    //#endregion

    init {
        assignCategory(
            ItemCategory.Machines,
            IRON_FLYWHEEL_PART.item, STEEL_FLYWHEEL_PART.item, HAND_CRANK_PART.item, FRICTION_CLUTCH_PART.item,
            SHAFT_BRAKE_PART.item,
            BASIC_DC_MOTOR_PART.item, INDUSTRIAL_DC_MOTOR_PART.item, ALTERNATOR_PART.item,
            VARIABLE_SPEED_MOTOR_PART.item
        )
    }

    //#region Centrifugal Pump

    val CENTRIFUGAL_PUMP_OPTIONS = CentrifugalPumpOptions(
        node = FrictionNodeDescription(
            Quantity(1.0, KILOGRAM_METER2),
            0.01,
            Quantity(0.2, NEWTON_METER),
            Quantity(0.4, NEWTON_METER)
        ),
        ratedAngularVelocity = Quantity(8.0, REVOLUTION_PER_SECOND),
        ratedHead = Quantity(12.0, METER),
        ratedFlow = 20.0,
        churningTorque = Quantity(5.0, NEWTON_METER),
        efficiency = 0.7,
        maxSuctionLift = 8,
        maxTorque = Quantity(1500.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(30.0, REVOLUTION_PER_SECOND),
        tankCapacity = 4000.0
    )

    val CENTRIFUGAL_PUMP_CELL = cellMemoize("centrifugal_pump") {
        val kineticMap = monopolarMapPlanar(Base6Direction3d.Front)

        CellFactory {
            CentrifugalPumpCell(it, kineticMap, CENTRIFUGAL_PUMP_OPTIONS)
        }
    }

    val CENTRIFUGAL_PUMP_BLOCK = blockAndItem("centrifugal_pump", ::CentrifugalPumpBlock).withSelfDrop()

    val CENTRIFUGAL_PUMP_BLOCK_ENTITY = blockEntityOnly(
        "centrifugal_pump", CENTRIFUGAL_PUMP_BLOCK, ::CentrifugalPumpBlockEntity
    )

    //#endregion

    //#region Stirling Engine

    val STIRLING_ENGINE_SOUND = soundEventVariableRange("engine.stirling")

    val STIRLING_ENGINE_OPTIONS = StirlingEngineOptions(
        node = FrictionNodeDescription(
            Quantity(4.0, KILOGRAM_METER2),
            0.01,
            Quantity(1.0, NEWTON_METER),
            Quantity(2.0, NEWTON_METER)
        ),
        maxTorque = Quantity(1500.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(30.0, REVOLUTION_PER_SECOND),
        breakdownTemperature = Quantity(1400.0, KELVIN),
        hotDefinition = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(10.0, KILOGRAM)
        ),
        coldDefinition = ThermalMassDefinition(
            ChemicalElement.Copper.asMaterial,
            mass = Quantity(20.0, KILOGRAM)
        ),
        hotLeakage = ConnectionParameters(conductance = Quantity(1.0, WATT_PER_KELVIN)),
        coldLeakage = ConnectionParameters(conductance = Quantity(20.0, WATT_PER_KELVIN)),
        conduction = Quantity(1.0, WATT_PER_KELVIN),
        torquePerKelvin = 0.25,
        speedPerKelvin = 0.14,
        minDifference = 40.0,
        relativeEfficiency = 0.5
    )

    val STIRLING_ENGINE_CELL = cellMemoize("stirling_engine") {
        val thermalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val kineticMap = monopolarMapPlanar(Base6Direction3d.Front)

        CellFactory {
            StirlingEngineCell(it, thermalMap, kineticMap, STIRLING_ENGINE_OPTIONS)
        }
    }

    val STIRLING_ENGINE_BLOCK = blockAndItem("stirling_engine", ::StirlingEngineBlock).withSelfDrop()

    val STIRLING_ENGINE_BLOCK_ENTITY =
        blockEntityOnly("stirling_engine", STIRLING_ENGINE_BLOCK, ::StirlingEngineBlockEntity)

    //#endregion

    //#region Conveyor Belt

    val CONVEYOR_BELT_OPTIONS = ConveyorBeltOptions(
        node = FrictionNodeDescription(
            Quantity(0.1, KILOGRAM_METER2),
            0.002,
            Quantity(0.2, NEWTON_METER),
            Quantity(0.3, NEWTON_METER)
        ),
        torquePerStack = Quantity(0.15, NEWTON_METER),
        travelPerRevolution = Quantity(0.125, METER),
        maxTorque = Quantity(1000.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(40.0, REVOLUTION_PER_SECOND)
    )

    val CONVEYOR_BELT_CELL = cellMemoize("conveyor_belt") {
        CellFactory {
            ConveyorBeltCell(it, CONVEYOR_BELT_OPTIONS)
        }
    }

    val CONVEYOR_BELT_BLOCK = blockAndItem("conveyor_belt", ::ConveyorBeltBlock).withSelfDrop()

    val CONVEYOR_BELT_BLOCK_ENTITY = blockEntityOnly("conveyor_belt", CONVEYOR_BELT_BLOCK, ::ConveyorBeltBlockEntity)

    val SORTING_BELT_BLOCK = blockAndItem("sorting_belt", ::SortingBeltBlock).withSelfDrop()

    val SORTING_BELT_BLOCK_ENTITY = blockEntityOnly("sorting_belt", SORTING_BELT_BLOCK, ::SortingBeltBlockEntity)

    //#endregion

    //#region Water Wheel

    val WATER_WHEEL_OPTIONS = WaterWheelOptions(
        node = FrictionNodeDescription(
            Quantity(1600.0, KILOGRAM_METER2),
            5.0,
            Quantity(20.0, NEWTON_METER),
            Quantity(40.0, NEWTON_METER)
        ),
        paddleRadius = Quantity(1.9, METER),
        massFlowPerSide = 600.0,
        streamVelocity = Quantity(2.0, METER_PER_SECOND),
        fallVelocity = Quantity(3.5, METER_PER_SECOND),
        maxWaterTorque = Quantity(2700.0, NEWTON_METER),
        maxShaftTorque = Quantity(6000.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(2.0, REVOLUTION_PER_SECOND)
    )

    val WATER_WHEEL_CELL = cellMemoize("water_wheel") {
        CellFactory {
            WaterWheelCell(it, INLINE_SHAFT_MAP, WATER_WHEEL_OPTIONS)
        }
    }

    val WATER_WHEEL_BLOCK = blockOnly("water_wheel", ::WaterWheelBlock).withSelfDrop()

    val WATER_WHEEL_BLOCK_ENTITY = blockEntityOnly("water_wheel", WATER_WHEEL_BLOCK, ::WaterWheelBlockEntity)

    val WATER_WHEEL_DELEGATE_MAP = defineDelegateMap("water_wheel") {
        val fullBlock = registerDelegate(
            0.0, 0.0, 0.0,
            1.0, 1.0, 1.0
        )

        for (x in -1..1) {
            for (y in -1..1) {
                if (x != 0 || y != 0) {
                    principal(x, y, 0, fullBlock)
                }
            }
        }
    }

    val WATER_WHEEL_BLOCK_ITEM = blockItemOnly("water_wheel") {
        WaterWheelItem(WATER_WHEEL_DELEGATE_MAP.value, WATER_WHEEL_BLOCK.get())
    }

    //#endregion

    //#region Bucket Elevator

    val BUCKET_ELEVATOR_OPTIONS = BucketElevatorOptions(
        node = FrictionNodeDescription(
            Quantity(2.0, KILOGRAM_METER2),
            NodeFrictionDescription(
                0.02,
                Quantity(4.0, NEWTON_METER),
                Quantity(6.0, NEWTON_METER)
            )
        ),
        maxTorque = Quantity(3000.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(40.0, REVOLUTION_PER_SECOND),
        travelPerRevolution = Quantity(0.125, METER),
        itemMass = Quantity(0.2, KILOGRAM),
        efficiency = 0.8,
        maxHeight = 32
    )

    val BUCKET_ELEVATOR_CELL = cellMemoize("bucket_elevator") {
        val map = directionPoleMapPlanar(Base6Direction3d.Right, Base6Direction3d.Left)

        CellFactory {
            BucketElevatorCell(it, map, BUCKET_ELEVATOR_OPTIONS)
        }
    }

    val BUCKET_ELEVATOR_FRAME_BLOCK = blockAndItem<Block>("bucket_elevator_frame") { BucketElevatorFrameBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)
        .withSelfDrop()

    val BUCKET_ELEVATOR_BLOCK = blockAndItem("bucket_elevator", ::BucketElevatorBlock).withSelfDrop()

    val BUCKET_ELEVATOR_BLOCK_ENTITY = blockEntityOnly(
        "bucket_elevator", BUCKET_ELEVATOR_BLOCK, ::BucketElevatorBlockEntity
    )

    //#endregion

    //#region Harvester

    val HARVESTER_OPTIONS = HarvesterOptions(
        node = FrictionNodeDescription(
            Quantity(3.0, KILOGRAM_METER2),
            NodeFrictionDescription(
                0.05,
                Quantity(15.0, NEWTON_METER),
                Quantity(20.0, NEWTON_METER)
            )
        ),
        maxTorque = Quantity(3000.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(30.0, REVOLUTION_PER_SECOND),
        shaftTurnsPerBoomTurn = 64.0,
        radius = 5.5
    )

    val HARVESTER_CELL = cellMemoize("harvester") {
        CellFactory {
            HarvesterCell(it, INLINE_SHAFT_MAP, HARVESTER_OPTIONS)
        }
    }

    val HARVESTER_BLOCK = blockOnly("harvester", ::HarvesterBlock).withSelfDrop()

    val HARVESTER_BLOCK_ENTITY = blockEntityOnly("harvester", HARVESTER_BLOCK, ::HarvesterBlockEntity)

    val HARVESTER_DELEGATE_MAP = defineDelegateMap("harvester") {
        delegate(0, 1, 0, AABB(0.25, 0.0, 0.25, 0.75, 0.95, 0.75))
    }

    val HARVESTER_BLOCK_ITEM = blockItemOnly("harvester") {
        BigBlockItem(HARVESTER_DELEGATE_MAP.value, HARVESTER_BLOCK.get())
    }

    //#endregion

    //#region Wind Turbine

    val BASIC_WIND_TURBINE_CELL = cellMemoize("basic_wind_turbine") {
        val options = WindTurbineOptions(
            BoundingBox3d.fromCenterSize(
                Vector3d.zero,
                16.0
            ),
            BoundingBox3d.fromCenterSize(
                Vector3d.zero,
                Vector3d(36.0 / 16.0, 77.0 / 16.0, 36.0 / 16.0)
            ),
            FrictionNodeDescription(
                Quantity(12.5, KILOGRAM_METER2),
                1.251,
                Quantity(0.01),
                Quantity(0.1)
            ),
            Quantity(1.5, METER),
            0.89159015861095
        )

        CellFactory {
            WindTurbineCell(it, options)
        }

    }

    val BASIC_WIND_TURBINE_DELEGATE_MAP = defineDelegateMap("basic_wind_turbine") {
        val fullBlock = registerDelegate(
            0.0, 0.0, 0.0,
            1.0, 1.0, 1.0
        )

        fun defineSlab(y: Int) {
            for(x in -1..1) {
                for(z in -1..1) {
                    principal(x, y, z, fullBlock)
                }
            }
        }

        defineSlab(1)
        defineSlab(2)
        defineSlab(3)
        defineSlab(4)
        defineSlab(5)
    }

    val BASIC_WIND_TURBINE_BLOCK = blockOnly("basic_wind_turbine") {
        WindTurbineBlock(
            BASIC_WIND_TURBINE_CELL,
            BASIC_WIND_TURBINE_DELEGATE_MAP.value,
            WindTurbine3dModel(
                FlwModels.BASIC_WIND_TURBINE_BASE,
                FlwModels.BASIC_WIND_TURBINE_ROTOR
            )
        )
    }.withSelfDrop()

    val BASIC_WIND_TURBINE_BLOCK_ITEM = blockItemOnly("basic_wind_turbine") {
        BigBlockItem(
            BASIC_WIND_TURBINE_DELEGATE_MAP.value,
            BASIC_WIND_TURBINE_BLOCK.get()
        )
    }

    // Single block entity for all turbines (implement new turbines by adding only a new block)
    val WIND_TURBINE_BLOCK_ENTITY = blockEntityOnly(
        "wind_turbine",
        BASIC_WIND_TURBINE_BLOCK,
        ::WindTurbineBlockEntity
    )

    //#endregion
}
