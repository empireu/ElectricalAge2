@file:Suppress("unused")

package org.eln2.mc.common

import it.unimi.dsi.fastutil.ints.Int2IntMap
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap
import net.minecraft.ChatFormatting
import net.minecraft.advancements.CriteriaTriggers
import net.minecraft.core.BlockPos
import net.minecraft.data.loot.LootTableProvider
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.BucketItem
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import net.minecraft.world.level.Level
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.client.event.EntityRenderersEvent
import net.minecraftforge.event.entity.player.ItemTooltipEvent
import net.minecraftforge.client.event.RegisterColorHandlersEvent
import net.minecraftforge.client.event.ViewportEvent
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions
import net.minecraftforge.common.data.ForgeAdvancementProvider
import net.minecraftforge.data.event.GatherDataEvent
import net.minecraftforge.event.AddReloadListenerEvent
import net.minecraftforge.event.TickEvent
import net.minecraftforge.event.entity.living.LivingBreatheEvent
import net.minecraftforge.event.entity.living.LivingEvent
import net.minecraftforge.event.entity.living.LivingFallEvent
import net.minecraftforge.event.entity.player.PlayerEvent
import net.minecraftforge.event.entity.player.PlayerInteractEvent
import net.minecraftforge.event.level.BlockEvent
import net.minecraftforge.event.level.ChunkWatchEvent
import net.minecraftforge.event.level.LevelEvent
import net.minecraftforge.event.furnace.FurnaceFuelBurnTimeEvent
import net.minecraftforge.event.server.ServerAboutToStartEvent
import net.minecraftforge.event.server.ServerStartingEvent
import net.minecraftforge.event.server.ServerStoppedEvent
import net.minecraftforge.event.server.ServerStoppingEvent
import net.minecraftforge.eventbus.api.EventPriority
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent
import net.minecraftforge.registries.ForgeRegistries
import net.minecraftforge.server.ServerLifecycleHooks
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.SECOND
import org.ageseries.libage.data.classify
import org.ageseries.libage.utils.Stopwatch
import org.ageseries.libage.utils.putUnique
import org.eln2.mc.*
import org.eln2.mc.client.guns.GunClient
import org.eln2.mc.client.guns.GunEffects
import org.eln2.mc.client.vehicles.VehicleClient
import org.eln2.mc.client.render.DebugVisualizer
import org.eln2.mc.client.render.MinersCompassNeedle
import org.eln2.mc.client.dynamicLight.DynamicLightManager
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.blocks.foundation.MultipartBlockEntityLevelRendererProvider
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.cells.foundation.ServerPhase
import org.eln2.mc.common.cells.foundation.SimulationExecutionSubgraph
import org.eln2.mc.common.content.*
import org.eln2.mc.common.content.fluid.BucketFluidInteraction
import org.eln2.mc.common.content.fluid.FluidPipeNetworkManager
import org.eln2.mc.common.content.guns.GunProjectiles
import org.eln2.mc.common.content.guns.GunShooters
import org.eln2.mc.common.content.modules.ContentManager
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.content.processing.LeadChamberExecutionManager
import org.eln2.mc.common.content.fluid.FluidContainerItem
import org.eln2.mc.common.content.processing.FractionatorSightGlass
import org.eln2.mc.common.content.processing.TreeExtractionManager
import org.eln2.mc.common.content.vehicles.VehicleColliderProvider
import org.eln2.mc.common.content.vehicles.VehicleColliders
import org.eln2.mc.common.events.Scheduler
import org.eln2.mc.common.events.schedulePost
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import org.eln2.mc.common.fluids.foundation.FluidTransformationManager
import org.eln2.mc.common.fluids.ForgeFluidRegistry
import org.eln2.mc.common.fluids.foundation.PhysicalFluidManager
import org.eln2.mc.common.fluids.foundation.appendThermalFluidTooltip
import org.eln2.mc.common.grids.GridCableDyeing
import org.eln2.mc.common.grids.GridCableItem
import org.eln2.mc.common.grids.GridCollisions
import org.eln2.mc.common.grids.GridConnectionManagerClient
import org.eln2.mc.common.grids.GridConnectionManagerServer
import org.eln2.mc.common.network.serverToClient.BulkMessages
import org.eln2.mc.common.network.Networking
import org.eln2.mc.common.parts.PartRegistry
import org.eln2.mc.common.specs.foundation.SpecPlacementOverlayServer
import org.eln2.mc.extensions.formatted
import java.util.function.Supplier
import net.minecraft.client.renderer.block.BlockModelShaper
import net.minecraft.client.renderer.block.model.ItemOverrides
import net.minecraft.client.renderer.block.model.ItemTransforms
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite
import net.minecraft.client.resources.model.SimpleBakedModel
import net.minecraft.core.Direction
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.client.event.ModelEvent
import net.minecraftforge.client.model.data.ModelData

