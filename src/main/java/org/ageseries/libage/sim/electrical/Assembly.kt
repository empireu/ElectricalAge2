package org.ageseries.libage.sim.electrical

import org.ageseries.libage.data.MutableSetMapMultiMap
import org.ageseries.libage.data.SuperDisjointSet
import org.ageseries.libage.sim.SubSolverSet
import org.ageseries.libage.sim.SubSolverSystemBuilder
import org.ageseries.libage.utils.putUnique

/**
 * Compiler for a single sub solver.
 * This condition imposes that all components are connected.
 *
 * The compiler takes care of:
 *  - Building the data necessary to convert the pin-connections into electrical nodes.
 *  - Optimizing the circuit.
 * */
class ElectricalCircuitCompiler(val subSolverData: ElectricalCircuitForestBuilder.SubSolverData) {
    companion object {
        var USE_VALIDATION = false
    }

    /**
     * Disjoint-set representation for an electrical node (as per Grissess).
     * @param grounded Property that is propagated on union. If one of the pins that is joint is grounded, then the entire node will become ground.
     * */
    class PinDisjointSet(var grounded: Boolean) : SuperDisjointSet<PinDisjointSet>() {
        override fun unite(other: PinDisjointSet) {
            val grounded = representative.grounded || other.representative.grounded

            super.unite(other)

            if(grounded) {
                representative.grounded = true
            }
        }
    }

    /**
     * Builds the **initial** pin forest. Each set contains pins which are all joined.
     * The [PinDisjointSet] propagates whether any of the pins is grounded, which causes the resulting node to be ground.
     * */
    private fun buildPinForest() : MutableSetMapMultiMap<PinDisjointSet, ElectricalPin> {
        /**
         * Creates a disjoint set for each pin that was touched by the builder.
         * This means pins which were involved in connections, or were grounded.
         * If the pin is grounded, [PinDisjointSet.grounded] is set to true.
         * */
        val disjointSets = HashMap<ElectricalPin, PinDisjointSet>()

        /**
         * Build nodes for floating pins as well.
         * This is necessary, unfortunately. I can explain more if you ask me and I remember why.
         * The nodes that are created for unconnected nodes are called **Synthetic Nodes**.
         * */
        subSolverData.nodes.forEach { node ->
            node.allPins.forEach { pin ->
                disjointSets.putUnique(pin, PinDisjointSet(false))
            }
        }

        /**
         * Apply groundings:
         * */
        subSolverData.groundings.forEach { pin ->
            val set = disjointSets[pin]
                ?: error("Found a grounding, but the disjoint set for the pin wasn't created!")

            set.grounded = true
        }

        /**
         * Unites all the disjoint sets, propagating [PinDisjointSet.grounded] to the representative:
         * */
        subSolverData.connections.forEach { (pinA, pinB) ->
            val setA = disjointSets[pinA]!!
            val setB = disjointSets[pinB]!!
            setA.unite(setB)
        }

        /**
         * Builds the pin forest:
         * */
        val forest = MutableSetMapMultiMap<PinDisjointSet, ElectricalPin>()

        disjointSets.forEach { (pin, set) ->
            val representative = set.representative
            forest[representative].add(pin)
        }

        // Reference node must exist:
        check(forest.map.keys.any { it.grounded }) {
            "Did not find reference node at forest stage!"
        }

        return forest
    }

    /**
     * Represents a fully assembled circuit description.
     * Operations can be done on this to optimize it.
     * After an optimization run, the circuit data must still be complete and ready to simulate.
     * @param forest The remaining nodes (which can be modified from the original). Doesn't include nodes that were optimized away.
     * @param components The remaining components (plus any new components). Doesn't include components that were optimized away.
     * */
    class MutableCircuitData(val forest: MutableSetMapMultiMap<PinDisjointSet, ElectricalPin>, val components: HashSet<ElectricalComponent>)

    /**
     * Optimizes series resistors into one single resistor.
     * It is designed to be invisible to downstream code by correctly preserving the potential and current values of the optimized-away resistors.
     * Breakdown of the process:
     *  - Identification: The **internal nodes** are found. __Def:__ An internal node connects exactly two pins; the two pins belong to a [Resistor]; the node is not grounded.
     *
     *  - Graph Traversal: Starting from these internal nodes, the networks starting at each of the two pins are explored. Traverses the resistor chain in both directions. It assembles a list of resistors in a series "line".
     *  It discards any chains that form a loop or another configuration that cannot be optimized as a simple series.
     *
     *  - Replacement: For each valid line, a [ResistorSystem] is created. This carefully re-wires the circuit, by removing the resistors in the line from the simulation, and detaching the "external pins" (the ones at the very ends of the chain). The pins of the system are then attached in their stead.
     * */
    class LineOptimizer(val circuitData: MutableCircuitData) {
        /**
         * The nodes for each pin.
         * */
        val nodesByPin = HashMap<ElectricalPin, PinDisjointSet>(maxOf(16, circuitData.forest.map.size * 4))

