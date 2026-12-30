package org.eln2.mc.common.grids

import net.minecraft.core.BlockPos
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.ChatFormatting
import net.minecraft.core.particles.SimpleParticleType
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.sounds.SoundEvents
import net.minecraft.sounds.SoundSource
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.DyeColor
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Item
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.level.Level
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.event.entity.player.PlayerInteractEvent
import net.minecraftforge.eventbus.api.Event
import org.ageseries.libage.data.*
import org.ageseries.libage.mathematics.approxEq
import org.ageseries.libage.sim.ConnectionParameters
import org.ageseries.libage.sim.Simulator
import org.ageseries.libage.sim.ThermalMass
import org.ageseries.libage.sim.electrical.ElectricalPin
import org.ageseries.libage.sim.electrical.Resistor
import org.eln2.mc.DEBUGGER_BREAK
import org.eln2.mc.Eln2Config
import org.eln2.mc.MODID
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.common.cells.CellRegistry
import org.eln2.mc.common.cells.foundation.*
import org.eln2.mc.common.content.Milestone
import org.eln2.mc.common.events.schedulePre
import org.eln2.mc.Locators
import org.eln2.mc.OnServerThread
import org.eln2.mc.SortedUUIDPair
import org.eln2.mc.plusAssign
import org.eln2.mc.extensions.*
import org.eln2.mc.getPlayerPOVHitResult
import org.eln2.mc.randomFloat
import java.util.*
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.random.Random
import org.eln2.mc.integration.ComponentDisplay
import org.eln2.mc.integration.ComponentDisplayList

/**
 * Encapsulates information about a grid connection to a remote end point.
 * @param material The material of the grid connection.
 * @param resistance The electrical resistance of the connection, a value dependent on the physical configuration of the game object.
 * */
data class GridConnectionDescription(val material: GridMaterial, val resistance: Double)

/**
 * Cell node that manages a set of terminals, which receive separate grid endpoints.
 * */
class GridNode(val cell: Cell) : UniqueCellNode {
    init {
        cell.lifetimeEvents += this::onBeginDestroy
    }

    /**
     * Gets the terminals used by this grid node cell. The integer is the terminal ID, and the UUID is the endpoint ID of the terminal.
     * */
    val terminals = MutableMapPairBiMap<Int, GridEndpointInfo>()

    /**
     * Takes the terminals from the [gridTerminalSystem] for usage within this cell.
     * This must be done once, when the cell is created. This data is saved and must be the same the next time the grid terminal system is created.
     * */
    fun mapFromGridTerminalSystem(gridTerminalSystem: GridTerminalSystem) {
        check(gridTerminalSystem.instances.keys.none { it in terminals.forward }) {
            "Multiple map from grid terminal system"
        }

        mapMissing(gridTerminalSystem)
    }

    /**
     * Takes the terminals from the [gridTerminalSystem] that this cell doesn't have yet.
     * */
    fun mapMissing(gridTerminalSystem: GridTerminalSystem) {
        val missing = gridTerminalSystem.instances.filterKeys { it !in terminals.forward }

        if (missing.isEmpty()) {
            return
        }

        missing.forEach { (terminalID, terminal) ->
            terminals.add(terminalID, terminal.gridEndpointInfo)
        }

        cell.setChanged()
    }

    /**
     * Iterates over every [GridConnectionCell].
     * */
    inline fun forEachConnectionCell(use: (GridConnectionCell) -> Unit) {
        cell.connections.forEach {
            if (it is GridConnectionCell) {
                use(it)
            }
        }
    }

    /**
     * Gets a list of all [GridConnectionCell]s.
     * */
    fun getConnectionCells() = cell.connections.filterIsInstance<GridConnectionCell>()

    fun collectConnectionCells(results: MutableSet<CellAndContainerHandle>) = forEachConnectionCell {
        results.add(CellAndContainerHandle.captureInScope(it))
    }

    /**
     * Checks if a connection to [remoteEndpointID] exists, between this cell's [terminal] and the other cell's [remoteTerminal].
     * */
    fun hasAnyConnectionWith(terminal: Int, remoteEndpointID: UUID, remoteTerminal: Int) = cell.connections.any {
        val connectionCell = it as? GridConnectionCell
            ?: return@any false

        if(connectionCell.getFullMetadata(cell).terminal != terminal) {
            return@any false
        }

        val other = connectionCell.getOtherCellWithFullMetadata(cell)

        other.terminal == remoteTerminal && other.endpointInfo.id == remoteEndpointID
    }

