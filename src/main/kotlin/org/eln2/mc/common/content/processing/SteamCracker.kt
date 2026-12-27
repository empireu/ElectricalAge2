package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidUtil
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.map
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.client.render.foundation.addScaledParticle
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.ThermalWireObject
import org.eln2.mc.common.content.fluid.PlayerFluidHandlerProvider
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList

//#region Model

data class SteamCrackerOptions(
    val coil: ThermalMassDefinition,
    val leakage: ConnectionParameters,
    val breakdownTemperature: Quantity<Temperature>,
    val tankCapacity: Double
)

enum class SteamCrackerStatus(val translationKey: String) {
    NoFeed("no_feed"),
    OutputFull("output_full"),
    TooCold("too_cold"),
    TooHot("too_hot"),
    Cracking("cracking");

    val component: Component get() = Component.translatable("waila.$MODID.steam_cracker_status.$translationKey")
}

data class SteamCrackerState(val temperature: Double, val isCracking: Boolean) {
    companion object {
        val COLD = SteamCrackerState(0.0, false)

        fun serialize(state: SteamCrackerState, buffer: FriendlyByteBuf) {
            buffer.writeFloat(state.temperature.toFloat())
            buffer.writeBoolean(state.isCracking)
        }

        fun deserialize(buffer: FriendlyByteBuf) = SteamCrackerState(buffer.readFloat().toDouble(), buffer.readBoolean())
    }
}

//#endregion

//#region Cell

class SteamCrackerCell(
    ci: CellCreateInfo,
    override val thermalMap: MonopoleMap,
    val options: SteamCrackerOptions
) : Cell(ci), SidedThermalMonoMapped<SteamCrackerCell> {
    override val thermalSize: ThermalSize
        get() = ThermalSize.Any

    @SimObject
    val thermal = ThermalWireObject(this, options.coil(), options.leakage)

    @Behavior
    val breakdown = ThermalBreakdownBehavior.create(
        options.breakdownTemperature, this, thermal.thermalBody::temperature
    )

    @CrossThreadAccess @Volatile
    var reactionPower = Quantity<Power>(0.0)

    val temperature get() = thermal.thermalBody.temperature

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        thermal.thermalBody.energy = Quantity(!thermal.thermalBody.energy + !reactionPower * dt)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? SteamCrackerBlockEntity)?.update(dt)
    }
}

//#endregion

//#region Block

class SteamCrackerBlock : UprightHorizontalDirectionCellBlock<SteamCrackerCell>() {
    override fun getCellProvider() = Eln2Processing.STEAM_CRACKER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = SteamCrackerBlockEntity(pPos, pState)

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (!pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { _, _, _, blockEntity ->
            (blockEntity as? SteamCrackerBlockEntity)?.clientTick()
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "feed", "products").forEach {
            pTooltip.add(Component.translatable("tooltip.$MODID.steam_cracker.$it").withStyle(ChatFormatting.GRAY))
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
    ): InteractionResult {
        val cracker = pLevel.getBlockEntity(pPos) as? SteamCrackerBlockEntity
            ?: return InteractionResult.PASS

        if (!FluidUtil.getFluidHandler(pPlayer.getItemInHand(pHand)).isPresent) {
            return InteractionResult.PASS
        }

        if (!pLevel.isClientSide) {
            FluidUtil.interactWithFluidHandler(pPlayer, pHand, cracker.tanks.playerHandler)
        }

        return InteractionResult.sidedSuccess(pLevel.isClientSide)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block) && !pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? SteamCrackerBlockEntity)?.destroyDelegates()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

class SteamCrackerBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<SteamCrackerCell>(pos, state, Eln2Processing.STEAM_CRACKER_BLOCK_ENTITY.get()),
    BigBlockRepresentativeBlockEntity<SteamCrackerBlockEntity>,
    BulkPacketHandlerBlockEntity,
    PlayerFluidHandlerProvider,
    ComponentDisplay
{
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2Processing.STEAM_CRACKER_DELEGATE_MAP.value

    private val options get() = Eln2Processing.STEAM_CRACKER_OPTIONS

    private var isChargeChanged = true
    private var recipeId: ResourceLocation? = null
    private var sentState = SteamCrackerState.COLD

    var recipe: ReactingRecipe? = null
        private set

    var progress = 0.0
        private set

    var status = SteamCrackerStatus.NoFeed
        private set

    val tanks = ReactionTanks(options.tankCapacity, ::isIngredient, ::markChanged)
    override val playerFluidHandler get() = tanks.playerHandler

    private val feedLazy = LazyOptional.of { tanks.feedHandler }
    private val productLazies = tanks.productHandlers.map { handler -> LazyOptional.of { handler } }

    @ClientOnly
    var state = SteamCrackerState.COLD
        private set

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<SteamCrackerBlockEntity>? = null

    private fun markChanged() {
        isChargeChanged = true
        setChanged()
    }

    private fun isIngredient(fluid: Fluid) = recipes(level!!).any { recipe ->
        recipe.inputFluids.any { it.fluid == fluid }
    }

    private fun getFluidPort(side: Direction?) = when (side) {
        representativeFacing -> feedLazy
        representativeFacing.counterClockWise -> productLazies[0]
        representativeFacing.clockWise -> productLazies[1]
        else -> LazyOptional.empty()
    }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.FLUID_HANDLER) {
            getFluidPort(side).cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        feedLazy.invalidate()
        productLazies.forEach { it.invalidate() }
    }