        /**
         * All internal nodes found by [gatherInternalNodes].
         * These nodes are on the interior of each line. For a line of `N` resistors, there are `N - 1` internal nodes.
         * */
        private val internalNodes = HashMap<PinDisjointSet, MutableSet<ElectricalPin>>(maxOf(16, circuitData.forest.map.size))

        /**
         * Line graph with associated information.
         * @param resistors The resistors, in order (see below). The first and last resistor are connected to the external circuit.
         * @param internalNodes The internal nodes (`N - 1`).
         * */
        class ProtoLineGraph(val resistors: List<Resistor>, val internalNodes: List<PinDisjointSet>)

        /**
         * Holds all the found line graphs, by [isolateProtoLineGraphs].
         * Each line graph is in *some order*, meaning the first resistor is connected to the second, the second to the third, and so on.
         * The first and last resistors are end points. One of their pins will be connected to internal resistors in the graph, and the other pins will be connected to the external circuit, or not connected.
         * Evidently, each line graph contains at least 2 resistors (the starting point was a node with the internal node condition: that is, the node joins 2 resistors).
         * */
        private val protoLineGraphs = ArrayList<ProtoLineGraph>()

        /**
         * Gathers the nodes which fit the condition to be internal nodes of a line graph.
         * The condition is simply: the node must connect exactly 2 resistors, and it is also not ground.
         * */
        private fun gatherInternalNodes() {
            circuitData.forest.map.forEach { (disjointSet, pins) ->
                if(pins.size != 2) {
                    return@forEach
                }

                if(!pins.all { it.component is Resistor }) {
                    return@forEach
                }

                if(disjointSet.grounded) {
                    return@forEach
                }

                val prev = this@LineOptimizer.internalNodes.put(disjointSet.representative, pins)
                check(prev == null) {
                    "Duplicate internal node in LineOptimizer"
                }
            }
        }

