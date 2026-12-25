@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import net.minecraft.ChatFormatting
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.particles.DustParticleOptions
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.tags.BlockTags
import net.minecraft.util.RandomSource
import net.minecraft.util.valueproviders.IntProvider
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.WorldGenLevel
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.block.state.properties.IntegerProperty
import net.minecraft.world.level.material.MapColor
import net.minecraft.world.level.levelgen.Heightmap
import net.minecraft.world.level.levelgen.feature.Feature
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration
import org.eln2.mc.MODID
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.joml.Vector3f
import kotlin.math.ceil

//#region Blocks

abstract class ReservoirRockBlock(val amountPerLevel: Double) : Block(
    BlockBehaviour.Properties.copy(Blocks.STONE)
        .strength(2.0f, 6.0f)
        .requiresCorrectToolForDrops()
) {
    init {
        registerDefaultState(getStateDefinition().any().setValue(SATURATION, MAX_SATURATION))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(builder)
        builder.add(SATURATION)
    }

    companion object {
        const val MAX_SATURATION = 4

        val SATURATION: IntegerProperty = IntegerProperty.create("saturation", 0, MAX_SATURATION)

        fun getSaturation(state: BlockState): Int? {
            if (state.block !is ReservoirRockBlock) {
                return null
            }

            return state.getValue(SATURATION)
        }
    }
}

class OilBearingRockBlock : ReservoirRockBlock(OIL_PER_LEVEL) {
    override fun animateTick(state: BlockState, level: Level, position: BlockPos, random: RandomSource) {
        if (state.getValue(SATURATION) == 0 || random.nextInt(DRIP_INTERVAL) != 0) {
            return
        }

        if (!level.getBlockState(position.below()).isAir) {
            return
        }

        level.addParticle(
            DRIP_PARTICLE,
            position.x + random.nextDouble(),
            position.y - 0.05,
            position.z + random.nextDouble(),
            0.0, 0.0, 0.0
        )
    }

    companion object {
        const val OIL_PER_LEVEL = 50.0

        private const val DRIP_INTERVAL = 6
        private val DRIP_PARTICLE = DustParticleOptions(Vector3f(0.07f, 0.05f, 0.03f), 1.0f)
    }
}

class GasBearingRockBlock : ReservoirRockBlock(GAS_PER_LEVEL) {
    override fun animateTick(state: BlockState, level: Level, position: BlockPos, random: RandomSource) {
        if (state.getValue(SATURATION) != 0) {
            GasLeak.animate(level, position, random)
        }
    }

    companion object {
        const val GAS_PER_LEVEL = 4000.0
    }
}

class GasSeepBlock : Block(BlockBehaviour.Properties.copy(Blocks.COARSE_DIRT)) {
    override fun animateTick(state: BlockState, level: Level, position: BlockPos, random: RandomSource) {
        GasLeak.animate(level, position, random)
    }
}

private object GasLeak {
    private const val INTERVAL = 12

    fun animate(level: Level, position: BlockPos, random: RandomSource) {
        if (random.nextInt(INTERVAL) != 0 || !level.getBlockState(position.above()).isAir) {
            return
        }

        level.addParticle(
            ParticleTypes.CLOUD,
            position.x + random.nextDouble(),
            position.y + 1.02,
            position.z + random.nextDouble(),
            0.0, 0.03, 0.0
        )
    }
}

class OilSeepBlock : Block(
    BlockBehaviour.Properties.copy(Blocks.MUD)
        .strength(0.8f)
        .speedFactor(0.6f)
)

private fun asphaltProperties() = BlockBehaviour.Properties.copy(Blocks.STONE)
    .mapColor(MapColor.COLOR_GRAY)
    .strength(1.5f, 6.0f)
    .speedFactor(1.25f)

open class AsphaltBlock : Block(asphaltProperties()) {
    override fun appendHoverText(
        pStack: ItemStack,
        pLevel: BlockGetter?,
        pTooltip: MutableList<Component>,
        pFlag: TooltipFlag
    ) {
        super.appendHoverText(pStack, pLevel, pTooltip, pFlag)
        pTooltip.add(Component.translatable("tooltip.$MODID.asphalt.speed").withStyle(ChatFormatting.GRAY))
    }
}

