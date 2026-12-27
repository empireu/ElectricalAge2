package org.eln2.mc.common.content.processing

import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.instance.InstanceTypes
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerLevel
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.Containers
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ContainerLevelAccess
import net.minecraft.world.inventory.SimpleContainerData
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.entity.BlockEntityTicker
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.items.SlotItemHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.mathematics.map
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.eln2.mc.*
import org.eln2.mc.client.render.FlwMaterials
import org.eln2.mc.client.render.FlwModels
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.client.render.foundation.InterpolatedRotation
import org.eln2.mc.client.render.foundation.PartialModelHelper
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.containers.ContainerHelper
import org.eln2.mc.common.containers.MyAbstractContainerScreen
import org.eln2.mc.common.content.InternallyHeated
import org.eln2.mc.common.content.ShaftEndObject
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.constructMenuHelper2
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3dMask
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.random.Random

//#region Model

data class CrucibleFurnaceOptions(
    val node: FrictionNodeDescription,
    val ratedAngularVelocity: Quantity<AngularVelocity>,
    val blowerTorque: Quantity<Torque>,
    val maxTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val blastTemperature: Quantity<Temperature>,
    val workingTemperature: Quantity<Temperature>,
    val draftExponent: Double,
    val responseTime: Quantity<Time>
) {
    val minimumAngularVelocity: Quantity<AngularVelocity>
        get() {
            val relativeTemperature = (!workingTemperature - !STANDARD_TEMPERATURE) /
                (!blastTemperature - !STANDARD_TEMPERATURE)

            return Quantity(!ratedAngularVelocity * relativeTemperature.pow(1.0 / draftExponent), RADIAN_PER_SECOND)
        }

    fun airflow(speed: Double) = (abs(speed) / !ratedAngularVelocity).coerceIn(0.0, 1.0)

    fun torque(speed: Double): Double {
        val relativeSpeed = speed / !ratedAngularVelocity

        return !blowerTorque * relativeSpeed * relativeSpeed
    }

    fun fireTemperature(airflow: Double) =
        !STANDARD_TEMPERATURE + (!blastTemperature - !STANDARD_TEMPERATURE) * airflow.pow(draftExponent)
}

enum class CrucibleFurnaceStatus(val translationKey: String) {
    NoCharge("no_charge"),
    OutputFull("output_full"),
    NoAir("no_air"),
    TooLittleAir("too_little_air"),
    Heating("heating"),
    Melting("melting");

    val component: Component get() = Component.translatable("waila.$MODID.crucible_furnace_status.$translationKey")
}

data class CrucibleFurnaceState(
    val temperature: Quantity<Temperature>,
    val airflow: Double,
    val isBurning: Boolean
) {
    fun isCloseTo(other: CrucibleFurnaceState) =
        isBurning == other.isBurning &&
            (!temperature).approxEq(!other.temperature, TEMPERATURE_TOLERANCE) &&
            airflow.approxEq(other.airflow, AIRFLOW_TOLERANCE)

    companion object {
        private const val TEMPERATURE_TOLERANCE = 10.0
        private const val AIRFLOW_TOLERANCE = 0.03

        val COLD = CrucibleFurnaceState(STANDARD_TEMPERATURE, 0.0, false)

        fun serialize(state: CrucibleFurnaceState, buffer: FriendlyByteBuf) {
            buffer.writeFloat((!state.temperature).toFloat())
            buffer.writeFloat(state.airflow.toFloat())
            buffer.writeBoolean(state.isBurning)
        }

        fun deserialize(buffer: FriendlyByteBuf) = CrucibleFurnaceState(
            Quantity(buffer.readFloat().toDouble(), KELVIN),
            buffer.readFloat().toDouble(),
            buffer.readBoolean()
        )
    }
}

//#endregion

//#region Cell

class CrucibleFurnaceCell(
    ci: CellCreateInfo,
    override val kineticMap: MonopoleMap,
    val options: CrucibleFurnaceOptions
) : Cell(ci), SidedKineticMonoMapped<CrucibleFurnaceCell> {
    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    @SimObject
    val kinetic = ShaftEndObject(this, options.node, options.maxTorque)

    @Behavior
    val breakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @Behavior
    val stress = KineticStressBehavior.create(options.maxTorque, this) {
        kinetic.node.extension.impulse / kinetic.node.simulation.dt
    }

    @Replicator
    fun replicator(target: CrucibleFurnaceBlockEntity) = InternalKineticReplicatorBehavior(
        RotatingKineticState.accessor(kinetic.node),
        { target.sendRotation(it) },
        this,
        kinetic.node::simulation
    )

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        val load = options.torque(kinetic.node.angularVelocity)
        val friction = options.node.frictionDescription

        kinetic.node.coulombFriction = !friction.coulombFriction + load
        kinetic.node.staticFriction = !friction.staticThreshold + load

        if (!kinetic.node.angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? CrucibleFurnaceBlockEntity)?.update(dt)
    }
}