        /**
         * Based on the [internalNodes], isolates all the line graphs.
         * The line graph contain 2 endpoint resistors, and 0 or more internal resistors.
         * */
        private fun isolateProtoLineGraphs() {
            val candidateInternalNodes = LinkedHashSet<PinDisjointSet>(internalNodes.size * 2)
            candidateInternalNodes.addAll(internalNodes.keys)

            val visitedNodes = HashSet<PinDisjointSet>()
            val visitedResistors = HashSet<Resistor>()

            while (candidateInternalNodes.isNotEmpty()) {
                /**
                 * This gives us a random internal node in a **candidate** line graph.
                 * By following the two resistors connected to this node, we can discover the line graph.
                 * If the line graph forms a loop, then we must discard it.
                 * Optimizing that graph would mean creating a resistor whose pins are connected to each other, which is illegal.
                 * */
                val anchorNode = candidateInternalNodes.first()
                candidateInternalNodes.remove(anchorNode)

                // Choose one random resistor to travel toward.
                // We will call the two resistors "left" and "right" for simplicity.
                // We will follow the left and right resistors of the anchor.
                // If the graph forms a cycle, we should encounter the anchor node again, upon exploring any of the two pins.

                // Holds all the resistors and nodes in the graph, in order.
                val resistors = ArrayList<Resistor>()
                val nodes = ArrayList<PinDisjointSet>()

                visitedNodes.clear()
                visitedResistors.clear()

                var foundCycle = false
                for ((index, anchorPin) in internalNodes[anchorNode]!!.withIndex()) {
                    var currentPin = anchorPin

                    while (true) {
                        val resistor = currentPin.component as Resistor

                        if (!visitedResistors.add(resistor)) {
                            foundCycle = true
                            break
                        }

                        resistors.add(resistor)

                        /**
                         * Gets the other pin of the resistor.
                         * We will keep traveling, starting from this pin.
                         * This basically moves us across the resistor.
                         * */
                        val oppositePin = if(resistor.positive == currentPin) {
                            resistor.negative
                        } else{
                            resistor.positive
                        }

                        // Gets the node for the pin, if it exists:
                        val nodeForOppositePin = nodesByPin[oppositePin]
                            ?: break // Circuit ends.

                        if(nodeForOppositePin == anchorNode || !visitedNodes.add(nodeForOppositePin)) {
                            // Found cycle.
                            foundCycle = true
                            break
                        }

                        /**
                         * Two options:
                         * - The node is another internal node of this line.
                         * - The node connects to the external circuit.
                         * */
                        val nextPins = internalNodes[nodeForOppositePin]
                            ?: break // Endpoint: connects to the external circuit.

                        nodes.add(nodeForOppositePin.representative)

                        if(!candidateInternalNodes.remove(nodeForOppositePin)) {
                            // If it was already removed, either we hit a previously processed node, or the graph is not a simple path.
                            // Treat as cycle.
                            foundCycle = true
                            break
                        }

                        // Keep traveling:
                        currentPin = nextPins.first { it != oppositePin }
                    }

                    if(foundCycle) {
                        break
                    }

                    // By convention, one of the traversal orders is reversed:
                    // Take that to be 0:
                    if(index == 0) {
                        resistors.reverse()
                        nodes.reverse()
                        nodes.add(anchorNode)
                    }
                }

                if(foundCycle) {
                    continue // Discard results
                }

                if(USE_VALIDATION) {
                    // Verify traversal order and some conditions.
                    check(nodes.size == resistors.size - 1)

                    /**
                     * Makes sure exactly one node is an internal node.
                     * */
                    fun validateEdge(resistor: Resistor) {
                        val n1 = nodesByPin[resistor.positive]
                        val n2 = nodesByPin[resistor.negative]

                        var count = 0

                        if(n1 != null && internalNodes.contains(n1)) {
                            count++
                        }

                        if(n2 != null && internalNodes.contains(n2)) {
                            count++
                        }

                        check(count == 1) {
                            "Edge validation failed: found $count internal nodes instead of exactly 1."
                        }
                    }

                    validateEdge(resistors.first())
                    validateEdge(resistors.last())

                    // Check traversal:

                    // Forward consistency:
                    for (i in 0 until resistors.size - 1) {
                        val a = resistors[i]
                        val b = resistors[i + 1]

                        val node = circuitData.forest.map[nodes[i]]!!
                        check(node.any { it.component == a })
                        check(node.any { it.component == b })
                        check(node.size == 2)
                    }
                }

                // Record valid graph:
                protoLineGraphs.add(ProtoLineGraph(resistors, nodes))
            }
        }

        /**
         * Holds all the systems that were generated.
         * */
        val generatedSystems = ArrayList<ResistorSystem>()

        /**
         * Generates all the systems for each graph in [protoLineGraphs]:
         * - The resistors are removed from the component set, and their connections are removed too.
         * - The systems are added to the component sets and the endpoint connections are made with the new systems.
         * */
        fun generateSystems() {
            /**
             * The re-writing logic is in the system's constructor. It needs its pins to rewrite the connection.
             * */
            protoLineGraphs.forEach { graph ->
                val system = ResistorSystem(graph, this)
                generatedSystems.add(system)
            }
        }

        /**
         * Performs line optimization on [circuitData].
         * */
        fun execute() {
            /**
             * Maps the pin to each node.
             * */
            circuitData.forest.map.forEach { (disjointSet, pins) ->
                pins.forEach { pin ->
                    val prev = nodesByPin.put(pin, disjointSet)
                    check(prev == null) {
                        "Duplicate pin $pin in LineOptimizer"
                    }
                }
            }

            /**
             * Finds the internal nodes of all lines.
             * They are a good starting point for isolating line graphs.
             * Results are in [internalNodes].
             * */
            gatherInternalNodes()

            /**
             * Isolates the line graph as a list of resistors.
             * Results are in [protoLineGraphs].
             * */
            isolateProtoLineGraphs()

            /**
             * Finally creates the optimized systems.
             * */
            generateSystems()
        }
    }

    /**
     * Compiles the circuit.
     * This is done in 3 stages:
     * - 1. The pin forest is built. A pin star is the precursor to the [ElectricalNode]. The forest is the set of all stars. All electrical nodes form a connected graph, with the edges being components.
     * - 2. Optimizers run and modify the node set and pin forest.
     * - 3. The [ElectricalSimulation] is constructed. It forms its own internal node representation and creates its system.
     * */
    fun compile(dt: Double, useLineOptimization: Boolean, constructionOptions: ElectricalSimulation.ConstructionOptions) : ElectricalSimulation {
        val pinForest = buildPinForest()
        val nodes = subSolverData.nodes.toHashSet()

        val circuitData = MutableCircuitData(pinForest, nodes)

        if(useLineOptimization) {
            val lineOptimizer = LineOptimizer(circuitData)
            lineOptimizer.execute()
        }

        return ElectricalSimulation(
            dt,
            circuitData.components.toTypedArray(),
            constructionOptions,
            circuitData.forest.map,
        )
    }
}

