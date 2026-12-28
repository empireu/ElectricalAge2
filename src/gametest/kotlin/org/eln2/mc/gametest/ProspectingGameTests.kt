package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.registries.Registries
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.ChestBlockEntity
import net.minecraft.world.level.levelgen.structure.BuiltinStructures
import net.minecraft.world.level.levelgen.structure.StructureStart
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer
import net.minecraft.world.level.levelgen.structure.structures.BuriedTreasurePieces
import net.minecraft.world.level.storage.loot.BuiltInLootTables
import net.minecraft.world.level.storage.loot.LootParams
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets
import net.minecraft.world.level.storage.loot.parameters.LootContextParams
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.content.CompassNeedleState
import org.eln2.mc.common.content.MetalDetectorItem
import org.eln2.mc.common.content.MinersCompassItem
import org.eln2.mc.common.content.OreSearch
import org.eln2.mc.common.content.PlayerPowerManager
import org.eln2.mc.common.content.PowerCellChargerBlockEntity
import org.eln2.mc.common.content.SuppliedVillages
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2InventoryPower
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.modules.world.Eln2Ores
import org.eln2.mc.resource

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object ProspectingGameTests {
    private const val TOLERANCE = 1e-6
    private const val SEARCH_RANGE = 7.0
    private const val DETECTOR_TICKS = 60
    private const val CHESTS = 400
    private val POSITION = arenaPosition(8, 8)
    private val PILE get() = Eln2InventoryPower.VOLTAIC_PILE.get()

    private fun GameTestHelper.eyePosition(): Vec3 = absoluteVec(Vec3.atCenterOf(POSITION.above()))

    private fun GameTestHelper.checkNearestMagneticOre(expected: BlockPos?) {
        val found = OreSearch.findNearest(level, eyePosition(), SEARCH_RANGE, MinersCompassItem.MAGNETIC_ORES)

        checkThat(found == expected?.let { absolutePos(it) }) {
            "The compass finds ${found?.let { relativePos(it) }} instead of $expected"
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun compassFindsTheNearestIronOre(helper: GameTestHelper) {
        val far = POSITION.offset(5, 0, 0)
        val near = POSITION.offset(0, 0, -3)

        helper.setBlock(POSITION.offset(1, 0, 1), Blocks.COPPER_ORE)
        helper.checkNearestMagneticOre(null)

        helper.setBlock(far, Blocks.DEEPSLATE_IRON_ORE)
        helper.checkNearestMagneticOre(far)

        helper.setBlock(near, Eln2Ores.MAGNETITE_ORE.oreBlock.get())
        helper.checkNearestMagneticOre(near)

        helper.setBlock(near, Blocks.AIR)
        helper.checkNearestMagneticOre(far)
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun compassNeedleDipsAboveOre(helper: GameTestHelper) {
        val origin = Vec3(0.5, 64.5, 0.5)

        listOf(
            null to CompassNeedleState.North,
            BlockPos(5, 60, 0) to CompassNeedleState.Ore,
            BlockPos(3, 60, 0) to CompassNeedleState.OreBelow,
            BlockPos(0, 60, 0) to CompassNeedleState.OreBelow,
            BlockPos(0, 70, 0) to CompassNeedleState.Ore
        ).forEach { (ore, expected) ->
            val state = MinersCompassItem.getNeedleState(origin, ore)

            checkThat(state == expected) {
                "The needle shows $state instead of $expected for ore at $ore"
            }
        }

        helper.succeed()
    }

    private fun tickDetector(player: ServerPlayer) {
        PlayerPowerManager.tick(player)
        MetalDetectorItem.onPlayerTickEnd(player)
    }

    private fun GameTestHelper.placeProspector(hand: InteractionHand, ore: Block?, pile: ItemStack): ServerPlayer {
        val player = placeServerPlayer(POSITION)

        player.setItemInHand(hand, ItemStack(Eln2Tools.METAL_DETECTOR.get()))
        player.inventory.setItem(12, pile)

        if (ore != null) {
            setBlock(POSITION.offset(0, 0, 3), ore)
        }

        return player
    }

    private fun GameTestHelper.runDetector(
        hand: InteractionHand,
        ore: Block?,
        pile: ItemStack,
        check: (ServerPlayer) -> Unit
    ) {
        val player = placeProspector(hand, ore, pile)

        startSequence()
            .thenExecuteFor(DETECTOR_TICKS) { tickDetector(player) }
            .thenExecute {
                check(player)
                player.leave()
            }
            .thenSucceed()
    }

    private fun beepCount(player: ServerPlayer) = checkNotNull(MetalDetectorItem.getSession(player)).beepCount

    private fun checkDetectorFinds(helper: GameTestHelper, hand: InteractionHand, ore: Block) =
        helper.runDetector(hand, ore, ItemStack(PILE)) { player ->
            checkThat(beepCount(player) in 3..12) {
                "The detector beeped ${beepCount(player)} times"
            }

            val used = !PILE.powerCellModel.energyCapacity - !PILE.getEnergy(player.inventory.getItem(12))
            val expected = !Eln2Tools.METAL_DETECTOR_MODEL.powerDemand * DETECTOR_TICKS / 20.0

            checkClose(expected, used, 0.05 * expected, "Energy taken from the voltaic pile")
        }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun detectorFindsTinInTheMainHand(helper: GameTestHelper) =
        checkDetectorFinds(helper, InteractionHand.MAIN_HAND, Eln2Ores.TIN_ORE.oreBlock.get())

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun detectorFindsIronInTheOffHand(helper: GameTestHelper) =
        checkDetectorFinds(helper, InteractionHand.OFF_HAND, Blocks.IRON_ORE)

    private fun checkDetectorIsSilent(helper: GameTestHelper, ore: Block, pile: ItemStack, isPowered: Boolean) =
        helper.runDetector(InteractionHand.MAIN_HAND, ore, pile) { player ->
            val session = checkNotNull(MetalDetectorItem.getSession(player))

            checkThat(session.beepCount == 0) {
                "The detector beeped ${session.beepCount} times"
            }

            checkThat(session.isPowered == isPowered) {
                "The detector has power: ${session.isPowered}"
            }
        }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun detectorIgnoresMinerals(helper: GameTestHelper) =
        checkDetectorIsSilent(helper, Eln2Ores.SULFUR_ORE.oreBlock.get(), ItemStack(PILE), isPowered = true)

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun detectorIsSilentWithoutPower(helper: GameTestHelper) =
        checkDetectorIsSilent(helper, Blocks.IRON_ORE, ItemStack.EMPTY, isPowered = false)

    @GameTest(template = ARENA)
    @JvmStatic
    fun emptyVoltaicPileIsUsedUp(helper: GameTestHelper) {
        val pile = ItemStack(PILE)

        checkClose(
            !PILE.powerCellModel.energyCapacity, !PILE.getEnergy(pile), TOLERANCE, "Energy of a new voltaic pile"
        )

        pile.setHoverName(Component.literal("Pile"))

        checkClose(
            !PILE.powerCellModel.energyCapacity, !PILE.getEnergy(pile), TOLERANCE, "Energy of a renamed voltaic pile"
        )

        PILE.setEnergy(pile, Quantity(0.1, JOULE))

        checkClose(0.1, !PILE.drawEnergy(pile, Quantity(5.0, JOULE)), TOLERANCE, "Last energy of the voltaic pile")

        checkThat(pile.isEmpty) {
            "The empty voltaic pile is still there"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun voltaicPileCannotBeRecharged(helper: GameTestHelper) {
        val charger = helper.placeCellBlock(
            POSITION, Eln2InventoryPower.POWER_CELL_CHARGER_BLOCK.block.get()
        ) as PowerCellChargerBlockEntity

        val pile = ItemStack(PILE).also { PILE.setEnergy(it, Quantity(1.0, JOULE)) }
        val handler = charger.getCapability(ForgeCapabilities.ITEM_HANDLER, null).resolve().get()

        checkThat(!handler.insertItem(0, pile, true).isEmpty) {
            "The charger takes a voltaic pile"
        }

        checkClose(0.0, !PILE.chargeEnergy(pile, Quantity(5.0, JOULE)), TOLERANCE, "Energy that the pile takes")
        helper.succeed()
    }

    private fun GameTestHelper.rollChests(table: ResourceLocation): List<List<ItemStack>> {
        val parameters = LootParams.Builder(level)
            .withParameter(LootContextParams.ORIGIN, eyePosition())
            .create(LootContextParamSets.CHEST)

        val lootTable = level.server.lootData.getLootTable(table)

        return List(CHESTS) { lootTable.getRandomItems(parameters, it.toLong()) }
    }

    private fun List<List<ItemStack>>.shareWith(item: Item) =
        count { chest -> chest.any { it.`is`(item) } } / size.toDouble()

    @GameTest(template = ARENA)
    @JvmStatic
    fun prospectorSuppliesHaveAHelmetWithCarbide(helper: GameTestHelper) {
        val chests = helper.rollChests(resource("chests/prospector_supplies"))

        checkThat(chests.shareWith(Eln2Tools.MINERS_HELMET.get()) == 1.0) {
            "Some supplies have no helmet"
        }

        checkClose(0.5, chests.shareWith(Eln2Tools.MINERS_COMPASS.get()), 0.1, "Share of supplies with a compass")

        chests.forEach { chest ->
            val count = chest.filter { it.`is`(Eln2Ingredients.CALCIUM_CARBIDE.get()) }.sumOf { it.count }

            checkThat(count in 4..8) {
                "A helmet comes with $count carbide"
            }
        }

        helper.succeed()
    }

    private fun GameTestHelper.placeVillage(startChunk: ChunkPos, chests: List<BlockPos>) {
        val village = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
            .getOrThrow(BuiltinStructures.VILLAGE_PLAINS)

        val pieces = PiecesContainer(chests.map { BuriedTreasurePieces.BuriedTreasurePiece(absolutePos(it)) })

        level.getChunk(startChunk.x, startChunk.z)
            .setStartForStructure(village, StructureStart(village, startChunk, 0, pieces))

        chests.forEach {
            level.getChunkAt(absolutePos(it)).addReferenceForStructure(village, startChunk.toLong())
        }
    }

    private fun GameTestHelper.removeVillage(startChunk: ChunkPos) {
        val village = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
            .getOrThrow(BuiltinStructures.VILLAGE_PLAINS)

        level.getChunk(startChunk.x, startChunk.z).setStartForStructure(village, StructureStart.INVALID_START)
    }

    private fun GameTestHelper.openChest(position: BlockPos): List<ItemStack> {
        val chest = placeBlock(position, Blocks.CHEST) as ChestBlockEntity
        chest.setLootTable(BuiltInLootTables.VILLAGE_PLAINS_HOUSE, 1L)
        chest.unpackLootTable(null)

        return List(chest.containerSize) { chest.getItem(it) }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun firstChestOfEachVillageHasSupplies(helper: GameTestHelper) {
        val helmet = Eln2Tools.MINERS_HELMET.get()
        val first = POSITION
        val second = POSITION.offset(3, 0, 0)
        val outside = POSITION.offset(0, 0, 3)
        val neighbor = POSITION.offset(3, 0, 3)

        val villageChunk = ChunkPos(helper.absolutePos(POSITION))
        val neighborChunk = ChunkPos(villageChunk.x + 1, villageChunk.z)

        helper.level.dataStorage.set(SuppliedVillages.STORAGE_NAME, SuppliedVillages())
        helper.placeVillage(villageChunk, listOf(first, second))
        helper.placeVillage(neighborChunk, listOf(neighbor))

        try {
            listOf(outside to 0, first to 1, second to 0, neighbor to 1).forEach { (position, expected) ->
                val helmets = helper.openChest(position).count { it.`is`(helmet) }

                checkThat(helmets == expected) {
                    "The chest at $position has $helmets helmets instead of $expected"
                }
            }
        } finally {
            helper.removeVillage(villageChunk)
            helper.removeVillage(neighborChunk)
        }

        val saved = SuppliedVillages.load(SuppliedVillages.getFor(helper.level).save(CompoundTag()))

        checkThat(!saved.add(villageChunk) && !saved.add(neighborChunk)) {
            "The supplied villages are forgotten when the world is saved"
        }

        helper.succeed()
    }
}
