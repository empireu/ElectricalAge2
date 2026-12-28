package org.eln2.mc.common.content.processing

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.world.item.crafting.RecipeType
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.entity.player.Inventory
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.client.render.foundation.BasicKineticPart
import org.eln2.mc.common.blocks.foundation.*
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.ShaftEndObject
import org.eln2.mc.common.content.ThermalWireObject
import org.eln2.mc.common.network.serverToClient.BulkPacketHandlerBlockEntity
import org.eln2.mc.common.network.serverToClient.ClientSidePacketHandlerBuilder
import org.eln2.mc.common.network.serverToClient.sendBulkPacket
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.abs

//#region Model

data class ShaftDrivenReactionOptions(
    val node: FrictionNodeDescription,
    val ratedAngularVelocity: Quantity<AngularVelocity>,
    val drivingTorque: Quantity<Torque>,
    val maxTorque: Quantity<Torque>,
    val breakdownAngularVelocity: Quantity<AngularVelocity>,
    val vessel: ThermalMassDefinition,
    val leakage: ConnectionParameters,
    val breakdownTemperature: Quantity<Temperature>,
    val minimumDrive: Double,
    val tankCapacity: Double
) {
    val minimumAngularVelocity get() = Quantity(!ratedAngularVelocity * minimumDrive, RADIAN_PER_SECOND)

    fun drive(speed: Double) = (abs(speed) / !ratedAngularVelocity).coerceIn(0.0, 1.0)

    fun torque(speed: Double, fill: Double): Double {
        val relativeSpeed = speed / !ratedAngularVelocity

        return !drivingTorque * fill * relativeSpeed * relativeSpeed
    }
}

enum class ShaftDrivenReactionStatus(val translationKey: String) {
    NoCharge("no_charge"),
    OutputFull("output_full"),
    NotTurning("not_turning"),
    TooCold("too_cold"),
    TooHot("too_hot"),
    Reacting("reacting");

    val component: Component
        get() = Component.translatable("waila.$MODID.shaft_driven_reaction_status.$translationKey")
}

data class ShaftDrivenReactionState(
    val fluid: FluidStack,
    val fill: Double,
    val drive: Double,
    val temperature: Double,
    val hasSolid: Boolean,
    val isReacting: Boolean
) {
    fun isCloseTo(other: ShaftDrivenReactionState) =
        isReacting == other.isReacting &&
            hasSolid == other.hasSolid &&
            fluid.fluid.isSame(other.fluid.fluid) &&
            fill.approxEq(other.fill, TOLERANCE) &&
            drive.approxEq(other.drive, TOLERANCE) &&
            temperature.approxEq(other.temperature, TEMPERATURE_TOLERANCE)

    companion object {
        private const val TOLERANCE = 0.02
        private const val TEMPERATURE_TOLERANCE = 10.0

        val EMPTY = ShaftDrivenReactionState(FluidStack.EMPTY, 0.0, 0.0, !STANDARD_TEMPERATURE, false, false)

        fun serialize(state: ShaftDrivenReactionState, buffer: FriendlyByteBuf) {
            buffer.writeFluidStack(state.fluid)
            buffer.writeFloat(state.fill.toFloat())
            buffer.writeFloat(state.drive.toFloat())
            buffer.writeFloat(state.temperature.toFloat())
            buffer.writeBoolean(state.hasSolid)
            buffer.writeBoolean(state.isReacting)
        }

        fun deserialize(buffer: FriendlyByteBuf) = ShaftDrivenReactionState(
            buffer.readFluidStack(),
            buffer.readFloat().toDouble(),
            buffer.readFloat().toDouble(),
            buffer.readFloat().toDouble(),
            buffer.readBoolean(),
            buffer.readBoolean()
        )
    }
}

//#endregion

//#region Cell

