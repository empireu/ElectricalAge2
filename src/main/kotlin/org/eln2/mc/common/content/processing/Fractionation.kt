@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content.processing

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.Connection
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockAndTintGetter
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.IntegerProperty
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions
import net.minecraftforge.common.capabilities.Capability
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.LazyOptional
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.registries.ForgeRegistries
import org.ageseries.libage.data.*
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.ThermalMass
import org.ageseries.libage.sim.ThermalMassDefinition
import org.eln2.mc.*
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.ThermalWireObject
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.fluids.foundation.BoilingTransformation
import org.eln2.mc.common.fluids.foundation.DrainOnlyThermalFluidHandler
import org.eln2.mc.common.fluids.foundation.FluidTransformationManager
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IThermalFluidHandler
import org.eln2.mc.common.fluids.foundation.PhysicalFluidManager
import org.eln2.mc.common.fluids.foundation.ThermalFluidTank
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import org.eln2.mc.mathematics.Base6Direction3dMask

//#region Plan

data class FractionationOptions(
    val baseDefinition: ThermalMassDefinition,
    val baseLeakage: ConnectionParameters,
    val condenserDefinition: ThermalMassDefinition,
    val condenserLeakage: ConnectionParameters,
    val bypassTemperature: Quantity<Temperature>,
    val bypassConductance: Quantity<ThermalConductance>,
    val breakdownTemperature: Quantity<Temperature>,
    val maxTrays: Int,
    val sectionRate: Double,
    val baseTankCapacity: Double,
    val productTankCapacity: Double,
    val gasTankCapacity: Double
)

class FractionationCut(
    val product: Fluid,
    val yield: Double,
    val drawTemperature: Quantity<Temperature>
)

class FractionationGas(val product: Fluid, val yield: Double)

class FractionationPlan(
    val feed: Fluid,
    val gas: FractionationGas?,
    val cuts: List<FractionationCut>,
    val residue: Fluid,
    val residueYield: Double,
    val baseTemperature: Quantity<Temperature>,
    val baseHeat: Quantity<ForgeFluidEnergyDensity>,
    val condenserHeat: Quantity<ForgeFluidEnergyDensity>
) {
    val condenserTemperature get() = cuts.first().drawTemperature

    companion object {
        fun canFractionate(feed: Fluid) = getFirstStep(getGasStep(feed)?.resultLiquidResidue ?: feed) != null

        private fun getGasStep(feed: Fluid): BoilingTransformation? {
            val boiling = FluidTransformationManager.getTransformations(feed)?.boiling
                ?: return null

            val isPermanentGas = FluidTransformationManager.getTransformations(boiling.resultGas)?.condensation == null

            return boiling.takeIf { it.resultLiquidResidue != null && isPermanentGas }
        }

        private fun getFirstStep(fluid: Fluid): Pair<BoilingStep, Fluid>? {
            val boiling = FluidTransformationManager.getTransformations(fluid)?.boiling
                ?: return null

            val residue = boiling.resultLiquidResidue
                ?: return null

            val condensation = FluidTransformationManager.getTransformations(boiling.resultGas)?.condensation
                ?: return null

            if (condensation.resultGasResidue != null) {
                return null
            }

            val step = BoilingStep(
                boiling.temperature,
                boiling.enthalpy,
                boiling.resultGasProportion / 1000.0,
                condensation.resultLiquid,
                condensation.temperature
            )

            return Pair(step, residue)
        }

        private class BoilingStep(
            val temperature: Quantity<Temperature>,
            val enthalpy: Quantity<ForgeFluidEnergyDensity>,
            val proportion: Double,
            val product: Fluid,
            val drawTemperature: Quantity<Temperature>
        )

        fun create(feed: Fluid, maxCuts: Int, ambientTemperature: Quantity<Temperature>): FractionationPlan? {
            val cuts = ArrayList<FractionationCut>()
            var residue = feed
            var remaining = 1.0
            var latentHeat = 0.0
            var gasHeat = 0.0
            var baseTemperature = !ambientTemperature

            val gas = getGasStep(feed)?.let { step ->
                val share = step.resultGasProportion / 1000.0
                val expansion = PhysicalFluidManager.requireProperties(step.resultGas).gasExpansionFactor

                residue = step.resultLiquidResidue!!
                remaining -= share
                gasHeat = !step.enthalpy
                baseTemperature = max(baseTemperature, !step.temperature)

                FractionationGas(step.resultGas, share * expansion)
            }

            while (cuts.size < maxCuts) {
                val (step, nextResidue) = getFirstStep(residue)
                    ?: break

                cuts.add(FractionationCut(step.product, remaining * step.proportion, step.drawTemperature))
                latentHeat += remaining * !step.enthalpy
                baseTemperature = max(baseTemperature, !step.temperature)
                remaining *= 1.0 - step.proportion
                residue = nextResidue
            }

            if (cuts.isEmpty()) {
                return null
            }

            fun heatCapacity(fluid: Fluid) = !PhysicalFluidManager.requireProperties(fluid).specificHeatCapacity

            val feedHeating = heatCapacity(feed) * (baseTemperature - !ambientTemperature)

            val recoveredHeat = cuts.sumOf {
                it.yield * heatCapacity(it.product) * max(0.0, baseTemperature - !it.drawTemperature)
            }

            return FractionationPlan(
                feed,
                gas,
                cuts,
                residue,
                remaining,
                Quantity(baseTemperature),
                Quantity(latentHeat + gasHeat + max(0.0, feedHeating - recoveredHeat)),
                Quantity(latentHeat)
            )
        }
    }
}