    /**
     * Destroys all [GridConnectionCell]s.
     * */
    private fun onBeginDestroy(event: Cell_onBeginDestroy) {
        val cells = getConnectionCells()

        cells.forEach {
            it.isRemoving = true
        }

        cells.forEach {
            CellConnections.destroy(it, it.container!!)
        }
    }

    override fun saveNodeData(): CompoundTag {
        val tag = CompoundTag()
        val listTag = ListTag()

        terminals.forward.forEach { (terminal, endpoint) ->
            val entryCompound = CompoundTag()

            entryCompound.putInt(TERMINAL, terminal)
            entryCompound.putUUID(ENDPOINT_ID, endpoint.id)
            entryCompound.putVector3d(ENDPOINT_ATTACHMENT, endpoint.attachment)
            entryCompound.putLocator(ENDPOINT_LOCATOR, endpoint.locator)

            listTag.add(entryCompound)
        }

        tag.put(TERMINALS, listTag)

        return tag
    }

    override fun loadNodeData(tag: CompoundTag) {
        val listTag = tag.getListTag(TERMINALS)

        terminals.clear()

        listTag.forEachCompound { entryCompound ->
            val terminal = entryCompound.getInt(TERMINAL)
            val endpointId = entryCompound.getUUID(ENDPOINT_ID)
            val attachment = entryCompound.getVector3d(ENDPOINT_ATTACHMENT)
            val endpointLocator = entryCompound.getLocator(ENDPOINT_LOCATOR)

            terminals.add(terminal, GridEndpointInfo(endpointId, attachment, endpointLocator))
        }
    }

    companion object {
        private const val TERMINALS = "entries"
        private const val TERMINAL = "terminal"
        private const val ENDPOINT_ID = "endpointID"
        private const val ENDPOINT_LOCATOR = "endpointLocator"
        private const val ENDPOINT_ATTACHMENT = "attachment"
    }
}

class GridConnectionElectricalObject(cell: GridConnectionCell) : ElectricalObject<GridConnectionCell>(cell) {
    private var resistorInternal : Resistor? = null

    val resistor get() = checkNotNull(this.resistorInternal) {
        "Resistor was not set!"
    }

    fun initialize() {
        check(resistorInternal == null) {
            "Re-initialization of electrical grid connection object"
        }

        val resistor = Resistor()
        resistor.resistance = cell.state.connection.resistance
        this.resistorInternal = resistor
    }

    override fun offerPolar(remote: ElectricalObject<*>, neighbor: Locator): ElectricalPin {
        val remoteCell = remote.cell

        return if(remoteCell === cell.cellA) {
            resistor.positive
        }
        else if(remoteCell === cell.cellB) {
            resistor.negative
        }
        else {
            error(DEBUGGER_BREAK("Unrecognised remote cell"))
        }
    }
}

class GridConnectionThermalObject(cell: GridConnectionCell) : ThermalObject<GridConnectionCell>(cell) {
    private var massInternal: ThermalMass? = null

    val mass get() = checkNotNull(this.massInternal) {
        "Thermal mass is not initialized!"
    }

    fun initialize() {
        check(massInternal == null) {
            "Re-initialization of thermal grid connection object"
        }

        val connection = cell.state.connection

        val mass = ThermalMass(
            material = connection.material.physicalMaterial,
            mass = Quantity(connection.material.massPerMeter * connection.cable.arcLength, KILOGRAM)
        )

        cell.environmentData.loadTemperature(mass)

        this.massInternal = mass
    }

    override fun offerComponent(remote: ThermalObject<*>) =
        ThermalComponentInfo(mass, !cell.state.connection.material.conductorArea)

    override fun addComponents(simulator: Simulator) {
        simulator.add(mass)

        val connection = cell.state.connection

        cell.environmentData.connect(
            simulator,
            ConnectionParameters(
                conductance = Quantity(!connection.material.cooling * connection.cable.arcLength, WATT_PER_KELVIN),
                distance = Quantity(0.0, METER)
            ),
            mass
        )
    }
}

