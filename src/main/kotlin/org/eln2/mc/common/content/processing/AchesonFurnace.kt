package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.core.BlockPos
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.content.modules.Eln2Chemistry

class AchesonFurnaceBlock : HeatedReactionMachineBlock(9) {
    override val machine get() = Eln2Chemistry.ACHESON_FURNACE

    override fun getCellProvider() = Eln2Chemistry.ACHESON_FURNACE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = AchesonFurnaceBlockEntity(pPos, pState)
}

class AchesonFurnaceBlockEntity(pos: BlockPos, state: BlockState) :
    HeatedReactionMachineBlockEntity<AchesonFurnaceBlockEntity>(
        pos,
        state,
        Eln2Chemistry.ACHESON_FURNACE_BLOCK_ENTITY.get(),
        Eln2Chemistry.ACHESON_FURNACE
    )
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Chemistry.ACHESON_FURNACE_DELEGATE_MAP.value

    @ClientOnly
    override val soundEvent: SoundEvent get() = Eln2Chemistry.ACHESON_FURNACE_SOUND.get()
}

class AchesonFurnaceBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: AchesonFurnaceBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<AchesonFurnaceBlockEntity>(ctx, blockEntity, partialTick) {
    private val charge = createInstance(FlwModels.ACHESON_FURNACE_CHARGE)
    private val chargeGlow = createEffect(ctx, FlwModels.ACHESON_FURNACE_CHARGE_GLOW, FlwMaterials.GLOWING)
    private val coreGlow = createEffect(ctx, FlwModels.ACHESON_FURNACE_CORE_GLOW, FlwMaterials.GLOWING)
    private val tubes = createEffect(ctx, FlwModels.ACHESON_FURNACE_TUBE_GLOW, FlwMaterials.GLOWING)
    private val glass = createEffect(ctx, FlwModels.ACHESON_FURNACE_GLASS, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT)
    private val flames = MachineFlames(ctx, FLAMES)

    init {
        createInstance(FlwModels.ACHESON_FURNACE_BODY).toTroughFrame().setChanged()
        glass.toTroughFrame().setChanged()
        coreGlow.toTroughFrame()
        tubes.toTroughFrame()
        pose()
    }

    private fun TransformedInstance.toTroughFrame() = this.toMachineFrame().translate(0.0, 0.0, -1.0)

    override fun pose() {
        val state = blockEntity.state
        val glow = HeatGlow.evaluate(state.temperature)

        tubes.glowLikeTubes(state.temperature > WARM_TEMPERATURE).setChanged()
        coreGlow.color(glow.x.toInt(), glow.y.toInt(), glow.z.toInt(), 0xFF).setChanged()

        if (state.hasCharge) {
            charge.toTroughFrame().setChanged()
            chargeGlow.toTroughFrame()
            chargeGlow.color(glow.x.toInt(), glow.y.toInt(), glow.z.toInt(), 0xFF).setChanged()
        }
        else {
            charge.setZeroTransform().setChanged()
            chargeGlow.setZeroTransform().setChanged()
        }

        flames.pose(level, state.isReacting) { it.toTroughFrame() }
    }

    override fun _delete() {
        super._delete()
        flames.delete()
        listOf(chargeGlow, coreGlow, tubes, glass).forEach { it.delete() }
    }

    companion object {
        private const val WARM_TEMPERATURE = 320.0

        private val FLAMES = listOf(
            Vec3(-4.0, 15.7, 0.0), Vec3(2.0, 15.7, 0.4), Vec3(8.6, 15.7, -1.4), Vec3(15.0, 15.7, 1.0),
            Vec3(20.6, 15.7, 0.8), Vec3(-6.4, 13.3, 7.8), Vec3(5.2, 13.3, 7.9), Vec3(18.2, 13.3, 7.7),
            Vec3(-2.4, 13.3, -7.8), Vec3(10.8, 13.3, -7.9), Vec3(23.0, 13.3, -7.7)
        )
    }
}
