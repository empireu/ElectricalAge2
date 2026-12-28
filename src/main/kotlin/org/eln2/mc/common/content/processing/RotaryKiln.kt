package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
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
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import org.ageseries.libage.data.*
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.extensions.constructMenuHelper2
import org.eln2.mc.mathematics.Base6Direction3dMask
import org.joml.Quaternionf

//#region Block

class RotaryKilnBlock : LitCellMachineBlock<ShaftDrivenReactionCell>(10) {
    override val pipelikeMask get() = Base6Direction3dMask.BACK

    override fun getCellProvider() = Eln2Chemistry.ROTARY_KILN_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = RotaryKilnBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "sides").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.rotary_kiln.$it").withStyle(ChatFormatting.GRAY))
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
    ): InteractionResult = pLevel.constructMenuHelper2<RotaryKilnBlockEntity>(
        pPos,
        pPlayer,
        Component.translatable("block.$MODID.rotary_kiln"),
        ::RotaryKilnMenu
    )
}

class RotaryKilnBlockEntity(pos: BlockPos, state: BlockState) :
    ShaftDrivenReactionBlockEntity(
        pos,
        state,
        Eln2Chemistry.ROTARY_KILN_BLOCK_ENTITY.get(),
        Eln2Chemistry.ROTARY_KILN_OPTIONS,
        Eln2Chemistry.CALCINING_RECIPE
    ),
    BigBlockRepresentativeBlockEntity<RotaryKilnBlockEntity>
{
    private val fluidLazy = LazyOptional.of { tanks.pipeHandler }

    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Chemistry.ROTARY_KILN_DELEGATE_MAP.value

    override val load: Double
        get() = if (inventory.input.isEmpty) {
            EMPTY_LOAD
        }
        else {
            1.0
        }

    @ClientOnly
    override val soundEvent: SoundEvent get() = Eln2Chemistry.ROTARY_KILN_SOUND.get()

    @ClientOnly
    override val soundInfo: SoundInfo
        get() = if (this.state.drive < MIN_AUDIBLE_DRIVE) {
            SoundInfo.QUIET
        }
        else {
            SoundInfo(pitch = 0.7 + 0.3 * this.state.drive, volume = 0.3 + 0.6 * this.state.drive)
        }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.FLUID_HANDLER) {
            fluidLazy.cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fluidLazy.invalidate()
    }

    @ServerOnly
    override fun onUpdated() {
        val isLit = !cell.temperature > GLOWING_TEMPERATURE

        if (blockState.getValue(BlockStateProperties.LIT) != isLit) {
            level!!.setBlockAndUpdate(blockPos, blockState.setValue(BlockStateProperties.LIT, isLit))
        }
    }

    @ServerOnly
    override fun onDestroyed() {
        super.onDestroyed()
        destroyDelegates()
    }

    @ClientOnly
    override fun clientTick() {
        super.clientTick()

        if (this.state.isReacting && level!!.random.nextInt(SMOKE_INTERVAL) == 0) {
            emitSmoke()
        }
    }

    @ClientOnly
    private fun emitSmoke() {
        val position = Vec3.atBottomCenterOf(blockPos)
            .add(0.0, CHIMNEY_HEIGHT, 0.0)
            .add(Vec3.atLowerCornerOf(facing.normal).scale(CHIMNEY_DISTANCE))
            .add(Vec3.atLowerCornerOf(facing.clockWise.normal).scale(CHIMNEY_OFFSET))

        level!!.addParticle(
            ParticleTypes.CAMPFIRE_COSY_SMOKE,
            position.x, position.y, position.z,
            0.0, 0.05, 0.0
        )
    }

    companion object {
        private const val EMPTY_LOAD = 0.4
        private const val MIN_AUDIBLE_DRIVE = 0.03
        private const val GLOWING_TEMPERATURE = 850.0
        private const val SMOKE_INTERVAL = 5
        private const val CHIMNEY_HEIGHT = 2.05
        private const val CHIMNEY_DISTANCE = 2.02
        private const val CHIMNEY_OFFSET = 0.19
    }
}

//#endregion

//#region Menu