@Mod.EventBusSubscriber(bus = Mod.EventBusSubscriber.Bus.MOD)
object ModEvents {
    var isFullyLoaded = false
        private set

    /**
     * Used by [ClientModEvents.registerItemColors].
     * */
    interface ItemAndTint : Supplier<Item> {
        val tint: MyColor
    }

    @SubscribeEvent @JvmStatic
    fun commonSetupEvent(event: FMLCommonSetupEvent) {
        event.enqueueWork {
            CriteriaTriggers.register(MilestoneTrigger)
        }
    }

    @SubscribeEvent @JvmStatic
    fun loadCompletedEvent(event: FMLLoadCompleteEvent) {
        event.enqueueWork {
            isFullyLoaded = true
            BlockRegistry.finalize()
            PartRegistry.finalize()

            if(ELN2_DEBUG) {
                LOG.warn("ELN2 is running in debug mode, simulation performance will be affected!")
            }
        }
    }

    @SubscribeEvent @JvmStatic
    fun onGatherData(event: GatherDataEvent) {
        val generator = event.generator
        val output = generator.packOutput
        val existingFileHelper = event.existingFileHelper
        val lookupProvider = event.lookupProvider

        generator.addProvider(
            event.includeServer(),
            LootTableProvider(
                output,
                emptySet(), // What?
                listOf(
                    LootTableProvider.SubProviderEntry(
                        ::Eln2BlockSelfDropLootDatagen,
                        LootContextParamSets.BLOCK
                    ),
                    LootTableProvider.SubProviderEntry(
                        ::Eln2BlockOreDropLootDatagen,
                        LootContextParamSets.BLOCK
                    ),
                    LootTableProvider.SubProviderEntry(
                        ::Eln2CropLootDatagen,
                        LootContextParamSets.BLOCK
                    )
                )
            )
        )

        generator.addProvider(
            event.includeServer(),
            Eln2BlockTagsDatagen(output, lookupProvider, existingFileHelper)
        )

        generator.addProvider(
            event.includeServer(),
            Eln2ItemTagsDatagen(output, lookupProvider, existingFileHelper)
        )

        generator.addProvider(
            event.includeClient(),
            Eln2BlockStateProviderDatagen(output, existingFileHelper)
        )

        generator.addProvider(
            event.includeServer(),
            Eln2RecipeProviderDatagen(output)
        )

        generator.addProvider(
            event.includeServer(),
            ForgeAdvancementProvider(output, lookupProvider, existingFileHelper, listOf(Eln2AdvancementDatagen()))
        )

        generator.addProvider(
            event.includeClient(),
            Eln2ItemModelProviderDatagen(output, existingFileHelper)
        )

        generator.addProvider(
            event.includeServer(),
            VehicleColliderProvider(output, existingFileHelper, Eln2Vehicles.COLLIDER_SOURCES)
        )
    }
}

@Mod.EventBusSubscriber(value = [Dist.CLIENT], bus = Mod.EventBusSubscriber.Bus.MOD)
object ClientModEvents {
    @SubscribeEvent @JvmStatic
    fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(
            BlockRegistry.MULTIPART_BLOCK_ENTITY.get(),
            MultipartBlockEntityLevelRendererProvider()
        )