class MarkedAsphaltBlock : AsphaltBlock() {
    init {
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_AXIS, Direction.Axis.Z))
    }

    override fun createBlockStateDefinition(pBuilder: StateDefinition.Builder<Block, BlockState>) {
        super.createBlockStateDefinition(pBuilder)
        pBuilder.add(BlockStateProperties.HORIZONTAL_AXIS)
    }

    override fun getStateForPlacement(pContext: BlockPlaceContext): BlockState = defaultBlockState()
        .setValue(BlockStateProperties.HORIZONTAL_AXIS, pContext.horizontalDirection.axis)

    @Suppress("OVERRIDE_DEPRECATION")
    override fun rotate(pState: BlockState, pRotation: Rotation): BlockState {
        if (pRotation == Rotation.NONE || pRotation == Rotation.CLOCKWISE_180) {
            return pState
        }

        return pState.cycle(BlockStateProperties.HORIZONTAL_AXIS)
    }
}

//#endregion

//#region Reservoir

object Reservoir {
    const val MAX_SURVEYED_BLOCKS = 4096

    fun survey(level: Level, start: BlockPos): ArrayList<BlockPos> {
        val rock = level.getBlockState(start).block
        val result = ArrayList<BlockPos>()
        val visited = LongOpenHashSet()
        val queue = LongArrayFIFOQueue()
        val neighbor = BlockPos.MutableBlockPos()

        visited.add(start.asLong())
        queue.enqueue(start.asLong())

        while (!queue.isEmpty && visited.size <= MAX_SURVEYED_BLOCKS) {
            val position = BlockPos.of(queue.dequeueLong())

            if (!level.isLoaded(position)) {
                continue
            }

            val state = level.getBlockState(position)

            if (!state.`is`(rock)) {
                continue
            }

            val saturation = ReservoirRockBlock.getSaturation(state)
                ?: continue

            if (saturation > 0) {
                result.add(position)
            }

            Direction.entries.forEach { direction ->
                neighbor.setWithOffset(position, direction)

                if (visited.add(neighbor.asLong())) {
                    queue.enqueue(neighbor.asLong())
                }
            }
        }

        return result
    }

    fun tap(level: Level, position: BlockPos): Double {
        if (!level.isLoaded(position)) {
            return 0.0
        }

        val state = level.getBlockState(position)
        val rock = state.block as? ReservoirRockBlock
            ?: return 0.0

        val saturation = state.getValue(ReservoirRockBlock.SATURATION)

        if (saturation == 0) {
            return 0.0
        }

        level.setBlock(
            position,
            state.setValue(ReservoirRockBlock.SATURATION, saturation - 1),
            Block.UPDATE_CLIENTS
        )

        return rock.amountPerLevel
    }
}

//#endregion

//#region Generation

class OilDepositConfiguration(
    val pockets: IntProvider,
    val spread: IntProvider,
    val horizontalRadius: IntProvider,
    val verticalRadius: IntProvider,
    val seepRadius: IntProvider,
    val rock: Block = Eln2Petroleum.OIL_BEARING_ROCK.get(),
    val seep: Block = Eln2Petroleum.OIL_SEEP.get()
) : FeatureConfiguration {
    companion object {
        private const val MAX_POCKETS = 8
        private const val MAX_REACH = 7

        val CODEC: Codec<OilDepositConfiguration> = RecordCodecBuilder.create { instance ->
            instance.group(
                IntProvider.codec(1, MAX_POCKETS).fieldOf("pockets").forGetter { it.pockets },
                IntProvider.codec(0, MAX_REACH).fieldOf("spread").forGetter { it.spread },
                IntProvider.codec(1, MAX_REACH).fieldOf("horizontal_radius").forGetter { it.horizontalRadius },
                IntProvider.codec(1, MAX_REACH).fieldOf("vertical_radius").forGetter { it.verticalRadius },
                IntProvider.codec(0, MAX_REACH).fieldOf("seep_radius").forGetter { it.seepRadius },
                BuiltInRegistries.BLOCK.byNameCodec().fieldOf("rock").forGetter { it.rock },
                BuiltInRegistries.BLOCK.byNameCodec().fieldOf("seep").forGetter { it.seep }
            ).apply(instance, ::OilDepositConfiguration)
        }
    }
}

