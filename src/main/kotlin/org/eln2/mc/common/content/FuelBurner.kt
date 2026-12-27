@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.util.RandomSource
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.UseOnContext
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
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.capability.IFluidHandler
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.FramerateIndependentSmoother1d
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.ageseries.libage.sim.electrical.ElectricalComponentSet
import org.ageseries.libage.sim.electrical.ElectricalConnectivityMap
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.*
import org.eln2.mc.common.UnitPreferences
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.fluid.PlayerFluidHandlerProvider
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.fluids.foundation.FillOnlyFluidHandler
import org.eln2.mc.common.fluids.foundation.FluidFuel
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import org.eln2.mc.common.fluids.foundation.SingleFractionalFluidTank
import org.eln2.mc.common.sounds.foundation.SimpleLoopingBlockEntitySoundInstance
import org.eln2.mc.common.sounds.foundation.SoundInfo
import org.eln2.mc.common.sounds.foundation.SoundInstanceTickEvent
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.extensions.formattedPercentNormalized
import org.eln2.mc.extensions.getQuantity
import org.eln2.mc.extensions.putQuantity
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3d
import kotlin.math.min
import kotlin.math.round

data class BasicFuelBurnerOptions(
    val liquidFuelFlow: Double,
    val breakdownTemperature: Quantity<Temperature>,
    val hullDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters,
    val tankCapacity: Double
) {
    fun fullPower(fuel: FluidFuel) = Quantity<Power>(!fuel.liquidHeatingValue * liquidFuelFlow)

    fun flameTemperature(valve: Double, freeBurningTemperature: Double, ambientTemperature: Double) =
        ambientTemperature + valve * (freeBurningTemperature - ambientTemperature)

    fun efficiency(hullTemperature: Double, flameTemperature: Double, ambientTemperature: Double) =
        if (flameTemperature > ambientTemperature) {
            ((flameTemperature - hullTemperature) / (flameTemperature - ambientTemperature)).coerceIn(0.0, 1.0)
        }
        else {
            0.0
        }
}

data class FuelBurnerOptions(
    val ratedPower: Quantity<Power>,
    val flameTemperature: Quantity<Temperature>,
    val thermostatBand: Quantity<Temperature>,
    val minSetpoint: Quantity<Temperature>,
    val maxSetpoint: Quantity<Temperature>,
    val defaultSetpoint: Quantity<Temperature>,
    val breakdownTemperature: Quantity<Temperature>,
    val hullDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters,
    val tankCapacity: Double
) {
    fun thermostatOpening(temperature: Double, setpoint: Double) =
        ((setpoint - temperature) / !thermostatBand).coerceIn(0.0, 1.0)

    fun efficiency(hullTemperature: Double, ambientTemperature: Double) =
        ((!flameTemperature - hullTemperature) / (!flameTemperature - ambientTemperature)).coerceIn(0.0, 1.0)
}

class FuelBurnerSignalObject(cell: FuelBurnerCell) : ElectricalObject<FuelBurnerCell>(cell) {
    val signalResistor = Resistor().also { it.resistance = SIGNAL_COMPARE_RESISTANCE }

    val limit: Double
        get() = if (connections.isEmpty()) {
            1.0
        }
        else {
            (signalResistor.potential / MAX_SIGNAL).coerceIn(0.0, 1.0)
        }

    override fun offerPolar(remote: ElectricalObject<*>) = signalResistor.positive

    override fun addComponents(circuit: ElectricalComponentSet) {
        circuit.add(signalResistor)
    }

    override fun build(map: ElectricalConnectivityMap) {
        super.build(map)
        map.ground(signalResistor.negative)
    }
}

