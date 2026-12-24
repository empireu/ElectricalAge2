package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.CropBlock
import net.minecraft.world.level.block.FarmBlock
import net.minecraft.world.level.block.PipeBlock
import net.minecraft.world.level.block.entity.HopperBlockEntity
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.items.ItemHandlerHelper
import org.ageseries.libage.data.classify
import org.eln2.mc.MODID
import org.eln2.mc.common.content.SprinklerBlockEntity
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.FertilizerPlantBlockEntity
import org.eln2.mc.common.content.processing.FertilizerPlantStatus
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object AgricultureGameTests {
    private val PLANT_POSITION = arenaPosition(8, 9)
    private val SPRINKLER_POSITION = arenaPosition(8, 8)

    private val PLANT_OPTIONS get() = Eln2Processing.FERTILIZER_PLANT_OPTIONS
    private val SPRINKLER_OPTIONS get() = Eln2Processing.SPRINKLER_OPTIONS

    private fun GameTestHelper.placePlant(): FertilizerPlantBlockEntity {
        placeBigBlockFacingNorth(PLANT_POSITION, Eln2Processing.FERTILIZER_PLANT_BLOCK_ITEM.get())

        val plant = getBlockEntity(PLANT_POSITION) as? FertilizerPlantBlockEntity
            ?: gameTestFail("Could not place a fertilizer plant at $PLANT_POSITION")

        val source = placePart(6, 9, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)

        placePart(7, 9, ELECTRICAL_WIRE_ITEM)
        placePart(9, 9, ELECTRICAL_WIRE_ITEM)
        placePart(10, 9, GROUND_ITEM)
        source.setSourcePotential(240.0)

        return plant
    }

    private fun GameTestHelper.placeSprinkler(): SprinklerBlockEntity {
        setBlock(SPRINKLER_POSITION, Eln2Processing.SPRINKLER_BLOCK.block.get())

        return getBlockEntity(SPRINKLER_POSITION) as? SprinklerBlockEntity
            ?: gameTestFail("There is no sprinkler at $SPRINKLER_POSITION")
    }

    private fun SprinklerBlockEntity.addWater(amount: Int = SPRINKLER_OPTIONS.tankCapacity) =
        tank.fill(FluidStack(Fluids.WATER, amount), IFluidHandler.FluidAction.EXECUTE)

    private fun GameTestHelper.placeField(center: BlockPos, radius: Int) =
        BlockPos.betweenClosed(center.offset(-radius, 0, -radius), center.offset(radius, 0, radius))
            .map { it.immutable() }
            .filter { it != SPRINKLER_POSITION }
            .onEach {
                setBlock(it.below(), Blocks.FARMLAND)
                setBlock(it, Blocks.WHEAT)
            }

    private fun GameTestHelper.totalAge(plants: List<BlockPos>) = plants.sumOf {
        val state = getBlockState(it)

        if (state.`is`(Blocks.WHEAT)) {
            state.getValue(CropBlock.AGE)
        }
        else {
            0
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun plantMakesFertilizerFromHydrogenAndAcid(helper: GameTestHelper) {
        val plant = helper.placePlant()
        val reactor = helper.getBlockEntity(PLANT_POSITION.north().above())!!
        val inlet = reactor.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.WEST).resolve().get()

        fun fill(stack: FluidStack) = inlet.fill(stack, IFluidHandler.FluidAction.EXECUTE)

        checkThat(fill(FluidStack(Fluids.WATER, 100)) == 0) {
            "The plant took water"
        }

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkThat(plant.status == FertilizerPlantStatus.NoHydrogen) {
                    "The status without fluids is ${plant.status}"
                }

                checkThat(fill(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 600)) == 600) {
                    "The plant did not take hydrogen"
                }
            }
            .thenExecuteAfter(5) {
                checkThat(plant.status == FertilizerPlantStatus.NoAcid) {
                    "The status without acid is ${plant.status}"
                }

                checkThat(fill(FluidStack(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get(), 100)) == 100) {
                    "The plant did not take acid"
                }
            }
            .thenExecuteAfter(100) {
                checkThat(plant.status == FertilizerPlantStatus.Working) {
                    "The status is ${plant.status}"
                }

                checkClose(!PLANT_OPTIONS.load.ratedPower, !plant.cell.inputPower, 100.0, "Power of the plant")
            }
            .thenExecuteAfter(330) {
                val product = plant.inventory.getStackInSlot(0)

                checkThat(product.`is`(Eln2Processing.FERTILIZER.get()) && product.count == 8) {
                    "The plant made $product, power ${plant.cell.inputPower.classify()}, progress ${plant.cell.progress}"
                }

                checkThat(plant.hydrogenTank.fluidAmount == 100 && plant.acidTank.fluidAmount == 80) {
                    "${plant.hydrogenTank.fluidAmount} mB of hydrogen and ${plant.acidTank.fluidAmount} mB of acid are left"
                }

                checkThat(plant.status == FertilizerPlantStatus.NoHydrogen) {
                    "The status after the last batch is ${plant.status}"
                }

                val player = helper.makeMockPlayer()

                plant.takeFertilizer(player, InteractionHand.MAIN_HAND)

                checkThat(player.inventory.countItem(Eln2Processing.FERTILIZER.get()) == 8) {
                    "The player did not get the fertilizer"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun plantStopsWhenItIsFullAndRestoresItsContents(helper: GameTestHelper) {
        val plant = helper.placePlant()

        plant.hydrogenTank.fill(
            FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 1000),
            IFluidHandler.FluidAction.EXECUTE
        )

        plant.acidTank.fill(
            FluidStack(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get(), 100),
            IFluidHandler.FluidAction.EXECUTE
        )

        plant.inventory.setStackInSlot(0, ItemStack(Eln2Processing.FERTILIZER.get(), 62))

        helper.startSequence()
            .thenExecuteAfter(10) {
                checkThat(plant.status == FertilizerPlantStatus.OutputFull) {
                    "The status is ${plant.status}"
                }

                val restored = FertilizerPlantBlockEntity(plant.blockPos, plant.blockState)

                restored.load(plant.saveWithFullMetadata())

                checkThat(restored.hydrogenTank.fluidAmount == 1000 && restored.acidTank.fluidAmount == 100) {
                    "The fluids were lost"
                }

                checkThat(restored.inventory.getStackInSlot(0).count == 62) {
                    "The fertilizer was lost"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun sprinklerWatersFarmlandAndPutsOutFires(helper: GameTestHelper) {
        val sprinkler = helper.placeSprinkler()
        val field = helper.placeField(SPRINKLER_POSITION, SPRINKLER_OPTIONS.radius)
        val outside = SPRINKLER_POSITION.offset(SPRINKLER_OPTIONS.radius + 1, -1, 0)
        val firePosition = SPRINKLER_POSITION.offset(3, 0, 3)

        helper.setBlock(outside, Blocks.FARMLAND)
        helper.setBlock(firePosition.below(), Blocks.NETHERRACK)
        helper.setBlock(firePosition, Blocks.FIRE)

        fun moisture(position: BlockPos) = helper.getBlockState(position).getValue(FarmBlock.MOISTURE)

        helper.startSequence()
            .thenExecuteAfter(30) {
                checkThat(!sprinkler.blockState.getValue(BlockStateProperties.ENABLED)) {
                    "The sprinkler works without water"
                }

                sprinkler.addWater(20)
            }
            .thenExecuteAfter(45) {
                val wet = field.filter { it != firePosition }.map { it.below() }.all { moisture(it) == 7 }

                checkThat(wet) {
                    "Some of the farmland is dry"
                }

                checkThat(moisture(outside) == 0) {
                    "The sprinkler reaches too far"
                }

                checkThat(!helper.getBlockState(firePosition).`is`(Blocks.FIRE)) {
                    "The fire still burns"
                }

                checkThat(sprinkler.tank.fluidAmount in 14..18) {
                    "The sprinkler has ${sprinkler.tank.fluidAmount} mB left"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    @JvmStatic
    fun fertilizerInTheSprinklerMakesPlantsGrow(helper: GameTestHelper) {
        val sprinkler = helper.placeSprinkler()
        val field = helper.placeField(SPRINKLER_POSITION, SPRINKLER_OPTIONS.radius)

        repeat(200) { sprinkler.sprinkle(helper.level) }

        val ageWithWater = helper.totalAge(field)

        sprinkler.inventory.setStackInSlot(0, ItemStack(Eln2Processing.FERTILIZER.get(), 4))
        repeat(200) { sprinkler.sprinkle(helper.level) }

        val ageWithFertilizer = helper.totalAge(field)

        checkThat(ageWithWater == 0) {
            "The plants grew $ageWithWater steps from water alone"
        }

        // Every plant gets a random tick with this probability per second, and one in six of them makes wheat grow:
        val tickProbability = SPRINKLER_OPTIONS.growthRate * 20.0 * 3.0 / 4096.0
        val expectedAge = 200.0 * field.size * tickProbability / 6.0

        checkClose(expectedAge, ageWithFertilizer.toDouble(), 0.5 * expectedAge, "Growth steps with fertilizer")

        checkThat(sprinkler.inventory.getStackInSlot(0).isEmpty) {
            "${sprinkler.inventory.getStackInSlot(0).count} fertilizer is left after 200 seconds"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun pipesAndHoppersSupplyTheSprinkler(helper: GameTestHelper) {
        val sprinkler = helper.placeSprinkler()
        val tankPosition = SPRINKLER_POSITION.offset(-2, 0, 0)
        val pipe = Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get()

        helper.setBlock(SPRINKLER_POSITION.west(), pipe)

        checkThat(sprinkler.blockState.getValue(PipeBlock.WEST) && !sprinkler.blockState.getValue(PipeBlock.EAST)) {
            "The sprinkler shows the wrong connections, ${sprinkler.blockState}"
        }

        checkThat(helper.getBlockState(tankPosition).isAir) {
            "The arena is not empty"
        }

        helper.setBlock(SPRINKLER_POSITION.above(), Blocks.HOPPER)

        val hopper = helper.getBlockEntity(SPRINKLER_POSITION.above()) as HopperBlockEntity

        hopper.setItem(0, ItemStack(Items.WHEAT_SEEDS, 3))
        hopper.setItem(1, ItemStack(Eln2Processing.FERTILIZER.get(), 3))

        helper.startSequence()
            .thenExecuteAfter(40) {
                checkThat(sprinkler.inventory.getStackInSlot(0).count == 3 && hopper.getItem(0).count == 3) {
                    "The sprinkler holds ${sprinkler.inventory.getStackInSlot(0)}, the hopper ${hopper.getItem(0)}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun fertilizerWorksOnAnArea(helper: GameTestHelper) {
        val field = helper.placeField(SPRINKLER_POSITION, 2)
        val player = helper.makeMockPlayer()
        val clicked = helper.absolutePos(SPRINKLER_POSITION.offset(1, -1, 1))

        helper.setBlock(SPRINKLER_POSITION.below(), Blocks.FARMLAND)

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Processing.FERTILIZER.get(), 5))

        val hit = BlockHitResult(Vec3.atCenterOf(clicked), Direction.UP, clicked, false)
        val result = Eln2Processing.FERTILIZER.get().useOn(UseOnContext(player, InteractionHand.MAIN_HAND, hit))

        checkThat(result.consumesAction() && player.mainHandItem.count == 4) {
            "Using the fertilizer returned $result and left ${player.mainHandItem}"
        }

        val grown = field.filter { helper.totalAge(listOf(it)) > 0 }.toSet()

        val expected = field.filter {
            it.x in SPRINKLER_POSITION.x..SPRINKLER_POSITION.x + 2 &&
                it.z in SPRINKLER_POSITION.z..SPRINKLER_POSITION.z + 2
        }.toSet()

        checkThat(grown == expected && expected.size == 8) {
            "Grown are $grown instead of $expected"
        }

        val remainder = ItemHandlerHelper.insertItemStacked(
            helper.placeSprinkler().inventory, ItemStack(Items.BONE_MEAL), false
        )

        checkThat(!remainder.isEmpty) {
            "The sprinkler takes bone meal"
        }

        helper.succeed()
    }
}