/**
 * Represents a connection between two cells that have [GridNode].
 * This is not owned by a game object. It owns its own container.
 * This cell owns the [GridConnection].
 * It will check if [GridConnectionManagerServer] already has a connection between the two endpoints, and if so, it will error out.
 * */
class GridConnectionCell(ci: CellCreateInfo) : Cell(ci), GridConnectionOwner, ComponentDisplay {
    private var stateField: State? = null
    private var dyeColor: DyeColor? = null

    /**
     * Set to true when the connection is being removed or one of the endpoints is being removed.
     * This will prevent validation that will fail.
     * */
    var isRemoving = false

    val state get() = checkNotNull(stateField) {
        "Grid connection cell state was not initialized!"
    }

    private var handle: GridConnectionHandle? = null

    private fun initializeFromStaging(
        level: ServerLevel,
        a: Cell, terminalA: Int,
        b: Cell, terminalB: Int,
        cable: GridConnection,
    ) {
        check(stateField == null) {
            "Multiple initializations"
        }

        check(container == null) {
            "Expected container to not be set when initializing from staging"
        }

        container = StagingContainer(level, a, b)

        val ax = a.requireNode<GridNode>()
        val bx = b.requireNode<GridNode>()

        val endpointA = ax.terminals.forward[terminalA]!!
        val endpointB = bx.terminals.forward[terminalB]!!

        val pair = GridEndpointPair.create(endpointA, endpointB)

        stateField = if(pair.a == endpointA) {
            State(
                cable, pair,
                terminalA, terminalB
            )
        }
        else {
            State(
                cable, pair,
                terminalB, terminalA
            )
        }

        initializeObjects()
    }

    private var cellAField: Cell? = null
    private var cellBField: Cell? = null

    /**
     * Gets the cell of the first endpoint.
     * */
    val cellA get() = checkNotNull(cellAField) {
        "Cell A was not initialized"
    }

    /**
     * Gets the cell of the second endpoint.
     * */
    val cellB get() = checkNotNull(cellBField) {
        "Cell B was not initialized"
    }

    /**
     * Gets the other cell in the pair. [cell] must be either [cellA] or [cellB].
     * @return [cellA], if [cell] is [cellB]. [cellB] is [cell] is [cellA]. Otherwise, error.
     * */
    fun getOtherCell(cell: Cell) = if (cellA === cell) {
        cellB
    } else if (cellB === cell) {
        cellA
    } else {
        error("Expected cell to be one from the pair")
    }

    /**
     * Gets the other cell in the pair.
     * @return [cellA], if [cell] is [cellB]. [cellB] is [cell] is [cellA]. Otherwise, null.
     * */
    fun getOtherCellOrNull(cell: Cell) = if (cellA === cell) {
        cellB
    } else if (cellB === cell) {
        cellA
    } else {
        null
    }

    /**
     * Gets the other cell in the pair, along with grid information. [cell] must be either [cellA] or [cellB].
     * @return [cellA], if [cell] is [cellB]. [cellB] is [cell] is [cellA]. Otherwise, error.
     * */
    fun getOtherCellWithFullMetadata(cell: Cell) = if (cellA === cell) {
        NodeInfo(cellB, state.terminalB, state.pair.b)
    } else if (cellB === cell) {
        NodeInfo(cellA, state.terminalA, state.pair.a)
    } else {
        error("Expected cell $cell to be one from the pair ($cellA or $cellB) to get other")
    }

    /**
     * Gets the information associated with [cell]. The [cell] must be either [cellA] or [cellB].
     * */
    fun getFullMetadata(cell: Cell) = if (cellA === cell) {
        NodeInfo(cellA, state.terminalA, state.pair.a)
    } else if (cellB === cell) {
        NodeInfo(cellB, state.terminalB, state.pair.b)
    } else {
        error("Expected cell $cell to be one from the pair ($cellA or $cellB) to get metadata")
    }

