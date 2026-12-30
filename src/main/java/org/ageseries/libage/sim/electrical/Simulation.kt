package org.ageseries.libage.sim.electrical

import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.SECOND
import org.ageseries.libage.sim.electrical.ElectricalNode.Companion.GROUND_ID
import org.ageseries.libage.utils.measureDuration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Representation for an electrical pin. This allows the downstream code to deal with localized pins of components, instead of nodes.
 * The pins that are connected together form a `Pin Star`, which will be converted into an electrical node.
 * */
class ElectricalPin(val component: ElectricalComponent, val symbol: String) {
    companion object {
        private val ID_GENERATOR = AtomicInteger()
    }

    /**
     * Gets the friendly [toString] ID (see [ID_GENERATOR]).
     * */
    val displayId = ID_GENERATOR.getAndIncrement()

    private var nodeInternal: ElectricalNode? = null
    val node get() = if (component.isInSimulation) nodeInternal!! else error("Cannot get node of pin from $component. Not added to simulation!")

    /**
     * Sets the generated electrical node. It can be a real node in the simulation, the ground node, or a virtual node from the optimizer.
     * */
    internal fun setNode(node: ElectricalNode) {
        check(nodeInternal == null) {
            "Tried to set new node for pin $this, but previous simulation wasn't destroyed!"
        }

        nodeInternal = node
    }

    /**
     * Gets the potential of the node.
     * */
    val potential: Double
        get() {
            val node = nodeInternal ?: return 0.0
            return node.potential
        }

    fun simulationDestroyed() {
        nodeInternal = null
    }

    override fun toString() = "Pin$displayId$symbol$component"
}

/**
 * Data holder and stamping rule for electrical components.
 * The pin configuration must be specified (see [Port], which is the most common and probably only useful configuration).
 * */
abstract class ElectricalComponent {
    companion object {
        /**
         * Friendly number generated for each component, used by [toString].
         * Instead of showing `Resistor` + some hash code, we show `Resistor0`, `Resistor1`, `PotentialSource0`, and so on.
         * */
        private val ID_GENERATOR = ConcurrentHashMap<Class<*>, AtomicInteger>()
    }

    /**
     * Gets the friendly [toString] ID (see [ID_GENERATOR]).
     * */
    val displayId = ID_GENERATOR
        .computeIfAbsent(this.javaClass) { AtomicInteger() }
        .getAndIncrement()

    private var simulationInternal: ElectricalSimulation? = null
    val simulation get() = simulationInternal ?: error("Cannot get simulation of component $this. Not added to simulation!")
    val isInSimulation get() = simulationInternal != null

    /**
     * Used when component values are updated.
     * If true, it means the component was stamped with its previous values in [stamp].
     * If that's the case, then the previous contribution must be updated.
     * If false, then nothing needs to be done for the simulation.
     * */
    val isStamped get() = isInSimulation && simulation.constructed

    /**
     * Stamps the structure of this component, and the initial knowns vector entry.
     * This is called only once.
     * */
    internal open fun stamp() { }

    /**
     * Called before the system is solved, in order to update the companion model.
     * */
    internal open fun prepareStep() { }

    /**
     * Called after the system is solved and the results have been copied into the wrapper classes.
     * */
    internal open fun finishStep() { }

    internal open fun setSimulation(simulation: ElectricalSimulation) {
        simulationInternal = simulation
    }

    internal open fun simulationDestroyed() {
        simulationInternal = null
    }

    override fun toString() = "${this.javaClass.simpleName}$displayId"

    /**
     * List of all pins in the component.
     * */
    abstract val allPins: List<ElectricalPin>
}

/**
 * The repository for [ElectricalReadoutRepositoryLayer].
 * */
interface ReadoutRepository {
    /**
     * Reads and stores the values from the [ElectricalComponent].
     * */
    fun loadValues()
}

/**
 * [ElectricalComponent] with a double-buffer functionality.
 * We may read some values from the game thread, e.g. for display.
 * But it is very common to catch values during nonlinear iteration and other things.
 * Repositories offer logic to form a complete picture and swap it atomically after each complete step.
 * */
