package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.HopperBlock
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.content.fluid.FluidContainerItem
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Vehicles
import org.eln2.mc.common.content.vehicles.VehicleEntity
import org.eln2.mc.common.content.vehicles.VehicleInterfaceBlockEntity
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.fluids.foundation.IFractionalFluidHandler
import org.eln2.mc.gametest.FillingStationGameTests.placePoweredStation

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object VehicleInterfaceGameTests {
    private const val NORTH_YAW = 180.0f

    private val INTERFACE = arenaPosition(8, 7)
    private val PARKING_SPACE = arenaPosition(8, 4)
    private val DIESEL get() = Eln2ForgeFluids.DIESEL.get()

    private class Rig(val helper: GameTestHelper) {
        val vehicleInterface = helper.placeBlock(
            INTERFACE, Eln2Vehicles.VEHICLE_INTERFACE_BLOCK.block.get()
        ) as VehicleInterfaceBlockEntity

        val buggy: VehicleEntity

        val items = vehicleInterface.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).resolve().get()

        val fuel = vehicleInterface
            .getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.DOWN)
            .resolve()
            .get() as IFractionalFluidHandler

        val isAttached get() = helper.getBlockState(INTERFACE).getValue(BlockStateProperties.ATTACHED)

        init {
            for (x in 0 until 16) {
                for (z in 0 until 16) {
                    helper.setBlock(arenaPosition(x, z).below(), Blocks.STONE)
                }
            }

            buggy = checkNotNull(Eln2Vehicles.BUGGY_ENTITY.get().create(helper.level))
            park(PARKING_SPACE)
            helper.level.addFreshEntity(buggy)
        }

        fun park(position: BlockPos) {
            val target = helper.absoluteVec(Vec3.atBottomCenterOf(position))

            buggy.moveTo(target.x, target.y, target.z, NORTH_YAW, 0.0f)
        }

        fun trunk() = (0 until buggy.trunk.containerSize).map { buggy.trunk.getItem(it) }
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun interfaceShowsTheTrunkOfAParkedCar(helper: GameTestHelper) {
        val rig = Rig(helper)

        fun insertCoal(slot: Int) = rig.items.insertItem(slot, ItemStack(Items.COAL, 10), false)

        checkThat(rig.items.slots == 27 && insertCoal(0).count == 10) {
            "It takes items before it has a car"
        }

        helper.startSequence()
            .thenExecuteAfter(15) {
                checkThat(rig.isAttached) { "It doesn't find the car" }
                checkThat(insertCoal(4).isEmpty) { "The trunk takes no coal" }
                checkThat(rig.buggy.trunk.getItem(4).count == 10) { "The coal is not in the trunk" }
                checkThat(rig.items.extractItem(4, 3, false).count == 3) { "The coal doesn't get out" }
                rig.park(arenaPosition(8, 0))
            }
            .thenExecuteAfter(25) {
                checkThat(!rig.isAttached) { "It still has the car after it left" }
                checkThat(rig.items.getStackInSlot(4).isEmpty && rig.items.extractItem(4, 1, false).isEmpty) {
                    "It reaches into the trunk of a car that is gone"
                }
                checkThat(insertCoal(0).count == 10) { "It swallows items without a car" }
                checkThat(rig.buggy.trunk.getItem(4).count == 7) { "The trunk lost coal" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun hopperLoadsTheCar(helper: GameTestHelper) {
        val rig = Rig(helper)
        val hopper = INTERFACE.above()

        helper.setBlock(hopper, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN))
        helper.getBlockEntity(hopper)!!
            .getCapability(ForgeCapabilities.ITEM_HANDLER)
            .resolve()
            .get()
            .insertItem(0, ItemStack(Items.COAL, 5), false)

        helper.startSequence()
            .thenExecuteAfter(80) {
                val coal = rig.trunk().filter { it.`is`(Items.COAL) }.sumOf { it.count }

                checkThat(coal == 5) { "The hopper loaded $coal of 5 pieces" }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun pipeRefuelsTheCar(helper: GameTestHelper) {
        val rig = Rig(helper)
        val naphtha = FractionalFluidStack(Eln2ForgeFluids.NAPHTHA.get(), 10.0)
        var filled = 0.0

        rig.buggy.tank.fill(FluidStack(DIESEL, 100), FluidAction.EXECUTE)

        helper.startSequence()
            .thenExecuteAfter(15) {
                checkClose(0.0, rig.fuel.fillFractional(naphtha, FluidAction.EXECUTE), 1e-9, "Naphtha in the buggy")
            }
            .thenExecuteFor(100) {
                filled += rig.fuel.fillFractional(FractionalFluidStack(DIESEL, 0.3), FluidAction.EXECUTE)
            }
            .thenExecute {
                checkClose(30.0, filled, 0.31, "Diesel out of the pipe")
                checkClose(100.0 + filled, rig.buggy.tank.fluidAmount.toDouble(), 1.0, "Diesel in the car")

                val space = rig.buggy.tank.space
                val rest = rig.fuel.fillFractional(FractionalFluidStack(DIESEL, 1e6), FluidAction.EXECUTE)

                checkClose(space.toDouble(), rest, 1.0, "Diesel until the car is full")
                checkThat(rig.buggy.tank.space <= 0) { "The tank of the car is not full" }
                checkClose(
                    0.0, rig.fuel.fillFractional(FractionalFluidStack(DIESEL, 5.0), FluidAction.EXECUTE), 1e-9,
                    "Diesel in a full car"
                )
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun stationFillsTheBarrelsInTheTrunk(helper: GameTestHelper) {
        val rig = Rig(helper)
        val barrel = Eln2ForgeFluids.STEEL_BARREL_BLOCK.item.get() as FluidContainerItem
        val station = helper.placePoweredStation(8, 8)

        helper.setBlock(INTERFACE, Blocks.AIR)
        helper.setBlock(arenaPosition(8, 9), Blocks.AIR)
        rig.buggy.trunk.setItem(20, ItemStack(barrel, 2))
        rig.park(arenaPosition(8, 12))
        helper.placeBlock(arenaPosition(8, 9), Eln2Vehicles.VEHICLE_INTERFACE_BLOCK.block.get())

        helper.startSequence()
            .thenExecuteFor(300) {
                station.tank.fillFractional(FractionalFluidStack(DIESEL, 1000.0), FluidAction.EXECUTE)
            }
            .thenExecute {
                val full = rig.trunk().filter { it.`is`(barrel) }.count { barrel.getContent(it).amount == 8000 }
                val container = station.inventory.getStackInSlot(0)

                checkThat(full == 1) { "$full barrels in the trunk are full, ${rig.trunk()}" }
                checkThat(barrel.getContent(container).amount in 1..7999) { "The station works on $container" }
            }
            .thenSucceed()
    }
}
