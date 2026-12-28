package org.eln2.mc.common.content.modules

import dev.engine_room.flywheel.api.visualization.VisualizerRegistry
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraftforge.client.event.EntityRenderersEvent
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.DummyBlockEntityRendererProvider
import org.eln2.mc.common.blocks.BlockRegistry.blockAndItem
import org.eln2.mc.common.blocks.BlockRegistry.blockEntityOnly
import org.eln2.mc.common.cells.CellRegistry.cellMemoize
import org.eln2.mc.common.cells.foundation.CellFactory
import org.eln2.mc.common.content.fluid.*
import org.eln2.mc.common.content.modules.ContentManager.withSelfDrop
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.monopolarMapPlanar

object Eln2FlowControl : ContentModule() {
    val SIGNAL_VALVE_CELL = cellMemoize("signal_valve") {
        val inputMap = monopolarMapPlanar(Base6Direction3d.Front + Base6Direction3d.Back)

        CellFactory {
            SignalValveCell(it, inputMap)
        }
    }

    val SIGNAL_VALVE_BLOCK = blockAndItem("signal_valve", ::SignalValveBlock).withSelfDrop()

    val SIGNAL_VALVE_BLOCK_ENTITY = blockEntityOnly("signal_valve", SIGNAL_VALVE_BLOCK, ::SignalValveBlockEntity)

    val FLOW_METER_CELL = cellMemoize("flow_meter") {
        val outputMap = monopolarMapPlanar(Base6Direction3d.Front + Base6Direction3d.Back)

        CellFactory {
            FlowMeterCell(it, outputMap)
        }
    }

    val FLOW_METER_BLOCK = blockAndItem("flow_meter", ::FlowMeterBlock).withSelfDrop()

    val FLOW_METER_BLOCK_ENTITY = blockEntityOnly("flow_meter", FLOW_METER_BLOCK, ::FlowMeterBlockEntity)

    val FLOW_CONTROLLER_CELL = cellMemoize("flow_controller") {
        val inputMap = monopolarMapPlanar(Base6Direction3d.Back)
        val outputMap = monopolarMapPlanar(Base6Direction3d.Front)

        CellFactory {
            FlowControllerCell(it, inputMap, outputMap)
        }
    }

    val FLOW_CONTROLLER_BLOCK = blockAndItem("flow_controller", ::FlowControllerBlock).withSelfDrop()

    val FLOW_CONTROLLER_BLOCK_ENTITY =
        blockEntityOnly("flow_controller", FLOW_CONTROLLER_BLOCK, ::FlowControllerBlockEntity)

    private val deviceModels by lazy {
        mapOf(
            SIGNAL_VALVE_BLOCK_ENTITY to FlowDeviceModels(
                FlwModels.SIGNAL_VALVE_BODY,
                stem = FlwModels.SIGNAL_VALVE_STEM
            ),
            FLOW_METER_BLOCK_ENTITY to FlowDeviceModels(
                FlwModels.FLOW_METER_BODY,
                needle = FlwModels.FLOW_METER_NEEDLE
            ),
            FLOW_CONTROLLER_BLOCK_ENTITY to FlowDeviceModels(
                FlwModels.FLOW_CONTROLLER_BODY,
                needle = FlwModels.FLOW_CONTROLLER_NEEDLE,
                stem = FlwModels.FLOW_CONTROLLER_STEM,
                pivotX = 4.5
            )
        )
    }

    override fun registerBlockEntityVisualizers() {
        deviceModels.forEach { (type, models) ->
            VisualizerRegistry.setVisualizer(
                type.get(),
                SimpleBlockEntityVisualizer({ context, blockEntity, partialTick ->
                    FlowDeviceVisual(context, blockEntity, partialTick, models)
                }) { true }
            )
        }
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        deviceModels.keys.forEach {
            event.registerBlockEntityRenderer(it.get(), DummyBlockEntityRendererProvider())
        }
    }
}