abstract class FluidBurnerCell(
    ci: CellCreateInfo,
    final override val thermalMap: MonopoleMap,
    hullDefinition: ThermalMassDefinition,
    leakage: ConnectionParameters,
    breakdownTemperature: Quantity<Temperature>
) : Cell(ci), SidedThermalMonoMapped<FluidBurnerCell> {
    override val thermalSize: ThermalSize
        get() = ThermalSize.Any

    @SimObject
    val thermal = ThermalWireObject(this, hullDefinition(), leakage)

    @Behavior
    val breakdown = ThermalBreakdownBehavior.create(
        breakdownTemperature,
        this,
        thermal.thermalBody::temperature
    )

    var fuelEnergy = Quantity<Energy>(0.0)
        private set

    var fuelPower = Quantity<Power>(0.0)
        private set

    var heatOutput = Quantity<Power>(0.0)
        private set

    abstract val isBurning: Boolean

    abstract val statusTranslationKey: String

    protected abstract fun updateFiring(temperature: Double): Quantity<Power>

    protected abstract fun efficiency(temperature: Double, ambientTemperature: Double): Double

    protected abstract fun fullPower(fuel: FluidFuel): Quantity<Power>

    protected open fun onRefueled(fuel: FluidFuel) { }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addStart(this::serverStart)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        val temperature = !thermal.thermalBody.temperature
        val fuelBurned = min(!updateFiring(temperature) * dt, !fuelEnergy)
        val heat = fuelBurned * efficiency(temperature, !environmentData.ambientTemperature)

        fuelEnergy -= Quantity(fuelBurned)
        fuelPower = Quantity(fuelBurned / dt)
        heatOutput = Quantity(heat / dt)

        if (fuelBurned > 0.0) {
            thermal.thermalBody.energy += Quantity(heat)
            setChanged()
        }
    }

    @OnServerThread
    private fun serverStart(dt: Double, phase: ServerPhase) {
        val blockEntity = container as? FluidBurnerBlockEntity<*>
            ?: return

        refuel(blockEntity.tank)
        blockEntity.updateFlame(isBurning)
    }

    private fun refuel(tank: SingleFractionalFluidTank) {
        val fuel = FluidFuelManager.getFuel(tank.fluid)
            ?: return

        val missing = !fullPower(fuel) * FUEL_RESERVE_DURATION - !fuelEnergy

        if (missing <= 0.0) {
            return
        }

        val amount = tank.drainFractional(missing / !fuel.heatingValue, IFluidHandler.FluidAction.EXECUTE).amount

        if (amount > 0.0) {
            fuelEnergy += Quantity(!fuel.heatingValue * amount)
            onRefueled(fuel)
            setChanged()
        }
    }

    override fun saveCellData() = CompoundTag().also {
        it.putQuantity(FUEL_ENERGY, fuelEnergy)
    }

    override fun loadCellData(tag: CompoundTag) {
        fuelEnergy = tag.getQuantity(FUEL_ENERGY)
    }

    companion object {
        private const val FUEL_ENERGY = "fuelEnergy"
        private const val FUEL_RESERVE_DURATION = 0.2
    }
}

