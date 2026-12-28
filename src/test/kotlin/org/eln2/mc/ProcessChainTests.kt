package org.eln2.mc

import org.eln2.mc.client.recipes.ProcessChain
import org.eln2.mc.client.recipes.ProcessChainFinder
import org.eln2.mc.client.recipes.ProcessStep
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ProcessChainTests {
    private fun step(name: String, inputs: String, outputs: String) = ProcessStep(
        name,
        inputs.split(" ").filter { it.isNotEmpty() }.map { it.split("|") },
        outputs.split(" ")
    )

    private fun ProcessChain<String, String>.describe() = rows.map { row ->
        row.map { place ->
            when (place) {
                is ProcessChain.Node -> place.process
                is ProcessChain.Passage -> "-"
            }
        }
    }

    private fun ProcessChain<String, String>.node(process: String) = rows.flatten()
        .filterIsInstance<ProcessChain.Node<String, String>>()
        .first { it.process == process }

    @Test
    fun `chain leads from raw materials to the product`() {
        val finder = ProcessChainFinder(
            listOf(
                step("burn", "sulfur", "dioxide"),
                step("separate", "", "nitrogen oxygen argon"),
                step("react", "dioxide oxygen", "trioxide"),
                step("absorb", "trioxide water", "acid")
            )
        )

        val chain = finder.find("acid")!!

        assertEquals(listOf(listOf("burn", "separate"), listOf("react"), listOf("absorb")), chain.describe())
        assertEquals(listOf("sulfur"), chain.node("burn").rawInputs)
        assertEquals(listOf("water"), chain.node("absorb").rawInputs)
        assertEquals(setOf("oxygen"), chain.node("separate").usedOutputs)
        assertEquals(setOf("acid"), chain.node("absorb").usedOutputs)
        assertEquals(setOf("dioxide", "oxygen", "trioxide"), chain.links.map { it.material }.toSet())
    }

    @Test
    fun `chain takes the shortest way and the cheapest alternative`() {
        val steps = listOf(
            step("long 1", "ore", "powder"),
            step("long 2", "powder", "metal"),
            step("short", "scrap", "metal"),
            step("cast", "powder|metal|clay", "part"),
            step("polish", "metal", "mirror")
        )

        assertEquals(listOf(listOf("short"), listOf("polish")), ProcessChainFinder(steps).find("mirror")!!.describe())
        assertEquals(listOf(listOf("cast")), ProcessChainFinder(steps).find("part")!!.describe())
        assertEquals(listOf("clay"), ProcessChainFinder(steps).find("part")!!.node("cast").rawInputs)

        val costs = mapOf("long 1" to 0.4, "long 2" to 0.4)
        val preferring = ProcessChainFinder(steps, costOf = { costs[it] ?: 1.0 })

        assertEquals(
            listOf(listOf("long 1"), listOf("long 2"), listOf("polish")),
            preferring.find("mirror")!!.describe()
        )
    }

    @Test
    fun `chain does not run in circles`() {
        val finder = ProcessChainFinder(
            listOf(
                step("boil", "water", "steam"),
                step("condense", "steam", "water"),
                step("melt", "ice", "water"),
                step("freeze", "water", "ice"),
                step("dissolve", "water salt", "brine")
            ),
            isRaw = { it == "water" }
        )

        assertEquals(listOf(listOf("dissolve")), finder.find("brine")!!.describe())
        assertNull(finder.find("water"))
        assertNull(finder.find("salt"))

        val closed = ProcessChainFinder(listOf(step("one", "a", "b"), step("two", "b", "a"), step("three", "b", "c")))

        assertNull(closed.find("c"))
    }

    @Test
    fun `chain avoids expensive raw materials and uses by-products`() {
        val steps = listOf(
            step("concentrate", "spring", "acid"),
            step("mix", "salt water", "brine"),
            step("split brine", "brine", "chlorine hydrogen"),
            step("split water", "water", "hydrogen oxygen"),
            step("burn", "hydrogen chlorine", "chloride"),
            step("absorb", "chloride water", "acid")
        )

        val expectedChain = listOf(listOf("mix"), listOf("split brine"), listOf("burn"), listOf("absorb"))
        val finder = ProcessChainFinder(steps, rawCostOf = { mapOf("spring" to 9.0)[it] ?: 0.0 })

        assertEquals(expectedChain, finder.find("acid")!!.describe())
        assertEquals(setOf("chlorine", "hydrogen"), finder.find("acid")!!.node("split brine").usedOutputs)
        assertEquals(listOf(listOf("concentrate")), ProcessChainFinder(steps).find("acid")!!.describe())
    }

    @Test
    fun `links that pass a row keep a place there`() {
        val finder = ProcessChainFinder(
            listOf(
                step("electrolysis", "brine", "chlorine hydrogen"),
                step("burn", "chlorine hydrogen", "chloride"),
                step("chlorinate", "chloride silicon", "silane"),
                step("reduce", "silane hydrogen", "polysilicon")
            )
        )

        val chain = finder.find("polysilicon")!!

        assertEquals(
            listOf(listOf("electrolysis"), listOf("burn", "-"), listOf("chlorinate", "-"), listOf("reduce")),
            chain.describe()
        )

        assertEquals(setOf("chlorine", "hydrogen"), chain.node("electrolysis").usedOutputs)

        val long = chain.links.first { it.passages.isNotEmpty() }

        assertEquals("electrolysis", long.source.process)
        assertEquals("reduce", long.target.process)
        assertEquals(listOf(1, 2), long.passages.map { passage -> chain.rows.indexOfFirst { passage in it } })
    }
}