class ShaftDrivenReactionCell(
    ci: CellCreateInfo,
    override val kineticMap: MonopoleMap,
    override val thermalMap: MonopoleMap,
    val options: ShaftDrivenReactionOptions
) : Cell(ci), SidedKineticMonoMapped<ShaftDrivenReactionCell>, SidedThermalMonoMapped<ShaftDrivenReactionCell> {
    override val kineticSize: KineticSize
        get() = KineticSize.Standard

    override val thermalSize: ThermalSize
        get() = ThermalSize.Any

    @SimObject
    val kinetic = ShaftEndObject(this, options.node, options.maxTorque)

    @SimObject
    val thermal = ThermalWireObject(this, options.vessel(), options.leakage)

    @Behavior
    val kineticBreakdown = KineticBreakdownBehavior.create(options.breakdownAngularVelocity, this) {
        kinetic.node.angularVelocity
    }

    @Behavior
    val stress = KineticStressBehavior.create(options.maxTorque, this) {
        kinetic.node.extension.impulse / kinetic.node.simulation.dt
    }

    @Behavior
    val thermalBreakdown = ThermalBreakdownBehavior.create(
        options.breakdownTemperature, this, thermal.thermalBody::temperature
    )

    @CrossThreadAccess @Volatile
    var fill = 0.0

    @CrossThreadAccess @Volatile
    var reactionPower = Quantity<Power>(0.0)

    val temperature get() = thermal.thermalBody.temperature

    @Replicator
    fun replicator(target: ShaftDrivenReactionBlockEntity) = InternalKineticReplicatorBehavior(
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
        val load = options.torque(kinetic.node.angularVelocity, fill)
        val friction = options.node.frictionDescription

        kinetic.node.coulombFriction = !friction.coulombFriction + load
        kinetic.node.staticFriction = !friction.staticThreshold + load

        thermal.thermalBody.energy = Quantity(!thermal.thermalBody.energy + !reactionPower * dt)

        if (!kinetic.node.angularVelocity.approxEq(0.0)) {
            setChanged()
        }
    }

    @OnServerThread
    override fun onContainerUnloading() {
        super.onContainerUnloading()
        reactionPower = Quantity(0.0)
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? ShaftDrivenReactionBlockEntity)?.update(dt)
    }
}

//#endregion

//#region Block

/**
 * Lets its charge react while a shaft turns it and the temperature is inside the window of the recipe.
 * The heat comes from outside.
 * */