//#endregion

//#region Column

class FractionatingColumn(private val base: FractionatorBaseBlockEntity) {
    enum class Status(val translationKey: String) {
        Incomplete("incomplete"),
        Empty("empty"),
        HeatingUp("heating_up"),
        LimitedByHeat("limited_by_heat"),
        LimitedByCooling("limited_by_cooling"),
        LimitedByFeed("limited_by_feed"),
        LimitedBySize("limited_by_size"),
        ProductFull("product_full");
    }

    var status = Status.Incomplete
        private set

    var plan: FractionationPlan? = null
        private set

    var fullProduct: Fluid? = null
        private set

    var feedRate = 0.0
        private set

    var trays = emptyList<FractionatorTrayBlockEntity>()
        private set

    var condenser: FractionatorCondenserBlockEntity? = null
        private set

    private var sections = emptyList<List<FractionatorDraw>>()
    private var ticksUntilScan = 0
    private var plannedFeed: Fluid = Fluids.EMPTY

    private val options get() = base.cell.options

    fun requestScan() {
        ticksUntilScan = 0
    }

    private fun scan() {
        val level = base.level!!
        val trays = ArrayList<FractionatorTrayBlockEntity>()
        val position = base.blockPos.mutable().move(Direction.UP)

        while (trays.size < options.maxTrays) {
            trays.add(level.getBlockEntity(position) as? FractionatorTrayBlockEntity ?: break)
            position.move(Direction.UP)
        }

        val condenser = level.getBlockEntity(position) as? FractionatorCondenserBlockEntity

        if (trays != this.trays || condenser != this.condenser) {
            this.trays = trays
            this.condenser = condenser
            plannedFeed = Fluids.EMPTY
        }
    }

    private fun updatePlan() {
        val feed = base.feedTank.fluids.firstOrNull()?.fluid
            ?: return

        if (feed == plannedFeed) {
            return
        }

        plannedFeed = feed
        plan = null
        sections = emptyList()

        val condenser = this.condenser
            ?: return

        val plan = FractionationPlan.create(feed, trays.size + 1, base.cell.environmentData.ambientTemperature)
            ?: return

        this.plan = plan
        sections = assignSections(plan, condenser)
    }

    private fun assignSections(
        plan: FractionationPlan,
        condenser: FractionatorCondenserBlockEntity
    ): List<List<FractionatorDraw>> {
        val trayCuts = plan.cuts.size - 1
        val fromTop = trays.asReversed()

        val traySections = List(trayCuts) { cut ->
            fromTop.filterIndexed { index, _ -> index * trayCuts / fromTop.size == cut }
        }

        return listOf(listOf(condenser)) + traySections
    }

    val maxRate: Double
        get() = options.sectionRate * (sections.drop(1).minOfOrNull { it.size } ?: 1)

    fun update(dt: Double) {
        if (ticksUntilScan-- <= 0) {
            ticksUntilScan = SCAN_INTERVAL
            scan()
        }

        coolProducts(dt)
        updatePlan()

        val processed = process(dt)

        feedRate += (processed / dt - feedRate) * RATE_SMOOTHING
    }

