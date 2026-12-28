package org.eln2.mc.client.recipes

/**
 * A process that turns materials into others.
 * Each input lists all materials that can be used for it.
 * */
class ProcessStep<M, P>(val process: P, val inputs: List<List<M>>, val outputs: List<M>)

/**
 * All processes on the way from raw materials to a product, sorted into rows.
 * The process that makes the product is in the last row, and each process is above the ones that use its products.
 * */
class ProcessChain<M, P>(val product: M, val rows: List<List<Place<M, P>>>, val links: List<Link<M, P>>) {
    sealed interface Place<M, P>

    class Node<M, P>(
        val process: P,
        val rawInputs: List<M>,
        val outputs: List<M>,
        val usedOutputs: Set<M>
    ) : Place<M, P>

    /**
     * Keeps a place free in a row that a link only passes.
     * */
    class Passage<M, P> : Place<M, P>

    class Link<M, P>(
        val material: M,
        val source: Node<M, P>,
        val target: Node<M, P>,
        val passages: List<Passage<M, P>>
    ) {
        val places: List<Place<M, P>> get() = listOf(source) + passages + target
    }
}

/**
 * Finds the cheapest way to make a product.
 * The cost of a material is the cost of its process and of everything that goes into it.
 * */
class ProcessChainFinder<M, P>(
    private val steps: List<ProcessStep<M, P>>,
    private val isRaw: (M) -> Boolean = { false },
    private val rawCostOf: (M) -> Double = { 0.0 },
    private val costOf: (P) -> Double = { 1.0 }
) {
    private class Source<M, P>(val step: ProcessStep<M, P>, val cost: Double)

    private val producedMaterials = steps.flatMapTo(HashSet()) { it.outputs }.apply { removeIf(isRaw) }
    private val sources = HashMap<M, Source<M, P>>()

    init {
        do {
            val improvements = steps.count(::improveSources)
        } while (improvements > 0)
    }

    private fun costOf(material: M) = if (material in producedMaterials) {
        sources[material]?.cost ?: Double.POSITIVE_INFINITY
    }
    else {
        rawCostOf(material)
    }

    private fun improveSources(step: ProcessStep<M, P>): Boolean {
        val cost = costOf(step.process) + step.inputs.sumOf { alternatives -> alternatives.minOf(::costOf) }

        if (cost.isInfinite()) {
            return false
        }

        var hasImproved = false

        for (output in step.outputs) {
            if (output in producedMaterials && cost < costOf(output) - TOLERANCE) {
                sources[output] = Source(step, cost)
                hasImproved = true
            }
        }

        return hasImproved
    }

    /**
     * Finds the steps that lead to the [last] one and how many steps are left after each of them.
     * */
    private fun findDepths(
        last: ProcessStep<M, P>,
        chosen: Map<M, ProcessStep<M, P>>
    ): Map<ProcessStep<M, P>, Int> {
        val depths = LinkedHashMap<ProcessStep<M, P>, Int>()

        fun visit(step: ProcessStep<M, P>, depth: Int) {
            if (depth > (depths[step] ?: -1)) {
                depths[step] = depth
                step.usedInputs().mapNotNull { chosen[it] }.forEach { visit(it, depth + 1) }
            }
        }

        visit(last, 0)

        return depths
    }

    private fun usedOutputs(
        product: M,
        chosen: Map<M, ProcessStep<M, P>>,
        steps: Set<ProcessStep<M, P>>
    ): Map<ProcessStep<M, P>, Set<M>> {
        val usedMaterials = steps.flatMapTo(LinkedHashSet()) { it.usedInputs() } + product

        return steps.associateWith { step ->
            step.outputs.filterTo(LinkedHashSet()) { it in usedMaterials && chosen[it] === step }
        }
    }

    /**
     * Drops steps whose product another step of the chain makes as well.
     * */
    private fun shareSteps(product: M, chosen: MutableMap<M, ProcessStep<M, P>>) {
        while (true) {
            val steps = findDepths(chosen.getValue(product), chosen).keys

            val replacements = usedOutputs(product, chosen, steps).firstNotNullOfOrNull { (step, materials) ->
                val others = steps.filter { it !== step && it.outputs.containsAll(materials) }

                others
                    .firstOrNull { other -> step !in findDepths(other, chosen) }
                    ?.let { other -> materials.associateWith { other } }
            } ?: return

            chosen.putAll(replacements)
        }
    }

    fun find(product: M): ProcessChain<M, P>? {
        if (product !in sources) {
            return null
        }

        val chosen = sources.mapValuesTo(HashMap()) { it.value.step }

        shareSteps(product, chosen)

        val depths = findDepths(chosen.getValue(product), chosen)
        val usedOutputs = usedOutputs(product, chosen, depths.keys)

        val nodes = depths.keys.associateWith { step ->
            ProcessChain.Node<M, P>(
                step.process,
                step.usedInputs().filter { it !in producedMaterials },
                step.outputs.distinct(),
                usedOutputs.getValue(step)
            )
        }

        val links = depths.keys.flatMap { target ->
            target.usedInputs().mapNotNull { material ->
                val source = chosen[material]
                    ?: return@mapNotNull null

                ProcessChain.Link(
                    material,
                    nodes.getValue(source),
                    nodes.getValue(target),
                    List(depths.getValue(source) - depths.getValue(target) - 1) { ProcessChain.Passage() }
                )
            }
        }

        val rows = List(depths.values.max() + 1) { ArrayList<ProcessChain.Place<M, P>>() }

        depths.forEach { (step, depth) -> rows[depth].add(nodes.getValue(step)) }

        depths.keys.forEach { target ->
            links.filter { it.target === nodes.getValue(target) }.forEach { link ->
                link.passages.asReversed().forEachIndexed { index, passage ->
                    rows[depths.getValue(target) + 1 + index].add(passage)
                }
            }
        }

        sortRows(rows, links)

        return ProcessChain(product, rows.asReversed(), links)
    }

    private fun ProcessStep<M, P>.usedInputs() = inputs.map { alternatives -> alternatives.minBy(::costOf) }.distinct()

    /**
     * Puts each place above the ones that it leads to, which avoids most crossings.
     * */
    private fun sortRows(rows: List<MutableList<ProcessChain.Place<M, P>>>, links: List<ProcessChain.Link<M, P>>) {
        val steps = links.flatMap { it.places.zipWithNext() }

        rows.zipWithNext { lowerRow, row ->
            val positions = row.associateWith { place ->
                steps.filter { it.first === place }.map { lowerRow.indexOf(it.second) }.average()
            }

            row.sortBy { positions.getValue(it) }
        }
    }

    companion object {
        private const val TOLERANCE = 1e-9
    }
}