/**
 * Set of all electrical components, used for separating the building process into stages.
 * */
interface ElectricalComponentSet {
    /**
     * Adds the component to the circuit.
     * */
    fun add(component: ElectricalComponent)

    /**
     * Adds the components to the circuit.
     * */
    fun add(vararg components: ElectricalComponent)
}

/**
 * Set of all electrical connections, used for separating the building process into stages.
 * */
interface ElectricalConnectivityMap {
    /**
     * Connects the two electrical pins.
     * It is illegal to join the pins of the same component!
     * */
    fun join(a: ElectricalPin, b: ElectricalPin)

    /**
     * Connects all the electrical pins.
     * It is illegal to join the pins of the same component!
     * */
    fun join(vararg pins: ElectricalPin) {
        val representative = pins[0]

        for (i in 1 until pins.size) {
            join(representative, pins[i])
        }
    }

    /**
     * Grounds the specified pin.
     * */
    fun ground(pin: ElectricalPin)

    /**
     * Grounds the specified pins.
     * */
    fun ground(vararg pins: ElectricalPin) {
        pins.forEach {
            ground(it)
        }
    }
}

/**
 * Main builder for a **Electrical Circuit Forest**.
 * Building is meant to be separated into discrete stages using the [ElectricalComponentSet] and [ElectricalConnectivityMap].
 * */
class ElectricalCircuitForestBuilder : ElectricalComponentSet, ElectricalConnectivityMap {
    class SubSolverData : SubSolverSystemBuilder.PerSubSolverData<SubSolverData, ElectricalComponent>() {
        val connections = ArrayList<Connection>()
        // Pins involved in connections. Doesn't include e.g. pins that are not connected to anything, but they are grounded.
        val pinsInConnections = LinkedHashSet<ElectricalPin>()
        val groundings = HashSet<ElectricalPin>()

        data class Connection(val a: ElectricalPin, val b: ElectricalPin)

        fun connect(a: ElectricalPin, b: ElectricalPin) {
            pinsInConnections.add(a)
            pinsInConnections.add(b)
            connections.add(Connection(a, b))
        }

        fun ground(pin: ElectricalPin) {
            groundings.add(pin)
        }

        override fun copyFrom(other: SubSolverData) {
            super.copyFrom(other)

            connections.addAll(other.connections)
            pinsInConnections.addAll(other.pinsInConnections)
            groundings.addAll(other.groundings)
        }

        override fun recycle() {
            super.recycle()

            connections.clear()
            pinsInConnections.clear()
            groundings.clear()
        }
    }

    private val compList = ArrayList<ElectricalComponent>()
    private val compToIndex = HashMap<ElectricalComponent, Int>()
    private var compPinBase = IntArray(32)
    private var totalPinCount = 0

    private var edgePinA = IntArray(64)
    private var edgePinB = IntArray(64)
    private var edgeCompA = IntArray(64)
    private var edgeCompB = IntArray(64)
    private var edgeCount = 0

    private var groundedPinIds = IntArray(16)
    private var groundedPinCount = 0

    private var edgeKeyTable = LongArray(128) { -1L }
    private var edgeKeyMask = 127
    private var edgeKeyResizeThreshold = 84

    private var built = false

    private fun validateUsage() {
        require(!built) {
            "Cannot re-use electrical simulation builder"
        }
    }

    private fun addEdgeKey(key: Long): Boolean {
        if (edgeCount >= edgeKeyResizeThreshold) {
            val newCap = edgeKeyTable.size shl 1
            val newMask = newCap - 1
            val newTable = LongArray(newCap) { -1L }
            val oldTable = edgeKeyTable

            for (i in oldTable.indices) {
                val existing = oldTable[i]

                if (existing != -1L) {
                    var slot = mixLong(existing) and newMask

                    while (newTable[slot] != -1L) {
                        slot = (slot + 1) and newMask
                    }

                    newTable[slot] = existing
                }
            }

            edgeKeyTable = newTable
            edgeKeyMask = newMask
            edgeKeyResizeThreshold = (newCap * 2) / 3
        }

        val table = edgeKeyTable
        val mask = edgeKeyMask
        var slot = mixLong(key) and mask

        while (true) {
            val existing = table[slot]

            if (existing == -1L) {
                table[slot] = key
                return true
            }

            if (existing == key) {
                return false
            }

            slot = (slot + 1) and mask
        }
    }

