@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraft.core.BlockPos
import net.minecraft.tags.BlockTags
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraftforge.client.event.EntityRenderersEvent
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.*
import org.ageseries.libage.sim.ChemicalElement
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.FrictionNodeDescription
import org.eln2.mc.NodeFrictionDescription
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockItemOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockOnly
import org.eln2.mc.common.blocks.BlockRegistry.defineDelegateMap
import org.eln2.mc.common.blocks.foundation.BigBlockItem
import org.eln2.mc.common.blocks.foundation.ForwardingDelegateBlock
import org.eln2.mc.common.blocks.foundation.ForwardingDelegateBlockEntity
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.content.*
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.modules.ContentManager.withTagDatagen
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import org.eln2.mc.common.worldgen.FeatureRegistry.feature
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.monopolarMapPlanar

object Eln2Petroleum : ContentModule() {
    //#region Deposits

    val OIL_BEARING_ROCK = blockAndItem<Block>("oil_bearing_rock") { OilBearingRockBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)

    val OIL_SEEP = blockAndItem<Block>("oil_seep") { OilSeepBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_SHOVEL)
        .withSelfDrop()

    val GAS_BEARING_ROCK = blockAndItem<Block>("gas_bearing_rock") { GasBearingRockBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)

    val GAS_SEEP = blockAndItem<Block>("gas_seep") { GasSeepBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_SHOVEL)
        .withSelfDrop()

    val OIL_DEPOSIT_FEATURE = feature("oil_deposit", ::OilDepositFeature)

    //#endregion

    //#region Asphalt

    val ASPHALT = blockAndItem<Block>("asphalt") { AsphaltBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)
        .withSelfDrop()

    val MARKED_ASPHALT = blockAndItem<Block>("marked_asphalt") { MarkedAsphaltBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)
        .withSelfDrop()

    //#endregion

    init {
        assignCategory(
            ItemCategory.Materials,
            OIL_BEARING_ROCK.item, OIL_SEEP.item,
            GAS_BEARING_ROCK.item, GAS_SEEP.item,
            ASPHALT.item, MARKED_ASPHALT.item
        )
    }

    val MACHINE_PORT_BLOCK: RegistryObject<ForwardingDelegateBlock> = blockOnly("petroleum_machine_port") {
        ForwardingDelegateBlock { MACHINE_PORT_BLOCK_ENTITY }
    }

    val MACHINE_PORT_BLOCK_ENTITY: RegistryObject<BlockEntityType<ForwardingDelegateBlockEntity>> = blockEntityOnly(
        "petroleum_machine_port",
        MACHINE_PORT_BLOCK
    ) { position, state -> createMachinePort(position, state) }

    private fun createMachinePort(position: BlockPos, state: BlockState) =
        ForwardingDelegateBlockEntity(position, state, MACHINE_PORT_BLOCK_ENTITY.get())

    //#region Pumpjack

    val WELL_CASING = blockAndItem<Block>("well_casing") { WellCasingBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)
        .withSelfDrop()