    override fun onBuildStarted() {
        super.onBuildStarted()

        if(isRemoving) {
            return
        }

        check(connections.size == 2) {
            "Grid connection cell did not have the 2 connections!"
        }

        val cell1 = connections[0]
        val cell2 = connections[1]

        val cell1x = cell1.requireNode<GridNode> {
            "$cell1 did not have grid node for connection"
        }

        val cell2x = cell2.requireNode<GridNode> {
            "$cell2 did not have grid node for connection"
        }

        val cell1a = cell1x.terminals.backward[state.pair.a]
        val cell1b = cell1x.terminals.backward[state.pair.b]
        val cell2a = cell2x.terminals.backward[state.pair.a]
        val cell2b = cell2x.terminals.backward[state.pair.b]

        check(cell1a == null || cell1b == null) {
            "Cell 1 had both endpoints"
        }

        check(cell2a == null || cell2b == null) {
            "Cell 2 had both endpoints"
        }

        check(cell1a != null || cell2a != null) {
            "None of the cells had endpoint A"
        }

        check(cell1b != null || cell2b != null) {
            "None of the cells had endpoint B"
        }

        val state = this.state

        cellAField = if(cell1a != null) {
            check(cell1a == state.terminalA) {
                "Mismatched terminals"
            }
            cell1
        }
        else {
            check(cell2a == state.terminalA) {
                "Mismatched terminals"
            }
            cell2
        }

        cellBField = if(cell1b != null) {
            check(cell1b == state.terminalB) {
                "Mismatched terminals"
            }
            cell1
        }
        else {
            check(cell2b == state.terminalB) {
                "Mismatched terminals"
            }
            cell2
        }
    }

    private fun setupPermanent() {
        this.container = PermanentContainer()
        handle = GridConnectionManagerServer.registerPair(graph.level, state.pair, state.connection, this)
    }

    private fun sendRenderUpdates() {
        val handle = checkNotNull(handle) {
            "Expected to have handle to send updates!"
        }

        val material = state.connection.material
        val color = material.thermalColor.evaluateRGBL(thermal.mass.temperature)
        val insulation = dyeColor?.let { MyColor(it.textureDiffuseColors) } ?: material.insulationColor ?: MyColor.WHITE

        handle.options = GridRenderOptions(
            tint = color * insulation,
            brightnessOverride = (color.a / 255.0)
        )
    }

    override fun dye(color: DyeColor): Boolean {
        if (state.connection.material.insulationColor == null || color == dyeColor) {
            return false
        }

        dyeColor = color
        setChanged()
        sendRenderUpdates()

        return true
    }

    override fun submitDisplay(builder: ComponentDisplayList) {
        val connection = state.connection

        builder.quantity(Quantity(abs(electrical.resistor.current), AMPERE))
        builder.quantityDissipated(Quantity(abs(electrical.resistor.power), WATT))
        builder.quantity(thermal.mass.temperature)
        builder.translateQuantityRow("grid_cable_rating", connection.material.ratedCurrent)
        builder.translateQuantityRow("grid_cable_length", Quantity(connection.cable.arcLength, METER))
    }

    override fun onWorldLoadedPreSolver() {
        super.onWorldLoadedPreSolver()
        check(this.container == null)
        check(this.handle == null)
        setupPermanent()
        sendRenderUpdates()
    }

    override fun saveCellData(): CompoundTag {
        val state = this.state

        val tag = CompoundTag()

        tag.put(PAIR, state.pair.toNbt())
        tag.putResourceLocation(MATERIAL, state.connection.material.id)
        tag.putInt(TERMINAL_A, state.terminalA)
        tag.putInt(TERMINAL_B, state.terminalB)
        tag.putQuantity(TEMPERATURE, thermal.mass.temperature)

        if (state.connection.cable is WallCable) {
            tag.put(WALL_CABLE, state.connection.cable.toNbt())
        }

        dyeColor?.let { tag.putInt(DYE_COLOR, it.id) }

        return tag
    }

    override fun loadCellData(tag: CompoundTag) {
        check(stateField == null) {
            "Loading but already initialized!"
        }

        val pair = GridEndpointPair.fromNbt(tag.getCompound(PAIR))
        val material = GridMaterials.getMaterial(tag.getResourceLocation(MATERIAL))
        val terminalA = tag.getInt(TERMINAL_A)
        val terminalB = tag.getInt(TERMINAL_B)

        val connection = if (tag.contains(WALL_CABLE)) {
            GridConnection(Cable3dA.fromNbt(tag.getCompound(WALL_CABLE)), material)
        }
        else {
            GridConnection.create(pair, material)
        }

        this.stateField = State(
            connection,
            pair,
            terminalA,
            terminalB
        )

        if (tag.contains(DYE_COLOR)) {
            dyeColor = DyeColor.byId(tag.getInt(DYE_COLOR))
        }

        initializeObjects()

        thermal.mass.temperature = tag.getQuantity(TEMPERATURE)
        savedTemperature = thermal.mass.temperature
        sentTemperature = thermal.mass.temperature
    }