class OilDepositFeature : Feature<OilDepositConfiguration>(OilDepositConfiguration.CODEC) {
    override fun place(context: FeaturePlaceContext<OilDepositConfiguration>): Boolean {
        val level = context.level()
        val random = context.random()
        val configuration = context.config()
        val origin = context.origin()

        var placed = 0

        repeat(configuration.pockets.sample(random)) { index ->
            val center = if (index == 0) {
                origin
            }
            else {
                val spread = configuration.spread.sample(random)

                origin.offset(
                    random.nextIntBetweenInclusive(-spread, spread),
                    random.nextIntBetweenInclusive(-1, 1),
                    random.nextIntBetweenInclusive(-spread, spread)
                )
            }

            placed += placePocket(
                level,
                configuration.rock,
                center,
                configuration.horizontalRadius.sample(random),
                configuration.verticalRadius.sample(random)
            )
        }

        if (placed < MIN_ROCKS_FOR_SEEP) {
            return placed > 0
        }

        placeSeep(level, configuration.seep, origin, configuration.seepRadius.sample(random), random)

        return true
    }

    private fun placePocket(
        level: WorldGenLevel,
        rock: Block,
        center: BlockPos,
        horizontalRadius: Int,
        verticalRadius: Int
    ): Int {
        val position = BlockPos.MutableBlockPos()
        val horizontalLimit = horizontalRadius + 0.5
        val verticalLimit = verticalRadius + 0.5
        var placed = 0

        for (x in -horizontalRadius..horizontalRadius) {
            for (y in -verticalRadius..verticalRadius) {
                for (z in -horizontalRadius..horizontalRadius) {
                    val horizontal = (x * x + z * z) / (horizontalLimit * horizontalLimit)
                    val vertical = (y * y) / (verticalLimit * verticalLimit)

                    if (horizontal + vertical > 1.0) {
                        continue
                    }

                    position.setWithOffset(center, x, y, z)

                    if (!level.getBlockState(position).`is`(BlockTags.BASE_STONE_OVERWORLD)) {
                        continue
                    }

                    if (level.setBlock(position, rock.defaultBlockState(), UPDATE_CLIENTS)) {
                        placed++
                    }
                }
            }
        }

        return placed
    }

    private fun placeSeep(level: WorldGenLevel, seep: Block, origin: BlockPos, radius: Int, random: RandomSource) {
        for (x in -radius..radius) {
            for (z in -radius..radius) {
                val distance = (x * x + z * z).toDouble() / (radius + 0.5) / (radius + 0.5)

                if (distance > 1.0 || random.nextDouble() < distance * SEEP_EDGE_GAPS) {
                    continue
                }

                val top = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, origin.x + x, origin.z + z) - 1
                val position = BlockPos(origin.x + x, top, origin.z + z)

                if (isSeepReplaceable(level.getBlockState(position))) {
                    level.setBlock(position, seep.defaultBlockState(), UPDATE_CLIENTS)
                }
            }
        }
    }

    private fun isSeepReplaceable(state: BlockState) =
        state.`is`(BlockTags.DIRT) ||
        state.`is`(BlockTags.SAND) ||
        state.`is`(BlockTags.TERRACOTTA) ||
        state.`is`(BlockTags.BASE_STONE_OVERWORLD) ||
        state.`is`(Blocks.GRAVEL) ||
        state.`is`(Blocks.SANDSTONE)

    companion object {
        private const val MIN_ROCKS_FOR_SEEP = 64
        private const val SEEP_EDGE_GAPS = 0.7
        private const val UPDATE_CLIENTS = Block.UPDATE_CLIENTS
    }
}

//#endregion
