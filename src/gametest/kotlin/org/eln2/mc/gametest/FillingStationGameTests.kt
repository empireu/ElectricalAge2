package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.RotatedPillarBlock
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import net.minecraftforge.items.IItemHandler
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.common.content.fluid.FluidContainerBlockEntity
import org.eln2.mc.common.content.fluid.FluidContainerItem
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.processing.FillingStationBlockEntity
import org.eln2.mc.common.content.processing.FillingStationMode
import org.eln2.mc.common.content.processing.FillingStationStatus
import org.eln2.mc.common.content.processing.GasCompressorOptions
import org.eln2.mc.common.content.processing.MotorProcessingCell
import org.eln2.mc.common.content.processing.PhaseChangeModuleBlockEntity
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object FillingStationGameTests {
    private const val X = 8
    private const val Z = 8
    private const val SPIN_UP_TICKS = 100
    private const val MEASURING_TICKS = 60

    private val STATION = arenaPosition(X, Z)
    private val TANK = STATION.north()
    private val CHEST = STATION.south()

    private val DIESEL get() = Eln2ForgeFluids.DIESEL.source.get() as Fluid
    private val METHANE get() = Eln2ForgeFluids.METHANE.source.get() as Fluid
    private val HYDROGEN get() = Eln2ForgeFluids.HYDROGEN.source.get() as Fluid
    private val BARREL get() = Eln2ForgeFluids.STEEL_BARREL_BLOCK.item.get() as FluidContainerItem
    private val STEEL_CYLINDER get() = Eln2ForgeFluids.STEEL_GAS_CYLINDER_BLOCK.item.get() as FluidContainerItem
    private val ALUMINIUM_CYLINDER
        get() = Eln2ForgeFluids.ALUMINIUM_GAS_CYLINDER_BLOCK.item.get() as FluidContainerItem

    fun GameTestHelper.placePoweredStation(x: Int, z: Int): FillingStationBlockEntity<*> {
        val source = placePart(x - 2, z, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        placePart(x - 1, z, ELECTRICAL_WIRE_ITEM)

        val station = placeCellBlock(
            arenaPosition(x, z), Eln2Processing.FILLING_STATION_INDUSTRIAL_DC_MOTOR.blockAndItem.block.get()
        ) as FillingStationBlockEntity<*>

        placePart(x + 1, z, ELECTRICAL_WIRE_ITEM)
        placePart(x + 2, z, GROUND_ITEM)
        source.setSourcePotential(240.0)

        return station
    }

    private fun GameTestHelper.placeTank(): PhaseChangeModuleBlockEntity =
        placeCellBlock(TANK, Eln2ForgeFluids.IRON_TANK.blockAndItem.block.get()) as PhaseChangeModuleBlockEntity

    private fun GameTestHelper.placeChest(vararg stacks: ItemStack): IItemHandler {
        setBlock(CHEST, Blocks.BARREL)

        val chest = getBlockEntity(CHEST)!!.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().get()

        stacks.forEachIndexed { slot, stack -> chest.insertItem(slot, stack, false) }

        return chest
    }

    private fun contentOf(stack: ItemStack) = (stack.item as? FluidContainerItem)?.getContent(stack)?.amount ?: 0

    private fun IItemHandler.stacks() = (0 until slots).map { getStackInSlot(it) }.filter { !it.isEmpty }

    private val FillingStationBlockEntity<*>.container
        get() = inventory.getStackInSlot(FillingStationBlockEntity.CONTAINER_SLOT)

    private fun FillingStationBlockEntity<*>.checkStatus(expected: FillingStationStatus) =
        checkThat(status == expected) { "The station is $status and not $expected" }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun stationFillsBarrelsFromAChest(helper: GameTestHelper) {
        val tank = helper.placeTank()

        tank.liquidTank.fillFractional(FractionalFluidStack(DIESEL, 3000.0), FluidAction.EXECUTE)

        val chest = helper.placeChest(
            ItemStack(Blocks.COBBLESTONE),
            BARREL.createFilled(FluidStack(DIESEL, 8000)),
            STEEL_CYLINDER.createFilled(FluidStack.EMPTY),
            BARREL.createFilled(FluidStack(DIESEL, 6000)),
            ItemStack(BARREL, 5)
        )

        val station = helper.placePoweredStation(X, Z)

        helper.startSequence()
            .thenExecuteAfter(400) {
                val full = chest.stacks().count { contentOf(it) == 8000 }

                checkThat(full == 2) { "There are $full full barrels in the chest, ${chest.stacks()}" }
                checkClose(0.0, tank.liquidTank.getAmountOf(DIESEL), 1e-6, "Diesel in the tank")
                checkClose(
                    1000.0, contentOf(station.container) + station.tank.amount, 1.0, "Diesel in the next barrel"
                )
                checkThat(station.tank.amount < 1.0) { "The station keeps ${station.tank.amount} mB" }
                checkThat(chest.stacks().any { it.`is`(BARREL) && it.count == 4 }) {
                    "The empty barrels are not taken one by one, ${chest.stacks()}"
                }
                checkThat(chest.stacks().any { it.`is`(STEEL_CYLINDER) }) { "The gas cylinder was taken for diesel" }
                station.checkStatus(FillingStationStatus.NoFluid)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun stationEmptiesBarrelsIntoATank(helper: GameTestHelper) {
        val tank = helper.placeTank()

        val chest = helper.placeChest(
            BARREL.createFilled(FluidStack(DIESEL, 1500)), BARREL.createFilled(FluidStack(DIESEL, 5000))
        )

        val station = helper.placePoweredStation(X, Z)

        station.toggleMode()

        helper.startSequence()
            .thenExecuteAfter(400) {
                val left = chest.stacks().sumOf { contentOf(it) } + contentOf(station.container)

                checkClose(3600.0, tank.liquidTank.getAmountOf(DIESEL), 1e-6, "Diesel in the full tank")
                checkClose(2900.0, left + station.tank.amount, 1e-6, "Diesel that is left")
                checkThat(chest.stacks().any { it.`is`(BARREL) && contentOf(it) == 0 }) {
                    "The empty barrel is not back in the chest, ${chest.stacks()}"
                }
                station.checkStatus(FillingStationStatus.Blocked)
                checkThat(!station.cell.isActive) { "The motor runs for a full tank" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 300)
    @JvmStatic
    fun gasLeavesACylinderWithoutPower(helper: GameTestHelper) {
        val tank = helper.placeTank()

        val station = helper.placeCellBlock(
            STATION, Eln2Processing.FILLING_STATION_PRIMITIVE_KINETIC.blockAndItem.block.get()
        ) as FillingStationBlockEntity<*>

        station.toggleMode()
        station.inventory.setStackInSlot(0, STEEL_CYLINDER.createFilled(FluidStack(METHANE, 20_000)))

        helper.startSequence()
            .thenExecuteAfter(100) {
                val left = contentOf(station.container) + station.tank.amount

                val released = tank.gasTank.getAmountOf(METHANE)

                checkClose(1000.0, released, 50.0, "Methane in the tank after 5 s")
                checkClose(20_000.0, released + left, 1e-6, "Methane in total")
                station.checkStatus(FillingStationStatus.Draining)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun stationCompressesGasLikeACompressor(helper: GameTestHelper) {
        val station = helper.placePoweredStation(X, Z)
        val cell = station.cell as MotorProcessingCell
        var before = 0

        station.inventory.setStackInSlot(0, STEEL_CYLINDER.createFilled(FluidStack(METHANE, 18_000)))

        fun feed() = station.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH)
            .resolve()
            .get()
            .fill(FluidStack(METHANE, 1000), FluidAction.EXECUTE)

        helper.startSequence()
            .thenExecuteFor(SPIN_UP_TICKS) { feed() }
            .thenExecute { before = contentOf(station.container) }
            .thenExecuteFor(MEASURING_TICKS) { feed() }
            .thenExecute {
                val flow = (contentOf(station.container) - before) / (MEASURING_TICKS * SECONDS_PER_TICK)
                val current = cell.graph.runSuspended { abs(cell.motor.armatureResistor.current) }
                val work = flow * !GasCompressorOptions.workPerMillibucket(46.0)

                LOG.info("Filling station: $flow mB/s, $current A, $work W into the gas")
                checkClose(80.0, flow, 8.0, "Flow into the cylinder")
                checkThat(current * 240.0 > work && current * 240.0 < work * 1.3) {
                    "The motor takes ${current * 240.0} W for $work W of work"
                }
                station.checkStatus(FillingStationStatus.Filling)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun containersOnlyTakeWhatTheyCanHold(helper: GameTestHelper) {
        val nitrogen = Eln2ForgeFluids.LIQUID_NITROGEN.source.get()

        listOf(
            Triple(BARREL, DIESEL, 8000),
            Triple(BARREL, Fluids.WATER, 8000),
            Triple(BARREL, Eln2ForgeFluids.METHANOL.source.get(), 8000),
            Triple(BARREL, Fluids.LAVA, 0),
            Triple(BARREL, nitrogen, 0),
            Triple(BARREL, METHANE, 0),
            Triple(STEEL_CYLINDER, METHANE, 20_000),
            Triple(STEEL_CYLINDER, HYDROGEN, 4000),
            Triple(STEEL_CYLINDER, DIESEL, 0),
            Triple(STEEL_CYLINDER, nitrogen, 0),
            Triple(STEEL_CYLINDER, Eln2ForgeFluids.STEAM.source.get(), 0),
            Triple(ALUMINIUM_CYLINDER, HYDROGEN, 20_000)
        ).forEach { (item, fluid, amount) ->
            val capacity = item.options.capacityFor(fluid)

            checkThat(capacity == amount) {
                "$item takes $capacity mB of ${fluid.fluidType} instead of $amount"
            }
        }

        checkThat(ItemStack(BARREL).maxStackSize == 16) { "Empty barrels don't stack" }
        checkThat(BARREL.createFilled(FluidStack(DIESEL, 1)).maxStackSize == 1) { "Filled barrels stack" }
        helper.succeed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun hopperOnlyGetsFinishedContainers(helper: GameTestHelper) {
        val station = helper.placeCellBlock(
            STATION, Eln2Processing.FILLING_STATION_PRIMITIVE_KINETIC.blockAndItem.block.get()
        ) as FillingStationBlockEntity<*>

        val items = station.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().get()

        fun accepts(stack: ItemStack) = items.insertItem(0, stack, true).isEmpty

        station.tank.fillFractional(FractionalFluidStack(DIESEL, 1000.0), FluidAction.EXECUTE)

        val full = BARREL.createFilled(FluidStack(DIESEL, 8000))
        val water = BARREL.createFilled(FluidStack(Fluids.WATER, 100))

        checkThat(!accepts(full) && !accepts(water) && !accepts(ItemStack(STEEL_CYLINDER))) {
            "A container that can't take diesel gets in"
        }
        checkThat(accepts(ItemStack(BARREL))) { "An empty barrel doesn't get in" }

        station.inventory.setStackInSlot(0, ItemStack(BARREL))
        checkThat(items.extractItem(0, 1, true).isEmpty) { "The barrel leaves before it is full" }

        station.inventory.setStackInSlot(0, full)
        checkThat(items.extractItem(0, 1, true).`is`(BARREL)) { "The full barrel stays" }

        station.toggleMode()
        checkThat(station.mode == FillingStationMode.Draining && items.extractItem(0, 1, true).isEmpty) {
            "The full barrel leaves before it is empty"
        }

        helper.succeed()
    }

    private fun GameTestHelper.place(stack: ItemStack, position: BlockPos, face: Direction) {
        val support = absolutePos(position.relative(face.opposite))
        val center = Vec3.atCenterOf(support)

        stack.useOn(
            UseOnContext(
                level, null, InteractionHand.MAIN_HAND, stack, BlockHitResult(center, face, support, false)
            )
        )
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun placedBarrelKeepsItsContent(helper: GameTestHelper) {
        val position = arenaPosition(5, 5)
        val block = Eln2ForgeFluids.STEEL_BARREL_BLOCK.block.get()

        helper.setBlock(position.west(), Blocks.STONE)
        helper.place(BARREL.createFilled(FluidStack(DIESEL, 3210)), position, Direction.EAST)

        val state = helper.getBlockState(position)
        val container = helper.getBlockEntity(position) as FluidContainerBlockEntity

        checkThat(state.`is`(block) && state.getValue(RotatedPillarBlock.AXIS) == Direction.Axis.X) {
            "The barrel does not lie against the wall, $state"
        }
        checkThat(container.content.amount == 3210) { "The placed barrel holds ${container.content.amount} mB" }
        checkThat(!container.getCapability(ForgeCapabilities.FLUID_HANDLER).isPresent) {
            "Pipes connect to the barrel"
        }

        val drops = Block.getDrops(state, helper.level as ServerLevel, helper.absolutePos(position), container)

        checkThat(drops.size == 1 && contentOf(drops.single()) == 3210) { "It drops $drops" }
        helper.succeed()
    }
}
