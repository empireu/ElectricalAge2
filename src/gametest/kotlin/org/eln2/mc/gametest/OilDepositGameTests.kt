package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.ResourceKey
import net.minecraft.util.RandomSource
import net.minecraft.util.valueproviders.ConstantInt
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.levelgen.placement.PlacedFeature
import net.minecraft.world.level.storage.loot.LootTable
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.world.ForgeBiomeModifiers
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.MODID
import org.eln2.mc.common.content.OilBearingRockBlock
import org.eln2.mc.common.content.OilDepositConfiguration
import org.eln2.mc.common.content.Reservoir
import org.eln2.mc.common.content.ReservoirRockBlock
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.resource

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object OilDepositGameTests {
    private val PLACED_FEATURES = mapOf(
        "oil_deposit" to "add_oil_deposit",
        "oil_deposit_rich" to "add_oil_deposit_rich",
        "gas_deposit" to "add_gas_deposit",
        "gas_deposit_rich" to "add_gas_deposit_rich"
    )

    private val ROCK get() = Eln2Petroleum.OIL_BEARING_ROCK.get()

    private fun GameTestHelper.placedFeature(name: String): PlacedFeature =
        level.registryAccess()
            .registryOrThrow(Registries.PLACED_FEATURE)
            .get(ResourceKey.create(Registries.PLACED_FEATURE, resource(name)))
            ?: gameTestFail("Placed feature $name is not registered")

    private fun GameTestHelper.fillBox(low: BlockPos, high: BlockPos, block: Block) {
        BlockPos.betweenClosed(low, high).forEach { setBlock(it.immutable(), block) }
    }

    private fun GameTestHelper.findRocks(low: BlockPos, high: BlockPos): List<BlockPos> =
        BlockPos.betweenClosed(absolutePos(low), absolutePos(high))
            .map { it.immutable() }
            .filter { level.getBlockState(it).`is`(ROCK) }

    @GameTest(template = ARENA)
    @JvmStatic
    fun oilDepositsAreAddedToTheirBiomes(helper: GameTestHelper) {
        val modifiers = helper.level.registryAccess().registryOrThrow(ForgeRegistries.Keys.BIOME_MODIFIERS)

        PLACED_FEATURES.forEach { (featureName, modifierName) ->
            val feature = helper.placedFeature(featureName)

            val modifier = modifiers.get(ResourceKey.create(ForgeRegistries.Keys.BIOME_MODIFIERS, resource(modifierName)))
                as? ForgeBiomeModifiers.AddFeaturesBiomeModifier
                ?: gameTestFail("Biome modifier $modifierName is not registered as an add features modifier")

            checkThat(modifier.biomes().size() > 0) {
                "$modifierName targets no biomes"
            }

            checkThat(modifier.biomes().all { it.value().generationSettings.hasFeature(feature) }) {
                "$modifierName was not applied to every biome it targets"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun oilDepositReplacesOnlyStoneAndIsFullySaturated(helper: GameTestHelper) {
        val low = BlockPos(2, 1, 2)
        val high = BlockPos(8, 5, 8)
        val center = BlockPos(5, 3, 5)

        helper.fillBox(low, high, Blocks.STONE)
        helper.setBlock(center, Blocks.DIAMOND_ORE)

        val configuration = OilDepositConfiguration(
            ConstantInt.of(1), ConstantInt.of(0), ConstantInt.of(2), ConstantInt.of(1), ConstantInt.of(0)
        )

        val isPlaced = Eln2Petroleum.OIL_DEPOSIT_FEATURE.get().place(
            configuration,
            helper.level,
            helper.level.chunkSource.generator,
            RandomSource.create(1L),
            helper.absolutePos(center)
        )

        val rocks = helper.findRocks(low, high)

        checkThat(isPlaced && rocks.size > 20) {
            "Expected a pocket of oil-bearing rock, placed $isPlaced with ${rocks.size} blocks"
        }

        checkThat(rocks.all { ReservoirRockBlock.getSaturation(helper.level.getBlockState(it)) == ReservoirRockBlock.MAX_SATURATION }) {
            "Some of the generated rock is not saturated"
        }

        helper.assertBlockPresent(Blocks.DIAMOND_ORE, center)
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun reservoirSurveyFollowsTheRockAndSkipsDrainedBlocks(helper: GameTestHelper) {
        val start = BlockPos(2, 2, 2)
        val length = 6

        repeat(length) { helper.setBlock(start.east(it), ROCK) }

        val isolated = start.south(3)
        helper.setBlock(isolated, ROCK)

        val drained = start.east(3)
        helper.setBlock(drained, ROCK.defaultBlockState().setValue(ReservoirRockBlock.SATURATION, 0))

        val found = Reservoir.survey(helper.level, helper.absolutePos(start))

        checkThat(found.size == length - 1) {
            "Expected ${length - 1} rocks with oil, found ${found.size}"
        }

        checkThat(helper.absolutePos(drained) !in found && helper.absolutePos(isolated) !in found) {
            "The survey returned a drained or a disconnected rock"
        }

        checkThat(found.last() == helper.absolutePos(start.east(length - 1))) {
            "The survey should end with the farthest rock, but it ends with ${found.last()}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun rockReleasesItsOilExactlyOnce(helper: GameTestHelper) {
        val position = BlockPos(3, 2, 3)
        helper.setBlock(position, ROCK)

        var released = 0.0

        repeat(ReservoirRockBlock.MAX_SATURATION * 2) {
            released += Reservoir.tap(helper.level, helper.absolutePos(position))
        }

        checkClose(
            ReservoirRockBlock.MAX_SATURATION * OilBearingRockBlock.OIL_PER_LEVEL,
            released,
            1e-6,
            "Released oil"
        )

        checkThat(Reservoir.survey(helper.level, helper.absolutePos(position)).isEmpty()) {
            "The drained rock still counts as oil"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun roadMarkingsFollowTheDirectionOfThePlayer(helper: GameTestHelper) {
        val player = helper.makeMockPlayer()

        mapOf(0.0f to Direction.Axis.Z, 90.0f to Direction.Axis.X).entries.forEachIndexed { index, (yaw, axis) ->
            val floor = BlockPos(3 + 3 * index, 1, 3)

            player.yRot = yaw
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Petroleum.MARKED_ASPHALT.item.get()))
            helper.setBlock(floor, Blocks.STONE)

            val absolute = helper.absolutePos(floor)
            val hit = BlockHitResult(Vec3.atCenterOf(absolute).add(0.0, 0.5, 0.0), Direction.UP, absolute, false)

            player.mainHandItem.useOn(UseOnContext(player, InteractionHand.MAIN_HAND, hit))
            helper.assertBlockProperty(floor.above(), BlockStateProperties.HORIZONTAL_AXIS, axis)
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun oilBlocksHaveLootTables(helper: GameTestHelper) {
        listOf(
            Eln2Petroleum.OIL_BEARING_ROCK,
            Eln2Petroleum.OIL_SEEP,
            Eln2Petroleum.ASPHALT,
            Eln2Petroleum.MARKED_ASPHALT
        ).forEach { block ->
            checkThat(helper.level.server.lootData.getLootTable(block.get().lootTable) !== LootTable.EMPTY) {
                "${block.name} has no loot table"
            }
        }

        helper.succeed()
    }
}