    @ServerOnly
    fun update(dt: Double) {
        if (isChargeChanged) {
            isChargeChanged = false
            selectRecipe()
        }

        status = evaluateStatus()
        crack(dt)
        sendState(SteamCrackerState(!cell.temperature, status == SteamCrackerStatus.Cracking))
    }

    private fun selectRecipe() {
        recipe = recipes(level!!).firstOrNull {
            it.matches(tanks.inputs.map { tank -> tank.content }, ItemStack.EMPTY, ItemStack.EMPTY)
        }

        if (recipe?.recipeId != recipeId) {
            recipeId = recipe?.recipeId
            progress = 0.0
        }
    }

    private fun evaluateStatus(): SteamCrackerStatus {
        val recipe = this.recipe
            ?: return SteamCrackerStatus.NoFeed

        return when {
            !tanks.hasSpaceFor(recipe.outputFluids) -> SteamCrackerStatus.OutputFull
            cell.temperature < recipe.conditions.minTemperature -> SteamCrackerStatus.TooCold
            cell.temperature > recipe.conditions.maxTemperature -> SteamCrackerStatus.TooHot
            else -> SteamCrackerStatus.Cracking
        }
    }

    private fun crack(dt: Double) {
        val recipe = this.recipe

        if (recipe == null || status != SteamCrackerStatus.Cracking) {
            cell.reactionPower = Quantity(0.0)

            return
        }

        val rate = 1.0 / !recipe.conditions.duration

        cell.reactionPower = Quantity(!recipe.conditions.releasedHeat * rate, WATT)
        progress += rate * dt
        setChanged()

        if (progress >= 1.0) {
            progress = 0.0
            tanks.convert(recipe)
        }
    }

    @ServerOnly
    private fun sendState(state: SteamCrackerState) {
        if (state.isCracking != sentState.isCracking ||
            !state.temperature.approxEq(sentState.temperature, TEMPERATURE_TOLERANCE)
        ) {
            sentState = state
            sendBulkPacket(SteamCrackerState::serialize, state)
        }
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendBulkPacket(SteamCrackerState::serialize, sentState)
        }

