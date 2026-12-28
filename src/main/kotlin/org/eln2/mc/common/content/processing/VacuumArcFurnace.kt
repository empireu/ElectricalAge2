package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.core.BlockPos
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.level.block.state.BlockState
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.content.modules.Eln2Metallurgy
import kotlin.random.Random

class VacuumArcFurnaceBlock : HeatedReactionMachineBlock(11) {
    override val machine get() = Eln2Metallurgy.VACUUM_ARC_FURNACE

    override fun getCellProvider() = Eln2Metallurgy.VACUUM_ARC_FURNACE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = VacuumArcFurnaceBlockEntity(pPos, pState)
}

class VacuumArcFurnaceBlockEntity(pos: BlockPos, state: BlockState) :
    HeatedReactionMachineBlockEntity<VacuumArcFurnaceBlockEntity>(
        pos,
        state,
        Eln2Metallurgy.VACUUM_ARC_FURNACE_BLOCK_ENTITY.get(),
        Eln2Metallurgy.VACUUM_ARC_FURNACE
    )
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Metallurgy.VACUUM_ARC_FURNACE_DELEGATE_MAP.value

    @ClientOnly
    override val soundEvent: SoundEvent get() = Eln2Metallurgy.VACUUM_ARC_FURNACE_SOUND.get()
}

class VacuumArcFurnaceBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: VacuumArcFurnaceBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<VacuumArcFurnaceBlockEntity>(ctx, blockEntity, partialTick) {
    private val ram = createInstance(FlwModels.VACUUM_ARC_FURNACE_RAM)
    private val electrode = createInstance(FlwModels.VACUUM_ARC_FURNACE_ELECTRODE)
    private val pool = createEffect(ctx, FlwModels.VACUUM_ARC_FURNACE_POOL_GLOW, FlwMaterials.GLOWING)
    private val arc = createEffect(ctx, FlwModels.VACUUM_ARC_FURNACE_ARC, FlwMaterials.GLOWING)
    private val tubes = createEffect(ctx, FlwModels.VACUUM_ARC_FURNACE_TUBE_GLOW, FlwMaterials.GLOWING)
    private val glass = createEffect(
        ctx, FlwModels.VACUUM_ARC_FURNACE_GLASS, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT
    )
    private val travel = FramerateIndependentSmoother1d(RAM_SMOOTHING)

    init {
        createInstance(FlwModels.VACUUM_ARC_FURNACE_BODY).toChamberFrame().setChanged()
        glass.toChamberFrame().setChanged()
        tubes.toChamberFrame()
        pose()
    }

    private fun TransformedInstance.toChamberFrame() = this.toMachineFrame().translate(0.0, 1.0, 0.0)

    override fun pose() {
        val state = blockEntity.state

        travel.update(state.progress)
        tubes.glowLikeTubes(state.temperature > WARM_TEMPERATURE).setChanged()
        ram.toChamberFrame().translate(0.0, -RAM_TRAVEL * travel.value, 0.0).setChanged()

        if (state.hasCharge) {
            electrode.toChamberFrame().translate(0.0, -RAM_TRAVEL * travel.value, 0.0).setChanged()
        }
        else {
            electrode.setZeroTransform().setChanged()
        }

        if (state.temperature > GLOWING_TEMPERATURE) {
            val glow = HeatGlow.evaluate(state.temperature)

            pool.toChamberFrame()
            pool.color(glow.x.toInt(), glow.y.toInt(), glow.z.toInt(), 0xFF).setChanged()
        }
        else {
            pool.setZeroTransform().setChanged()
        }

        // The arc burns as soon as the furnace heats its charge:
        if (state.hasCharge && state.temperature > WARM_TEMPERATURE) {
            val brightness = 0.7 + 0.3 * Random.nextDouble()

            arc.toChamberFrame()
            arc.color(
                (200 * brightness).toInt(), (214 * brightness).toInt(), (255 * brightness).toInt(), 0xFF
            ).setChanged()
        }
        else {
            arc.setZeroTransform().setChanged()
        }
    }

    override fun _delete() {
        super._delete()
        listOf(pool, arc, tubes, glass).forEach { it.delete() }
    }

    companion object {
        private const val WARM_TEMPERATURE = 320.0
        private const val GLOWING_TEMPERATURE = 750.0
        private const val RAM_SMOOTHING = 1.0
        private const val RAM_TRAVEL = 6.0 / 16.0
    }
}