    @SimObject
    val electrical = GridConnectionElectricalObject(this)

    @SimObject
    val thermal = GridConnectionThermalObject(this)

    @Behavior
    val dielectricBreakdown = DielectricBreakdownBehavior.create(this) {
        burst()
    }

    private fun initializeObjects() {
        electrical.initialize()
        thermal.initialize()

        val breakdownPotential = state.connection.material.breakdownPotential

        if (breakdownPotential != null) {
            dielectricBreakdown.addPort(electrical.resistor, null, !breakdownPotential)
        }
    }

    override fun subscribe(subscribers: SubscriberCollection<SimulationPhase>) {
        subscribers.addPre(this::simulationTick)
    }

    private var savedTemperature: Quantity<Temperature> = Quantity(-1.0, KELVIN)
    private var sentTemperature: Quantity<Temperature> = Quantity(-1.0, KELVIN)
    private var isMelting = false

    private fun simulationTick(dt: Double, phase: SimulationPhase) {
        if(isMelting) {
            return
        }

        thermal.mass.energy += abs(electrical.resistor.power) * dt

        val temperature = thermal.mass.temperature

        setChangedIf(!temperature.value.approxEq(!savedTemperature, TEMPERATURE_SAVE_EPS)) {
            savedTemperature = temperature
        }

        if(handle != null && !temperature.value.approxEq(!sentTemperature, TEMPERATURE_SEND_EPS)) {
            sentTemperature = temperature
            sendRenderUpdates()
        }

        if(thermal.mass.temperature > state.connection.material.meltingTemperature) {
            melt()
        }
    }

    private fun melt() {
        isMelting = true

        schedulePre(0) {
            val cable = state.connection.cable
            val level = graph.level

            if (burst()) {
                val (centerX, centerY, centerZ) = cable.spline.evaluate(0.5)
                Milestone.CableMelted.reachNear(level, Vec3(centerX, centerY, centerZ))
            }
        }
    }

    @OnServerThread
    private fun burst(): Boolean {
        if (isBeingRemoved) {
            return false
        }

        val material = state.connection.material
        val cable = state.connection.cable
        val level = graph.level

        isRemoving = true
        CellConnections.destroy(this, this.container!!)

        val numberOfParticles = ceil(cable.arcLength * material.explosionParticlesPerMeter).toInt()

        repeat(numberOfParticles) {
            fun add(type: SimpleParticleType) {
                val (px, py, pz) = cable.spline.evaluate(Random.nextDouble(0.0, 1.0))

                level.sendParticles(
                    type,
                    px, py, pz,
                    1,
                    0.0, 0.0, 0.0,
                    Random.nextDouble(0.5, 2.0)
                )
            }

            add(ParticleTypes.FLAME)
            add(ParticleTypes.LARGE_SMOKE)
        }

        cable.blocks.forEach {
            level.playSound(
                null,
                it,
                SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS,
                randomFloat(0.9f, 1.0f), randomFloat(0.8f, 1.1f),
            )
        }

        return true
    }

    override fun cutWithPliers(player: ServerPlayer, pliers: GridCablePliersItem) : Boolean {
        isRemoving = true
        CellConnections.destroy(this, this.container!!)
        return true
    }

    override fun loseSupport(position: BlockPos) {
        if (isRemoving || isBeingRemoved) {
            return
        }

        val level = graph.level

        isRemoving = true
        CellConnections.destroy(this, this.container!!)
        GridMaterials.dropCable(level, Vec3.atCenterOf(position), state.connection)
    }

    override fun onDestroyed() {
        super.onDestroyed()
        handle?.remove()
    }

    data class State(
        val connection: GridConnection,
        val pair: GridEndpointPair,
        val terminalA: Int,
        val terminalB: Int
    )

