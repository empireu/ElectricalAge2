package org.eln2.mc.gametest

import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.TagKey
import net.minecraft.world.level.block.EntityBlock
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.BlockRegistry
import org.eln2.mc.common.content.modules.Eln2Petroleum

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object RelocationGameTests {
    private val UNMOVABLE = TagKey.create(Registries.BLOCK, ResourceLocation("forge", "relocation_not_supported"))

    @JvmStatic
    @GameTest(template = ARENA)
    fun blocksWithEntitiesRefuseRelocation(helper: GameTestHelper) {
        val blocks = BlockRegistry.BLOCKS.entries.map { it.get() }
        val movable = blocks.filter { it is EntityBlock && !it.defaultBlockState().`is`(UNMOVABLE) }

        checkThat(movable.isEmpty()) {
            "Other mods can move $movable"
        }

        checkThat(BlockRegistry.MULTIPART_BLOCK.get().defaultBlockState().`is`(UNMOVABLE)) {
            "Other mods can move multiparts"
        }

        checkThat(!Eln2Petroleum.ASPHALT.block.get().defaultBlockState().`is`(UNMOVABLE)) {
            "Asphalt does not have to stay in place"
        }

        helper.succeed()
    }
}