interface ReadoutElectricalComponent<Self, Repository>
        where Self : ReadoutElectricalComponent<Self, Repository>, Self : ElectricalComponent,
              Repository : ReadoutRepository {
    /**
     * Gets the double-buffering layer for the readouts.
     * */
    val repositoryLayer: ElectricalReadoutRepositoryLayer<Repository>

    /**
     * Gets the data readouts for this component.
     * */
    val readouts: Repository get() = repositoryLayer.presentedCopy
}

/**
 * Double-buffer for readout repositories. [ReadoutElectricalComponent.swap] will swap the references betwen them.
 * */
class ElectricalReadoutRepositoryLayer<Repository : ReadoutRepository>(factory: () -> Repository) {
    var presentedCopy = factory()
        private set

    private var unpresentedCopy = factory()

    /**
     * Used to load the initial values of the component, before the simulation starts running.
     * */
    internal fun loadPresentation() {
        presentedCopy.loadValues()
    }

    /**
     * Loads the new values into [unpresentedCopy], and swaps the two copies.
     * */
    internal fun loadAndSwap() {
        unpresentedCopy.loadValues()
        val temp = presentedCopy
        presentedCopy = unpresentedCopy
        unpresentedCopy = temp
    }
}

/**
 * A node is a set of connected pins. It can contain 1, 2, or more [ElectricalPin]s.
 * When [id] is [GROUND_ID], then this node is a ground. When it is [VIRTUAL_ID], then it is a virtual node for optimized components.
 * */
class ElectricalNode(val id: Int, val pins: Array<ElectricalPin>) {
    companion object {
        const val GROUND_ID = -1
        const val VIRTUAL_ID = -2
    }

    val isGround get() = id == GROUND_ID
    val isVirtual get() = id == VIRTUAL_ID

    /**
     * Set by the solver or by the optimized system.
     * */
    var potential = 0.0
        internal set
}

/**
 * A port is a component with two terminals, conventionally named [positive] and [negative].
 * The name is from circuit theory: a pair of two terminals obeying the port condition: the currents flowing into the two nodes must be equal and opposite.
 * */
abstract class Port : ElectricalComponent() {
    val positive = ElectricalPin(this, Pole.Positive.symbol)
    val negative = ElectricalPin(this, Pole.Negative.symbol)

    override val allPins = listOf(positive, negative)

    /**
     * Gets the potential across the device.
     * */
    open val potential: Double get() = positive.potential - negative.potential

    override fun simulationDestroyed() {
        super.simulationDestroyed()
        positive.simulationDestroyed()
        negative.simulationDestroyed()
    }

    /**
     * Gets the pin corresponding to the [pole].
     * */
    fun getPin(pole: Pole) = when (pole) {
        Pole.Positive -> positive
        Pole.Negative -> negative
    }

    enum class Pole(val symbol: String) {
        Positive("+"),
        Negative("-");

        val opposite get() = when (this) {
            Positive -> Negative
            Negative -> Positive
        }
    }
}

/**
 * Used to model components with a companion model consisting of a conductance in parallel with a current source.
 * */
abstract class NortonSystem : Port() {
    private var conductanceHandle = -1

    /**
     * Gets the equivalent resistance of the Norton system.
     * @param value The characteristic value.
     * */
    protected open fun getNortonResistance(value: Double): Double = value

    /**
     * Stamps the equivalent conductance of the Norton system.
     * */
    override fun stamp() {
        conductanceHandle = simulation.system.stampResistance(
            positive.node,
            negative.node,
            getNortonResistance(componentValue)
        )
    }

    /**
     * The component's characteristic. Causes a change in the conductance.
     * A property that is named accordingly must be created, that just defers to this property.
     *
     * P.S. The current validation only checks for weird values or 0.
     * This isn't enough; since the equivalent resistance is proportional to this value, then some limits should be imposed to make sure the solver doesn't fail (just like [Resistor] has limits).
     * I don't have time to figure out these values right now, so validation will be left as-is for now.
     * */
    protected var componentValue: Double = 1.0
        set(value) {
            if (field != value) {
                if (value < 0.0) {
                    error("Invalid negative component value $value!")
                }

                if (value.isNaN() || value.isInfinite()) {
                    error("Invalid component value $value!")
                }

                if (isStamped) {
                    simulation.system.updateResistance(
                        conductanceHandle,
                        getNortonResistance(value)
                    )
                }

                field = value
            }
        }

