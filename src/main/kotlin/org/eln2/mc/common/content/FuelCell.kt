package org.eln2.mc.common.content

import com.google.common.util.concurrent.AtomicDouble
import dev.engine_room.flywheel.api.visualization.VisualizationContext
import dev.engine_room.flywheel.lib.model.baked.PartialModel
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.capability.IFluidHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.Pole
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.electrical.*
import org.eln2.mc.*
import org.eln2.mc.client.ClientClock
import org.eln2.mc.client.render.foundation.AnimatedMachineVisual
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Hydrogen
import org.eln2.mc.common.content.processing.LitCellMachineBlock
import org.eln2.mc.common.content.processing.MachineBlockEntity
import org.eln2.mc.common.content.processing.MachineSound
import org.eln2.mc.common.content.processing.WorkIndicator
import org.eln2.mc.common.fluids.foundation.DrainOnlyThermalFluidHandler
import org.eln2.mc.common.fluids.foundation.FillOnlyFluidHandler
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.SingleFractionalFluidTank
import org.eln2.mc.common.fluids.foundation.ThermalFluidTank
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3dMask
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max

data class FuelCellOptions(
    private val fuelSupplier: () -> Fluid,
    val fuelEnergy: Quantity<Energy>,
    val waterPerFuel: Double,
    val fuelCapacity: Double,
    val openPotential: Quantity<Potential>,
    val thermoneutralPotential: Quantity<Potential>,
    val resistance: Quantity<Resistance>,
    val ratedCurrent: Quantity<Current>,
    val maxCurrent: Quantity<Current>,
    val breakdownPotential: Quantity<Potential>,
    val throttleTemperature: Quantity<Temperature>,
    val shutdownTemperature: Quantity<Temperature>,
    val breakdownTemperature: Quantity<Temperature>,
    val thermalDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters
) {
    val fuel: Fluid get() = fuelSupplier()

    val fuelPerCharge = !thermoneutralPotential / !fuelEnergy

    val restartAmount = fuelPerCharge * !ratedCurrent * RESTART_TIME

    val ratedPotential = Quantity<Potential>(!openPotential - !resistance * !ratedCurrent)

    val ratedPower = Quantity<Power>(!ratedPotential * !ratedCurrent)

    val ratedHeat = Quantity<Power>((!thermoneutralPotential - !ratedPotential) * !ratedCurrent)

    val ratedFuelFlow = fuelPerCharge * !ratedCurrent

    fun thermalLimit(temperature: Quantity<Temperature>) =
        ((!shutdownTemperature - !temperature) / (!shutdownTemperature - !throttleTemperature)).coerceIn(0.0, 1.0)

    companion object {
        private const val RESTART_TIME = 1.0
    }
}

class FuelCellObject(cell: FuelCellCell) : ElectricalObject<FuelCellCell>(cell) {
    val source = PotentialSource().also { it.potential = 0.0 }

    val stackResistor = Resistor().also {
        it.resistance = !cell.options.resistance * (1.0 - RECTIFIER_SHARE)
    }

    val rectifier = LinearDiode().also {
        it.forwardResistance = !cell.options.resistance * RECTIFIER_SHARE
        it.reverseResistance = RECTIFIER_REVERSE_RESISTANCE
    }

    override fun offerPolar(remote: ElectricalObject<*>) =
        when (cell.electricalMap.evaluateOrNull(cell, remote.cell)) {
            Pole.Positive -> rectifier.negative
            Pole.Negative -> stackResistor.negative
            null -> null
        }

    override fun addComponents(circuit: ElectricalComponentSet) {
        circuit.add(source)
        circuit.add(stackResistor)
        circuit.add(rectifier)
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)
        map.join(stackResistor.positive, source.negative)
        map.join(source.positive, rectifier.positive)
    }

    companion object {
        private const val RECTIFIER_SHARE = 0.1
        private const val RECTIFIER_REVERSE_RESISTANCE = 1e6
    }
}