    private fun mixLong(value: Long): Int {
        var x = value xor (value ushr 33)
        x *= -0xae502812aa7333L
        x = x xor (x ushr 33)
        return x.toInt()
    }

    private fun pinIdOf(pin: ElectricalPin, cIdx: Int): Int {
        val comp = pin.component
        val base = compPinBase[cIdx]

        if (comp is Port) {
            if (pin === comp.positive) {
                return base
            }

            if (pin === comp.negative) {
                return base + 1
            }
        }

        val pins = comp.allPins

        for (i in pins.indices) {
            if (pins[i] === pin) {
                return base + i
            }
        }

        error("Pin $pin does not belong to component $comp")
    }

    /**
     * Adds a component to the builder. This must be called before any connections can be made with the pins of the component.
     * */
    override fun add(component: ElectricalComponent) {
        validateUsage()

        if (compToIndex.containsKey(component)) {
            return
        }

        val cIdx = compList.size
        compList.add(component)
        compToIndex[component] = cIdx

        if (cIdx == compPinBase.size) {
            compPinBase = compPinBase.copyOf(compPinBase.size shl 1)
        }

        compPinBase[cIdx] = totalPinCount
        totalPinCount += if (component is Port) 2 else component.allPins.size
    }

    /**
     * Adds multiple components to the builder. This must be called before any connections can be made with the pins of the component.
     * */
    override fun add(vararg components: ElectricalComponent) {
        validateUsage()

        for (i in components.indices) {
            add(components[i])
        }
    }

    /**
     * Makes a connection between the two pins. The components that own these pins must be already added.
     * */
    override fun join(a: ElectricalPin, b: ElectricalPin) {
        validateUsage()

        if (a.component === b.component) {
            error("Cannot connect pins $a and $b (they belong to the same component)!")
        }

        val cIdxA = compToIndex[a.component] ?: error("Node ${a.component} is not added")
        val cIdxB = compToIndex[b.component] ?: error("Node ${b.component} is not added")
        val pinIdA = pinIdOf(a, cIdxA)
        val pinIdB = pinIdOf(b, cIdxB)

        val lo = if (pinIdA < pinIdB) pinIdA else pinIdB
        val hi = if (pinIdA < pinIdB) pinIdB else pinIdA
        val key = (lo.toLong() shl 32) or (hi.toLong() and 0xFFFFFFFFL)

        if (!addEdgeKey(key)) {
            return
        }

        val e = edgeCount

        if (e == edgePinA.size) {
            val nextCap = edgePinA.size shl 1
            edgePinA = edgePinA.copyOf(nextCap)
            edgePinB = edgePinB.copyOf(nextCap)
            edgeCompA = edgeCompA.copyOf(nextCap)
            edgeCompB = edgeCompB.copyOf(nextCap)
        }

        edgePinA[e] = pinIdA
        edgePinB[e] = pinIdB
        edgeCompA[e] = cIdxA
        edgeCompB[e] = cIdxB
        edgeCount = e + 1
    }

    /**
     * Grounds the specified pin. This turns the whole node where [pin] is involved into the ground node.
     * */
    override fun ground(pin: ElectricalPin) {
        validateUsage()
        val cIdx = compToIndex[pin.component] ?: error("Node ${pin.component} is not added")
        val pinId = pinIdOf(pin, cIdx)
        val g = groundedPinCount

        if (g == groundedPinIds.size) {
            groundedPinIds = groundedPinIds.copyOf(groundedPinIds.size shl 1)
        }

        groundedPinIds[g] = pinId
        groundedPinCount = g + 1
    }