//#endregion

//#region Block

class CrucibleFurnaceBlock : UprightHorizontalDirectionCellBlock<CrucibleFurnaceCell>(
    eln2StandardBlockProperties().noOcclusion().lightLevel {
        if (it.getValue(BlockStateProperties.LIT)) {
            LIGHT_LEVEL
        }
        else {
            0
        }
    }
) {
    init {
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.LIT, false))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(pBuilder)
        pBuilder.add(BlockStateProperties.LIT)
    }

    override val pipelikeMask get() = Base6Direction3dMask.FRONT

    override fun getCellProvider() = Eln2Processing.CRUCIBLE_FURNACE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = CrucibleFurnaceBlockEntity(pPos, pState)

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
            (blockEntity as? CrucibleFurnaceBlockEntity)?.clientTick()
        }
    }

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        pTooltip.add(Component.translatable("tooltip.$MODID.crucible_furnace.purpose").withStyle(ChatFormatting.GRAY))
        pTooltip.add(Component.translatable("tooltip.$MODID.crucible_furnace.blower").withStyle(ChatFormatting.GRAY))
    }

    @Deprecated("Deprecated in Java")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult = pLevel.constructMenuHelper2<CrucibleFurnaceBlockEntity>(
        pPos,
        pPlayer,
        Component.translatable("block.$MODID.crucible_furnace"),
        ::CrucibleFurnaceMenu
    )

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onRemove(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pNewState: BlockState,
        pMovedByPiston: Boolean
    ) {
        if (!pState.`is`(pNewState.block) && !pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? CrucibleFurnaceBlockEntity)?.dropContents()
        }

        super.onRemove(pState, pLevel, pPos, pNewState, pMovedByPiston)
    }

    companion object {
        private const val LIGHT_LEVEL = 13
    }
}

class CrucibleFurnaceBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<CrucibleFurnaceCell>(pos, state, Eln2Processing.CRUCIBLE_FURNACE_BLOCK_ENTITY.get()),
    BulkPacketHandlerBlockEntity,
    ComponentDisplay,
    InternallyHeated
{
    private val options get() = Eln2Processing.CRUCIBLE_FURNACE_OPTIONS

    private var isInventoryChanged = true
    private var recipe: AlloyingRecipe? = null
    private var recipeId: ResourceLocation? = null
    private var sentState = CrucibleFurnaceState.COLD

    var temperature = !STANDARD_TEMPERATURE
    var progress = 0.0

    override val internalTemperature get() = Quantity(temperature, KELVIN)

    var status = CrucibleFurnaceStatus.NoCharge
        private set

    val inventory = ChargeInventory(INPUT_COUNT) {
        isInventoryChanged = true
        setChanged()
    }

    val menuData = CrucibleFurnaceMenuData()

    private val itemLazy = LazyOptional.of {
        ChargeItemHandler(inventory) { stack ->
            ChargeItemHandler.isIngredient(level!!, Eln2Processing.CRUCIBLE_RECIPE, stack)
        }
    }

    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    @ClientOnly
    var state = CrucibleFurnaceState.COLD
        private set

    @ClientOnly
    private var sound: SimpleLoopingBlockEntitySoundInstance<CrucibleFurnaceBlockEntity>? = null

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            itemLazy.cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        itemLazy.invalidate()
    }

    @ServerOnly
    fun update(dt: Double) {
        if (isInventoryChanged) {
            isInventoryChanged = false
            selectRecipe()
        }

        val airflow = options.airflow(cell.kinetic.node.angularVelocity)
        val recipe = this.recipe
        val isReady = recipe != null && inventory.hasSpaceFor(recipe.output)
        val isBurning = isReady && airflow > MIN_AIRFLOW

        burn(airflow, isBurning, dt)

        if (isBurning && temperature >= !options.workingTemperature) {
            melt(recipe!!, airflow, dt)
        }

        status = when {
            recipe == null -> CrucibleFurnaceStatus.NoCharge
            !isReady -> CrucibleFurnaceStatus.OutputFull
            !isBurning -> CrucibleFurnaceStatus.NoAir
            options.fireTemperature(airflow) <= !options.workingTemperature -> CrucibleFurnaceStatus.TooLittleAir
            temperature < !options.workingTemperature -> CrucibleFurnaceStatus.Heating
            else -> CrucibleFurnaceStatus.Melting
        }

        menuData.temperature = Quantity(temperature, KELVIN)
        menuData.progress = progress
        menuData.airflow = airflow
        menuData.status = status

        updateLight()
        sendState(CrucibleFurnaceState(Quantity(temperature, KELVIN), airflow, isBurning))
    }

    private fun selectRecipe() {
        recipe = level!!.recipeManager
            .getRecipeFor(Eln2Processing.CRUCIBLE_RECIPE, inventory.createContainer(), level!!)
            .orElse(null)

        if (recipe?.recipeId != recipeId) {
            recipeId = recipe?.recipeId
            progress = 0.0
        }
    }

    private fun burn(airflow: Double, isBurning: Boolean, dt: Double) {
        val target = if (isBurning) {
            options.fireTemperature(airflow)
        }
        else {
            !STANDARD_TEMPERATURE
        }

        if (temperature.approxEq(target, TEMPERATURE_TOLERANCE)) {
            return
        }

        temperature += (target - temperature) * (1.0 - exp(-dt / !options.responseTime))
        setChanged()
    }

    private fun melt(recipe: AlloyingRecipe, airflow: Double, dt: Double) {
        progress += airflow * dt * TICKS_PER_SECOND / recipe.duration
        setChanged()

        if (progress < 1.0) {
            return
        }

        progress = 0.0

        val level = this.level as ServerLevel

        inventory.convert(recipe).forEach { Block.popResource(level, blockPos.above(), it) }

        val center = Vec3.atBottomCenterOf(blockPos)

        level.playSound(
            null,
            center.x, center.y + CRUCIBLE_HEIGHT, center.z,
            SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS,
            0.4f, 0.8f
        )

        level.sendParticles(
            ParticleTypes.LAVA,
            center.x, center.y + CRUCIBLE_HEIGHT, center.z,
            FINISH_PARTICLES,
            0.1, 0.05, 0.1,
            0.0
        )
    }

    private fun updateLight() {
        val isLit = temperature > GLOWING_TEMPERATURE

        if (blockState.getValue(BlockStateProperties.LIT) != isLit) {
            level!!.setBlock(blockPos, blockState.setValue(BlockStateProperties.LIT, isLit), Block.UPDATE_ALL)
        }
    }

    @ServerOnly
    private fun sendState(state: CrucibleFurnaceState) {
        if (!state.isCloseTo(sentState)) {
            sentState = state
            sendBulkPacket(CrucibleFurnaceState::serialize, state)
        }
    }

    @ServerOnly
    fun sendRotation(state: RotatingKineticState) {
        sendBulkPacket(RotatingKineticState::serialize, state)
    }

    @ServerOnly
    override fun getUpdateTag(): CompoundTag {
        if (hasCell) {
            sendRotation(RotatingKineticState.accessor(cell.kinetic.node).get())
            sendBulkPacket(CrucibleFurnaceState::serialize, sentState)
        }

        return super.getUpdateTag()
    }

    @ServerOnly
    fun dropContents() {
        for (slot in 0 until inventory.slots) {
            Containers.dropItemStack(
                level!!,
                blockPos.x.toDouble(), blockPos.y.toDouble(), blockPos.z.toDouble(),
                inventory.getStackInSlot(slot)
            )
        }
    }

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<RotatingKineticState>(RotatingKineticState::deserialize) {
            rotation.load(it)
        }

        handler.withHandler<CrucibleFurnaceState>(CrucibleFurnaceState::deserialize) {
            state = it
        }
    }

    @ClientOnly
    fun clientTick() {
        startSound()

        if (state.isBurning) {
            emitEffects()
        }
    }

    @ClientOnly
    private fun emitEffects() {
        val level = this.level!!
        val random = level.random
        val toFront = Vec3.atLowerCornerOf(facing.opposite.normal)
        val toRight = Vec3.atLowerCornerOf(facing.clockWise.normal)
        val base = Vec3.atBottomCenterOf(blockPos)

        fun spread(range: Double) = (random.nextDouble() - 0.5) * range

        if (random.nextDouble() < FLAME_RATE * state.airflow) {
            val position = base
                .add(toFront.scale(HEARTH_OFFSET + spread(0.38)))
                .add(toRight.scale(spread(0.38)))

            level.addParticle(
                ParticleTypes.SMALL_FLAME,
                position.x, position.y + RIM_HEIGHT, position.z,
                0.0, 0.01 + 0.03 * state.airflow * random.nextDouble(), 0.0
            )
        }

        if (random.nextDouble() < GRATE_RATE * state.airflow) {
            val position = base
                .add(toFront.scale(GRATE_OFFSET))
                .add(toRight.scale(spread(0.34)))

            level.addParticle(
                ParticleTypes.SMALL_FLAME,
                position.x, position.y + 0.22 + 0.08 * random.nextDouble(), position.z,
                0.0, 0.004, 0.0
            )
        }

        if (random.nextDouble() < SMOKE_RATE) {
            level.addParticle(
                ParticleTypes.CAMPFIRE_COSY_SMOKE,
                base.x + spread(0.3), base.y + RIM_HEIGHT + 0.1, base.z + spread(0.3),
                0.0, 0.04 + 0.03 * state.airflow, 0.0
            )
        }

        if (random.nextDouble() < SPARK_RATE * state.airflow) {
            level.addParticle(
                ParticleTypes.LAVA,
                base.x + spread(0.3), base.y + RIM_HEIGHT, base.z + spread(0.3),
                0.0, 0.0, 0.0
            )
        }
    }

    @ClientOnly
    private fun startSound() {
        if (sound != null) {
            return
        }

        sound = SimpleLoopingBlockEntitySoundInstance(
            this, Eln2Processing.CRUCIBLE_FURNACE_SOUND.get()
        ).also { sound ->
            sound.events.registerHandler<SoundInstanceTickEvent> {
                sound.soundInfo = if (state.airflow < MIN_AIRFLOW) {
                    SoundInfo.QUIET
                }
                else if (state.isBurning) {
                    SoundInfo(pitch = 0.75 + 0.35 * state.airflow, volume = 0.35 + 0.65 * state.airflow)
                }
                else {
                    SoundInfo(pitch = 0.9 + 0.4 * state.airflow, volume = 0.25 * state.airflow)
                }
            }

            sound.registerOnAudioManager()
        }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(INVENTORY, inventory.serializeNBT())
        pTag.putDouble(TEMPERATURE, temperature)
        pTag.putDouble(PROGRESS, progress)

        recipeId?.also {
            pTag.putString(RECIPE, it.toString())
        }
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        inventory.deserializeNBT(pTag.getCompound(INVENTORY))
        progress = pTag.getDouble(PROGRESS)
        isInventoryChanged = true

        if (pTag.contains(TEMPERATURE)) {
            temperature = pTag.getDouble(TEMPERATURE)
        }

        if (pTag.contains(RECIPE)) {
            recipeId = ResourceLocation.parse(pTag.getString(RECIPE))
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)
        builder.quantity(Quantity<Temperature>(temperature, KELVIN))

        if (status == CrucibleFurnaceStatus.NoAir || status == CrucibleFurnaceStatus.TooLittleAir) {
            builder.translateQuantityRow("minimum_speed", options.minimumAngularVelocity)
        }

        builder.quantity(cell.kinetic.node.angularVelocityQuantity)

        if (progress > 0.0) {
            builder.progress(progress)
        }
    }

    companion object {
        const val INPUT_COUNT = 2

        private const val INVENTORY = "inventory"
        private const val TEMPERATURE = "temperature"
        private const val PROGRESS = "progress"
        private const val RECIPE = "recipe"
        private const val TICKS_PER_SECOND = 20.0
        private const val MIN_AIRFLOW = 0.05
        private const val TEMPERATURE_TOLERANCE = 0.01
        private const val GLOWING_TEMPERATURE = 900.0
        private const val CRUCIBLE_HEIGHT = 0.85
        private const val FINISH_PARTICLES = 8
        private const val RIM_HEIGHT = 0.78
        private const val HEARTH_OFFSET = 0.09
        private const val GRATE_OFFSET = 0.34
        private const val FLAME_RATE = 0.9
        private const val GRATE_RATE = 0.4
        private const val SMOKE_RATE = 0.12
        private const val SPARK_RATE = 0.05
    }
}

