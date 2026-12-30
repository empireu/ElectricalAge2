@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraft.client.renderer.ItemBlockRenderTypes
import net.minecraft.client.renderer.RenderType
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.phys.AABB
import net.minecraftforge.client.event.EntityRenderersEvent
import net.minecraftforge.fluids.FluidType
import net.minecraftforge.registries.RegistryObject
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.ClosedInterval
import org.ageseries.libage.data.KILOGRAM
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.Temperature
import org.ageseries.libage.data.WATT_PER_KELVIN
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.ageseries.libage.sim.ChemicalElement
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.utils.addUnique
import org.ageseries.libage.utils.putUnique
import org.eln2.mc.DEBUGGER_BREAK
import org.eln2.mc.FTL
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockItemOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockOnly
import org.eln2.mc.common.blocks.BlockRegistry.defineDelegateMap
import org.eln2.mc.common.blocks.foundation.BigBlockItem
import org.eln2.mc.common.cells.CellRegistry
import org.eln2.mc.common.cells.foundation.CellProvider
import org.eln2.mc.common.content.fluid.*
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.fluid.GasReleaseBlock
import org.eln2.mc.common.content.fluid.GasReleaseBlockEntity
import org.eln2.mc.common.content.processing.PhaseChangeModuleBlock
import org.eln2.mc.common.content.processing.PhaseChangeModuleBlockEntity
import org.eln2.mc.common.content.processing.PhaseChangeModuleBlockEntityVisual
import org.eln2.mc.common.content.processing.PhaseChangeModuleCell
import org.eln2.mc.common.content.processing.PhaseChangeModuleModel
import org.eln2.mc.common.fluids.ForgeFluidRegistry
import org.eln2.mc.common.fluids.ForgeFluidRegistry.basicForgeFluid
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.common.items.ItemRegistry
import org.eln2.mc.common.items.ItemRegistry.item
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import java.util.function.Supplier

object Eln2ForgeFluids : ContentModule() {
    //#region Registration Helpers

    /**
     * Deferred information for setting render layers in [setRenderLayers].
     * */
    private val renderLayerSetups = ArrayList<ForgeFluidRegistry.ForgeFluidRegistryItem>()

    /**
     * Sets the translucent render layer for the source and the flowing blocks of the fluid.
     * */
    fun ForgeFluidRegistry.BasicForgeFluidBuilder.withTranslucentLayer() {
        ContentManager.requireInit()

        this.onRegister {
            renderLayerSetups.add(it)
        }
    }

    /**
     * Read by [org.eln2.mc.Eln2ItemModelProviderDatagen] and [org.eln2.mc.common.ClientModEvents.registerItemColors].
     * */
    val CHEMICAL_BOTTLES_FOR_RESOLVE_AND_DATAGEN = LinkedHashMap<ForgeFluidRegistry.ForgeFluidRegistryItem, ChemicalBottleRegistryItem>()

    data class ChemicalBottleRegistryItem(
        val fluidRegistryItem: ForgeFluidRegistry.ForgeFluidRegistryItem,
        val tintColor: MyColor,
        val bottleItem: RegistryObject<ChemicalBottleItem>
    )

    /**
     * Registers a [ChemicalBottleItem] for the ELN2 fluid.
     * */
    fun ForgeFluidRegistry.BasicForgeFluidBuilder.withChemicalBottle(volume: Int = ChemicalBottleItem.DEFAULT_VOLUME) {
        ContentManager.requireInit()

        val tint = requireNotNull(this.tintColor) {
            DEBUGGER_BREAK("Bottle requires tint color")
        }

        this.onRegister {
            val bottle = ItemRegistry.item("${it.id}_bottle") {
                ChemicalBottleItem(it, volume)
            }

            assignCategory(ItemCategory.Chemicals, bottle)

            CHEMICAL_BOTTLES_FOR_RESOLVE_AND_DATAGEN.putUnique(it, ChemicalBottleRegistryItem(it, tint, bottle)) {
                DEBUGGER_BREAK("Duplicate chemical bottle for $this")
            }
        }
    }

    /**
     * Returns the chemical bottle for the [fluid] or null, if one isn't registered.
     * This is a slow operation.
     * */
    fun getChemicalBottle(fluid: Fluid) : ChemicalBottleItem? {
        val entry = CHEMICAL_BOTTLES_FOR_RESOLVE_AND_DATAGEN.entries.firstOrNull {
            it.key.get() == fluid
        } ?: return null

        return entry.value.bottleItem.get()
    }

    fun getChemicalBottle(fluid: ForgeFluidRegistry.ForgeFluidRegistryItem) = CHEMICAL_BOTTLES_FOR_RESOLVE_AND_DATAGEN[fluid]

    fun ForgeFluidRegistry.ForgeFluidRegistryItem.requireBottle() = getChemicalBottle(this) ?: FTL("Chemical bottle doesn't exist for $this")

    private val TANKS_FOR_VISUALIZER_AND_RENDERER_REGISTRY = LinkedHashSet<TankInfo>()

    data class TankInfo(
        val cell: RegistryObject<CellProvider<PhaseChangeModuleCell>>,
        val blockAndItem: BlockRegistry.BlockRegistryItem<PhaseChangeModuleBlock>,
        val blockEntity: RegistryObject<BlockEntityType<PhaseChangeModuleBlockEntity>>
    )

    fun tank(name: String, maxTemperature: Quantity<Temperature>, capacity: Int, modelSupplier: Supplier<PartialModel>) : TankInfo {
        val leakage = ConnectionParameters(conductance = Quantity(1.0, WATT_PER_KELVIN))

        val cell = CellRegistry.cellImmediate(name) {
            PhaseChangeModuleCell(it, leakage, maxTemperature, allowExternalConnections = false)
        }

        var blockEntity: RegistryObject<BlockEntityType<PhaseChangeModuleBlockEntity>>? = null

        val modelLazy = lazy {
            PhaseChangeModuleModel(false, modelSupplier)
        }

        val blockAndItem = BlockRegistry.blockAndItem(name) {
            PhaseChangeModuleBlock(cell, capacity, blockEntity!!, modelLazy.value)
        }

        blockAndItem.withSelfDrop()

        blockEntity = BlockRegistry.blockEntityOnly(name, blockAndItem, ::PhaseChangeModuleBlockEntity)

        val obj = TankInfo(cell, blockAndItem, blockEntity)
        TANKS_FOR_VISUALIZER_AND_RENDERER_REGISTRY.addUnique(obj)

        return obj
    }

