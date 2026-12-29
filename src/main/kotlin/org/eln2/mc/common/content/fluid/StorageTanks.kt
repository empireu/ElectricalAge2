package org.eln2.mc.common.content.fluid

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.RenderShape
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.phys.AABB
import net.minecraftforge.client.extensions.common.IClientBlockExtensions
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.capability.IFluidHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.Material
import org.ageseries.libage.sim.ThermalMass
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedBigBlockEntityVisual
import org.eln2.mc.common.blocks.foundation.BigBlockRepresentativeBlockEntity
import org.eln2.mc.common.blocks.foundation.MultiblockDelegateMap
import org.eln2.mc.common.blocks.foundation.ReplaceVanillaParticlesBlockExtension
import org.eln2.mc.common.cells.foundation.CellEnvironment
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IThermalFluidHandler
import org.eln2.mc.common.fluids.foundation.PhysicalFluidManager
import org.eln2.mc.common.fluids.foundation.SingleFractionalFluidTank
import org.eln2.mc.common.fluids.foundation.ThermalObjectBasedFractionalFluidHandlerThermalExpansion
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import java.util.concurrent.locks.ReentrantLock
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.exp

data class StorageTankOptions(
    val capacity: Double,
    val maxTemperature: Quantity<Temperature>,
    val hullMaterial: Material,
    val hullMass: Quantity<Mass>,
    val leakage: Quantity<ThermalConductance>
)

class StorageTankContent(
    val options: StorageTankOptions,
    isAccepted: (Fluid) -> Boolean,
    private val onChanged: () -> Unit
) : ThermalObjectBasedFractionalFluidHandlerThermalExpansion {
    private val body = ThermalMass(options.hullMaterial, mass = options.hullMass)

    override val parent = SingleFractionalFluidTank(options.capacity, isAccepted, onChanged)

    override val handle = ThermalObjectBasedFractionalFluidHandlerThermalExpansion.ThermalBodyHandle(
        body,
        options.hullMaterial,
        options.hullMass,
        ReentrantLock()
    )

    override var ambientTemperature = body.temperature
        private set

    val temperature get() = body.temperature

    val fillLevel get() = parent.amount / options.capacity

    override fun onMutated() = onChanged()

    override fun getFluidStacks() = parent.fluids

    override fun fillThermal(
        resource: FractionalFluidStack,
        temperature: OptionalDouble,
        action: IFluidHandler.FluidAction
    ): Double {
        if (temperature.isPresent && temperature.unwrap() > !options.maxTemperature) {
            return 0.0
        }

        return super.fillThermal(resource, temperature, action)
    }

    fun setEnvironment(ambientTemperature: Quantity<Temperature>, isNew: Boolean) {
        this.ambientTemperature = ambientTemperature

        if (isNew) {
            body.temperature = ambientTemperature
        }
    }

    fun exchangeHeat(dt: Double) {
        val difference = !ambientTemperature - !body.temperature

        if (difference.approxEq(0.0)) {
            return
        }

        val heatCapacity = !body.mass * !body.material.specificHeat
        val share = 1.0 - exp(-!options.leakage * dt / heatCapacity)

        body.temperature = Quantity(!body.temperature + difference * share)
        onChanged()
    }

    fun toNbt() = CompoundTag().also {
        it.put(FLUID, parent.toNbt())
        it.putDouble(TEMPERATURE, !body.temperature)
    }

    fun loadNbt(tag: CompoundTag) {
        parent.loadNbt(tag.getCompound(FLUID))

        val (material, mass) = calculateDerivativeMaterialAndMass()

        body.material = material
        body.mass = mass
        body.temperature = Quantity(tag.getDouble(TEMPERATURE))
    }

    companion object {
        private const val FLUID = "fluid"
        private const val TEMPERATURE = "temperature"

        fun isLiquid(fluid: Fluid) = !fluid.fluidType.isLighterThanAir &&
            !PhysicalFluidManager.getPropertiesWithFallback(fluid).isGaseous
    }
}

abstract class StorageTankBlock : HorizontalDirectionalBlock(eln2StandardBlockProperties().noOcclusion()), EntityBlock {
    init {
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        pBuilder.add(FACING)
    }

    override fun getStateForPlacement(pContext: BlockPlaceContext): BlockState =
        defaultBlockState().setValue(FACING, pContext.horizontalDirection)

    override fun initializeClient(consumer: Consumer<IClientBlockExtensions?>) {
        consumer.accept(ReplaceVanillaParticlesBlockExtension)
    }

    @Deprecated("Deprecated in Java")
    override fun getRenderShape(pState: BlockState) = RenderShape.INVISIBLE

    @Deprecated("Deprecated in Java")
    override fun skipRendering(pState: BlockState, pAdjacentState: BlockState, pDirection: Direction) = true

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { _, _, _, blockEntity ->
            (blockEntity as? StorageTankBlockEntity<*>)?.serverTick()
        }
    }

    @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block) && !pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? StorageTankBlockEntity<*>)?.destroyDelegates()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }
}