//#endregion

//#region Menu

class CrucibleFurnaceMenuData : SimpleContainerData(4) {
    var temperature: Quantity<Temperature>
        get() = Quantity(this.get(TEMPERATURE).toDouble(), KELVIN)
        set(value) { this.set(TEMPERATURE, (!value).toInt()) }

    var progress: Double
        get() = this.get(PROGRESS) / RESOLUTION
        set(value) { this.set(PROGRESS, (value * RESOLUTION).toInt()) }

    var airflow: Double
        get() = this.get(AIRFLOW) / RESOLUTION
        set(value) { this.set(AIRFLOW, (value * RESOLUTION).toInt()) }

    var status: CrucibleFurnaceStatus
        get() = CrucibleFurnaceStatus.entries[this.get(STATUS)]
        set(value) { this.set(STATUS, value.ordinal) }

    companion object {
        private const val TEMPERATURE = 0
        private const val PROGRESS = 1
        private const val AIRFLOW = 2
        private const val STATUS = 3
        private const val RESOLUTION = 16384.0
    }
}

class CrucibleFurnaceMenu(
    pContainerId: Int,
    playerInventory: Inventory,
    inventory: ChargeInventory,
    val data: CrucibleFurnaceMenuData,
    val access: ContainerLevelAccess
) : AbstractContainerMenu(Eln2Processing.CRUCIBLE_FURNACE_MENU.get(), pContainerId) {
    @ServerOnly
    constructor(entity: CrucibleFurnaceBlockEntity, id: Int, playerInventory: Inventory) : this(
        id,
        playerInventory,
        entity.inventory,
        entity.menuData,
        ContainerLevelAccess.create(entity.level!!, entity.blockPos)
    )

    constructor(pContainerId: Int, playerInventory: Inventory) : this(
        pContainerId,
        playerInventory,
        ChargeInventory(CrucibleFurnaceBlockEntity.INPUT_COUNT) { },
        CrucibleFurnaceMenuData(),
        ContainerLevelAccess.NULL
    )

    init {
        for (slot in inventory.inputSlots) {
            addSlot(SlotItemHandler(inventory, slot, 35 + 18 * slot, 22))
        }

        addSlot(SlotItemHandler(inventory, inventory.outputSlot, 139, 23))
        addDataSlots(data)
        ContainerHelper.addPlayerGrid(playerInventory, this::addSlot)
    }

    override fun stillValid(pPlayer: Player) =
        stillValid(access, pPlayer, Eln2Processing.CRUCIBLE_FURNACE_BLOCK.block.get())

    override fun quickMoveStack(pPlayer: Player, pIndex: Int) = ContainerHelper.quickMove(slots, pPlayer, pIndex)
}