    private fun coolProducts(dt: Double) {
        val ambientTemperature = base.cell.environmentData.ambientTemperature

        base.residueTank.coolDown(ambientTemperature, dt)
        trays.forEach { it.tank.coolDown(ambientTemperature, dt) }

        condenser?.also {
            it.tank.coolDown(ambientTemperature, dt)
            it.gasTank.coolDown(ambientTemperature, dt)
        }
    }

    private fun process(dt: Double): Double {
        val condenser = this.condenser

        if (condenser == null || !condenser.hasCell) {
            status = Status.Incomplete
            return 0.0
        }

        val feedStack = base.feedTank.fluids.firstOrNull()
        val plan = this.plan

        if (feedStack == null || plan == null) {
            status = Status.Empty
            return 0.0
        }

        val baseBody = base.cell.thermal.thermalBody
        val condenserBody = condenser.cell.thermal.thermalBody

        if (baseBody.temperature < plan.baseTemperature) {
            status = Status.HeatingUp
            return 0.0
        }

        val byHeat = availableHeat(baseBody, !baseBody.temperature - !plan.baseTemperature) / !plan.baseHeat
        val byCooling = availableHeat(condenserBody, !plan.condenserTemperature - !condenserBody.temperature) /
            !plan.condenserHeat

        val bySize = maxRate * dt
        val byFeed = feedStack.amount
        val byProducts = limitByProducts(plan, condenser)
        val processed = max(0.0, minOf(minOf(byHeat, byCooling, bySize), byFeed, byProducts))

        status = when {
            byProducts <= processed -> Status.ProductFull
            byFeed <= processed -> Status.LimitedByFeed
            byCooling <= processed -> Status.LimitedByCooling
            bySize <= processed -> Status.LimitedBySize
            else -> Status.LimitedByHeat
        }

        if (processed < FractionalFluidStack.EPSILON) {
            return 0.0
        }

        base.takeFeed(processed)

        plan.cuts.forEachIndexed { index, cut ->
            distribute(sections[index], cut, processed * cut.yield)
        }

        plan.gas?.also {
            condenser.gasTank.add(it.product, processed * it.yield, plan.condenserTemperature)
        }

        base.residueTank.add(plan.residue, processed * plan.residueYield, plan.baseTemperature)

        baseBody.energy -= Quantity(processed * !plan.baseHeat, JOULE)
        condenserBody.energy += Quantity(processed * !plan.condenserHeat, JOULE)

        base.cell.setChanged()
        condenser.cell.setChanged()

        return processed
    }

    private fun availableHeat(body: ThermalMass, difference: Double) =
        max(0.0, difference * !body.mass * !body.material.specificHeat)

    private fun limitByProducts(plan: FractionationPlan, condenser: FractionatorCondenserBlockEntity): Double {
        var limit = base.residueTank.spaceFor(plan.residue) / plan.residueYield

        fullProduct = plan.residue

        plan.gas?.also {
            val gasLimit = condenser.gasTank.spaceFor(it.product) / it.yield

            if (gasLimit < limit) {
                limit = gasLimit
                fullProduct = it.product
            }
        }

        plan.cuts.forEachIndexed { index, cut ->
            val cutLimit = sections[index].sumOf { it.tank.spaceFor(cut.product) } / cut.yield

            if (cutLimit < limit) {
                limit = cutLimit
                fullProduct = cut.product
            }
        }

        return limit
    }

    private fun distribute(section: List<FractionatorDraw>, cut: FractionationCut, amount: Double) {
        var remaining = amount

        while (remaining > FractionalFluidStack.EPSILON) {
            val draw = section.maxBy { it.tank.spaceFor(cut.product) }
            val accepted = min(remaining, draw.tank.spaceFor(cut.product))

            if (accepted <= 0.0) {
                return
            }

            draw.tank.add(cut.product, accepted, cut.drawTemperature)
            remaining -= accepted
        }
    }

    fun productOf(draw: FractionatorDraw): Fluid? {
        val index = sections.indexOfFirst { it.contains(draw) }

        return plan?.cuts?.getOrNull(index)?.product
    }

    companion object {
        private const val SCAN_INTERVAL = 10
        private const val RATE_SMOOTHING = 0.05
    }
}

