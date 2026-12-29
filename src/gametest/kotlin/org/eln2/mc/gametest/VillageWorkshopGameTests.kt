package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.QuartPos
import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.resources.ResourceLocation
import net.minecraft.util.RandomSource
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.Mirror
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator
import net.minecraft.world.level.levelgen.RandomState
import net.minecraft.world.level.levelgen.presets.WorldPresets
import net.minecraft.world.level.levelgen.structure.BoundingBox
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings
import net.minecraft.world.level.storage.loot.LootParams
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets
import net.minecraft.world.level.storage.loot.parameters.LootContextParams
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.blocks.foundation.MultipartBlockEntity
import org.eln2.mc.common.content.PowerCellItem
import org.eln2.mc.common.content.SolarLightPart
import org.eln2.mc.common.content.StagingBlock
import org.eln2.mc.common.content.VillageWorkshops
import org.eln2.mc.common.content.modules.Eln2Firearms
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2InventoryPower
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.modules.world.Eln2Villages
import org.eln2.mc.common.content.vehicles.MotorbikeEntity
import org.eln2.mc.resource

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object VillageWorkshopGameTests {
    private val STAGING_POSITION = arenaPosition(8, 8)
    private val CRUSHER_OFFSET = BlockPos(-1, 0, -2)
    private val CRANK_OFFSET = BlockPos(-2, 0, -2)
    private val LIGHT_OFFSETS = listOf(BlockPos(-2, 0, 4), BlockPos(2, 0, 4))
    private val CHEST_OFFSET = BlockPos(2, 0, -2)
    private val WORKSHOP_TABLE = resource("chests/village_workshop")
    private const val VILLAGES_PER_TYPE = 10
    private const val ATTEMPTS_PER_ROW = 200
    private const val CHUNKS_BETWEEN_ATTEMPTS = 23

    private fun GameTestHelper.pave() {
        for (x in 0 until 16) {
            for (z in 0 until 16) {
                setBlock(arenaPosition(x, z).below(), Blocks.STONE)
            }
        }
    }

    private fun GameTestHelper.motorbikes(): List<MotorbikeEntity> =
        level.getEntitiesOfClass(MotorbikeEntity::class.java, AABB(absolutePos(STAGING_POSITION)).inflate(8.0))

    private fun GameTestHelper.checkLayout(staging: BlockPos, rotation: Rotation) {
        fun position(offset: BlockPos) = staging.offset(offset.rotate(rotation))

        checkThat(!getBlockState(staging).`is`(Eln2Villages.VILLAGE_WORKSHOP_STAGING_BLOCK.get())) {
            "The staging block is still there"
        }

        val crusher = getBlockEntity(position(CRUSHER_OFFSET)) as? CellBlockEntity<*>
            ?: gameTestFail("There is no crusher in $rotation")

        val crank = (getBlockEntity(position(CRANK_OFFSET)) as? MultipartBlockEntity)?.getPart(Direction.UP)
            ?: gameTestFail("There is no crank in $rotation")

        checkThat(crusher.cell.connections.contains(crank.cell())) {
            "The crank does not drive the crusher in $rotation"
        }

        LIGHT_OFFSETS.forEach { offset ->
            checkThat(
                (getBlockEntity(position(offset)) as? MultipartBlockEntity)?.getPart(Direction.UP) is SolarLightPart
            ) {
                "There is no light at $offset in $rotation"
            }
        }

        checkMotorbike(rotation)
    }

    private fun GameTestHelper.checkMotorbike(rotation: Rotation) {
        val motorbike = motorbikes().singleOrNull()
            ?: gameTestFail("There are ${motorbikes().size} motorbikes")

        checkThat(
            motorbike.tank.fluidAmount == 10 && motorbike.tank.fluid.fluid === Eln2ForgeFluids.NAPHTHA.get()
        ) {
            "The motorbike has ${motorbike.tank.fluidAmount} mB of ${motorbike.tank.fluid.displayName.string}"
        }

        checkThat(motorbike.direction == rotation.rotate(StagingBlock.LAYOUT_DIRECTION)) {
            "The motorbike looks ${motorbike.direction} in $rotation"
        }
    }

    private fun checkStaging(helper: GameTestHelper, rotation: Rotation) {
        helper.pave()

        helper.setBlock(
            STAGING_POSITION,
            Eln2Villages.VILLAGE_WORKSHOP_STAGING_BLOCK.get().defaultBlockState().rotate(rotation)
        )

        helper.startSequence()
            .thenIdle(5)
            .thenExecute {
                helper.checkLayout(STAGING_POSITION, rotation)
                helper.motorbikes().forEach { it.discard() }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun stagingBlockPlacesTheWorkshopToTheSouth(helper: GameTestHelper) = checkStaging(helper, Rotation.NONE)

    @GameTest(template = ARENA)
    @JvmStatic
    fun stagingBlockPlacesTheWorkshopToTheWest(helper: GameTestHelper) =
        checkStaging(helper, Rotation.CLOCKWISE_90)

    @GameTest(template = ARENA)
    @JvmStatic
    fun stagingBlockPlacesTheWorkshopToTheNorth(helper: GameTestHelper) =
        checkStaging(helper, Rotation.CLOCKWISE_180)

    @GameTest(template = ARENA)
    @JvmStatic
    fun stagingBlockPlacesTheWorkshopToTheEast(helper: GameTestHelper) =
        checkStaging(helper, Rotation.COUNTERCLOCKWISE_90)

    @GameTest(template = ARENA)
    @JvmStatic
    fun stagingBlockSkipsWhatHasNoSpace(helper: GameTestHelper) {
        helper.pave()
        helper.setBlock(STAGING_POSITION.offset(CRUSHER_OFFSET), Blocks.BEDROCK)
        helper.setBlock(STAGING_POSITION.offset(LIGHT_OFFSETS[0]).below(), Blocks.AIR)
        helper.setBlock(STAGING_POSITION, Eln2Villages.VILLAGE_WORKSHOP_STAGING_BLOCK.get())

        helper.startSequence()
            .thenIdle(5)
            .thenExecute {
                checkThat(helper.getBlockState(STAGING_POSITION.offset(CRUSHER_OFFSET)).`is`(Blocks.BEDROCK)) {
                    "The crusher replaced another block"
                }

                checkThat(helper.getBlockState(STAGING_POSITION.offset(LIGHT_OFFSETS[0])).isAir) {
                    "There is a light without a floor"
                }

                val crank = helper.getBlockEntity(STAGING_POSITION.offset(CRANK_OFFSET)) as? MultipartBlockEntity

                checkThat(crank?.getPart(Direction.UP) != null) {
                    "The crank is missing because of the crusher"
                }

                helper.checkMotorbike(Rotation.NONE)
                helper.motorbikes().forEach { it.discard() }
            }
            .thenSucceed()
    }

    private fun checkBuilding(helper: GameTestHelper, village: String, rotation: Rotation) {
        val level = helper.level
        val templates = level.server.structureManager
        val location = VillageWorkshops.templateOf(village)

        val template = templates.get(location).orElse(null)
            ?: gameTestFail("There is no building $location")

        val element = StructurePoolElement.single(location.toString()).apply(StructureTemplatePool.Projection.RIGID)
        val stagingBlock = Eln2Villages.VILLAGE_WORKSHOP_STAGING_BLOCK.get()

        val staging = template.filterBlocks(BlockPos.ZERO, StructurePlaceSettings(), stagingBlock).singleOrNull()
            ?: gameTestFail("The building in $village needs one staging block")

        val origin = helper.absolutePos(STAGING_POSITION).subtract(staging.pos.rotate(rotation))

        val isPlaced = element.place(
            templates, level, level.structureManager(), level.chunkSource.generator, origin, origin, rotation,
            BoundingBox.infinite(), RandomSource.create(1L), false
        )

        checkThat(isPlaced) {
            "The building in $village was not placed"
        }

        helper.startSequence()
            .thenIdle(5)
            .thenExecute {
                helper.checkLayout(STAGING_POSITION, rotation)

                val chest = helper.getBlockEntity(STAGING_POSITION.offset(CHEST_OFFSET.rotate(rotation)))
                    as? ChestBlockEntity ?: gameTestFail("There is no chest in $village")

                checkThat(chest.saveWithoutMetadata().getString("LootTable") == WORKSHOP_TABLE.toString()) {
                    "The chest in $village has no loot"
                }

                val box = template.getBoundingBox(origin, rotation, BlockPos.ZERO, Mirror.NONE)

                val leftovers = BlockPos.betweenClosedStream(box).filter {
                    level.getBlockState(it).`is`(Blocks.JIGSAW)
                }.count()

                checkThat(leftovers == 0L) {
                    "There are $leftovers jigsaw blocks in $village"
                }

                helper.motorbikes().forEach { it.discard() }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun workshopStandsInPlains(helper: GameTestHelper) = checkBuilding(helper, "plains", Rotation.NONE)

    @GameTest(template = ARENA)
    @JvmStatic
    fun workshopStandsInDesert(helper: GameTestHelper) = checkBuilding(helper, "desert", Rotation.CLOCKWISE_90)

    @GameTest(template = ARENA)
    @JvmStatic
    fun workshopStandsInSavanna(helper: GameTestHelper) = checkBuilding(helper, "savanna", Rotation.CLOCKWISE_180)

    @GameTest(template = ARENA)
    @JvmStatic
    fun workshopStandsInSnow(helper: GameTestHelper) = checkBuilding(helper, "snowy", Rotation.COUNTERCLOCKWISE_90)

    @GameTest(template = ARENA)
    @JvmStatic
    fun workshopStandsInTaiga(helper: GameTestHelper) = checkBuilding(helper, "taiga", Rotation.CLOCKWISE_90)

    private fun GameTestHelper.roll(table: ResourceLocation, seed: Long): List<ItemStack> {
        val parameters = LootParams.Builder(level)
            .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(absolutePos(STAGING_POSITION)))
            .create(LootContextParamSets.CHEST)

        return level.server.lootData.getLootTable(table).getRandomItems(parameters, seed)
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun workshopChestHoldsOneToolWithItsSupplies(helper: GameTestHelper) {
        val cellCapacity = !Eln2InventoryPower.LEAD_ACID_POWER_CELL_MODEL.energyCapacity

        val tools = listOf(
            Eln2Tools.METAL_DETECTOR, Eln2Tools.FLASHLIGHT, Eln2Tools.CHAINSAW, Eln2Tools.DRILL,
            Eln2Firearms.AUTOMATIC_RIFLE
        ).map { it.get() }

        val found = mutableMapOf<Item, Int>()

        repeat(1000) { index ->
            val loot = helper.roll(WORKSHOP_TABLE, index + 1L)
            val tool = loot.singleOrNull { it.item in tools }?.item
                ?: gameTestFail("The chest has ${loot.map { it.item }}")

            found.merge(tool, 1, Int::plus)

            checkThat(loot.size in 4..14) {
                "The chest has ${loot.size} stacks"
            }

            val cells = loot.filter { it.`is`(Eln2InventoryPower.LEAD_ACID_POWER_CELL.get()) }
            val needsCell = tool != Eln2Tools.METAL_DETECTOR.get() && tool != Eln2Firearms.AUTOMATIC_RIFLE.get()

            checkThat(cells.size == (if (needsCell) 1 else 0)) {
                "The chest with $tool has ${cells.size} power cells"
            }

            cells.forEach {
                val charge = !(it.item as PowerCellItem).getEnergy(it) / cellCapacity

                checkThat(charge in 0.149..0.351) {
                    "The power cell is charged to $charge"
                }
            }

            if (tool == Eln2Firearms.AUTOMATIC_RIFLE.get()) {
                val cartridges = loot.filter { it.`is`(Eln2Firearms.RIFLE_CARTRIDGE.get()) }.sumOf { it.count }

                checkThat(cartridges in 20..40) {
                    "The rifle has $cartridges cartridges"
                }
            }
        }

        tools.zip(listOf(0.35, 0.25, 0.2, 0.15, 0.05)).forEach { (tool, chance) ->
            checkClose(chance, (found[tool] ?: 0) / 1000.0, 0.05, "Chance of $tool")
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, batch = "villages", timeoutTicks = 200)
    @JvmStatic
    fun everyVillageHasOneWorkshop(helper: GameTestHelper) {
        val level = helper.level
        val registries = level.registryAccess()
        val structures = registries.registryOrThrow(Registries.STRUCTURE)

        val generator = registries.registryOrThrow(Registries.WORLD_PRESET)
            .getOrThrow(WorldPresets.NORMAL)
            .createWorldDimensions()
            .overworld() as NoiseBasedChunkGenerator

        val seed = 20261229L

        val randomState = RandomState.create(
            generator.generatorSettings().value(), registries.lookupOrThrow(Registries.NOISE), seed
        )

        val random = RandomSource.create(seed)

        registries.registryOrThrow(Registries.TEMPLATE_POOL).entrySet()
            .filter { (key, _) -> key.location().path.startsWith("village/") }
            .flatMap { (_, pool) -> pool.templates }
            .forEach {
                it.getShuffledJigsawBlocks(level.server.structureManager, BlockPos.ZERO, Rotation.NONE, random)
            }

        VillageWorkshops.VILLAGES.forEach { village ->
            val structure = structures.get(ResourceLocation("minecraft", "village_$village"))
                ?: gameTestFail("There is no village in $village")

            val chunks = (0 until ATTEMPTS_PER_ROW * ATTEMPTS_PER_ROW).asSequence()
                .map {
                    ChunkPos(
                        it % ATTEMPTS_PER_ROW * CHUNKS_BETWEEN_ATTEMPTS, it / ATTEMPTS_PER_ROW * CHUNKS_BETWEEN_ATTEMPTS
                    )
                }
                .filter {
                    structure.biomes().contains(
                        generator.biomeSource.getNoiseBiome(
                            QuartPos.fromBlock(it.middleBlockX), QuartPos.fromBlock(generator.seaLevel),
                            QuartPos.fromBlock(it.middleBlockZ), randomState.sampler()
                        )
                    )
                }
                .take(VILLAGES_PER_TYPE)
                .toList()

            val villages = chunks.parallelStream()
                .map {
                    structure.generate(
                        registries, generator, generator.biomeSource, randomState, level.server.structureManager, seed,
                        it, 0, level, structure.biomes()::contains
                    )
                }
                .filter { it.isValid }
                .map { start ->
                    start.pieces.count {
                        it is PoolElementStructurePiece && VillageWorkshops.isWorkshop(it.element)
                    }
                }
                .toList()

            val counts = villages.groupingBy { it }.eachCount()

            LOG.info("Workshops in {} villages in {}: {}", villages.size, village, counts)

            checkThat(villages.size >= VILLAGES_PER_TYPE / 2) {
                "There are only ${villages.size} villages in $village"
            }

            checkThat(villages.all { it <= 1 } && villages.count { it == 0 } <= 1) {
                "The numbers of workshops in the villages in $village are $counts"
            }
        }

        helper.succeed()
    }
}