class CrucibleFurnaceScreen(menu: CrucibleFurnaceMenu, playerInventory: Inventory, title: Component) :
    MyAbstractContainerScreen<CrucibleFurnaceMenu>(menu, playerInventory, title)
{
    private val options get() = Eln2Processing.CRUCIBLE_FURNACE_OPTIONS

    override fun renderBg(pGuiGraphics: GuiGraphics, pPartialTick: Float, pMouseX: Int, pMouseY: Int) {
        blitHelper(pGuiGraphics, TEXTURE)
        renderTemperature(pGuiGraphics)

        pGuiGraphics.blit(
            TEXTURE,
            leftPos + AIR_X, topPos + AIR_Y,
            FILL_U, AIR_V,
            (menu.data.airflow * AIR_WIDTH).toInt(), AIR_HEIGHT
        )

        pGuiGraphics.blit(
            TEXTURE,
            leftPos + ARROW_X, topPos + ARROW_Y,
            FILL_U, ARROW_V,
            (menu.data.progress * ARROW_WIDTH).toInt(), ARROW_HEIGHT
        )
    }

    private fun temperatureHeight(temperature: Quantity<Temperature>) = map(
        !temperature,
        !STANDARD_TEMPERATURE,
        MAX_TEMPERATURE,
        0.0,
        THERMOMETER_HEIGHT.toDouble()
    ).toInt().coerceIn(0, THERMOMETER_HEIGHT)

    private fun renderTemperature(graphics: GuiGraphics) {
        val height = temperatureHeight(menu.data.temperature)
        val left = leftPos + THERMOMETER_X
        val bottom = topPos + THERMOMETER_Y + THERMOMETER_HEIGHT

        graphics.blit(
            TEXTURE,
            left, bottom - height,
            FILL_U, THERMOMETER_HEIGHT - height,
            THERMOMETER_WIDTH, height
        )

        val marker = bottom - temperatureHeight(options.workingTemperature)

        graphics.fill(left - 1, marker, left + THERMOMETER_WIDTH + 1, marker + 1, MARKER_COLOR)
    }

    override fun renderLabels(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int) {
        super.renderLabels(pGuiGraphics, pMouseX, pMouseY)
        pGuiGraphics.drawString(font, menu.data.status.component, STATUS_X, STATUS_Y, LABEL_COLOR, false)
    }

    override fun render(pGuiGraphics: GuiGraphics, pMouseX: Int, pMouseY: Int, pPartialTick: Float) {
        super.render(pGuiGraphics, pMouseX, pMouseY, pPartialTick)

        val mouseX = pMouseX.toDouble()
        val mouseY = pMouseY.toDouble()

        if (isHovering(THERMOMETER_X, THERMOMETER_Y, THERMOMETER_WIDTH, THERMOMETER_HEIGHT, mouseX, mouseY)) {
            pGuiGraphics.renderTooltip(font, Component.literal(menu.data.temperature.classify()), pMouseX, pMouseY)
        }
        else if (isHovering(AIR_X, AIR_Y, AIR_WIDTH, AIR_HEIGHT, mouseX, mouseY)) {
            pGuiGraphics.renderTooltip(
                font,
                Component.translatable(
                    "tooltip.$MODID.crucible_furnace.air",
                    (menu.data.airflow * 100.0).toInt(),
                    options.minimumAngularVelocity.classify()
                ),
                pMouseX, pMouseY
            )
        }
    }

    companion object {
        private val TEXTURE = resource("textures/gui/container/crucible_furnace.png")
        private const val MAX_TEMPERATURE = 2000.0
        private const val FILL_U = 176
        private const val THERMOMETER_X = 10
        private const val THERMOMETER_Y = 17
        private const val THERMOMETER_WIDTH = 8
        private const val THERMOMETER_HEIGHT = 34
        private const val MARKER_COLOR = 0xFF202020.toInt()
        private const val AIR_X = 35
        private const val AIR_Y = 45
        private const val AIR_V = 56
        private const val AIR_WIDTH = 34
        private const val AIR_HEIGHT = 3
        private const val ARROW_X = 76
        private const val ARROW_Y = 25
        private const val ARROW_V = 40
        private const val ARROW_WIDTH = 50
        private const val ARROW_HEIGHT = 12
        private const val STATUS_X = 10
        private const val STATUS_Y = 60
        private const val LABEL_COLOR = 0x404040
    }
}