        ContentManager.registerBlockEntityRenderers(event)
    }

    @SubscribeEvent @JvmStatic
    fun addParticlesToBlocksWithoutModel(event: ModelEvent.ModifyBakingResult) {
        val ironModel = event.models[BlockModelShaper.stateToModelLocation(Blocks.IRON_BLOCK.defaultBlockState())]
            ?: return

        val particleModel = SimpleBakedModel(
            emptyList(),
            Direction.entries.associateWith { emptyList() },
            false,
            false,
            false,
            ironModel.getParticleIcon(ModelData.EMPTY),
            ItemTransforms.NO_TRANSFORMS,
            ItemOverrides.EMPTY
        )

        ForgeRegistries.BLOCKS.entries
            .filter { (key, _) -> key.location().namespace == MODID }
            .flatMap { (_, block) -> block.stateDefinition.possibleStates }
            .filter { it.hasBlockEntity() }
            .forEach { state ->
                val location = BlockModelShaper.stateToModelLocation(state)
                val icon = event.models[location]?.getParticleIcon(ModelData.EMPTY)

                if (icon == null || icon.contents().name() == MissingTextureAtlasSprite.getLocation()) {
                    event.models[location] = particleModel
                }
            }
    }

    private fun createTintLookupTable(layers: Set<Pair<Int, MyColor>>) : Int2IntMap {
        val lookupTable = Int2IntOpenHashMap().apply {
            defaultReturnValue(MyColor.WHITE.data)
        }

        layers.forEach { (tintIdx, color) ->
            lookupTable.putUnique(tintIdx, color.data) {
                DEBUGGER_BREAK("Duplicate color layer $tintIdx")
            }
        }

        lookupTable.trim()

        return lookupTable
    }

    @SubscribeEvent @JvmStatic
    fun registerItemColors(event: RegisterColorHandlersEvent.Item) {
        ContentManager.ITEM_TINT_FOR_REGISTRATION.map.forEach { (itemSupplier, layers) ->
            val item = itemSupplier.get()
            val lookupTable = createTintLookupTable(layers)

            event.register({ _, pTintIndex ->
                lookupTable.get(pTintIndex)
            }, item)
        }

        ForgeFluidRegistry.FORGE_FLUID_BUCKETS.entries.forEach { bucketEntry ->
            val item = bucketEntry.get() as BucketItem

            /**
             * Tint Index:
             * - `0` is the bucket
             * - `1` is the fluid
             * */
            event.register({ _, tintIndex ->
                if (tintIndex == 1) {
                    return@register IClientFluidTypeExtensions.of(item.fluid).tintColor
                }

                return@register MyColor.WHITE.data
            }, item)
        }

        Eln2ForgeFluids.FLUID_CONTAINERS.forEach {
            event.register(FluidContainerItem::getItemTint, it.item.get())
        }

        Eln2ForgeFluids.CHEMICAL_BOTTLES_FOR_RESOLVE_AND_DATAGEN.forEach { (_, itemRegistryItem) ->
            val item = itemRegistryItem.bottleItem.get()

            event.register({ _, tintIndex ->
                if(tintIndex == 1) {
                    itemRegistryItem.tintColor.data
                }
                else {
                    MyColor.WHITE.data
                }
            }, item)
        }

        ContentManager.ITEMS_FOR_TINT_ON_LAYER0.forEach { obj ->
            val tint = obj.tint
            val item = obj.get()

            event.register({ _, tintIndex ->
                if(tintIndex == 0) {
                    tint.data
                }
                else {
                    MyColor.WHITE.data
                }
            }, item)
        }
    }

    @SubscribeEvent @JvmStatic
    fun registerBlockColors(event: RegisterColorHandlersEvent.Block) {
        ContentManager.BLOCK_TINT_FOR_REGISTRATION.map.forEach { (blockSupplier, layers) ->
            val block = blockSupplier.get()
            val lookupTable = createTintLookupTable(layers)

            event.register({ _, _, _, pTintIndex ->
                lookupTable.get(pTintIndex)
            }, block)
        }

        event.register(
            { _, level, position, _ -> FractionatorSightGlass.getTint(level, position) },
            Eln2Processing.FRACTIONATING_TRAY_BLOCK.block.get(),
            Eln2Processing.FRACTIONATING_CONDENSER_BLOCK.block.get()
        )

        event.register(
            { _, level, position, _ -> FluidContainerItem.getBlockTint(level, position) },
            *Eln2ForgeFluids.FLUID_CONTAINERS.map { it.block.get() }.toTypedArray()
        )
    }
}

