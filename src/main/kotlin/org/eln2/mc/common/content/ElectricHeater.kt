@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.common.UnitPreferences
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.extensions.getQuantity
import org.eln2.mc.extensions.putQuantity
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import org.eln2.mc.mathematics.Base6Direction3dMask
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round

data class ResistanceHeaterOptions(
    val minResistance: Quantity<Resistance>,
    val maxResistance: Quantity<Resistance>,
    val defaultResistance: Quantity<Resistance>,
    val breakdownPotential: Quantity<Potential>,
    val breakdownTemperature: Quantity<Temperature>,
    val glowTemperature: Quantity<Temperature>,
    val thermalDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters
)

class ResistanceHeaterCell(
    ci: CellCreateInfo,
    override val electricalMap: PoleMap,
    override val thermalMap: MonopoleMap,
    val options: ResistanceHeaterOptions
) : Cell(ci), SidedElectricalMapped<ResistanceHeaterCell>, SidedThermalMonoMapped<ResistanceHeaterCell> {
    override val electricalSize = ElectricalSize.Standard

    override val thermalSize = ThermalSize.Any

    @SimObject
    val electrical = PolarResistorObject(this, electricalMap).also {
        it.component.resistance = !options.defaultResistance
    }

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
        it.addPort(electrical.component, !options.breakdownPotential, !options.breakdownPotential)
    }

    @CrossThreadAccess @Volatile
    var resistance = options.defaultResistance
        private set

    fun changeResistance(value: Quantity<Resistance>) {
        resistance = Quantity((!value).coerceIn(!options.minResistance, !options.maxResistance))
        setChanged()
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
        subscribers.addPost(this::simulationPost)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addStart(this::serverStart)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        electrical.component.updateResistance(!resistance)
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        thermal.thermalBody.energy += Quantity(electrical.component.power * dt, JOULE)
    }

    @OnServerThread
    private fun serverStart(dt: Double, phase: ServerPhase) {
        (container as? ElectricHeaterBlockEntity<*>)?.updateGlow(
            thermal.thermalBody.temperature,
            options.glowTemperature
        )
    }

    override fun saveCellData() = CompoundTag().also {
        it.putQuantity(RESISTANCE, resistance)
    }

    override fun loadCellData(tag: CompoundTag) {
        resistance = tag.getQuantity(RESISTANCE)
        electrical.component.resistance = !resistance
    }

    companion object {
        private const val RESISTANCE = "resistance"
    }
}

data class ThermostatHeaterOptions(
    val load: RemoteControlledLoadOptions,
    val thermostatBand: Quantity<Temperature>,
    val minSetpoint: Quantity<Temperature>,
    val maxSetpoint: Quantity<Temperature>,
    val defaultSetpoint: Quantity<Temperature>,
    val breakdownTemperature: Quantity<Temperature>,
    val glowTemperature: Quantity<Temperature>,
    val thermalDefinition: ThermalMassDefinition,
    val leakage: ConnectionParameters
) {
    fun thermostatOpening(temperature: Double, setpoint: Double) =
        ((setpoint - temperature) / !thermostatBand).coerceIn(0.0, 1.0)
}

class ThermostatHeaterCell(
    ci: CellCreateInfo,
    electricalMap: PoleMap,
    signalMap: MonopoleMap,
    override val thermalMap: MonopoleMap,
    val options: ThermostatHeaterOptions
) : RemoteControlledLoadCell(ci, electricalMap, signalMap, options.load), SidedThermalMonoMapped<ThermostatHeaterCell> {
    override val thermalSize = ThermalSize.Any

    @SimObject
    val thermal = ThermalWireObject(this, options.thermalDefinition(), options.leakage)

    @Behavior
    val thermalBreakdown = ThermalBreakdownBehavior.create(
        options.breakdownTemperature,
        this,
        thermal.thermalBody::temperature
    )

    @CrossThreadAccess @Volatile
    var setpoint = options.defaultSetpoint
        private set

    val opening get() = options.thermostatOpening(!thermal.thermalBody.temperature, !setpoint)

    override val demandedPower: Double
        get() = !options.load.ratedPower * powerCommand * opening

    override fun consume(energy: Double, dt: Double) {
        thermal.thermalBody.energy += Quantity(energy, JOULE)
    }

    fun changeSetpoint(value: Quantity<Temperature>) {
        setpoint = Quantity((!value).coerceIn(!options.minSetpoint, !options.maxSetpoint))
        setChanged()
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addStart(this::serverStart)
    }

    @OnServerThread
    private fun serverStart(dt: Double, phase: ServerPhase) {
        (container as? ElectricHeaterBlockEntity<*>)?.updateGlow(
            thermal.thermalBody.temperature,
            options.glowTemperature
        )
    }

    override fun saveCellData() = CompoundTag().also {
        it.putQuantity(SETPOINT, setpoint)
    }

    override fun loadCellData(tag: CompoundTag) {
        setpoint = tag.getQuantity(SETPOINT)
    }

    companion object {
        private const val SETPOINT = "setpoint"
    }
}