    val PUMPJACK_OPTIONS = PumpjackOptions(
        node = FrictionNodeDescription(
            Quantity(4.0, KILOGRAM_METER2),
            NodeFrictionDescription(
                0.1,
                Quantity(3.0, NEWTON_METER),
                Quantity(5.0, NEWTON_METER)
            )
        ),
        maxTorque = Quantity(3000.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(30.0, REVOLUTION_PER_SECOND),
        shaftTurnsPerStroke = 30,
        strokeVolume = 10.0,
        pumpEfficiency = 0.7,
        loadRipple = 0.35,
        drillingTorque = Quantity(60.0, NEWTON_METER),
        drillingBaseEnergy = Quantity(10000.0, JOULE),
        drillingEnergyPerHardness = Quantity(5000.0, JOULE),
        tankCapacity = 4000.0,
        gasPerOil = 10.0,
        gasTankCapacity = 4000.0
    )

    val PUMPJACK_CELL = cellMemoize("pumpjack") {
        val map = directionPoleMapPlanar(Base6Direction3d.Right, Base6Direction3d.Left)

        CellFactory {
            PumpjackCell(it, map, PUMPJACK_OPTIONS)
        }
    }

    val PUMPJACK_BLOCK = blockOnly("pumpjack", ::PumpjackBlock).withSelfDrop()

    val PUMPJACK_BLOCK_ENTITY = blockEntityOnly("pumpjack", PUMPJACK_BLOCK, ::PumpjackBlockEntity)

    val PUMPJACK_DELEGATE_MAP = defineDelegateMap("pumpjack") {
        delegate(0, 1, 0, AABB(0.0, 0.0, 0.0, 1.0, 0.8, 1.0))
        delegate(0, 2, 0, AABB(0.0, 0.3, 0.3, 1.0, 1.0, 0.7))

        delegate(0, 0, -1, AABB(0.1, 0.0, 0.0, 0.9, 1.0, 1.0))
        delegate(0, 1, -1, AABB(0.15, 0.0, 0.0, 0.85, 1.0, 0.6))
        delegate(0, 2, -1, AABB(0.15, 0.3, 0.0, 0.85, 1.0, 1.0))

        delegate(0, 0, -2, AABB(0.1, 0.0, 0.0, 0.9, 1.0, 1.0))
        delegate(0, 1, -2, AABB(0.15, 0.0, 0.4, 0.85, 1.0, 1.0))
        delegate(0, 2, -2, AABB(0.15, 0.3, 0.0, 0.85, 1.0, 1.0))

        principal(0, 0, -3, MACHINE_PORT_BLOCK)
        delegate(0, 1, -3, AABB(0.35, 0.0, 0.35, 0.65, 1.0, 0.65))
        delegate(0, 2, -3, AABB(0.3, 0.0, 0.3, 0.7, 1.0, 1.0))
        delegate(0, 3, -3, AABB(0.3, 0.0, 0.3, 0.7, 0.6, 1.0))
    }

    val PUMPJACK_BLOCK_ITEM = blockItemOnly("pumpjack") {
        BigBlockItem(PUMPJACK_DELEGATE_MAP.value, PUMPJACK_BLOCK.get())
    }

    //#endregion

    //#region Diesel Engine

    val DIESEL_ENGINE_SOUND = soundEventVariableRange("engine.diesel")

    val DIESEL_ENGINE_OPTIONS = DieselEngineOptions(
        node = FrictionNodeDescription(
            Quantity(6.0, KILOGRAM_METER2),
            NodeFrictionDescription(
                0.15,
                Quantity(25.0, NEWTON_METER),
                Quantity(40.0, NEWTON_METER)
            )
        ),
        maxShaftTorque = Quantity(6000.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(40.0, REVOLUTION_PER_SECOND),
        peakTorque = Quantity(460.0, NEWTON_METER),
        peakTorqueAngularVelocity = Quantity(68.0, RADIAN_PER_SECOND),
        torqueFalloff = 0.6,
        ignitionAngularVelocity = Quantity(12.0, RADIAN_PER_SECOND),
        ignitionQuality = 0.25,
        idleAngularVelocity = Quantity(50.0, RADIAN_PER_SECOND),
        governedAngularVelocity = Quantity(104.72, RADIAN_PER_SECOND),
        cutoffAngularVelocity = Quantity(113.0, RADIAN_PER_SECOND),
        combustionEfficiency = 0.42,
        coolantHeatFraction = 0.2,
        regulatorOpenTemperature = Quantity(110.0, CELSIUS),
        regulatorClosedTemperature = Quantity(130.0, CELSIUS),
        breakdownTemperature = Quantity(400.0, CELSIUS),
        thermalDefinition = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial.copy(thermalConductivity = Quantity(3000.0, WATT_PER_METER_KELVIN)),
            mass = Quantity(150.0, KILOGRAM)
        ),
        leakage = ConnectionParameters(conductance = Quantity(20.0, WATT_PER_KELVIN)),
        tankCapacity = 1000.0
    )

    val DIESEL_ENGINE_CELL = cellMemoize("diesel_engine") {
        val shaftMap = monopolarMapPlanar(Base6Direction3d.Back)
        val coolantMap = monopolarMapPlanar(Base6Direction3d.Left)
        val throttleMap = monopolarMapPlanar(Base6Direction3d.Right)

        CellFactory {
            DieselEngineCell(it, shaftMap, coolantMap, throttleMap, DIESEL_ENGINE_OPTIONS)
        }
    }

    val DIESEL_ENGINE_BLOCK = blockOnly("diesel_engine", ::DieselEngineBlock).withSelfDrop()

    val DIESEL_ENGINE_BLOCK_ENTITY = blockEntityOnly("diesel_engine", DIESEL_ENGINE_BLOCK, ::DieselEngineBlockEntity)

    val DIESEL_ENGINE_DELEGATE_MAP = defineDelegateMap("diesel_engine") {
        delegate(0, 0, -1, AABB(0.1, 0.0, 0.0, 0.9, 1.0, 1.0))
        delegate(0, 1, -1, AABB(0.1, 0.0, 0.0, 0.9, 0.5, 1.0))
        principal(0, 0, -2, MACHINE_PORT_BLOCK)
        delegate(0, 1, -2, AABB(0.1, 0.0, 0.6, 0.75, 0.9, 1.0))
    }

    val DIESEL_ENGINE_BLOCK_ITEM = blockItemOnly("diesel_engine") {
        BigBlockItem(DIESEL_ENGINE_DELEGATE_MAP.value, DIESEL_ENGINE_BLOCK.get())
    }

    //#endregion

    //#region Gas Turbine

    val GAS_TURBINE_SOUND = soundEventVariableRange("engine.gas_turbine")

    val GAS_TURBINE_OPTIONS = GasTurbineOptions(
        node = FrictionNodeDescription(
            Quantity(20.0, KILOGRAM_METER2),
            NodeFrictionDescription(
                0.05,
                Quantity(8.0, NEWTON_METER),
                Quantity(12.0, NEWTON_METER)
            )
        ),
        maxShaftTorque = Quantity(8000.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(40.0, REVOLUTION_PER_SECOND),
        cycle = BraytonCycleOptions(
            massFlow = 1.2,
            pressureRatio = 10.0,
            compressorEfficiency = 0.84,
            turbineEfficiency = 0.88,
            partSpeedLoss = 0.4,
            ambientTemperature = Quantity(15.0, CELSIUS),
            maxInletTemperature = Quantity(1350.0, KELVIN),
            maxExhaustTemperature = Quantity(850.0, KELVIN)
        ),
        ignitionAngularVelocity = Quantity(31.0, RADIAN_PER_SECOND),
        ratedAngularVelocity = Quantity(157.08, RADIAN_PER_SECOND),
        cutoffAngularVelocity = Quantity(168.0, RADIAN_PER_SECOND),
        combustionEfficiency = 0.98,
        exchangerEffectiveness = 0.8,
        breakdownTemperature = Quantity(1000.0, KELVIN),
        thermalDefinition = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial.copy(thermalConductivity = Quantity(3000.0, WATT_PER_METER_KELVIN)),
            mass = Quantity(40.0, KILOGRAM)
        ),
        leakage = ConnectionParameters(conductance = Quantity(20.0, WATT_PER_KELVIN)),
        tankCapacity = 1000.0
    )

    val GAS_TURBINE_CELL = cellMemoize("gas_turbine") {
        val shaftMap = monopolarMapPlanar(Base6Direction3d.Back)
        val exhaustMap = monopolarMapPlanar(Base6Direction3d.Left)
        val throttleMap = monopolarMapPlanar(Base6Direction3d.Right)

        CellFactory {
            GasTurbineCell(it, shaftMap, exhaustMap, throttleMap, GAS_TURBINE_OPTIONS)
        }
    }

    val GAS_TURBINE_BLOCK = blockOnly("gas_turbine", ::GasTurbineBlock).withSelfDrop()

    val GAS_TURBINE_BLOCK_ENTITY = blockEntityOnly("gas_turbine", GAS_TURBINE_BLOCK, ::GasTurbineBlockEntity)

    val GAS_TURBINE_DELEGATE_MAP = defineDelegateMap("gas_turbine") {
        delegate(0, 1, 0, AABB(0.2, 0.0, 0.2, 0.8, 0.55, 0.8))
        delegate(0, 0, -1, AABB(0.1, 0.0, 0.0, 0.9, 1.0, 1.0))
        delegate(0, 1, -1)
        principal(0, 0, -2, MACHINE_PORT_BLOCK)
        delegate(0, 1, -2, AABB(0.05, 0.0, 0.0, 0.95, 0.6, 1.0))
    }

    val GAS_TURBINE_BLOCK_ITEM = blockItemOnly("gas_turbine") {
        BigBlockItem(GAS_TURBINE_DELEGATE_MAP.value, GAS_TURBINE_BLOCK.get())
    }

    //#endregion

    //#region Gas Wellhead

    val GAS_WELLHEAD_OPTIONS = GasWellheadOptions(
        node = FrictionNodeDescription(
            Quantity(1.0, KILOGRAM_METER2),
            NodeFrictionDescription(
                0.05,
                Quantity(1.0, NEWTON_METER),
                Quantity(2.0, NEWTON_METER)
            )
        ),
        maxTorque = Quantity(3000.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(30.0, REVOLUTION_PER_SECOND),
        drillingTorque = Quantity(60.0, NEWTON_METER),
        drillingBaseEnergy = Quantity(10000.0, JOULE),
        drillingEnergyPerHardness = Quantity(5000.0, JOULE),
        tankCapacity = 4000.0,
        maxFlowRate = 200.0,
        fullPressureLevels = 600,
        minimumPressure = 0.1
    )

    val GAS_WELLHEAD_CELL = cellMemoize("gas_wellhead") {
        val map = monopolarMapPlanar(Base6Direction3d.Front)

        CellFactory {
            GasWellheadCell(it, map, GAS_WELLHEAD_OPTIONS)
        }
    }

    val GAS_WELLHEAD_BLOCK = blockOnly("gas_wellhead", ::GasWellheadBlock).withSelfDrop()

    val GAS_WELLHEAD_BLOCK_ENTITY = blockEntityOnly("gas_wellhead", GAS_WELLHEAD_BLOCK, ::GasWellheadBlockEntity)

    val GAS_WELLHEAD_DELEGATE_MAP = defineDelegateMap("gas_wellhead") {
        delegate(0, 1, 0, AABB(0.25, 0.0, 0.25, 0.75, 0.95, 0.8))
    }

    val GAS_WELLHEAD_BLOCK_ITEM = blockItemOnly("gas_wellhead") {
        BigBlockItem(GAS_WELLHEAD_DELEGATE_MAP.value, GAS_WELLHEAD_BLOCK.get())
    }

    val GAS_WELLHEAD_SOUND = soundEventVariableRange("gas_wellhead")

    //#endregion

    //#region Flare Stack

    val FLARE_STACK_OPTIONS = FlareStackOptions(
        tankCapacity = 4000.0,
        burnedShare = 0.05,
        fullFlamePower = Quantity(60.0, KILO * WATT)
    )

    val FLARE_STACK_BLOCK = blockOnly("flare_stack", ::FlareStackBlock).withSelfDrop()

    val FLARE_STACK_BLOCK_ENTITY = blockEntityOnly("flare_stack", FLARE_STACK_BLOCK, ::FlareStackBlockEntity)

    val FLARE_STACK_DELEGATE_MAP = defineDelegateMap("flare_stack") {
        for (height in 1 until FlareStackBlockEntity.TIP_HEIGHT) {
            delegate(0, height, 0, AABB(0.35, 0.0, 0.35, 0.65, 1.0, 0.75))
        }

        delegate(0, FlareStackBlockEntity.TIP_HEIGHT, 0, AABB(0.25, 0.0, 0.25, 0.75, 0.85, 0.75))
    }

    val FLARE_STACK_BLOCK_ITEM = blockItemOnly("flare_stack") {
        BigBlockItem(FLARE_STACK_DELEGATE_MAP.value, FLARE_STACK_BLOCK.get())
    }

    val FLARE_STACK_SOUND = soundEventVariableRange("flare_stack")

    //#endregion

    override fun registerBlockEntityVisualizers() {
        VisualizerRegistry.setVisualizer(
            GAS_WELLHEAD_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::GasWellheadBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            FLARE_STACK_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::FlareStackBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            PUMPJACK_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::PumpjackBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            DIESEL_ENGINE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::DieselEngineBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            GAS_TURBINE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::GasTurbineBlockEntityVisual) { true }
        )
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(PUMPJACK_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
        event.registerBlockEntityRenderer(FLARE_STACK_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
        event.registerBlockEntityRenderer(GAS_WELLHEAD_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
        event.registerBlockEntityRenderer(DIESEL_ENGINE_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
        event.registerBlockEntityRenderer(GAS_TURBINE_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
    }
}