    data class NodeInfo(
        val cell: Cell,
        val terminal: Int,
        val endpointInfo: GridEndpointInfo
    )

    // Skip the sided checks:

    override fun electricalObjectPredicate(remote: ElectricalObject<*>): Boolean {
        return true
    }

    override fun cellConnectionPredicate(remote: Cell): Boolean {
        return true
    }

    /**
     * Fake container used when staging the connections.
     * */
    inner class StagingContainer(val level: ServerLevel, val a: Cell, val b: Cell) : CellContainer {
        override fun getCells() = listOf(this@GridConnectionCell)

        override fun neighborScan(actualCell: Cell) = listOf(
            CellAndContainerHandle.captureInScope(a),
            CellAndContainerHandle.captureInScope(b)
        )

        override val manager = CellGraphManager.getFor(level)
    }

    /**
     * Fake container used throughout the lifetime of the cell.
     * */
    inner class PermanentContainer : CellContainer {
        override fun getCells() = listOf(this@GridConnectionCell)

        override fun neighborScan(actualCell: Cell) = listOf(
            CellAndContainerHandle.captureInScope(this@GridConnectionCell.cellA),
            CellAndContainerHandle.captureInScope(this@GridConnectionCell.cellB)
        )

        override val manager: CellGraphManager
            get()  {
                check(this@GridConnectionCell.hasGraph) {
                    "Requires graph for permanent container"
                }

                return this@GridConnectionCell.graph.manager
            }
    }

    companion object {
        private const val MATERIAL = "material"
        private const val TERMINAL_A = "termA"
        private const val TERMINAL_B = "termB"
        private const val TEMPERATURE = "temperature"
        private const val PAIR = "pair"
        private const val WALL_CABLE = "wallCable"
        private const val DYE_COLOR = "dyeColor"

        private const val TEMPERATURE_SAVE_EPS = 0.1
        private const val TEMPERATURE_SEND_EPS = 5.0

        fun createStaging(
            cellA: Cell,
            cellB: Cell,
            level: ServerLevel,
            endpointA: UUID,
            terminalA: Int,
            endpointB: UUID,
            terminalB: Int,
            cable: GridConnection,
        ) : GridConnectionCell {
            val locator =  Locators.buildLocator {
                it.put(GRID_ENDPOINT_PAIR, SortedUUIDPair.create(endpointA, endpointB))
                it.put(
                    BLOCK_RANGE, Pair(
                        cellA.locator.requireLocator(BLOCK) {
                            "Grid connection requires block locator A"
                        },
                        cellB.locator.requireLocator(BLOCK) {
                            "Grid connection requires block locator B"
                        }
                    )
                )
            }

            val cell = CellRegistry.GRID_CONNECTION.get().create(locator, CellEnvironment.evaluate(level, locator))

            cell.initializeFromStaging(
                level,
                cellA, terminalA,
                cellB, terminalB,
                cable
            )

            return cell
        }

        fun beginStaging(
            terminalA: CellTerminal,
            terminalB: CellTerminal,
            level: ServerLevel,
            cable: GridConnection,
        ) {
            val cell = createStaging(
                terminalA.cell,
                terminalB.cell,
                level,
                terminalA.gridEndpointInfo.id,
                terminalA.terminalID,
                terminalB.gridEndpointInfo.id,
                terminalB.terminalID,
                cable
            )

            terminalA.stagingCell = cell
            terminalB.stagingCell = cell
        }

        fun endStaging(
            terminalA: CellTerminal,
            terminalB: CellTerminal,
        ) {
            check(terminalA.stagingCell === terminalB.stagingCell)
            val cell = checkNotNull(terminalA.stagingCell)
            check(cell.container is StagingContainer)
            CellConnections.insertFresh(cell.container!!, cell)
            terminalA.stagingCell = null
            terminalB.stagingCell = null
            cell.setupPermanent()

            check(terminalA.cell.graph === terminalB.cell.graph) {
                "Staging failed - terminals did not have same graph"
            }

            check(terminalA.cell.graph === cell.graph) {
                "Staging failed - connection did not have expected graph"
            }
        }
    }
}

/**
 * Holds information about a remote [GridTerminal], in captured form (doesn't keep a reference to the [GridTerminal]
 * @param endpointInfo The [GridTerminal.gridEndpointInfo] of the remote terminal.
 * @param snapshot A capture of the remote terminal, that can be restored to fetch the terminal from the world.
 * */