    private fun registerTankVisualizers() {
        TANKS_FOR_VISUALIZER_AND_RENDERER_REGISTRY.forEach { obj ->
            VisualizerRegistry.setVisualizer(
                obj.blockEntity.get(),
                SimpleBlockEntityVisualizer(::PhaseChangeModuleBlockEntityVisual) { true }
            )
        }
    }

    private fun registerTankBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        TANKS_FOR_VISUALIZER_AND_RENDERER_REGISTRY.forEach { obj ->
            event.registerBlockEntityRenderer(
                obj.blockEntity.get(),
                DummyBlockEntityRendererProvider()
            )
        }
    }

    //#endregion

    override fun registerBlockEntityVisualizers() {
        registerTankVisualizers()

        VisualizerRegistry.setVisualizer(
            FLUID_PIPE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::FluidPipeBlockEntityVisual) { false }
        )

        VisualizerRegistry.setVisualizer(
            LARGE_TANK_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::LargeTankBlockEntityVisual) { true }
        )

        fun smallPressureTank(
            blockEntity: RegistryObject<BlockEntityType<PressureTankBlockEntity>>,
            body: PartialModel,
            needle: PartialModel
        ) = VisualizerRegistry.setVisualizer(
            blockEntity.get(),
            SimpleBlockEntityVisualizer({ context, tank, partialTick ->
                SmallPressureTankVisual(context, tank, partialTick, body, needle)
            }) { true }
        )

        smallPressureTank(
            BRONZE_PRESSURE_TANK_BLOCK_ENTITY,
            FlwModels.BRONZE_PRESSURE_TANK_BODY,
            FlwModels.BRONZE_PRESSURE_TANK_NEEDLE
        )

        smallPressureTank(
            STEEL_PRESSURE_TANK_BLOCK_ENTITY,
            FlwModels.STEEL_PRESSURE_TANK_BODY,
            FlwModels.STEEL_PRESSURE_TANK_NEEDLE
        )

        smallPressureTank(
            ALUMINIUM_PRESSURE_TANK_BLOCK_ENTITY,
            FlwModels.ALUMINIUM_PRESSURE_TANK_BODY,
            FlwModels.ALUMINIUM_PRESSURE_TANK_NEEDLE
        )

        fun largePressureTank(
            blockEntity: Supplier<BlockEntityType<PressureTankBlockEntity>>,
            half: PartialModel,
            dial: PartialModel,
            needle: PartialModel
        ) = VisualizerRegistry.setVisualizer(
            blockEntity.get(),
            SimpleBlockEntityVisualizer({ context, tank, partialTick ->
                LargePressureTankVisual(context, tank, partialTick, half, dial, needle)
            }) { true }
        )

        largePressureTank(
            LARGE_PRESSURE_TANK_BLOCK_ENTITY,
            FlwModels.LARGE_PRESSURE_TANK_HALF,
            FlwModels.LARGE_PRESSURE_TANK_DIAL,
            FlwModels.LARGE_PRESSURE_TANK_NEEDLE
        )

        largePressureTank(
            LARGE_LINED_PRESSURE_TANK_BLOCK_ENTITY,
            FlwModels.LARGE_LINED_PRESSURE_TANK_HALF,
            FlwModels.LARGE_LINED_PRESSURE_TANK_DIAL,
            FlwModels.LARGE_LINED_PRESSURE_TANK_NEEDLE
        )
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        registerTankBlockEntityRenderers(event)

        event.registerBlockEntityRenderer(
            FLUID_PIPE_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider(true)
        )

        event.registerBlockEntityRenderer(LARGE_TANK_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())

        listOf(
            BRONZE_PRESSURE_TANK_BLOCK_ENTITY,
            STEEL_PRESSURE_TANK_BLOCK_ENTITY,
            ALUMINIUM_PRESSURE_TANK_BLOCK_ENTITY,
            LARGE_PRESSURE_TANK_BLOCK_ENTITY,
            LARGE_LINED_PRESSURE_TANK_BLOCK_ENTITY
        ).forEach {
            event.registerBlockEntityRenderer(it.get(), DummyBlockEntityRendererProvider())
        }
    }

    /**
     * Registers the render layers from [renderLayerSetups].
     * */
    override fun setRenderLayers() {
        renderLayerSetups.forEach { fluid ->
            ItemBlockRenderTypes.setRenderLayer(fluid.source.get(), RenderType.translucent())
            ItemBlockRenderTypes.setRenderLayer(fluid.flowing.get(), RenderType.translucent())
        }
    }

    //#region Pipe

    val FLUID_PIPE_BLOCK = blockAndItem("fluid_pipe", ::FluidPipeBlockItem, ::FluidPipeBlock)
        .withSelfDrop()

    val FLUID_PIPE_BLOCK_ENTITY = blockEntityOnly(
        "fluid_pipe",
        FLUID_PIPE_BLOCK,
        ::FluidPipeBlockEntity
    )

    val FLUID_PIPE_EXTRACTION_VALVE = item("fluid_pipe_extraction_valve", ::FluidPipeModuleItem)
    val FLUID_PIPE_INSERTION_VALVE = item("fluid_pipe_insertion_valve", ::FluidPipeModuleItem)

    init {
        assignCategory(ItemCategory.Machines, FLUID_PIPE_EXTRACTION_VALVE, FLUID_PIPE_INSERTION_VALVE)
    }

    //#endregion

    //#region Tanks

    val IRON_TANK = tank("iron_tank", Quantity(500.0, CELSIUS), 4000) {
        FlwModels.IRON_TANK
    }

    val LARGE_TANK_OPTIONS = StorageTankOptions(
        capacity = 100_000.0,
        maxTemperature = Quantity(500.0, CELSIUS),
        hullMaterial = ChemicalElement.Iron.asMaterial,
        hullMass = Quantity(3000.0, KILOGRAM),
        leakage = Quantity(60.0, WATT_PER_KELVIN)
    )

    val LARGE_TANK_BLOCK = blockOnly("large_steel_tank", ::LargeTankBlock).withSelfDrop()

    val LARGE_TANK_BLOCK_ENTITY = blockEntityOnly("large_steel_tank", LARGE_TANK_BLOCK, ::LargeTankBlockEntity)

    val LARGE_TANK_DELEGATE_MAP = defineDelegateMap("large_steel_tank") {
        val base = AABB(0.0, 0.0, 0.0, 1.0, 0.13, 1.0)

        fun corner(x: Int, z: Int, shell: AABB) {
            delegate(x, 0, z, base, shell)
            delegate(x, 1, z, shell)
            delegate(x, 2, z, shell)
        }

        corner(-1, 0, AABB(0.45, 0.0, 0.0, 1.0, 1.0, 0.55))
        corner(1, 0, AABB(0.0, 0.0, 0.0, 0.55, 1.0, 0.55))
        corner(-1, -2, AABB(0.45, 0.0, 0.45, 1.0, 1.0, 1.0))
        corner(1, -2, AABB(0.0, 0.0, 0.45, 0.55, 1.0, 1.0))

        for ((x, z) in listOf(0 to -2, -1 to -1, 1 to -1)) {
            principal(x, 0, z) { Eln2Petroleum.MACHINE_PORT_BLOCK.get() }
            delegateBlock(x, 1, z)
            delegateBlock(x, 2, z)
        }

        delegateBlock(0, 1, 0)
        delegateBlock(0, 2, 0)
        delegateBlock(0, 0, -1)
        delegateBlock(0, 1, -1)
        principal(0, 2, -1) { Eln2Petroleum.MACHINE_PORT_BLOCK.get() }
    }

    val LARGE_TANK_BLOCK_ITEM = blockItemOnly("large_steel_tank") {
        BigBlockItem(LARGE_TANK_DELEGATE_MAP.value, LARGE_TANK_BLOCK.get())
    }

    //#endregion

    //#region Pressure Tanks

    val BRONZE_PRESSURE_TANK_OPTIONS = PressureTankOptions(
        volume = 8000.0,
        maxPressure = 10.0,
        maxHydrogenPressure = 10.0,
        hullMass = Quantity(150.0, KILOGRAM),
        leakage = Quantity(15.0, WATT_PER_KELVIN),
        maxTemperature = Quantity(200.0, CELSIUS),
        material = ChemicalElement.Copper.asMaterial
    )

    val BRONZE_PRESSURE_TANK_BLOCK = blockOnly("bronze_pressure_tank") {
        PressureTankBlock(BRONZE_PRESSURE_TANK_OPTIONS) { BRONZE_PRESSURE_TANK_DELEGATE_MAP }
    }.withSelfDrop()

    val BRONZE_PRESSURE_TANK_BLOCK_ENTITY = blockEntityOnly(
        "bronze_pressure_tank", BRONZE_PRESSURE_TANK_BLOCK, ::PressureTankBlockEntity
    )

    val BRONZE_PRESSURE_TANK_DELEGATE_MAP = defineDelegateMap("bronze_pressure_tank") {
        principal(0, 1, 0) { Eln2Petroleum.MACHINE_PORT_BLOCK.get() }
    }

    val BRONZE_PRESSURE_TANK_BLOCK_ITEM = blockItemOnly("bronze_pressure_tank") {
        BigBlockItem(BRONZE_PRESSURE_TANK_DELEGATE_MAP.value, BRONZE_PRESSURE_TANK_BLOCK.get())
    }

    val STEEL_PRESSURE_TANK_OPTIONS = PressureTankOptions(
        volume = 8000.0,
        maxPressure = 50.0,
        maxHydrogenPressure = 10.0,
        hullMass = Quantity(250.0, KILOGRAM),
        leakage = Quantity(15.0, WATT_PER_KELVIN),
        maxTemperature = Quantity(300.0, CELSIUS),
        material = ChemicalElement.Iron.asMaterial
    )

    val STEEL_PRESSURE_TANK_BLOCK = blockOnly("steel_pressure_tank") {
        PressureTankBlock(STEEL_PRESSURE_TANK_OPTIONS) { STEEL_PRESSURE_TANK_DELEGATE_MAP }
    }.withSelfDrop()

    val STEEL_PRESSURE_TANK_BLOCK_ENTITY = blockEntityOnly(
        "steel_pressure_tank", STEEL_PRESSURE_TANK_BLOCK, ::PressureTankBlockEntity
    )

    val STEEL_PRESSURE_TANK_DELEGATE_MAP = defineDelegateMap("steel_pressure_tank") {
        principal(0, 1, 0) { Eln2Petroleum.MACHINE_PORT_BLOCK.get() }
    }

    val STEEL_PRESSURE_TANK_BLOCK_ITEM = blockItemOnly("steel_pressure_tank") {
        BigBlockItem(STEEL_PRESSURE_TANK_DELEGATE_MAP.value, STEEL_PRESSURE_TANK_BLOCK.get())
    }

    val ALUMINIUM_PRESSURE_TANK_OPTIONS = PressureTankOptions(
        volume = 8000.0,
        maxPressure = 50.0,
        maxHydrogenPressure = 50.0,
        hullMass = Quantity(120.0, KILOGRAM),
        leakage = Quantity(15.0, WATT_PER_KELVIN),
        maxTemperature = Quantity(80.0, CELSIUS),
        material = ChemicalElement.Aluminum.asMaterial
    )

    val ALUMINIUM_PRESSURE_TANK_BLOCK = blockOnly("aluminium_pressure_tank") {
        PressureTankBlock(ALUMINIUM_PRESSURE_TANK_OPTIONS) { ALUMINIUM_PRESSURE_TANK_DELEGATE_MAP }
    }.withSelfDrop()

    val ALUMINIUM_PRESSURE_TANK_BLOCK_ENTITY = blockEntityOnly(
        "aluminium_pressure_tank", ALUMINIUM_PRESSURE_TANK_BLOCK, ::PressureTankBlockEntity
    )

    val ALUMINIUM_PRESSURE_TANK_DELEGATE_MAP = defineDelegateMap("aluminium_pressure_tank") {
        principal(0, 1, 0) { Eln2Petroleum.MACHINE_PORT_BLOCK.get() }
    }

    val ALUMINIUM_PRESSURE_TANK_BLOCK_ITEM = blockItemOnly("aluminium_pressure_tank") {
        BigBlockItem(ALUMINIUM_PRESSURE_TANK_DELEGATE_MAP.value, ALUMINIUM_PRESSURE_TANK_BLOCK.get())
    }

    val LARGE_PRESSURE_TANK_OPTIONS = PressureTankOptions(
        volume = 64_000.0,
        maxPressure = 50.0,
        maxHydrogenPressure = 10.0,
        hullMass = Quantity(2000.0, KILOGRAM),
        leakage = Quantity(60.0, WATT_PER_KELVIN),
        maxTemperature = Quantity(300.0, CELSIUS),
        material = ChemicalElement.Iron.asMaterial
    )

    val LARGE_PRESSURE_TANK_BLOCK = blockOnly("large_steel_pressure_tank") {
        PressureTankBlock(LARGE_PRESSURE_TANK_OPTIONS) { LARGE_PRESSURE_TANK_DELEGATE_MAP }
    }.withSelfDrop()

    val LARGE_PRESSURE_TANK_BLOCK_ENTITY = blockEntityOnly(
        "large_steel_pressure_tank", LARGE_PRESSURE_TANK_BLOCK, ::PressureTankBlockEntity
    )

    private fun largePressureTankDelegates(name: String) = defineDelegateMap(name) {
        for ((x, z) in listOf(1 to 0, 0 to -3, 1 to -3)) {
            principal(x, 0, z) { Eln2Petroleum.MACHINE_PORT_BLOCK.get() }
        }

        for (z in listOf(-1, -2)) {
            delegateBlock(0, 0, z)
            delegateBlock(1, 0, z)
        }

        for (z in -3..0) {
            delegateBlock(0, 1, z)
            delegateBlock(1, 1, z)
        }
    }

    val LARGE_PRESSURE_TANK_DELEGATE_MAP = largePressureTankDelegates("large_steel_pressure_tank")

    val LARGE_PRESSURE_TANK_BLOCK_ITEM = blockItemOnly("large_steel_pressure_tank") {
        BigBlockItem(LARGE_PRESSURE_TANK_DELEGATE_MAP.value, LARGE_PRESSURE_TANK_BLOCK.get())
    }

    val LARGE_LINED_PRESSURE_TANK_OPTIONS = LARGE_PRESSURE_TANK_OPTIONS.copy(
        maxHydrogenPressure = 50.0,
        maxTemperature = Quantity(200.0, CELSIUS)
    )

    val LARGE_LINED_PRESSURE_TANK_BLOCK = blockOnly("large_lined_pressure_tank") {
        PressureTankBlock(LARGE_LINED_PRESSURE_TANK_OPTIONS) { LARGE_LINED_PRESSURE_TANK_DELEGATE_MAP }
    }.withSelfDrop()

    val LARGE_LINED_PRESSURE_TANK_BLOCK_ENTITY = blockEntityOnly(
        "large_lined_pressure_tank", LARGE_LINED_PRESSURE_TANK_BLOCK, ::PressureTankBlockEntity
    )

    val LARGE_LINED_PRESSURE_TANK_DELEGATE_MAP = largePressureTankDelegates("large_lined_pressure_tank")

    val LARGE_LINED_PRESSURE_TANK_BLOCK_ITEM = blockItemOnly("large_lined_pressure_tank") {
        BigBlockItem(LARGE_LINED_PRESSURE_TANK_DELEGATE_MAP.value, LARGE_LINED_PRESSURE_TANK_BLOCK.get())
    }

    //#endregion

    //#region Fluid Containers

    val STEEL_BARREL_OPTIONS = FluidContainerOptions(
        volume = 8000,
        maxPressure = 1.0,
        maxHydrogenPressure = 1.0,
        radius = 6.6
    )

    val STEEL_BARREL_BLOCK = blockAndItem("steel_barrel", ::FluidContainerItem) {
        FluidContainerBlock(STEEL_BARREL_OPTIONS)
    }.withSelfDrop()

    val STEEL_BARREL_BLOCK_ENTITY = blockEntityOnly("steel_barrel", STEEL_BARREL_BLOCK, ::FluidContainerBlockEntity)

    val STEEL_GAS_CYLINDER_OPTIONS = FluidContainerOptions(
        volume = 400,
        maxPressure = 50.0,
        maxHydrogenPressure = 10.0,
        radius = 4.4
    )

    val STEEL_GAS_CYLINDER_BLOCK = blockAndItem("steel_gas_cylinder", ::FluidContainerItem) {
        FluidContainerBlock(STEEL_GAS_CYLINDER_OPTIONS)
    }.withSelfDrop()

    val STEEL_GAS_CYLINDER_BLOCK_ENTITY = blockEntityOnly(
        "steel_gas_cylinder", STEEL_GAS_CYLINDER_BLOCK, ::FluidContainerBlockEntity
    )

    val ALUMINIUM_GAS_CYLINDER_OPTIONS = FluidContainerOptions(
        volume = 400,
        maxPressure = 50.0,
        maxHydrogenPressure = 50.0,
        radius = 4.4
    )

    val ALUMINIUM_GAS_CYLINDER_BLOCK = blockAndItem("aluminium_gas_cylinder", ::FluidContainerItem) {
        FluidContainerBlock(ALUMINIUM_GAS_CYLINDER_OPTIONS)
    }.withSelfDrop()

    val ALUMINIUM_GAS_CYLINDER_BLOCK_ENTITY = blockEntityOnly(
        "aluminium_gas_cylinder", ALUMINIUM_GAS_CYLINDER_BLOCK, ::FluidContainerBlockEntity
    )

    val FLUID_CONTAINERS = listOf(STEEL_BARREL_BLOCK, STEEL_GAS_CYLINDER_BLOCK, ALUMINIUM_GAS_CYLINDER_BLOCK)

    //#endregion

    val STEAM = basicForgeFluid("steam") {
        tintColor = MyColor(150, 240, 240, 240)
        properties {
            FluidType.Properties.create()
                .density(-1000)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val PRESSURE_STEAM = basicForgeFluid("pressure_steam") {
        tintColor = MyColor(200, 250, 236, 220)
        properties {
            FluidType.Properties.create()
                .density(-1000)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val FUEL_GAS = basicForgeFluid("fuel_gas") {
        tintColor = MyColor(50, 200, 200, 200)
        properties {
            FluidType.Properties.create()
                .density(-100)
                .viscosity(50)
        }
    }

    val NAPHTHA = basicForgeFluid("naphtha") {
        tintColor = MyColor(200, 255, 255, 220)
        properties {
            FluidType.Properties.create()
                .density(700)
                .viscosity(800)
        }

        withTranslucentLayer()
        withChemicalBottle(volume = 50)
    }

    val NAPHTHA_GAS = basicForgeFluid("naphtha_gas") {
        tintColor = MyColor(100, 200, 240, 255)
        properties {
            FluidType.Properties.create()
                .density(-1000)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val CREOSOTE = basicForgeFluid("creosote") {
        tintColor = MyColor(200, 208, 218, 40)
        properties {
            FluidType.Properties.create()
                .density(1200)
                .viscosity(400)
        }

        withTranslucentLayer()
        withChemicalBottle(volume = 50)
    }

    val CREOSOTE_GAS = basicForgeFluid("creosote_gas") {
        tintColor = MyColor(100, 208, 218, 40)
        FluidType.Properties.create()
            .density(-600)
            .viscosity(100)
    }

    val COKE_GAS = basicForgeFluid("coke_gas") {
        tintColor = MyColor(150, 216, 250, 8)
        properties {
            FluidType.Properties.create()
                .density(-500)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val COAL_TAR = basicForgeFluid("coal_tar") {
        tintColor = MyColor(255, 20, 20, 20)
        properties {
            FluidType.Properties.create()
                .density(1180)
                .viscosity(5000)
        }
    }

    val HEAVY_COAL_TAR = basicForgeFluid("heavy_coal_tar") {
        tintColor = MyColor(255, 10, 10, 10)
        properties {
            FluidType.Properties.create()
                .density(1510)
                .viscosity(5500)
        }
    }

    val PITCH = basicForgeFluid("pitch") {
        tintColor = MyColor(255, 5, 5, 5)
        properties {
            FluidType.Properties.create()
                .density(2000)
                .viscosity(6000)
        }

        withChemicalBottle(volume = 50)
    }

    val CRUDE_OIL = basicForgeFluid("crude_oil") {
        tintColor = MyColor(255, 30, 20, 10)
        properties {
            FluidType.Properties.create()
                .density(850)
                .viscosity(2000)
        }

        withChemicalBottle()
    }

    val HEAVY_OIL = basicForgeFluid("heavy_oil") {
        tintColor = MyColor(255, 40, 20, 10)
        properties {
            FluidType.Properties.create()
                .density(950)
                .viscosity(4000)
        }
    }

    val DIESEL = basicForgeFluid("diesel") {
        tintColor = MyColor(200, 255, 200, 0)
        properties {
            FluidType.Properties.create()
                .density(830)
                .viscosity(1500)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val DIESEL_GAS = basicForgeFluid("diesel_gas") {
        tintColor = MyColor(100, 220, 200, 150)
        properties {
            FluidType.Properties.create()
                .density(-500)
                .viscosity(200)
        }

        withTranslucentLayer()
    }

    val BITUMEN = basicForgeFluid("bitumen") {
        tintColor = MyColor(255, 10, 10, 10)
        properties {
            FluidType.Properties.create()
                .density(1200)
                .viscosity(10000)
        }

        withChemicalBottle()
    }

    val LIQUID_METHANE = basicForgeFluid("liquid_methane") {
        tintColor = MyColor(180, 100, 100, 255)
        properties {
            FluidType.Properties.create()
                .density(420)
                .viscosity(500)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val METHANE = basicForgeFluid("methane") {
        tintColor = MyColor(100, 200, 200, 255)
        properties {
            FluidType.Properties.create()
                .density(-500)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val LIQUID_HYDROGEN = basicForgeFluid("liquid_hydrogen") {
        tintColor = MyColor(180, 200, 180, 255)
        properties {
            FluidType.Properties.create()
                .density(70)
                .viscosity(200)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val HYDROGEN = basicForgeFluid("hydrogen") {
        tintColor = MyColor(80, 220, 200, 255)
        properties {
            FluidType.Properties.create()
                .density(-1000)
                .viscosity(50)
        }

        withTranslucentLayer()
    }

    val LIQUID_NITROGEN = basicForgeFluid("liquid_nitrogen") {
        tintColor = MyColor(180, 200, 240, 255)
        properties {
            FluidType.Properties.create()
                .density(810)
                .viscosity(400)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val NITROGEN = basicForgeFluid("nitrogen") {
        tintColor = MyColor(100, 220, 240, 255)
        properties {
            FluidType.Properties.create()
                .density(-800)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val LIQUID_ACETYLENE = basicForgeFluid("liquid_acetylene") {
        tintColor = MyColor(180, 230, 230, 230)
        properties {
            FluidType.Properties.create()
                .density(620)
                .viscosity(500)
        }

        withTranslucentLayer()
    }

    val ACETYLENE = basicForgeFluid("acetylene") {
        tintColor = MyColor(100, 230, 230, 230)
        properties {
            FluidType.Properties.create()
                .density(-600)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val INSULATING_VARNISH = basicForgeFluid("insulating_varnish") {
        tintColor = MyColor(180, 28, 23, 23)
        properties {
            FluidType.Properties.create()
                .density(1500)
                .viscosity(4000)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val SULFUR_DIOXIDE = basicForgeFluid("sulfur_dioxide") {
        tintColor = MyColor(100, 230, 230, 170)
        properties {
            FluidType.Properties.create()
                .density(-600)
                .viscosity(50)
        }

        withTranslucentLayer()
    }

    val DILUTE_SULFURIC_ACID = basicForgeFluid("dilute_sulfuric_acid") {
        tintColor = MyColor(100, 255, 255, 200)
        properties {
            FluidType.Properties.create()
                .density(2400)
                .viscosity(600)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val ACIDIC_WATER = basicForgeFluid("acidic_water") {
        tintColor = MyColor(240, 128, 250, 232)
        fogColor = Vector3d(0.33, 0.81, 0.75)
        fog = ClosedInterval(0.5, 12.0)
        properties {
            FluidType.Properties.create()
                .density(1050)
                .viscosity(1000)
        }

        withTranslucentLayer()
    }

    val NITROGEN_DIOXIDE = basicForgeFluid("nitrogen_dioxide") {
        tintColor = MyColor(255, 102, 51, 34)
        properties {
            FluidType.Properties.create()
                .density(-600)
                .viscosity(60)
        }

        withTranslucentLayer()
    }

    val NITRIC_ACID = basicForgeFluid("nitric_acid") {
        tintColor = MyColor(170, 250, 232, 150)
        properties {
            FluidType.Properties.create()
                .density(1410)
                .viscosity(900)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val SULFUR_TRIOXIDE = basicForgeFluid("sulfur_trioxide") {
        tintColor = MyColor(150, 244, 244, 232)
        properties {
            FluidType.Properties.create()
                .density(-400)
                .viscosity(60)
        }

        withTranslucentLayer()
    }

    val CONCENTRATED_SULFURIC_ACID = basicForgeFluid("concentrated_sulfuric_acid") {
        tintColor = MyColor(190, 236, 226, 176)
        properties {
            FluidType.Properties.create()
                .density(1840)
                .viscosity(2400)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val HYDROCHLORIC_ACID = basicForgeFluid("hydrochloric_acid") {
        tintColor = MyColor(150, 222, 240, 170)
        properties {
            FluidType.Properties.create()
                .density(1180)
                .viscosity(1000)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val AMMONIA = basicForgeFluid("ammonia") {
        tintColor = MyColor(100, 196, 214, 255)
        properties {
            FluidType.Properties.create()
                .density(-900)
                .viscosity(60)
        }

        withTranslucentLayer()
    }

    val HYDROGEN_FLUORIDE = basicForgeFluid("hydrogen_fluoride") {
        tintColor = MyColor(110, 236, 226, 190)
        properties {
            FluidType.Properties.create()
                .density(-300)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val HYDROFLUORIC_ACID = basicForgeFluid("hydrofluoric_acid") {
        tintColor = MyColor(150, 236, 226, 176)
        properties {
            FluidType.Properties.create()
                .density(1150)
                .viscosity(1000)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val CHLOROFORM = basicForgeFluid("chloroform") {
        tintColor = MyColor(150, 214, 236, 214)
        properties {
            FluidType.Properties.create()
                .density(1490)
                .viscosity(560)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val SILANE = basicForgeFluid("silane") {
        tintColor = MyColor(100, 214, 202, 240)
        properties {
            FluidType.Properties.create()
                .density(-130)
                .viscosity(110)
        }

        withTranslucentLayer()
    }

    val CHLORODIFLUOROMETHANE = basicForgeFluid("chlorodifluoromethane") {
        tintColor = MyColor(100, 206, 230, 190)
        properties {
            FluidType.Properties.create()
                .density(-120)
                .viscosity(120)
        }

        withTranslucentLayer()
    }

    val TETRAFLUOROETHYLENE = basicForgeFluid("tetrafluoroethylene") {
        tintColor = MyColor(100, 232, 210, 236)
        properties {
            FluidType.Properties.create()
                .density(-110)
                .viscosity(120)
        }

        withTranslucentLayer()
    }

    val DICHLOROETHANE = basicForgeFluid("dichloroethane") {
        tintColor = MyColor(150, 222, 232, 206)
        properties {
            FluidType.Properties.create()
                .density(1250)
                .viscosity(840)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val BENZENE = basicForgeFluid("benzene") {
        tintColor = MyColor(140, 236, 230, 200)
        properties {
            FluidType.Properties.create()
                .density(876)
                .viscosity(650)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val CUMENE = basicForgeFluid("cumene") {
        tintColor = MyColor(150, 240, 222, 184)
        properties {
            FluidType.Properties.create()
                .density(862)
                .viscosity(740)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val ACETONE = basicForgeFluid("acetone") {
        tintColor = MyColor(130, 226, 234, 244)
        properties {
            FluidType.Properties.create()
                .density(790)
                .viscosity(320)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val ALLYL_CHLORIDE = basicForgeFluid("allyl_chloride") {
        tintColor = MyColor(150, 226, 240, 176)
        properties {
            FluidType.Properties.create()
                .density(940)
                .viscosity(340)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val EPICHLOROHYDRIN = basicForgeFluid("epichlorohydrin") {
        tintColor = MyColor(150, 212, 236, 222)
        properties {
            FluidType.Properties.create()
                .density(1180)
                .viscosity(1030)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val CYCLOHEXANE = basicForgeFluid("cyclohexane") {
        tintColor = MyColor(140, 222, 226, 236)
        properties {
            FluidType.Properties.create()
                .density(780)
                .viscosity(980)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val HEXAMETHYLENEDIAMINE = basicForgeFluid("hexamethylenediamine") {
        tintColor = MyColor(170, 244, 238, 214)
        properties {
            FluidType.Properties.create()
                .density(840)
                .viscosity(1460)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val DIMETHYLDICHLOROSILANE = basicForgeFluid("dimethyldichlorosilane") {
        tintColor = MyColor(150, 230, 216, 238)
        properties {
            FluidType.Properties.create()
                .density(1070)
                .viscosity(470)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val VINYL_CHLORIDE = basicForgeFluid("vinyl_chloride") {
        tintColor = MyColor(100, 208, 236, 196)
        properties {
            FluidType.Properties.create()
                .density(-120)
                .viscosity(110)
        }

        withTranslucentLayer()
    }

    val PROPYLENE = basicForgeFluid("propylene") {
        tintColor = MyColor(100, 236, 214, 190)
        properties {
            FluidType.Properties.create()
                .density(-120)
                .viscosity(110)
        }

        withTranslucentLayer()
    }

    val CHLOROMETHANE = basicForgeFluid("chloromethane") {
        tintColor = MyColor(100, 204, 230, 232)
        properties {
            FluidType.Properties.create()
                .density(-120)
                .viscosity(110)
        }

        withTranslucentLayer()
    }

    val NICKEL_CARBONYL = basicForgeFluid("nickel_carbonyl") {
        tintColor = MyColor(110, 206, 214, 172)
        properties {
            FluidType.Properties.create()
                .density(-100)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val COBALT_SULFATE_SOLUTION = basicForgeFluid("cobalt_sulfate_solution") {
        tintColor = MyColor(190, 220, 70, 110)
        properties {
            FluidType.Properties.create()
                .density(1200)
                .viscosity(1000)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val LITHIUM_SULFATE_SOLUTION = basicForgeFluid("lithium_sulfate_solution") {
        tintColor = MyColor(150, 214, 206, 232)
        properties {
            FluidType.Properties.create()
                .density(1200)
                .viscosity(1000)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val LITHIUM_ELECTROLYTE = basicForgeFluid("lithium_electrolyte") {
        tintColor = MyColor(150, 236, 240, 196)
        properties {
            FluidType.Properties.create()
                .density(1200)
                .viscosity(1200)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val AQUA_REGIA = basicForgeFluid("aqua_regia") {
        tintColor = MyColor(190, 236, 132, 36)
        properties {
            FluidType.Properties.create()
                .density(1210)
                .viscosity(1000)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val CHLOROPLATINIC_ACID = basicForgeFluid("chloroplatinic_acid") {
        tintColor = MyColor(200, 196, 70, 22)
        properties {
            FluidType.Properties.create()
                .density(1250)
                .viscosity(1000)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val TITANIUM_TETRACHLORIDE = basicForgeFluid("titanium_tetrachloride") {
        tintColor = MyColor(160, 240, 232, 170)
        properties {
            FluidType.Properties.create()
                .density(1730)
                .viscosity(830)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val ARGON = basicForgeFluid("argon") {
        tintColor = MyColor(100, 206, 178, 250)
        properties {
            FluidType.Properties.create()
                .density(-300)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val LIQUID_OXYGEN = basicForgeFluid("liquid_oxygen") {
        tintColor = MyColor(180, 100, 200, 255)
        properties {
            FluidType.Properties.create()
                .density(1140)
                .viscosity(300)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val OXYGEN = basicForgeFluid("oxygen") {
        tintColor = MyColor(100, 200, 200, 255)
        properties {
            FluidType.Properties.create()
                .density(-1000)
                .viscosity(50)
        }

        withTranslucentLayer()
    }

    val SODIUM_TUNGSTATE_SOLUTION = basicForgeFluid("sodium_tungstate_solution") {
        tintColor = MyColor(200, 255, 255, 100)
        properties {
            FluidType.Properties.create()
                .density(1500)
                .viscosity(1200)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val SODIUM_HYDROXIDE_SOLUTION = basicForgeFluid("sodium_hydroxide_solution") {
        tintColor = MyColor(200, 255, 200, 200)
        properties {
            FluidType.Properties.create()
                .density(1200)
                .viscosity(800)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val WOOD_GAS = basicForgeFluid("wood_gas") {
        tintColor = MyColor(140, 196, 178, 150)
        properties {
            FluidType.Properties.create()
                .density(-500)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val METHANOL = basicForgeFluid("methanol") {
        tintColor = MyColor(150, 206, 226, 240)
        properties {
            FluidType.Properties.create()
                .density(790)
                .viscosity(600)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val FORMALDEHYDE = basicForgeFluid("formaldehyde") {
        tintColor = MyColor(170, 226, 236, 196)
        properties {
            FluidType.Properties.create()
                .density(1090)
                .viscosity(900)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val PHENOL = basicForgeFluid("phenol") {
        tintColor = MyColor(205, 226, 150, 128)
        properties {
            FluidType.Properties.create()
                .density(1070)
                .viscosity(1500)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val BRINE = basicForgeFluid("brine") {
        tintColor = MyColor(190, 206, 222, 226)
        properties {
            FluidType.Properties.create()
                .density(1200)
                .viscosity(1100)
        }

        withTranslucentLayer()
    }

    val CHLORINE = basicForgeFluid("chlorine") {
        tintColor = MyColor(140, 198, 220, 84)
        properties {
            FluidType.Properties.create()
                .density(-300)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val PETROLEUM_GAS = basicForgeFluid("petroleum_gas") {
        tintColor = MyColor(120, 206, 214, 236)
        properties {
            FluidType.Properties.create()
                .density(-450)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val STABILIZED_CRUDE = basicForgeFluid("stabilized_crude") {
        tintColor = MyColor(255, 26, 20, 14)
        properties {
            FluidType.Properties.create()
                .density(860)
                .viscosity(3600)
        }
    }

    val TOPPED_CRUDE = basicForgeFluid("topped_crude") {
        tintColor = MyColor(255, 22, 17, 13)
        properties {
            FluidType.Properties.create()
                .density(920)
                .viscosity(4600)
        }
    }

    val KEROSENE_GAS = basicForgeFluid("kerosene_gas") {
        tintColor = MyColor(110, 214, 220, 200)
        properties {
            FluidType.Properties.create()
                .density(-250)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val KEROSENE = basicForgeFluid("kerosene") {
        tintColor = MyColor(170, 214, 226, 190)
        properties {
            FluidType.Properties.create()
                .density(800)
                .viscosity(900)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val ATMOSPHERIC_RESIDUE = basicForgeFluid("atmospheric_residue") {
        tintColor = MyColor(255, 14, 12, 10)
        properties {
            FluidType.Properties.create()
                .density(1040)
                .viscosity(6000)
        }
    }

    val LUBRICATING_OIL_GAS = basicForgeFluid("lubricating_oil_gas") {
        tintColor = MyColor(120, 214, 176, 92)
        properties {
            FluidType.Properties.create()
                .density(-150)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val LUBRICATING_OIL = basicForgeFluid("lubricating_oil") {
        tintColor = MyColor(215, 206, 146, 38)
        properties {
            FluidType.Properties.create()
                .density(890)
                .viscosity(2600)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val ETHYLENE = basicForgeFluid("ethylene") {
        tintColor = MyColor(110, 196, 236, 214)
        properties {
            FluidType.Properties.create()
                .density(-300)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val BUTADIENE = basicForgeFluid("butadiene") {
        tintColor = MyColor(120, 236, 214, 176)
        properties {
            FluidType.Properties.create()
                .density(-200)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val CARBON_MONOXIDE = basicForgeFluid("carbon_monoxide") {
        tintColor = MyColor(100, 206, 206, 226)
        properties {
            FluidType.Properties.create()
                .density(-290)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val HYDROGEN_CHLORIDE = basicForgeFluid("hydrogen_chloride") {
        tintColor = MyColor(110, 214, 232, 206)
        properties {
            FluidType.Properties.create()
                .density(-290)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val CRUDE_TRICHLOROSILANE = basicForgeFluid("crude_trichlorosilane") {
        tintColor = MyColor(200, 214, 206, 170)
        properties {
            FluidType.Properties.create()
                .density(1350)
                .viscosity(700)
        }

        withTranslucentLayer()
    }

    val TRICHLOROSILANE_GAS = basicForgeFluid("trichlorosilane_gas") {
        tintColor = MyColor(120, 226, 224, 236)
        properties {
            FluidType.Properties.create()
                .density(-250)
                .viscosity(100)
        }

        withTranslucentLayer()
    }

    val SILICON_TETRACHLORIDE = basicForgeFluid("silicon_tetrachloride") {
        tintColor = MyColor(200, 222, 226, 214)
        properties {
            FluidType.Properties.create()
                .density(1480)
                .viscosity(700)
        }

        withTranslucentLayer()
    }

    val HHO_GAS = basicForgeFluid("hho_gas") {
        tintColor = MyColor(100, 220, 220, 255)
        properties {
            FluidType.Properties.create()
                .density(-500)
                .viscosity(80)
        }

        withTranslucentLayer()
    }

    val PLANT_OIL = basicForgeFluid("plant_oil") {
        tintColor = MyColor(210, 214, 174, 42)
        properties {
            FluidType.Properties.create()
                .density(920)
                .viscosity(2200)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val BIODIESEL = basicForgeFluid("biodiesel") {
        tintColor = MyColor(200, 232, 198, 56)
        properties {
            FluidType.Properties.create()
                .density(880)
                .viscosity(1600)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val GLYCERINE = basicForgeFluid("glycerine") {
        tintColor = MyColor(165, 224, 232, 228)
        properties {
            FluidType.Properties.create()
                .density(1260)
                .viscosity(4500)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val FATTY_ACIDS = basicForgeFluid("fatty_acids") {
        tintColor = MyColor(215, 218, 194, 118)
        properties {
            FluidType.Properties.create()
                .density(895)
                .viscosity(2600)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val NITRATING_ACID = basicForgeFluid("nitrating_acid") {
        tintColor = MyColor(195, 226, 214, 104)
        properties {
            FluidType.Properties.create()
                .density(1680)
                .viscosity(1800)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    val NITROGLYCERINE = basicForgeFluid("nitroglycerine") {
        tintColor = MyColor(200, 234, 222, 152)
        properties {
            FluidType.Properties.create()
                .density(1600)
                .viscosity(2500)
        }

        withTranslucentLayer()
        withChemicalBottle()
    }

    //#region Gas Release Vent

    val GAS_RELEASE_BLOCK = blockAndItem("gas_release", ::GasReleaseBlock)
        .withSelfDrop()

    val GAS_RELEASE_BLOCK_ENTITY = blockEntityOnly(
        "gas_release",
        GAS_RELEASE_BLOCK.block,
        ::GasReleaseBlockEntity
    )

    val GAS_RELEASE_SOUND = soundEventVariableRange("gas_release")

    //#endregion

    //#region Drain

    val DRAIN_OPTIONS = DrainOptions(maxFlow = 2000.0)

    val DRAIN_BLOCK = blockAndItem("drain") { DrainBlock(DRAIN_OPTIONS) }
        .withSelfDrop()

    val DRAIN_BLOCK_ENTITY = blockEntityOnly(
        "drain",
        DRAIN_BLOCK.block,
        ::DrainBlockEntity
    )

    //#endregion
}