data class StorageTankState(val fillLevel: Double) {
    companion object {
        fun serialize(state: StorageTankState, buffer: FriendlyByteBuf) {
            buffer.writeFloat(state.fillLevel.toFloat())
        }

        fun deserialize(buffer: FriendlyByteBuf) = StorageTankState(buffer.readFloat().toDouble())
    }
}

abstract class StorageTankBlockEntity<Self>(
    type: BlockEntityType<*>,
    pos: BlockPos,
    state: BlockState,
    options: StorageTankOptions,
    isAccepted: (Fluid) -> Boolean
) : BlockEntity(type, pos, state),
    BigBlockRepresentativeBlockEntity<Self>,
    BulkPacketHandlerBlockEntity,
    PlayerFluidHandlerProvider,
    ComponentDisplay
    where Self : StorageTankBlockEntity<Self>
{
    val content = StorageTankContent(options, isAccepted, ::setChanged)

    open val pipeHandler: IThermalFluidHandler get() = content

    private val contentLazy = LazyOptional.of { pipeHandler }
    private var isLoaded = false
    private var hasEnvironment = false
    private var sentFillLevel = 0.0

    @ClientOnly
    var fillLevel = 0.0
        private set

    override val playerFluidHandler get() = pipeHandler

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.FLUID_HANDLER) {
            contentLazy.cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        contentLazy.invalidate()
    }

    @ServerOnly
    open fun serverTick() {
        if (!hasEnvironment) {
            hasEnvironment = true

            val locator = Locators.buildLocator {
                it.put(BLOCK, blockPos)
            }

            content.setEnvironment(CellEnvironment.evaluate(level!!, locator).ambientTemperature, !isLoaded)
        }

        content.exchangeHeat(TICK_DURATION)

        if (abs(content.fillLevel - sentFillLevel) > FILL_LEVEL_TOLERANCE) {
            sendState()
        }
    }

    @ServerOnly
    private fun sendState() {
        sentFillLevel = content.fillLevel
        sendBulkPacket(StorageTankState::serialize, StorageTankState(sentFillLevel))
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        sendState()

        return super.getUpdateTag()
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<StorageTankState>(StorageTankState::deserialize) {
            fillLevel = it.fillLevel
        }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(CONTENT, content.toNbt())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)

        if (pTag.contains(CONTENT)) {
            content.loadNbt(pTag.getCompound(CONTENT))
            isLoaded = true
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        val tank = content.parent

        if (tank.isEmpty) {
            builder.add(Component.translatable("waila.$MODID.storage_tank.empty"))
        }
        else {
            builder.add(tank.fluid.fluidType.description.copy().append(": ${tank.describeAmount()}"))
        }

        builder.quantity(content.temperature)
    }

    override fun getRenderBoundingBox(): AABB = AABB(blockPos).inflate(RENDER_RADIUS)

    companion object {
        private const val CONTENT = "content"
        private const val TICK_DURATION = 0.05
        private const val FILL_LEVEL_TOLERANCE = 0.004
        private const val RENDER_RADIUS = 4.0
    }
}

class LargeTankBlock : StorageTankBlock() {
    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = LargeTankBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        val buckets = (Eln2ForgeFluids.LARGE_TANK_OPTIONS.capacity / MILLIBUCKETS_PER_BUCKET).toInt()

        fun line(key: String, vararg arguments: Any) = pTooltip.add(
            Component.translatable("tooltip.$MODID.large_steel_tank.$key", *arguments).withStyle(ChatFormatting.GRAY)
        )

        line("purpose", buckets)
        line("sides")
    }

    companion object {
        private const val MILLIBUCKETS_PER_BUCKET = 1000.0
    }
}

class LargeTankBlockEntity(pos: BlockPos, state: BlockState) : StorageTankBlockEntity<LargeTankBlockEntity>(
    Eln2ForgeFluids.LARGE_TANK_BLOCK_ENTITY.get(),
    pos,
    state,
    Eln2ForgeFluids.LARGE_TANK_OPTIONS,
    StorageTankContent::isLiquid
) {
    override val delegateMap: MultiblockDelegateMap
        get() = Eln2ForgeFluids.LARGE_TANK_DELEGATE_MAP.value
}

class LargeTankBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: LargeTankBlockEntity,
    partialTick: Float
) : AnimatedBigBlockEntityVisual<LargeTankBlockEntity>(ctx, blockEntity, partialTick) {
    private val pointer = createInstance(FlwModels.LARGE_TANK_POINTER)
    private val height = FramerateIndependentSmoother1d(POINTER_SMOOTHING)

    init {
        createInstance(FlwModels.LARGE_TANK_BODY).toMachineFrame().translate(0.0, 1.0, -1.0).setChanged()
        pose()
    }

    override fun pose() {
        height.update(blockEntity.fillLevel * POINTER_TRAVEL)
        pointer.toMachineFrame().translate(0.0, 1.0 + height.value, -1.0).setChanged()
    }

    companion object {
        private const val POINTER_SMOOTHING = 0.4
        private const val POINTER_TRAVEL = 30.0 / 16.0
    }
}