data class GridPeer(val endpointInfo: GridEndpointInfo, val snapshot: CompoundTag)

/**
 * Item used to make a grid cable between two terminals.
 * @param material The material used by the connection.
 * @param itemsPerMeter The number of items per meter (along arc) of cable.
 * */
open class GridCableItem(val material: GridMaterial, val itemsPerMeter: Int) : Item(Properties()) {
    /**
     * Gets the number of cable items needed for the connection with [arcLength].
     * */
    fun getNumberOfItems(arcLength: Double) = max(1, ceil(arcLength * itemsPerMeter).toInt())

    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag,
    ) {
        super.appendHoverText(pStack, pLevel, pTooltipComponents, pIsAdvanced)

        pTooltipComponents.add(
            Component.translatable(
                "tooltip.eln2.grid_cable.rating",
                Eln2Config.clientConfig.classifyWithOverride(material.ratedCurrent),
                Eln2Config.clientConfig.classifyWithOverride(Quantity(material.resistancePerMeter * 1000.0, OHM))
            ).withStyle(ChatFormatting.GRAY)
        )

        if (material.breakdownPotential != null) {
            pTooltipComponents.add(
                Component.translatable(
                    "tooltip.eln2.grid_cable.breakdown",
                    Eln2Config.clientConfig.classifyWithOverride(material.breakdownPotential)
                ).withStyle(ChatFormatting.GRAY)
            )
        }

        if (material.insulationColor != null) {
            pTooltipComponents.add(
                Component.translatable("tooltip.eln2.grid_cable.dye").withStyle(ChatFormatting.GRAY)
            )
        }
    }

    override fun use(pLevel: Level, pPlayer: Player, pUsedHand: InteractionHand): InteractionResultHolder<ItemStack> {
        val stack = pPlayer.getItemInHand(pUsedHand)

        if (pLevel !is ServerLevel) {
            return InteractionResultHolder.fail(stack)
        }

        val laying = GridCableLaying.load(stack)
        val target = GridTerminalHandle.pick(pLevel, pPlayer)

        val error = when {
            laying == null -> begin(pPlayer, stack, target)
            pPlayer.isSecondaryUseActive -> takeBack(pPlayer, stack, laying)
            target == null -> addCorner(pLevel, pPlayer, stack, laying)
            else -> finish(pLevel, pPlayer, stack, laying, target)
        } ?: return InteractionResultHolder.success(stack)

        pPlayer.displayClientMessage(error, true)

        return InteractionResultHolder.fail(stack)
    }

    /**
     * Keeps the block from opening its menu when the click is meant for the cable.
     * */
    fun onRightClickBlock(event: PlayerInteractEvent.RightClickBlock) {
        if (GridCableLaying.load(event.itemStack) != null || GridTerminalHandle.pick(event.level, event.entity) != null) {
            event.useBlock = Event.Result.DENY
        }
    }

    private fun message(name: String, vararg arguments: Any) =
        Component.translatable("message.$MODID.grid_cable.$name", *arguments)

    private fun begin(player: Player, stack: ItemStack, target: GridTerminalHandle?): Component? {
        if (target == null) {
            return message("no_terminal")
        }

        if (!(target.terminal as GridTerminalServer).acceptsMaterial(player, material)) {
            return message("wrong_terminal")
        }

        GridCableLaying(target.toNbt()).saveTo(stack)
        player.displayClientMessage(
            message(
                if (material.category.wallRadius == null || target.hangsCables) {
                    "started_hanging"
                }
                else {
                    "started_wall"
                }
            ),
            true
        )

        return null
    }

    private fun takeBack(player: Player, stack: ItemStack, laying: GridCableLaying): Component? {
        if (laying.corners.isEmpty()) {
            stack.tag = null
            player.displayClientMessage(message("cancelled"), true)
        }
        else {
            laying.copy(corners = laying.corners.dropLast(1)).saveTo(stack)
        }

        return null
    }

    private fun addCorner(level: ServerLevel, player: Player, stack: ItemStack, laying: GridCableLaying): Component? {
        val start = GridTerminalHandle.restoreImmediate(level, laying.start) ?: return loseStart(stack)
        val radius = material.category.wallRadius.takeUnless { start.hangsCables } ?: return message("no_terminal")

        if (laying.corners.size >= GridCableLaying.MAX_CORNERS) {
            return message("too_many_corners")
        }

        val corner = getPlayerPOVHitResult(level, player)
            .takeIf { it.type == HitResult.Type.BLOCK }
            ?.let { WallCablePlacement.findCorner(level, it, radius) }
            ?: return message("no_surface")

        WallCablePlacement(level, radius, WallCableEnd(start), WallCableEnd(corner, radius)).create(laying.corners)
            ?: return message("blocked")

        laying.copy(corners = laying.corners + corner).saveTo(stack)

        return null
    }

    private fun finish(
        level: ServerLevel, player: Player, stack: ItemStack, laying: GridCableLaying, target: GridTerminalHandle
    ): Component? {
        val start = GridTerminalHandle.restoreImmediate(level, laying.start) ?: return loseStart(stack)

        if (!(target.terminal as GridTerminalServer).acceptsMaterial(player, material)) {
            return message("wrong_terminal")
        }

        if (target.isSameContainer(start)) {
            return message("same_device")
        }

        if (start.isConnectedWith(target)) {
            return message("already_connected")
        }

        val connection = createConnection(level, start, laying.corners, target) ?: return message("blocked")
        val numberOfItems = getNumberOfItems(connection.cable.arcLength)

        if (!player.isCreative && numberOfItems > stack.count) {
            return message("not_enough", numberOfItems)
        }

        start.connect(level, target, connection)
        GridCableDyeing.dye(level, player, connection, player.offhandItem)
        stack.tag = null

        if (!player.isCreative) {
            stack.shrink(numberOfItems)
        }

        player.displayClientMessage(message("connected"), true)

        return null
    }

    private fun loseStart(stack: ItemStack): Component {
        stack.tag = null

        return message("start_gone")
    }

    fun createConnection(
        level: Level, start: GridTerminalHandle, corners: List<WallPoint>, end: GridTerminalHandle
    ): GridConnection? {
        val radius = material.category.wallRadius

        if (radius != null && !start.hangsCables && !end.hangsCables) {
            return WallCablePlacement(level, radius, WallCableEnd(start), WallCableEnd(end))
                .create(corners)
                ?.let { GridConnection(it, material) }
        }

        if (corners.isNotEmpty()) {
            return null
        }

        val pair = GridEndpointPair.create(start.terminal.gridEndpointInfo, end.terminal.gridEndpointInfo)

        return GridConnection.create(pair, material)
            .takeUnless { GridCollisions.cablePlacementIntersects(level, it.cable, start, end) }
    }
}