@Mod.EventBusSubscriber(value = [Dist.CLIENT], bus = Mod.EventBusSubscriber.Bus.FORGE)
object ClientForgeEvents {
    @SubscribeEvent @JvmStatic
    fun onComputeCameraAngles(event: ViewportEvent.ComputeCameraAngles) {
        VehicleClient.leanCamera(event)
    }
}

@Mod.EventBusSubscriber(bus = Mod.EventBusSubscriber.Bus.FORGE)
object ForgeEvents {
    // To remove these and add better inst
    private val upsAveragingList = AveragingList(100)
    private val tickTimeAveragingList = AveragingList(100)
    private var lastLog = 0

    // total reset every tick
    private val lastTickStopwatch = Stopwatch()

    val timeSinceLastTick get() = lastTickStopwatch.total

    private fun forEachGraphManager(user: (CellGraphManager) -> Unit) {
        ServerLifecycleHooks.getCurrentServer().allLevels.forEach {
            val graphManager = CellGraphManager.getFor(it)
            user(graphManager)
        }
    }

    @SubscribeEvent @JvmStatic
    fun onAddReloadListeners(event: AddReloadListenerEvent) {
        event.addListener(PhysicalFluidManager)
        event.addListener(FluidTransformationManager)
        event.addListener(FluidFuelManager)
        event.addListener(TreeExtractionManager)
        event.addListener(VehicleColliders)
    }

    @SubscribeEvent @JvmStatic
    fun onFurnaceFuelBurnTime(event: FurnaceFuelBurnTimeEvent) {
        when (event.itemStack.item) {
            Eln2Ingredients.COKE.get() -> event.burnTime = 3200
            Eln2Ingredients.COKE_DUST.get() -> event.burnTime = 3200
        }
    }

    @SubscribeEvent @JvmStatic
    fun onItemTooltip(event: ItemTooltipEvent) {
        val item = event.itemStack.item

        if (item is BucketItem) {
            appendThermalFluidTooltip(item.fluid, event.toolTip)

            if (ForgeRegistries.ITEMS.getKey(item)?.namespace == MODID) {
                event.toolTip.add(Component.translatable("tooltip.eln2.fluid_container.deposit").withStyle(ChatFormatting.GRAY))
        }
    }

        if (item == Items.BUCKET || item == Items.GLASS_BOTTLE) {
            event.toolTip.add(Component.translatable("tooltip.eln2.fluid_container.load").withStyle(ChatFormatting.GRAY))
        }
    }

    @SubscribeEvent @JvmStatic
    fun onCableRightClickBlock(event: PlayerInteractEvent.RightClickBlock) {
        (event.itemStack.item as? GridCableItem)?.onRightClickBlock(event)
        GridCableDyeing.onRightClickBlock(event)
    }