class SingleFluidTank(capacity: Double, private val onTankChanged: (SingleFluidTank) -> Unit) :
    ThermalFluidTank(capacity, { true }, { })
{
    fun add(fluid: Fluid, amount: Double, temperature: Quantity<Temperature>) {
        if (this.fluid != fluid) {
            fluids.clear()
        }

        mix(this.amount, amount, temperature)
        mergeStack(FractionalFluidStack(fluid, amount), false)
        incrementVersion()
    }

    override fun incrementVersion() {
        super.incrementVersion()
        onTankChanged(this)
    }

    override fun toNbt() = CompoundTag().also {
        if (fluids.isNotEmpty()) {
            it.putString(FLUID, ForgeRegistries.FLUIDS.getKey(fluid).toString())
            it.putDouble(AMOUNT, amount)
            saveTemperature(it)
        }
    }

    override fun loadNbt(tag: CompoundTag) {
        fluids.clear()
        loadTemperature(tag)

        if (tag.contains(FLUID)) {
            val fluid = ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(tag.getString(FLUID)))

            if (fluid != null && fluid != Fluids.EMPTY) {
                fluids.add(FractionalFluidStack(fluid, tag.getDouble(AMOUNT)))
            }
        }
    }

    companion object {
        private const val FLUID = "fluid"
        private const val AMOUNT = "amount"
    }
}

//#endregion

//#region Base

class FractionatorBaseCell(ci: CellCreateInfo, val options: FractionationOptions) :
    Cell(ci),
    SidedThermalFLBR<FractionatorBaseCell>
{
    override val thermalSize: ThermalSize
        get() = ThermalSize.Any

    @SimObject
    val thermal = ThermalWireObject(this, options.baseDefinition(), options.baseLeakage)

    @Behavior
    val breakdown = ThermalBreakdownBehavior.create(options.breakdownTemperature, this, thermal.thermalBody::temperature)

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPost(this::simulationPost)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addStart(this::serverStart)
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        val excess = !thermal.thermalBody.temperature - !options.bypassTemperature

        if (excess > 0.0) {
            thermal.thermalBody.energy -= Quantity(excess * !options.bypassConductance * dt, JOULE)
        }
    }

    @OnServerThread
    private fun serverStart(dt: Double, phase: ServerPhase) {
        (container as? FractionatorBaseBlockEntity)?.column?.update(dt)
    }
}

class FractionatorBaseBlock : UprightHorizontalDirectionCellBlock<FractionatorBaseCell>() {
    override val pipelikeMask get() = Base6Direction3dMask.HORIZONTALS

    override fun getCellProvider() = Eln2Processing.FRACTIONATING_BASE_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = FractionatorBaseBlockEntity(pPos, pState)
}

class FractionatorBaseBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<FractionatorBaseCell>(pos, state, Eln2Processing.FRACTIONATING_BASE_BLOCK_ENTITY.get()),
    ComponentDisplay
{
    val feedTank = SingleFluidTank(Eln2Processing.FRACTIONATION_OPTIONS.baseTankCapacity) { setChanged() }
    val residueTank = SingleFluidTank(Eln2Processing.FRACTIONATION_OPTIONS.baseTankCapacity) { setChanged() }
    val column = FractionatingColumn(this)

    class PortHandler(private val blockEntity: FractionatorBaseBlockEntity) :
        IThermalFluidHandler by blockEntity.residueTank
    {
        override fun isFluidValid(tank: Int, stack: FluidStack) = accepts(stack.fluid)

        private fun accepts(fluid: Fluid) = FractionationPlan.canFractionate(fluid) &&
            blockEntity.feedTank.spaceFor(fluid) > 0.0

        override fun fill(resource: FluidStack, action: IFluidHandler.FluidAction) = if (accepts(resource.fluid)) {
            blockEntity.feedTank.fill(resource, action)
        }
        else {
            0
        }

        override fun fillFractional(resource: FractionalFluidStack, action: IFluidHandler.FluidAction) =
            if (accepts(resource.fluid)) {
                blockEntity.feedTank.fillFractional(resource, action)
            }
            else {
                0.0
            }

        override fun fillThermal(
            resource: FractionalFluidStack,
            temperature: OptionalDouble,
            action: IFluidHandler.FluidAction
        ) = fillFractional(resource, action)
    }

    private val fluidLazy = LazyOptional.of { PortHandler(this) }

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

    fun takeFeed(amount: Double) {
        feedTank.fluids.first().amount -= amount
        feedTank.trim()
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(FEED, feedTank.toNbt())
        pTag.put(RESIDUE, residueTank.toNbt())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        feedTank.loadNbt(pTag.getCompound(FEED))
        residueTank.loadNbt(pTag.getCompound(RESIDUE))
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        val plan = column.plan
        val fullProduct = column.fullProduct

        val status = Component.translatable("waila.$MODID.fractionation.${column.status.translationKey}")

        if (column.status == FractionatingColumn.Status.ProductFull && fullProduct != null) {
            status.append(" ").append(fullProduct.fluidType.description)
        }

        builder.add(Component.translatable("waila.$MODID.fractionation").append(": ").append(status))
        builder.quantity(cell.thermal.thermalBody.temperature)

        if (plan != null) {
            builder.translateQuantityRow("fractionation_temperature", plan.baseTemperature)
        }

        builder.translateRow("fractionation_rate", "%.2f mB/s".format(column.feedRate))
        builder.tankRow("fractionation_feed", feedTank)
        builder.tankRow("fractionation_residue", residueTank)
    }

    companion object {
        private const val FEED = "feed"
        private const val RESIDUE = "residue"
    }
}

