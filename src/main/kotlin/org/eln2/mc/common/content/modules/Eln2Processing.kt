@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraft.client.gui.screens.MenuScreens
import net.minecraft.core.BlockPos
import net.minecraft.world.item.Item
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
import org.ageseries.libage.utils.addUnique
import org.eln2.mc.FrictionNodeDescription
import org.eln2.mc.NodeFrictionDescription
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import org.eln2.mc.client.render.foundation.SimpleBigBlockEntityVisual
import org.eln2.mc.client.screens.BasicProgressScreen
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockItemOnly
import org.eln2.mc.common.blocks.BlockRegistry.blockOnly
import org.eln2.mc.common.blocks.BlockRegistry.defineDelegateMap
import org.eln2.mc.common.blocks.foundation.BigBlockItem
import org.eln2.mc.common.blocks.foundation.Eln2BlockItemWithCraftingRemainder
import org.eln2.mc.common.cells.CellRegistry.cellImmediate
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.cells.foundation.ElectricalSize
import org.eln2.mc.common.cells.foundation.ThermalSize
import org.eln2.mc.common.containers.ContainerRegistry.menu
import org.eln2.mc.common.content.*
import org.eln2.mc.common.content.modules.ContentManager.withItemTagDatagen
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.common.content.modules.Eln2Processing.PROCESSING_MACHINES_FOR_VISUAL_REGISTRATION_AND_DATAGEN
import org.eln2.mc.common.content.modules.Eln2Processing.registerBlockEntityRenderers
import org.eln2.mc.common.content.modules.Eln2Processing.registerBlockEntityVisualizers
import org.eln2.mc.common.content.modules.Eln2Processing.registerMachine
import org.eln2.mc.common.content.modules.Eln2Processing.registerMachineHull
import org.eln2.mc.common.content.processing.*
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.common.items.ItemRegistry.item
import org.eln2.mc.common.items.ItemRegistry.itemDefault
import org.eln2.mc.common.items.ItemRegistry.itemNoStack
import org.eln2.mc.common.parts.PartRegistry.partAndItemWithProvider
import org.eln2.mc.common.recipes.RecipeRegistry
import org.eln2.mc.common.recipes.RecipeRegistry.registerCatalyzedRecipe
import org.eln2.mc.common.recipes.RecipeRegistry.registerDirectRecipe
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Axis3d
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.Base6Direction3dMask
import org.eln2.mc.monopolarMapPlanar
import org.eln2.mc.resource
import java.util.function.Supplier

object Eln2Processing : ContentModule() {
    //#region Registration Helpers

    val PROCESSING_MACHINES_FOR_VISUAL_REGISTRATION_AND_DATAGEN = LinkedHashSet<ProcessingMachineRegistryItem>()

    /**
     * @param box The box installed in the final usable machine.
     * @param blockAndItem The final, usable machine.
     * @param hullItem The craftable item that represents the machine.
     * */
    data class ProcessingMachineRegistryItem(
        val box: ProcessingCellRegistryItem<*>,
        val blockAndItem: BlockRegistry.BlockRegistryItem<*>,
        val blockEntity: RegistryObject<BlockEntityType<ProcessingMachineBlockEntity<*>>>,
        val modelSupplier: Supplier<ProcessingMachineCompositeModel>,
        val visualConstructor: ProcessingMachineVisualConstructor<*, ProcessingMachineBlockEntity<*>>,
        val hullItem: RegistryObject<Item>
    )

    /**
     * The constructor of the [ProcessingMachineBlock].
     * */
    fun interface ProcessingMachineBlockConstructor<C : ProcessingCell, BE : ProcessingMachineBlockEntity<C>> {
        fun create(workBox: ProcessingCellRegistryItem<C>) : ProcessingMachineBlock<C, BE>
    }

    /**
     * The constructor of the [ProcessingMachineBlockEntity].
     * */
    fun interface ProcessingMachineBlockEntityConstructor<C : ProcessingCell> {
        fun create(pos: BlockPos, state: BlockState) : ProcessingMachineBlockEntity<C>
    }

    /**
     * The constructor of the base or derived [ProcessingMachineBlockEntityVisual].
     * */
    fun interface ProcessingMachineVisualConstructor<C : ProcessingCell, BE : ProcessingMachineBlockEntity<C>> {
        fun create(
            ctx: VisualizationContext,
            blockEntity: BE,
            partialTick: Float,
            workBox: ProcessingCellType,
            composite: ProcessingMachineCompositeModel
        ) : ProcessingMachineBlockEntityVisual<C, BE>
    }

    /**
     * @param hullName The path of the ID.
     * @param hullItem The registered hull item.
     * */
    data class MachineHullRegistryItem(val hullName: String, val hullItem: RegistryObject<Item>)

    /**
     * Registers the machine hull item, which is then used in the [registerMachine] API.
     * */
    private fun registerMachineHull(hullName: String) : MachineHullRegistryItem {
        val hullItem = item(hullName) {
            Item(Item.Properties())
        }

        return MachineHullRegistryItem(hullName, hullItem)
    }

    /**
     * Registers a machine powered by a work box ([ProcessingCell]):
     * - the [blockConstructor] and [blockEntityConstructor] create the functional machine, that can be obtained as described next
     * - a [hull] was previously registered with [registerMachineHull], which is the item that will actually be crafted using the specific components needed for the machine
     * - to obtain the functional machine, the [box]'s [ProcessingCellRegistryItem.item] and the [ProcessingMachineRegistryItem.hullItem] are combined in the crafting table. This will give the item from [ProcessingMachineRegistryItem.blockAndItem] which places the final machine. This recipe is handled by datagen.
     * @param hull The hull item. The machine's ID will be [ProcessingCellRegistryItem.prefixToApply] + [MachineHullRegistryItem.hullName].
     * @param box The registered work box cell.
     * @param blockConstructor The constructor of the machine block.
     * @param blockEntityConstructor The constructor of the block entity.
     * @param modelLazy Supplier for the composite model. See its definition for more information.
     * @param visualConstructor The constructor for the composite visual. Usually you'd pass the constructor of [ProcessingMachineBlockEntityVisual], but you might need to extend it in order to add additional dynamic elements that don't fit the rotating elements from the composite model (e.g. [ExtruderBlockEntityVisual]).
     * @return All the relevant registered information. This will be added to [PROCESSING_MACHINES_FOR_VISUAL_REGISTRATION_AND_DATAGEN], which registers the visual and dummy renderer in [registerBlockEntityVisualizers] and [registerBlockEntityRenderers], and is also accessed by datagen to create the recipes (and models) linking the hull item and the final machine.
     * */
    @Suppress("RemoveRedundantQualifierName")
    private inline fun<reified C : ProcessingCell, reified BE : ProcessingMachineBlockEntity<C>> registerMachine(
        hull: MachineHullRegistryItem,
        box: ProcessingCellRegistryItem<C>,
        blockConstructor: ProcessingMachineBlockConstructor<C, BE>,
        blockEntityConstructor: ProcessingMachineBlockEntityConstructor<C>,
        modelLazy: Lazy<ProcessingMachineCompositeModel>,
        visualConstructor: ProcessingMachineVisualConstructor<C, BE>
    ) : ProcessingMachineRegistryItem {
        ContentManager.requireInit()

        val hullName = hull.hullName
        val machineName = "${box.prefixToApply}_$hullName"

        val blockAndItem: BlockRegistry.BlockRegistryItem<ProcessingMachineBlock<C, BE>> = BlockRegistry
            .blockAndItem(
                machineName,
                /**
                 * Needed to get the box out of the machine (disassembly):
                 * */
                { block: Block ->
                    /**
                     * See the documentation of this wrapper to see why we need it:
                     * */
                    Eln2BlockItemWithCraftingRemainder(box.item, block, Item.Properties())
                },
                { blockConstructor.create(box) }
            ).withSelfDrop()

        val blockEntity = BlockRegistry.blockEntityOnly(machineName, blockAndItem) { pPos, pState ->
            blockEntityConstructor.create(pPos, pState)
        }

        @Suppress("UNCHECKED_CAST") val obj = ProcessingMachineRegistryItem(
            box,
            blockAndItem,
            blockEntity as RegistryObject<BlockEntityType<ProcessingMachineBlockEntity<*>>>,
            modelLazy::value,
            visualConstructor as ProcessingMachineVisualConstructor<*, ProcessingMachineBlockEntity<*>>,
            hull.hullItem
        )

        PROCESSING_MACHINES_FOR_VISUAL_REGISTRATION_AND_DATAGEN.addUnique(obj)

        return obj
    }

    private fun registerWorkBoxMachineVisualizers() {
        PROCESSING_MACHINES_FOR_VISUAL_REGISTRATION_AND_DATAGEN.forEach { obj ->
            val model = obj.modelSupplier.get()

            VisualizerRegistry.setVisualizer(
                obj.blockEntity.get(),
                SimpleBlockEntityVisualizer({ ctx, blockEntity, partialTick ->
                    obj.visualConstructor.create(
                        ctx, blockEntity, partialTick,
                        obj.box.boxType,
                        model
                    )
                }) { true }
            )
        }
    }