    @SubscribeEvent @JvmStatic
    fun onCableRightClickItem(event: PlayerInteractEvent.RightClickItem) {
        GridCableDyeing.onRightClickItem(event)
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    @JvmStatic
    fun onBucketRightClickBlock(event: PlayerInteractEvent.RightClickBlock) {
        BucketFluidInteraction.onRightClickBlock(event)
    }

    @SubscribeEvent @JvmStatic
    fun onServerAboutToStart(event: ServerAboutToStartEvent) {
        VillageWorkshops.addToVillages(event.server.registryAccess())
    }

    @SubscribeEvent @JvmStatic
    fun onServerStarting(event: ServerStartingEvent) {
        LOG.info("Making ELN2 thread pool")
        SimulationExecutionSubgraph.makePool()
    }

    /**
     * Loads the cell graphs before any chunks are loaded, so a [org.eln2.mc.common.cells.foundation.CellGraphLoadError] stops the server cleanly instead of being thrown from a chunk load.
     * */
    @SubscribeEvent @JvmStatic
    fun onLevelLoad(event: LevelEvent.Load) {
        val level = event.level as? ServerLevel
            ?: return

        CellGraphManager.getFor(level)
    }

    private fun simulationStats() {
        var tickRate = 0.0
        var tickTime = 0.0

        forEachGraphManager {
            tickRate += it.sampleTickRate()
            tickTime += it.totalSpentTime
        }

        upsAveragingList.addSample(tickRate)
        tickTimeAveragingList.addSample(tickTime)

        if(ELN2_LOG_STATS) {
            if (++lastLog == 100) {
                lastLog = 0

                LOG.debug("Simulation rate: ${upsAveragingList.calculate().formatted()} U/S")
                LOG.debug("Simulation time: ${Quantity(tickTimeAveragingList.calculate(), SECOND).classify()}")
            }
        }

        lastTickStopwatch.resetTotal()
    }

    private fun dispatchServerSubscribers(phase: ServerPhase) {
        forEachGraphManager { manager ->
            manager.forEachGraph { graph ->
                graph.serverThreadSubscribers.update(1.0 / 20.0, phase)
            }
        }
    }

    private fun dispatchAllSimulations() {
        forEachGraphManager { manager ->
            manager.forEachGraph { graph ->
                graph.executionGraph.orchestrateFrame()
            }
        }
    }

    private fun awaitAllSimulations() {
        forEachGraphManager { manager ->
            manager.forEachGraph { graph ->
                graph.executionGraph.awaitCompletion()
            }
        }
    }

    private fun advanceServerFrames() {
        forEachGraphManager { manager ->
            manager.forEachGraph { graph ->
                graph.advanceServerFrame()
            }
        }
    }

    /**
     * Orchestrates all per-tick work.
     * The order of the calls is important here.
     * */
    @SubscribeEvent @JvmStatic
    fun onServerTick(event: TickEvent.ServerTickEvent) {
        if(event.phase == TickEvent.Phase.START) {
            Scheduler.onServerTick(event)

            LeadChamberExecutionManager.dispatch()

            // Schedule the simulations after those subscribers ran, so they don't get a torn frame:
            dispatchServerSubscribers(ServerPhase.Start)
            dispatchServerSubscribers(ServerPhase.AfterStart1)
            dispatchServerSubscribers(ServerPhase.AfterStart2)
            dispatchAllSimulations()
        }
        else {
            // Dispatch with high priority:
            Scheduler.onServerTick(event)

            simulationStats()

            // The order of these 3 doesn't matter:
            GhostLightServer.applyChanges()
            ScrewdriverItem.Scroll.tickCooldowns()
            WindSystem.update()

            // Await simulation completion, dispatch those subscribers, clear simulation flags, then flush messages:
            awaitAllSimulations()
            dispatchServerSubscribers(ServerPhase.End)
            dispatchServerSubscribers(ServerPhase.AfterEnd)
            advanceServerFrames()
            BulkMessages.flush()

            FluidPipeNetworkManager.update()
        }
    }

    @SubscribeEvent @JvmStatic
    fun onLevelTick(event: TickEvent.LevelTickEvent) {
        val level = event.level as? ServerLevel
            ?: return

        if (event.phase == TickEvent.Phase.END) {
            GunProjectiles.onLevelTickEnd(level)
        }
    }

    @SubscribeEvent @JvmStatic
    fun onPlayerWatch(event: ChunkWatchEvent.Watch) {
        GhostLightServer.playerWatch(event.level, event.player, event.pos)
        GridConnectionManagerServer.playerWatch(event.level, event.player, event.pos)
    }

    @SubscribeEvent @JvmStatic
    fun onPlayerUnwatch(event: ChunkWatchEvent.UnWatch) {
        GhostLightServer.playerUnwatch(event.level, event.player, event.pos)
        GridConnectionManagerServer.playerUnwatch(event.level, event.player, event.pos)
    }

    @SubscribeEvent @JvmStatic
    fun onServerStopping(event: ServerStoppingEvent) {
        event.server.allLevels.forEach {
            LOG.info("Stopping simulations for $it")
            CellGraphManager.getFor(it).serverStop()
        }

        GhostLightServer.clear()
        WindSystem.clear()

        GridConnectionManagerServer.clear()
        SpecPlacementOverlayServer.clear()

        FluidPipeNetworkManager.clear()
        DrillItem.clearAll()
        FlashlightItem.clearAll()
        MetalDetectorItem.clearAll()
        ExoskeletonItem.clearAll()
        ChargedItem.clearAll()
        GunShooters.clearAll()
        GunProjectiles.clearAll()
    }

    @SubscribeEvent @JvmStatic
    fun onServerStopped(event: ServerStoppedEvent) {
        Scheduler.clear()
        BulkMessages.clear()
        LeadChamberExecutionManager.clear()
        PlayerPowerManager.clearAll()
        ScrewdriverItem.Scroll.clearCooldowns()
    }

    private fun scheduleWorldTrackingEventServer(event: BlockEvent, handler: (ServerLevel, BlockPos) -> Unit) {
        if(event.level.isClientSide || event.isCanceled) {
            return
        }

        schedulePost(0) {
            if(!event.isCanceled) {
                handler(event.level as ServerLevel, event.pos)
            }
        }
    }

    @SubscribeEvent @JvmStatic
    fun onNeighborNotifyEvent(event: BlockEvent.NeighborNotifyEvent) {
        val level = event.level as? ServerLevel ?: return

        if (level.server.isSameThread) {
            GridConnectionManagerServer.handleBlockEvent(level, event.pos)
        }
    }

    @SubscribeEvent @JvmStatic
    fun onBlockBreakEvent(event: BlockEvent.BreakEvent) {
        scheduleWorldTrackingEventServer(event, GhostLightServer::handleBlockEvent)
        scheduleWorldTrackingEventServer(event, WindSystem::handleBlockEvent)
    }

    @SubscribeEvent @JvmStatic
    fun onEntityPlaceEvent(event: BlockEvent.EntityPlaceEvent) { // not called client side? Done for the clients in MixinBlockPlaceContext
        if(event.level is Level && GridCollisions.intersectsPlacementBlock(event.level as Level, event.pos, event.state)) {
            event.isCanceled = true
        }

        scheduleWorldTrackingEventServer(event, GhostLightServer::handleBlockEvent)
        scheduleWorldTrackingEventServer(event, WindSystem::handleBlockEvent)
    }

    @SubscribeEvent @JvmStatic
    fun onClientLevelClosed(event: LevelEvent.Unload) {
        if(event.level.isClientSide) {
            GhostLightHackClient.clear()
            GridConnectionManagerClient.clear()
            DebugVisualizer.clear()
            DrillPowerMessage.reset()
            FlashlightPowerMessage.reset()
            FlashlightItem.clearClient()
            MinersHelmetItem.clearClient()
            MinersCompassNeedle.clear()
            GunClient.clear()
            GunEffects.clear()
            DynamicLightManager.clear()
            OscilloscopeCopyManager.clear()
        }
    }

    @SubscribeEvent @JvmStatic
    fun onPlayerTick(event: TickEvent.PlayerTickEvent) {
        if (event.phase != TickEvent.Phase.END) {
            return
        }

        if (!event.player.level().isClientSide) {
            val player = event.player as? ServerPlayer ?: return

            PlayerPowerManager.tick(player)

            DrillItem.onPlayerTickEnd(player)
            FlashlightItem.onPlayerTickEnd(player)
            MetalDetectorItem.onPlayerTickEnd(player)
            ExoskeletonItem.onPlayerTickEnd(player)
            MinersHelmetItem.onPlayerTickEnd(player)
            ChargedItem.onPlayerTickEnd(player)
            GunShooters.onPlayerTickEnd(player)
        }
    }

    @SubscribeEvent @JvmStatic
    fun onLivingJump(event: LivingEvent.LivingJumpEvent) {
        ExoskeletonItem.onLivingJump(event)
    }

    @SubscribeEvent @JvmStatic
    fun onLivingFall(event: LivingFallEvent) {
        ExoskeletonItem.onLivingFall(event)
    }

    @SubscribeEvent @JvmStatic
    fun onLivingBreathe(event: LivingBreatheEvent) {
        OxygenTankItem.onLivingBreathe(event)
    }

    @SubscribeEvent @JvmStatic
    fun onBreakSpeed(event: PlayerEvent.BreakSpeed) {
        DrillItem.onBreakSpeed(event)
    }

    @SubscribeEvent @JvmStatic
    fun onLeftClickBlock(event: PlayerInteractEvent.LeftClickBlock) {
        DrillItem.onLeftClickBlock(event)
    }

    @SubscribeEvent @JvmStatic
    fun onBlockBreak(event: BlockEvent.BreakEvent) {
        if (!event.level.isClientSide) {
            DrillItem.onBlockBreak(event)
        }
    }

    @SubscribeEvent @JvmStatic
    fun onPlayerLoggedIn(event: PlayerEvent.PlayerLoggedInEvent) {
        if (!event.entity.level().isClientSide) {
            val player = event.entity as? ServerPlayer ?: return
            PlayerPowerManager.clear(player)
            DrillItem.clearPlayer(player.uuid)
            FlashlightItem.clearPlayer(player.uuid)
            MetalDetectorItem.clearPlayer(player.uuid)
            ExoskeletonItem.clearPlayer(player.uuid)
            ChargedItem.clearPlayer(player.uuid)
            GunShooters.clearPlayer(player.uuid)
        }
    }

    @SubscribeEvent @JvmStatic
    fun onPlayerLoggedOut(event: PlayerEvent.PlayerLoggedOutEvent) {
        if (!event.entity.level().isClientSide) {
            val player = event.entity as? ServerPlayer ?: return
            UnitPreferences.clearPlayer(player.uuid)
            PlayerPowerManager.clear(player)
            DrillItem.clearPlayer(player.uuid)
            FlashlightItem.clearPlayer(player.uuid)
            MetalDetectorItem.clearPlayer(player.uuid)
            ExoskeletonItem.clearPlayer(player.uuid)
            ChargedItem.clearPlayer(player.uuid)
            GunShooters.clearPlayer(player.uuid)
        }
    }

    @SubscribeEvent @JvmStatic
    fun onPlayerRespawn(event: PlayerEvent.PlayerRespawnEvent) {
        if (!event.entity.level().isClientSide) {
            val player = event.entity as? ServerPlayer ?: return
            PlayerPowerManager.clear(player)
            DrillItem.clearPlayer(player.uuid)
            FlashlightItem.clearPlayer(player.uuid)
            MetalDetectorItem.clearPlayer(player.uuid)
            ExoskeletonItem.clearPlayer(player.uuid)
            ChargedItem.clearPlayer(player.uuid)
            GunShooters.clearPlayer(player.uuid)
            Networking.send(DrillPowerMessage(0.0f), player)
        }
    }

    @SubscribeEvent @JvmStatic
    fun onPlayerClone(event: PlayerEvent.Clone) {
        if (!event.entity.level().isClientSide) {
            val player = event.entity as? ServerPlayer ?: return
            PlayerPowerManager.clear(player)
            DrillItem.clearPlayer(player.uuid)
            FlashlightItem.clearPlayer(player.uuid)
            MetalDetectorItem.clearPlayer(player.uuid)
            ExoskeletonItem.clearPlayer(player.uuid)
            ChargedItem.clearPlayer(player.uuid)
            GunShooters.clearPlayer(player.uuid)
            Networking.send(DrillPowerMessage(0.0f), player)
        }
    }

    @SubscribeEvent @JvmStatic
    fun onPlayerChangedDimension(event: PlayerEvent.PlayerChangedDimensionEvent) {
        if (!event.entity.level().isClientSide) {
            val player = event.entity as? ServerPlayer ?: return
            PlayerPowerManager.clear(player)
            DrillItem.clearPlayer(player.uuid)
            FlashlightItem.clearPlayer(player.uuid)
            MetalDetectorItem.clearPlayer(player.uuid)
            ExoskeletonItem.clearPlayer(player.uuid)
            ChargedItem.clearPlayer(player.uuid)
            GunShooters.clearPlayer(player.uuid)
            Networking.send(DrillPowerMessage(0.0f), player)
        }
    }
}