//#endregion

//#region Visual

class CrucibleFurnaceBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: CrucibleFurnaceBlockEntity,
    partialTick: Float
) : AnimatedMachineVisual<CrucibleFurnaceBlockEntity>(ctx, blockEntity, partialTick) {
    private val rotation = InterpolatedRotation(blockEntity.rotation)
    private val fan = createInstance(FlwModels.CRUCIBLE_FURNACE_FAN)
    private val fire = createGlow(FlwModels.CRUCIBLE_FURNACE_FIRE)
    private val melt = createGlow(FlwModels.CRUCIBLE_FURNACE_MELT)

    override val facing: Direction
        get() = blockEntity.facing

    init {
        createInstance(FlwModels.CRUCIBLE_FURNACE_BODY).toMachineFrame().setChanged()
        fire.toMachineFrame().setChanged()
        melt.toMachineFrame().setChanged()
        pose()
    }

    private fun createGlow(model: PartialModel) = visualizationContext.instancerProvider()
        .instancer(InstanceTypes.TRANSFORMED, PartialModelHelper.applyMaterial(model, FlwMaterials.GLOWING))
        .createInstance()

    override fun spannedSections(): LongSet {
        val result = LongOpenHashSet()

        result.add(SectionPos.asLong(pos))

        Direction.entries.forEach {
            result.add(SectionPos.asLong(pos.relative(it)))
        }

        return result
    }

    override fun pose() {
        fan.toMachineFrame()
            .turnWithShaft(Direction.NORTH, rotation.update())
            .setChanged()

        val state = blockEntity.state
        val flicker = 1.0 - FLICKER * state.airflow * Random.nextDouble()

        fire.glow(!state.temperature, flicker)
        melt.glow(!state.temperature, 1.0)
    }

    private fun TransformedInstance.glow(temperature: Double, brightness: Double) {
        val color = HeatGlow.evaluate(temperature)

        this.color(
            (color.x * brightness).toInt(),
            (color.y * brightness).toInt(),
            (color.z * brightness).toInt(),
            0xFF
        ).setChanged()
    }

    override fun _delete() {
        super._delete()
        fire.delete()
        melt.delete()
    }

    companion object {
        private const val FLICKER = 0.22
    }
}

//#endregion