    /**
     * Changes the current injected by the Norton system.
     * */
    var nortonCurrent: Double = 0.0
        internal set(value) {
            if (value.isNaN() || value.isInfinite()) {
                error("Invalid Norton current $value")
            }

            if (field != value) {
                if (isStamped) {
                    simulation.system.changeCurrentKnown(
                        positive.node,
                        negative.node,
                        field,
                        value
                    )
                }

                field = value
            }
        }

    /**
     * The actual current over the device.
     * */
    val current: Double
        get() = if (isInSimulation) {
            potential / getNortonResistance(componentValue) - nortonCurrent
        }
        else {
            0.0
        }

    /**
     * Gets the current Norton conductance.
     * */
    val nortonConductance get() = 1.0 / getNortonResistance(componentValue)

    /**
     * Resets the Norton current.
     * Not doing so creates an invalid state in the new simulation.
     * */
    override fun simulationDestroyed() {
        super.simulationDestroyed()
        conductanceHandle = -1
        nortonCurrent = 0.0
    }
}

/**
 * Electrical circuit simulation with an immutable component set and an immutable connection set.
 *
 * Inductors and Capacitors are approximated by a Norton system, with Backward Euler integration.
 * That was a purposeful decision because we don't simulate AC or circuits, so the extra stability and damping are good.
 * Other special components (the power devices) are also implemented as Norton systems with constant conductance.
 * This is done because it's the cheapest way to model a dynamic system, which plays well into our performance philosophy.
 *
 * The linear circuit is solved by [MnaSpdSolver]. Nodes that are connected by a [PotentialSource] are merged first, so the remaining matrix is symmetric and has an entry for each remaining node.
 *
 * ## [PowerConsumer] and [PowerSource]:
 * These are nonlinear components that do not fit into the usual MNA components.
 * They are coupled electrically, so [CoupledPortNewtonSolver] solves all of them together in every step.
 * It reduces the circuit to the resistances between the pins of the power devices, and finds the potentials at which every device reaches its power or its limit.
 * `V * I = P` also has a solution with a negative potential, so a reversed [PowerSource] is only accepted if no other solution is found.
 *
 * @param components Real components (that will be included in the system). Components that were optimized away don't show up here.
 * */