class BasicFuelBurnerCell(
    ci: CellCreateInfo,
    thermalMap: MonopoleMap,
    val options: BasicFuelBurnerOptions
) : FluidBurnerCell(ci, thermalMap, options.hullDefinition, options.leakage, options.breakdownTemperature) {
    enum class Status(val translationKey: String) {
        Burning("burning"),
        NoFuel("no_fuel"),
        ValveClosed("valve_closed");
    }

    var status = Status.NoFuel
        private set

    var valve = 1.0
        private set

    var fullPower = Quantity<Power>(0.0)
        private set

    var freeBurningTemperature = Quantity<Temperature>(0.0)
        private set

    val flameTemperature: Quantity<Temperature>
        get() = Quantity(
            options.flameTemperature(valve, !freeBurningTemperature, !environmentData.ambientTemperature)
        )

    override val isBurning get() = status == Status.Burning

    override val statusTranslationKey get() = status.translationKey

    fun changeValve(value: Double) {
        valve = value.coerceIn(0.0, 1.0)
        setChanged()
    }

    override fun updateFiring(temperature: Double): Quantity<Power> {
        status = when {
            valve.approxEq(0.0) -> Status.ValveClosed
            fuelEnergy <= Quantity(0.0) -> Status.NoFuel
            else -> Status.Burning
        }

        return if (isBurning) {
            Quantity(!fullPower * valve)
        }
        else {
            Quantity(0.0)
        }
    }

    override fun efficiency(temperature: Double, ambientTemperature: Double) =
        options.efficiency(temperature, !flameTemperature, ambientTemperature)

    override fun fullPower(fuel: FluidFuel) = options.fullPower(fuel)

    override fun onRefueled(fuel: FluidFuel) {
        fullPower = options.fullPower(fuel)
        freeBurningTemperature = fuel.freeBurningTemperature
    }

    override fun saveCellData() = super.saveCellData().also {
        it.putDouble(VALVE, valve)
        it.putQuantity(FULL_POWER, fullPower)
        it.putQuantity(FREE_BURNING_TEMPERATURE, freeBurningTemperature)
    }

    override fun loadCellData(tag: CompoundTag) {
        super.loadCellData(tag)
        valve = tag.getDouble(VALVE)
        fullPower = tag.getQuantity(FULL_POWER)
        freeBurningTemperature = tag.getQuantity(FREE_BURNING_TEMPERATURE)
    }

    companion object {
        private const val VALVE = "valve"
        private const val FULL_POWER = "fullPower"
        private const val FREE_BURNING_TEMPERATURE = "freeBurningTemperature"
    }
}

class FuelBurnerCell(
    ci: CellCreateInfo,
    thermalMap: MonopoleMap,
    val signalMap: MonopoleMap,
    val options: FuelBurnerOptions
) : FluidBurnerCell(ci, thermalMap, options.hullDefinition, options.leakage, options.breakdownTemperature),
    SidedElectrical<FuelBurnerCell>
{
    enum class Status(val translationKey: String) {
        Burning("burning"),
        AtSetpoint("at_setpoint"),
        NoFuel("no_fuel"),
        SwitchedOff("switched_off");
    }

    @SimObject
    val electrical = FuelBurnerSignalObject(this)

    var setpoint = options.defaultSetpoint
        private set

    var status = Status.NoFuel
        private set

    val firingRate get() = fuelPower / options.ratedPower

    override val isBurning get() = status == Status.Burning

    override val statusTranslationKey get() = status.translationKey

    override fun getElectricalSizeOnSide(side: Base6Direction3d, targetCell: Cell) =
        if (signalMap.evaluates(this, targetCell)) {
            ElectricalSize.Signal
        }
        else {
            null
        }

    fun changeSetpoint(value: Quantity<Temperature>) {
        setpoint = Quantity((!value).coerceIn(!options.minSetpoint, !options.maxSetpoint))
        setChanged()
    }

    override fun updateFiring(temperature: Double): Quantity<Power> {
        val opening = options.thermostatOpening(temperature, !setpoint)
        val limit = electrical.limit

        status = when {
            limit.approxEq(0.0, SIGNAL_EPSILON) -> Status.SwitchedOff
            fuelEnergy <= Quantity(0.0) -> Status.NoFuel
            opening.approxEq(0.0) -> Status.AtSetpoint
            else -> Status.Burning
        }

        return if (isBurning) {
            Quantity(!options.ratedPower * opening * limit)
        }
        else {
            Quantity(0.0)
        }
    }

    override fun efficiency(temperature: Double, ambientTemperature: Double) =
        options.efficiency(temperature, ambientTemperature)

    override fun fullPower(fuel: FluidFuel) = options.ratedPower

    override fun saveCellData() = super.saveCellData().also {
        it.putQuantity(SETPOINT, setpoint)
    }

    override fun loadCellData(tag: CompoundTag) {
        super.loadCellData(tag)
        setpoint = tag.getQuantity(SETPOINT)
    }

    companion object {
        private const val SETPOINT = "setpoint"
        private const val SIGNAL_EPSILON = 0.01
    }
}