        return super.getUpdateTag()
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<SteamCrackerState>(SteamCrackerState::deserialize) {
            state = it
        }
    }

    @ClientOnly
    fun clientTick() {
        startSound()

        val random = level!!.random

        if (!state.isCracking || random.nextDouble() > WISP_RATE) {
            return
        }

        val position = Vec3.atBottomCenterOf(blockPos)
            .add(0.0, VENT_HEIGHT, 0.0)
            .add(Vec3.atLowerCornerOf(representativeFacing.normal).scale(VENT_OFFSET))

        addScaledParticle(
            ParticleTypes.CLOUD,
            position,
            Vec3((random.nextDouble() - 0.5) * 0.02, 0.05, (random.nextDouble() - 0.5) * 0.02),
            0.45f
        )
    }

    @ClientOnly
    private fun startSound() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(this, Eln2Processing.STEAM_CRACKER_SOUND.get()).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                val heat = map(state.temperature, SILENT_TEMPERATURE, LOUD_TEMPERATURE, 0.0, 1.0).coerceIn(0.0, 1.0)

                sound.soundInfo = when {
                    state.isCracking -> SoundInfo(pitch = 1.0, volume = 1.0)
                    heat > 0.0 -> SoundInfo(pitch = 0.75 + 0.15 * heat, volume = 0.35 * heat)
                    else -> SoundInfo.QUIET
                }
            }

            sound.registerOnAudioManager()
        }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(TANKS, tanks.save())
        pTag.putDouble(PROGRESS, progress)

        recipeId?.also {
            pTag.putString(RECIPE, it.toString())
        }
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        tanks.load(pTag.getList(TANKS, Tag.TAG_COMPOUND.toInt()))
        progress = pTag.getDouble(PROGRESS)
        isChargeChanged = true

        if (pTag.contains(RECIPE)) {
            recipeId = ResourceLocation.parse(pTag.getString(RECIPE))
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)
        builder.quantity(cell.temperature)

        recipe?.also {
            builder.translateRow(
                "cracking_temperature",
                "${it.conditions.minTemperature.classify()} - ${it.conditions.maxTemperature.classify()}"
            )
        }

        tanks.contents.filter { !it.isEmpty }.forEach {
            builder.add(
                it.fluid.fluidType.description.copy()
                    .append(": %.0f / %.0f mB".format(it.amount, options.tankCapacity))
            )
        }

        if (progress > 0.0) {
            builder.progress(progress)
        }
    }

    override fun setDestroyed() {
        destroyDelegates()
        super.setDestroyed()
    }

    companion object {
        private const val TANKS = "tanks"
        private const val PROGRESS = "progress"
        private const val RECIPE = "recipe"
        private const val TEMPERATURE_TOLERANCE = 4.0
        private const val WISP_RATE = 0.25
        private const val VENT_HEIGHT = 30.4 / 16.0
        private const val VENT_OFFSET = 3.4 / 16.0
        private const val SILENT_TEMPERATURE = 600.0
        private const val LOUD_TEMPERATURE = 1100.0

        fun recipes(level: Level): List<ReactingRecipe> =
            level.recipeManager.getAllRecipesFor(Eln2Processing.CRACKING_RECIPE)
    }
}

//#endregion

//#region Visual

class SteamCrackerBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: SteamCrackerBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<SteamCrackerBlockEntity>(ctx, blockEntity, partialTick) {
    private var shownTemperature = blockEntity.state.temperature

    private val coil = ctx.instancerProvider()
        .instancer(
            InstanceTypes.TRANSFORMED,
            PartialModelHelper.applyMaterial(FlwModels.STEAM_CRACKER_COIL, FlwMaterials.GLOWING)
        )
        .createInstance()

    init {
        createInstance(FlwModels.STEAM_CRACKER_BODY).toMachineFrame().setChanged()
        pose()
    }

    override fun pose() {
        shownTemperature += (blockEntity.state.temperature - shownTemperature) * GLOW_SMOOTHING

        val color = HeatGlow.evaluate(shownTemperature)

        coil.toMachineFrame()
            .color(color.x.toInt(), color.y.toInt(), color.z.toInt(), 0xFF)
            .setChanged()
    }

    override fun _delete() {
        super._delete()
        coil.delete()
    }

    companion object {
        private const val GLOW_SMOOTHING = 0.05
    }
}

//#endregion
