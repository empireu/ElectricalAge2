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
import org.eln2.mc.common.worldgen.FeatureRegistry.feature
import org.eln2.mc.directionPoleMapPlanar
import org.eln2.mc.mathematics.Base6Direction3d

object Eln2Petroleum : ContentModule() {
    //#region Deposits

    val OIL_BEARING_ROCK = blockAndItem<Block>("oil_bearing_rock") { OilBearingRockBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_PICKAXE)

    val OIL_SEEP = blockAndItem<Block>("oil_seep") { OilSeepBlock() }
        .withTagDatagen(BlockTags.MINEABLE_WITH_SHOVEL)
        .withSelfDrop()

    val OIL_DEPOSIT_FEATURE = feature("oil_deposit", ::OilDepositFeature)

    //#endregion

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
        tankCapacity = 4000.0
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

    override fun registerBlockEntityVisualizers() {
        VisualizerRegistry.setVisualizer(
            PUMPJACK_BLOCK_ENTITY.get(),
            SimpleBlockEntityVisualizer(::PumpjackBlockEntityVisual) { true }
        )
    }

    override fun registerBlockEntityRenderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(PUMPJACK_BLOCK_ENTITY.get(), DummyBlockEntityRendererProvider())
    }
}