private fun ComponentDisplayList.tankRow(key: String, tank: SingleFluidTank) {
    val content = if (tank.fluids.isEmpty()) {
        Component.translatable("waila.$MODID.fractionation_empty")
    }
    else {
        tank.fluid.fluidType.description.copy().append(" ${tank.describeAmount()}")
    }

    this.add(Component.translatable("waila.$MODID.$key").append(": ").append(content))
}

//#endregion

//#region Draws

interface FractionatorDraw {
    val tank: SingleFluidTank
}

object FractionatorSightGlass {
    const val MAX_LEVEL = 4

    val LEVEL: IntegerProperty = IntegerProperty.create("level", 0, MAX_LEVEL)

    fun levelOf(tank: SingleFluidTank) = if (tank.amount < FractionalFluidStack.EPSILON) {
        0
    }
    else {
        ceil(MAX_LEVEL * tank.amount / tank.capacity).toInt().coerceIn(1, MAX_LEVEL)
    }

    fun update(blockEntity: BlockEntity, tank: SingleFluidTank) {
        blockEntity.setChanged()

        val level = blockEntity.level
            ?: return

        if (level.isClientSide) {
            return
        }

        val state = blockEntity.blockState
        val fill = levelOf(tank)

        if (state.hasProperty(LEVEL) && state.getValue(LEVEL) != fill) {
            level.setBlockAndUpdate(blockEntity.blockPos, state.setValue(LEVEL, fill))
        }
    }

    @ClientOnly
    fun getTint(level: BlockAndTintGetter?, position: BlockPos?): Int {
        if (level == null || position == null) {
            return NO_TINT
        }

        val draw = level.getBlockEntity(position) as? FractionatorDraw
            ?: return NO_TINT

        val fluid = draw.tank.fluid

        if (fluid == Fluids.EMPTY) {
            return NO_TINT
        }

        return IClientFluidTypeExtensions.of(fluid).tintColor
    }

    private const val NO_TINT = -1
}

class FractionatorTrayBlock : HorizontalDirectionalBlock(eln2StandardBlockProperties().noOcclusion()), EntityBlock {
    init {
        registerDefaultState(
            stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(FractionatorSightGlass.LEVEL, 0)
        )
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        pBuilder.add(FACING, FractionatorSightGlass.LEVEL)
    }

    override fun getStateForPlacement(pContext: BlockPlaceContext): BlockState =
        defaultBlockState().setValue(FACING, pContext.horizontalDirection)

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = FractionatorTrayBlockEntity(pPos, pState)
}

class FractionatorTrayBlockEntity(pos: BlockPos, state: BlockState) :
    BlockEntity(Eln2Processing.FRACTIONATING_TRAY_BLOCK_ENTITY.get(), pos, state),
    FractionatorDraw,
    ComponentDisplay
{
    override val tank: SingleFluidTank = SingleFluidTank(Eln2Processing.FRACTIONATION_OPTIONS.productTankCapacity) {
        FractionatorSightGlass.update(this, it)
    }

    private val fluidLazy = LazyOptional.of { DrainOnlyThermalFluidHandler(tank) }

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

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(TANK, tank.toNbt())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        tank.loadNbt(pTag.getCompound(TANK))
    }

    override fun getUpdateTag(): CompoundTag = saveWithoutMetadata()

    override fun getUpdatePacket(): ClientboundBlockEntityDataPacket = ClientboundBlockEntityDataPacket.create(this)

    @ClientOnly
    override fun onDataPacket(net: Connection, packet: ClientboundBlockEntityDataPacket) {
        super.onDataPacket(net, packet)
        level?.sendBlockUpdated(blockPos, blockState, blockState, Block.UPDATE_IMMEDIATE)
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.tankRow("fractionation_product", tank)
    }

    companion object {
        private const val TANK = "tank"
    }
}

