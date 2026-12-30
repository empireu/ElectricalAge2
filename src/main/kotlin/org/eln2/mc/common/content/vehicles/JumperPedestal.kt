@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content.vehicles

import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.network.chat.Component
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.lerp
import org.eln2.mc.*
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.UprightHorizontalDirectionCellBlock
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.extensions.eln2StandardBlockProperties
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList
import kotlin.math.max
import kotlin.math.min

/**
 * @param idleShare The share of the rated power that the engine can deliver before it speeds up.
 * @param responseTime The time that the engine needs from idle to full load.
 * @param clampDirection Points from the jaws of the clamps to their handles.
 * @param bodyEdge The offset from a clamp to the place where its cable hangs down in front of the body.
 * */
data class VehicleGeneratorOptions(
    val potential: Quantity<Potential>,
    val ratedPower: Quantity<Power>,
    val efficiency: Double,
    val positiveClamp: Vec3,
    val negativeClamp: Vec3,
    val clampDirection: Vec3,
    val bodyEdge: Vec3? = null,
    val idleShare: Double = 0.2,
    val responseTime: Quantity<Time> = Quantity(1.0, SECOND)
) {
    val clampCenter: Vec3 get() = positiveClamp.lerp(negativeClamp, 0.5)
}

data class JumperPedestalOptions(
    val outputResistance: Quantity<Resistance>,
    val breakdownPotential: Quantity<Potential>,
    val reach: Quantity<Distance>,
    val releaseDistance: Quantity<Distance>
)

class VehicleSupply(val generator: VehicleGeneratorOptions, val engineStrength: Double) {
    val maxPower get() = !generator.ratedPower * engineStrength
}

/**
 * Delivers the power of a vehicle, which has to offer its supply again every tick.
 * */
class JumperPedestalCell(
    ci: CellCreateInfo,
    override val electricalMap: PoleMap,
    val options: JumperPedestalOptions
) : Cell(ci), SidedElectricalMapped<JumperPedestalCell> {
    override val electricalSize = ElectricalSize.Standard

    @SimObject
    val electrical = PowerVoltageSourceObject(this, electricalMap).also {
        it.resistor.resistance = !options.outputResistance
    }

    @Behavior
    val dielectricBreakdown = DielectricBreakdownBehavior.create(this).also {
        it.addPort(electrical.generator, !options.breakdownPotential, !options.breakdownPotential)
    }

    private var offeredSupply: VehicleSupply? = null
    private var supply: VehicleSupply? = null
    private var engineResponse = 0.0
    private var deliveredEnergy = 0.0

    @OnServerThread
    var engineLoad = 0.0
        private set

    @OnServerThread
    var generatedPower = Quantity(0.0, WATT)
        private set

    val isSupplied get() = supply != null

    @OnServerThread
    fun offerSupply(supply: VehicleSupply) {
        offeredSupply = supply
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationPre)
        subscribers.addPost(this::simulationPost)
    }

    override fun subscribeServerThread(subscribers: SubscriberCollection<ServerPhase>) {
        subscribers.addStart(this::serverStart)
    }

    private fun simulationPre(dt: Double, phase: SimulationPhase) {
        val source = electrical.generator
        val supply = this.supply

        if (supply == null) {
            engineResponse = 0.0
            source.targetPower = 0.0
            return
        }

        val maxPotential = !supply.generator.potential

        source.maxPotential = maxPotential

        source.targetPower = if (source.potential > maxPotential * (1.0 + BLOCKING_TOLERANCE)) {
            0.0
        }
        else {
            supply.maxPower * lerp(supply.generator.idleShare, 1.0, engineResponse)
        }

        source.restartIfReversed()
    }

    private fun simulationPost(dt: Double, phase: SimulationPhase) {
        val source = electrical.generator
        val power = max(source.power, 0.0)

        deliveredEnergy += power * dt

        val supply = this.supply
            ?: return

        val target = if (power > source.targetPower * EXHAUSTED_SHARE) {
            1.0
        }
        else {
            min(1.0, power / supply.maxPower * RESPONSE_MARGIN)
        }

        val step = dt / !supply.generator.responseTime

        engineResponse += (target - engineResponse).coerceIn(-step, step)
    }

    @OnServerThread
    private fun serverStart(dt: Double, phase: ServerPhase) {
        generatedPower = Quantity(deliveredEnergy / dt)
        deliveredEnergy = 0.0
        engineLoad = engineResponse
        supply = offeredSupply
        offeredSupply = null

        (container as? JumperPedestalBlockEntity)?.updateClamps()
    }

    companion object {
        private const val BLOCKING_TOLERANCE = 1e-3
        private const val EXHAUSTED_SHARE = 0.98
        private const val RESPONSE_MARGIN = 1.1
    }
}