@Suppress("NOTHING_TO_INLINE")
class ElectricalSimulation private constructor(
    val dt: Double,
    val components: Array<ElectricalComponent>,
    val constructionOptions: ConstructionOptions,
    /**
     * The ground node (also called the *reference node*). Has an ID of [ElectricalNode.GROUND_ID] and contains all the pins which are grounded.
     * **Always** contains some pins. This is ensured by the circuit compiler.
     * The node isn't included in [nodes].
     * */
    val groundNode: ElectricalNode,
    /**
     * All created nodes. Doesn't include the [groundNode].
     * */
    val nodes: Array<ElectricalNode>
) {
    constructor(
        dt: Double,
        components: Array<ElectricalComponent>,
        constructionOptions: ConstructionOptions,
        pinForest: Map<ElectricalCircuitCompiler.PinDisjointSet, Set<ElectricalPin>>
    ) : this(
        dt,
        components,
        constructionOptions,
        buildNodesFromForest(pinForest)
    )

    private constructor(
        dt: Double,
        components: Array<ElectricalComponent>,
        constructionOptions: ConstructionOptions,
        builtNodes: Pair<ElectricalNode, Array<ElectricalNode>>
    ) : this(dt, components, constructionOptions, builtNodes.first, builtNodes.second)

    companion object {
        // Values chosen by feeling (they usually don't disrupt the solvers):
        const val MIN_RESISTANCE = 1e-6
        const val MAX_RESISTANCE = 1e9

        /**
         * If true, the simulation may become much slower, but extra safeguards are enabled to detect some implementation errors.
         * */
        var USE_VALIDATION = false

        internal fun createFast(
            dt: Double,
            components: Array<ElectricalComponent>,
            constructionOptions: ConstructionOptions,
            groundNode: ElectricalNode,
            nodes: Array<ElectricalNode>
        ): ElectricalSimulation {
            return ElectricalSimulation(dt, components, constructionOptions, groundNode, nodes)
        }

        private fun buildNodesFromForest(
            pinForest: Map<ElectricalCircuitCompiler.PinDisjointSet, Set<ElectricalPin>>
        ): Pair<ElectricalNode, Array<ElectricalNode>> {
            val groundedPins = ArrayList<ElectricalPin>()
            val nonGroundedForest = ArrayList<Set<ElectricalPin>>(pinForest.size)

            pinForest.forEach { (disjointSet, pins) ->
                if (disjointSet.representative.grounded) {
                    groundedPins.addAll(pins)
                }
                else {
                    nonGroundedForest.add(pins)
                }
            }

            check(groundedPins.isNotEmpty()) {
                "Circuit is floating. A node should be grounded implicitly!"
            }

            val gNode = ElectricalNode(GROUND_ID, groundedPins.toTypedArray())
            val nodeArr = Array(nonGroundedForest.size) { id ->
                ElectricalNode(id, nonGroundedForest[id].toTypedArray())
            }
            return gNode to nodeArr
        }
    }

    var destroyed = false
        private set

    /**
     * If true, components need to start applying deltas when their values change (they have been stamped).
     * */
    var constructed = false
        private set

    /**
     * Utility class for creating and manipulating the MNA matrices.
     * Has methods for stamping conductance, potential sources, and known currents and potentials.
     * */
    class System(val simulation: ElectricalSimulation) {
        /**
         * The size of the system matrix ([matrixSize] × [matrixSize]).
         * It is the *number of nodes* + *number of potential sources*.
         * */
        val matrixSize = simulation.nodes.size + simulation.potentialSources.size

        private val spiceLeakage = if (simulation.constructionOptions.spiceImplicitResistanceTrick != null) {
            1.0 / simulation.constructionOptions.spiceImplicitResistanceTrick
        }
        else {
            0.0
        }

        internal val spdSolver = MnaSpdSolver(
            nodeCount = simulation.nodes.size,
            potentialSourceCount = simulation.potentialSources.size,
            spiceLeakageConductance = spiceLeakage,
            denseThreshold = 6,
            enablePartialRefactor = true
        )

        /**
         * If true, the structure is allowed to mutate.
         * */
        var constructionMode = true
            private set

        fun endConstruction() {
            constructionMode = false
            spdSolver.finishConstruction()
        }

        /**
         * Stamps a conductance between the two nodes. **Only legal to call during construction.**
         * @return A handle for changing the resistance with [updateResistance].
         * */
        fun stampResistance(nodeP: ElectricalNode, nodeN: ElectricalNode, resistance: Double): Int {
            val conductance = 1.0 / resistance
            val idP = if (nodeP.isGround) -1 else nodeP.id
            val idN = if (nodeN.isGround) -1 else nodeN.id
            simulation.setMatrixChanged()
            return spdSolver.registerConductance(idP, idN, conductance)
        }

        /**
         * Changes a resistance that was stamped with [stampResistance]. Legal to call anywhere.
         * */
        fun updateResistance(handle: Int, newResistance: Double) {
            spdSolver.updateConductance(handle, 1.0 / newResistance)
            simulation.setMatrixChanged()
        }

        /**
         * Stamps the topological information for a potential source. **Only legal to call during construction.**
         * */
        fun stampVoltageStructure(index: Int, nodeP: ElectricalNode, nodeN: ElectricalNode) {
            val idP = if (nodeP.isGround) -1 else nodeP.id
            val idN = if (nodeN.isGround) -1 else nodeN.id
            spdSolver.registerVoltageSource(index, idP, idN)
            simulation.setMatrixChanged()
        }

        /**
         * Sets the potential of the source [index]. Legal to call anywhere.
         * */
        fun stampVoltageKnown(index: Int, potential: Double) {
            spdSolver.setVoltageSourcePotential(index, potential)
            simulation.setKnownsChanged()
        }

        /**
         * Changes the potential of the source [index] from [previous] to [new]. Legal to call anywhere.
         * */
        fun changeVoltageKnown(index: Int, previous: Double, new: Double) {
            spdSolver.setVoltageSourcePotential(index, new)
            simulation.setKnownsChanged()
        }

        /**
         * Adds a current flowing from [nodeN] to [nodeP]. Legal to call anywhere.
         * */
        fun stampCurrentKnown(nodeP: ElectricalNode, nodeN: ElectricalNode, current: Double) {
            val idP = if (nodeP.isGround) -1 else nodeP.id
            val idN = if (nodeN.isGround) -1 else nodeN.id
            spdSolver.addCurrentKnown(idP, idN, current)
            simulation.setKnownsChanged()
        }

        /**
         * Changes a current flowing from [nodeN] to [nodeP] from [previous] to [new]. Legal to call anywhere.
         * */
        fun changeCurrentKnown(nodeP: ElectricalNode, nodeN: ElectricalNode, previous: Double, new: Double) {
            stampCurrentKnown(nodeP, nodeN, new - previous)
        }
    }

    /**
     * Determines how much the solution vector changes when an input parameter is perturbed.
     *
     * Solves for the partial derivative of an internal state variable (node potential V and source current Iv, which together form the solutions for our MNA) with respect to an external control variable.
     * Can be used to analyze the circuit using Thévenin's theorem (I know Grissess loves that), among other things.
     * */
    class SensitivityAnalysis(val simulation: ElectricalSimulation) {
        val results = DoubleArray(simulation.nodes.size)

        fun solve(nodeP: ElectricalNode?, nodeN: ElectricalNode?) {
            val idP = if (nodeP == null || nodeP.isGround) -1 else nodeP.id
            val idN = if (nodeN == null || nodeN.isGround) -1 else nodeN.id
            simulation.system.spdSolver.solveDipoleSensitivity(idP, idN, results)
        }
    }

    /**
     * Options for hardening the simulation further.
     * @param spiceImplicitResistanceTrick A large resistance value. This resistance is stamped between every node and the ground node, to stabilize the system
     * */
    data class ConstructionOptions(val spiceImplicitResistanceTrick: Double?)

    /**
     * The MNA system. See [System] for more information.
     * */
    val system: System

    /**
     * The components which double-buffer their readouts for display.
     * */
    val repositoryComponents: Array<ReadoutElectricalComponent<*, *>>

    /**
     * The potential sources, included in [components].
     * These sources contribute additional equations that solve for an unknown current.
     * */
    val potentialSources: Array<PotentialSource>

    /**
     * The power consumers, included in [components].
     * These consumers introduce nonlinear equations and are handled specially by the [CoupledPortNewtonSolver].
     * */
    val powerConsumers: Array<PowerConsumer>

    /**
     * The power sources, included in [components].
     * These sources introduce nonlinear equations and are handled specially by the [CoupledPortNewtonSolver].
     * */
    val powerSources: Array<PowerSource>

    /**
     * MNA Sensitivity solver.
     * */
    val sensitivity: SensitivityAnalysis
    private val coupledPortSolver: CoupledPortNewtonSolver?

    init {
        val potentialSourceList = ArrayList<PotentialSource>()
        val powerConsumerList = ArrayList<PowerConsumer>()
        val powerSourceList = ArrayList<PowerSource>()
        val repoList = ArrayList<ReadoutElectricalComponent<*, *>>()

        for (i in components.indices) {
            val comp = components[i]
            comp.setSimulation(this)

            if (comp is ReadoutElectricalComponent<*, *>) {
                repoList.add(comp)
            }

            when (comp) {
                is PotentialSource -> potentialSourceList.add(comp)
                is PowerConsumer -> powerConsumerList.add(comp)
                is PowerSource -> powerSourceList.add(comp)
            }
        }

        this.repositoryComponents = repoList.toTypedArray()
        this.potentialSources = potentialSourceList.toTypedArray()
        this.powerConsumers = powerConsumerList.toTypedArray()
        this.powerSources = powerSourceList.toTypedArray()

        for (idx in potentialSources.indices) {
            potentialSources[idx].setPotentialIndex(idx)
        }

        for (idx in powerSources.indices) {
            powerSources[idx].setPowerSourceIndex(idx)
        }

        val gPins = groundNode.pins

        for (i in gPins.indices) {
            gPins[i].setNode(groundNode)
        }

        for (i in nodes.indices) {
            val node = nodes[i]
            val nPins = node.pins

            for (k in nPins.indices) {
                nPins[k].setNode(node)
            }
        }

        system = System(this)
        sensitivity = SensitivityAnalysis(this)
        coupledPortSolver = if (powerConsumers.isNotEmpty() || powerSources.isNotEmpty()) {
            CoupledPortNewtonSolver(this)
        }
        else {
            null
        }

        for (i in repositoryComponents.indices) {
            repositoryComponents[i].repositoryLayer.loadPresentation()
        }
    }

    private fun validateUsage() {
        if (destroyed) {
            error("Cannot use electrical simulation after destroyed")
        }
    }

    var matrixChanged = false
        private set

    var knownsChanged = false
        private set

    internal fun setMatrixChanged() {
        matrixChanged = true
    }

    internal fun setKnownsChanged() {
        knownsChanged = true
    }

    /**
     * Copies MNA results into the various classes.
     * Can throw [InvalidLinearResultsException].
     * */
    private fun copyResults() {
        val nodeV = system.spdSolver.nodePotentials

        for (i in 0 until nodes.size) {
            val result = nodeV[i]
            val node = nodes[i]

            if (result.isNaN() || result.isInfinite()) {
                throw InvalidLinearResultsException(this, node)
            }

            node.potential = result
        }

        val vsI = system.spdSolver.vsCurrents

        for (i in 0 until potentialSources.size) {
            val result = vsI[i]
            val source = potentialSources[i]

            if (result.isNaN() || result.isInfinite()) {
                throw InvalidLinearResultsException(this, source)
            }

            source.current = result
        }
    }

    internal fun solveFromPortSolver() {
        solveWithNewKnowns()
    }

    /**
     * Solves the circuit with an updated right-hand side.
     * It is illegal to call if the matrix isn't factored.
     * */
    private fun solveWithNewKnowns() {
        check(!matrixChanged) {
            "Cannot solve with new RHS if the matrix changed!"
        }

        if (knownsChanged) {
            system.spdSolver.solveMainSystem()
            copyResults()
            knownsChanged = false
        }
    }

    /**
     * The iteration count that a step should never ever hit. We are being generous.
     * The solver doesn't enforce it, it is only for checking [lastOuterLoopIterations].
     * */
    var powerDeviceMaxOuterLoopIterationsConsumerViolation = 256

    /**
     * The last number of iterations taken by the solver.
     * */
    var lastOuterLoopIterations = 0
        private set

    /**
     * The max allowed power residual for the power sources.
     * */
    var powerSourceResidualTolerance = 1e-4

    /**
     * The number of iterations the nonlinear solver needed in the last step. Same as [lastOuterLoopIterations], because sources and consumers are solved together.
     * */
    var lastPowerSourceIterationCount = 0
        private set

    var lastPowerSourceForceJacobianResets = 0
        private set

    /**
     * The (absolute) max residual from the nonlinear solver in the last step. Not the norm of the residual vector.
     * */
    val lastPowerSourceMaxResidual get() = coupledPortSolver?.lastMaxPowerResidual ?: 0.0

    /**
     * The approximate total time spent by the power device solver in the last step.
     * Most of these values should be accurate (GC usually shouldn't be happening during the solver loop, but it could).
     * */
    var lastPowerSourceTime = Quantity(0.0, SECOND)
        private set

    /**
     * Solves the [PowerSource]s and [PowerConsumer]s together, using the [CoupledPortNewtonSolver].
     * */
    private fun solvePowerDevices() {
        val portSolver = coupledPortSolver

        if (portSolver == null) {
            lastOuterLoopIterations = 0
            lastPowerSourceTime = Quantity(0.0, SECOND)
            lastPowerSourceIterationCount = 0
            lastPowerSourceForceJacobianResets = 0
            return
        }

        var iters = 0
        val elapsed = measureDuration {
            iters = portSolver.solve()
        }

        lastOuterLoopIterations = iters
        lastPowerSourceIterationCount = iters
        lastPowerSourceForceJacobianResets = 0
        lastPowerSourceTime = elapsed
    }

    /**
     * Steps the simulation forward in time.
     * Can throw:
     *  - [SingularLinearSystemException] when the linear system factorization failed.
     *  - [InvalidLinearResultsException] when the result currents or potentials are NaN or Infinity.
     *  - [PowerSourceSolverException] when the nonlinear solver cannot find a solution for the power sources.
     * */
    fun step() {
        validateUsage()

        if (system.constructionMode) {
            /**
             * Stamps each component. [ElectricalComponent.stamp] is called here, and only this step.
             * After that, the only legal operations to perform are conductance changes (topology-related entries cannot change).
             * */
            components.forEach { it.stamp() }
            system.endConstruction()
            matrixChanged = true
            knownsChanged = true
            constructed = true
        }

        components.forEach { it.prepareStep() }

        /**
         * Updates the matrix factorization, if necessary.
         * */
        if (matrixChanged) {
            if (!system.spdSolver.factorize()) {
                throw SingularLinearSystemException(this, IllegalStateException("Singular electrical system"))
            }

            coupledPortSolver?.invalidateMatrixCache()
        }

        /**
         * Solves the new system, if necessary.
         * */
        if (matrixChanged || knownsChanged) {
            system.spdSolver.solveMainSystem()
            copyResults()
            matrixChanged = false
            knownsChanged = false
        }

        solvePowerDevices()

        components.forEach { it.finishStep() }
        repositoryComponents.forEach { it.repositoryLayer.loadAndSwap() }
    }

    /**
     * Thévenin equivalent for the circuit surrounding a [Port].
     * */
    @Suppress("PropertyName")
    data class Thevenin(val VTh: Double, val RTh: Double)

    /**
     * Computes the Thévenin equivalent for the circuit surrounding the [nortonSystem].
     * */
    @Suppress("LocalVariableName")
    fun computeTheveninForNortonSystem(nortonSystem: NortonSystem): Thevenin {
        validateUsage()

        val nodeP = nortonSystem.positive.node
        val nodeN = nortonSystem.negative.node
        val idP = if (nodeP.isGround) -1 else nodeP.id
        val idN = if (nodeN.isGround) -1 else nodeN.id

        val rThRaw = system.spdSolver.computeDipoleResistance(idP, idN)
        val rN = nortonSystem.nortonConductance
        val denom = 1.0 - rThRaw * rN
        val rTh = if (denom <= 1e-12) Double.POSITIVE_INFINITY else rThRaw / denom
        val v = nortonSystem.potential
        val vTh = if (rTh.isInfinite()) v else v + rTh * nortonSystem.current
        val rThSafe = if (rTh < 0.0 || rTh.isNaN()) 0.0 else rTh

        return Thevenin(vTh, rThSafe)
    }

    fun destroy() {
        validateUsage()
        components.forEach { it.simulationDestroyed() }
        destroyed = true
    }

    /**
     * Thrown when the **main MNA solve** fails (power sources should handle their failures by themselves).
     * */
    class SingularLinearSystemException(val simulation: ElectricalSimulation, cause: Exception) : Exception(cause)

    /**
     * Thrown when the MNA results (the node potentials and potential source currents) are invalid (NaN or Infinity).
     * @param obj The node or device where the error was discovered (if it's any help).
     * */
    class InvalidLinearResultsException(val simulation: ElectricalSimulation, val obj: Any) : Exception()

    /**
     * Indicates the failure point from the nonlinear solve.
     * */
    enum class PowerSourceSolverFailurePoint {
        /**
         * The step could not be solved for even after cleaning up the Jacobian and computing a new one.
         * */
        CouldNotDetermineStep,
        /**
         * The residual was not driven to 0 after all the iterations have been exhausted.
         * */
        DidNotConverge
    }

    /**
     * Thrown when the nonlinear solver for the power sources failed.
     * */
    class PowerSourceSolverException(
        val simulation: ElectricalSimulation,
        val reason: PowerSourceSolverFailurePoint,
        detail: String? = null
    ) : Exception(detail ?: reason.name)
}
