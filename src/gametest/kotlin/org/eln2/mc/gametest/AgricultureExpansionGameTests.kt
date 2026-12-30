package org.eln2.mc.gametest

import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.tags.BlockTags
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.EntityType
import net.minecraft.world.item.EnchantedBookItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.enchantment.EnchantmentInstance
import net.minecraft.world.item.enchantment.Enchantments
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.CropBlock
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.event.entity.player.PlayerInteractEvent
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.client.render.foundation.ConnectedPart
import org.eln2.mc.common.content.AgricultureEvents
import org.eln2.mc.common.content.CropHarvesting
import org.eln2.mc.common.content.DynamiteEntity
import org.eln2.mc.common.content.GroundPart
import org.eln2.mc.common.content.SprinklerBlockEntity
import org.eln2.mc.common.content.StimulantEvents
import org.eln2.mc.common.content.modules.Eln2Agriculture
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.OilPressBlockEntity
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object AgricultureExpansionGameTests {
    @GameTest(template = ARENA)
    @JvmStatic
    fun groundPinPacksVisualConnectionsInAllFourDirections(helper: GameTestHelper) {
        val ground = helper.placePart(8, 8, Eln2BasicComponents.GROUND_PART) as GroundPart
        helper.placePart(8, 7, ELECTRICAL_WIRE_ITEM)
        helper.placePart(8, 9, ELECTRICAL_WIRE_ITEM)
        helper.placePart(7, 8, ELECTRICAL_WIRE_ITEM)
        helper.placePart(9, 8, ELECTRICAL_WIRE_ITEM)

        val syncTag = ConnectedPart.pack(ground)
        val packed = syncTag.getIntArray("connections")

        checkThat(packed.size == 4) { "Expected 4 visual ground pin connections, got ${packed.size}" }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun allFiveCropsWorkWithHarvesterAndSprinkler(helper: GameTestHelper) {
        val crops = Eln2Agriculture.ALL_CROPS.map { it.get() }

        crops.forEachIndexed { index, crop ->
            val pos = arenaPosition(4 + index * 2, 6)
            helper.setBlock(pos.below(), Blocks.FARMLAND)
            val matureState = crop.getStateForAge(crop.maxAge)
            helper.setBlock(pos, matureState)

            checkThat(matureState.`is`(BlockTags.CROPS)) { "$crop is not in BlockTags.CROPS" }

            val harvest = CropHarvesting.evaluate(helper.level, helper.absolutePos(pos))
                ?: gameTestFail("Harvester did not harvest $crop")

            val remaining = harvest.remainingState
            checkThat(remaining != null && remaining.getValue(CropBlock.AGE) == 0) {
                "Harvester did not replant $crop"
            }

            checkThat(harvest.drops.isNotEmpty()) { "Harvesting $crop produced no drops" }
        }

        val sprinklerPos = arenaPosition(8, 10)
        helper.setBlock(sprinklerPos, Eln2Processing.SPRINKLER_BLOCK.block.get())
        val sprinkler = helper.getBlockEntity(sprinklerPos) as SprinklerBlockEntity
        val remainder = sprinkler.inventory.insertItem(0, ItemStack(Eln2Agriculture.PRESS_CAKE.get(), 4), false)

        checkThat(remainder.isEmpty) { "Sprinkler rejected press cake as organic fertilizer" }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun stimulantThermosPreventsOverdoseAndReturnsEmptyThermos(helper: GameTestHelper) {
        val player = helper.makeMockPlayer()
        val coffeeStack = ItemStack(Eln2Agriculture.COFFEE_THERMOS.get())
        val ephedraStack = ItemStack(Eln2Agriculture.EPHEDRA_THERMOS.get())
        val coffeeItem = Eln2Agriculture.COFFEE_THERMOS.get()
        val ephedraItem = Eln2Agriculture.EPHEDRA_THERMOS.get()

        player.setItemInHand(InteractionHand.MAIN_HAND, coffeeStack)
        val firstSip = coffeeItem.finishUsingItem(coffeeStack, helper.level, player)

        checkThat(StimulantEvents.hasActiveStimulant(player)) { "Coffee stimulant did not activate" }

        val activeEffect = player.getEffect(Eln2Agriculture.COFFEE_STIMULANT.get())
            ?: gameTestFail("Coffee effect missing")

        checkThat(activeEffect.duration == Eln2Agriculture.COFFEE_STIMULANT_PROFILE.durationTicks) {
            "Unexpected coffee duration ${activeEffect.duration}"
        }
        checkThat(!activeEffect.isVisible && activeEffect.showIcon()) {
            "Coffee effect must hide swirl particles and keep HUD icon"
        }

        player.setItemInHand(InteractionHand.MAIN_HAND, ephedraStack)
        val blockedResult = ephedraItem.use(helper.level, player, InteractionHand.MAIN_HAND)
        checkThat(!blockedResult.result.consumesAction()) { "Drinking ephedra was allowed while coffee was active" }

        var working = firstSip
        repeat(3) {
            player.removeAllEffects()
            working = coffeeItem.finishUsingItem(working, helper.level, player)
        }

        checkThat(working.`is`(Eln2Agriculture.THERMOS.get())) {
            "Finishing the 4th sip returned ${working.item} instead of empty thermos"
        }

        player.removeAllEffects()
        ephedraItem.finishUsingItem(ephedraStack, helper.level, player)
        val ephedraEffect = player.getEffect(Eln2Agriculture.EPHEDRA_STIMULANT.get())
            ?: gameTestFail("Ephedra effect missing")

        checkThat(ephedraEffect.duration == Eln2Agriculture.EPHEDRA_STIMULANT_PROFILE.durationTicks) {
            "Unexpected ephedra duration ${ephedraEffect.duration}"
        }
        checkThat(!ephedraEffect.isVisible && ephedraEffect.showIcon()) {
            "Ephedra effect must hide swirl particles and keep HUD icon"
        }
        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 240)
    @JvmStatic
    fun oilPressExtractsPlantOilAndPressCake(helper: GameTestHelper) {
        val pressPos = arenaPosition(8, 8)
        val press = helper.placeCellBlock(
            pressPos,
            Eln2Processing.OIL_PRESS_BRUSHED_DC_MOTOR.blockAndItem.block.get()
        ) as OilPressBlockEntity<*>

        val source = helper.placePart(6, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        helper.placePart(7, 8, ELECTRICAL_WIRE_ITEM)
        helper.placePart(9, 8, ELECTRICAL_WIRE_ITEM)
        helper.placePart(10, 8, GROUND_ITEM)
        source.setSourcePotential(48.0)

        press.inventory.insertItem(OilPressBlockEntity.INPUT_SLOT, ItemStack(Eln2Agriculture.RAPESEED.get(), 4), false)

        helper.startSequence()
            .thenExecuteAfter(160) {
                val oilAmount = press.tank.amount
                val pressCake = press.inventory.getStackInSlot(OilPressBlockEntity.OUTPUT_SLOT)

                checkThat(oilAmount >= 240.0 - 1e-3 && press.tank.fluid == Eln2ForgeFluids.PLANT_OIL.get()) {
                    "Expected at least 240 mB plant oil, got $oilAmount mB of ${press.tank.fluid}"
                }

                checkThat(pressCake.`is`(Eln2Agriculture.PRESS_CAKE.get()) && pressCake.count >= 1) {
                    "Expected press cake output, got $pressCake"
                }

                val drainHandler = press.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH)
                    .resolve()
                    .orElseThrow()

                checkThat(drainHandler.drain(100, net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE).amount == 100) {
                    "DrainOnlyFluidHandler did not allow draining plant oil"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun oilChemistryRecipesAndFuelsAreRegistered(helper: GameTestHelper) {
        val recipes = helper.level.recipeManager

        val calcining = recipes.getAllRecipesFor(Eln2Chemistry.CALCINING_RECIPE)
        checkThat(calcining.any { it.recipeId.path == "calcining/quicklime" }) { "Quicklime calcining recipe missing" }

        val reacting = recipes.getAllRecipesFor(Eln2Processing.REACTING_RECIPE)
        for (expected in listOf(
            "reacting/biodiesel",
            "reacting/fat_splitting",
            "reacting/nitrating_acid",
            "reacting/nitroglycerine",
            "reacting/smokeless_powder_from_flax"
        )) {
            checkThat(reacting.any { it.recipeId.path == expected }) { "Missing reacting recipe $expected" }
        }

        val pressing = recipes.getAllRecipesFor(Eln2Processing.OIL_PRESSING_RECIPE)
        checkThat(pressing.size >= 6) { "Expected at least 6 oil pressing recipes, found ${pressing.size}" }

        val biodieselFuel = FluidFuelManager.getFuel(Eln2ForgeFluids.BIODIESEL.get())
            ?: gameTestFail("Biodiesel fluid fuel missing")
        checkThat(biodieselFuel.isCompressionIgnited && biodieselFuel.isTurbineFuel) {
            "Biodiesel must support diesel engines and turbines"
        }

        val fattyAcidFuel = FluidFuelManager.getFuel(Eln2ForgeFluids.FATTY_ACIDS.get())
            ?: gameTestFail("Fatty acids fluid fuel missing")
        checkThat(!fattyAcidFuel.isCompressionIgnited) {
            "Fatty acids should be burner fuel only, not diesel engine fuel"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 80)
    @JvmStatic
    fun dynamiteDetonatesAndBreaksStone(helper: GameTestHelper) {
        val center = arenaPosition(8, 8)
        helper.setBlock(center, Blocks.STONE)
        helper.setBlock(center.north(), Blocks.STONE)
        helper.setBlock(center.east(), Blocks.STONE)

        val worldPos = helper.absolutePos(center.above())
        val dynamite = DynamiteEntity(helper.level, worldPos.x + 0.5, worldPos.y + 0.2, worldPos.z + 0.5)
        dynamite.fuseTicks = 10
        helper.level.addFreshEntity(dynamite)

        helper.startSequence()
            .thenExecuteAfter(20) {
                checkThat(helper.getBlockState(center).isAir) { "Dynamite did not break the stone block below it" }
                checkThat(dynamite.isRemoved) { "Dynamite entity was not removed after detonation" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 80)
    @JvmStatic
    fun dynamiteFallsAfterHittingAWall(helper: GameTestHelper) {
        val wall = arenaPosition(8, 8)
        helper.placeFloor()

        repeat(WALL_HEIGHT) {
            helper.setBlock(wall.above(it), Blocks.STONE)
        }

        val start = helper.absoluteVec(Vec3.atCenterOf(wall.west().above(WALL_HEIGHT - 1)))
        val dynamite = DynamiteEntity(helper.level, start.x, start.y, start.z)

        dynamite.setDeltaMovement(SLOW_THROW, 0.0, 0.0)
        helper.level.addFreshEntity(dynamite)

        helper.startSequence()
            .thenExecuteAfter(40) {
                val fallen = start.y - dynamite.y

                checkThat(!dynamite.isRemoved && fallen > WALL_HEIGHT - 2) {
                    "The dynamite fell only $fallen m"
                }

                dynamite.discard()
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun brewedThermosesCannotBeEnchanted(helper: GameTestHelper) {
        listOf(Eln2Agriculture.COFFEE_THERMOS.get(), Eln2Agriculture.EPHEDRA_THERMOS.get()).forEach { item ->
            val stack = ItemStack(item)
            val book = EnchantedBookItem.createForEnchantment(EnchantmentInstance(Enchantments.MENDING, 1))

            checkThat(!stack.isEnchantable && !stack.isBookEnchantable(book)) { "$item can be enchanted" }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun playersCannotPourFluidsIntoTheOilPress(helper: GameTestHelper) {
        val press = helper.placeCellBlock(
            arenaPosition(8, 8), Eln2Processing.OIL_PRESS_BRUSHED_DC_MOTOR.blockAndItem.block.get()
        ) as OilPressBlockEntity<*>
        val oil = FractionalFluidStack(Eln2ForgeFluids.PLANT_OIL.get(), 1500.0)

        val filled = press.playerFluidHandler.fill(
            FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE
        )

        checkThat(filled == 0 && press.tank.isEmpty) { "The press took $filled mB of water" }

        press.tank.fillFractional(oil, IFluidHandler.FluidAction.EXECUTE)

        val drained = press.playerFluidHandler.drain(1000, IFluidHandler.FluidAction.EXECUTE)

        checkThat(drained.amount == 1000 && drained.fluid == Eln2ForgeFluids.PLANT_OIL.get()) {
            "A bucket got ${drained.amount} mB of ${drained.fluid}"
        }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pressCakeFeedsAdultAndYoungAnimals(helper: GameTestHelper) {
        helper.placeFloor()

        val player = helper.makeMockPlayer()
        val adult = helper.spawn(EntityType.COW, arenaPosition(6, 6))
        val calf = helper.spawn(EntityType.COW, arenaPosition(9, 6))

        calf.age = CALF_AGE
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Agriculture.PRESS_CAKE.get(), 5))

        for (cow in listOf(adult, calf, adult)) {
            AgricultureEvents.onEntityInteract(
                PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, cow)
            )
        }

        checkThat(adult.isInLove) { "The adult cow is not in love" }
        checkThat(calf.age > CALF_AGE) { "The calf did not grow" }
        checkThat(player.mainHandItem.count == 3) { "${player.mainHandItem.count} of 5 press cakes are left" }
        helper.succeed()
    }

    private const val WALL_HEIGHT = 5
    private const val SLOW_THROW = 0.3
    private const val CALF_AGE = -24000
}