abstract class ElectricHeaterBlock<C : Cell>(
    private val tooltipKeys: List<String>,
    private val heatSides: Base6Direction3dMask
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

    override val pipelikeMask get() = heatSides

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

    companion object {
        private const val LIGHT_LEVEL = 7
    }
}

class RheostatBlock : ElectricHeaterBlock<ResistanceHeaterCell>(
    listOf("rheostat.purpose", "resistance_heater.resistance"),
    Eln2HeatGenerators.RHEOSTAT_HEAT_SIDES
) {
    override fun getCellProvider() = Eln2HeatGenerators.RHEOSTAT_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = RheostatBlockEntity(pPos, pState)
}

class ResistanceHeaterBlock : ElectricHeaterBlock<ResistanceHeaterCell>(
    listOf("resistance_heater.purpose", "resistance_heater.resistance", "resistance_heater.warning"),
    Eln2HeatGenerators.HEATER_HEAT_SIDES
) {
    override fun getCellProvider() = Eln2HeatGenerators.RESISTANCE_HEATER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = InsulatedHeaterBlockEntity(pPos, pState)
}

class ThermostatHeaterBlock : ElectricHeaterBlock<ThermostatHeaterCell>(
    listOf("electric_heater.purpose", "electric_heater.signal"),
    Eln2HeatGenerators.HEATER_HEAT_SIDES
) {
    override fun getCellProvider() = Eln2HeatGenerators.ELECTRIC_HEATER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = ThermostatHeaterBlockEntity(pPos, pState)
}

abstract class ElectricHeaterBlockEntity<C : Cell>(pos: BlockPos, state: BlockState, type: BlockEntityType<*>) :
    CellBlockEntity<C>(pos, state, type),
    ScrewdriverScrollable,
    ScrewdriverInteractable,
    ComponentDisplay
{
    @ServerOnly
    fun updateGlow(temperature: Quantity<Temperature>, glowTemperature: Quantity<Temperature>) {
        val level = this.level
            ?: return

        val isLit = blockState.getValue(BlockStateProperties.LIT)

        val isGlowing = if (isLit) {
            !temperature > !glowTemperature - GLOW_HYSTERESIS
        }
        else {
            !temperature > !glowTemperature
        }

        if (isLit != isGlowing) {
            level.setBlockAndUpdate(blockPos, blockState.setValue(BlockStateProperties.LIT, isGlowing))
        }
    }

    companion object {
        private const val GLOW_HYSTERESIS = 40.0
    }
}

abstract class ResistanceHeaterBlockEntity(pos: BlockPos, state: BlockState, type: BlockEntityType<*>) :
    ElectricHeaterBlockEntity<ResistanceHeaterCell>(pos, state, type)
{
    @ServerOnly
    override fun scrollScrewdriver(player: ServerPlayer, delta: Double): Boolean {
        val previous = cell.resistance
        val step = round(log10(!previous) * STEPS_PER_DECADE) + delta

        cell.changeResistance(Quantity(10.0.pow(step / STEPS_PER_DECADE)))

        return !(!cell.resistance).approxEq(!previous)
    }

    @ServerOnly
    override fun applyScrewdriver(screwdriver: ScrewdriverItem, context: UseOnContext, configValue: OptionalDouble) {
        val player = context.player
            ?: return

        if (configValue.isPresent) {
            cell.changeResistance(UnitPreferences.interpret(player, configValue.unwrap()))
        }

        player.sendSystemMessage(
            Component.translatable("waila.eln2.set_resistance")
                .append(": ")
                .append(UnitPreferences.classify(player, cell.resistance))
        )
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.translateQuantityRow("set_resistance", cell.resistance)
        builder.quantity(cell.electrical.component.readouts.current)
        builder.quantityInput(cell.electrical.component.readouts.power)
        builder.quantity(cell.thermal.thermalBody.temperature)
    }

    companion object {
        private const val STEPS_PER_DECADE = 10.0
    }
}

class RheostatBlockEntity(pos: BlockPos, state: BlockState) :
    ResistanceHeaterBlockEntity(pos, state, Eln2HeatGenerators.RHEOSTAT_BLOCK_ENTITY.get())

class InsulatedHeaterBlockEntity(pos: BlockPos, state: BlockState) :
    ResistanceHeaterBlockEntity(pos, state, Eln2HeatGenerators.RESISTANCE_HEATER_BLOCK_ENTITY.get())

class ThermostatHeaterBlockEntity(pos: BlockPos, state: BlockState) :
    ElectricHeaterBlockEntity<ThermostatHeaterCell>(pos, state, Eln2HeatGenerators.ELECTRIC_HEATER_BLOCK_ENTITY.get())
{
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

    override fun submitDisplay(builder: ComponentDisplayList) {
        cell.fault?.also {
            builder.add(Component.translatable("waila.$MODID.load_fault.${it.translationKey}"))
        }

        builder.quantity(cell.thermal.thermalBody.temperature)
        builder.translateQuantityRow("fuel_burner_setpoint", cell.setpoint)
        builder.quantityInput(cell.inputPower)
    }

    companion object {
        private const val SETPOINT_STEP = 5.0
    }
}