    /**
     * Builds all sub solvers. It also ensures each sub solver has a chosen reference node.
     * */
    fun build(dt: Double, useLineOptimization: Boolean, constructionOptions: ElectricalSimulation.ConstructionOptions): SubSolverSet<ElectricalSimulation> {
        validateUsage()
        val compCount = compList.size

        if (compCount == 0) {
            return SubSolverSet(emptyList())
        }

        val compParent = IntArray(compCount) { it }
        val compSize = IntArray(compCount) { 1 }

        fun findComp(x: Int): Int {
            var r = x

            while (compParent[r] != r) {
                compParent[r] = compParent[compParent[r]]
                r = compParent[r]
            }

            return r
        }

        for (e in 0 until edgeCount) {
            val ra = findComp(edgeCompA[e])
            val rb = findComp(edgeCompB[e])

            if (ra != rb) {
                if (compSize[ra] < compSize[rb]) {
                    compParent[ra] = rb
                    compSize[rb] += compSize[ra]
                }
                else {
                    compParent[rb] = ra
                    compSize[ra] += compSize[rb]
                }
            }
        }

        val rootToIsland = IntArray(compCount) { -1 }
        var islandCount = 0

        for (c in 0 until compCount) {
            val r = findComp(c)

            if (rootToIsland[r] == -1) {
                rootToIsland[r] = islandCount++
            }
        }

        val compIsland = IntArray(compCount)
        val islandCompCounts = IntArray(islandCount)

        for (c in 0 until compCount) {
            val isl = rootToIsland[findComp(c)]
            compIsland[c] = isl
            islandCompCounts[isl]++
        }

        val islandCompPtr = IntArray(islandCount + 1)

        for (isl in 0 until islandCount) {
            islandCompPtr[isl + 1] = islandCompPtr[isl] + islandCompCounts[isl]
        }

        val islandCompOrder = IntArray(compCount)
        val compWritePos = islandCompPtr.copyOf(islandCount)

        for (c in 0 until compCount) {
            val isl = compIsland[c]
            islandCompOrder[compWritePos[isl]++] = c
        }

        val pinCount = totalPinCount
        val allPins = arrayOfNulls<ElectricalPin>(pinCount)
        val pinIsland = IntArray(pinCount)

        for (c in 0 until compCount) {
            val comp = compList[c]
            val isl = compIsland[c]
            val base = compPinBase[c]

            if (comp is Port) {
                allPins[base] = comp.positive
                allPins[base + 1] = comp.negative
                pinIsland[base] = isl
                pinIsland[base + 1] = isl
            }
            else {
                val pins = comp.allPins

                for (k in pins.indices) {
                    allPins[base + k] = pins[k]
                    pinIsland[base + k] = isl
                }
            }
        }

        val pinParent = IntArray(pinCount) { it }
        val pinSize = IntArray(pinCount) { 1 }
        val pinGrounded = BooleanArray(pinCount)

        fun findPin(x: Int): Int {
            var r = x

            while (pinParent[r] != r) {
                pinParent[r] = pinParent[pinParent[r]]
                r = pinParent[r]
            }

            return r
        }

        val islandHasGround = BooleanArray(islandCount)

        for (g in 0 until groundedPinCount) {
            val p = groundedPinIds[g]
            pinGrounded[p] = true
            islandHasGround[pinIsland[p]] = true
        }

        for (e in 0 until edgeCount) {
            val ra = findPin(edgePinA[e])
            val rb = findPin(edgePinB[e])

            if (ra != rb) {
                val grounded = pinGrounded[ra] || pinGrounded[rb]

                if (pinSize[ra] < pinSize[rb]) {
                    pinParent[ra] = rb
                    pinSize[rb] += pinSize[ra]
                    pinGrounded[rb] = grounded
                }
                else {
                    pinParent[rb] = ra
                    pinSize[ra] += pinSize[rb]
                    pinGrounded[ra] = grounded
                }
            }
        }

        for (isl in 0 until islandCount) {
            if (islandHasGround[isl]) {
                continue
            }

            var refCompIdx = -1
            val start = islandCompPtr[isl]
            val end = islandCompPtr[isl + 1]

            for (pos in start until end) {
                val c = islandCompOrder[pos]
                val comp = compList[c]

                if (comp is Port && comp !is Resistor) {
                    refCompIdx = c
                    break
                }
            }

            if (refCompIdx == -1) {
                for (pos in start until end) {
                    val c = islandCompOrder[pos]

                    if (compList[c] is Port) {
                        refCompIdx = c
                        break
                    }
                }
            }

            check(refCompIdx != -1) {
                "Could not find a known node to select as reference"
            }

            val negPinId = compPinBase[refCompIdx] + 1
            pinGrounded[findPin(negPinId)] = true
        }

        val compRemoved = if (useLineOptimization) BooleanArray(compCount) else null
        val rootRemoved = if (useLineOptimization) BooleanArray(pinCount) else null
        val islandAddedSystems = if (useLineOptimization) Array(islandCount) { ArrayList<ResistorSystem>() } else null

        if (useLineOptimization) {
            val pinCompIdx = IntArray(pinCount)

            for (c in 0 until compCount) {
                val comp = compList[c]
                val base = compPinBase[c]

                if (comp is Port) {
                    pinCompIdx[base] = c
                    pinCompIdx[base + 1] = c
                }
                else {
                    val pins = comp.allPins

                    for (k in pins.indices) {
                        pinCompIdx[base + k] = c
                    }
                }
            }

            val rootDeg = IntArray(pinCount)
            val rootPin0 = IntArray(pinCount) { -1 }
            val rootPin1 = IntArray(pinCount) { -1 }

            for (p in 0 until pinCount) {
                val r = findPin(p)
                val d = rootDeg[r]

                if (d == 0) {
                    rootPin0[r] = p
                }
                else if (d == 1) {
                    rootPin1[r] = p
                }

                rootDeg[r] = d + 1
            }

            val isInternal = BooleanArray(pinCount)
            val candidateRoots = IntArray(pinCount)
            var candidateCount = 0

            for (r in 0 until pinCount) {
                if (rootDeg[r] == 2 && !pinGrounded[r]) {
                    val c0 = pinCompIdx[rootPin0[r]]
                    val c1 = pinCompIdx[rootPin1[r]]

                    if (c0 != c1 && compList[c0] is Resistor && compList[c1] is Resistor) {
                        isInternal[r] = true
                        candidateRoots[candidateCount++] = r
                    }
                }
            }

            if (candidateCount > 0) {
                val remainingCandidate = isInternal.copyOf()
                val visitedRootStamp = IntArray(pinCount)
                val visitedCompStamp = IntArray(compCount)
                var stamp = 0

                val chainResistors = IntArray(candidateCount + 2)
                val chainNodes = IntArray(candidateCount + 1)
                val chainExtPin = IntArray(2)

                for (ci in 0 until candidateCount) {
                    val anchor = candidateRoots[ci]

                    if (!remainingCandidate[anchor]) {
                        continue
                    }

                    remainingCandidate[anchor] = false
                    stamp++

                    var rCount = 0
                    var nCount = 0
                    var foundCycle = false

                    for (dir in 0 until 2) {
                        var curPin = if (dir == 0) rootPin0[anchor] else rootPin1[anchor]

                        while (true) {
                            val cIdx = pinCompIdx[curPin]

                            if (visitedCompStamp[cIdx] == stamp) {
                                foundCycle = true
                                break
                            }

                            visitedCompStamp[cIdx] = stamp
                            chainResistors[rCount++] = cIdx

                            val base = compPinBase[cIdx]
                            val oppPin = if (curPin == base) base + 1 else base
                            val oppRoot = findPin(oppPin)

                            if (oppRoot == anchor || visitedRootStamp[oppRoot] == stamp) {
                                foundCycle = true
                                break
                            }

                            visitedRootStamp[oppRoot] = stamp

                            if (!isInternal[oppRoot]) {
                                chainExtPin[dir] = oppPin
                                break
                            }

                            chainNodes[nCount++] = oppRoot

                            if (!remainingCandidate[oppRoot]) {
                                foundCycle = true
                                break
                            }

                            remainingCandidate[oppRoot] = false
                            val np0 = rootPin0[oppRoot]
                            val np1 = rootPin1[oppRoot]
                            curPin = if (np0 != oppPin) np0 else np1
                        }

                        if (foundCycle) {
                            break
                        }

                        if (dir == 0) {
                            var lo = 0
                            var hi = rCount - 1

                            while (lo < hi) {
                                val tmp = chainResistors[lo]
                                chainResistors[lo] = chainResistors[hi]
                                chainResistors[hi] = tmp
                                lo++
                                hi--
                            }

                            lo = 0
                            hi = nCount - 1

                            while (lo < hi) {
                                val tmp = chainNodes[lo]
                                chainNodes[lo] = chainNodes[hi]
                                chainNodes[hi] = tmp
                                lo++
                                hi--
                            }

                            chainNodes[nCount++] = anchor
                        }
                    }

                    if (foundCycle) {
                        continue
                    }

                    val resArr = Array(rCount) { idx -> compList[chainResistors[idx]] as Resistor }
                    val vNodes = arrayOfNulls<ElectricalNode>(rCount + 1)
                    val firstExtPinId = chainExtPin[0]
                    val lastExtPinId = chainExtPin[1]
                    vNodes[0] = ElectricalNode(ElectricalNode.VIRTUAL_ID, arrayOf(allPins[firstExtPinId]!!))

                    for (k in 0 until nCount) {
                        val intRoot = chainNodes[k]
                        rootRemoved!![intRoot] = true
                        vNodes[k + 1] = ElectricalNode(
                            ElectricalNode.VIRTUAL_ID,
                            arrayOf(allPins[rootPin0[intRoot]]!!, allPins[rootPin1[intRoot]]!!)
                        )
                    }

                    vNodes[rCount] = ElectricalNode(ElectricalNode.VIRTUAL_ID, arrayOf(allPins[lastExtPinId]!!))

                    @Suppress("UNCHECKED_CAST")
                    val system = ResistorSystem.createFast(resArr, vNodes as Array<ElectricalNode>)

                    allPins[firstExtPinId] = system.positive
                    allPins[lastExtPinId] = system.negative

                    for (idx in 0 until rCount) {
                        compRemoved!![chainResistors[idx]] = true
                    }

                    val isl = compIsland[chainResistors[0]]
                    islandAddedSystems!![isl].add(system)
                }
            }
        }

        val rootToNodeIdx = IntArray(pinCount) { -1 }
        val islandGroundPinCount = IntArray(islandCount)
        val islandNodeCount = IntArray(islandCount)

        for (p in 0 until pinCount) {
            val r = findPin(p)

            if (rootRemoved != null && rootRemoved[r]) {
                continue
            }

            val isl = pinIsland[p]

            if (pinGrounded[r]) {
                islandGroundPinCount[isl]++
            }
            else if (rootToNodeIdx[r] == -1) {
                rootToNodeIdx[r] = islandNodeCount[isl]++
            }
        }

        val simulations = ArrayList<ElectricalSimulation>(islandCount)
        val islandNodeBase = IntArray(islandCount + 1)

        for (isl in 0 until islandCount) {
            islandNodeBase[isl + 1] = islandNodeBase[isl] + islandNodeCount[isl]
        }

        val totalNonGroundNodes = islandNodeBase[islandCount]
        val nodePinCounts = IntArray(totalNonGroundNodes)

        for (p in 0 until pinCount) {
            val r = findPin(p)

            if (rootRemoved != null && rootRemoved[r]) {
                continue
            }

            if (!pinGrounded[r]) {
                val isl = pinIsland[p]
                val globalNode = islandNodeBase[isl] + rootToNodeIdx[r]
                nodePinCounts[globalNode]++
            }
        }

        val groundArrays = Array(islandCount) { isl ->
            arrayOfNulls<ElectricalPin>(islandGroundPinCount[isl])
        }
        val groundCursor = IntArray(islandCount)

        val nodePinArrays = Array(totalNonGroundNodes) { gNode ->
            arrayOfNulls<ElectricalPin>(nodePinCounts[gNode])
        }
        val nodePinCursor = IntArray(totalNonGroundNodes)

        for (p in 0 until pinCount) {
            val r = findPin(p)

            if (rootRemoved != null && rootRemoved[r]) {
                continue
            }

            val pin = allPins[p]!!
            val isl = pinIsland[p]

            if (pinGrounded[r]) {
                groundArrays[isl][groundCursor[isl]++] = pin
            }
            else {
                val globalNode = islandNodeBase[isl] + rootToNodeIdx[r]
                nodePinArrays[globalNode][nodePinCursor[globalNode]++] = pin
            }
        }

        @Suppress("UNCHECKED_CAST")
        for (isl in 0 until islandCount) {
            val start = islandCompPtr[isl]
            val end = islandCompPtr[isl + 1]
            val islandComps: Array<ElectricalComponent>

            if (compRemoved == null) {
                val count = end - start
                islandComps = Array(count) { k -> compList[islandCompOrder[start + k]] }
            }
            else {
                var kept = 0

                for (pos in start until end) {
                    if (!compRemoved[islandCompOrder[pos]]) {
                        kept++
                    }
                }

                val added = islandAddedSystems!![isl]
                val arr = arrayOfNulls<ElectricalComponent>(kept + added.size)
                var write = 0

                for (pos in start until end) {
                    val c = islandCompOrder[pos]

                    if (!compRemoved[c]) {
                        arr[write++] = compList[c]
                    }
                }

                for (i in added.indices) {
                    arr[write++] = added[i]
                }

                islandComps = arr as Array<ElectricalComponent>
            }

            val gPins = groundArrays[isl] as Array<ElectricalPin>
            val gNode = ElectricalNode(ElectricalNode.GROUND_ID, gPins)
            val nBase = islandNodeBase[isl]
            val nCount = islandNodeCount[isl]
            val nonGroundNodes = Array(nCount) { id ->
                ElectricalNode(id, nodePinArrays[nBase + id] as Array<ElectricalPin>)
            }

            simulations.add(
                ElectricalSimulation.createFast(
                    dt,
                    islandComps,
                    constructionOptions,
                    gNode,
                    nonGroundNodes
                )
            )
        }

        return SubSolverSet(simulations)
    }
}