class FuelCellCell(
    ci: CellCreateInfo,
    override val electricalMap: PoleMap,
    override val thermalMap: MonopoleMap,
    val options: FuelCellOptions
) : Cell(ci), SidedElectricalMapped<FuelCellCell>, SidedThermalMonoMapped<FuelCellCell> {
    enum class Status(val translationKey: String) {
        NoFuel("no_fuel"),
        TooHot("too_hot"),
        Overloaded("overloaded"),
        NoLoad("no_load"),
        Generating("generating");
    }

    override val electricalSize = ElectricalSize.Standard

    override val thermalSize = ThermalSize.Any

    @SimObject
    val electrical = FuelCellObject(this)

    @SimObject
    val thermal = ThermalWireObject(this, options.thermalDefinition(), options.leakage)

    @Behavior
    val thermalBreakdown = ThermalBreakdownBehavior.create(
        options.breakdownTemperature,
        this,
        thermal.thermalBody::temperature
    )

    @Behavior
    val dielectricBreakdown = DielectricBreakdownBehavior.create(this).also {
        it.addPort(electrical.rectifier, !options.breakdownPotential, !options.breakdownPotential)
    }

    @CrossThreadAccess @Volatile
    var availableFuel = 0.0

    @CrossThreadAccess
    private val usedFuel = AtomicDouble()

    @CrossThreadAccess @Volatile
    var isSupplied = false
        private set

    @CrossThreadAccess @Volatile
    var outputCurrent = Quantity<Current>(0.0)
        private set

    @CrossThreadAccess @Volatile
    var outputPotential = Quantity<Potential>(0.0)
        private set

    val outputPower get() = Quantity<Power>(!outputPotential * !outputCurrent)

    private var supply = 0.0
    private var currentLimit = 1.0

    private val thermalLimit get() = options.thermalLimit(thermal.thermalBody.temperature)

    val status: Status
        get() = when {
            !isSupplied -> Status.NoFuel
            thermalLimit < LIMIT_THRESHOLD -> Status.TooHot
            currentLimit < LIMIT_THRESHOLD -> Status.Overloaded
            !outputCurrent < LOAD_THRESHOLD * !options.ratedCurrent -> Status.NoLoad
            else -> Status.Generating
        }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
        subscribers.addPost(this::simulationPost)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addEnd(this::serverEnd)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        val remainingFuel = availableFuel - usedFuel.get()

        isSupplied = if (isSupplied) {
            remainingFuel > 0.0
        }
        else {
            remainingFuel >= options.restartAmount
        }

        val targetSupply = if (isSupplied) {
            1.0
        }
        else {
            0.0
        }

        supply += (targetSupply - supply) * (1.0 - exp(-dt / SUPPLY_TIME_CONSTANT))
        electrical.source.potential = !options.openPotential * supply * currentLimit * thermalLimit
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        val current = max(electrical.rectifier.current, 0.0)
        val potential = electrical.source.potential - current * !options.resistance

        outputCurrent = Quantity(current)
        outputPotential = Quantity(max(potential, 0.0))

        currentLimit = (currentLimit * exp(LIMITER_RATE * (1.0 - current / !options.maxCurrent) * dt))
            .coerceIn(MIN_CURRENT_LIMIT, 1.0)

        if (current <= 0.0) {
            return
        }

        usedFuel.addAndGet(current * dt * options.fuelPerCharge)
        thermal.thermalBody.energy += Quantity((!options.thermoneutralPotential - potential) * current * dt, JOULE)
        setChanged()
    }

    @OnServerThread
    private fun serverEnd(dt: Double, phase: ServerPhase) {
        (container as? PoweredMachine)?.update()
    }

    @OnServerThread
    fun takeUsedFuel() = usedFuel.getAndSet(0.0)

    @OnServerThread
    fun oweFuel(amount: Double) {
        usedFuel.addAndGet(amount)
    }

    override fun saveCellData() = CompoundTag().also {
        it.putDouble(USED_FUEL, usedFuel.get())
    }

    override fun loadCellData(tag: CompoundTag) {
        usedFuel.set(tag.getDouble(USED_FUEL))
    }

    companion object {
        private const val USED_FUEL = "usedFuel"
        private const val SUPPLY_TIME_CONSTANT = 0.3
        private const val LIMITER_RATE = 3.0
        private const val MIN_CURRENT_LIMIT = 0.01
        private const val LIMIT_THRESHOLD = 0.98
        private const val LOAD_THRESHOLD = 0.001
    }
}

class FuelCellBlock(
    val options: FuelCellOptions,
    private val cellProvider: () -> CellProvider<FuelCellCell>
) : LitCellMachineBlock<FuelCellCell>(lightLevel = 0) {
    override val pipelikeMask get() = Base6Direction3dMask.BACK

    override fun getCellProvider() = cellProvider()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = FuelCellBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        fun line(key: String, vararg arguments: Any) = pTooltip.add(
            Component.translatable("tooltip.$MODID.fuel_cell.$key", *arguments).withStyle(ChatFormatting.GRAY)
        )

        line("purpose", options.fuel.fluidType.description)
        line("rating", options.ratedPower.classify(), options.ratedPotential.classify())
        line("heat", options.ratedHeat.classify())
        line("sides")
    }
}

class FuelCellBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<FuelCellCell>(pos, state, BlockRegistry.getBlockEntityType(state.block).get()),
    MachineBlockEntity,
    PoweredMachine,
    ComponentDisplay
{
    private val options = (state.block as FuelCellBlock).options
    private val indicator = WorkIndicator(this)

    val fuelTank = SingleFractionalFluidTank(options.fuelCapacity, { it.isSame(options.fuel) }, ::setChanged)
    val waterTank = ThermalFluidTank(WATER_CAPACITY, { it.isSame(Fluids.WATER) }, ::setChanged)

    private val fuelLazy = LazyOptional.of { FillOnlyFluidHandler(fuelTank) }
    private val waterLazy = LazyOptional.of { DrainOnlyThermalFluidHandler(waterTank) }

    val facing: Direction
        get() = blockState.getValue(HorizontalDirectionalBlock.FACING)

    @ClientOnly
    val isRunning get() = indicator.isLit

    @ClientOnly
    private val sound = MachineSound(this, { Eln2Hydrogen.FUEL_CELL_SOUND.get() }) {
        if (isRunning) {
            SoundInfo(pitch = 1.0, volume = 0.6)
        }
        else {
            SoundInfo.QUIET
        }
    }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> = when {
        cap != ForgeCapabilities.FLUID_HANDLER -> super.getCapability(cap, side)
        side == null || side == Direction.UP -> fuelLazy.cast()
        side == facing || side == Direction.DOWN -> waterLazy.cast()
        else -> LazyOptional.empty()
    }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fuelLazy.invalidate()
        waterLazy.invalidate()
    }

    @OnServerThread
    override fun update() {
        val used = cell.takeUsedFuel()
        val drained = fuelTank.drainFractional(used, IFluidHandler.FluidAction.EXECUTE).amount

        cell.oweFuel(used - drained)
        cell.availableFuel = fuelTank.amount

        waterTank.coolDown(cell.environmentData.ambientTemperature, TICK_DURATION)

        if (drained > 0.0) {
            waterTank.fillThermal(
                FractionalFluidStack(Fluids.WATER, drained * options.waterPerFuel),
                OptionalDouble.wrap(!cell.thermal.thermalBody.temperature),
                IFluidHandler.FluidAction.EXECUTE
            )
        }

        indicator.update(cell.status == FuelCellCell.Status.Generating)
    }

    @ClientOnly
    override fun clientTick() {
        sound.tick()
    }

    @ServerOnly
    override fun onDestroyed() { }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(FUEL, fuelTank.toNbt())
        pTag.put(WATER, waterTank.toNbt())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        fuelTank.loadNbt(pTag.getCompound(FUEL))
        waterTank.loadNbt(pTag.getCompound(WATER))
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(Component.translatable("waila.$MODID.fuel_cell.${cell.status.translationKey}"))
        builder.quantity(cell.outputPotential)
        builder.quantityOutput(cell.outputPower)
        builder.quantity(cell.thermal.thermalBody.temperature)

        listOf(fuelTank, waterTank).filter { !it.isEmpty }.forEach {
            builder.add(it.fluid.fluidType.description.copy().append(": ${it.describeAmount()}"))
        }
    }

    companion object {
        private const val FUEL = "fuel"
        private const val WATER = "water"
        private const val WATER_CAPACITY = 1000.0
        private const val TICK_DURATION = 0.05
    }
}

class FuelCellBlockEntityVisual(
    ctx: VisualizationContext,
    blockEntity: FuelCellBlockEntity,
    partialTick: Float,
    body: PartialModel,
    fanModel: PartialModel
) : AnimatedMachineVisual<FuelCellBlockEntity>(ctx, blockEntity, partialTick) {
    private val fan = createInstance(fanModel)
    private val speed = FramerateIndependentSmoother1d(SPEED_SMOOTHING)
    private var angle = 0.0
    private var previousTime = ClientClock.milliseconds

    override val facing: Direction
        get() = blockEntity.facing

    init {
        createInstance(body).toMachineFrame().setChanged()
        pose()
    }

    override fun spannedSections(): LongSet {
        val result = LongOpenHashSet()

        BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1)).forEach {
            result.add(SectionPos.asLong(it))
        }

        return result
    }

    override fun pose() {
        val time = ClientClock.milliseconds

        speed.update(
            if (blockEntity.isRunning) {
                RATED_SPEED
            }
            else {
                0.0
            }
        )

        angle = (angle + speed.value * (time - previousTime) / 1000.0) % (2.0 * PI)
        previousTime = time

        fan.toMachineFrame()
            .translate(0.5, FAN_HEIGHT, 0.0)
            .rotateZ(angle.toFloat())
            .translate(-0.5, -FAN_HEIGHT, 0.0)
            .setChanged()
    }

    companion object {
        private const val SPEED_SMOOTHING = 0.8
        private const val RATED_SPEED = 14.0
        private const val FAN_HEIGHT = 7.4 / 16.0
    }
}