class JumperPedestalBlock : UprightHorizontalDirectionCellBlock<JumperPedestalCell>(
    eln2StandardBlockProperties().noOcclusion()
) {
    init {
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.ATTACHED, false))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(pBuilder)
        pBuilder.add(BlockStateProperties.ATTACHED)
    }

    override fun getCellProvider() = Eln2Vehicles.JUMPER_PEDESTAL_CELL.get()

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState) = JumperPedestalBlockEntity(pPos, pState)

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)

        listOf("purpose", "use").forEach { key ->
            pTooltip.add(Component.translatable("tooltip.$MODID.jumper_pedestal.$key").withStyle(ChatFormatting.GRAY))
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult {
        if (pHand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS
        }

        if (!pLevel.isClientSide) {
            (pLevel.getBlockEntity(pPos) as? JumperPedestalBlockEntity)?.toggleClamps(pPlayer)
        }

        return InteractionResult.sidedSuccess(pLevel.isClientSide)
    }
}

class JumperPedestalBlockEntity(pos: BlockPos, state: BlockState) :
    CellBlockEntity<JumperPedestalCell>(pos, state, Eln2Vehicles.JUMPER_PEDESTAL_BLOCK_ENTITY.get()),
    ComponentDisplay
{
    @ServerOnly
    var vehicle: VehicleEntity? = null
        get() = field?.takeIf { !it.isRemoved && it.jumperPedestal == blockPos }
        private set

    @ServerOnly
    fun claim(claimant: VehicleEntity): Boolean {
        if ((vehicle ?: claimant) !== claimant) {
            return false
        }

        vehicle = claimant

        return true
    }

    @ServerOnly
    fun toggleClamps(player: Player) {
        val connected = vehicle

        if (connected != null) {
            connected.releaseJumperCables()
            player.displayClientMessage(Component.translatable("message.$MODID.jumper_pedestal.released"), true)
            return
        }

        val reach = !Eln2Vehicles.JUMPER_PEDESTAL_OPTIONS.reach

        val nearest = level!!
            .getEntitiesOfClass(VehicleEntity::class.java, AABB(blockPos).inflate(reach + SEARCH_MARGIN)) {
                it.jumperPedestal == null && it.distanceToJumperPedestal(blockPos) <= reach
            }
            .minByOrNull { it.distanceToJumperPedestal(blockPos) }

        if (nearest == null) {
            player.displayClientMessage(
                Component.translatable("message.$MODID.jumper_pedestal.no_car", "%.0f".format(reach)), true
            )
            return
        }

        if (nearest.isBroken) {
            player.displayClientMessage(Component.translatable("message.$MODID.vehicle.broken"), true)
            return
        }

        nearest.connectJumperCables(blockPos)

        val key = if (nearest.isEngineRunning) {
            "connected"
        }
        else {
            "connected_engine_off"
        }

        player.displayClientMessage(
            Component.translatable("message.$MODID.jumper_pedestal.$key", nearest.displayName), true
        )
    }

    @OnServerThread
    fun updateClamps() {
        val level = this.level
            ?: return

        val isAttached = vehicle != null

        if (blockState.getValue(BlockStateProperties.ATTACHED) != isAttached) {
            level.setBlockAndUpdate(blockPos, blockState.setValue(BlockStateProperties.ATTACHED, isAttached))
        }
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        val vehicle = this.vehicle

        if (vehicle == null) {
            builder.add(Component.translatable("waila.$MODID.jumper_pedestal.no_car"))
            return
        }

        builder.add(vehicle.displayName)

        if (!vehicle.isEngineRunning) {
            builder.add(Component.translatable("waila.$MODID.jumper_pedestal.engine_off"))
        }

        builder.quantityOutput(cell.electrical.generator.readouts.potential)
        builder.quantityOutput(cell.electrical.generator.readouts.current)
        builder.quantityOutput(cell.electrical.generator.readouts.power)
        builder.translatePercent("jumper_pedestal.engine_load", cell.engineLoad)
    }

    companion object {
        private const val SEARCH_MARGIN = 4.0
        private const val SOCKET_SPACING = 3.0 / 16.0
        private const val SOCKET_HEIGHT = 15.0 / 16.0

        /**
         * The place where a jumper cable leaves the pedestal.
         * */
        fun socketPosition(position: BlockPos, facing: Direction, isPositive: Boolean): Vec3 {
            val side = if (isPositive) {
                facing.counterClockWise
            }
            else {
                facing.clockWise
            }

            return Vec3.atBottomCenterOf(position).add(
                side.stepX * SOCKET_SPACING, SOCKET_HEIGHT, side.stepZ * SOCKET_SPACING
            )
        }

        fun facingOf(state: BlockState): Direction = state.getValue(HorizontalDirectionalBlock.FACING)
    }
}