    private fun registerWorkBoxMachineBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        PROCESSING_MACHINES_FOR_VISUAL_REGISTRATION_AND_DATAGEN.forEach { obj ->
            event.registerBlockEntityRenderer(
                obj.blockEntity.get(),
                DummyBlockEntityRendererProvider()
            )
        }
    }

    //#endregion

    override fun registerBlockEntityVisualizers() {
        /**
         * Registers processing machine visualizers:
         * */
        registerWorkBoxMachineVisualizers()

        VisualizerRegistry.setVisualizer(
            VULCANIZING_AUTOCLAVE_MAIN_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::VulcanizingAutoclaveMainBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            COKE_OVEN_MAIN_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::CokeOvenMainBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            INSULATED_DISTILLATION_MODULE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::PhaseChangeModuleBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            CONDENSER_DISTILLATION_MODULE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::PhaseChangeModuleBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            ELECTROLYSIS_MAIN_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer({ ctx, be, pt ->
                SimpleBigBlockEntityVisual(ctx, be, pt, FlwModels.ELECTROLYSIS)}
            ) { true }
        )

        VisualizerRegistry.setVisualizer(
            MINING_RIG_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::MiningRigBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            CRUCIBLE_FURNACE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::CrucibleFurnaceBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            ARC_FURNACE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::ArcFurnaceBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            CONTROLLED_ATMOSPHERE_FURNACE_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::ControlledAtmosphereFurnaceBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            CRYSTAL_PULLER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::CrystalPullerBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            STEAM_CRACKER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::SteamCrackerBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            STIRRED_REACTOR_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::StirredReactorBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            HEAVY_ASSEMBLY_STATION_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::HeavyAssemblyStationBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            ASSEMBLER_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::AssemblerBlockEntityVisual) { false }
        )

        VisualizerRegistry.setVisualizer(
            DIAMOND_PRESS_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::DiamondPressBlockEntityVisual) { true }
        )

        VisualizerRegistry.setVisualizer(
            FERTILIZER_PLANT_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::FertilizerPlantBlockEntityVisual) { true }
        )
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        /**
         * Registers processing machine dummy renderers:
         * */
        registerWorkBoxMachineBlockEntityRenderers(event)

        event.registerBlockEntityRenderer(
            COKE_OVEN_MAIN_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            VULCANIZING_AUTOCLAVE_MAIN_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            INSULATED_DISTILLATION_MODULE_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            CONDENSER_DISTILLATION_MODULE_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            ELECTROLYSIS_MAIN_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            MINING_RIG_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            CRUCIBLE_FURNACE_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            CONTROLLED_ATMOSPHERE_FURNACE_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            CRYSTAL_PULLER_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            STEAM_CRACKER_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            STIRRED_REACTOR_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            HEAVY_ASSEMBLY_STATION_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            ARC_FURNACE_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            DIAMOND_PRESS_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(
            FERTILIZER_PLANT_BLOCK_ENTITY.get(),
            DummyBlockEntityRendererProvider()
        )

        event.registerBlockEntityRenderer(ASSEMBLER_BLOCK_ENTITY.get(), ::AssemblerRenderer)
    }

    override fun setupScreens() {
        MenuScreens.register(COKE_OVEN_MENU.get()) { menu, pInventory, title ->
            BasicProgressScreen(
                menu, pInventory, title,
                resource("textures/gui/container/coking_furnace_base.png"),
                resource("textures/gui/container/coking_furnace_progress.png"),
                134.0f,
                155.0f
            )
        }

        MenuScreens.register(FURNACE_MENU.get(), ::FurnaceScreen)

        MenuScreens.register(CRUSHER_MENU.get()) { menu, inventory, title ->
            BasicProgressScreen(
                menu, inventory, title,
                resource("textures/gui/container/crusher_base.png"),
                resource("textures/gui/container/crusher_progress.png"),
                53.0f,
                121.0f
            )
        }

        MenuScreens.register(FILLING_STATION_MENU.get(), ::FillingStationScreen)

        MenuScreens.register(OIL_PRESS_MENU.get(), ::OilPressScreen)

        MenuScreens.register(COBBLESTONE_GENERATOR_MENU.get()) { menu, inventory, title ->
            BasicProgressScreen(
                menu, inventory, title,
                resource("textures/gui/container/cobblestone_generator_base.png"),
                resource("textures/gui/container/cobblestone_generator_progress.png"),
                86.0f,
                122.0f
            )
        }

        MenuScreens.register(EXTRUDER_MENU.get()) { menu, inventory, title ->
            BasicProgressScreen(
                menu, inventory, title,
                resource("textures/gui/container/extruder_base.png"),
                resource("textures/gui/container/extruder_progress.png"),
                54.0f,
                129.0f
            )
        }

        MenuScreens.register(LATHE_MENU.get()) { menu, inventory, title ->
            BasicProgressScreen(
                menu, inventory, title,
                resource("textures/gui/container/lathe_base.png"),
                resource("textures/gui/container/lathe_progress.png"),
                54.0f,
                128.0f
            )
        }

        MenuScreens.register(ROLLING_MACHINE_MENU.get()) { menu, inventory, title ->
            BasicProgressScreen(
                menu, inventory, title,
                resource("textures/gui/container/rolling_machine_base.png"),
                resource("textures/gui/container/rolling_machine_progress.png"),
                54.0f,
                129.0f
            )
        }

        MenuScreens.register(ALLOYING_SMELTER_MENU.get()) { menu, inventory, title ->
            BasicProgressScreen(
                menu, inventory, title,
                resource("textures/gui/container/alloying_smelter/base.png"),
                resource("textures/gui/container/alloying_smelter/progress.png"),
                71.0f,
                114.0f
            )
        }

        MenuScreens.register(BURNER_MENU.get()) { menu, inventory, title ->
            BasicProgressScreen(
                menu, inventory, title,
                resource("textures/gui/container/burner_reactor/base.png"),
                resource("textures/gui/container/burner_reactor/progress.png"),
                72.0f,
                110.0f
            )
        }

        MenuScreens.register(HYDROGEN_REDUCTION_FURNACE_MENU.get(), ::HydrogenReductionFurnaceScreen)

        MenuScreens.register(ELECTROLYSIS_MENU.get()) { menu, inventory, title ->
            BasicProgressScreen(
                menu, inventory, title,
                resource("textures/gui/container/electrolysis/base.png"),
                resource("textures/gui/container/electrolysis/progress.png"),
                39.0f,
                117.0f
            )
        }

        MenuScreens.register(VACUUM_SEALING_MENU.get()) { menu, inventory, title ->
            BasicProgressScreen(
                menu, inventory, title,
                resource("textures/gui/container/vacuum_sealing/base.png"),
                resource("textures/gui/container/vacuum_sealing/progress.png"),
                55.0f,
                125.0f
            )
        }

        MenuScreens.register(CRUCIBLE_FURNACE_MENU.get(), ::CrucibleFurnaceScreen)
        MenuScreens.register(ARC_FURNACE_MENU.get(), ::ArcFurnaceScreen)
        MenuScreens.register(ASSEMBLER_MENU.get(), ::AssemblerScreen)
        MenuScreens.register(HEAVY_ASSEMBLY_STATION_MENU.get(), ::HeavyAssemblyStationScreen)
        MenuScreens.register(STIRRED_REACTOR_MENU.get(), ::stirredReactorScreen)
        MenuScreens.register(CONTROLLED_ATMOSPHERE_FURNACE_MENU.get(), ::controlledAtmosphereFurnaceScreen)
        MenuScreens.register(CRYSTAL_PULLER_MENU.get(), ::crystalPullerScreen)
    }

    //#region Coking

    val COKING_RECIPE = RecipeRegistry.register("coking") {
        CokingRecipe.Serializer(it)
    }

    val COKE_OVEN_DELEGATE_MAP = defineDelegateMap("coke_oven") {
        fun specialDelegate(
            minX: Double, minY: Double, minZ: Double,
            maxX: Double, maxY: Double, maxZ: Double,
            mask: Base6Direction3dMask,
            fluidMask: Base6Direction3dMask = Base6Direction3dMask.EMPTY
        ) =
            blockOnly("${getDelegateId()}_io") {
                CokeOvenDelegateBlock(
                    listOf(AABB(minX, minY, minZ, maxX, maxY, maxZ)),
                    mask,
                    fluidMask
                )
            }

        val leftBottom = specialDelegate(
            0.0, 0.0, 0.0,
            0.5, 1.0, 1.0,
            Base6Direction3dMask.DOWN
        )

        val rightBottom = specialDelegate(
            0.5, 0.0, 0.0,
            1.0, 1.0, 1.0,
            Base6Direction3dMask.DOWN
        )

        val bottomCenter = specialDelegate(
            0.0, 0.0, 0.0,
            1.0, 1.0, 1.0,
            Base6Direction3d.Down + Base6Direction3d.Back + Base6Direction3d.Front,
            Base6Direction3dMask.FRONT
        )

        val top = specialDelegate(
            0.0, 0.0, 0.0,
            1.0, 1.0 - 4.0 / 16.0, 1.0,
            Base6Direction3dMask.EMPTY
        )

        val topBack = specialDelegate(
            0.0, 0.0, 0.0,
            1.0, 1.0 - 4.0 / 16.0, 1.0,
            Base6Direction3d.Back + Base6Direction3d.Front,
            Base6Direction3dMask.FRONT
        )

        val leftTop = specialDelegate(
            0.0, 0.0, 0.0,
            0.5, 1.0 - 4.0 / 16.0, 1.0,
            Base6Direction3d.Back + Base6Direction3d.Front
        )

        val rightTop = specialDelegate(
            0.5, 0.0, 0.0,
            1.0, 1.0 - 4.0 / 16.0, 1.0,
             Base6Direction3d.Back + Base6Direction3d.Front
        )

        principal(-1, 0, 0, rightBottom)
        principal(-1, 0, -1, rightBottom)

        principal(1, 0, 0, leftBottom)
        principal(1, 0, -1, leftBottom)

        principal(0, 0, -1, bottomCenter)

        principal(0, 1, 0, top)
        principal(0, 1, -1, topBack)

        principal(-1, 1, 0, rightTop)
        principal(-1, 1, -1, rightTop)

        principal(1, 1, 0, leftTop)
        principal(1, 1, -1, leftTop)
    }

    val COKE_OVEN_DELEGATE_BLOCK_ENTITY = blockEntityOnly("coke_oven_delegate_io", ::CokeOvenDelegateBlockEntity) {
        COKE_OVEN_DELEGATE_MAP.value.getBlocksOfType<CokeOvenDelegateBlock>()
    }

    val COKE_OVEN_MAIN_BLOCK = blockOnly("coke_oven", ::CokeOvenMainBlock)
        .withSelfDrop()

    val COKE_OVEN_MAIN_BLOCK_ENTITY = blockEntityOnly(
        "coke_oven",
        COKE_OVEN_MAIN_BLOCK,
        ::CokeOvenMainBlockEntity
    )

    val COKE_OVEN_BLOCK_ITEM = blockItemOnly("coke_oven") {
        BigBlockItem(
            COKE_OVEN_DELEGATE_MAP.value,
            COKE_OVEN_MAIN_BLOCK.get()
        )
    }

    val COKE_OVEN_MENU = menu("coke_oven", ::CokeOvenMenu)

    //#endregion

    //#region Distillation

    val DISTILLATION_SOUND = soundEventVariableRange("distillation")

    val DISTILLATION_COLUMN_CELL = cellImmediate("distillation_column", ::DistillationColumnCell)

    val DISTILLATION_COLUMN_BLOCK = blockAndItem("distillation_column", ::DistillationColumnBlock)
        .withSelfDrop()

    val DISTILLATION_COLUMN_BLOCK_ENTITY = blockEntityOnly(
        "distillation_column",
        DISTILLATION_COLUMN_BLOCK,
        ::DistillationColumnBlockEntity
    )

    val INSULATED_DISTILLATION_MODULE_CELL = cellMemoize("insulated_distillation_module") {
        val leakage = ConnectionParameters(conductance = Quantity(0.015, WATT_PER_KELVIN))
        val maxTemperature = Quantity(600.0, CELSIUS)

        CellFactory {
            PhaseChangeModuleCell(it, leakage, maxTemperature, allowExternalConnections = true)
        }
    }

    val INSULATED_DISTILLATION_MODULE_BLOCK = blockAndItem("insulated_distillation_module") {
        PhaseChangeModuleBlock(
            INSULATED_DISTILLATION_MODULE_CELL,
            5000,
            INSULATED_DISTILLATION_MODULE_BLOCK_ENTITY,
            PhaseChangeModuleModel(false) {
                FlwModels.INSULATED_DISTILLATION_MODULE
            },
            Base6Direction3dMask.HORIZONTALS
        )
    }.withSelfDrop()

    val INSULATED_DISTILLATION_MODULE_BLOCK_ENTITY: RegistryObject<BlockEntityType<PhaseChangeModuleBlockEntity>> = blockEntityOnly(
        "insulated_distillation_module",
        INSULATED_DISTILLATION_MODULE_BLOCK,
        ::PhaseChangeModuleBlockEntity
    )

    val CONDENSER_DISTILLATION_MODULE_CELL = cellMemoize("condenser_distillation_module") {
        val leakage = ConnectionParameters(conductance = Quantity(200.0, WATT_PER_KELVIN))
        val maxTemperature = Quantity(700.0, CELSIUS)

        CellFactory {
            PhaseChangeModuleCell(it, leakage, maxTemperature, allowExternalConnections = true)
        }
    }

    val CONDENSER_DISTILLATION_MODULE_BLOCK = blockAndItem("condenser_distillation_module") {
        PhaseChangeModuleBlock(
            CONDENSER_DISTILLATION_MODULE_CELL,
            5000,
            CONDENSER_DISTILLATION_MODULE_BLOCK_ENTITY,
            PhaseChangeModuleModel(true) {
                FlwModels.CONDENSER_DISTILLATION_MODULE
            },
            Base6Direction3dMask.HORIZONTALS
        )
    }.withSelfDrop()

    val CONDENSER_DISTILLATION_MODULE_BLOCK_ENTITY: RegistryObject<BlockEntityType<PhaseChangeModuleBlockEntity>> = blockEntityOnly(
        "condenser_distillation_module",
        CONDENSER_DISTILLATION_MODULE_BLOCK,
        ::PhaseChangeModuleBlockEntity
    )

    //#endregion

    //#region Fractionating Column

    val FRACTIONATION_OPTIONS = FractionationOptions(
        baseDefinition = ThermalMassDefinition(
            PhaseChangeModuleCell.HULL_MATERIAL,
            mass = Quantity(100.0, KILOGRAM)
        ),
        baseLeakage = ConnectionParameters(conductance = Quantity(5.0, WATT_PER_KELVIN)),
        condenserDefinition = ThermalMassDefinition(
            PhaseChangeModuleCell.HULL_MATERIAL,
            mass = Quantity(80.0, KILOGRAM)
        ),
        condenserLeakage = ConnectionParameters(conductance = Quantity(200.0, WATT_PER_KELVIN)),
        bypassTemperature = Quantity(800.0, KELVIN),
        bypassConductance = Quantity(500.0, WATT_PER_KELVIN),
        breakdownTemperature = Quantity(1200.0, KELVIN),
        maxTrays = 8,
        sectionRate = 1.5,
        baseTankCapacity = 4000.0,
        productTankCapacity = 2000.0,
        gasTankCapacity = 8000.0
    )

    val FRACTIONATING_BASE_CELL = cellImmediate("fractionating_base") {
        FractionatorBaseCell(it, FRACTIONATION_OPTIONS)
    }

    val FRACTIONATING_BASE_BLOCK = blockAndItem("fractionating_base", ::FractionatorBaseBlock)
        .withSelfDrop()

    val FRACTIONATING_BASE_BLOCK_ENTITY = blockEntityOnly(
        "fractionating_base",
        FRACTIONATING_BASE_BLOCK,
        ::FractionatorBaseBlockEntity
    )

    val FRACTIONATING_TRAY_BLOCK = blockAndItem("fractionating_tray", ::FractionatorTrayBlock)
        .withSelfDrop()

    val FRACTIONATING_TRAY_BLOCK_ENTITY = blockEntityOnly(
        "fractionating_tray",
        FRACTIONATING_TRAY_BLOCK,
        ::FractionatorTrayBlockEntity
    )

    val FRACTIONATING_CONDENSER_CELL = cellImmediate("fractionating_condenser") {
        FractionatorCondenserCell(it, FRACTIONATION_OPTIONS)
    }

    val FRACTIONATING_CONDENSER_BLOCK = blockAndItem("fractionating_condenser", ::FractionatorCondenserBlock)
        .withSelfDrop()

    val FRACTIONATING_CONDENSER_BLOCK_ENTITY = blockEntityOnly(
        "fractionating_condenser",
        FRACTIONATING_CONDENSER_BLOCK,
        ::FractionatorCondenserBlockEntity
    )

    //#endregion

    //#region Tree Tap

    val TREE_TAP_PART = partAndItemWithProvider("tree_tap", TreeTapPartProvider())

    //#endregion

    //#region Furnace

    val FURNACE_CELL = cellMemoize("furnace_cell") {
        val map = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)

        CellFactory {
            FurnaceCell(it, map)
        }
    }

    val FURNACE_BLOCK = blockAndItem("furnace") { FurnaceBlock() }
        .withSelfDrop()

    val FURNACE_BLOCK_ENTITY = blockEntityOnly(
        "furnace",
        FURNACE_BLOCK.block,
        ::FurnaceBlockEntity
    )

    val FURNACE_MENU = menu("furnace_menu", ::FurnaceMenu)

    //#endregion

    //#region Work Boxes

    val BRUSHED_DC_MOTOR_WORK_BOX = MotorProcessingCell.register(
        "brushed_dc_motor_work_box", "brushed_dc_motor",
        MotorProcessingCellOptions.create(
            0.1,
            Quantity(50.0, VOLT),
            Quantity(750.0, WATT),
            Quantity(10.0, REVOLUTION_PER_SECOND),
            0.75,
            Quantity(2.5, SECOND),
            ThermalMassDefinition(
                ChemicalElement.Copper.asMaterial,
                mass = Quantity(10.0, KILOGRAM)
            ),
            ConnectionParameters.DEFAULT.copy(
                conductance = Quantity(5.0, WATT_PER_KELVIN)
            ),
        )
    )

    val PRIMITIVE_KINETIC_WORK_BOX_OPTIONS = KineticProcessingCellOptions(
        Quantity(0.1, KILOGRAM_METER2),
        NodeFrictionDescription(
            0.1,
            Quantity(0.01),
            Quantity(0.01)
        ),
        Quantity(5.0, REVOLUTION_PER_SECOND),
        Quantity(30.0, REVOLUTION_PER_SECOND),
        Quantity(500.0, NEWTON_METER),
        ProcessingCellThermalOptions(
            ThermalMassDefinition(
                ChemicalElement.Iron.asMaterial,
                mass = Quantity(30.0, KILOGRAM)
            ),
            ConnectionParameters(conductance = Quantity(5.0, WATT_PER_KELVIN)),
            Quantity(115.0, CELSIUS)
        )
    )

    val PRIMITIVE_KINETIC_WORK_BOX = KineticProcessingCell.register(
        "primitive_kinetic_work_box", "primitive_kinetic",
        PRIMITIVE_KINETIC_WORK_BOX_OPTIONS
    )

    val INDUSTRIAL_DC_MOTOR_OPTIONS = MotorProcessingCellOptions.create(
        0.1,
        Eln2Kinetic.INDUSTRIAL_DC_MOTOR_POTENTIAL,
        Eln2Kinetic.INDUSTRIAL_DC_MOTOR_POWER,
        Eln2Kinetic.INDUSTRIAL_DC_MOTOR_SPEED,
        0.92,
        Quantity(3.0, SECOND),
        ThermalMassDefinition(
            ChemicalElement.Copper.asMaterial,
            mass = Quantity(80.0, KILOGRAM)
        ),
        ConnectionParameters.DEFAULT.copy(
            conductance = Quantity(70.0, WATT_PER_KELVIN)
        ),
        starter = Eln2Kinetic.INDUSTRIAL_DC_MOTOR_STARTER
    )

    val INDUSTRIAL_DC_MOTOR_WORK_BOX = MotorProcessingCell.register(
        "industrial_dc_motor_work_box", "industrial_dc_motor",
        INDUSTRIAL_DC_MOTOR_OPTIONS
    )

    val STEEL_KINETIC_WORK_BOX_OPTIONS = KineticProcessingCellOptions(
        Quantity(0.5, KILOGRAM_METER2),
        NodeFrictionDescription(
            0.05,
            Quantity(0.05, NEWTON_METER),
            Quantity(0.1, NEWTON_METER)
        ),
        Quantity(15.0, REVOLUTION_PER_SECOND),
        Quantity(60.0, REVOLUTION_PER_SECOND),
        Quantity(3000.0, NEWTON_METER),
        ProcessingCellThermalOptions(
            ThermalMassDefinition(
                ChemicalElement.Iron.asMaterial,
                mass = Quantity(80.0, KILOGRAM)
            ),
            ConnectionParameters(conductance = Quantity(40.0, WATT_PER_KELVIN)),
            Quantity(200.0, CELSIUS)
        )
    )

    val STEEL_KINETIC_WORK_BOX = KineticProcessingCell.register(
        "steel_kinetic_work_box", "steel_kinetic",
        STEEL_KINETIC_WORK_BOX_OPTIONS
    )

    //#endregion

    //#region Crusher

    val CRUSHING_RECIPE = registerDirectRecipe("crushing")

    val CRUSHER_SOUND = soundEventVariableRange("crusher.rock")

    val CRUSHER_MODEL = lazy {
        ProcessingMachineCompositeModel(FlwModels.CRUSHER_BODY) {
            withElement(FlwModels.CRUSHER_GRINDER_0, -0.4, Axis3d.Z)
            withElement(FlwModels.CRUSHER_GRINDER_1, +0.4, Axis3d.Z)
        }
    }

    val CRUSHER_HULL = registerMachineHull("crusher")

    val CRUSHER_PRIMITIVE_KINETIC = registerMachine(
        CRUSHER_HULL, PRIMITIVE_KINETIC_WORK_BOX,
        {
            CrusherBlock(
                it,
                Quantity(600.0, WATT),
                1.0,
                0,
                0.225
            )
        },
        ::CrusherBlockEntity,
        CRUSHER_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val CRUSHER_BRUSHED_DC_MOTOR = registerMachine(
        CRUSHER_HULL, BRUSHED_DC_MOTOR_WORK_BOX,
        {
            CrusherBlock(
                it,
                Quantity(600.0, WATT),
                1.0,
                0,
                0.25
            )
        },
        ::CrusherBlockEntity,
        CRUSHER_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    private val STRONG_CRUSHER_POWER = Quantity(3.0, KILO * WATT)
    const val STRONG_CRUSHER_SPEED = 4.0

    val CRUSHER_STEEL_KINETIC = registerMachine(
        CRUSHER_HULL, STEEL_KINETIC_WORK_BOX,
        { CrusherBlock(it, STRONG_CRUSHER_POWER, STRONG_CRUSHER_SPEED, 0, 0.225) },
        ::CrusherBlockEntity,
        CRUSHER_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val CRUSHER_INDUSTRIAL_DC_MOTOR = registerMachine(
        CRUSHER_HULL, INDUSTRIAL_DC_MOTOR_WORK_BOX,
        { CrusherBlock(it, STRONG_CRUSHER_POWER, STRONG_CRUSHER_SPEED, 0, 0.25) },
        ::CrusherBlockEntity,
        CRUSHER_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val CRUSHER_MENU = menu("crusher", ::CrusherMenu)

    //#endregion

    //#region Gas Compressor

    val GAS_COMPRESSOR_SOUND = soundEventVariableRange("gas_compressor")

    val GAS_COMPRESSOR_MODEL = lazy {
        ProcessingMachineCompositeModel(FlwModels.GAS_COMPRESSOR_BODY) {
            withElement(FlwModels.GAS_COMPRESSOR_WHEEL, 1.0, Axis3d.X)
        }
    }

    val GAS_COMPRESSOR_HULL = registerMachineHull("gas_compressor")

    private const val GAS_COMPRESSOR_HEAT_SHARE = 0.1

    val GAS_COMPRESSOR_PRIMITIVE_KINETIC_OPTIONS = GasCompressorOptions(10.0, GAS_COMPRESSOR_HEAT_SHARE)

    val GAS_COMPRESSOR_PRIMITIVE_KINETIC = registerMachine(
        GAS_COMPRESSOR_HULL, PRIMITIVE_KINETIC_WORK_BOX,
        { GasCompressorBlock(it, GAS_COMPRESSOR_PRIMITIVE_KINETIC_OPTIONS) },
        ::GasCompressorBlockEntity,
        GAS_COMPRESSOR_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val GAS_COMPRESSOR_BRUSHED_DC_MOTOR_OPTIONS = GasCompressorOptions(2.0, GAS_COMPRESSOR_HEAT_SHARE)

    val GAS_COMPRESSOR_BRUSHED_DC_MOTOR = registerMachine(
        GAS_COMPRESSOR_HULL, BRUSHED_DC_MOTOR_WORK_BOX,
        { GasCompressorBlock(it, GAS_COMPRESSOR_BRUSHED_DC_MOTOR_OPTIONS) },
        ::GasCompressorBlockEntity,
        GAS_COMPRESSOR_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val GAS_COMPRESSOR_STEEL_KINETIC_OPTIONS = GasCompressorOptions(80.0, GAS_COMPRESSOR_HEAT_SHARE)

    val GAS_COMPRESSOR_STEEL_KINETIC = registerMachine(
        GAS_COMPRESSOR_HULL, STEEL_KINETIC_WORK_BOX,
        { GasCompressorBlock(it, GAS_COMPRESSOR_STEEL_KINETIC_OPTIONS) },
        ::GasCompressorBlockEntity,
        GAS_COMPRESSOR_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val GAS_COMPRESSOR_INDUSTRIAL_DC_MOTOR_OPTIONS = GasCompressorOptions(80.0, GAS_COMPRESSOR_HEAT_SHARE)

    val GAS_COMPRESSOR_INDUSTRIAL_DC_MOTOR = registerMachine(
        GAS_COMPRESSOR_HULL, INDUSTRIAL_DC_MOTOR_WORK_BOX,
        { GasCompressorBlock(it, GAS_COMPRESSOR_INDUSTRIAL_DC_MOTOR_OPTIONS) },
        ::GasCompressorBlockEntity,
        GAS_COMPRESSOR_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    //#endregion

    //#region Oil Press

    val OIL_PRESSING_RECIPE = RecipeRegistry.register<OilPressingRecipe>("oil_pressing") {
        OilPressingRecipe.Serializer(it)
    }

    val OIL_PRESS_MODEL = lazy {
        ProcessingMachineCompositeModel(FlwModels.OIL_PRESS_BODY) {
            withElement(FlwModels.OIL_PRESS_SCREW, 0.7, Axis3d.Z)
            withElement(FlwModels.OIL_PRESS_WHEEL, 1.0, Axis3d.X)
        }
    }

    val OIL_PRESS_HULL = registerMachineHull("oil_press")

    val OIL_PRESS_PRIMITIVE_KINETIC_OPTIONS = OilPressOptions(Quantity(500.0, WATT), 1.0, 0.15)

    val OIL_PRESS_PRIMITIVE_KINETIC = registerMachine(
        OIL_PRESS_HULL, PRIMITIVE_KINETIC_WORK_BOX,
        { OilPressBlock(it, OIL_PRESS_PRIMITIVE_KINETIC_OPTIONS) },
        ::OilPressBlockEntity,
        OIL_PRESS_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val OIL_PRESS_BRUSHED_DC_MOTOR_OPTIONS = OilPressOptions(Quantity(500.0, WATT), 1.0, 0.2)

    val OIL_PRESS_BRUSHED_DC_MOTOR = registerMachine(
        OIL_PRESS_HULL, BRUSHED_DC_MOTOR_WORK_BOX,
        { OilPressBlock(it, OIL_PRESS_BRUSHED_DC_MOTOR_OPTIONS) },
        ::OilPressBlockEntity,
        OIL_PRESS_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val OIL_PRESS_STEEL_KINETIC_OPTIONS = OilPressOptions(Quantity(2.5, KILO * WATT), 3.0, 0.15)

    val OIL_PRESS_STEEL_KINETIC = registerMachine(
        OIL_PRESS_HULL, STEEL_KINETIC_WORK_BOX,
        { OilPressBlock(it, OIL_PRESS_STEEL_KINETIC_OPTIONS) },
        ::OilPressBlockEntity,
        OIL_PRESS_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val OIL_PRESS_INDUSTRIAL_DC_MOTOR_OPTIONS = OilPressOptions(Quantity(2.5, KILO * WATT), 3.0, 0.2)

    val OIL_PRESS_INDUSTRIAL_DC_MOTOR = registerMachine(
        OIL_PRESS_HULL, INDUSTRIAL_DC_MOTOR_WORK_BOX,
        { OilPressBlock(it, OIL_PRESS_INDUSTRIAL_DC_MOTOR_OPTIONS) },
        ::OilPressBlockEntity,
        OIL_PRESS_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val OIL_PRESS_MENU = menu("oil_press", ::OilPressMenu)

    //#endregion

    //#region Filling Station

    val FILLING_STATION_SOUND = soundEventVariableRange("filling_station")

    val FILLING_STATION_MODEL = lazy {
        ProcessingMachineCompositeModel(FlwModels.FILLING_STATION_BODY)
    }

    val FILLING_STATION_HULL = registerMachineHull("filling_station")

    private const val FILLING_STATION_HEAT_SHARE = 0.1

    val FILLING_STATION_PRIMITIVE_KINETIC_OPTIONS = FillingStationOptions(
        gasFlow = 10.0, liquidFlow = 100.0, heatShare = FILLING_STATION_HEAT_SHARE
    )

    val FILLING_STATION_PRIMITIVE_KINETIC = registerMachine(
        FILLING_STATION_HULL, PRIMITIVE_KINETIC_WORK_BOX,
        { FillingStationBlock(it, FILLING_STATION_PRIMITIVE_KINETIC_OPTIONS) },
        ::FillingStationBlockEntity,
        FILLING_STATION_MODEL,
        ::FillingStationVisual
    )

    val FILLING_STATION_BRUSHED_DC_MOTOR_OPTIONS = FillingStationOptions(
        gasFlow = 2.0, liquidFlow = 50.0, heatShare = FILLING_STATION_HEAT_SHARE
    )

    val FILLING_STATION_BRUSHED_DC_MOTOR = registerMachine(
        FILLING_STATION_HULL, BRUSHED_DC_MOTOR_WORK_BOX,
        { FillingStationBlock(it, FILLING_STATION_BRUSHED_DC_MOTOR_OPTIONS) },
        ::FillingStationBlockEntity,
        FILLING_STATION_MODEL,
        ::FillingStationVisual
    )

    val FILLING_STATION_STEEL_KINETIC_OPTIONS = FillingStationOptions(
        gasFlow = 80.0, liquidFlow = 800.0, heatShare = FILLING_STATION_HEAT_SHARE
    )

    val FILLING_STATION_STEEL_KINETIC = registerMachine(
        FILLING_STATION_HULL, STEEL_KINETIC_WORK_BOX,
        { FillingStationBlock(it, FILLING_STATION_STEEL_KINETIC_OPTIONS) },
        ::FillingStationBlockEntity,
        FILLING_STATION_MODEL,
        ::FillingStationVisual
    )

    val FILLING_STATION_INDUSTRIAL_DC_MOTOR_OPTIONS = FillingStationOptions(
        gasFlow = 80.0, liquidFlow = 800.0, heatShare = FILLING_STATION_HEAT_SHARE
    )

    val FILLING_STATION_INDUSTRIAL_DC_MOTOR = registerMachine(
        FILLING_STATION_HULL, INDUSTRIAL_DC_MOTOR_WORK_BOX,
        { FillingStationBlock(it, FILLING_STATION_INDUSTRIAL_DC_MOTOR_OPTIONS) },
        ::FillingStationBlockEntity,
        FILLING_STATION_MODEL,
        ::FillingStationVisual
    )

    val FILLING_STATION_MENU = menu("filling_station", ::FillingStationMenu)

    //#endregion

    //#region Cobblestone Generator

    val COBBLESTONE_GENERATOR_SOUND = soundEventVariableRange("cobblestone_generator")

    val COBBLESTONE_GENERATOR_MODEL = lazy {
        ProcessingMachineCompositeModel(FlwModels.COBBLESTONE_GENERATOR_BODY) {
            withElement(FlwModels.COBBLESTONE_GENERATOR_DRILL, 9.0, Axis3d.Y)
        }
    }

    val COBBLESTONE_GENERATOR_HULL = registerMachineHull("cobblestone_generator")

    val COBBLESTONE_GENERATOR_PRIMITIVE_KINETIC = registerMachine(
        COBBLESTONE_GENERATOR_HULL, PRIMITIVE_KINETIC_WORK_BOX,
        ::CobblestoneGeneratorBlock,
        ::CobblestoneGeneratorBlockEntity,
        COBBLESTONE_GENERATOR_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val COBBLESTONE_GENERATOR_BRUSHED_DC_MOTOR = registerMachine(
        COBBLESTONE_GENERATOR_HULL, BRUSHED_DC_MOTOR_WORK_BOX,
        ::CobblestoneGeneratorBlock,
        ::CobblestoneGeneratorBlockEntity,
        COBBLESTONE_GENERATOR_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val COBBLESTONE_GENERATOR_MENU = menu("cobblestone_generator", ::CobblestoneGeneratorMenu)

    //#endregion

    //#region Extruder

    val EXTRUDING_RECIPE = registerCatalyzedRecipe("extruding")

    val EXTRUDER_SOUND = soundEventVariableRange("extruder")

    val EXTRUDER_MODEL = lazy {
        ProcessingMachineCompositeModel(FlwModels.EXTRUDER_BODY) {
            withElement(FlwModels.EXTRUDER_SHAFT_A0, 0.5)
            withElement(FlwModels.EXTRUDER_SHAFT_A1, 0.5)
            withElement(FlwModels.EXTRUDER_SHAFT_B0, 0.5)
            withElement(FlwModels.EXTRUDER_SHAFT_B1, 0.5)
        }
    }

    val EXTRUDER_HULL = registerMachineHull("extruder")

    val EXTRUDER_PRIMITIVE_KINETIC = registerMachine(
        EXTRUDER_HULL, PRIMITIVE_KINETIC_WORK_BOX,
        ::ExtruderBlock,
        ::ExtruderBlockEntity,
        EXTRUDER_MODEL,
        ::ExtruderBlockEntityVisual
    )

    val EXTRUDER_BRUSHED_DC_MOTOR = registerMachine(
        EXTRUDER_HULL, BRUSHED_DC_MOTOR_WORK_BOX,
        ::ExtruderBlock,
        ::ExtruderBlockEntity,
        EXTRUDER_MODEL,
        ::ExtruderBlockEntityVisual
    )

    val EXTRUDER_MENU = menu("extruder", ::ExtruderMenu)

    val EXTRUDER_ROD_DIE = itemNoStack("extruder_rod_die")
    val EXTRUDER_WIRE_DIE = itemNoStack("extruder_wire_die")
    val EXTRUDER_SHAFT_DIE = itemNoStack("extruder_shaft_die")
    val EXTRUDER_TUBE_DIE = itemNoStack("extruder_tube_die")

    //#endregion

    //#region Lathe

    val TURNING_RECIPE = registerCatalyzedRecipe("turning")

    val LATHE_SOUND = soundEventVariableRange("lathe")

    val LATHE_MODEL = lazy {
        ProcessingMachineCompositeModel(FlwModels.LATHE_BODY) {
            withElement(FlwModels.LATHE_CHUCK, LatheBlockEntityVisual.CHUCK_SPEED)
        }
    }

    val LATHE_HULL = registerMachineHull("lathe")

    val LATHE_PRIMITIVE_KINETIC = registerMachine(
        LATHE_HULL, PRIMITIVE_KINETIC_WORK_BOX,
        ::LatheBlock,
        ::LatheBlockEntity,
        LATHE_MODEL,
        ::LatheBlockEntityVisual
    )

    val LATHE_BRUSHED_DC_MOTOR = registerMachine(
        LATHE_HULL, BRUSHED_DC_MOTOR_WORK_BOX,
        ::LatheBlock,
        ::LatheBlockEntity,
        LATHE_MODEL,
        ::LatheBlockEntityVisual
    )

    val LATHE_MENU = menu("lathe", ::LatheMenu)

    val STEEL_CUTTING_TOOL = itemNoStack("steel_cutting_tool")
        .withItemTagDatagen(Eln2ConventionTags.CUTTING_TOOLS)

    val CARBIDE_CUTTING_TOOL = item<Item>("carbide_cutting_tool") { CuttingToolItem(speed = 2.0) }
        .withItemTagDatagen(Eln2ConventionTags.CUTTING_TOOLS)

    val CEMENTED_CARBIDE_CUTTING_TOOL =
        item<Item>("cemented_carbide_cutting_tool") { CuttingToolItem(speed = 4.0) }
            .withItemTagDatagen(Eln2ConventionTags.CUTTING_TOOLS)

    val COATED_CUTTING_TOOL = item<Item>("coated_cutting_tool") { CuttingToolItem(speed = 6.0) }
        .withItemTagDatagen(Eln2ConventionTags.CUTTING_TOOLS)

    //#endregion

    //#region Rolling Machine

    val ROLLING_RECIPE = registerDirectRecipe("rolling")

    val ROLLING_MACHINE_MODEL = lazy {
        ProcessingMachineCompositeModel(FlwModels.ROLLING_MACHINE_BODY)
    }

    val ROLLING_MACHINE_HULL = registerMachineHull("rolling_machine")

    val ROLLING_MACHINE_PRIMITIVE_KINETIC = registerMachine(
        ROLLING_MACHINE_HULL, PRIMITIVE_KINETIC_WORK_BOX,
        ::RollingMachineBlock,
        ::RollingMachineBlockEntity,
        ROLLING_MACHINE_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val ROLLING_MACHINE_BRUSHED_DC_MOTOR = registerMachine(
        ROLLING_MACHINE_HULL, BRUSHED_DC_MOTOR_WORK_BOX,
        ::RollingMachineBlock,
        ::RollingMachineBlockEntity,
        ROLLING_MACHINE_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val ROLLING_MACHINE_MENU = menu("rolling_machine", ::RollingMachineMenu)

    //#endregion

    //#region Vulcanizing Autoclave

    val VULCANIZING_AUTOCLAVE_FAST_STEAM_RELEASE_SOUND = soundEventVariableRange("steam.release0")
    val VULCANIZING_AUTOCLAVE_SUCCESS_STEAM_RELEASE_SOUND = soundEventVariableRange("steam.release_long0")
    val VULCANIZING_AUTOCLAVE_BURNT_STEAM_RELEASE_SOUND = soundEventVariableRange("steam.release_long1")
    val VULCANIZING_AUTOCLAVE_HUM_SOUND = soundEventVariableRange("autoclave.hum")

    val VULCANIZING_RECIPE = RecipeRegistry.register<VulcanizingRecipe>("vulcanizing") {
        VulcanizingRecipe.Serializer(it)
    }

    val VULCANIZING_AUTOCLAVE_THERMAL_PORT_CELL = cellMemoize("vulcanizing_autoclave_thermal_port") {
        val thermalDef = ThermalMassDefinition(
            ChemicalElement.Copper.asMaterial,
            mass = Quantity(31.65, KILOGRAM)
        )

        val map = monopolarMapPlanar(Base6Direction3d.Front)
        val size = ThermalSize.Standard

        CellFactory {
            VulcanizingAutoclaveThermalPortCell(it, thermalDef, map, size)
        }
    }

    val VULCANIZING_AUTOCLAVE_THERMAL_PORT_BLOCK = blockOnly("vulcanizing_autoclave_thermal_port", ::VulcanizingAutoclaveThermalPortBlock)

    val VULCANIZING_AUTOCLAVE_THERMAL_PORT_BLOCK_ENTITY = blockEntityOnly(
        "vulcanizing_autoclave_thermal_port",
        VULCANIZING_AUTOCLAVE_THERMAL_PORT_BLOCK,
        ::VulcanizingAutoclaveThermalPortBlockEntity
    )

    val VULCANIZING_AUTOCLAVE_MAIN_CELL = cellImmediate("vulcanizing_autoclave", ::VulcanizingAutoclaveMainCell)

    val VULCANIZING_AUTOCLAVE_MAIN_BLOCK = blockOnly("vulcanizing_autoclave", ::VulcanizingAutoclaveMainBlock)
        .withSelfDrop()

    val VULCANIZING_AUTOCLAVE_MAIN_BLOCK_ENTITY = blockEntityOnly(
        "vulcanizing_autoclave",
        VULCANIZING_AUTOCLAVE_MAIN_BLOCK,
        ::VulcanizingAutoclaveMainBlockEntity
    )

    val VULCANIZING_AUTOCLAVE_DELEGATE_MAP = defineDelegateMap("vulcanizing_autoclave") {
        principal(0, 0, -1, VULCANIZING_AUTOCLAVE_THERMAL_PORT_BLOCK)
    }

    val VULCANIZING_AUTOCLAVE_BLOCK_ITEM = blockItemOnly("vulcanizing_autoclave") {
        BigBlockItem(
            VULCANIZING_AUTOCLAVE_DELEGATE_MAP.value,
            VULCANIZING_AUTOCLAVE_MAIN_BLOCK.get()
        )
    }

    //#endregion

    //#region Alloying

    val ALLOYING_RECIPE = RecipeRegistry.register<AlloyingRecipe>("alloying") {
        AlloyingRecipe.Serializer(it)
    }

    val ALLOYING_SMELTER_BLOCK = blockAndItem("alloying_smelter", ::AlloyingSmelterBlock)
        .withSelfDrop()

    val ALLOYING_SMELTER_BLOCK_ENTITY = blockEntityOnly(
        "alloying_smelter",
        ALLOYING_SMELTER_BLOCK.block,
        ::AlloyingSmelterBlockEntity
    )

    val ALLOYING_SMELTER_MENU = menu("alloying_smelter", ::AlloyingSmelterMenu)

    //#endregion

    //#region Burner Reactor

    val BURNING_RECIPE = RecipeRegistry.register<BurningRecipe>("burning") {
        BurningRecipe.Serializer(it)
    }

    val BURNER_BLOCK = blockAndItem("burner_reactor", ::BurnerBlock)
        .withSelfDrop()

    val BURNER_BLOCK_ENTITY = blockEntityOnly(
        "burner_reactor",
        BURNER_BLOCK.block,
        ::BurnerBlockEntity
    )

    val BURNER_MENU = menu("burner_reactor", ::BurnerMenu)

    //#endregion

    //#region Lead Chamber

    val LEAD_CHAMBER_BLOCK = blockAndItem("lead_chamber", ::LeadChamberBlock)
        .withSelfDrop()

    val LEAD_CHAMBER_BLOCK_ENTITY = blockEntityOnly(
        "lead_chamber",
        LEAD_CHAMBER_BLOCK.block,
        ::LeadChamberBlockEntity
    )

    //#endregion

    //#region Hydrogen Reduction Furnace

    val HYDROGEN_REDUCTION_RECIPE = RecipeRegistry.register<HydrogenReductionRecipe>("hydrogen_reduction") {
        HydrogenReductionRecipe.Serializer(it)
    }
    val HYDROGEN_REDUCTION_FURNACE_SOUND = soundEventVariableRange("furnace.hydrogen_reduction")

    val HYDROGEN_REDUCTION_FURNACE_CELL = cellMemoize("hydrogen_reduction_furnace_cell") {
        val map = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)

        val thermalDef = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(1.1, KILOGRAM),
            emissiveSurfaceArea = Quantity(0.0016, METER2),
            emissivity = 0.85
        )

        val leakage = ConnectionParameters(
            conductance = Quantity(0.25, WATT_PER_KELVIN)
        )

        CellFactory {
            ElectricalFurnaceCell(
                it,
                map,
                thermalDef,
                leakage,
                Quantity(2000.0, CELSIUS),
            )
        }
    }

    val HYDROGEN_REDUCTION_FURNACE_BLOCK = blockAndItem("hydrogen_reduction_furnace") { HydrogenReductionFurnaceBlock() }
        .withSelfDrop()

    val HYDROGEN_REDUCTION_FURNACE_BLOCK_ENTITY = blockEntityOnly(
        "hydrogen_reduction_furnace",
        HYDROGEN_REDUCTION_FURNACE_BLOCK.block,
        ::HydrogenReductionFurnaceBlockEntity
    )

    val HYDROGEN_REDUCTION_FURNACE_MENU = menu("hydrogen_reduction_furnace", ::HydrogenReductionFurnaceMenu)

    //#endregion

    //#region Electrolysis

    val RAW_GRAPHITE_ELECTRODE = item("raw_graphite_electrode") {
        Item(Item.Properties())
    }

    val GRAPHITE_ELECTRODE = item<Item>("graphite_electrode") {
        ElectrodeItem(operations = 2000)
    }.withItemTagDatagen(Eln2ConventionTags.ELECTROLYSIS_ANODES)

    val METAL_OXIDE_ELECTRODE = item<Item>("metal_oxide_electrode") {
        ElectrodeItem(energyFactor = 0.75)
    }.withItemTagDatagen(Eln2ConventionTags.ELECTROLYSIS_ANODES)

    val ASBESTOS_SEPARATOR = item<Item>("asbestos_separator") { SeparatorItem() }
        .withItemTagDatagen(Eln2ConventionTags.ELECTROLYSIS_SEPARATORS)

    val PTFE_SEPARATOR = item<Item>("ptfe_separator") { SeparatorItem(resistanceFactor = 0.6) }
        .withItemTagDatagen(Eln2ConventionTags.ELECTROLYSIS_SEPARATORS)

    val ELECTROLYSIS_RECIPE = RecipeRegistry.register<AqueousElectrolysisRecipe>("electrolysis") {
        AqueousElectrolysisRecipe.Serializer(it)
    }

    val ELECTROLYSIS_MAP = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)

    val ELECTROLYSIS_PROXY_CELL = cellImmediate("electrolysis_proxy") {
        ElectrolysisProxyCell(it, ELECTROLYSIS_MAP, ElectricalSize.Any)
    }

    val ELECTROLYSIS_MAIN_CELL = cellMemoize("electrolysis") {
        val thermalDef = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(10.0, KILOGRAM),
        )

        val leakage = ConnectionParameters(
            conductance = Quantity(0.5, WATT_PER_KELVIN),
        )

        CellFactory {
            ElectrolysisCell(
                it,
                ELECTROLYSIS_MAP,
                ElectricalSize.Any,
                cellCount = 36,
                thermalMassDef = thermalDef,
                leakageParameters = leakage,
                maxBreakdownTemperature = Quantity(2000.0, CELSIUS),
            )
        }
    }

    val ELECTROLYSIS_PROXY_BLOCK = blockOnly("electrolysis_proxy", ::ElectrolysisProxyBlock)

    val ELECTROLYSIS_PROXY_BLOCK_ENTITY = blockEntityOnly(
        "electrolysis_proxy",
        ELECTROLYSIS_PROXY_BLOCK,
        ::ElectrolysisProxyBlockEntity,
    )

    val ELECTROLYSIS_MAIN_BLOCK = blockOnly("electrolysis_main", ::ElectrolysisMainBlock)
        .withSelfDrop()

    val ELECTROLYSIS_MAIN_BLOCK_ENTITY = blockEntityOnly(
        "electrolysis_main",
        ELECTROLYSIS_MAIN_BLOCK,
        ::ElectrolysisMainBlockEntity,
    )

    val ELECTROLYSIS_DELEGATE_MAP = defineDelegateMap("electrolysis") {
        principal(-1, 0, 0, ELECTROLYSIS_PROXY_BLOCK)
        principal(+1, 0, 0, ELECTROLYSIS_PROXY_BLOCK)
    }

    val ELECTROLYSIS_BLOCK_ITEM = blockItemOnly("electrolysis") {
        BigBlockItem(
            ELECTROLYSIS_DELEGATE_MAP.value,
            ELECTROLYSIS_MAIN_BLOCK.get(),
        )
    }

    val ELECTROLYSIS_MENU = menu("electrolysis", ::ElectrolysisMenu)

    //#endregion

    //#region Vacuum Sealing

    val VACUUM_SEALING_RECIPE = registerDirectRecipe("vacuum_sealing")

    val VACUUM_SEALING_SOUND = soundEventVariableRange("vacuum_sealing")

    val VACUUM_SEALING_MODEL = lazy {
        ProcessingMachineCompositeModel(FlwModels.VACUUM_SEALING) {
        }
    }

    val VACUUM_SEALING_HULL = registerMachineHull("vacuum_sealing")

    val VACUUM_SEALING_BRUSHED_DC_MOTOR = registerMachine(
        VACUUM_SEALING_HULL, BRUSHED_DC_MOTOR_WORK_BOX,
        {
            VacuumSealingBlock(
                it,
                Quantity(200.0, WATT),
                1.0,
                0
            )
        },
        ::VacuumSealingBlockEntity,
        VACUUM_SEALING_MODEL,
        ::ProcessingMachineBlockEntityVisual
    )

    val VACUUM_SEALING_MENU = menu("vacuum_sealing", ::VacuumSealingMenu)

    //#endregion

    //#region Crucible Furnace

    val CRUCIBLE_RECIPE = RecipeRegistry.register<AlloyingRecipe>("crucible") {
        AlloyingRecipe.Serializer(it)
    }

    val CRUCIBLE_FURNACE_OPTIONS = CrucibleFurnaceOptions(
        node = FrictionNodeDescription(
            Quantity(0.5, KILOGRAM_METER2),
            0.01,
            Quantity(0.2, NEWTON_METER),
            Quantity(0.4, NEWTON_METER)
        ),
        ratedAngularVelocity = Quantity(4.0, REVOLUTION_PER_SECOND),
        blowerTorque = Quantity(10.0, NEWTON_METER),
        maxTorque = Quantity(1500.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(30.0, REVOLUTION_PER_SECOND),
        blastTemperature = Quantity(1900.0, KELVIN),
        workingTemperature = Quantity(1650.0, KELVIN),
        draftExponent = 0.3,
        responseTime = Quantity(12.0, SECOND)
    )

    val CRUCIBLE_FURNACE_CELL = cellMemoize("crucible_furnace") {
        val kineticMap = monopolarMapPlanar(Base6Direction3d.Front)

        CellFactory {
            CrucibleFurnaceCell(it, kineticMap, CRUCIBLE_FURNACE_OPTIONS)
        }
    }

    val CRUCIBLE_FURNACE_BLOCK = blockAndItem("crucible_furnace", ::CrucibleFurnaceBlock).withSelfDrop()

    val CRUCIBLE_FURNACE_BLOCK_ENTITY = blockEntityOnly(
        "crucible_furnace", CRUCIBLE_FURNACE_BLOCK, ::CrucibleFurnaceBlockEntity
    )

    val CRUCIBLE_FURNACE_MENU = menu("crucible_furnace", ::CrucibleFurnaceMenu)

    val CRUCIBLE_FURNACE_SOUND = soundEventVariableRange("crucible_furnace")

    //#endregion

    //#region Stirred Reactor

    val REACTING_RECIPE = RecipeRegistry.register<ReactingRecipe>("reacting") {
        ReactingRecipe.Serializer(it)
    }

    val STIRRED_REACTOR_OPTIONS = ShaftDrivenReactionOptions(
        node = FrictionNodeDescription(
            Quantity(0.4, KILOGRAM_METER2),
            0.01,
            Quantity(0.2, NEWTON_METER),
            Quantity(0.4, NEWTON_METER)
        ),
        ratedAngularVelocity = Quantity(3.0, REVOLUTION_PER_SECOND),
        drivingTorque = Quantity(12.0, NEWTON_METER),
        maxTorque = Quantity(1500.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(30.0, REVOLUTION_PER_SECOND),
        vessel = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(40.0, KILOGRAM)
        ),
        leakage = ConnectionParameters(conductance = Quantity(3.0, WATT_PER_KELVIN)),
        breakdownTemperature = Quantity(1100.0, KELVIN),
        minimumDrive = 0.2,
        tankCapacity = 4000.0
    )

    val STIRRED_REACTOR_CELL = cellMemoize("stirred_reactor") {
        val kineticMap = monopolarMapPlanar(Base6Direction3d.Front)
        val thermalMap = monopolarMapPlanar(Base6Direction3dMask.LEFT + Base6Direction3dMask.RIGHT)

        CellFactory {
            ShaftDrivenReactionCell(it, kineticMap, thermalMap, STIRRED_REACTOR_OPTIONS)
        }
    }

    val STIRRED_REACTOR_BLOCK = blockAndItem("stirred_reactor", ::StirredReactorBlock).withSelfDrop()

    val STIRRED_REACTOR_BLOCK_ENTITY = blockEntityOnly(
        "stirred_reactor", STIRRED_REACTOR_BLOCK, ::StirredReactorBlockEntity
    )

    val STIRRED_REACTOR_MENU = menu("stirred_reactor", ::StirredReactorMenu)

    val STIRRED_REACTOR_SOUND = soundEventVariableRange("stirred_reactor")

    //#endregion

    //#region Controlled Atmosphere Furnace

    val GAS_TREATING_RECIPE = RecipeRegistry.register<ReactingRecipe>("gas_treating") {
        ReactingRecipe.Serializer(it)
    }

    val CONTROLLED_ATMOSPHERE_FURNACE_OPTIONS = HeatedReactionOptions(
        heater = ElectricHeaterOptions(
            load = RemoteControlledLoadOptions(
                ratedPower = Quantity(8.0, KILO * WATT),
                inputResistance = Quantity(0.05, OHM),
                inputCapacitance = Quantity(0.01, FARAD),
                minEquivalentResistance = Quantity(5.0, OHM),
                breakdownPotential = Quantity(600.0, VOLT)
            ),
            heatCapacity = Quantity(320.0, JOULE_PER_KELVIN),
            leakage = Quantity(3.5, WATT_PER_KELVIN),
            gain = Quantity(120.0, WATT_PER_KELVIN)
        ),
        tankCapacity = 8000.0
    )

    val CONTROLLED_ATMOSPHERE_FURNACE_CELL = cellMemoize("controlled_atmosphere_furnace") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Front)

        CellFactory {
            ElectricHeaterCell(it, electricalMap, signalMap, CONTROLLED_ATMOSPHERE_FURNACE_OPTIONS.heater)
        }
    }

    val CONTROLLED_ATMOSPHERE_FURNACE_BLOCK =
        blockAndItem("controlled_atmosphere_furnace", ::ControlledAtmosphereFurnaceBlock).withSelfDrop()

    val CONTROLLED_ATMOSPHERE_FURNACE_BLOCK_ENTITY = blockEntityOnly(
        "controlled_atmosphere_furnace",
        CONTROLLED_ATMOSPHERE_FURNACE_BLOCK,
        ::ControlledAtmosphereFurnaceBlockEntity
    )

    val CONTROLLED_ATMOSPHERE_FURNACE_MENU =
        menu("controlled_atmosphere_furnace", ::ControlledAtmosphereFurnaceMenu)

    val CONTROLLED_ATMOSPHERE_FURNACE_SOUND = soundEventVariableRange("controlled_atmosphere_furnace")

    //#endregion

    //#region Crystal Puller

    val CRYSTAL_PULLING_RECIPE = RecipeRegistry.register<ReactingRecipe>("crystal_pulling") {
        ReactingRecipe.Serializer(it)
    }

    val CRYSTAL_PULLER_OPTIONS = HeatedReactionOptions(
        heater = ElectricHeaterOptions(
            load = RemoteControlledLoadOptions(
                ratedPower = Quantity(12.0, KILO * WATT),
                inputResistance = Quantity(0.03, OHM),
                inputCapacitance = Quantity(0.01, FARAD),
                minEquivalentResistance = Quantity(3.4, OHM),
                breakdownPotential = Quantity(600.0, VOLT)
            ),
            heatCapacity = Quantity(500.0, JOULE_PER_KELVIN),
            leakage = Quantity(5.0, WATT_PER_KELVIN),
            gain = Quantity(200.0, WATT_PER_KELVIN)
        ),
        tankCapacity = 0.0
    )

    val CRYSTAL_PULLER_CELL = cellMemoize("crystal_puller") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Front)

        CellFactory {
            ElectricHeaterCell(it, electricalMap, signalMap, CRYSTAL_PULLER_OPTIONS.heater)
        }
    }

    val CRYSTAL_PULLER_BLOCK = blockOnly("crystal_puller", ::CrystalPullerBlock).withSelfDrop()

    val CRYSTAL_PULLER_BLOCK_ENTITY = blockEntityOnly(
        "crystal_puller", CRYSTAL_PULLER_BLOCK, ::CrystalPullerBlockEntity
    )

    val CRYSTAL_PULLER_DELEGATE_MAP = defineDelegateMap("crystal_puller") {
        principal(0, 1, 0, Eln2Petroleum.MACHINE_PORT_BLOCK)
    }

    val CRYSTAL_PULLER_BLOCK_ITEM = blockItemOnly("crystal_puller") {
        BigBlockItem(CRYSTAL_PULLER_DELEGATE_MAP.value, CRYSTAL_PULLER_BLOCK.get())
    }

    val CRYSTAL_PULLER_MENU = menu("crystal_puller", ::CrystalPullerMenu)

    val CRYSTAL_PULLER_SOUND = soundEventVariableRange("crystal_puller")

    //#endregion

    //#region Steam Cracker

    val CRACKING_RECIPE = RecipeRegistry.register<ReactingRecipe>("cracking") {
        ReactingRecipe.Serializer(it)
    }

    val STEAM_CRACKER_OPTIONS = SteamCrackerOptions(
        coil = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(60.0, KILOGRAM)
        ),
        leakage = ConnectionParameters(conductance = Quantity(4.0, WATT_PER_KELVIN)),
        breakdownTemperature = Quantity(1400.0, KELVIN),
        tankCapacity = 16000.0
    )

    val STEAM_CRACKER_CELL = cellMemoize("steam_cracker") {
        val thermalMap = monopolarMapPlanar(Base6Direction3dMask.LEFT + Base6Direction3dMask.RIGHT)

        CellFactory {
            SteamCrackerCell(it, thermalMap, STEAM_CRACKER_OPTIONS)
        }
    }

    val STEAM_CRACKER_BLOCK = blockOnly("steam_cracker", ::SteamCrackerBlock).withSelfDrop()

    val STEAM_CRACKER_BLOCK_ENTITY = blockEntityOnly("steam_cracker", STEAM_CRACKER_BLOCK, ::SteamCrackerBlockEntity)

    val STEAM_CRACKER_DELEGATE_MAP = defineDelegateMap("steam_cracker") {
        principal(0, 1, 0, Eln2Petroleum.MACHINE_PORT_BLOCK)
    }

    val STEAM_CRACKER_BLOCK_ITEM = blockItemOnly("steam_cracker") {
        BigBlockItem(STEAM_CRACKER_DELEGATE_MAP.value, STEAM_CRACKER_BLOCK.get())
    }

    val STEAM_CRACKER_SOUND = soundEventVariableRange("steam_cracker")

    //#endregion

    //#region Heavy Assembly Station

    val WELDING_RECIPE = RecipeRegistry.register<AlloyingRecipe>("welding") {
        AlloyingRecipe.Serializer(it)
    }

    val WELDING_ROD = itemDefault("welding_rod")

    val HEAVY_ASSEMBLY_STATION_OPTIONS = HeavyAssemblyStationOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(3.0, KILO * WATT),
            inputResistance = Quantity(0.15, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(14.0, OHM),
            breakdownPotential = Quantity(600.0, VOLT)
        ),
        energyPerRod = Quantity(20.0, KILO * JOULE)
    )

    val HEAVY_ASSEMBLY_STATION_CELL = cellMemoize("heavy_assembly_station") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            HeavyAssemblyStationCell(it, electricalMap, signalMap, HEAVY_ASSEMBLY_STATION_OPTIONS)
        }
    }

    val HEAVY_ASSEMBLY_STATION_BLOCK = blockOnly(
        "heavy_assembly_station", ::HeavyAssemblyStationBlock
    ).withSelfDrop()

    val HEAVY_ASSEMBLY_STATION_BLOCK_ENTITY = blockEntityOnly(
        "heavy_assembly_station", HEAVY_ASSEMBLY_STATION_BLOCK, ::HeavyAssemblyStationBlockEntity
    )

    val HEAVY_ASSEMBLY_STATION_DELEGATE_MAP = defineDelegateMap("heavy_assembly_station") {
        val reach = HeavyAssemblyStationBlockEntity.TABLE_REACH

        for (x in -reach..reach) {
            for (z in -2..-1) {
                principal(x, 0, z, Supplier { Eln2Petroleum.MACHINE_PORT_BLOCK.get() })
                delegate(x, 1, z, AABB(0.0, 0.0, 0.0, 1.0, 0.9, 1.0))
            }
        }
    }

    val HEAVY_ASSEMBLY_STATION_BLOCK_ITEM = blockItemOnly("heavy_assembly_station") {
        BigBlockItem(HEAVY_ASSEMBLY_STATION_DELEGATE_MAP.value, HEAVY_ASSEMBLY_STATION_BLOCK.get())
    }

    val HEAVY_ASSEMBLY_STATION_MENU = menu("heavy_assembly_station", ::HeavyAssemblyStationMenu)

    val WELDING_SOUND = soundEventVariableRange("welding")

    //#endregion

    //#region Arc Furnace

    val ARC_SMELTING_RECIPE = RecipeRegistry.register<AlloyingRecipe>("arc_smelting") {
        AlloyingRecipe.Serializer(it)
    }

    val ARC_FURNACE_OPTIONS = ArcFurnaceOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(30.0, KILO * WATT),
            inputResistance = Quantity(0.02, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(1.4, OHM),
            breakdownPotential = Quantity(600.0, VOLT)
        ),
        hearth = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(3.0, KILOGRAM)
        ),
        insulation = ConnectionParameters(
            conductance = Quantity(2.0, WATT_PER_KELVIN)
        ),
        workingTemperature = Quantity(1800.0, KELVIN),
        electrodeLife = Quantity(20.0, MEGA * JOULE)
    )

    val ARC_FURNACE_CELL = cellMemoize("arc_furnace") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            ArcFurnaceCell(it, electricalMap, signalMap, ARC_FURNACE_OPTIONS)
        }
    }

    val ARC_FURNACE_BLOCK = blockOnly("arc_furnace", ::ArcFurnaceBlock).withSelfDrop()

    val ARC_FURNACE_BLOCK_ENTITY = blockEntityOnly("arc_furnace", ARC_FURNACE_BLOCK, ::ArcFurnaceBlockEntity)

    val ARC_FURNACE_DELEGATE_MAP = defineDelegateMap("arc_furnace") {
        delegate(0, 1, 0, AABB(0.05, 0.0, 0.0, 0.95, 0.95, 0.95))

        val port = Supplier { Eln2Petroleum.MACHINE_PORT_BLOCK.get() }

        for (x in -1..1) {
            for (z in -3..-1) {
                principal(x, 0, z, port)
                principal(x, 1, z, port)
            }
        }

        delegate(0, 2, -2, AABB(0.0, 0.0, 0.0, 1.0, 1.0, 1.0))
        delegate(0, 2, -1, AABB(0.1, 0.0, 0.0, 0.9, 1.0, 1.0))
    }

    val ARC_FURNACE_BLOCK_ITEM = blockItemOnly("arc_furnace") {
        BigBlockItem(ARC_FURNACE_DELEGATE_MAP.value, ARC_FURNACE_BLOCK.get())
    }

    val ARC_FURNACE_MENU = menu("arc_furnace", ::ArcFurnaceMenu)

    val ARC_FURNACE_SOUND = soundEventVariableRange("arc_furnace.arc")

    //#endregion

    //#region Assembler

    val ASSEMBLER_OPTIONS = AssemblerOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(2.0, KILO * WATT),
            inputResistance = Quantity(0.2, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(20.0, OHM),
            breakdownPotential = Quantity(600.0, VOLT)
        ),
        energyPerProduct = Quantity(3.0, KILO * JOULE)
    )

    val ASSEMBLER_CELL = cellMemoize("assembler") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            BatchLoadCell(
                it, electricalMap, signalMap,
                ASSEMBLER_OPTIONS.load, ASSEMBLER_OPTIONS.energyPerProduct
            )
        }
    }

    val ASSEMBLER_BLOCK = blockOnly("assembler", ::AssemblerBlock).withSelfDrop()

    val ASSEMBLER_BLOCK_ENTITY = blockEntityOnly("assembler", ASSEMBLER_BLOCK, ::AssemblerBlockEntity)

    val ASSEMBLER_DELEGATE_MAP = defineDelegateMap("assembler") {
        principal(0, 0, -1, Supplier { Eln2Petroleum.MACHINE_PORT_BLOCK.get() })
        delegate(0, 1, -1, AABB(0.0, 0.0, 0.0, 1.0, 0.9, 1.0))
    }

    val ASSEMBLER_BLOCK_ITEM = blockItemOnly("assembler") {
        BigBlockItem(ASSEMBLER_DELEGATE_MAP.value, ASSEMBLER_BLOCK.get())
    }

    val ASSEMBLER_MENU = menu("assembler", ::AssemblerMenu)

    //#endregion

    //#region Agriculture

    val FERTILIZER = item("fertilizer", ::FertilizerItem)

    val FERTILIZER_PLANT_OPTIONS = FertilizerPlantOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(4.0, KILO * WATT),
            inputResistance = Quantity(0.1, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(10.0, OHM),
            breakdownPotential = Quantity(600.0, VOLT)
        ),
        energy = Quantity(40.0, KILO * JOULE),
        ammonia = 250.0,
        acid = 10.0,
        fertilizer = 4,
        ammoniaCapacity = 4000.0,
        acidCapacity = 1000.0
    )

    val FERTILIZER_PLANT_CELL = cellMemoize("fertilizer_plant") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            BatchLoadCell(
                it, electricalMap, signalMap,
                FERTILIZER_PLANT_OPTIONS.load, FERTILIZER_PLANT_OPTIONS.energy
            )
        }
    }

    val FERTILIZER_PLANT_BLOCK = blockOnly("fertilizer_plant", ::FertilizerPlantBlock).withSelfDrop()

    val FERTILIZER_PLANT_BLOCK_ENTITY =
        blockEntityOnly("fertilizer_plant", FERTILIZER_PLANT_BLOCK, ::FertilizerPlantBlockEntity)

    val FERTILIZER_PLANT_DELEGATE_MAP = defineDelegateMap("fertilizer_plant") {
        principal(0, 0, -1, Supplier { Eln2Petroleum.MACHINE_PORT_BLOCK.get() })
        principal(0, 1, -1, Supplier { Eln2Petroleum.MACHINE_PORT_BLOCK.get() })
    }

    val FERTILIZER_PLANT_BLOCK_ITEM = blockItemOnly("fertilizer_plant") {
        BigBlockItem(FERTILIZER_PLANT_DELEGATE_MAP.value, FERTILIZER_PLANT_BLOCK.get())
    }

    val SPRINKLER_OPTIONS = SprinklerOptions(
        radius = 5,
        depth = 3,
        tankCapacity = 200.0,
        waterPerCycle = 2.0,
        cycleTicks = 20,
        growthRate = 2.0,
        ticksPerFertilizer = 1200
    )

    val SPRINKLER_BLOCK = blockAndItem("sprinkler", ::SprinklerBlock).withSelfDrop()

    val SPRINKLER_BLOCK_ENTITY = blockEntityOnly("sprinkler", SPRINKLER_BLOCK, ::SprinklerBlockEntity)

    //#endregion

    //#region Diamond Press

    val DIAMOND_PRESS_OPTIONS = DiamondPressOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(8.0, KILO * WATT),
            inputResistance = Quantity(0.05, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(5.0, OHM),
            breakdownPotential = Quantity(600.0, VOLT)
        ),
        node = FrictionNodeDescription(
            Quantity(1.0, KILOGRAM_METER2),
            0.01,
            Quantity(1.0, NEWTON_METER),
            Quantity(2.0, NEWTON_METER)
        ),
        maxTorque = Quantity(3000.0, NEWTON_METER),
        breakdownAngularVelocity = Quantity(30.0, REVOLUTION_PER_SECOND),
        workingPressure = Quantity(5.0, GIGA * PASCAL),
        reliefPressure = Quantity(6.5, GIGA * PASCAL),
        pumpedPressure = Quantity(12.5, MEGA * PASCAL),
        leakTime = Quantity(20.0, SECOND),
        ratedTorque = Quantity(250.0, NEWTON_METER),
        capsule = ThermalMassDefinition(
            ChemicalElement.Iron.asMaterial,
            mass = Quantity(1.2, KILOGRAM)
        ),
        insulation = ConnectionParameters(
            conductance = Quantity(2.5, WATT_PER_KELVIN)
        ),
        workingTemperature = Quantity(1700.0, KELVIN),
        regulatedTemperature = Quantity(1900.0, KELVIN),
        regulationBand = 100.0,
        pressingTime = Quantity(180.0, SECOND),
        cokePerDiamond = 4
    )

    val DIAMOND_PRESS_CELL = cellMemoize("diamond_press") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)
        val kineticMap = monopolarMapPlanar(Base6Direction3d.Front)

        CellFactory {
            DiamondPressCell(it, electricalMap, signalMap, kineticMap, DIAMOND_PRESS_OPTIONS)
        }
    }

    val DIAMOND_PRESS_BLOCK = blockOnly("diamond_press", ::DiamondPressBlock).withSelfDrop()

    val DIAMOND_PRESS_BLOCK_ENTITY =
        blockEntityOnly("diamond_press", DIAMOND_PRESS_BLOCK, ::DiamondPressBlockEntity)

    val DIAMOND_PRESS_DELEGATE_MAP = defineDelegateMap("diamond_press") {
        principal(0, 1, 0, Supplier { Eln2Petroleum.MACHINE_PORT_BLOCK.get() })
    }

    val DIAMOND_PRESS_BLOCK_ITEM = blockItemOnly("diamond_press") {
        BigBlockItem(DIAMOND_PRESS_DELEGATE_MAP.value, DIAMOND_PRESS_BLOCK.get())
    }

    //#endregion

    //#region Mining Rig

    val MINING_RIG_OPTIONS = MiningRigOptions(
        load = RemoteControlledLoadOptions(
            ratedPower = Quantity(5.0, KILO * WATT),
            inputResistance = Quantity(0.1, OHM),
            inputCapacitance = Quantity(0.01, FARAD),
            minEquivalentResistance = Quantity(8.0, OHM),
            breakdownPotential = Quantity(600.0, VOLT)
        ),
        baseEnergy = Quantity(10.0, KILO * JOULE),
        energyPerHardness = Quantity(5.0, KILO * JOULE),
        energyPerMeter = Quantity(1.0, KILO * JOULE),
        retractionEnergy = Quantity(2.0, KILO * JOULE),
        radius = 5,
        ratedAngularVelocity = Quantity(12.0, RADIAN_PER_SECOND)
    )

    val MINING_RIG_CELL = cellMemoize("mining_rig") {
        val electricalMap = directionPoleMapPlanar(Base6Direction3d.Left, Base6Direction3d.Right)
        val signalMap = monopolarMapPlanar(Base6Direction3d.Back)

        CellFactory {
            MiningRigCell(it, electricalMap, signalMap, MINING_RIG_OPTIONS)
        }
    }

    val MINING_RIG_BLOCK = blockOnly("mining_rig", ::MiningRigBlock).withSelfDrop()

    val MINING_RIG_BLOCK_ENTITY = blockEntityOnly("mining_rig", MINING_RIG_BLOCK, ::MiningRigBlockEntity)

    val MINING_RIG_DELEGATE_MAP = defineDelegateMap("mining_rig") {
        delegate(0, 1, 0, AABB(0.05, 0.0, 0.05, 0.95, 1.0, 0.95))
        delegate(0, 2, 0, AABB(0.05, 0.0, 0.05, 0.95, 1.0, 0.95))
    }

    val MINING_RIG_BLOCK_ITEM = blockItemOnly("mining_rig") {
        BigBlockItem(MINING_RIG_DELEGATE_MAP.value, MINING_RIG_BLOCK.get())
    }

    //#endregion

    init {
        assignCategory(ItemCategory.Chemicals, FERTILIZER)

        assignCategory(
            ItemCategory.Machines,
            TREE_TAP_PART.item, EXTRUDER_ROD_DIE, EXTRUDER_WIRE_DIE, EXTRUDER_SHAFT_DIE,
            EXTRUDER_TUBE_DIE, STEEL_CUTTING_TOOL, CARBIDE_CUTTING_TOOL,
            CEMENTED_CARBIDE_CUTTING_TOOL, COATED_CUTTING_TOOL, WELDING_ROD, GRAPHITE_ELECTRODE, METAL_OXIDE_ELECTRODE,
            ASBESTOS_SEPARATOR,
            PTFE_SEPARATOR
        )
    }
}