abstract class FluidBurnerBlock<C : FluidBurnerCell>(
    private val tooltipKeys: List<String>
) : UprightHorizontalDirectionCellBlock<C>(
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

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        tooltipKeys.forEach { key ->
            pTooltip.add(Component.translatable("tooltip.$MODID.$key").withStyle(ChatFormatting.GRAY))
        }
    }

    override fun animateTick(pState: BlockState, pLevel: Level, pPos: BlockPos, pRandom: RandomSource) {
        if (!pState.getValue(BlockStateProperties.LIT)) {
            return
        }

        val facing = pState.getValue(HorizontalDirectionalBlock.FACING)
        val flue = FLUE_OFFSET.yRot(Math.toRadians(180.0 - facing.toYRot()).toFloat())
        val center = pPos.center

        pLevel.addParticle(
            ParticleTypes.SMOKE,
            center.x + flue.x, center.y + flue.y, center.z + flue.z,
            0.0, 0.04, 0.0
        )
    }

    override fun <T : BlockEntity> getTicker(
        pLevel: Level,
        pState: BlockState,
        pBlockEntityType: BlockEntityType<T>
    ): BlockEntityTicker<T>? {
        if (!pLevel.isClientSide) {
            return null
        }

        return BlockEntityTicker { _, _, _, blockEntity ->
            (blockEntity as? FluidBurnerBlockEntity<*>)?.clientTick()
        }
    }

    companion object {
        private const val LIGHT_LEVEL = 11
        private val FLUE_OFFSET = Vec3(0.0, 0.55, -0.1875)
    }
}

class BasicFuelBurnerBlock : FluidBurnerBlock<BasicFuelBurnerCell>(
    listOf("basic_fuel_burner.purpose", "basic_fuel_burner.valve")
) {
    override fun getCellProvider() = Eln2HeatGenerators.BASIC_FUEL_BURNER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = BasicFuelBurnerBlockEntity(pPos, pState)
}

class FuelBurnerBlock : FluidBurnerBlock<FuelBurnerCell>(
    listOf("fuel_burner.purpose", "fuel_burner.signal")
) {
    override fun getCellProvider() = Eln2HeatGenerators.FUEL_BURNER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = FuelBurnerBlockEntity(pPos, pState)
}

abstract class FluidBurnerBlockEntity<C : FluidBurnerCell>(
    pos: BlockPos,
    state: BlockState,
    type: BlockEntityType<*>,
    tankCapacity: Double
) :
    CellBlockEntity<C>(pos, state, type),
    ScrewdriverScrollable,
    ScrewdriverInteractable,
    PlayerFluidHandlerProvider,
    ComponentDisplay
{
    val tank = SingleFractionalFluidTank(tankCapacity, { FluidFuelManager.getFuel(it) != null }, ::setChanged)

    override val playerFluidHandler get() = tank

    private val fluidLazy = LazyOptional.of { FillOnlyFluidHandler(tank) }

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

    @ClientOnly
    private val draftSmoother = FramerateIndependentSmoother1d(0.3)

    @ClientOnly
    private var draftSound: SimpleLoopingBlockEntitySoundInstance<FluidBurnerBlockEntity<C>>? = null

    @ClientOnly
    fun clientTick() {
        if (draftSound != null) {
            return
        }

        draftSound = SimpleLoopingBlockEntitySoundInstance(this, Eln2HeatGenerators.BURNER_DRAFT_SOUND.get()).also {
            it.events.registerHandler<SoundInstanceTickEvent> { _ ->
                val draft = if (blockState.getValue(BlockStateProperties.LIT)) {
                    SOUND_DRAFT
                }
                else {
                    0.0
                }

                draftSmoother.update(draft)
                it.soundInfo = SoundInfo.draft(draftSmoother.value, Eln2HeatGenerators.PRIMITIVE_BURNER_MAX_DRAFT)
            }

            it.registerOnAudioManager()
        }
    }

    @ServerOnly
    fun updateFlame(isBurning: Boolean) {
        val level = this.level
            ?: return

        if (blockState.getValue(BlockStateProperties.LIT) != isBurning) {
            level.setBlockAndUpdate(blockPos, blockState.setValue(BlockStateProperties.LIT, isBurning))
        }
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(TANK, tank.toNbt())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        tank.loadNbt(pTag.getCompound(TANK))
    }

    protected abstract fun submitControls(builder: ComponentDisplayList)

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.add(
            Component.translatable("waila.eln2.fuel_burner_status")
                .append(": ")
                .append(Component.translatable("waila.eln2.fuel_burner_status.${cell.statusTranslationKey}"))
        )

        builder.quantity(cell.thermal.thermalBody.temperature)
        submitControls(builder)
        builder.quantityOutput(cell.heatOutput)

        if (!tank.isEmpty) {
            builder.add(tank.fluid.fluidType.description.copy().append(": ${tank.describeAmount()}"))
        }
    }

    companion object {
        private const val TANK = "tank"
        private const val SOUND_DRAFT = 0.6 * Eln2HeatGenerators.PRIMITIVE_BURNER_MAX_DRAFT
    }
}