class RotaryKilnMenu(
    pContainerId: Int,
    playerInventory: Inventory,
    inventory: ReactionInventory,
    data: ReactionMenuData,
    val access: ContainerLevelAccess
) : ReactionMenu(Eln2Chemistry.ROTARY_KILN_MENU.get(), pContainerId, playerInventory, inventory, data) {
    @ServerOnly
    constructor(entity: RotaryKilnBlockEntity, id: Int, playerInventory: Inventory) : this(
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
            ReactionProcess.recipes(playerInventory.player.level(), Eln2Chemistry.CALCINING_RECIPE)
        }) { },
        ReactionMenuData(),
        ContainerLevelAccess.NULL
    )

    override fun stillValid(pPlayer: Player) = stillValid(access, pPlayer, Eln2Chemistry.ROTARY_KILN_BLOCK.get())
}

fun rotaryKilnScreen(menu: RotaryKilnMenu, playerInventory: Inventory, title: Component) = ShaftDrivenReactionScreen(
    menu,
    playerInventory,
    title,
    ReactionScreenOptions(
        texture = resource("textures/gui/container/stirred_reactor.png"),
        tankCapacity = Eln2Chemistry.ROTARY_KILN_OPTIONS.tankCapacity,
        maxTemperature = 1673.15,
        driveColor = 0xFF7FB3D1.toInt()
    ),
    Eln2Chemistry.ROTARY_KILN_OPTIONS
)

//#endregion

//#region Visual

class RotaryKilnBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: RotaryKilnBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<RotaryKilnBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)
    private val drum = createInstance(FlwModels.ROTARY_KILN_DRUM)
    private val drive = createInstance(FlwModels.ROTARY_KILN_DRIVE)
    private val mouth = createEffect(ctx, FlwModels.ROTARY_KILN_MOUTH, FlwMaterials.GLOWING)
    private val window = createEffect(ctx, FlwModels.ROTARY_KILN_WINDOW, FlwMaterials.CUTOUT_TRANSLUCENT_SMOOTH_LIT)

    private val rollers = ROLLER_DISTANCES.flatMap { z ->
        listOf(-ROLLER_OFFSET, ROLLER_OFFSET).map { x ->
            Roller(x, z, createInstance(FlwModels.ROTARY_KILN_ROLLER))
        }
    }

    init {
        createInstance(FlwModels.ROTARY_KILN_BODY).toKilnFrame().setChanged()
        window.toKilnFrame().setChanged()
        pose()
    }

    private fun TransformedInstance.toKilnFrame() = this.toMachineFrame().translate(0.0, 0.0, -1.0)

    private fun TransformedInstance.turn(height: Double, angle: Double) = this
        .translate(0.5, height, 0.0)
        .rotate(Quaternionf().rotationZ(angle.toFloat()))
        .translate(-0.5, -height, 0.0)

    override fun pose() {
        val angle = -rotation.update()
        val glow = HeatGlow.evaluate(blockEntity.state.temperature)

        drive.toKilnFrame()
        drive.turn(SHAFT_HEIGHT, angle).setChanged()

        drum.toKilnFrame()
        drum.turn(DRUM_HEIGHT, -angle * DRUM_RATIO).setChanged()

        mouth.toKilnFrame()
        mouth.turn(DRUM_HEIGHT, -angle * DRUM_RATIO)
        mouth.color(glow.x.toInt(), glow.y.toInt(), glow.z.toInt(), 0xFF).setChanged()

        rollers.forEach {
            it.instance.toKilnFrame().translate(it.x, ROLLER_HEIGHT - 0.5, it.z)
            it.instance.turn(0.5, angle * ROLLER_RATIO).setChanged()
        }
    }

    override fun _delete() {
        super._delete()
        mouth.delete()
        window.delete()
    }

    private class Roller(val x: Double, val z: Double, val instance: TransformedInstance)

    companion object {
        private const val SHAFT_HEIGHT = 8.0 / 16.0
        private const val DRUM_HEIGHT = 18.0 / 16.0
        private const val ROLLER_HEIGHT = 10.8 / 16.0
        private const val ROLLER_OFFSET = 5.2 / 16.0
        private val ROLLER_DISTANCES = listOf(-6.6 / 16.0, 0.0)

        // The pinion turns the gear, and the drum turns the rollers:
        private const val DRUM_RATIO = 2.1 / 7.9
        private const val ROLLER_RATIO = DRUM_RATIO * 7.2 / 1.7
    }
}

//#endregion
