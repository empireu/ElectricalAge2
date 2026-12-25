package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import kotlin.math.sin
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.chat.Component
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.client.render.foundation.addScaledParticle
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.extensions.constructMenuHelper2

//#region Block

class ControlledAtmosphereFurnaceBlock : HeatedReactionBlock(9) {
    override fun getCellProvider() = Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) =
        ControlledAtmosphereFurnaceBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "sides").forEach {
            pTooltip.add(
                Component.translatable("tooltip.$MODID.controlled_atmosphere_furnace.$it")
                    .withStyle(ChatFormatting.GRAY)
            )
        }
    }

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult = pLevel.constructMenuHelper2<ControlledAtmosphereFurnaceBlockEntity>(
        pPos,
        pPlayer,
        Component.translatable("block.$MODID.controlled_atmosphere_furnace"),
        ::ControlledAtmosphereFurnaceMenu
    )
}

class ControlledAtmosphereFurnaceBlockEntity(pos: BlockPos, state: BlockState) : HeatedReactionBlockEntity(
    pos,
    state,
    Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_BLOCK_ENTITY.get(),
    Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_OPTIONS,
    Eln2Processing.GAS_TREATING_RECIPE
) {
    @ClientOnly
    override val soundEvent: SoundEvent get() = Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_SOUND.get()

    @ClientOnly
    override fun clientTick() {
        super.clientTick()

        if (state.isBurningOff) {
            emitFlame()
        }
    }

    @ClientOnly
    private fun emitFlame() {
        val random = level!!.random

        if (random.nextInt(3) != 0) {
            return
        }

        val position = Vec3.atBottomCenterOf(blockPos)
            .add(0.0, BURNER_HEIGHT, 0.0)
            .add(Vec3.atLowerCornerOf(facing.clockWise.normal).scale(BURNER_DISTANCE))

        addScaledParticle(ParticleTypes.SMALL_FLAME, position, Vec3(0.0, 0.012, 0.0), FLAME_SCALE)
    }

    companion object {
        private const val BURNER_HEIGHT = 15.6 / 16.0
        private const val BURNER_DISTANCE = 6.9 / 16.0
        private const val FLAME_SCALE = 0.6f
    }
}

//#endregion

//#region Menu

class ControlledAtmosphereFurnaceMenu(
    pContainerId: Int,
    playerInventory: Inventory,
    inventory: ReactionInventory,
    data: ReactionMenuData,
    val access: ContainerLevelAccess
) : ReactionMenu(
    Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_MENU.get(),
    pContainerId,
    playerInventory,
    inventory,
    data
) {
    @ServerOnly
    constructor(entity: ControlledAtmosphereFurnaceBlockEntity, id: Int, playerInventory: Inventory) : this(
        id,
        playerInventory,
        entity.inventory,
        entity.menuData,
        ContainerLevelAccess.create(entity.level!!, entity.blockPos)
    )

    constructor(pContainerId: Int, playerInventory: Inventory) : this(
        pContainerId,
        playerInventory,
        ReactionInventory({
            HeatedReactionBlockEntity.recipes(playerInventory.player.level(), Eln2Processing.GAS_TREATING_RECIPE)
        }) { },
        ReactionMenuData(),
        ContainerLevelAccess.NULL
    )

    override fun stillValid(pPlayer: Player) =
        stillValid(access, pPlayer, Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_BLOCK.block.get())
}

fun controlledAtmosphereFurnaceScreen(
    menu: ControlledAtmosphereFurnaceMenu,
    playerInventory: Inventory,
    title: Component
) = HeatedReactionScreen(
    menu,
    playerInventory,
    title,
    ReactionScreenOptions(
        texture = resource("textures/gui/container/stirred_reactor.png"),
        tankCapacity = Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_OPTIONS.tankCapacity,
        maxTemperature = 1673.15,
        driveColor = 0xFFFFC04A.toInt()
    ),
    Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_OPTIONS.heater.load.ratedPower
)

//#endregion

//#region Visual

class ControlledAtmosphereFurnaceBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: ControlledAtmosphereFurnaceBlockEntity,
    partialTick: Float
) : AnimatedMachineVisual<ControlledAtmosphereFurnaceBlockEntity>(ctx, blockEntity, partialTick) {
    private val charge = createInstance(FlwModels.CONTROLLED_ATMOSPHERE_FURNACE_CHARGE)

    private val floats = List(FLOAT_COUNT) {
        createInstance(FlwModels.CONTROLLED_ATMOSPHERE_FURNACE_FLOAT)
    }

    private val tube = ctx.instancerProvider()
        .instancer(
            InstanceTypes.TRANSFORMED,
            PartialModelHelper.applyMaterial(FlwModels.CONTROLLED_ATMOSPHERE_FURNACE_TUBE, FlwMaterials.GLOWING)
        )
        .createInstance()

    private var lift = 0.0

    override val facing: Direction
        get() = blockEntity.facing

    init {
        createInstance(FlwModels.CONTROLLED_ATMOSPHERE_FURNACE_BODY).toMachineFrame().setChanged()
        pose()
    }

    override fun spannedSections(): LongSet {
        val result = LongOpenHashSet()

        result.add(SectionPos.asLong(pos))

        Direction.entries.forEach {
            result.add(SectionPos.asLong(pos.relative(it)))
        }

        return result
    }

    override fun pose() {
        val state = blockEntity.state
        val glow = HeatGlow.evaluate(state.temperature)

        tube.toMachineFrame()
        tube.color(glow.x.toInt(), glow.y.toInt(), glow.z.toInt(), 0xFF).setChanged()

        if (state.hasCharge) {
            charge.toMachineFrame().setChanged()
        }
        else {
            charge.setZeroTransform().setChanged()
        }

        poseFloats(state.isReacting)
    }

    private fun poseFloats(isFlowing: Boolean) {
        val target = if (isFlowing) {
            FLOAT_LIFT
        }
        else {
            0.0
        }

        lift += (target - lift) * FLOAT_RESPONSE

        val time = (level.gameTime % FLOAT_PERIOD).toDouble()

        floats.forEachIndexed { index, float ->
            val wobble = FLOAT_WOBBLE * lift / FLOAT_LIFT * sin(time * (0.7 + 0.3 * index))

            float.toMachineFrame()
                .translate(0.0, lift * (1.0 - 0.3 * index) + wobble, index * FLOAT_SPACING)
                .setChanged()
        }
    }

    override fun _delete() {
        super._delete()
        tube.delete()
    }

    companion object {
        private const val FLOAT_COUNT = 2
        private const val FLOAT_LIFT = 2.6 / 16.0
        private const val FLOAT_WOBBLE = 0.12 / 16.0
        private const val FLOAT_SPACING = 2.4 / 16.0
        private const val FLOAT_RESPONSE = 0.08
        private const val FLOAT_PERIOD = 24000L
    }
}

//#endregion