class BasicFuelBurnerBlockEntity(pos: BlockPos, state: BlockState) : FluidBurnerBlockEntity<BasicFuelBurnerCell>(
    pos,
    state,
    Eln2HeatGenerators.BASIC_FUEL_BURNER_BLOCK_ENTITY.get(),
    Eln2HeatGenerators.BASIC_FUEL_BURNER_OPTIONS.tankCapacity
) {
    @ServerOnly
    override fun scrollScrewdriver(player: ServerPlayer, delta: Double): Boolean {
        val previous = cell.valve

        cell.changeValve((round(previous / VALVE_STEP) + delta) * VALVE_STEP)

        return cell.valve != previous
    }

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        if (configValue.isPresent) {
            cell.changeValve(configValue.unwrap() / 100.0)
        }

        context.player?.sendSystemMessage(
            Component.translatable("waila.eln2.fuel_burner_valve")
                .append(": ")
                .append(cell.valve.formattedPercentNormalized())
        )
    }

    override fun submitControls(builder: ComponentDisplayList) {
        builder.translatePercent("fuel_burner_valve", cell.valve)

        if (cell.isBurning) {
            builder.translateQuantityRow("fuel_burner_flame_temperature", cell.flameTemperature)
        }
    }

    companion object {
        private const val VALVE_STEP = 0.05
    }
}

class FuelBurnerBlockEntity(pos: BlockPos, state: BlockState) : FluidBurnerBlockEntity<FuelBurnerCell>(
    pos,
    state,
    Eln2HeatGenerators.FUEL_BURNER_BLOCK_ENTITY.get(),
    Eln2HeatGenerators.FUEL_BURNER_OPTIONS.tankCapacity
) {
    @ServerOnly
    override fun scrollScrewdriver(player: ServerPlayer, delta: Double): Boolean {
        val previous = cell.setpoint

        cell.changeSetpoint(Quantity(!previous + delta * SETPOINT_STEP))

        return cell.setpoint != previous
    }

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        val player = context.player
            ?: return

        if (configValue.isPresent) {
            cell.changeSetpoint(UnitPreferences.interpret(player, configValue.unwrap()))
        }

        player.sendSystemMessage(
            Component.translatable("waila.eln2.fuel_burner_setpoint")
                .append(": ")
                .append(UnitPreferences.classify(player, cell.setpoint))
        )
    }

    override fun submitControls(builder: ComponentDisplayList) {
        builder.translateQuantityRow("fuel_burner_setpoint", cell.setpoint)
    }

    companion object {
        private const val SETPOINT_STEP = 5.0
    }
}