class FractionatorCondenserCell(ci: CellCreateInfo, val options: FractionationOptions) :
    Cell(ci),
    SidedThermalFLBR<FractionatorCondenserCell>
{
    override val thermalSize: ThermalSize
        get() = ThermalSize.Any

    @SimObject
    val thermal = ThermalWireObject(this, options.condenserDefinition(), options.condenserLeakage)

    @Behavior
    val breakdown = ThermalBreakdownBehavior.create(options.breakdownTemperature, this, thermal.thermalBody::temperature)
}

class FractionatorCondenserBlock : UprightHorizontalDirectionCellBlock<FractionatorCondenserCell>() {
    init {
        registerDefaultState(defaultBlockState().setValue(FractionatorSightGlass.LEVEL, 0))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(pBuilder)
        pBuilder.add(FractionatorSightGlass.LEVEL)
    }

    override val pipelikeMask get() = Base6Direction3dMask.HORIZONTALS

    override fun getCellProvider() = Eln2Processing.FRACTIONATING_CONDENSER_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = FractionatorCondenserBlockEntity(pPos, pState)
}

class FractionatorCondenserBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<FractionatorCondenserCell>(pos, state, Eln2Processing.FRACTIONATING_CONDENSER_BLOCK_ENTITY.get()),
    FractionatorDraw,
    ComponentDisplay
{
    override val tank: SingleFluidTank = SingleFluidTank(Eln2Processing.FRACTIONATION_OPTIONS.productTankCapacity) {
        FractionatorSightGlass.update(this, it)
    }

    val gasTank = SingleFluidTank(Eln2Processing.FRACTIONATION_OPTIONS.gasTankCapacity) { setChanged() }

    private val fluidLazy = LazyOptional.of { DrainOnlyThermalFluidHandler(tank) }
    private val gasLazy = LazyOptional.of { DrainOnlyThermalFluidHandler(gasTank) }

    override fun <T> getCapability(cap: Capability<T>, side: Direction?): LazyOptional<T> =
        if (cap == ForgeCapabilities.FLUID_HANDLER) {
            (if (side == Direction.UP) gasLazy else fluidLazy).cast()
        }
        else {
            super.getCapability(cap, side)
        }

    override fun invalidateCaps() {
        super.invalidateCaps()
        fluidLazy.invalidate()
        gasLazy.invalidate()
    }

    override fun saveAdditional(pTag: CompoundTag) {
        super.saveAdditional(pTag)
        pTag.put(TANK, tank.toNbt())
        pTag.put(GAS, gasTank.toNbt())
    }

    override fun load(pTag: CompoundTag) {
        super.load(pTag)
        tank.loadNbt(pTag.getCompound(TANK))
        gasTank.loadNbt(pTag.getCompound(GAS))
    }

    override fun getUpdateTag(): CompoundTag = CompoundTag().also {
        it.put(TANK, tank.toNbt())
    }

    override fun handleUpdateTag(tag: CompoundTag) {
        tank.loadNbt(tag.getCompound(TANK))
    }

    override fun getUpdatePacket(): ClientboundBlockEntityDataPacket = ClientboundBlockEntityDataPacket.create(this)

    @ClientOnly
    override fun onDataPacket(net: Connection, packet: ClientboundBlockEntityDataPacket) {
        packet.tag?.also { handleUpdateTag(it) }
        level?.sendBlockUpdated(blockPos, blockState, blockState, Block.UPDATE_IMMEDIATE)
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        builder.tankRow("fractionation_product", tank)

        if (gasTank.fluids.isNotEmpty()) {
            builder.tankRow("fractionation_gas", gasTank)
        }

        builder.quantity(cell.thermal.thermalBody.temperature)
    }

    companion object {
        private const val TANK = "tank"
        private const val GAS = "gas"
    }
}

//#endregion
