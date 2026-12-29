package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.common.util.FakePlayerFactory
import net.minecraftforge.event.entity.player.PlayerInteractEvent
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction
import net.minecraftforge.fluids.capability.templates.FluidTank
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.OptionalDouble
import org.ageseries.libage.data.Quantity
import org.eln2.mc.MODID
import org.eln2.mc.common.content.BasicFuelBurnerBlockEntity
import org.eln2.mc.common.content.fluid.ChemicalBottleItem
import org.eln2.mc.common.content.fluid.DrainBlockEntity
import org.eln2.mc.common.content.fluid.FluidPipeBlock
import org.eln2.mc.common.content.fluid.FluidPipeBlockEntity
import org.eln2.mc.common.content.fluid.FluidPipeBlockEntity.ModuleType
import org.eln2.mc.common.content.fluid.FluidPipeNetwork
import org.eln2.mc.common.content.fluid.GasReleaseBlock
import org.eln2.mc.common.content.fluid.PressureTankBlockEntity
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.processing.ReactionTanks
import org.eln2.mc.common.fluids.foundation.FluidFuelManager
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IFractionalFluidHandler
import org.eln2.mc.common.fluids.foundation.MultipleFluidTank
import org.eln2.mc.common.fluids.foundation.MultipleFractionalFluidTank
import org.eln2.mc.common.fluids.foundation.fractional
import org.eln2.mc.extensions.putBase6Direction3dMask
import org.eln2.mc.mathematics.Base6Direction3dMask

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object FluidPipeGameTests {
    private const val SETTLE_TICKS = 5
    private const val FLOW_TICKS = 40
    private const val AMOUNT_TOLERANCE = 1e-6

    private val WATER: Fluid get() = Fluids.WATER
    private val DIESEL: Fluid get() = Eln2ForgeFluids.DIESEL.source.get()

    private fun fractionalTank(capacity: Double, amount: Double = 0.0, fluid: Fluid = WATER) =
        MultipleFractionalFluidTank(capacity, false).also { tank ->
            if (amount > 0.0) {
                tank.fillFractional(FractionalFluidStack(fluid, amount), FluidAction.EXECUTE)
            }
        }

    private fun discreteTank(capacity: Int, amount: Int = 0) = MultipleFluidTank(capacity, false).also { tank ->
        if (amount > 0) {
            tank.fill(FluidStack(WATER, amount), FluidAction.EXECUTE)
        }
    }

    private fun GameTestHelper.pipeAt(x: Int, z: Int = 6) = getBlockEntity(arenaPosition(x, z)) as? FluidPipeBlockEntity
        ?: gameTestFail("No pipe at $x, $z")

    private fun GameTestHelper.placePipes(startX: Int, endX: Int, z: Int = 6) {
        for (x in startX..endX) {
            setBlock(arenaPosition(x, z), Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get())
        }
    }

    private fun FluidPipeBlockEntity.attach(
        handler: IFluidHandler,
        side: Direction,
        module: ModuleType = ModuleType.None
    ) {
        val endpoint = FluidPipeNetwork.Endpoint(handler, this, side)

        if (module.networkImportsFromEndpoint) {
            network.importEndpointsByPipe.getOrPut(this) { ArrayList() }.add(endpoint)
        }

        if (module.networkExportsToEndpoint) {
            network.exportEndpointsByPipe.getOrPut(this) { ArrayList() }.add(endpoint)
        }

        network.endpointsCache.clear()
        modules[side.get3DDataValue()] = module
    }

    private fun checkRate(moved: Double, label: String) {
        checkThat(moved in (FLOW_TICKS - 3.0)..(FLOW_TICKS + 3.0)) {
            "$label: expected about $FLOW_TICKS mB at 1 mB per tick, moved $moved"
        }
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pipesOnlyHandleFluids(helper: GameTestHelper) {
        helper.placePipes(3, 3)

        Direction.entries.forEach { side ->
            checkThat(helper.pipeAt(3).getCapability(ForgeCapabilities.FLUID_HANDLER, side).isPresent) {
                "The pipe does not handle fluids on $side"
            }

            checkThat(!helper.pipeAt(3).getCapability(ForgeCapabilities.ITEM_HANDLER, side).isPresent) {
                "The pipe pretends to handle items on $side"
            }
        }

        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun adjacentPipesShareANetworkAndSplitWhenTheMiddleBreaks(helper: GameTestHelper) {
        helper.placePipes(3, 5)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                checkThat(helper.pipeAt(3).network === helper.pipeAt(5).network) {
                    "The ends of a line of pipes should share a network"
                }

                checkThat(helper.pipeAt(3).network.pipes.size == 3) {
                    "Expected 3 pipes in the network, got ${helper.pipeAt(3).network.pipes.size}"
                }

                helper.setBlock(arenaPosition(4, 6), Blocks.AIR)

                checkThat(helper.pipeAt(3).network !== helper.pipeAt(5).network) {
                    "Removing the middle pipe should split the network"
                }

                checkThat(helper.pipeAt(3).network.pipes.size == 1 && helper.pipeAt(5).network.pipes.size == 1) {
                    "Each side should keep only its own pipe"
                }
            }
            .thenExecuteAfter(1) {
                helper.setBlock(arenaPosition(4, 6), Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get())
            }
            .thenExecuteAfter(SETTLE_TICKS) {
                checkThat(helper.pipeAt(3).network === helper.pipeAt(5).network) {
                    "Placing the pipe back should merge the networks"
                }

                checkThat(helper.pipeAt(3).network.pipes.size == 3) {
                    "Expected 3 pipes in the merged network, got ${helper.pipeAt(3).network.pipes.size}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun placedPipesOnlyConnectToTheClickedBlock(helper: GameTestHelper) {
        val player = helper.placeServerPlayer(arenaPosition(9, 9))

        fun placeAgainst(position: BlockPos, face: Direction) {
            val target = helper.absolutePos(position)
            val hit = BlockHitResult(Vec3.atCenterOf(target).relative(face, 0.2), face, target, false)

            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2ForgeFluids.FLUID_PIPE_BLOCK.item.get()))
            player.gameMode.useItemOn(player, helper.level, player.mainHandItem, InteractionHand.MAIN_HAND, hit)
        }

        fun wrench(x: Int, z: Int, face: Direction, distance: Double): InteractionResult {
            val target = helper.absolutePos(arenaPosition(x, z))
            val clicked = Vec3.atCenterOf(target).relative(face, distance)
            val hit = BlockHitResult(clicked, Direction.UP, target, false)

            player.moveTo(clicked.x, clicked.y + 1.5 - player.eyeHeight, clicked.z, 0.0f, 90.0f)

            return helper.pipeAt(x, z).applyWrench(
                Eln2Tools.WRENCH.get(), UseOnContext(player, InteractionHand.MAIN_HAND, hit)
            )
        }

        helper.placePipes(3, 3)
        helper.setBlock(arenaPosition(4, 7), Blocks.STONE)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                placeAgainst(arenaPosition(3, 6), Direction.EAST)
                placeAgainst(arenaPosition(4, 6), Direction.EAST)
                placeAgainst(arenaPosition(4, 7), Direction.EAST)
            }
            .thenExecuteAfter(SETTLE_TICKS) {
                val network = helper.pipeAt(3).network

                checkThat(helper.pipeAt(4).network === network && helper.pipeAt(5).network === network) {
                    "Pipes that are placed against each other should connect"
                }

                checkThat(helper.pipeAt(5, 7).network !== network) {
                    "The pipe connects to a pipe that was not clicked"
                }

                val masks = listOf(3, 4, 5).map { FluidPipeBlock.getMask(helper.pipeAt(it).blockState).value }
                val expected = listOf(
                    listOf(Direction.EAST), listOf(Direction.WEST, Direction.EAST), listOf(Direction.WEST)
                ).map { sides -> Base6Direction3dMask.of(*sides.toTypedArray()).value }

                checkThat(masks == expected) {
                    "The pipes show the arms $masks instead of $expected"
                }

                val result = wrench(4, 6, Direction.WEST, 0.3)

                checkThat(result.consumesAction()) {
                    "The wrench does not close the connection"
                }

                checkThat(helper.pipeAt(3).network !== helper.pipeAt(4).network) {
                    "The pipes are still connected after using the wrench"
                }

                checkThat(!helper.pipeAt(3).whitelist.has(Direction.EAST)) {
                    "The wrench only closed one of the two pipes"
                }
            }
            .thenExecuteAfter(SETTLE_TICKS) {
                val pipe = helper.pipeAt(5, 7)
                val target = pipe.blockPos
                val clicked = Vec3.atCenterOf(target)
                val hit = BlockHitResult(clicked, Direction.NORTH, target, false)

                player.moveTo(clicked.x, clicked.y + 1.5 - player.eyeHeight, clicked.z, 0.0f, 90.0f)
                pipe.applyWrench(Eln2Tools.WRENCH.get(), UseOnContext(player, InteractionHand.MAIN_HAND, hit))
                player.leave()

                checkThat(pipe.network === helper.pipeAt(5).network) {
                    "One use of the wrench should connect both pipes"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun fluidMovesThroughValvesAtThePumpRateAndIsConserved(helper: GameTestHelper) {
        helper.placePipes(3, 6)

        val source = fractionalTank(1000.0, 500.0)
        val destination = fractionalTank(1000.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                helper.pipeAt(3).attach(source, Direction.UP, ModuleType.ExtractionValve)
                helper.pipeAt(6).attach(destination, Direction.UP, ModuleType.InsertionValve)
            }
            .thenExecuteAfter(FLOW_TICKS) {
                checkRate(destination.amount, "Destination")
                checkClose(500.0, source.amount + destination.amount, AMOUNT_TOLERANCE, "Total fluid")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun twoPlainEndpointsTradeFluidWithoutLosingAny(helper: GameTestHelper) {
        helper.placePipes(3, 4)

        val first = fractionalTank(1000.0, 500.0)
        val second = fractionalTank(1000.0, 100.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                helper.pipeAt(3).attach(first, Direction.UP)
                helper.pipeAt(4).attach(second, Direction.UP)
            }
            .thenExecuteAfter(FLOW_TICKS) {
                checkClose(600.0, first.amount + second.amount, AMOUNT_TOLERANCE, "Total fluid")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun fluidSplitsEvenlyBetweenTwoDestinations(helper: GameTestHelper) {
        helper.placePipes(3, 7)

        val source = fractionalTank(1000.0, 500.0)
        val first = fractionalTank(1000.0)
        val second = fractionalTank(1000.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                helper.pipeAt(5).attach(source, Direction.UP, ModuleType.ExtractionValve)
                helper.pipeAt(3).attach(first, Direction.UP, ModuleType.InsertionValve)
                helper.pipeAt(7).attach(second, Direction.UP, ModuleType.InsertionValve)
            }
            .thenExecuteAfter(FLOW_TICKS) {
                checkClose(first.amount, second.amount, AMOUNT_TOLERANCE, "Split between the destinations")
                checkRate(first.amount + second.amount, "Destinations together")
                checkClose(500.0, source.amount + first.amount + second.amount, AMOUNT_TOLERANCE, "Total fluid")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun fullDestinationStopsTheFlowWithoutLoss(helper: GameTestHelper) {
        helper.placePipes(3, 4)

        val source = fractionalTank(1000.0, 500.0)
        val destination = fractionalTank(10.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                helper.pipeAt(3).attach(source, Direction.UP, ModuleType.ExtractionValve)
                helper.pipeAt(4).attach(destination, Direction.UP, ModuleType.InsertionValve)
            }
            .thenExecuteAfter(FLOW_TICKS) {
                checkClose(10.0, destination.amount, AMOUNT_TOLERANCE, "Destination amount")
                checkClose(490.0, source.amount, AMOUNT_TOLERANCE, "Source amount")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun aSmallTankFillsAndTheRestGoesToTheLargeTank(helper: GameTestHelper) {
        helper.placePipes(3, 7)

        val source = fractionalTank(1000.0, 500.0)
        val small = fractionalTank(3.0)
        val large = fractionalTank(1000.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                helper.pipeAt(5).attach(source, Direction.UP, ModuleType.ExtractionValve)
                helper.pipeAt(3).attach(small, Direction.UP, ModuleType.InsertionValve)
                helper.pipeAt(7).attach(large, Direction.UP, ModuleType.InsertionValve)
            }
            .thenExecuteAfter(FLOW_TICKS) {
                checkClose(3.0, small.amount, AMOUNT_TOLERANCE, "Small tank")
                checkRate(small.amount + large.amount, "Destinations together")
                checkClose(500.0, source.amount + small.amount + large.amount, AMOUNT_TOLERANCE, "Total fluid")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun drainOnlyTakesWhatTheTankRejects(helper: GameTestHelper) {
        helper.placePipes(3, 5)

        val drainPosition = arenaPosition(6, 6)
        helper.setBlock(drainPosition, Eln2ForgeFluids.DRAIN_BLOCK.block.get())

        val drain = helper.getBlockEntity(drainPosition) as DrainBlockEntity
        val drainHandler = drain.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.WEST).resolve().get()
        val source = fractionalTank(1000.0, 1000.0)
        val tank = fractionalTank(30.0)

        helper.startSequence()
            .thenExecuteAfter(2) {
                helper.pipeAt(3)!!.attach(source, Direction.WEST, ModuleType.ExtractionValve)
                helper.pipeAt(4)!!.attach(tank, Direction.NORTH, ModuleType.InsertionValve)
                helper.pipeAt(5)!!.attach(drainHandler, Direction.EAST, ModuleType.InsertionValve)
            }
            .thenExecuteAfter(20) {
                checkClose(1000.0, source.storedAmount + tank.storedAmount, 1e-6, "Water while the tank has room")
                checkThat(tank.storedAmount > 5.0) { "The tank only got ${tank.storedAmount} mB" }
            }
            .thenExecuteAfter(100) {
                checkClose(30.0, tank.storedAmount, 1e-6, "Water in the full tank")
                checkThat(source.storedAmount < 940.0) { "The drain left ${source.storedAmount} mB in the source" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun drainRefusesGasAndLimitsTheFlow(helper: GameTestHelper) {
        val position = arenaPosition(6, 6)
        helper.setBlock(position, Eln2ForgeFluids.DRAIN_BLOCK.block.get())

        val drain = helper.getBlockEntity(position) as DrainBlockEntity
        val handler = drain.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.WEST)
            .resolve().get() as IFractionalFluidHandler
        val methane = FractionalFluidStack(Eln2ForgeFluids.METHANE.source.get(), 50.0)
        val water = FractionalFluidStack(WATER, 1000.0)

        checkClose(0.0, handler.fillFractional(methane, FluidAction.EXECUTE), 1e-9, "Drained gas")
        checkClose(100.0, handler.fillFractional(water, FluidAction.EXECUTE), 1e-9, "Drained water")
        checkClose(0.0, handler.fillFractional(water, FluidAction.EXECUTE), 1e-9, "Water in the same tick")
        checkThat(!drain.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.UP).isPresent) {
            "The grate of the drain takes pipes"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    @JvmStatic
    fun ventEmptiesAPressureTankSlowly(helper: GameTestHelper) {
        val position = arenaPosition(6, 7)
        helper.placeBigBlockFacingNorth(position, Eln2ForgeFluids.STEEL_PRESSURE_TANK_BLOCK_ITEM.get())

        val tank = helper.getBlockEntity(position) as PressureTankBlockEntity
        tank.compress(Eln2ForgeFluids.METHANE.source.get(), 100_000.0, Quantity(20.0, CELSIUS))

        helper.setBlock(
            position.west(),
            Eln2ForgeFluids.GAS_RELEASE_BLOCK.block.get().defaultBlockState()
                .setValue(GasReleaseBlock.FACING, Direction.EAST)
        )

        helper.startSequence()
            .thenExecuteAfter(40) {
                val remaining = tank.content.parent.amount

                checkThat(remaining > 95_000.0 && remaining < 97_500.0) { "The tank still holds $remaining mB" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun aSingleEndpointDoesNotPumpIntoItself(helper: GameTestHelper) {
        helper.placePipes(3, 4)

        val tank = fractionalTank(1000.0, 500.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                helper.pipeAt(3).attach(tank, Direction.UP)
            }
            .thenExecuteAfter(10) {
                checkClose(500.0, tank.amount, AMOUNT_TOLERANCE, "Tank amount")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun discreteTanksExchangeWholeMillibuckets(helper: GameTestHelper) {
        helper.placePipes(3, 4)

        val source = discreteTank(1000, 500)
        val destination = discreteTank(1000)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                helper.pipeAt(3).attach(source, Direction.UP, ModuleType.ExtractionValve)
                helper.pipeAt(4).attach(destination, Direction.UP, ModuleType.InsertionValve)
            }
            .thenExecuteAfter(FLOW_TICKS) {
                checkRate(destination.amount.toDouble(), "Destination")

                checkThat(source.amount + destination.amount == 500) {
                    "Total fluid changed to ${source.amount + destination.amount}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun aDiscreteSourceFillsAFractionalDestination(helper: GameTestHelper) {
        helper.placePipes(3, 4)

        val source = discreteTank(1000, 500)
        val destination = fractionalTank(1000.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                helper.pipeAt(3).attach(source, Direction.UP, ModuleType.ExtractionValve)
                helper.pipeAt(4).attach(destination, Direction.UP, ModuleType.InsertionValve)
            }
            .thenExecuteAfter(FLOW_TICKS) {
                checkRate(destination.amount, "Destination")
                checkClose(500.0, source.amount + destination.amount, AMOUNT_TOLERANCE, "Total fluid")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun aMachineTouchingTwoPipesLosesNoFluidAndKeepsTheFullRate(helper: GameTestHelper) {
        helper.placePipes(3, 7)

        val source = fractionalTank(1000.0, 500.0)
        val twice = fractionalTank(1000.0)
        val once = fractionalTank(1000.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                helper.pipeAt(5).attach(source, Direction.UP, ModuleType.ExtractionValve)
                helper.pipeAt(3).attach(twice, Direction.UP, ModuleType.InsertionValve)
                helper.pipeAt(4).attach(twice, Direction.UP, ModuleType.InsertionValve)
                helper.pipeAt(7).attach(once, Direction.UP, ModuleType.InsertionValve)
            }
            .thenExecuteAfter(FLOW_TICKS) {
                checkClose(500.0, source.amount + twice.amount + once.amount, AMOUNT_TOLERANCE, "Total fluid")
                checkRate(twice.amount + once.amount, "Destinations together")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun insertionValveBlocksTheMachineFromPushingIntoTheNetwork(helper: GameTestHelper) {
        helper.placePipes(3, 4)

        val destination = fractionalTank(1000.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                val pipe = helper.pipeAt(3)

                pipe.attach(fractionalTank(1000.0), Direction.UP, ModuleType.InsertionValve)
                helper.pipeAt(4).attach(destination, Direction.UP, ModuleType.InsertionValve)

                val handler = pipe.handlers[Direction.UP.get3DDataValue()]
                val stack = FluidStack(WATER, 10)

                checkThat(handler.fill(stack, FluidAction.EXECUTE) == 0) {
                    "A machine behind an insertion valve should not be able to push"
                }

                checkThat(!handler.isFluidValid(0, stack)) {
                    "A machine behind an insertion valve should see the fluid as invalid"
                }

                checkClose(0.0, destination.amount, AMOUNT_TOLERANCE, "Destination amount")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun aMachinePushesIntoTheNetworkAndNothingFlowsBackIntoIt(helper: GameTestHelper) {
        helper.placePipes(3, 4)

        val pusher = fractionalTank(1000.0)
        val destination = fractionalTank(1000.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                val pipe = helper.pipeAt(3)

                pipe.attach(pusher, Direction.UP, ModuleType.ExtractionValve)
                helper.pipeAt(4).attach(destination, Direction.UP, ModuleType.InsertionValve)

                val handler = pipe.handlers[Direction.UP.get3DDataValue()]

                checkThat(handler.fill(FluidStack(WATER, 25), FluidAction.EXECUTE) == 25) {
                    "The network should accept what the machine pushes"
                }

                checkClose(25.0, destination.amount, AMOUNT_TOLERANCE, "Destination amount")
                checkClose(0.0, pusher.amount, AMOUNT_TOLERANCE, "Pusher amount")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun fluidValidityFollowsWhatTheDestinationsAccept(helper: GameTestHelper) {
        helper.placePipes(3, 4)

        val rejectsWater = object : MultipleFractionalFluidTank(1000.0, false) {
            override fun isFluidValid(tank: Int, stack: FluidStack) = stack.fluid != WATER
        }

        val acceptsEverything = fractionalTank(1000.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                val pipe = helper.pipeAt(3)

                pipe.attach(rejectsWater, Direction.UP, ModuleType.ExtractionValve)
                helper.pipeAt(4).attach(acceptsEverything, Direction.UP, ModuleType.InsertionValve)

                val handler = pipe.handlers[Direction.UP.get3DDataValue()]

                checkThat(handler.isFluidValid(0, FluidStack(WATER, 10))) {
                    "The insertion valve destination accepts water, so it should be valid to push"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun aPipeDropsAModuleWhenItsMachineDisappears(helper: GameTestHelper) {
        helper.placePipes(3, 3)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                val pipe = helper.pipeAt(3)

                pipe.modules[Direction.UP.get3DDataValue()] = ModuleType.ExtractionValve
                pipe.neighborChanged()

                checkThat(pipe.modules[Direction.UP.get3DDataValue()] == ModuleType.None) {
                    "The valve should drop when there is no machine on that side"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pipeModulesSurviveSavingAndLoading(helper: GameTestHelper) {
        helper.placePipes(3, 3)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                val pipe = helper.pipeAt(3)
                val index = Direction.UP.get3DDataValue()

                pipe.modules[index] = ModuleType.InsertionValve

                val tag = pipe.saveWithoutMetadata()

                pipe.modules[index] = ModuleType.None
                pipe.load(tag)

                checkThat(pipe.modules[index] == ModuleType.InsertionValve) {
                    "Expected the insertion valve after loading, got ${pipe.modules[index]}"
                }

                pipe.modules[index] = ModuleType.None
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun burnersOnOnePipeShareASmallGasFlowEqually(helper: GameTestHelper) {
        val fuelGas = Eln2ForgeFluids.FUEL_GAS.get()
        val source = fractionalTank(1000.0)
        var given = 0.0

        val burners = listOf(5, 7, 9).map {
            helper.placeCellBlock(
                arenaPosition(it, 7), Eln2HeatGenerators.BASIC_FUEL_BURNER_BLOCK.block.get()
            ) as BasicFuelBurnerBlockEntity
        }

        burners.forEach { it.cell.changeValve(0.0) }
        helper.placePipes(3, 9)

        fun received(burner: BasicFuelBurnerBlockEntity) = burner.cell.graph.runSuspended {
            burner.tank.amount + !burner.cell.fuelEnergy / !FluidFuelManager.getFuel(fuelGas)!!.heatingValue
        }

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                helper.pipeAt(3).attach(source, Direction.UP, ModuleType.ExtractionValve)
            }
            .thenExecuteFor(200) {
                given += source.fillFractional(FractionalFluidStack(fuelGas, 0.25), FluidAction.EXECUTE)
            }
            .thenExecuteAfter(2) {
                burners.forEach { checkClose(given / burners.size, received(it), 0.01, "Fuel gas of a burner") }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun wholeMillibucketsRotateBetweenDiscreteTanks(helper: GameTestHelper) {
        helper.placePipes(3, 6)

        val source = fractionalTank(1000.0, 1000.0)
        val destinations = List(3) { FluidTank(1000) }

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                helper.pipeAt(3).attach(source, Direction.UP, ModuleType.ExtractionValve)

                destinations.forEachIndexed { index, tank ->
                    helper.pipeAt(4 + index).attach(tank, Direction.UP, ModuleType.InsertionValve)
                }
            }
            .thenExecuteAfter(FLOW_TICKS) {
                val amounts = destinations.map { it.fluidAmount }

                checkRate(amounts.sum().toDouble(), "All tanks")
                checkThat(amounts.max() - amounts.min() <= 1) {
                    "The tanks hold $amounts mB"
                }
            }
            .thenSucceed()
    }

    private fun checkPumpFollowsTheMovedFluid(
        helper: GameTestHelper,
        input: FluidStack,
        output: FluidStack,
        flow: Double
    ) {
        helper.placePipes(3, 4)
        helper.placePipes(3, 4, z = 9)

        val tanks = ReactionTanks(10000.0, { true }) {}
        val discreteTank = FluidTank(10000).also { it.fluid = output }
        val discreteSource = object : IFluidHandler by discreteTank {
            override fun getFluidInTank(tank: Int) = input
        }
        val destination = fractionalTank(10000.0)
        val fractionalDestination = fractionalTank(10000.0)

        tanks.inputs[0].content = input.fractional()
        tanks.outputs[0].content = output.fractional()

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                helper.pipeAt(3).attach(discreteSource, Direction.UP, ModuleType.ExtractionValve)
                helper.pipeAt(4).attach(destination, Direction.UP, ModuleType.InsertionValve)
                helper.pipeAt(3, 9).attach(tanks.pipeHandler, Direction.UP, ModuleType.ExtractionValve)
                helper.pipeAt(4, 9).attach(fractionalDestination, Direction.UP, ModuleType.InsertionValve)
            }
            .thenExecuteAfter(FLOW_TICKS) {
                checkRate(destination.getAmountOf(output.fluid) / flow, "Discrete source")
                checkRate(fractionalDestination.getAmountOf(output.fluid) / flow, "Fractional source")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun gasLeavesAMachineAtTheGasRateWhateverItsFirstTankHolds(helper: GameTestHelper) = checkPumpFollowsTheMovedFluid(
        helper, FluidStack(WATER, 500), FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 8000), 100.0
    )

    @GameTest(template = ARENA)
    @JvmStatic
    fun liquidLeavesAMachineAtTheLiquidRateWhateverItsFirstTankHolds(helper: GameTestHelper) =
        checkPumpFollowsTheMovedFluid(
            helper, FluidStack(Eln2ForgeFluids.HYDROGEN.get(), 500), FluidStack(WATER, 8000), 1.0
        )

    @GameTest(template = ARENA)
    @JvmStatic
    fun closedPipeSideRefusesFluid(helper: GameTestHelper) {
        helper.placePipes(3, 4)

        val destination = fractionalTank(1000.0)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                val pipe = helper.pipeAt(3)
                val stack = FluidStack(WATER, 10)
                val tag = pipe.saveWithoutMetadata()

                helper.pipeAt(4).attach(destination, Direction.UP, ModuleType.InsertionValve)
                tag.putBase6Direction3dMask("pipeWhitelist", Base6Direction3dMask.FULL - Direction.UP)
                pipe.load(tag)

                val closed = pipe.handlers[Direction.UP.get3DDataValue()]
                val open = pipe.handlers[Direction.NORTH.get3DDataValue()]

                checkThat(!closed.isFluidValid(0, stack) && closed.fill(stack, FluidAction.EXECUTE) == 0) {
                    "The closed side takes discrete fluid"
                }

                checkClose(0.0, closed.fillFractional(stack.fractional(), FluidAction.EXECUTE), 0.0, "Fractional fill")

                checkClose(
                    0.0, closed.fillThermal(stack.fractional(), OptionalDouble.EMPTY, FluidAction.EXECUTE), 0.0,
                    "Thermal fill"
                )

                checkThat(open.isFluidValid(0, stack) && open.fill(stack, FluidAction.EXECUTE) == 10) {
                    "The open side does not take fluid"
                }

                checkClose(10.0, destination.amount, AMOUNT_TOLERANCE, "Destination amount")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun pipeWithoutSavedSidesStaysOpen(helper: GameTestHelper) {
        helper.placePipes(3, 3)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                val pipe = helper.pipeAt(3)
                val tag = pipe.saveWithoutMetadata()

                tag.remove("pipeWhitelist")
                pipe.load(tag)

                checkThat(pipe.whitelist == Base6Direction3dMask.FULL) {
                    "Only ${pipe.whitelist.directionList} are open"
                }
            }
            .thenSucceed()
    }

    private fun GameTestHelper.placeTank(position: BlockPos) {
        val absolute = absolutePos(position)
        val floor = absolute.below()
        val player = FakePlayerFactory.getMinecraft(level)
        val item = Eln2ForgeFluids.IRON_TANK.blockAndItem.item.get()

        setBlock(position.below(), Blocks.STONE)
        player.moveTo(absolute.x + 0.5, absolute.y + 4.0, absolute.z + 0.5, 0.0f, 90.0f)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(item))

        val hit = BlockHitResult(Vec3.atCenterOf(floor).add(0.0, 0.5, 0.0), Direction.UP, floor, false)

        item.useOn(UseOnContext(player, InteractionHand.MAIN_HAND, hit))

        checkThat(!getBlockState(position).isAir) {
            "Could not place an iron tank at $position"
        }
    }

    private fun GameTestHelper.tankHandler(position: BlockPos, side: Direction): IFractionalFluidHandler {
        val blockEntity = getBlockEntity(position)
            ?: gameTestFail("No tank at $position")

        val handler = blockEntity.getCapability(ForgeCapabilities.FLUID_HANDLER, side).resolve()

        if (!handler.isPresent) {
            gameTestFail("The tank at $position has no fluid handler on $side")
        }

        return handler.get() as? IFractionalFluidHandler
            ?: gameTestFail("The tank handler at $position is not fractional")
    }

    private fun IFractionalFluidHandler.total(): Double {
        var result = 0.0

        for (tank in 0 until tanks) {
            result += getFractionalFluidInTank(tank).amount
        }

        return result
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun pipesFindRealTanksAndMoveFluidBetweenThem(helper: GameTestHelper) {
        val sourcePosition = arenaPosition(3, 6)
        val destinationPosition = arenaPosition(6, 6)

        helper.placeTank(sourcePosition)
        helper.placeTank(destinationPosition)
        helper.setBlock(arenaPosition(4, 6), Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get())
        helper.setBlock(arenaPosition(5, 6), Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get())

        var total = 0.0

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                val sourcePipe = helper.pipeAt(4)
                val destinationPipe = helper.pipeAt(5)

                sourcePipe.modules[Direction.WEST.get3DDataValue()] = ModuleType.ExtractionValve
                destinationPipe.modules[Direction.EAST.get3DDataValue()] = ModuleType.InsertionValve
                sourcePipe.neighborChanged()
                destinationPipe.neighborChanged()

                checkThat(sourcePipe.modules[Direction.WEST.get3DDataValue()] == ModuleType.ExtractionValve) {
                    "The pipe should see the tank and keep its extraction valve"
                }

                checkThat(destinationPipe.modules[Direction.EAST.get3DDataValue()] == ModuleType.InsertionValve) {
                    "The pipe should see the tank and keep its insertion valve"
                }

                val source = helper.tankHandler(sourcePosition, Direction.EAST)

                source.fillFractional(FractionalFluidStack(WATER, 100.0), FluidAction.EXECUTE)
                total = source.total()

                checkThat(total > 99.0) {
                    "The source tank should hold the water, it holds $total"
                }
            }
            .thenExecuteAfter(FLOW_TICKS) {
                val source = helper.tankHandler(sourcePosition, Direction.EAST)
                val destination = helper.tankHandler(destinationPosition, Direction.WEST)

                checkRate(destination.total(), "Destination tank")
                checkClose(total, source.total() + destination.total(), 1e-3, "Total fluid across real tanks")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun brokenPipeDropsItsValves(helper: GameTestHelper) {
        helper.placePipes(3, 3)
        helper.pipeAt(3).modules[Direction.UP.get3DDataValue()] = ModuleType.ExtractionValve
        helper.pipeAt(3).modules[Direction.NORTH.get3DDataValue()] = ModuleType.InsertionValve
        helper.setBlock(arenaPosition(3, 6), Blocks.AIR)

        val position = arenaPosition(3, 6)

        helper.assertItemEntityCountIs(Eln2ForgeFluids.FLUID_PIPE_EXTRACTION_VALVE.get(), position, 2.0, 1)
        helper.assertItemEntityCountIs(Eln2ForgeFluids.FLUID_PIPE_INSERTION_VALVE.get(), position, 2.0, 1)
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun valveStaysWhenThePlayerHasNoRoomForIt(helper: GameTestHelper) {
        val east = Direction.EAST.get3DDataValue()
        val player = helper.makeMockPlayer()
        val target = helper.absolutePos(arenaPosition(3, 6))

        helper.placeTank(arenaPosition(4, 6))
        helper.placePipes(3, 3)
        player.moveTo(target.x + 0.9, target.y + 1.5, target.z + 0.5, 0.0f, 90.0f)

        for (slot in player.inventory.items.indices) {
            player.inventory.items[slot] = ItemStack(Blocks.DIRT, 64)
        }

        player.setItemInHand(
            InteractionHand.MAIN_HAND, ItemStack(Eln2ForgeFluids.FLUID_PIPE_INSERTION_VALVE.get(), 2)
        )

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                val pipe = helper.pipeAt(3)

                pipe.modules[east] = ModuleType.ExtractionValve
                pipe.moduleInteraction(player)

                checkThat(pipe.modules[east] == ModuleType.ExtractionValve && player.mainHandItem.count == 2) {
                    "The valve became ${pipe.modules[east]} and the player holds ${player.mainHandItem}"
                }

                player.inventory.items[player.inventory.items.lastIndex] = ItemStack.EMPTY
                pipe.moduleInteraction(player)

                checkThat(pipe.modules[east] == ModuleType.InsertionValve && player.mainHandItem.count == 1) {
                    "With room the valve became ${pipe.modules[east]} and the player holds ${player.mainHandItem}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun bottlesAreNotUsedUpInCreativeMode(helper: GameTestHelper) {
        val position = arenaPosition(6, 6)
        val fluid = Eln2ForgeFluids.CHEMICAL_BOTTLES_FOR_RESOLVE_AND_DATAGEN.keys.first().get()
        val player = helper.makeMockPlayer().also { it.abilities.instabuild = true }

        helper.placeTank(position)

        helper.startSequence()
            .thenExecuteAfter(SETTLE_TICKS) {
                val absolute = helper.absolutePos(position)
                val hit = BlockHitResult(Vec3.atCenterOf(absolute), Direction.EAST, absolute, false)
                val tank = helper.tankHandler(position, Direction.EAST)

                tank.fillFractional(FractionalFluidStack(fluid, 400.0), FluidAction.EXECUTE)
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Items.GLASS_BOTTLE, 2))

                ChemicalBottleItem.onRightClickBlockEvent(
                    PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, absolute, hit)
                )

                checkThat(player.inventory.items.any { it.item is ChemicalBottleItem }) {
                    "The player did not get a bottle from ${tank.total()} mB"
                }

                checkThat(player.mainHandItem.count == 2) {
                    "The player holds ${player.mainHandItem} after filling a bottle in creative mode"
                }
            }
            .thenSucceed()
    }
}