abstract class ShaftDrivenReactionBlockEntity(
    pos: BlockPos,
    state: BlockState,
    type: BlockEntityType<*>,
    val options: ShaftDrivenReactionOptions,
    recipeType: RecipeType<ReactingRecipe>
) : CellBlockEntity<ShaftDrivenReactionCell>(pos, state, type),
    MachineBlockEntity,
    BulkPacketHandlerBlockEntity,
    ComponentDisplay
{
    private val process = ReactionProcess(this, recipeType, options.tankCapacity)
    private var sentState = ShaftDrivenReactionState.EMPTY

    val recipe get() = process.recipe
    val progress get() = process.progress
    val tanks get() = process.tanks
    val inventory get() = process.inventory

    var status = ShaftDrivenReactionStatus.NoCharge
        private set

    val menuData = ReactionMenuData()

    private val itemLazy = LazyOptional.of { ReactionItemHandler(inventory) }

    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    @ClientOnly
    val rotation = BasicKineticPart.RenderStateImpl()

    @ClientOnly
    var state = ShaftDrivenReactionState.EMPTY
        private set

    @ClientOnly
    protected abstract val soundEvent: SoundEvent

    @ClientOnly
    protected abstract val soundInfo: SoundInfo

    @ClientOnly
    private val sound = MachineSound(this, { soundEvent }, { soundInfo })

    /**
     * The share of the driving torque that the current charge needs.
     * */
    protected open val load: Double get() = tanks.fill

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
        process.updateRecipe()

        val drive = options.drive(cell.kinetic.node.angularVelocity)

        status = evaluateStatus(drive)
        react(drive, dt)
        cell.fill = load

        menuData.temperature = cell.temperature
        menuData.drive = drive
        menuData.status = status.ordinal
        process.updateMenu(menuData)
        onUpdated()

        sendState(
            ShaftDrivenReactionState(
                tanks.contents.maxBy { it.amount }.quantized(),
                tanks.fill,
                drive,
                !cell.temperature,
                !inventory.input.isEmpty,
                status == ShaftDrivenReactionStatus.Reacting
            )
        )
    }

    @ServerOnly
    protected open fun onUpdated() { }

    @ServerOnly
    protected open fun onFinished() { }

    private fun evaluateStatus(drive: Double): ShaftDrivenReactionStatus {
        val recipe = this.recipe
            ?: return ShaftDrivenReactionStatus.NoCharge

        return when {
            !process.hasSpace -> ShaftDrivenReactionStatus.OutputFull
            drive < options.minimumDrive -> ShaftDrivenReactionStatus.NotTurning
            cell.temperature < recipe.conditions.minTemperature -> ShaftDrivenReactionStatus.TooCold
            cell.temperature > recipe.conditions.maxTemperature -> ShaftDrivenReactionStatus.TooHot
            else -> ShaftDrivenReactionStatus.Reacting
        }
    }

    private fun react(drive: Double, dt: Double) {
        val recipe = this.recipe

        if (recipe == null || status != ShaftDrivenReactionStatus.Reacting) {
            cell.reactionPower = Quantity(0.0)

            return
        }

        val step = process.react(drive * dt)

        cell.reactionPower = Quantity(
            !recipe.conditions.releasedHeat * drive * step.rate / !recipe.conditions.duration, WATT
        )

        if (step.isBatchFinished) {
            onFinished()
        }
    }

    @ServerOnly
    private fun sendState(state: ShaftDrivenReactionState) {
        if (!state.isCloseTo(sentState)) {
            sentState = state
            sendBulkPacket(ShaftDrivenReactionState::serialize, state)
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
            sendBulkPacket(ShaftDrivenReactionState::serialize, sentState)
        }

        return super.getUpdateTag()
    }

    @ServerOnly
    override fun onDestroyed() = process.dropItems()

    @ClientOnly
    override val clientSidePacketHandlerLazy = createClientSideHandler()

    @ClientOnly
    override fun setupPacketsOnClient(handler: ClientSidePacketHandlerBuilder) {
        handler.withHandler<RotatingKineticState>(RotatingKineticState::deserialize) {
            rotation.load(it)
        }

        handler.withHandler<ShaftDrivenReactionState>(ShaftDrivenReactionState::deserialize) {
            state = it
        }
    }

    @ClientOnly
    override fun clientTick() = sound.tick()

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        process.save(pTag)
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        process.load(pTag)
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(status.component)
        builder.quantity(cell.temperature)

        if (status == ShaftDrivenReactionStatus.NotTurning) {
            builder.translateQuantityRow("minimum_speed", options.minimumAngularVelocity)
        }

        builder.quantity(cell.kinetic.node.angularVelocityQuantity)
        process.submitDisplay(builder)
    }
}

//#endregion

//#region Menu

class ShaftDrivenReactionScreen<M : ReactionMenu>(
    menu: M,
    playerInventory: Inventory,
    title: Component,
    screenOptions: ReactionScreenOptions,
    private val options: ShaftDrivenReactionOptions
) : ReactionScreen<M>(menu, playerInventory, title, screenOptions) {
    override val status get() = ShaftDrivenReactionStatus.entries[menu.data.status].component

    override val driveDescription: Component
        get() = Component.translatable(
            "tooltip.$MODID.reaction.drive",
            (menu.data.drive * 100.0).toInt(),
            options.minimumAngularVelocity.classify()
        )
}

//#endregion
