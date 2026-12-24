package org.eln2.mc.gametest

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraftforge.fml.ModList
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.MODID
import org.eln2.mc.common.parts.PartRegistry
import java.nio.file.Files
import java.nio.file.Path

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object ItemAssetGameTests {
    private const val NAMESPACE_PREFIX = "$MODID:"

    private fun asset(path: String): Path? {
        val file = ModList.get().getModFileById(MODID).file
        val resource = file.findResource("assets", MODID, *path.split('/').toTypedArray())

        return resource.takeIf { Files.exists(it) }
    }

    private class ModelScan {
        val problems = ArrayList<String>()
        private val visited = HashSet<String>()

        fun scanModel(path: String) {
            if (!visited.add(path)) {
                return
            }

            val file = asset("models/$path.json")

            if (file == null) {
                problems.add("model $path")
                return
            }

            scanElement(Files.newBufferedReader(file).use { JsonParser.parseReader(it) })
        }

        private fun scanElement(element: JsonElement) {
            if (!element.isJsonObject) {
                return
            }

            element.asJsonObject.entrySet().forEach { (key, value) ->
                when {
                    key == "textures" -> value.asJsonObject.entrySet().forEach { (_, texture) ->
                        scanTexture(texture.asString)
                    }
                    key == "parent" && value.asString.startsWith(NAMESPACE_PREFIX) -> {
                        scanModel(value.asString.removePrefix(NAMESPACE_PREFIX))
                    }
                    key == "model" && value.isJsonPrimitive && value.asString.startsWith(NAMESPACE_PREFIX) -> {
                        val path = value.asString.removePrefix(NAMESPACE_PREFIX)

                        if (path.endsWith(".obj") && asset(path) == null) {
                            problems.add("geometry $path")
                        }
                    }
                    key != "elements" && key != "display" -> scanElement(value)
                }
            }
        }

        private fun scanTexture(texture: String) {
            if (!texture.startsWith(NAMESPACE_PREFIX)) {
                return
            }

            val path = texture.removePrefix(NAMESPACE_PREFIX)

            if (asset("textures/$path.png") == null) {
                problems.add("texture $path")
            }
        }
    }

    private fun items() = ForgeRegistries.ITEMS.entries
        .filter { (key, item) ->
            key.location().namespace == MODID && item !== PartRegistry.SPEC_CONTAINER_PART.item.get()
        }
        .map { (key, item) -> key.location().path to item }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everyItemHasAModelWithAllItsTextures(helper: GameTestHelper) {
        val problems = items().mapNotNull { (path, _) ->
            val scan = ModelScan()

            scan.scanModel("item/$path")

            if (scan.problems.isEmpty()) {
                null
            }
            else {
                "$path: ${scan.problems}"
            }
        }

        checkThat(problems.isEmpty()) {
            "${problems.size} items miss assets: $problems"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun everyItemHasAName(helper: GameTestHelper) {
        val nameless = items()
            .filter { (_, item) -> ItemStack(item).hoverName.string.contains(".$MODID.") }
            .map { (path, _) -> path }

        checkThat(nameless.isEmpty()) {
            "Items without a name: $nameless"
        }

        helper.succeed()
    }
}
