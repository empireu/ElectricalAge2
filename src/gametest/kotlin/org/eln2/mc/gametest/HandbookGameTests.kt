package org.eln2.mc.gametest

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.level.block.Blocks
import net.minecraftforge.fml.ModList
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.registries.ForgeRegistries
import org.ageseries.libage.data.requireLocator
import org.eln2.mc.Locators
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.Cell
import java.nio.file.Files

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object HandbookGameTests {
    private const val TICKS_PER_MACHINE = 2
    private val POSITION = arenaPosition(6, 6)

    private val SIDES = mapOf(
        Direction.SOUTH to "front",
        Direction.NORTH to "back",
        Direction.WEST to "left",
        Direction.EAST to "right"
    )

    private val KINDS = mapOf(
        "thermal" to "heat",
        "electrical" to "power",
        "signal" to "signal",
        "kinetic" to "shaft"
    )

    private val PORTS_ABOVE_THE_FLOOR = setOf(
        "steam_turbine" to "shaft"
    )

    private val REDSTONE_PORTS = setOf(
        "pressure_boiler" to "signal"
    )

    private data class DocumentedPort(val kind: String, val side: String)

    private fun readJson(name: String): JsonObject {
        val file = ModList.get().getModFileById(MODID).file.findResource("assets", MODID, "handbook", "en_us", name)

        return Files.newBufferedReader(file).use { JsonParser.parseReader(it) }.asJsonObject
    }

    private fun JsonArray?.strings() = this?.map { it.asString }.orEmpty()

    private fun readPages() = readJson("manifest.json").getAsJsonArray("sections")
        .flatMap { readJson(it.asString).getAsJsonArray("pages") }
        .map(JsonElement::getAsJsonObject)

    private fun JsonObject.blocks(type: String) = getAsJsonArray("blocks")
        .map(JsonElement::getAsJsonObject)
        .filter { it.get("type").asString == type }

    @GameTest(template = ARENA)
    @JvmStatic
    fun handbookOnlyNamesItemsThatExist(helper: GameTestHelper) {
        val items = readPages().flatMap { page ->
            page.getAsJsonArray("items").strings() +
                listOfNotNull(page.get("icon")?.asString) +
                page.blocks("items").flatMap { it.getAsJsonArray("items").strings() }
        }

        val missing = items.distinct().filter { id ->
            val location = if (':' in id) {
                ResourceLocation.tryParse(id)
            }
            else {
                ResourceLocation.tryBuild(MODID, id)
            }

            location == null ||
                !ForgeRegistries.ITEMS.containsKey(location) && !ForgeRegistries.BLOCKS.containsKey(location)
        }

        checkThat(items.isNotEmpty() && missing.isEmpty()) {
            "The handbook names items that don't exist: $missing"
        }

        helper.succeed()
    }

    private fun documentedPorts(block: JsonObject) = block.getAsJsonArray("ports")
        .map(JsonElement::getAsJsonObject)
        .flatMap { port ->
            val sides = port.getAsJsonArray("sides").strings().flatMap { side ->
                if (side == "any") {
                    SIDES.values
                }
                else {
                    listOf(side)
                }
            }

            sides.map { DocumentedPort(port.get("kind").asString, it) }
        }
        .toSet()

    private fun connectedSide(port: MachinePort, probeCells: Set<Cell>): Direction {
        val machineCell = port.part?.cell()?.connections?.firstOrNull { it !in probeCells }
            ?: return port.side

        val machineBlock = machineCell.locator.requireLocator(Locators.BLOCK)

        return Direction.Plane.HORIZONTAL.firstOrNull { machineBlock.relative(it) == port.position } ?: port.side
    }

    private fun GameTestHelper.findWrongPorts(machine: Machine, documented: Set<DocumentedPort>): List<String> {
        val center = absolutePos(POSITION)

        machine.place(level, center)

        val ports = MachinePorts.survey(level, center)
        val probeCells = ports.mapNotNull { it.part?.cell() }.toSet()

        val actual = ports
            .mapNotNull { port ->
                KINDS[port.kind]?.let { DocumentedPort(it, SIDES.getValue(connectedSide(port, probeCells))) }
            }
            .toSet()

        MachinePorts.remove(level, center)
        ports.forEach { MachinePorts.remove(level, it.position) }

        val expected = documented.filter { port ->
            val key = machine.name to port.kind

            port.kind in KINDS.values &&
                port.side in SIDES.values &&
                key !in PORTS_ABOVE_THE_FLOOR &&
                key !in REDSTONE_PORTS
        }

        return (actual - documented).map { "${machine.name}: ${it.kind} on the ${it.side} is not in the handbook" } +
            (expected - actual).map { "${machine.name}: ${it.kind} on the ${it.side} doesn't exist" }
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun handbookNamesTheRightSidesOfMachines(helper: GameTestHelper) {
        val blocks = readPages().flatMap { it.blocks("ports") }
        val problems = ArrayList<String>()

        BlockPos.betweenClosed(POSITION.offset(-5, -1, -5), POSITION.offset(5, -1, 5)).forEach {
            helper.setBlock(it, Blocks.STONE)
        }

        blocks.forEachIndexed { index, block ->
            helper.runAtTickTime((index + 1L) * TICKS_PER_MACHINE) {
                val name = block.get("machine").asString
                val machine = MachinePorts.MACHINES.firstOrNull { it.name == name }

                if (machine == null) {
                    problems.add("There is no machine $name")
                }
                else {
                    problems.addAll(helper.findWrongPorts(machine, documentedPorts(block)))
                }
            }
        }

        helper.runAtTickTime((blocks.size + 1L) * TICKS_PER_MACHINE) {
            checkThat(blocks.isNotEmpty() && problems.isEmpty()) {
                problems.joinToString("; ")
            }

            helper.succeed()
        }
    }
}