open class GridCablePliersItem : Item(Properties()) {
    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: Level?,
        pTooltipComponents: MutableList<Component>,
        pIsAdvanced: TooltipFlag,
    ) {
        super.appendHoverText(pStack, pLevel, pTooltipComponents, pIsAdvanced)
        pTooltipComponents.add(Component.translatable("tooltip.eln2.grid_pliers.use").withStyle(ChatFormatting.GRAY))
    }

    override fun use(pLevel: Level, pPlayer: Player, pUsedHand: InteractionHand): InteractionResultHolder<ItemStack> {
        val itemStack = pPlayer.getItemInHand(pUsedHand)

        if(pLevel.isClientSide || pUsedHand == InteractionHand.OFF_HAND) {
            return InteractionResultHolder.pass(itemStack)
        }

        val pick = GridCollisions.pick(pLevel, pPlayer.getViewLine())
            ?: return InteractionResultHolder.fail(itemStack)

        val owner = GridConnectionManagerServer.getOwner(pLevel as ServerLevel, pick.first.cable.netID)
            ?: return InteractionResultHolder.fail(itemStack)

        val success = owner.cutWithPliers(pPlayer as ServerPlayer, this)

        return if(success) {
            if(!pPlayer.isCreative) {
                GridMaterials.dropCable(pLevel, pPlayer.position(), pick.first.cable)
            }
            InteractionResultHolder(InteractionResult.SUCCESS, itemStack)
        }
        else {
            InteractionResultHolder(InteractionResult.FAIL, itemStack)
        }
    }
}
