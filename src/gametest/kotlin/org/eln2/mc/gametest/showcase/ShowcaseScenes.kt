package org.eln2.mc.gametest.showcase

import net.minecraft.client.CameraType
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen
import net.minecraft.client.gui.screens.inventory.BookViewScreen
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen
import net.minecraft.client.gui.screens.inventory.InventoryScreen
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.SectionPos
import net.minecraft.core.registries.Registries
import net.minecraft.data.worldgen.features.TreeFeatures
import net.minecraft.resources.ResourceKey
import net.minecraft.tags.BlockTags
import net.minecraft.util.RandomSource
import net.minecraft.world.Difficulty
import net.minecraft.world.InteractionHand
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.entity.ai.attributes.Attributes
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.item.CreativeModeTab
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.Items
import net.minecraft.world.level.GameType
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.CropBlock
import net.minecraft.world.level.block.HorizontalDirectionalBlock
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.phys.Vec3
import net.minecraftforge.fluids.FluidStack
import net.minecraftforge.fluids.capability.IFluidHandler
import net.minecraftforge.network.NetworkHooks
import org.ageseries.libage.data.CELSIUS
import org.ageseries.libage.data.GIGA
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.OptionalDouble
import org.ageseries.libage.data.PASCAL
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.Temperature
import org.ageseries.libage.data.VOLT
import org.ageseries.libage.sim.STANDARD_TEMPERATURE
import org.eln2.mc.MINUS
import org.eln2.mc.PLUS
import org.eln2.mc.Eln2AdvancementDatagen.Companion.FOLDER as ADVANCEMENT_FOLDER
import org.eln2.mc.LOG
import org.eln2.mc.MODID
import org.eln2.mc.client.screens.BatteryControllerScreen
import org.eln2.mc.client.screens.ScrewdriverConfigScreen
import org.eln2.mc.common.content.AlternatorCell
import org.eln2.mc.common.content.BucketElevatorBlockEntity
import org.eln2.mc.common.content.CircuitBreakerCell
import org.eln2.mc.common.content.CircuitBreakerState
import org.eln2.mc.common.content.ClutchCell
import org.eln2.mc.common.content.ConveyorBeltBlockEntity
import org.eln2.mc.common.content.CoolingFanBlockEntity
import org.eln2.mc.common.content.DieselEngineBlockEntity
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.BasicFuelBurnerBlockEntity
import org.eln2.mc.common.content.FuelBurnerBlockEntity
import org.eln2.mc.common.content.GridConverterBlockEntity
import org.eln2.mc.common.content.GridConverterObject
import org.eln2.mc.common.content.GridPoleBlockEntity
import org.eln2.mc.common.content.GridSwitchBlockEntity
import org.eln2.mc.common.content.GridSwitchObject
import org.eln2.mc.common.content.HandCrankCell
import org.eln2.mc.common.content.HeatValveCell
import org.eln2.mc.common.content.HighPowerConverterBlockEntity
import org.eln2.mc.common.blocks.foundation.MultipartBlockEntity
import org.eln2.mc.common.content.InstrumentRange
import org.eln2.mc.common.content.ScopeChannelSettings
import org.eln2.mc.common.content.ScopeSettings
import org.eln2.mc.common.content.ScopeView
import org.eln2.mc.common.content.AnalogOscilloscopePart
import org.eln2.mc.common.content.MetalEquipment
import org.eln2.mc.common.content.MiningRigBlockEntity
import org.eln2.mc.common.content.NixieDisplayCell
import org.eln2.mc.common.content.Reservoir
import org.eln2.mc.common.content.PumpjackBlockEntity
import org.eln2.mc.common.content.ResistanceHeaterBlockEntity
import org.eln2.mc.common.content.ScrewdriverItem
import org.eln2.mc.common.content.ShaftBrakeCell
import org.eln2.mc.common.content.SignalClamperCell
import org.eln2.mc.common.content.SignalOpAmpCell
import org.eln2.mc.common.content.SignalPidCell
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.SortingBeltBlockEntity
import org.eln2.mc.common.content.SprinklerBlockEntity
import org.eln2.mc.common.content.StirlingEngineBlockEntity
import org.eln2.mc.common.content.TeslaCoilBlockEntity
import org.eln2.mc.common.content.ThermalWireCell
import org.eln2.mc.common.content.ThermostatHeaterBlockEntity
import org.eln2.mc.common.content.TransporterBlockEntity
import org.eln2.mc.common.content.TransporterDestination
import org.eln2.mc.common.content.VoltageSourceCell
import org.eln2.mc.common.content.battery.BatteryControllerBlockEntity
import org.eln2.mc.common.content.battery.BatteryControllerObject
import org.eln2.mc.common.content.battery.BatterySample
import org.eln2.mc.common.content.battery.BatterySetting
import org.eln2.mc.common.content.guns.PlatePocket
import org.eln2.mc.common.content.guns.plateHits
import org.eln2.mc.common.content.battery.IndustrialBatteryBlockEntity
import org.eln2.mc.common.content.fluid.FlowControllerBlockEntity
import org.eln2.mc.common.content.fluid.LargeTankBlockEntity
import org.eln2.mc.common.content.fluid.PressureTankBlockEntity
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2Batteries
import org.eln2.mc.common.content.modules.Eln2FlowControl
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Grid
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2Hydrogen
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2InventoryPower
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Lights
import org.eln2.mc.common.content.modules.Eln2Metallurgy
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.modules.Eln2Solar
import org.eln2.mc.common.content.modules.Eln2Thermal
import org.eln2.mc.common.content.modules.Eln2ThinFilms
import org.eln2.mc.common.content.modules.Eln2Tools
import org.eln2.mc.common.content.modules.Eln2Vehicles
import net.minecraftforge.registries.ForgeRegistries
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.common.content.processing.ArcFurnaceBlock
import org.eln2.mc.common.content.processing.ArcFurnaceBlockEntity
import org.eln2.mc.common.content.processing.DiamondPressBlockEntity
import org.eln2.mc.common.content.processing.DiamondPressInventory
import org.eln2.mc.common.content.processing.ArcFurnaceInventory
import org.eln2.mc.common.content.processing.CrucibleFurnaceBlockEntity
import org.eln2.mc.common.content.FlareStackBlockEntity
import org.eln2.mc.common.content.GasTurbineBlockEntity
import org.eln2.mc.common.content.GasWellheadBlockEntity
import org.eln2.mc.common.content.PressureBoilerBlockEntity
import org.eln2.mc.common.content.SteamTurbineBlockEntity
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.content.processing.HeatedReactionBlockEntity
import org.eln2.mc.common.content.processing.HeavyAssemblyStationBlockEntity
import org.eln2.mc.common.content.processing.MoltenSaltPotBlockEntity
import org.eln2.mc.common.content.processing.MoltenSaltPotInventory
import org.eln2.mc.common.content.processing.ReactionInventory
import org.eln2.mc.common.content.processing.SteamCrackerBlockEntity
import org.eln2.mc.common.content.processing.StirredReactorBlockEntity
import org.eln2.mc.common.content.processing.AssemblerBlock
import org.eln2.mc.common.content.processing.AssemblerBlockEntity
import org.eln2.mc.common.content.processing.AssemblerInventory
import org.eln2.mc.common.content.processing.FertilizerPlantBlockEntity
import org.eln2.mc.common.content.processing.FractionatorDraw
import org.eln2.mc.common.content.processing.PhaseChangeModuleBlockEntity
import org.eln2.mc.common.content.vehicles.CarEntity
import org.eln2.mc.common.content.vehicles.VehiclePartOptions
import org.eln2.mc.common.content.vehicles.VehiclePose
import org.eln2.mc.gametest.ENERGY_RECEIVER_BLOCK
import org.eln2.mc.gametest.SECONDS_PER_TICK
import org.eln2.mc.gametest.cellAs
import org.eln2.mc.gametest.connectTerminal
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.common.grids.GridCableLaying
import org.eln2.mc.common.grids.WallPoint
import org.eln2.mc.common.parts.foundation.GridCellPart
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.extensions.toVector3d
import org.eln2.mc.gametest.connectSignalTerminals
import org.eln2.mc.gametest.connectTerminals
import org.eln2.mc.gametest.layCable
import org.eln2.mc.gametest.terminalHandle
import org.eln2.mc.gametest.graph
import org.eln2.mc.common.fluids.foundation.FractionalFluidStack
import org.eln2.mc.common.items.CreativeTabRegistry
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.mathematics.FacingDirection
import org.eln2.mc.resource
import java.util.Locale
import org.lwjgl.glfw.GLFW
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import net.minecraft.core.particles.BlockParticleOption
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.world.level.material.Fluid
import net.minecraft.world.phys.BlockHitResult
import net.minecraftforge.common.capabilities.ForgeCapabilities
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.content.processing.AirMachineBlockEntity
import org.eln2.mc.common.content.processing.FluidReactorBlockEntity
import org.eln2.mc.common.content.processing.HydrogenChlorideOvenBlockEntity
import org.eln2.mc.common.content.processing.RotaryKilnBlockEntity
import org.eln2.mc.common.recipes.foundation.CATALYST_SLOT
import org.eln2.mc.common.recipes.foundation.INPUT_SLOT

object ShowcaseScenes {
    private val WIRE get() = Eln2Wires.STANDARD_INSULATED_COPPER_ELECTRICAL_WIRE.part
    private val JOINT get() = Eln2Kinetic.PRIMITIVE_STANDARD_IRON_STRAIGHT_JOINT.partInfo

    private fun SceneBuilder.poweredMotor(x: Int, z: Int, potential: Double) {
        val source = part(x - 2, z, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)
        part(x - 1, z, WIRE)
        part(x, z, Eln2Kinetic.BASIC_DC_MOTOR_PART)
        part(x + 1, z, WIRE)
        part(x + 2, z, Eln2BasicComponents.GROUND_PART)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = potential
        }
    }

    private fun SceneBuilder.cellBlock(x: Int, z: Int, block: Block): BlockEntity {
        val position = position(x, 0, z)
        val state = block.defaultBlockState()

        level.setBlockAndUpdate(position, state)
        block.setPlacedBy(level, position, state, null, ItemStack.EMPTY)

        return level.getBlockEntity(position)!!
    }

    private fun SceneBuilder.conveyorBelt(
        x: Int,
        z: Int,
        facing: Direction,
        block: Block = Eln2Kinetic.CONVEYOR_BELT_BLOCK.block.get()
    ): ConveyorBeltBlockEntity {
        val position = position(x, 0, z)
        val state = block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing)

        level.setBlockAndUpdate(position, Block.updateFromNeighbourShapes(state, level, position))
        block.setPlacedBy(level, position, state, null, ItemStack.EMPTY)

        return level.getBlockEntity(position) as ConveyorBeltBlockEntity
    }

    private fun SceneBuilder.fueledBurner(x: Int, z: Int) {
        val burner = cellBlock(x, z, Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get()) as FuelBurnerBlockEntity

        burner.tank.fill(FluidStack(Eln2ForgeFluids.HEAVY_OIL.get(), 4000), IFluidHandler.FluidAction.EXECUTE)
    }

    private val DRIVETRAIN = Scene(
        "drivetrain",
        listOf(
            Shot("overview", Vec3(9.5, 4.0, 11.0), Vec3(4.0, 0.3, 5.5), 100),
            Shot("clutch", Vec3(5.6, 1.9, 5.2), Vec3(3.5, 0.4, 6.8), 20),
            Shot("crank", Vec3(9.8, 1.6, 9.0), Vec3(7.5, 0.4, 7.2), 20),
            Shot("behind", Vec3(0.5, 2.5, 1.5), Vec3(5.0, 0.4, 6.0), 20)
        )
    ) {
        floor(12, 12)

        poweredMotor(3, 8, 20.0)
        val clutch = part(3, 7, Eln2Kinetic.FRICTION_CLUTCH_PART)
        part(4, 7, Eln2Signal.SIGNAL_REFERENCE_PART)
        part(3, 6, Eln2Kinetic.IRON_FLYWHEEL_PART)
        part(3, 5, JOINT)
        part(3, 4, Eln2Kinetic.IRON_GEARBOX_4.partInfo, FacingDirection.SOUTH)
        part(3, 3, JOINT)

        clutch.cellAs<ClutchCell>().normallyEngaged = true

        val crank = part(7, 7, Eln2Kinetic.HAND_CRANK_PART)
        part(7, 6, Eln2Kinetic.IRON_GEARBOX_2.partInfo)
        part(7, 5, JOINT)

        val crankCell = crank.cellAs<HandCrankCell>()

        return@Scene { crankCell.push(false) }
    }

    private val PUMPJACK = Scene(
        "pumpjack",
        listOf(
            Shot("overview", Vec3(13.0, 5.0, 10.5), Vec3(6.5, 1.5, 5.0), 120),
            Shot("down", Vec3(12.0, 2.5, 3.0), Vec3(6.5, 1.8, 5.0), 40),
            Shot("up", Vec3(12.0, 2.5, 3.0), Vec3(6.5, 1.8, 5.0), 40),
            Shot("crank", Vec3(10.0, 2.6, 10.5), Vec3(6.5, 1.2, 7.0), 15),
            Shot("behind", Vec3(1.0, 3.5, 1.0), Vec3(6.5, 1.5, 5.0), 15)
        )
    ) {
        floor(13, 13)

        for (y in 2..5) {
            level.setBlockAndUpdate(position(6, -y, 4), Eln2Petroleum.OIL_BEARING_ROCK.get().defaultBlockState())
        }

        bigBlock(6, 7, Eln2Petroleum.PUMPJACK_BLOCK_ITEM.get())

        val pumpjack = level.getBlockEntity(position(6, 0, 7)) as PumpjackBlockEntity

        pumpjack.casings.insertItem(0, ItemStack(Eln2Petroleum.WELL_CASING.item.get(), 32), false)
        pumpjack.gasTank.mergeStack(FractionalFluidStack(Eln2ForgeFluids.METHANE.get(), 4000.0), false)

        val flywheel = part(5, 7, Eln2Kinetic.IRON_FLYWHEEL_PART, FacingDirection.EAST)
        val flywheelCell = flywheel.cellAs<FlywheelCell>()

        return@Scene {
            flywheelCell.graph.runSuspended {
                flywheelCell.kinetic.node.angularVelocity = 45.0
            }
        }
    }

    private val DIESEL_ENGINE = Scene(
        "diesel_engine",
        listOf(
            Shot("overview", Vec3(10.0, 3.2, 9.5), Vec3(5.5, 0.8, 5.0), 120),
            Shot("exhaust", Vec3(2.0, 2.8, 3.0), Vec3(5.5, 1.2, 4.8), 20),
            Shot("shaft", Vec3(3.0, 2.2, 9.5), Vec3(5.5, 0.6, 6.5), 20),
            Shot("behind", Vec3(8.5, 2.6, 0.5), Vec3(5.5, 0.8, 4.5), 20)
        )
    ) {
        floor(12, 12)

        bigBlock(5, 6, Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get())

        val engine = level.getBlockEntity(position(5, 0, 6)) as DieselEngineBlockEntity

        engine.tank.fill(FluidStack(Eln2ForgeFluids.DIESEL.get(), 1000), IFluidHandler.FluidAction.EXECUTE)

        part(4, 6, Eln2Wires.THERMAL_RADIATOR_PART)
        part(5, 7, JOINT)

        val flywheel = part(5, 8, Eln2Kinetic.IRON_FLYWHEEL_PART)
        val flywheelNode = flywheel.cellAs<FlywheelCell>().kinetic.node

        engine.cell.graph.runSuspended {
            engine.cell.kinetic.node.angularVelocity = 60.0
            flywheelNode.angularVelocity = -60.0
            flywheelNode.coulombFriction = 350.0
        }

        return@Scene null
    }

    private val GAS_TURBINE = Scene(
        "gas_turbine",
        listOf(
            Shot("overview", Vec3(11.6, 3.6, 11.0), Vec3(7.2, 1.1, 6.2), 160),
            Shot("inlet", Vec3(10.2, 2.4, 1.6), Vec3(8.5, 1.1, 5.0), 10),
            Shot("flame", Vec3(10.4, 1.7, 5.2), Vec3(8.9, 1.2, 5.6), 5),
            Shot("stack", Vec3(9.8, 3.6, 8.6), Vec3(8.5, 1.8, 6.4), 5),
            Shot("exchanger", Vec3(6.9, 1.5, 9.6), Vec3(8.0, 0.4, 7.2), 5),
            Shot("shaft", Vec3(9.6, 1.4, 10.0), Vec3(8.5, 0.7, 8.0), 5)
        )
    ) {
        floor(14, 14)

        bigBlock(8, 7, Eln2Petroleum.GAS_TURBINE_BLOCK_ITEM.get())
        bigBlock(6, 7, Eln2SteamTurbine.PRESSURE_BOILER_BLOCK_ITEM.get())

        val turbine = level.getBlockEntity(position(8, 0, 7)) as GasTurbineBlockEntity

        turbine.tank.fill(FluidStack(Eln2ForgeFluids.KEROSENE.get(), 1000), IFluidHandler.FluidAction.EXECUTE)

        part(8, 8, JOINT)

        val flywheel = part(8, 9, Eln2Kinetic.IRON_FLYWHEEL_PART)

        turbine.cell.graph.runSuspended {
            turbine.cell.kinetic.node.angularVelocity = 120.0
            flywheel.cellAs<FlywheelCell>().kinetic.node.angularVelocity = -120.0
        }

        return@Scene null
    }

    private val ALTERNATOR = Scene(
        "alternator",
        listOf(
            Shot("overview", Vec3(9.5, 3.0, 10.5), Vec3(5.5, 0.6, 6.5), 100),
            Shot("panel", Vec3(6.6, 1.6, 9.6), Vec3(5.4, 0.5, 7.5), 20),
            Shot("fan", Vec3(3.2, 1.8, 5.6), Vec3(5.5, 0.5, 7.4), 20)
        )
    ) {
        floor(12, 12)

        bigBlock(5, 5, Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get())

        val engine = level.getBlockEntity(position(5, 0, 5)) as DieselEngineBlockEntity

        engine.tank.fill(FluidStack(Eln2ForgeFluids.DIESEL.get(), 1000), IFluidHandler.FluidAction.EXECUTE)
        part(5, 6, JOINT)

        val alternator = part(5, 7, Eln2Kinetic.ALTERNATOR_PART)

        part(4, 7, WIRE)
        part(3, 7, WIRE)
        part(6, 7, WIRE)
        part(7, 7, Eln2BasicComponents.GROUND_PART)
        part(5, 8, Eln2Wires.SIGNAL_WIRE.part)
        part(5, 9, Eln2Wires.SIGNAL_WIRE.part)

        engine.cell.graph.runSuspended {
            engine.cell.kinetic.node.angularVelocity = 90.0
            alternator.cellAs<AlternatorCell>().kinetic.node.angularVelocity = 90.0
        }

        return@Scene null
    }

    private val MINING_RIG = Scene(
        "mining_rig",
        listOf(
            Shot("overview", Vec3(8.6, 2.6, 9.6), Vec3(5.5, 1.3, 5.5), 60),
            Shot("behind", Vec3(3.4, 2.4, 2.2), Vec3(5.5, 1.3, 5.5), 30),
            Shot("raised", Vec3(7.8, 2.0, 8.0), Vec3(5.5, 1.5, 5.5), 30)
        )
    ) {
        floor(12, 12)

        level.setBlockAndUpdate(position(5, -1, 5), Blocks.DEEPSLATE.defaultBlockState())
        level.setBlockAndUpdate(position(5, 0, 4), Blocks.CHEST.defaultBlockState())
        bigBlock(5, 5, Eln2Processing.MINING_RIG_BLOCK_ITEM.get())

        val rig = level.getBlockEntity(position(5, 0, 5)) as MiningRigBlockEntity

        rig.casings.insertItem(0, ItemStack(Eln2Petroleum.WELL_CASING.item.get(), 32), false)

        val source = part(3, 5, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

        part(4, 5, WIRE)
        part(6, 5, WIRE)
        part(7, 5, Eln2BasicComponents.GROUND_PART)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0
        }

        return@Scene null
    }

    private val CENTRIFUGAL_PUMP = Scene(
        "centrifugal_pump",
        listOf(
            Shot("overview", Vec3(9.6, 3.2, 9.4), Vec3(5.5, 0.8, 5.5), 60),
            Shot("shaft", Vec3(2.6, 3.4, 2.6), Vec3(5.5, 1.6, 5.2), 20)
        )
    ) {
        floor(12, 12)

        for (x in 4..7) {
            for (z in 4..7) {
                level.setBlockAndUpdate(position(x, -1, z), Blocks.WATER.defaultBlockState())
            }
        }

        val pumpPosition = position(5, 2, 5)
        val state = Eln2Kinetic.CENTRIFUGAL_PUMP_BLOCK.block.get().defaultBlockState()

        level.setBlockAndUpdate(pumpPosition, state)
        state.block.setPlacedBy(level, pumpPosition, state, null, ItemStack.EMPTY)

        level.setBlockAndUpdate(position(5, 1, 4), Blocks.OAK_PLANKS.defaultBlockState())
        level.setBlockAndUpdate(position(5, 1, 3), Blocks.OAK_PLANKS.defaultBlockState())

        val flywheel = part(5, 4, Eln2Kinetic.IRON_FLYWHEEL_PART, y = 2)

        for (z in 6..8) {
            level.setBlockAndUpdate(position(5, 2, z), Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get().defaultBlockState())
        }

        val flywheelCell = flywheel.cellAs<FlywheelCell>()

        return@Scene {
            flywheelCell.graph.runSuspended {
                flywheelCell.kinetic.node.angularVelocity = 45.0
            }
        }
    }

    private val FUEL_BURNER = Scene(
        "fuel_burner",
        listOf(
            Shot("overview", Vec3(7.5, 2.4, 8.5), Vec3(5.2, 0.5, 5.5), 80),
            Shot("behind", Vec3(3.0, 2.2, 3.0), Vec3(5.2, 0.5, 5.5), 20)
        )
    ) {
        floor(12, 12)
        fueledBurner(5, 5)
        cellBlock(3, 5, Eln2HeatGenerators.FUEL_BURNER_BLOCK.block.get())
        cellBlock(6, 5, Eln2Processing.INSULATED_DISTILLATION_MODULE_BLOCK.block.get())

        listOf(5, 3).forEach { x ->
            val basicBurner = cellBlock(x, 7, Eln2HeatGenerators.BASIC_FUEL_BURNER_BLOCK.block.get())
                as BasicFuelBurnerBlockEntity

            if (x == 5) {
                basicBurner.tank.fill(
                    FluidStack(Eln2ForgeFluids.COKE_GAS.get(), 4000), IFluidHandler.FluidAction.EXECUTE
                )
            }
        }

        return@Scene null
    }

    private val HEATERS_AND_BRAKE = Scene(
        "heaters_and_brake",
        listOf(
            Shot("overview", Vec3(6.5, 6.0, 13.5), Vec3(6.5, 0.0, 6.0), 100),
            Shot("rheostat", Vec3(4.6, 1.7, 6.2), Vec3(3.5, 0.4, 4.5), 10),
            Shot("heaters", Vec3(8.2, 2.0, 7.0), Vec3(7.5, 0.4, 4.5), 10),
            Shot("behind", Vec3(5.0, 2.4, 1.8), Vec3(6.5, 0.4, 4.5), 10),
            Shot("brake", Vec3(12.6, 1.7, 9.0), Vec3(10.4, 0.4, 7.2), 10),
            Shot("breakers", Vec3(3.9, 1.6, 10.6), Vec3(3.6, 0.2, 8.5), 10),
            Shot("valves", Vec3(8.4, 1.7, 10.6), Vec3(7.0, 0.3, 8.4), 10)
        )
    ) {
        floor(14, 14)

        val rheostat = cellBlock(3, 4, Eln2HeatGenerators.RHEOSTAT_BLOCK.block.get()) as ResistanceHeaterBlockEntity
        val coil = cellBlock(6, 4, Eln2HeatGenerators.RESISTANCE_HEATER_BLOCK.block.get())
            as ResistanceHeaterBlockEntity
        val heater = cellBlock(8, 4, Eln2HeatGenerators.ELECTRIC_HEATER_BLOCK.block.get())
            as ThermostatHeaterBlockEntity

        listOf(2, 4, 5, 7, 9).forEach { part(it, 4, WIRE) }
        part(3, 3, Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part)
        part(3, 2, Eln2Wires.THERMAL_RADIATOR_PART)

        listOf(rheostat.cell.thermal, coil.cell.thermal, heater.cell.thermal).forEach {
            it.cell.graph.runSuspended {
                it.thermalBody.temperature = Quantity(760.0, KELVIN)
            }
        }

        coil.cell.graph.runSuspended {
            coil.cell.thermal.thermalBody.temperature = Quantity(1000.0, KELVIN)
        }

        part(10, 6, Eln2Kinetic.IRON_FLYWHEEL_PART)

        val brake = part(10, 7, Eln2Kinetic.SHAFT_BRAKE_PART)

        part(11, 7, Eln2Wires.SIGNAL_WIRE.part)
        part(9, 7, Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part)
        brake.cellAs<ShaftBrakeCell>().isApplied = true

        listOf(CircuitBreakerState.Off, CircuitBreakerState.On, CircuitBreakerState.Tripped)
            .forEachIndexed { index, state ->
                val breaker = part(2 + index, 8, Eln2BasicComponents.CIRCUIT_BREAKER_PART)

                part(2 + index, 7, WIRE)
                breaker.cellAs<CircuitBreakerCell>().requestState(state)
            }

        listOf(false, true).forEachIndexed { index, isOpen ->
            val valve = part(6 + index, 8, Eln2Wires.HEAT_VALVE_PART)

            part(6 + index, 7, Eln2Wires.STANDARD_UNINSULATED_COPPER_THERMAL_WIRE.part)
            valve.cellAs<HeatValveCell>().isNormallyOpen = isOpen
        }

        return@Scene null
    }

    private val INSTRUMENTS = Scene(
        "instruments",
        listOf(
            Shot("overview", Vec3(5.5, 4.2, 11.8), Vec3(5.2, 0.2, 6.0), 120),
            Shot("pyrometer", Vec3(4.6, 1.8, 7.4), Vec3(3.6, 0.2, 5.2), 20),
            Shot("tachometer", Vec3(9.9, 2.3, 8.2), Vec3(8.5, 0.6, 6.0), 20),
            Shot("receiver", Vec3(6.3, 1.9, 11.4), Vec3(6.0, 0.1, 9.3), 20),
            Shot("signal_capacitor", Vec3(8.9, 1.3, 3.9), Vec3(8.5, 0.15, 2.5), 20),
            Shot("signal_relay", Vec3(2.4, 1.2, 7.5), Vec3(1.5, 0.1, 8.5), 20)
        )
    ) {
        floor(12, 12)

        fueledBurner(3, 3)
        part(3, 5, Eln2Signal.PYROMETER_PART)
        part(3, 6, Eln2Wires.SIGNAL_WIRE.part)
        part(4, 6, Eln2Signal.REDSTONE_EMITTER_PART, FacingDirection.EAST)
        level.setBlockAndUpdate(position(5, 0, 6), Blocks.REDSTONE_LAMP.defaultBlockState())

        poweredMotor(8, 7, 20.0)
        part(8, 6, Eln2Signal.TACHOMETER_PART)
        part(8, 5, JOINT)

        for (x in 7..9) {
            level.setBlockAndUpdate(position(x, 0, 9), Blocks.REDSTONE_WIRE.defaultBlockState())
        }

        level.setBlockAndUpdate(position(10, 0, 9), Blocks.REDSTONE_BLOCK.defaultBlockState())
        part(6, 9, Eln2Signal.REDSTONE_RECEIVER_PART, FacingDirection.WEST)
        part(5, 9, Eln2Wires.SIGNAL_WIRE.part)
        part(4, 9, Eln2Signal.REDSTONE_EMITTER_PART, FacingDirection.WEST)
        level.setBlockAndUpdate(position(3, 0, 9), Blocks.REDSTONE_LAMP.defaultBlockState())

        part(6, 2, Eln2Signal.SIGNAL_REFERENCE_PART).cellAs<SignalReferenceCell>().value = 75.0
        part(7, 2, Eln2Wires.SIGNAL_WIRE.part)
        part(8, 2, Eln2Signal.SIGNAL_CAPACITOR_PART)
        part(9, 2, Eln2Wires.SIGNAL_WIRE.part)
        part(10, 2, Eln2Signal.NIXIE_DISPLAY_PART)

        part(1, 8, Eln2Signal.SIGNAL_RELAY_PART)
        part(0, 8, Eln2Signal.SIGNAL_REFERENCE_PART).cellAs<SignalReferenceCell>().value = 20.0
        part(2, 8, Eln2Signal.SIGNAL_REFERENCE_PART).cellAs<SignalReferenceCell>().value = 90.0
        part(1, 9, Eln2Signal.SIGNAL_REFERENCE_PART).cellAs<SignalReferenceCell>().value = 75.0
        part(1, 7, Eln2Wires.SIGNAL_WIRE.part)

        return@Scene null
    }

    private val SIGNAL_DEVICES = Scene(
        "signal_devices",
        listOf(
            Shot("overview", Vec3(5.0, 2.4, 6.4), Vec3(5.0, 0.0, 2.9), 40),
            Shot("opamp", Vec3(2.5, 0.95, 3.5), Vec3(2.5, 0.1, 2.5), 20),
            Shot("reference", Vec3(1.5, 0.95, 3.5), Vec3(1.5, 0.1, 2.5), 10),
            Shot("clamper", Vec3(5.5, 0.95, 3.5), Vec3(5.5, 0.1, 2.5), 10),
            Shot("pid", Vec3(8.5, 0.95, 3.5), Vec3(8.5, 0.1, 2.5), 10),
            Shot("cables", Vec3(4.4, 1.3, 7.6), Vec3(4.4, 0.1, 5.5), 10),
            Shot("items", Vec3(5.0, 2.4, 6.4), Vec3(5.0, 0.0, 2.9), 10) { minecraft ->
                val player = checkNotNull(minecraft.player)

                minecraft.setScreen(InventoryScreen(player))
            }
        )
    ) {
        floor(11, 9)

        part(2, 2, Eln2Signal.SIGNAL_OPAMP_PART).cellAs<SignalOpAmpCell>().gain = 0.8
        part(1, 2, Eln2Signal.SIGNAL_REFERENCE_PART).cellAs<SignalReferenceCell>().value = 20.0
        part(3, 2, Eln2Signal.SIGNAL_REFERENCE_PART).cellAs<SignalReferenceCell>().value = 30.0
        part(2, 1, Eln2Wires.SIGNAL_WIRE.part)

        part(5, 2, Eln2Signal.SIGNAL_CLAMPER_PART).cellAs<SignalClamperCell>().clampMax = 40.0
        part(5, 1, Eln2Wires.SIGNAL_WIRE.part)
        part(5, 3, Eln2Wires.SIGNAL_WIRE.part)

        part(8, 2, Eln2Signal.SIGNAL_PID_PART).cellAs<SignalPidCell>().kP = 1.0
        part(7, 2, Eln2Wires.SIGNAL_WIRE.part)
        part(9, 2, Eln2Wires.SIGNAL_WIRE.part)
        part(8, 1, Eln2Wires.SIGNAL_WIRE.part)

        val reference = part(3, 5, Eln2Signal.SIGNAL_REFERENCE_PART) as GridCellPart<*>
        val opAmp = part(5, 5, Eln2Signal.SIGNAL_OPAMP_PART) as GridCellPart<*>

        connectSignalTerminals(level, reference, 0, opAmp, 0)

        listOf(
            Eln2Signal.SIGNAL_OPAMP_PART, Eln2Signal.SIGNAL_REFERENCE_PART, Eln2Signal.SIGNAL_CLAMPER_PART,
            Eln2Signal.SIGNAL_PID_PART, Eln2Signal.SIGNAL_RELAY_PART, Eln2Signal.SIGNAL_CAPACITOR_PART
        ).forEachIndexed { slot, item -> player.inventory.setItem(slot, ItemStack(item.item.get())) }

        return@Scene null
    }

    private val TESLA_COIL = Scene(
        "tesla_coil",
        listOf(
            Shot("overview", Vec3(9.0, 3.4, 11.6), Vec3(6.6, 1.1, 5.0), 100),
            Shot("strike", Vec3(5.6, 2.4, 9.8), Vec3(6.6, 1.4, 4.6), 13),
            Shot("machine", Vec3(6.6, 2.0, 8.2), Vec3(5.5, 1.3, 5.5), 11),
            Shot("arc", Vec3(4.2, 2.4, 7.6), Vec3(5.4, 2.4, 5.4), 13)
        )
    ) {
        floor(12, 12)
        level.server.setDifficulty(Difficulty.NORMAL, true)

        bigBlock(5, 5, Eln2PowerDevices.TESLA_COIL_BLOCK_ITEM.get())

        val coil = level.getBlockEntity(position(5, 0, 5)) as TeslaCoilBlockEntity

        part(4, 5, WIRE)
        part(6, 5, WIRE)

        val husks = listOf(Pair(9.5, 4.5), Pair(10.5, 2.5), Pair(2.5, 1.5)).map { (x, z) ->
            EntityType.HUSK.create(level)!!.also {
                val corner = Vec3.atLowerCornerOf(position(0, 0, 0))

                it.moveTo(corner.x + x, corner.y, corner.z + z, 90.0f, 0.0f)
                it.isNoAi = true
                it.setPersistenceRequired()
                level.addFreshEntity(it)
            }
        }

        var ticks = 0

        return@Scene {
            husks.forEach { it.health = it.maxHealth }

            coil.cell.graph.runSuspended {
                coil.cell.store(1e6)
            }

            if (ticks++ % 6 == 0) {
                coil.strike(husks[if (ticks % 12 < 6) 0 else 2])
            }
        }
    }

    private val TESLA_COIL_ROD = Scene(
        "tesla_coil_rod",
        listOf(
            Shot("overview", Vec3(10.6, 3.2, 11.4), Vec3(7.4, 1.8, 5.0), 100),
            Shot("tip", Vec3(9.4, 3.4, 8.6), Vec3(8.6, 2.6, 5.4), 13)
        )
    ) {
        floor(14, 12)

        bigBlock(5, 5, Eln2PowerDevices.TESLA_COIL_BLOCK_ITEM.get())
        level.setBlockAndUpdate(position(9, 0, 5), Blocks.CUT_COPPER.defaultBlockState())
        level.setBlockAndUpdate(position(9, 1, 5), Blocks.REDSTONE_LAMP.defaultBlockState())
        level.setBlockAndUpdate(position(9, 2, 5), Blocks.LIGHTNING_ROD.defaultBlockState())

        val coil = level.getBlockEntity(position(5, 0, 5)) as TeslaCoilBlockEntity
        var ticks = 0

        return@Scene {
            if (ticks++ % 6 == 0) {
                coil.strike(position(9, 2, 5))
            }
        }
    }

    private val TRANSPORTER = Scene(
        "transporter",
        listOf(
            Shot("ready", Vec3(8.6, 3.6, 11.6), Vec3(5.5, 1.2, 5.0), 100),
            Shot("console", Vec3(6.6, 2.2, 8.9), Vec3(5.4, 0.8, 7.0), 15),
            Shot("energizing", Vec3(9.6, 3.0, 9.6), Vec3(5.5, 1.3, 5.2), 75),
            Shot("inside", Vec3(5.5, 2.2, 5.5), Vec3(5.5, 1.8, 9.0), 10),
            Shot("release", Vec3(9.6, 3.0, 9.6), Vec3(5.5, 1.3, 5.2), 14)
        )
    ) {
        floor(12, 12)
        level.server.setDifficulty(Difficulty.NORMAL, true)

        bigBlock(5, 7, Eln2PowerDevices.TRANSPORTER_BLOCK_ITEM.get())
        bigBlock(20, 7, Eln2PowerDevices.TRANSPORTER_BLOCK_ITEM.get())

        val origin = level.getBlockEntity(position(5, 0, 7)) as TransporterBlockEntity
        val receiver = level.getBlockEntity(position(20, 0, 7)) as TransporterBlockEntity
        val villager = EntityType.VILLAGER.create(level)!!
        val pad = origin.padCenter

        villager.moveTo(pad.x + 0.4, pad.y + 0.5, pad.z, 0.0f, 0.0f)
        villager.isNoAi = true
        level.addFreshEntity(villager)
        origin.selectDestination(TransporterDestination(receiver.address, null))
        part(5, 8, Eln2Wires.SIGNAL_WIRE.part)
        part(4, 7, WIRE)
        part(6, 7, WIRE)

        var ticks = 0

        return@Scene {
            listOf(origin, receiver).forEach {
                it.cell.graph.runSuspended { it.cell.store(1e9) }
            }

            if (ticks++ == 185) {
                origin.activate()
            }
        }
    }

    private fun showAdvancements(minecraft: Minecraft, scrollX: Double, scrollY: Double) {
        val currentScreen = minecraft.screen
        val advancements = minecraft.player!!.connection.advancements
        val root = advancements.advancements.get(resource("$ADVANCEMENT_FOLDER/root"))

        if (currentScreen is AdvancementsScreen) {
            advancements.setSelectedTab(root, true)

            repeat(2) {
                currentScreen.mouseDragged(0.0, 0.0, 0, scrollX, scrollY)
            }

            return
        }

        minecraft.setScreen(AdvancementsScreen(advancements))
        advancements.setSelectedTab(root, true)
    }

    @Volatile
    private var isDriving = false

    private fun drive(minecraft: Minecraft, camera: CameraType) {
        isDriving = true
        minecraft.options.cameraType = camera
        minecraft.options.keyUp.isDown = true
    }

    private fun stopDriving(minecraft: Minecraft) {
        val vehicle = checkNotNull(minecraft.player!!.vehicle) {
            "The player is not driving"
        }

        LOG.info("SHOWCASE BUGGY client at ${vehicle.position()}, speed ${(vehicle as CarEntity).speed}")

        check(vehicle.z > BUGGY_MIN_DISTANCE) {
            "The buggy only drove to ${vehicle.position()}"
        }

        check(!minecraft.options.keyLeft.isDown || vehicle.yRot < -10.0f) {
            "The buggy did not turn left, it faces ${vehicle.yRot} degrees"
        }

        isDriving = false
        minecraft.options.cameraType = CameraType.FIRST_PERSON
        minecraft.options.keyUp.isDown = false
        minecraft.options.keyLeft.isDown = false
    }

    private const val BUGGY_MIN_DISTANCE = 25.0

    private val BUGGY = Scene(
        "buggy",
        listOf(
            Shot("front", Vec3(9.4, 2.2, 12.2), Vec3(5.4, 0.7, 5.6), 60),
            Shot("behind", Vec3(3.2, 2.6, 0.2), Vec3(6.4, 0.7, 5.2), 20),
            Shot("driving", Vec3(4.0, 4.6, -4.0), Vec3(4.0, 3.0, 4.0), 40) {
                drive(it, CameraType.THIRD_PERSON_BACK)
            },
            Shot("cockpit", Vec3(4.0, 3.0, -4.0), Vec3(4.0, 2.6, 4.0), 40) {
                drive(it, CameraType.FIRST_PERSON)
            },
            Shot("turning", Vec3(4.0, 4.6, -4.0), Vec3(4.0, 3.0, 4.0), 18) {
                drive(it, CameraType.THIRD_PERSON_BACK)
                it.options.keyLeft.isDown = true
            },
            Shot("parked", Vec3(11.0, 2.0, 8.0), Vec3(7.5, 0.8, 5.0), 30, ::stopDriving)
        )
    ) {
        buildRoad()
    }

    private val BUGGY_NIGHT = Scene(
        "buggy_night",
        listOf(
            Shot("driving", Vec3(4.0, 4.6, -4.0), Vec3(4.0, 3.0, 4.0), 50) {
                drive(it, CameraType.THIRD_PERSON_BACK)
            },
            Shot("cockpit", Vec3(4.0, 3.0, -4.0), Vec3(4.0, 2.6, 4.0), 40) {
                drive(it, CameraType.FIRST_PERSON)
            },
            Shot("parked", Vec3(11.0, 2.0, 8.0), Vec3(7.5, 0.8, 5.0), 30, ::stopDriving)
        )
    ) {
        level.dayTime = 18000L

        for (z in 10..150 step 10) {
            level.setBlockAndUpdate(position(-1, 0, z), Blocks.OAK_FENCE.defaultBlockState())
            level.setBlockAndUpdate(position(12, 0, z), Blocks.OAK_FENCE.defaultBlockState())
        }

        buildRoad()
    }

    private fun checkView(minecraft: Minecraft, check: (VehiclePose, Float) -> Boolean) {
        val player = minecraft.player!!
        val pose = (player.vehicle as CarEntity).poseAt(1.0f)

        LOG.info("SHOWCASE BUGGY at ${player.position()} leans $pose, the driver looks ${player.xRot} degrees down")

        check(check(pose, player.xRot)) {
            "The view of the driver does not follow the buggy"
        }
    }

    private val BUGGY_HILL = Scene(
        "buggy_hill",
        listOf(
            Shot("cockpit", Vec3(4.0, 3.0, -4.0), Vec3(4.0, 3.0, 4.0), 60) {
                drive(it, CameraType.FIRST_PERSON)
                DrivingViewRecorder.start()
            },
            Shot("climbing", Vec3(4.0, 4.6, -4.0), Vec3(4.0, 3.0, 4.0), 20) {
                checkView(it) { pose, view -> pose.pitch > 0.2 && view < -10.0f }
                DrivingViewRecorder.finish("buggy_hill")
                drive(it, CameraType.THIRD_PERSON_BACK)
            },
            Shot("parked", Vec3(11.0, 2.0, 8.0), Vec3(7.5, 0.8, 5.0), 30, ::stopDriving)
        )
    ) {
        val update = buildRoad()

        for (z in 11..90) {
            val steps = z - 10

            for (x in 0..11) {
                for (y in 0 until steps / 2) {
                    level.setBlockAndUpdate(position(x, y, z), Blocks.STONE.defaultBlockState())
                }

                if (steps % 2 == 1) {
                    level.setBlockAndUpdate(position(x, steps / 2, z), Blocks.SMOOTH_STONE_SLAB.defaultBlockState())
                }
            }
        }

        update
    }

    private val BUGGY_BANK = Scene(
        "buggy_bank",
        listOf(
            Shot("cockpit", Vec3(4.0, 3.0, -4.0), Vec3(4.0, 3.0, 4.0), 60) {
                drive(it, CameraType.FIRST_PERSON)
                DrivingViewRecorder.start()
            },
            Shot("driving", Vec3(4.0, 4.6, -4.0), Vec3(4.0, 3.0, 4.0), 20) {
                checkView(it) { pose, _ -> pose.roll > 0.15 }
                DrivingViewRecorder.finish("buggy_bank")
                drive(it, CameraType.THIRD_PERSON_BACK)
            },
            Shot("parked", Vec3(11.0, 2.0, 8.0), Vec3(7.5, 0.8, 5.0), 30, ::stopDriving)
        )
    ) {
        val update = buildRoad()

        for (z in 9..160) {
            level.setBlockAndUpdate(position(4, 0, z), Blocks.SMOOTH_STONE_SLAB.defaultBlockState())
        }

        update
    }

    @Volatile
    private var isTravelling = false

    private val FLASHLIGHT = Scene(
        "flashlight",
        listOf(
            Shot("before", Vec3(6.0, 1.62, 11.0), Vec3(6.0, 1.0, 2.0), 80),
            Shot("after", Vec3(6.0, 1.62, 11.0), Vec3(6.0, 1.0, 2.0), 260) {
                isTravelling = true
            }
        )
    ) {
        floor(12, 12)

        for (x in 2..10 step 4) {
            level.setBlockAndUpdate(position(x, 0, 2), Blocks.STONE_BRICKS.defaultBlockState())
            level.setBlockAndUpdate(position(x, 1, 2), Blocks.CHISELED_STONE_BRICKS.defaultBlockState())
        }

        level.dayTime = 18000L
        player.setGameMode(GameType.CREATIVE)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Tools.FLASHLIGHT.get()))
        player.inventory.setItem(10, Eln2InventoryPower.LEAD_ACID_POWER_CELL.get().createStack())

        val start = Vec3.atLowerCornerOf(position(0, 0, 0)).add(6.0, 0.0, 11.0)
        var travelTicks = 0

        return@Scene {
            if (isTravelling) {
                travelTicks++

                if (travelTicks == 5) {
                    player.teleportTo(checkNotNull(level.server.getLevel(Level.NETHER)), 0.5, 100.0, 0.5, 0.0f, 0.0f)
                }

                if (travelTicks == 100) {
                    player.teleportTo(level, start.x, start.y, start.z, 180.0f, 5.0f)
                }
            }
        }
    }

    @Volatile
    private var heldTool = 0

    private fun toolShot(name: String, tool: Int, camera: CameraType) =
        Shot(name, Vec3(4.5, 1.62, 6.0), Vec3(4.5, 1.3, 2.0), 25) {
            showShooter(it, camera, camera != CameraType.FIRST_PERSON)
            heldTool = tool
        }

    private val HAND_TOOLS = Scene(
        "hand_tools",
        listOf(
            toolShot("drill_first_person", 0, CameraType.FIRST_PERSON),
            toolShot("drill_third_person", 0, CameraType.THIRD_PERSON_FRONT),
            toolShot("flashlight_first_person", 1, CameraType.FIRST_PERSON),
            toolShot("flashlight_third_person", 1, CameraType.THIRD_PERSON_FRONT),
            toolShot("relay_first_person", 2, CameraType.FIRST_PERSON),
            toolShot("relay_third_person", 2, CameraType.THIRD_PERSON_FRONT),
            toolShot("anchor_first_person", 3, CameraType.FIRST_PERSON),
            toolShot("coke_oven_first_person", 4, CameraType.FIRST_PERSON)
        )
    ) {
        floor(9, 9)
        player.setGameMode(GameType.CREATIVE)

        return@Scene {
            val name = listOf("drill", "flashlight", "relay", "micro_grid_anchor", "coke_oven")[heldTool]
            val item = checkNotNull(ForgeRegistries.ITEMS.getValue(resource(name)))

            if (!player.mainHandItem.`is`(item)) {
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(item))
            }
        }
    }

    private val GRID_POLE = Scene(
        "grid_pole",
        listOf(
            Shot("whole", Vec3(6.6, 3.2, 8.2), Vec3(3.5, 1.4, 3.5), 40) {
                showShooter(it, CameraType.FIRST_PERSON, true)
            },
            Shot("clamp", Vec3(4.9, 3.3, 5.3), Vec3(3.5, 2.5, 3.5), 20)
        )
    ) {
        floor(8, 8)
        bigBlock(3, 3, checkNotNull(ForgeRegistries.ITEMS.getValue(resource("grid_pass_pole"))))

        return@Scene null
    }

    private val POWER_POLES = Scene(
        "power_poles",
        listOf(
            Shot("line", Vec3(20.0, 7.0, 40.0), Vec3(20.0, 5.0, 8.0), 60),
            Shot("tower", Vec3(4.0, 3.0, 19.0), Vec3(8.0, 7.0, 8.0), 20),
            Shot("tower_foot", Vec3(8.5, 1.7, 13.0), Vec3(8.5, 1.8, 8.5), 20),
            Shot("double_pole", Vec3(33.0, 2.0, 21.0), Vec3(36.5, 3.4, 14.5), 20),
            Shot("corner", Vec3(43.0, 13.0, 0.0), Vec3(34.0, 6.0, 10.0), 20)
        )
    ) {
        floor(42, 32)
        bigBlock(8, 8, Eln2Grid.LATTICE_TOWER_BLOCK_ITEM.get(), yaw = 90.0f)
        bigBlock(34, 8, Eln2Grid.LATTICE_TOWER_BLOCK_ITEM.get(), yaw = 90.0f)
        bigBlock(36, 16, Eln2Grid.DOUBLE_GRID_POLE_BLOCK_ITEM.get())
        bigBlock(36, 28, Eln2Grid.DOUBLE_GRID_POLE_BLOCK_ITEM.get())
        bigBlock(24, 24, Eln2Grid.GRID_PASS_POLE_BLOCK_ITEM.get())

        fun pole(x: Int, z: Int) = level.getBlockEntity(position(x, 0, z)) as GridPoleBlockEntity

        for (channel in 0..3) {
            connectTerminals(level, pole(8, 8), channel, pole(34, 8), channel)
        }

        for (channel in 0..1) {
            connectTerminals(level, pole(34, 8), channel, pole(36, 16), channel)
            connectTerminals(level, pole(36, 16), channel, pole(36, 28), channel)
        }

        connectTerminals(level, pole(34, 8), 2, pole(24, 24), 0)

        return@Scene null
    }

    private val WALL_CABLES = Scene(
        "wall_cables",
        listOf(
            Shot("room", Vec3(5.5, 3.2, 8.0), Vec3(5.5, 0.8, 1.5), 60),
            Shot("jump", Vec3(4.5, 1.6, 6.2), Vec3(4.5, 0.1, 4.5), 20),
            Shot("wall", Vec3(6.0, 1.8, 3.6), Vec3(8.0, 1.3, 1.0), 20),
            Shot("signal", Vec3(9.5, 1.4, 6.6), Vec3(9.5, 0.1, 5.0), 20)
        )
    ) {
        floor(12, 9)

        for (x in 0..11) {
            for (y in 0..2) {
                level.setBlockAndUpdate(position(x, y, 0), Blocks.STONE_BRICKS.defaultBlockState())
            }
        }

        fun handle(part: Part) = (part as GridCellPart<*>).terminalHandle()
        fun corner(x: Double, y: Double, z: Double, face: Direction) =
            WallPoint(origin.toVector3d() + Vector3d(x, y, z), face)

        val copper = Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get()
        val iron = Eln2Grid.MICRO_GRID_CONNECT_IRON.item.get()
        val signal = Eln2Grid.SIGNAL_GRID_CONNECT.item.get()
        val first = part(1, 4, Eln2Grid.MICRO_GRID_INTERFACE_PART)
        val second = part(8, 4, Eln2Grid.MICRO_GRID_INTERFACE_PART)
        val lower = part(2, 7, Eln2Grid.MICRO_GRID_INTERFACE_PART)
        val upper = part(10, 1, Eln2Grid.MICRO_GRID_INTERFACE_PART, y = 1, face = Direction.SOUTH)

        part(4, 4, Eln2Signal.RELAY_PART)
        layCable(level, copper, handle(first), handle(second))
        layCable(
            level, iron, handle(lower), handle(upper),
            listOf(corner(6.5, 0.0, 7.5, Direction.UP), corner(6.5, 1.5, 1.0, Direction.SOUTH))
        )

        val source = part(9, 6, Eln2Grid.SIGNAL_GRID_INTERFACE_PART)
        val probe = part(11, 4, Eln2Grid.SIGNAL_GRID_INTERFACE_PART)

        layCable(level, signal, handle(source), handle(probe))

        return@Scene null
    }

    private val WALL_CABLE_PREVIEW = Scene(
        "wall_cable_preview",
        listOf(
            Shot("possible", Vec3(3.8, 2.4, 5.0), Vec3(5.5, 1.3, 1.0), 60),
            Shot("blocked", Vec3(7.6, 2.4, 5.5), Vec3(7.5, 0.0, 2.5), 20)
        )
    ) {
        floor(9, 9)

        for (x in 0..8) {
            for (y in 0..2) {
                level.setBlockAndUpdate(position(x, y, 0), Blocks.STONE_BRICKS.defaultBlockState())
            }
        }

        for (z in 1..8) {
            level.setBlockAndUpdate(position(6, 0, z), Blocks.STONE_BRICK_WALL.defaultBlockState())
        }

        val start = part(2, 2, Eln2Grid.MICRO_GRID_INTERFACE_PART) as GridCellPart<*>
        val stack = ItemStack(Eln2Grid.MICRO_GRID_CONNECT_COPPER.item.get(), 64)
        val corner = WallPoint(origin.toVector3d() + Vector3d(4.5, 0.0, 2.5), Direction.UP)

        GridCableLaying(start.terminalHandle().toNbt(), listOf(corner)).saveTo(stack)
        player.setItemInHand(InteractionHand.MAIN_HAND, stack)

        return@Scene null
    }

    private val TOWER_CULLING = Scene(
        "tower_culling",
        listOf(
            Shot("foot_visible", Vec3(13.0, 4.5, 15.0), Vec3(8.5, 6.5, 8.5), 40),
            Shot("foot_hidden", Vec3(8.5, 4.0, 15.0), Vec3(8.5, 9.5, 8.5), 20),
            Shot("double_pole_foot_hidden", Vec3(24.5, 2.6, 13.0), Vec3(24.5, 5.0, 8.5), 20)
        )
    ) {
        val lastLayerOfSection = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(origin.y)) + 15
        origin = origin.atY(lastLayerOfSection)

        floor(30, 18)
        bigBlock(8, 8, Eln2Grid.LATTICE_TOWER_BLOCK_ITEM.get())
        bigBlock(24, 8, Eln2Grid.DOUBLE_GRID_POLE_BLOCK_ITEM.get())

        return@Scene null
    }

    private val SMALL_DEVICES = Scene(
        "small_devices",
        listOf(
            Shot("engine", Vec3(3.4, 0.8, 5.3), Vec3(2.5, 0.25, 4.5), 40),
            Shot("engine_back", Vec3(1.6, 0.8, 3.7), Vec3(2.5, 0.25, 4.5), 10),
            Shot("wiring", Vec3(7.0, 1.9, 7.2), Vec3(7.0, 0.1, 4.6), 10),
            Shot("lights", Vec3(12.0, 1.7, 7.2), Vec3(12.0, 0.3, 4.6), 10),
            Shot("poles", Vec3(6.0, 3.0, 16.0), Vec3(6.0, 1.7, 9.5), 10),
            Shot("machines", Vec3(12.0, 2.6, 13.0), Vec3(12.0, 0.5, 9.5), 10)
        )
    ) {
        floor(16, 14)
        part(2, 4, Eln2Thermal.ELECTRICAL_HEAT_ENGINE_PART)

        part(5, 4, Eln2Batteries.BATTERY_PART_12V)
        part(6, 4, Eln2Signal.CURRENT_PROBE_PART)
        part(7, 4, Eln2Signal.RELAY_PART)
        part(8, 4, Eln2BasicComponents.SWITCH_PART)
        part(9, 4, Eln2BasicComponents.VOLTAGE_SOURCE_PART)

        part(11, 4, Eln2Lights.LIGHT_PART)
        part(12, 4, Eln2Lights.SMALL_GARDEN_LIGHT)
        part(13, 4, Eln2Lights.TALL_GARDEN_LIGHT)

        bigBlock(4, 9, Eln2Kinetic.BASIC_WIND_TURBINE_BLOCK_ITEM.get())
        bigBlock(7, 9, Eln2Lights.LAMP_POLE_BLOCK_ITEM.get())

        bigBlock(10, 9, Eln2Processing.FURNACE_BLOCK.item.get())
        bigBlock(12, 9, Eln2Processing.EXTRUDER_PRIMITIVE_KINETIC.blockAndItem.item.get())
        bigBlock(14, 9, Eln2Processing.ROLLING_MACHINE_PRIMITIVE_KINETIC.blockAndItem.item.get())

        return@Scene null
    }

    private fun SceneBuilder.buildRoad(): () -> Unit {
        for (x in 0..11) {
            for (z in -6..160) {
                val block = if (x == 6) {
                    Eln2Petroleum.MARKED_ASPHALT.block.get()
                }
                else {
                    Eln2Petroleum.ASPHALT.block.get()
                }

                val state = if (x == 6) {
                    block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_AXIS, Direction.Axis.Z)
                }
                else {
                    block.defaultBlockState()
                }

                level.setBlockAndUpdate(position(x, -1, z), state)
            }
        }

        fun buggy(x: Double, z: Double): CarEntity {
            val buggy = checkNotNull(Eln2Vehicles.BUGGY_ENTITY.get().create(level))
            val position = Vec3.atLowerCornerOf(position(0, 0, 0)).add(x, 0.0, z)

            buggy.moveTo(position.x, position.y, position.z, 0.0f, 0.0f)
            buggy.tank.fill(FluidStack(Eln2ForgeFluids.DIESEL.get(), 1500), IFluidHandler.FluidAction.EXECUTE)
            buggy.setIgnition(true)
            buggy.setHeadlights(true)
            level.addFreshEntity(buggy)

            return buggy
        }

        val driven = buggy(3.5, 5.0)
        val occupied = buggy(8.0, 5.0)

        level.server.setDifficulty(Difficulty.NORMAL, true)

        repeat(2) {
            val husk = checkNotNull(EntityType.HUSK.create(level))

            husk.isNoAi = true
            husk.isSilent = true
            husk.moveTo(occupied.x, occupied.y, occupied.z, 0.0f, 0.0f)
            level.addFreshEntity(husk)
            husk.startRiding(occupied, true)
        }

        var ticks = 0

        return {
            if (isDriving && player.vehicle == null) {
                player.setGameMode(GameType.CREATIVE)
                player.startRiding(driven, true)
            }

            if (!isDriving && player.vehicle != null) {
                player.stopRiding()
                player.setGameMode(GameType.SPECTATOR)
            }

            if (ticks++ % 20 == 0) {
                LOG.info(
                    "SHOWCASE BUGGY server at ${driven.position()}, speed ${driven.speed}, " +
                        "running ${driven.isEngineRunning}, fuel ${driven.tank.fluidAmount} mB and ${!driven.fuelEnergy} J"
                )
            }
        }
    }

    private fun screenShot(name: String, openScreen: (Minecraft) -> Unit) =
        Shot(name, Vec3(2.0, 3.0, 8.0), Vec3(2.0, 0.0, 2.0), 20, openScreen)

    private const val ITEM_SHEETS = 6

    private val ITEMS = Scene(
        "items",
        List(ITEM_SHEETS) { page ->
            screenShot("$page") { minecraft ->
                checkBlockModels(minecraft)

                val pages = CreativeTabRegistry.createEntries()
                    .sortedBy { it.category }
                    .flatMap { it.stacks }
                    .chunked(ItemSheetScreen.COLUMNS * ItemSheetScreen.ROWS)

                check(pages.size <= ITEM_SHEETS) {
                    "There are ${pages.size} pages of items"
                }

                minecraft.setScreen(ItemSheetScreen(pages.getOrNull(page).orEmpty()))
            }
        }
    ) {
        floor(4, 4)
        return@Scene null
    }

    private val CREATIVE_TABS = Scene(
        "creative_tabs",
        ItemCategory.entries.map { category ->
            screenShot(category.id) { minecraft ->
                val player = minecraft.player!!
                val screen = CreativeModeInventoryScreen(player, player.connection.enabledFeatures(), false)

                minecraft.setScreen(screen)

                screen.children().filterIsInstance<Button>().firstOrNull { it.message.string == ">" }?.onPress()

                CreativeModeInventoryScreen::class.java
                    .getDeclaredMethod("selectTab", CreativeModeTab::class.java)
                    .also { it.isAccessible = true }
                    .invoke(screen, checkNotNull(CreativeTabRegistry.CATEGORY_TABS[category]).get())
            }
        }
    ) {
        floor(4, 4)
        player.setGameMode(GameType.CREATIVE)
        return@Scene null
    }

    private val TOOLTIPS = Scene(
        "tooltips",
        listOf(
            Pair(
                "drivetrain",
                listOf(
                    "iron_gearbox_2", "iron_gearbox_4", "friction_clutch", "hand_crank", "alternator",
                    "variable_speed_motor"
                )
            ),
            Pair("petroleum", listOf("diesel_engine", "fuel_burner", "well_casing", "marked_asphalt", "pumpjack")),
            Pair("fuels", listOf("basic_fuel_burner", "fluid_pipe", "coke_gas_bucket")),
            Pair("gear", listOf("coilgun", "miners_helmet", "diving_helmet", "oxygen_tank")),
            Pair("prospecting", listOf("miners_compass", "metal_detector", "voltaic_pile", "lead_acid_power_cell"))
        ).map { (name, items) ->
            screenShot(name) { minecraft ->
                minecraft.setScreen(
                    TooltipScreen(items.map { ItemStack(checkNotNull(ForgeRegistries.ITEMS.getValue(resource(it)))) })
                )
            }
        }
    ) {
        floor(4, 4)

        val missing = TooltipScreen.findMissingTexts()

        check(missing.isEmpty()) {
            "Texts are missing: $missing"
        }

        return@Scene null
    }

    private fun openScrewdriverBox(minecraft: Minecraft): EditBox {
        val defaultLocale = Locale.getDefault(Locale.Category.FORMAT)

        try {
            Locale.setDefault(Locale.Category.FORMAT, Locale.GERMANY)
            ScrewdriverConfigScreen.open()
        }
        finally {
            Locale.setDefault(Locale.Category.FORMAT, defaultLocale)
        }

        return minecraft.screen!!.children().filterIsInstance<EditBox>().single()
    }

    private val SCREWDRIVER_BOX = Scene(
        "screwdriver_box",
        listOf(
            screenShot("stored") { minecraft ->
                val text = openScrewdriverBox(minecraft).value

                check(text == "1.500") {
                    "The stored value is shown as '$text'"
                }
            },
            screenShot("negative") { minecraft ->
                val box = openScrewdriverBox(minecraft)

                box.value = ""
                box.isFocused = true
                "-7.5".forEach { box.charTyped(it, 0) }

                check(box.value == "-7.5") {
                    "Typing a negative number gives '${box.value}'"
                }
            }
        )
    ) {
        floor(4, 4)

        val screwdriver = ItemStack(Eln2Tools.SCREWDRIVER.get())

        ScrewdriverItem.setConfigValue(screwdriver, 1.5)
        player.setItemInHand(InteractionHand.MAIN_HAND, screwdriver)

        return@Scene null
    }

    private val RECIPE_PAGES = Scene(
        "recipe_pages",
        listOf(
            "crushing",
            "rolling",
            "extruding",
            "turning",
            "coking",
            "alloying",
            "crucible",
            "welding",
            "reacting",
            "cracking",
            "gas_treating",
            "crystal_pulling",
            "pumping",
            "gas_extraction",
            "steam_boiling",
            "steam_expanding",
            "arc_smelting",
            "vulcanizing",
            "burning",
            "hydrogen_reduction",
            "electrolysis",
            "vacuum_sealing",
            "phase_change",
            "fractionation",
            "tree_extraction",
            "lead_chamber",
            "air_processing",
            "absorbing",
            "gas_burning",
            "calcining",
            "catalysis",
            "acheson_process",
            "hot_pressing",
            "molten_electrolysis",
            "vacuum_arc_remelting",
            "vacuum_coating",
            "fertilizer",
            "diamond_pressing"
        ).map { name ->
            screenShot(name) {
                ShowcaseJeiPlugin.checkPages()
                ShowcaseJeiPlugin.showPage(name)
            }
        }
    ) {
        floor(4, 4)

        return@Scene null
    }

    private val LANDING_PARTICLES = Scene(
        "landing_particles",
        listOf(Shot("machines", Vec3(6.0, 3.0, 9.5), Vec3(6.0, 0.8, 6.0), 40))
    ) {
        floor(12, 12)

        bigBlock(4, 6, Eln2Kinetic.CENTRIFUGAL_PUMP_BLOCK.item.get())
        bigBlock(8, 6, Eln2ForgeFluids.IRON_TANK.blockAndItem.item.get())

        val positions = listOf(position(4, 0, 6), position(8, 0, 6))

        return@Scene {
            positions.forEach {
                level.sendParticles(
                    BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(it)).setPos(it),
                    it.x + 0.5, it.y + 1.1, it.z + 0.5,
                    20, 0.3, 0.1, 0.3, 0.15
                )
            }
        }
    }

    private var crusherPosition = BlockPos.ZERO
    private var extruderPosition = BlockPos.ZERO
    private var lathePosition = BlockPos.ZERO

    fun useBlock(minecraft: Minecraft, position: BlockPos) {
        val server = minecraft.singleplayerServer!!

        server.execute {
            val level = server.overworld()
            val hit = BlockHitResult(Vec3.atCenterOf(position), Direction.UP, position, false)

            level.getBlockState(position).use(level, server.playerList.players.first(), InteractionHand.MAIN_HAND, hit)
        }
    }

    private val MACHINE_MENUS = Scene(
        "machine_menus",
        listOf(
            Shot("machines", Vec3(6.5, 3.0, 10.0), Vec3(6.5, 0.5, 6.0), 60),
            Shot("lathe_front", Vec3(2.9, 1.9, 8.2), Vec3(2.5, 0.6, 6.5), 60),
            Shot("lathe_top", Vec3(1.7, 2.3, 7.4), Vec3(2.5, 0.7, 6.5), 10),
            Shot("crusher", Vec3(6.5, 3.0, 10.0), Vec3(6.5, 0.5, 6.0), 60) { useBlock(it, crusherPosition) },
            Shot("extruder", Vec3(6.5, 3.0, 10.0), Vec3(6.5, 0.5, 6.0), 20) { useBlock(it, extruderPosition) },
            Shot("lathe", Vec3(6.5, 3.0, 10.0), Vec3(6.5, 0.5, 6.0), 20) { useBlock(it, lathePosition) }
        )
    ) {
        floor(12, 12)

        crusherPosition = position(5, 0, 6)
        extruderPosition = position(9, 0, 6)
        lathePosition = position(2, 0, 6)

        bigBlock(2, 6, Eln2Processing.LATHE_PRIMITIVE_KINETIC.blockAndItem.item.get())
        bigBlock(5, 6, Eln2Processing.CRUSHER_PRIMITIVE_KINETIC.blockAndItem.item.get())
        bigBlock(9, 6, Eln2Processing.EXTRUDER_PRIMITIVE_KINETIC.blockAndItem.item.get())

        fun insert(position: BlockPos, slot: Int, stack: ItemStack) {
            level.getBlockEntity(position)!!
                .getCapability(ForgeCapabilities.ITEM_HANDLER)
                .resolve()
                .get()
                .insertItem(slot, stack, false)
        }

        insert(crusherPosition, INPUT_SLOT, ItemStack(Items.IRON_INGOT, 16))
        insert(extruderPosition, CATALYST_SLOT, ItemStack(Eln2Processing.EXTRUDER_WIRE_DIE.get()))
        insert(extruderPosition, INPUT_SLOT, ItemStack(Eln2Ingredients.HOT_COPPER_INGOT.get(), 16))
        insert(lathePosition, CATALYST_SLOT, ItemStack(Eln2Processing.STEEL_CUTTING_TOOL.get()))
        insert(lathePosition, INPUT_SLOT, ItemStack(Eln2Ingredients.STEEL_INGOT.get(), 16))

        val cranks = listOf(1, 4, 8).map {
            part(it, 6, Eln2Kinetic.HAND_CRANK_PART, FacingDirection.EAST).cellAs<HandCrankCell>()
        }

        return@Scene {
            cranks.forEach { it.push(false) }
        }
    }

    private val ADVANCEMENTS = Scene(
        "advancements",
        listOf(
            Pair("center", 0.0),
            Pair("top", 5000.0),
            Pair("second", -50.0),
            Pair("third", -50.0),
            Pair("fourth", -50.0),
            Pair("fifth", -50.0),
            Pair("sixth", -50.0)
        ).map { (name, scroll) ->
            Shot(name, Vec3(2.0, 3.0, 8.0), Vec3(2.0, 0.0, 2.0), 30) {
                showAdvancements(it, scroll, scroll)
            }
        }
    ) {
        floor(4, 4)

        val advancements = level.server.advancements.allAdvancements.filter {
            it.id.namespace == MODID && it.id.path.startsWith("$ADVANCEMENT_FOLDER/")
        }

        advancements.forEach { advancement ->
            advancement.criteria.keys.forEach {
                player.advancements.award(advancement, it)
            }
        }

        return@Scene null
    }

    private val DEPOSIT = Scene(
        "deposit",
        listOf(
            Shot("seep", Vec3(9.0, 10.0, 12.0), Vec3(0.0, 0.0, 0.0), 160),
            Shot("above", Vec3(1.0, 34.0, 22.0), Vec3(0.0, 0.0, 0.0), 60)
        ),
        usesTerrain = true
    ) {
        val rock = Eln2Petroleum.OIL_BEARING_ROCK.get()
        val seep = Eln2Petroleum.OIL_SEEP.get()
        val rocks = ArrayList<BlockPos>()
        val seeps = ArrayList<BlockPos>()

        for (chunkX in -SEARCH_RADIUS..SEARCH_RADIUS) {
            for (chunkZ in -SEARCH_RADIUS..SEARCH_RADIUS) {
                val chunk = level.getChunk(chunkX, chunkZ)

                chunk.findBlocks({ state: BlockState -> state.`is`(rock) || state.`is`(seep) }) { position, state ->
                    if (state.`is`(rock)) {
                        rocks.add(position.immutable())
                    }
                    else {
                        seeps.add(position.immutable())
                    }
                }
            }
        }

        val chunkCount = (2 * SEARCH_RADIUS + 1) * (2 * SEARCH_RADIUS + 1)
        val remaining = rocks.toHashSet()
        val sizes = ArrayList<Int>()

        while (remaining.isNotEmpty()) {
            val deposit = Reservoir.survey(level, remaining.first())

            sizes.add(deposit.size)
            remaining.removeAll(deposit.toSet())
            remaining.remove(remaining.firstOrNull())
        }

        LOG.info("SHOWCASE DEPOSITS $chunkCount chunks, ${rocks.size} rocks, ${seeps.size} seeps, sizes ${sizes.sortedDescending()}")

        val visible = seeps.filter { level.canSeeSky(it.above()) }

        origin = visible.minByOrNull { it.distSqr(origin) } ?: seeps.firstOrNull() ?: rocks.first()

        return@Scene null
    }

    private const val SEARCH_RADIUS = 11

    private val WATER_WHEEL = Scene(
        "water_wheel",
        listOf(
            Shot("overview", Vec3(13.5, 6.5, 13.0), Vec3(6.5, 2.4, 6.0), 200),
            Shot("wheel", Vec3(8.5, 4.6, 12.0), Vec3(6.0, 2.5, 6.5), 20),
            Shot("shaft", Vec3(9.5, 5.0, 1.5), Vec3(6.5, 2.6, 5.0), 20)
        )
    ) {
        val bricks = Blocks.STONE_BRICKS.defaultBlockState()
        val planks = Blocks.OAK_PLANKS.defaultBlockState()

        floor(14, 14, Blocks.GRASS_BLOCK)

        for (x in 0..11) {
            level.setBlockAndUpdate(position(x, 0, 6), bricks)
            level.setBlockAndUpdate(position(x, 0, 8), bricks)
        }

        for (z in 1..6) {
            for (x in 5..7) {
                for (y in 0..1) {
                    level.setBlockAndUpdate(position(x, y, z), bricks)
                }
            }
        }

        for (x in 8..11) {
            level.setBlockAndUpdate(position(x + 1, 4, 7), planks)
            level.setBlockAndUpdate(position(x + 1, 5, 6), planks)
            level.setBlockAndUpdate(position(x + 1, 5, 8), planks)
        }

        for (y in 0..4) {
            level.setBlockAndUpdate(position(11, y, 7), Blocks.OAK_LOG.defaultBlockState())
        }

        level.setBlockAndUpdate(position(12, 5, 7), planks)
        bigBlock(6, 7, Eln2Kinetic.WATER_WHEEL_BLOCK_ITEM.get(), y = 3)
        part(6, 6, JOINT, y = 2)
        part(6, 5, Eln2Kinetic.IRON_GEARBOX_4.partInfo, y = 2)
        part(6, 4, Eln2Kinetic.IRON_GEARBOX_4.partInfo, y = 2)
        part(6, 3, Eln2Kinetic.IRON_FLYWHEEL_PART, y = 2)

        level.setBlockAndUpdate(position(11, 5, 7), Blocks.WATER.defaultBlockState())

        return@Scene null
    }

    private val BASIC_DC_MOTOR = Scene(
        "basic_dc_motor",
        listOf(
            Shot("back", Vec3(7.3, 1.7, 9.9), Vec3(5.5, 0.4, 8.4), 60),
            Shot("front", Vec3(6.9, 1.4, 6.9), Vec3(5.5, 0.4, 8.3), 20),
            Shot("joints", Vec3(6.4, 1.0, 6.2), Vec3(5.5, 0.45, 6.2), 20),
            Shot("pipes", Vec3(3.3, 1.0, 6.2), Vec3(2.5, 0.45, 6.0), 20)
        )
    ) {
        floor(12, 12)
        poweredMotor(5, 8, 20.0)

        for (z in 5..7) {
            part(5, z, JOINT)
        }

        for (z in 4..8) {
            level.setBlockAndUpdate(position(2, 0, z), Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get().defaultBlockState())
        }

        return@Scene null
    }

    private val INDUSTRIAL_DC_MOTOR = Scene(
        "industrial_dc_motor",
        listOf(
            Shot("overview", Vec3(9.0, 2.8, 10.6), Vec3(5.4, 0.5, 6.6), 100),
            Shot("back", Vec3(7.0, 1.8, 10.0), Vec3(5.5, 0.5, 8.4), 20),
            Shot("front", Vec3(7.4, 1.6, 6.6), Vec3(5.5, 0.5, 8.2), 20)
        )
    ) {
        floor(12, 12)

        val source = part(3, 8, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

        part(4, 8, WIRE)
        part(5, 8, Eln2Kinetic.INDUSTRIAL_DC_MOTOR_PART)
        part(6, 8, WIRE)
        part(7, 8, Eln2BasicComponents.GROUND_PART)
        part(5, 7, JOINT)
        part(5, 6, Eln2Kinetic.STEEL_FLYWHEEL_PART)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0
        }

        cellBlock(8, 5, Eln2ForgeFluids.DRAIN_BLOCK.block.get())

        for (x in 9..10) {
            level.setBlockAndUpdate(position(x, 0, 5), Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get().defaultBlockState())
        }

        return@Scene null
    }

    private val FUEL_LEAK = Scene(
        "fuel_leak",
        listOf(
            Shot("leaking", Vec3(6.6, 1.2, 0.8), Vec3(4.4, 0.2, 3.4), 160),
            Shot("removed", Vec3(6.6, 1.2, 0.8), Vec3(4.4, 0.2, 3.4), 10) { minecraft ->
                val vehicle = minecraft.level!!.entitiesForRendering().filterIsInstance<CarEntity>().single()

                minecraft.singleplayerServer!!.execute {
                    minecraft.singleplayerServer!!.allLevels.forEach { it.getEntity(vehicle.id)?.discard() }
                }
            }
        )
    ) {
        floor(12, 12)

        val buggy = checkNotNull(Eln2Vehicles.BUGGY_ENTITY.get().create(level))
        val position = Vec3.atLowerCornerOf(position(0, 0, 0)).add(4.5, 0.0, 5.0)

        buggy.moveTo(position.x, position.y, position.z, 0.0f, 0.0f)
        buggy.tank.fill(FluidStack(Eln2ForgeFluids.DIESEL.get(), 1500), IFluidHandler.FluidAction.EXECUTE)
        level.addFreshEntity(buggy)
        buggy.damagePart(VehiclePartOptions.FUEL_TANK, 30.0)

        return@Scene null
    }

    private val VARIABLE_SPEED_MOTOR = Scene(
        "variable_speed_motor",
        listOf(
            Shot("overview", Vec3(9.0, 2.6, 10.4), Vec3(5.4, 0.5, 6.2), 100),
            Shot("panel", Vec3(6.6, 1.7, 9.8), Vec3(5.5, 0.5, 8.0), 20),
            Shot("flywheels", Vec3(8.0, 1.8, 4.2), Vec3(5.5, 0.5, 6.0), 20)
        )
    ) {
        floor(12, 12)

        val source = part(3, 8, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

        part(4, 8, WIRE)
        part(5, 8, Eln2Kinetic.VARIABLE_SPEED_MOTOR_PART)
        part(6, 8, WIRE)
        part(7, 8, Eln2BasicComponents.GROUND_PART)
        part(5, 9, Eln2Signal.SIGNAL_REFERENCE_PART).cellAs<SignalReferenceCell>().value = 100.0
        part(5, 7, JOINT)
        part(5, 6, Eln2Kinetic.STEEL_FLYWHEEL_PART)
        part(5, 5, Eln2Kinetic.IRON_FLYWHEEL_PART)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0
        }

        return@Scene null
    }

    private val CONVEYOR_BELT = Scene(
        "conveyor_belt",
        listOf(
            Shot("overview", Vec3(11.5, 5.0, 12.0), Vec3(6.0, 0.4, 6.5), 60),
            Shot("corner", Vec3(5.6, 2.2, 5.4), Vec3(3.6, 0.6, 3.4), 30),
            Shot("end", Vec3(10.9, 1.7, 5.4), Vec3(9.2, 0.6, 3.5), 15),
            Shot("drive", Vec3(1.2, 2.0, 9.4), Vec3(3.2, 0.5, 7.4), 15)
        )
    ) {
        floor(12, 12)

        val belts = List(6) { conveyorBelt(3, 9 - it, Direction.NORTH) } +
            List(6) { conveyorBelt(3 + it, 3, Direction.EAST) } +
            List(3) { conveyorBelt(6, 6 - it, Direction.NORTH) }

        val flywheelCell = part(2, 8, Eln2Kinetic.IRON_FLYWHEEL_PART, FacingDirection.EAST).cellAs<FlywheelCell>()

        val items = listOf(
            Items.RAW_IRON, Items.COBBLESTONE, Items.COAL, Items.OAK_LOG, Items.GOLD_INGOT, Items.REDSTONE,
            Items.IRON_BLOCK, Items.DIAMOND, Items.COPPER_INGOT, Items.APPLE, Items.IRON_PICKAXE, Items.BRICKS
        )

        belts.forEachIndexed { index, belt ->
            belt.insert(0.4, 0.0, ItemStack(items[index % items.size], 1 + index * 5 % 40), false)
        }

        return@Scene {
            flywheelCell.graph.runSuspended {
                flywheelCell.kinetic.node.angularVelocity = 25.0
            }

            if (belts[0].track.hasSpaceAt(0.2)) {
                belts[0].insert(0.2, 0.0, ItemStack(items.random()), false)
            }

            if (belts[12].track.hasSpaceAt(0.2)) {
                belts[12].insert(0.2, 0.0, ItemStack(items.random()), false)
            }
        }
    }

    private val SORTING_BELT = Scene(
        "sorting_belt",
        listOf(
            Shot("overview", Vec3(10.0, 3.6, 10.6), Vec3(5.4, 0.8, 6.0), 100),
            Shot("screen", Vec3(5.2, 2.2, 9.6), Vec3(4.4, 1.0, 7.0), 15),
            Shot("behind", Vec3(2.6, 2.4, 3.0), Vec3(4.8, 0.9, 6.0), 15)
        )
    ) {
        floor(12, 12)

        val sortedItems = listOf(Items.COAL, Items.RAW_IRON)
        val first = conveyorBelt(4, 9, Direction.NORTH)

        conveyorBelt(4, 8, Direction.NORTH)

        sortedItems.forEachIndexed { index, item ->
            val z = 7 - 2 * index
            val sorter = conveyorBelt(4, z, Direction.NORTH, Eln2Kinetic.SORTING_BELT_BLOCK.block.get())

            (sorter as SortingBeltBlockEntity).changeFilter(ItemStack(item))
            conveyorBelt(4, z - 1, Direction.NORTH)
            repeat(3) { conveyorBelt(5 + it, z, Direction.EAST) }
            level.setBlockAndUpdate(position(8, 0, z), Blocks.BARREL.defaultBlockState())
        }

        level.setBlockAndUpdate(position(4, 0, 3), Blocks.BARREL.defaultBlockState())

        val flywheelCell = part(3, 9, Eln2Kinetic.IRON_FLYWHEEL_PART, FacingDirection.EAST).cellAs<FlywheelCell>()
        val items = sortedItems + Items.COBBLESTONE

        return@Scene {
            flywheelCell.graph.runSuspended {
                flywheelCell.kinetic.node.angularVelocity = 40.0
            }

            if (first.track.hasSpaceAt(0.2)) {
                first.insert(0.2, 0.0, ItemStack(items.random()), false)
            }
        }
    }

    private val TELEMETRY = Scene(
        "telemetry",
        listOf(
            Shot("overview", Vec3(6.4, 4.6, 11.8), Vec3(6.0, 0.3, 5.6), 120),
            Shot("displays", Vec3(9.4, 1.6, 7.6), Vec3(9.3, 0.2, 6.3), 20),
            Shot("siren", Vec3(10.6, 1.6, 6.4), Vec3(9.3, 0.4, 4.4), 9),
            Shot("transmitter", Vec3(3.6, 2.2, 8.8), Vec3(3.0, 0.4, 5.6), 20)
        )
    ) {
        floor(12, 12)

        val tank = cellBlock(2, 5, Eln2ForgeFluids.IRON_TANK.blockAndItem.block.get()) as PhaseChangeModuleBlockEntity

        tank.liquidTank.fill(FluidStack(Fluids.WATER, 3000), IFluidHandler.FluidAction.EXECUTE)

        part(2, 6, Eln2Signal.LEVEL_SENSOR_PART)
        part(3, 6, Eln2Wires.SIGNAL_WIRE.part)
        part(4, 6, Eln2Signal.RADIO_TRANSMITTER_PART)

        part(7, 6, Eln2Signal.RADIO_RECEIVER_PART)
        part(8, 6, Eln2Wires.SIGNAL_WIRE.part)
        part(9, 6, Eln2Signal.NIXIE_DISPLAY_PART)
        part(8, 5, Eln2Wires.SIGNAL_WIRE.part)
        part(8, 4, Eln2Wires.SIGNAL_WIRE.part)
        part(9, 4, Eln2Signal.SIREN_PART)

        val range = InstrumentRange(-50.0, 50.0)
        val reference = part(7, 8, Eln2Signal.SIGNAL_REFERENCE_PART)
        val display = part(8, 8, Eln2Signal.NIXIE_DISPLAY_PART).cellAs<NixieDisplayCell>()

        reference.graph().runSuspended {
            reference.cellAs<SignalReferenceCell>().value = 32.5
            display.range = range
        }

        return@Scene null
    }

    private val AGRICULTURE = Scene(
        "agriculture",
        listOf(
            Shot("overview", Vec3(12.6, 6.2, 14.6), Vec3(6.0, 0.2, 6.0), 120),
            Shot("sprinkler", Vec3(7.6, 2.2, 11.4), Vec3(5.6, 0.6, 7.6), 17),
            Shot("plant", Vec3(13.2, 3.0, 6.4), Vec3(10.6, 1.0, 2.6), 20),
            Shot("reactor", Vec3(8.4, 2.6, 0.2), Vec3(10.6, 1.0, 2.2), 20)
        )
    ) {
        floor(14, 14)

        for (x in 1..9) {
            for (z in 4..12) {
                level.setBlockAndUpdate(position(x, -1, z), Blocks.FARMLAND.defaultBlockState())

                level.setBlockAndUpdate(
                    position(x, 0, z),
                    Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, (x * 5 + z * 3) % 8)
                )
            }
        }

        level.setBlockAndUpdate(position(5, 0, 8), Eln2Processing.SPRINKLER_BLOCK.block.get().defaultBlockState())
        level.setBlockAndUpdate(position(5, 0, 7), Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get().defaultBlockState())
        level.setBlockAndUpdate(position(5, 0, 6), Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get().defaultBlockState())

        val sprinkler = level.getBlockEntity(position(5, 0, 8)) as SprinklerBlockEntity

        sprinkler.inventory.setStackInSlot(0, ItemStack(Eln2Processing.FERTILIZER.get(), 16))

        bigBlock(10, 3, Eln2Processing.FERTILIZER_PLANT_BLOCK_ITEM.get())

        val plant = level.getBlockEntity(position(10, 0, 3)) as FertilizerPlantBlockEntity
        val source = part(8, 3, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

        part(9, 3, WIRE)
        part(11, 3, WIRE)
        part(12, 3, Eln2BasicComponents.GROUND_PART)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0
        }

        level.setBlockAndUpdate(position(11, 0, 2), Blocks.CHEST.defaultBlockState())
        plant.ammoniaTank.fill(FluidStack(Eln2ForgeFluids.AMMONIA.get(), 4000), IFluidHandler.FluidAction.EXECUTE)

        plant.acidTank.fill(
            FluidStack(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get(), 1000),
            IFluidHandler.FluidAction.EXECUTE
        )

        return@Scene {
            sprinkler.tank.fill(FluidStack(Fluids.WATER, 10), IFluidHandler.FluidAction.EXECUTE)
        }
    }

    private val BUCKET_ELEVATOR = Scene(
        "bucket_elevator",
        listOf(
            Shot("overview", Vec3(12.4, 4.6, 11.4), Vec3(6.0, 2.4, 6.0), 100),
            Shot("base", Vec3(8.6, 1.8, 9.2), Vec3(6.4, 0.6, 6.6), 20),
            Shot("rising", Vec3(8.4, 2.6, 3.2), Vec3(6.4, 2.4, 6.2), 20),
            Shot("head", Vec3(9.2, 6.2, 3.6), Vec3(6.5, 5.2, 6.0), 20)
        )
    ) {
        floor(12, 12)

        val elevator = cellBlock(6, 6, Eln2Kinetic.BUCKET_ELEVATOR_BLOCK.block.get()) as BucketElevatorBlockEntity

        for (y in 1..5) {
            level.setBlockAndUpdate(
                position(6, y, 6), Eln2Kinetic.BUCKET_ELEVATOR_FRAME_BLOCK.block.get().defaultBlockState()
            )
        }

        val flywheel = part(5, 6, Eln2Kinetic.IRON_FLYWHEEL_PART, FacingDirection.EAST).cellAs<FlywheelCell>()

        level.setBlockAndUpdate(position(6, 5, 5), Blocks.BARREL.defaultBlockState())

        val items = listOf(
            Items.RAW_IRON, Items.COBBLESTONE, Items.COAL, Items.OAK_LOG, Items.GOLD_INGOT, Items.REDSTONE,
            Items.IRON_BLOCK, Items.DIAMOND, Items.COPPER_INGOT, Items.APPLE, Items.IRON_PICKAXE, Items.BRICKS
        )

        return@Scene {
            flywheel.graph.runSuspended {
                flywheel.kinetic.node.angularVelocity = 30.0
            }

            if (elevator.inventory.getStackInSlot(0).isEmpty) {
                elevator.inventory.setStackInSlot(0, ItemStack(items.random()))
            }
        }
    }

    private fun showShooter(minecraft: Minecraft, camera: CameraType, hidesGui: Boolean) {
        minecraft.options.cameraType = camera
        minecraft.options.hideGui = hidesGui
    }

    private val STIRLING_ENGINE = Scene(
        "stirling_engine",
        listOf(
            Shot("front", Vec3(5.4, 1.9, 7.2), Vec3(4.5, 0.5, 4.5), 60),
            Shot("hot_side", Vec3(3.0, 1.6, 6.3), Vec3(4.5, 0.5, 4.5), 23),
            Shot("behind", Vec3(6.6, 2.0, 2.2), Vec3(4.5, 0.5, 4.3), 17)
        )
    ) {
        floor(9, 9)

        val engine = cellBlock(4, 4, Eln2Kinetic.STIRLING_ENGINE_BLOCK.block.get()) as StirlingEngineBlockEntity

        return@Scene {
            engine.cell.graph.runSuspended {
                engine.cell.thermal.b1.temperature = Quantity(1150.0, KELVIN)
                engine.cell.thermal.b2.temperature = Quantity(1050.0, KELVIN)
            }
        }
    }

    private val COOLING_FAN = Scene(
        "cooling_fan",
        listOf(
            Shot("overview", Vec3(8.5, 3.4, 9.5), Vec3(4.5, 1.0, 4.5), 80),
            Shot("blades", Vec3(3.6, 1.6, 3.4), Vec3(5.5, 0.5, 6.5), 20),
            Shot("tilted", Vec3(4.0, 2.6, 9.0), Vec3(2.0, 1.4, 6.0), 20)
        )
    ) {
        floor(10, 10)

        fun fan(x: Int): CoolingFanBlockEntity {
            val fan = cellBlock(x, 6, Eln2PowerDevices.COOLING_FAN_BLOCK.block.get()) as CoolingFanBlockEntity
            val source = part(x - 1, 6, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

            part(x + 1, 6, Eln2BasicComponents.GROUND_PART)

            source.graph().runSuspended {
                source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0
            }

            return fan
        }

        fan(5)
        fan(2).tilt()

        val radiators = (2..5).map { part(5, it, Eln2Wires.THERMAL_RADIATOR_PART) } +
            (2..5).map { part(8, it, Eln2Wires.THERMAL_RADIATOR_PART) }

        radiators.forEach { radiator ->
            radiator.graph().runSuspended {
                radiator.cellAs<ThermalWireCell>().thermalWire.thermalBody.temperature = Quantity(1100.0, KELVIN)
            }
        }

        listOf(Items.FEATHER, Items.PAPER, Items.OAK_LEAVES).forEachIndexed { index, item ->
            val position = position(2, 1, 6).center.add(0.0, 0.5 * index, 0.0)

            level.addFreshEntity(
                ItemEntity(level, position.x, position.y, position.z, ItemStack(item), 0.0, 0.0, 0.0)
            )
        }

        return@Scene null
    }

    private val KINETIC_COOLING_FAN = Scene(
        "kinetic_cooling_fan",
        listOf(
            Shot("overview", Vec3(8.2, 2.8, 1.2), Vec3(4.8, 0.6, 5.0), 60),
            Shot("shaft", Vec3(6.6, 1.5, 7.6), Vec3(4.5, 0.5, 5.5), 20),
            Shot("front", Vec3(3.0, 1.2, 3.0), Vec3(4.6, 0.6, 5.5), 20)
        )
    ) {
        floor(10, 10)

        cellBlock(4, 5, Eln2PowerDevices.KINETIC_COOLING_FAN_BLOCK.block.get())
        cellBlock(5, 5, Eln2PowerDevices.KINETIC_COOLING_FAN_BLOCK.block.get())

        val flywheel = part(3, 5, Eln2Kinetic.IRON_FLYWHEEL_PART, FacingDirection.EAST).cellAs<FlywheelCell>()
        val radiators = (2..4).map { part(5, it, Eln2Wires.THERMAL_RADIATOR_PART) }

        return@Scene {
            flywheel.graph.runSuspended {
                flywheel.kinetic.node.angularVelocity = 32.0
            }

            radiators.forEach { radiator ->
                radiator.graph().runSuspended {
                    radiator.cellAs<ThermalWireCell>().thermalWire.thermalBody.temperature = Quantity(900.0, KELVIN)
                }
            }
        }
    }

    private var flyerMode = GameType.SPECTATOR

    private val COOLING_FAN_LIFT = Scene(
        "cooling_fan_lift",
        listOf(
            Shot("standing", Vec3(4.5, 2.62, 4.5), Vec3(4.5, 2.4, 0.0), 10) {
                showShooter(it, CameraType.THIRD_PERSON_BACK, true)
                flyerMode = GameType.SURVIVAL
            },
            Shot("hovering", Vec3(4.5, 2.62, 4.5), Vec3(4.5, 1.6, 0.0), 120),
            Shot("landed", Vec3(4.5, 1.62, 8.5), Vec3(4.5, 1.6, 0.0), 20) {
                showShooter(it, CameraType.FIRST_PERSON, true)
                flyerMode = GameType.SPECTATOR
            }
        )
    ) {
        floor(10, 10)

        val fan = cellBlock(4, 4, Eln2PowerDevices.COOLING_FAN_BLOCK.block.get()) as CoolingFanBlockEntity
        val source = part(2, 4, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)
        var tick = 0

        part(3, 4, WIRE)
        part(5, 4, WIRE)
        part(6, 4, Eln2BasicComponents.GROUND_PART)
        fan.tilt()

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0
        }

        return@Scene {
            if (player.gameMode.gameModeForPlayer != flyerMode) {
                player.setGameMode(flyerMode)
            }

            if (tick++ % 10 == 0) {
                LOG.info(
                    "SHOWCASE FAN player %.2f blocks above the fan, fall distance %.2f, health %.0f"
                        .format(player.y - fan.blockPos.y - 1.0, player.fallDistance, player.health)
                )
            }
        }
    }

    private val SUCTION_COLLECTOR = Scene(
        "suction_collector",
        listOf(
            Shot("pulling", Vec3(9.5, 4.0, 11.0), Vec3(5.5, 0.6, 5.5), 60),
            Shot("inlet", Vec3(6.9, 2.6, 7.4), Vec3(5.5, 0.7, 5.5), 20),
            Shot("outlet", Vec3(8.0, 2.4, 2.4), Vec3(5.5, 0.5, 5.0), 20)
        )
    ) {
        floor(11, 11)
        cellBlock(5, 5, Eln2PowerDevices.SUCTION_COLLECTOR_BLOCK.block.get())

        val source = part(3, 5, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)
        val items = listOf(Items.OAK_LOG, Items.APPLE, Items.WHEAT, Items.IRON_NUGGET, Items.OAK_SAPLING)
        val random = Random(1)
        var tick = 0

        part(4, 5, WIRE)
        part(6, 5, WIRE)
        part(7, 5, Eln2BasicComponents.GROUND_PART)
        level.setBlockAndUpdate(position(5, 0, 4), Blocks.BARREL.defaultBlockState())

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0
        }

        return@Scene {
            if (tick++ % 3 == 0) {
                val angle = random.nextDouble(2.0 * PI)
                val position = position(5, 0, 5).center.add(5.0 * cos(angle), 0.0, 5.0 * sin(angle))

                level.addFreshEntity(
                    ItemEntity(
                        level, position.x, position.y, position.z, ItemStack(items.random(random)), 0.0, 0.0, 0.0
                    )
                )
            }
        }
    }

    private val RF_EXPORTER = Scene(
        "rf_exporter",
        listOf(
            Shot("front", Vec3(7.4, 2.0, 8.2), Vec3(5.5, 0.5, 5.5), 80),
            Shot("crystal", Vec3(5.9, 1.3, 7.2), Vec3(5.5, 0.5, 5.5), 20),
            Shot("back", Vec3(11.3, 2.0, 3.0), Vec3(9.5, 0.5, 5.5), 20)
        )
    ) {
        floor(15, 11)

        for (x in listOf(5, 9)) {
            cellBlock(x, 5, Eln2PowerDevices.RF_EXPORTER_BLOCK.block.get())
        }

        val source = part(3, 5, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

        part(4, 5, WIRE)
        part(6, 5, WIRE)
        part(7, 5, Eln2BasicComponents.GROUND_PART)
        level.setBlockAndUpdate(position(5, 0, 4), ENERGY_RECEIVER_BLOCK.defaultBlockState())

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0
        }

        return@Scene null
    }

    private val INDUSTRIAL_BATTERY = Scene(
        "industrial_battery",
        listOf(
            Shot("side", Vec3(8.6, 1.9, 6.6), Vec3(5.6, 0.6, 5.6), 80),
            Shot("negative_end", Vec3(6.9, 1.7, 11.0), Vec3(5.5, 0.5, 8.6), 20),
            Shot("positive_end", Vec3(4.3, 1.5, 1.6), Vec3(5.4, 0.5, 4.2), 20),
            Shot("close", Vec3(6.9, 1.3, 7.2), Vec3(5.9, 0.6, 6.0), 20)
        )
    ) {
        floor(12, 13)

        for (z in 4..8) {
            cellBlock(5, z, Eln2Batteries.INDUSTRIAL_BATTERY_BLOCK.block.get())
        }

        part(5, 3, WIRE)
        part(5, 2, Eln2BasicComponents.FUSE_PANEL_PART)
        part(5, 9, WIRE)
        part(5, 10, Eln2BasicComponents.GROUND_PART)

        return@Scene null
    }

    private var shownController: BatteryControllerBlockEntity? = null

    private fun openBatteryController(minecraft: Minecraft) {
        val playerId = checkNotNull(minecraft.player).uuid
        val server = checkNotNull(minecraft.singleplayerServer)

        server.execute {
            val player = checkNotNull(server.playerList.getPlayer(playerId))
            val controller = checkNotNull(shownController)

            NetworkHooks.openScreen(player, controller, controller::writeScreenData)
        }
    }

    private fun onControllerScreen(minecraft: Minecraft, action: BatteryControllerScreen.(Double, Double) -> Unit) {
        val screen = minecraft.screen as BatteryControllerScreen

        screen.action(screen.guiLeft.toDouble(), screen.guiTop.toDouble())
    }

    private fun checkSetting(setting: BatterySetting, range: ClosedFloatingPointRange<Double>) {
        val value = checkNotNull(shownController).cell.settings[setting]

        check(value in range) {
            "$setting is $value on the server instead of $range"
        }
    }

    private fun dragChargePotential(minecraft: Minecraft) = onControllerScreen(minecraft) { left, top ->
        checkSetting(BatterySetting.ChargePotential, 288.0..288.0)
        mouseClicked(left + 266.0, top + 64.0, 0)
        mouseDragged(left + 266.0, top + 74.0, 0, 0.0, 10.0)
    }

    private fun showControllerSettings(minecraft: Minecraft) = onControllerScreen(minecraft) { left, top ->
        mouseReleased(left + 266.0, top + 74.0, 0)
        mouseClicked(left + 80.0, top + 27.0, 0)
        mouseReleased(left + 80.0, top + 27.0, 0)
    }

    private fun typeReserve(minecraft: Minecraft) = onControllerScreen(minecraft) { left, top ->
        checkSetting(BatterySetting.ChargePotential, 270.0..282.0)
        mouseClicked(left + 115.0, top + 176.0, 0)
        mouseReleased(left + 115.0, top + 176.0, 0)
        keyPressed(GLFW.GLFW_KEY_BACKSPACE, 0, 0)
        "25".forEach { charTyped(it, 0) }
        keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0)
    }

    private fun switchControllerOff(minecraft: Minecraft) = onControllerScreen(minecraft) { left, top ->
        checkSetting(BatterySetting.Reserve, 0.25..0.25)
        mouseClicked(left + 293.0, top + 10.0, 0)
        mouseReleased(left + 293.0, top + 10.0, 0)
        mouseClicked(left + 30.0, top + 27.0, 0)
        mouseReleased(left + 30.0, top + 27.0, 0)
    }

    private fun checkControllerIsOff(minecraft: Minecraft) {
        check(!checkNotNull(shownController).cell.settings.isEnabled) {
            "The button did not turn the controller off"
        }

        checkNotNull(minecraft.player).closeContainer()
    }

    private val CONVERTER_STATION = Scene(
        "converter_station",
        listOf(
            Shot("front", Vec3(6.6, 3.0, 13.4), Vec3(4.6, 1.3, 7.4), 160),
            Shot("overview", Vec3(9.6, 4.6, 16.6), Vec3(8.4, 1.0, 6.4), 20),
            Shot("low_side", Vec3(1.2, 2.2, 10.6), Vec3(4.4, 1.0, 7.2), 20),
            Shot("back", Vec3(1.0, 4.4, 1.6), Vec3(5.4, 1.4, 6.8), 20),
            Shot("tubes", Vec3(4.6, 2.4, 9.8), Vec3(5.0, 1.7, 7.2), 20),
            Shot("high_power", Vec3(9.8, 1.7, 13.6), Vec3(9.0, 0.5, 11.4), 20),
            Shot("high_power_output", Vec3(12.2, 1.9, 13.4), Vec3(9.8, 0.5, 11.4), 20)
        )
    ) {
        floor(18, 17)
        bigBlock(4, 7, Eln2PowerDevices.GRID_CONVERTER_BLOCK_ITEM.get())
        bigBlock(12, 7, Eln2PowerDevices.GRID_CONVERTER_BLOCK_ITEM.get())
        bigBlock(8, 11, Eln2PowerDevices.HIGH_POWER_CONVERTER_BLOCK_ITEM.get())

        val stepUp = level.getBlockEntity(position(4, 0, 7)) as GridConverterBlockEntity
        val stepDown = level.getBlockEntity(position(12, 0, 7)) as GridConverterBlockEntity
        val workshop = level.getBlockEntity(position(8, 0, 11)) as HighPowerConverterBlockEntity
        val source = part(0, 9, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)
        val positive = part(1, 9, Eln2Grid.POWER_GRID_INTERFACE_PART)
        val negative = part(1, 5, Eln2Grid.POWER_GRID_INTERFACE_PART)
        val outputPositive = part(12, 13, Eln2Grid.POWER_GRID_INTERFACE_PART)
        val outputNegative = part(12, 9, Eln2Grid.POWER_GRID_INTERFACE_PART)

        part(0, 5, Eln2BasicComponents.GROUND_PART)
        part(13, 9, Eln2BasicComponents.GROUND_PART)
        cellBlock(13, 13, Eln2HeatGenerators.RHEOSTAT_BLOCK.block.get())
        part(14, 13, Eln2BasicComponents.GROUND_PART)

        stepDown.cell.switchMode()

        connectTerminal(level, stepUp, GridConverterObject.LOW_POSITIVE, positive)
        connectTerminal(level, stepUp, GridConverterObject.LOW_NEGATIVE, negative)

        for (terminal in listOf(GridConverterObject.HIGH_NEGATIVE, GridConverterObject.HIGH_POSITIVE)) {
            connectTerminals(level, stepUp, terminal, stepDown, terminal)
        }

        connectTerminals(level, stepDown, GridConverterObject.LOW_NEGATIVE, workshop, 0)
        connectTerminals(level, stepDown, GridConverterObject.LOW_POSITIVE, workshop, 1)
        connectTerminal(level, workshop, 2, outputNegative)
        connectTerminal(level, workshop, 3, outputPositive)

        val rheostat = level.getBlockEntity(position(13, 0, 13)) as ResistanceHeaterBlockEntity

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 400.0
            stepUp.cell.regulator.low.setPotential = 400.0
            workshop.cell.converter.setpointPotential = Quantity(240.0, VOLT)
            rheostat.cell.changeResistance(Quantity(4.0, OHM))
        }

        return@Scene null
    }

    private val LARGE_TANK = Scene(
        "large_tank",
        listOf(
            Shot("front", Vec3(9.6, 4.2, 11.6), Vec3(5.5, 1.5, 5.5), 60),
            Shot("back", Vec3(1.2, 5.6, 0.4), Vec3(5.5, 1.4, 5.0), 20)
        )
    ) {
        floor(12, 12)
        bigBlock(5, 6, Eln2ForgeFluids.LARGE_TANK_BLOCK_ITEM.get())

        val tank = level.getBlockEntity(position(5, 0, 6)) as LargeTankBlockEntity

        tank.content.fillFractional(
            FractionalFluidStack(Eln2ForgeFluids.DIESEL.source.get(), 65_000.0),
            IFluidHandler.FluidAction.EXECUTE
        )

        return@Scene null
    }

    private val GAS_STORAGE = Scene(
        "gas_storage",
        listOf(
            Shot("front", Vec3(9.4, 3.4, 12.2), Vec3(6.0, 1.0, 6.5), 60),
            Shot("compressor", Vec3(4.9, 2.2, 9.6), Vec3(3.2, 0.8, 6.8), 20),
            Shot("back", Vec3(12.6, 4.2, 1.2), Vec3(6.6, 0.9, 5.6), 20)
        )
    ) {
        floor(14, 13)

        val methane = Eln2ForgeFluids.METHANE.source.get()
        val temperature = Quantity<Temperature>(20.0, CELSIUS)

        fun tank(x: Int, z: Int, item: Item, pressure: Double) {
            bigBlock(x, z, item)

            val tank = level.getBlockEntity(position(x, 0, z)) as PressureTankBlockEntity
            tank.compress(methane, tank.options.volume * pressure, temperature)
        }

        tank(1, 6, Eln2ForgeFluids.BRONZE_PRESSURE_TANK_BLOCK_ITEM.get(), 3.0)
        tank(3, 6, Eln2ForgeFluids.STEEL_PRESSURE_TANK_BLOCK_ITEM.get(), 38.0)
        tank(5, 6, Eln2ForgeFluids.ALUMINIUM_PRESSURE_TANK_BLOCK_ITEM.get(), 50.0)
        tank(8, 8, Eln2ForgeFluids.LARGE_PRESSURE_TANK_BLOCK_ITEM.get(), 20.0)

        cellBlock(3, 7, Eln2Processing.GAS_COMPRESSOR_STEEL_KINETIC.blockAndItem.block.get())
        cellBlock(5, 7, Eln2Processing.GAS_COMPRESSOR_INDUSTRIAL_DC_MOTOR.blockAndItem.block.get())

        return@Scene null
    }

    private val FUEL_CELLS = Scene(
        "fuel_cells",
        listOf(
            Shot("overview", Vec3(11.6, 4.0, 13.6), Vec3(6.6, 0.9, 6.4), 80),
            Shot("cells", Vec3(9.8, 2.2, 10.6), Vec3(8.6, 0.7, 7.5), 10),
            Shot("cells_back", Vec3(10.6, 2.4, 4.2), Vec3(8.8, 0.7, 7.5), 10),
            Shot("electrolyzer", Vec3(4.6, 2.2, 11.0), Vec3(3.0, 0.8, 8.4), 10),
            Shot("tank", Vec3(-1.2, 3.4, 10.4), Vec3(3.0, 1.1, 6.6), 10)
        )
    ) {
        floor(14, 13)

        val hydrogen = Eln2ForgeFluids.HYDROGEN.source.get()

        bigBlock(2, 7, Eln2ForgeFluids.LARGE_LINED_PRESSURE_TANK_BLOCK_ITEM.get())

        val tank = level.getBlockEntity(position(2, 0, 7)) as PressureTankBlockEntity
        tank.compress(hydrogen, tank.options.volume * 40.0, Quantity(20.0, CELSIUS))

        fun powered(x: Int, z: Int, block: Block, potential: Double) {
            val source = part(x - 1, z, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

            cellBlock(x, z, block)
            part(x + 1, z, Eln2BasicComponents.GROUND_PART)
            source.graph().runSuspended {
                source.cellAs<VoltageSourceCell>().voltageSource.source.potential = potential
            }
        }

        fun fill(x: Int, z: Int, side: Direction, fluid: Fluid) = level.getBlockEntity(position(x, 0, z))!!
            .getCapability(ForgeCapabilities.FLUID_HANDLER, side)
            .resolve()
            .get()
            .fill(FluidStack(fluid, 4000), IFluidHandler.FluidAction.EXECUTE)

        powered(3, 8, Eln2Hydrogen.PRESSURE_ELECTROLYZER_BLOCK.block.get(), 240.0)
        fill(3, 8, Direction.SOUTH, Fluids.WATER)
        powered(7, 7, Eln2Hydrogen.HYDROGEN_FUEL_CELL_BLOCK.block.get(), 60.0)
        fill(7, 7, Direction.UP, hydrogen)
        powered(11, 7, Eln2Hydrogen.METHANOL_FUEL_CELL_BLOCK.block.get(), 60.0)
        fill(11, 7, Direction.UP, Eln2ForgeFluids.METHANOL.source.get())

        return@Scene null
    }

    private var oscilloscopePosition = BlockPos.ZERO

    private fun changeOscilloscope(minecraft: Minecraft, change: (ScopeSettings) -> ScopeSettings) {
        val multipart = minecraft.level!!.getBlockEntity(oscilloscopePosition) as MultipartBlockEntity
        val part = multipart.getPart(Direction.UP) as AnalogOscilloscopePart

        part.changeSettings(change(part.beam.settings))
    }

    private val OSCILLOSCOPE = Scene(
        "oscilloscope",
        listOf(
            Shot("overview", Vec3(6.4, 2.0, 8.4), Vec3(5.0, 0.5, 5.4), 100),
            Shot("screen", Vec3(5.4, 1.0, 7.4), Vec3(5.4, 0.5, 5.5), 20),
            Shot("side", Vec3(2.6, 1.6, 6.6), Vec3(5.3, 0.4, 5.4), 10),
            Shot("menu", Vec3(5.4, 1.0, 7.4), Vec3(5.4, 0.5, 5.5), 60) { useBlock(it, oscilloscopePosition) },
            Shot("xy", Vec3(5.4, 1.0, 7.4), Vec3(5.4, 0.5, 5.5), 80) { minecraft ->
                changeOscilloscope(minecraft) {
                    it.copy(
                        view = ScopeView.XY,
                        first = ScopeChannelSettings(scale = 7, position = -10),
                        second = ScopeChannelSettings(scale = 7, position = -10)
                    )
                }
            }
        )
    ) {
        floor(11, 11)
        player.closeContainer()
        oscilloscopePosition = position(5, 0, 5)

        val references = listOf(3, 7).map { part(it, 5, Eln2Signal.SIGNAL_REFERENCE_PART) }

        part(4, 5, Eln2Wires.SIGNAL_WIRE.part)
        part(5, 5, Eln2Signal.ANALOG_OSCILLOSCOPE_PART)
        part(6, 5, Eln2Wires.SIGNAL_WIRE.part)

        var ticks = 0

        return@Scene {
            val angle = 2.0 * PI * ticks++ / 20.0

            references.zip(listOf(sin(angle), cos(angle))).forEach { (reference, value) ->
                reference.graph().runSuspended {
                    reference.cellAs<SignalReferenceCell>().value = 50.0 + 40.0 * value
                }
            }
        }
    }

    private val GRID_SWITCH = Scene(
        "grid_switch",
        listOf(
            Shot("closed", Vec3(6.4, 2.6, 9.4), Vec3(5.0, 1.4, 5.5), 60),
            Shot("opening", Vec3(6.4, 2.6, 9.4), Vec3(5.0, 1.8, 5.5), 8, ::toggleGridSwitch),
            Shot("climbing", Vec3(6.4, 2.6, 9.4), Vec3(5.0, 2.2, 5.5), 18),
            Shot("long_arc", Vec3(5.0, 3.0, 10.6), Vec3(5.0, 2.6, 5.5), 14),
            Shot("open", Vec3(2.2, 3.4, 1.8), Vec3(5.0, 1.5, 5.5), 60)
        )
    ) {
        floor(11, 11)
        bigBlock(4, 5, Eln2PowerDevices.GRID_SWITCH_BLOCK_ITEM.get())

        val gridSwitch = level.getBlockEntity(position(4, 0, 5)) as GridSwitchBlockEntity
        val source = part(0, 5, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.also {
                it.source.potential = 10000.0
                it.resistors.crossResistance = 400.0
            }
        }

        val input = part(1, 5, Eln2Grid.POWER_GRID_INTERFACE_PART)
        val output = part(9, 5, Eln2Grid.POWER_GRID_INTERFACE_PART)

        part(10, 5, Eln2BasicComponents.GROUND_PART)
        connectTerminal(level, gridSwitch, GridSwitchObject.LEFT, input)
        connectTerminal(level, gridSwitch, GridSwitchObject.RIGHT, output)
        gridSwitch.cell.toggle()
        shownGridSwitch = gridSwitch

        return@Scene null
    }

    private var shownGridSwitch: GridSwitchBlockEntity? = null

    private fun toggleGridSwitch(minecraft: Minecraft) {
        minecraft.singleplayerServer!!.execute {
            checkNotNull(shownGridSwitch).cell.toggle()
        }
    }

    private val BATTERY_CONTROLLER = Scene(
        "battery_controller",
        listOf(
            Shot("front", Vec3(7.6, 2.1, 9.6), Vec3(6.2, 0.6, 6.4), 80),
            Shot("back", Vec3(8.6, 2.6, 2.9), Vec3(6.4, 0.7, 6.4), 20),
            Shot("bank", Vec3(10.0, 4.6, 12.5), Vec3(4.6, 0.4, 6.0), 20),
            Shot("overview", Vec3(7.6, 2.1, 9.6), Vec3(6.2, 0.6, 6.4), 60, ::openBatteryController),
            Shot("dragging", Vec3(7.6, 2.1, 9.6), Vec3(6.2, 0.6, 6.4), 10, ::dragChargePotential),
            Shot("settings", Vec3(7.6, 2.1, 9.6), Vec3(6.2, 0.6, 6.4), 20, ::showControllerSettings),
            Shot("typed", Vec3(7.6, 2.1, 9.6), Vec3(6.2, 0.6, 6.4), 20, ::typeReserve),
            Shot("off", Vec3(7.6, 2.1, 9.6), Vec3(6.2, 0.6, 6.4), 20, ::switchControllerOff),
            Shot("closed", Vec3(7.6, 2.1, 9.6), Vec3(6.2, 0.6, 6.4), 20, ::checkControllerIsOff)
        )
    ) {
        floor(14, 13)

        val batteries = (4..8).map {
            cellBlock(2, it, Eln2Batteries.INDUSTRIAL_BATTERY_BLOCK.block.get()) as IndustrialBatteryBlockEntity
        }

        val controllers = listOf(
            5 to Eln2Batteries.PRIMITIVE_BATTERY_CONTROLLER_BLOCK,
            7 to Eln2Batteries.BATTERY_CONTROLLER_BLOCK
        ).map { (x, block) -> cellBlock(x, 6, block.block.get()) as BatteryControllerBlockEntity }

        val positive = part(11, 4, Eln2Grid.POWER_GRID_INTERFACE_PART)
        val negative = part(11, 8, Eln2Grid.POWER_GRID_INTERFACE_PART)
        val source = part(13, 4, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.WEST)

        part(12, 4, WIRE)
        part(12, 8, Eln2BasicComponents.GROUND_PART)

        for (controller in controllers) {
            connectTerminals(level, controller, BatteryControllerObject.BATTERY_POSITIVE, batteries.first(), PLUS)
            connectTerminals(level, controller, BatteryControllerObject.BATTERY_NEGATIVE, batteries.last(), MINUS)
            connectTerminal(level, controller, BatteryControllerObject.BUS_POSITIVE, positive)
            connectTerminal(level, controller, BatteryControllerObject.BUS_NEGATIVE, negative)
        }

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0
            batteries.forEach { it.cell.setCharge(0.6) }
        }

        shownController = controllers.first().also { controller ->
            for (index in 0 until 200) {
                val phase = index / 200.0 * 3.0 * PI
                val current = 40.0 * sin(phase)

                controller.cell.history.add(
                    BatterySample(
                        (248.0 + 10.0 * sin(phase - 0.3)).toFloat(),
                        current.toFloat(),
                        (0.6 - 0.25 * cos(phase)).toFloat()
                    )
                )
            }
        }

        return@Scene null
    }

    private val DIAMOND_PRESS = Scene(
        "diamond_press",
        listOf(
            Shot("front", Vec3(6.4, 2.4, 8.6), Vec3(4.6, 1.0, 4.5), 120),
            Shot("capsule", Vec3(5.2, 1.5, 6.4), Vec3(4.5, 0.8, 4.5), 20),
            Shot("back", Vec3(7.6, 2.6, 1.0), Vec3(4.6, 0.9, 4.0), 20)
        )
    ) {
        floor(9, 9)
        bigBlock(4, 4, Eln2Processing.DIAMOND_PRESS_BLOCK_ITEM.get())

        val press = level.getBlockEntity(position(4, 0, 4)) as DiamondPressBlockEntity
        val source = part(2, 4, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)
        val flywheel = part(4, 3, Eln2Kinetic.IRON_FLYWHEEL_PART, FacingDirection.NORTH).cellAs<FlywheelCell>()

        part(3, 4, WIRE)
        part(5, 4, WIRE)
        part(6, 4, Eln2BasicComponents.GROUND_PART)

        press.inventory.insertItem(
            DiamondPressInventory.INPUT_SLOT, ItemStack(Eln2Ingredients.COKE.get(), 32), false
        )

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0
            press.cell.capsule.temperature = Quantity(1750.0, KELVIN)
            press.cell.pressure = Quantity(4.0, GIGA * PASCAL)
        }

        return@Scene {
            flywheel.graph.runSuspended {
                flywheel.kinetic.node.angularVelocity = 26.0
            }
        }
    }

    private var isFelling = false
    private var lumberjackMode = GameType.SPECTATOR

    private val CHAINSAW = Scene(
        "chainsaw",
        listOf(
            Shot("trees", Vec3(36.0, 14.0, 34.0), Vec3(36.0, 4.0, 0.0), 40),
            Shot("first_person", Vec3(0.5, 1.62, 3.0), Vec3(0.5, 1.2, 0.5), 20) {
                showShooter(it, CameraType.FIRST_PERSON, false)
                lumberjackMode = GameType.SURVIVAL
            },
            Shot("third_person", Vec3(0.5, 1.62, 3.0), Vec3(2.5, 1.4, 0.5), 20) {
                showShooter(it, CameraType.THIRD_PERSON_FRONT, true)
            },
            Shot("felled", Vec3(36.0, 14.0, 34.0), Vec3(36.0, 4.0, 0.0), 30) {
                showShooter(it, CameraType.FIRST_PERSON, true)
                lumberjackMode = GameType.SPECTATOR
                isFelling = true
            }
        )
    ) {
        val features = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE)

        val trees = listOf(
            TreeFeatures.OAK, TreeFeatures.FANCY_OAK, TreeFeatures.BIRCH, TreeFeatures.PINE, TreeFeatures.ACACIA,
            TreeFeatures.CHERRY, TreeFeatures.DARK_OAK
        )

        val trunks = trees.mapIndexed { index, tree ->
            val trunk = position(index * 12, 0, 0)

            features.getOrThrow(tree).place(level, level.chunkSource.generator, RandomSource.create(5L), trunk)

            trunk
        }

        fun logsAround(trunk: BlockPos) = BlockPos
            .betweenClosedStream(trunk.offset(-5, 0, -5), trunk.offset(6, 30, 6))
            .filter { level.getBlockState(it).`is`(BlockTags.LOGS) }
            .count()

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(Eln2Tools.CHAINSAW.get()))

        return@Scene {
            if (player.gameMode.gameModeForPlayer != lumberjackMode) {
                player.setGameMode(lumberjackMode)
            }

            if (isFelling) {
                isFelling = false
                player.setGameMode(GameType.SURVIVAL)

                trunks.forEachIndexed { index, trunk ->
                    val before = logsAround(trunk)

                    Eln2Tools.CHAINSAW.get().setEnergy(player.mainHandItem, 30000.0)
                    player.gameMode.destroyBlock(trunk)

                    LOG.info(
                        "SHOWCASE CHAINSAW ${trees[index].location()}: $before logs, ${logsAround(trunk)} left, " +
                            "${Eln2Tools.CHAINSAW.get().getEnergy(player.mainHandItem)} J left"
                    )
                }
            }
        }
    }

    private val MINERS_HELMET = Scene(
        "miners_helmet",
        listOf(
            Shot("tunnel", Vec3(3.5, 1.62, 19.0), Vec3(3.5, 1.2, 8.0), 120),
            Shot("miner", Vec3(3.5, 1.62, 6.0), Vec3(3.3, 1.2, 2.0), 40)
        )
    ) {
        val ores = listOf(Blocks.IRON_ORE, Blocks.COAL_ORE, Blocks.REDSTONE_ORE, Blocks.DIAMOND_ORE, Blocks.COPPER_ORE)
        val random = Random(4)

        for (x in 0..6) {
            for (z in 0..22) {
                for (y in -1..4) {
                    val isTunnel = x in 2..4 && z in 1..20 && y in 0..2

                    val block = when {
                        isTunnel -> Blocks.AIR
                        random.nextDouble() < 0.12 -> ores.random(random)
                        random.nextDouble() < 0.2 -> Blocks.COBBLESTONE
                        else -> Blocks.STONE
                    }

                    level.setBlockAndUpdate(position(x, y, z), block.defaultBlockState())
                }
            }
        }

        for (z in 4..16 step 6) {
            for (y in 0..1) {
                level.setBlockAndUpdate(position(2, y, z), Blocks.OAK_FENCE.defaultBlockState())
                level.setBlockAndUpdate(position(4, y, z), Blocks.OAK_FENCE.defaultBlockState())
            }

            for (x in 2..4) {
                level.setBlockAndUpdate(position(x, 2, z), Blocks.OAK_PLANKS.defaultBlockState())
            }
        }

        val stand = ArmorStand(EntityType.ARMOR_STAND, level)
        val standPosition = position(3, 0, 2)

        stand.moveTo(standPosition.x + 0.5, standPosition.y.toDouble(), standPosition.z + 0.5, 10.0f, 0.0f)
        stand.setItemSlot(EquipmentSlot.HEAD, ItemStack(Eln2Tools.MINERS_HELMET.get()))
        level.addFreshEntity(stand)

        player.setGameMode(GameType.CREATIVE)
        player.setItemSlot(EquipmentSlot.HEAD, ItemStack(Eln2Tools.MINERS_HELMET.get()))

        return@Scene null
    }

    private val DIVING_GEAR = Scene(
        "diving_gear",
        listOf(
            Shot("front", Vec3(5.5, 1.7, 8.2), Vec3(4.5, 1.1, 4.5), 40),
            Shot("behind", Vec3(6.0, 1.9, 1.6), Vec3(4.5, 1.1, 4.5), 20)
        )
    ) {
        floor(9, 9)

        for ((index, yaw) in listOf(-20.0f, 0.0f, 20.0f).withIndex()) {
            val stand = ArmorStand(EntityType.ARMOR_STAND, level)
            val position = position(3 + index, 0, 4)

            stand.moveTo(position.x + 0.5, position.y.toDouble(), position.z + 0.5, yaw, 0.0f)
            stand.setItemSlot(EquipmentSlot.HEAD, ItemStack(Eln2Tools.DIVING_HELMET.get()))
            stand.setItemSlot(EquipmentSlot.CHEST, ItemStack(Eln2Tools.OXYGEN_TANK.get()))
            level.addFreshEntity(stand)
        }

        return@Scene null
    }

    private val PLATE_CARRIER = Scene(
        "plate_carrier",
        listOf(
            Shot("front", Vec3(4.5, 1.7, 7.6), Vec3(4.5, 1.0, 4.5), 40),
            Shot("behind", Vec3(5.2, 1.8, 1.4), Vec3(4.5, 1.0, 4.5), 20),
            screenShot("tooltip") { minecraft ->
                val carrier = Eln2Tools.PLATE_CARRIER.get()
                val cracked = ItemStack(Eln2Ingredients.BORON_CARBIDE_PLATE.get()).also { it.plateHits = 1 }
                val filled = ItemStack(carrier)

                carrier.setPlate(filled, PlatePocket.Front, cracked)
                carrier.setPlate(filled, PlatePocket.Back, ItemStack(Eln2Ingredients.STEEL_PLATE.get()))
                minecraft.setScreen(TooltipScreen(listOf(ItemStack(carrier), filled, cracked)))
            }
        )
    ) {
        floor(9, 9)

        val plate = ItemStack(Eln2Ingredients.TITANIUM_PLATE.get())

        listOf(
            emptyList(),
            listOf(PlatePocket.Front),
            listOf(PlatePocket.Back),
            PlatePocket.entries
        ).forEachIndexed { index, pockets ->
            val stand = ArmorStand(EntityType.ARMOR_STAND, level)
            val position = position(3 + index, 0, 4)
            val carrier = Eln2Tools.PLATE_CARRIER.get()
            val stack = ItemStack(carrier)

            pockets.forEach { carrier.setPlate(stack, it, plate) }
            stand.readAdditionalSaveData(CompoundTag().also { it.putBoolean("ShowArms", true) })
            stand.moveTo(position.x.toDouble(), position.y.toDouble(), position.z + 0.5, 0.0f, 0.0f)
            stand.setItemSlot(EquipmentSlot.CHEST, stack)
            level.addFreshEntity(stand)
        }

        return@Scene null
    }

    private val METAL_EQUIPMENT = Scene(
        "metal_equipment",
        listOf(
            Shot("front", Vec3(4.5, 1.7, 8.6), Vec3(4.5, 1.0, 4.5), 40),
            Shot("behind", Vec3(5.8, 1.9, 0.6), Vec3(4.5, 1.0, 4.5), 20)
        )
    ) {
        floor(9, 9)

        fun stand(x: Int, items: List<Item>) {
            val stand = ArmorStand(EntityType.ARMOR_STAND, level)
            val position = position(x, 0, 4)

            stand.readAdditionalSaveData(CompoundTag().also { it.putBoolean("ShowArms", true) })
            stand.moveTo(position.x + 0.5, position.y.toDouble(), position.z + 0.5, 0.0f, 0.0f)

            items.zip(EquipmentSlot.entries).forEach { (item, slot) ->
                stand.setItemSlot(slot, ItemStack(item))
            }

            level.addFreshEntity(stand)
        }

        fun stands(x: Int, equipment: MetalEquipment) {
            val armor = listOf(equipment.boots, equipment.leggings, equipment.chestplate, equipment.helmet)

            stand(x, (listOf(equipment.pickaxe, equipment.sword) + armor).map { it.get() })
            stand(x + 1, (listOf(equipment.axe, equipment.shovel) + armor.take(2)).map { it.get() })
        }

        stands(2, Eln2Tools.BRONZE_EQUIPMENT)
        stands(5, Eln2Tools.STEEL_EQUIPMENT)

        stand(
            4,
            listOf(
                Items.IRON_PICKAXE, Items.IRON_SWORD,
                Items.IRON_BOOTS, Items.IRON_LEGGINGS, Items.IRON_CHESTPLATE, Items.IRON_HELMET
            )
        )

        return@Scene null
    }

    private val EXOSKELETON = Scene(
        "exoskeleton",
        listOf(
            Shot("front", Vec3(4.5, 1.6, 7.4), Vec3(4.5, 0.8, 4.5), 40),
            Shot("behind", Vec3(6.4, 1.7, 2.4), Vec3(4.5, 0.8, 4.5), 20)
        )
    ) {
        floor(9, 9)

        for ((index, yaw) in listOf(-30.0f, 0.0f, 30.0f).withIndex()) {
            val stand = ArmorStand(EntityType.ARMOR_STAND, level)
            val position = position(3 + index, 0, 4)

            stand.moveTo(position.x + 0.5, position.y.toDouble(), position.z + 0.5, yaw, 0.0f)
            stand.setItemSlot(EquipmentSlot.LEGS, ItemStack(Eln2Tools.EXOSKELETON.get()))
            level.addFreshEntity(stand)
        }

        return@Scene null
    }

    private val FRACTIONATION = Scene(
        "fractionation",
        listOf(
            Shot("overview", Vec3(8.5, 3.5, 10.0), Vec3(5.0, 1.8, 5.5), 60),
            Shot("glass", Vec3(6.6, 2.6, 8.4), Vec3(5.5, 1.9, 5.5), 20),
            Shot("behind", Vec3(2.0, 4.5, 1.5), Vec3(5.5, 1.8, 5.5), 20)
        )
    ) {
        floor(12, 12)

        fun section(x: Int, y: Int, block: Block): BlockEntity {
            val position = position(x, y, 5)
            val state = block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH)

            level.setBlockAndUpdate(position, state)
            block.setPlacedBy(level, position, state, null, ItemStack.EMPTY)

            return level.getBlockEntity(position)!!
        }

        fun tower(x: Int, trayCount: Int) {
            section(x, 0, Eln2Processing.FRACTIONATING_BASE_BLOCK.block.get())

            repeat(trayCount) { index ->
                val tray = section(x, index + 1, Eln2Processing.FRACTIONATING_TRAY_BLOCK.block.get())

                (tray as FractionatorDraw).tank.add(
                    Eln2ForgeFluids.DIESEL.get(), 600.0 + 700.0 * index, STANDARD_TEMPERATURE
                )
            }

            val condenser = section(x, trayCount + 1, Eln2Processing.FRACTIONATING_CONDENSER_BLOCK.block.get())

            (condenser as FractionatorDraw).tank.add(Eln2ForgeFluids.NAPHTHA.get(), 1100.0, STANDARD_TEMPERATURE)
        }

        tower(5, 2)
        tower(3, 1)

        return@Scene null
    }

    private val HARVESTER = Scene(
        "harvester",
        listOf(
            Shot("overview", Vec3(15.6, 8.0, 17.4), Vec3(8.2, 0.4, 8.0), 90),
            Shot("machine", Vec3(10.4, 2.7, 11.6), Vec3(8.5, 1.0, 8.5), 24),
            Shot("boom", Vec3(12.6, 2.4, 12.6), Vec3(9.6, 0.9, 8.6), 31),
            Shot("above", Vec3(8.6, 12.0, 12.6), Vec3(8.5, 0.0, 8.4), 20)
        )
    ) {
        floor(16, 16)

        for (x in 3..13) {
            for (z in 3..13) {
                val isShaft = x == 8 && z <= 8 || x == 11 && z == 9
                val isBelt = z == 8 && x >= 8

                if (!isShaft && !isBelt) {
                    level.setBlockAndUpdate(position(x, -1, z), Blocks.FARMLAND.defaultBlockState())

                    level.setBlockAndUpdate(
                        position(x, 0, z),
                        Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7)
                    )
                }
            }
        }

        bigBlock(8, 8, Eln2Kinetic.HARVESTER_BLOCK_ITEM.get())

        val flywheelCell = part(8, 7, Eln2Kinetic.IRON_FLYWHEEL_PART).cellAs<FlywheelCell>()

        for (x in 9..13) {
            conveyorBelt(x, 8, Direction.EAST)
        }

        val beltFlywheel = part(11, 9, Eln2Kinetic.IRON_FLYWHEEL_PART).cellAs<FlywheelCell>()

        level.setBlockAndUpdate(position(14, 0, 8), Blocks.BARREL.defaultBlockState())

        return@Scene {
            flywheelCell.graph.runSuspended {
                flywheelCell.kinetic.node.angularVelocity = 40.0
            }

            beltFlywheel.graph.runSuspended {
                beltFlywheel.kinetic.node.angularVelocity = -40.0
            }
        }
    }

    private var assemblerPosition = BlockPos.ZERO

    private fun openAssembler(minecraft: Minecraft) {
        val server = minecraft.singleplayerServer!!

        server.execute {
            AssemblerBlock.openMenu(server.overworld(), assemblerPosition, server.playerList.players.first())
        }
    }

    private val ASSEMBLER = Scene(
        "assembler",
        listOf(
            Shot("overview", Vec3(9.6, 3.6, 10.6), Vec3(5.4, 0.8, 6.0), 120),
            Shot("tool", Vec3(7.2, 2.4, 8.4), Vec3(5.5, 1.1, 5.6), 13),
            Shot("behind", Vec3(3.0, 2.6, 2.6), Vec3(5.4, 0.9, 6.0), 17),
            Shot("menu", Vec3(7.2, 2.4, 9.6), Vec3(5.5, 0.9, 7.0), 30, ::openAssembler)
        )
    ) {
        floor(12, 12)
        bigBlock(5, 7, Eln2Processing.ASSEMBLER_BLOCK_ITEM.get())

        assemblerPosition = position(5, 0, 7)

        val assembler = level.getBlockEntity(assemblerPosition) as AssemblerBlockEntity
        val source = part(3, 7, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

        part(4, 7, WIRE)
        part(6, 7, WIRE)
        part(7, 7, Eln2BasicComponents.GROUND_PART)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0
        }

        val iron = ItemStack(Items.IRON_INGOT)
        val feed = List(4) { conveyorBelt(1 + it, 6, Direction.EAST) }
        val drain = List(3) { conveyorBelt(6 + it, 6, Direction.EAST) }

        level.setBlockAndUpdate(position(9, 0, 6), Blocks.BARREL.defaultBlockState())
        listOf(0, 2, 3, 5, 7).forEach { assembler.inventory.setStackInSlot(it, iron.copy()) }
        assembler.inventory.setStackInSlot(4, ItemStack(Items.CHEST))
        assembler.togglePattern()

        val flywheels = listOf(1 to 5, 8 to 5).map { (x, z) ->
            part(x, z, Eln2Kinetic.IRON_FLYWHEEL_PART, FacingDirection.NORTH).cellAs<FlywheelCell>()
        }

        var ticks = 0

        return@Scene {
            flywheels.forEach {
                it.graph.runSuspended {
                    it.kinetic.node.angularVelocity = -40.0
                }
            }

            ticks++

            if (ticks % 12 == 0 && feed[0].track.hasSpaceAt(0.2)) {
                val item = if (ticks % 72 == 0) {
                    ItemStack(Items.CHEST)
                }
                else {
                    iron.copy()
                }

                feed[0].insert(0.2, 0.0, item, false)
            }

            if (ticks % 40 == 0 && drain[0].track.items.isEmpty()) {
                assembler.inventory.setStackInSlot(AssemblerInventory.OUTPUT_SLOTS.first, ItemStack(Items.HOPPER))
            }
        }
    }

    private val RECIPE_TRANSFER = Scene(
        "recipe_transfer",
        listOf(
            screenShot("menu", ::openAssembler),
            screenShot("recipe") { ShowcaseJeiPlugin.showRecipesFor(ItemStack(Items.HOPPER)) },
            screenShot("transferred") {
                val screen = checkNotNull(it.screen)
                val x = screen.width * 0.6635
                val y = screen.height * 0.587

                screen.mouseMoved(x, y)
                screen.mouseClicked(x, y, 0)
                screen.mouseReleased(x, y, 0)
            }
        )
    ) {
        floor(8, 8)
        bigBlock(4, 4, Eln2Processing.ASSEMBLER_BLOCK_ITEM.get())
        assemblerPosition = position(4, 0, 4)

        player.setGameMode(GameType.SURVIVAL)
        player.inventory.setItem(9, ItemStack(Items.IRON_INGOT, 32))
        player.inventory.setItem(10, ItemStack(Items.CHEST, 4))

        return@Scene null
    }

    private var crucibleFurnacePosition = BlockPos.ZERO

    private val CRUCIBLE_FURNACE = Scene(
        "crucible_furnace",
        listOf(
            Shot("cold", Vec3(5.9, 1.9, 6.6), Vec3(4.5, 0.6, 4.5), 40),
            Shot("melting", Vec3(5.9, 1.9, 6.6), Vec3(4.5, 0.6, 4.5), 120),
            Shot("grate", Vec3(4.3, 0.9, 6.3), Vec3(4.5, 0.5, 4.5), 10),
            Shot("blower", Vec3(6.2, 1.7, 2.6), Vec3(4.5, 0.5, 4.2), 10),
            Shot("menu", Vec3(5.9, 1.9, 6.6), Vec3(4.5, 0.6, 4.5), 20) { useBlock(it, crucibleFurnacePosition) }
        )
    ) {
        floor(9, 9)
        bigBlock(4, 4, Eln2Processing.CRUCIBLE_FURNACE_BLOCK.item.get())

        crucibleFurnacePosition = position(4, 0, 4)

        val furnace = level.getBlockEntity(crucibleFurnacePosition) as CrucibleFurnaceBlockEntity
        val crank = part(4, 3, Eln2Kinetic.HAND_CRANK_PART, FacingDirection.SOUTH).cellAs<HandCrankCell>()

        var ticks = 0

        return@Scene {
            if (ticks++ == 50) {
                furnace.inventory.setStackInSlot(0, ItemStack(Items.IRON_INGOT, 24))
                furnace.inventory.setStackInSlot(1, ItemStack(Eln2Ingredients.COKE.get(), 12))
                furnace.temperature = !Eln2Processing.CRUCIBLE_FURNACE_OPTIONS.workingTemperature
            }

            if (ticks > 50) {
                crank.push(false)
            }
        }
    }

    private const val DRILLING_WORK = 1e6

    private val GAS_WELLHEAD = Scene(
        "gas_wellhead",
        listOf(
            Shot("drilling", Vec3(6.9, 3.4, 7.4), Vec3(4.5, 2.6, 4.5), 60),
            Shot("flowing", Vec3(6.9, 3.4, 7.4), Vec3(4.5, 2.6, 4.5), 260),
            Shot("front", Vec3(4.9, 3.5, 6.6), Vec3(4.5, 2.9, 4.5), 10),
            Shot("ground", Vec3(1.2, 4.0, 8.0), Vec3(4.0, 0.6, 5.0), 10)
        )
    ) {
        for (x in 0..8) {
            for (z in 0..8) {
                val isRock = z < 6 && (x + z) % 5 != 0

                val block = if (isRock) {
                    Eln2Petroleum.GAS_BEARING_ROCK.get()
                }
                else {
                    Eln2Petroleum.GAS_SEEP.get()
                }

                level.setBlockAndUpdate(position(x, 0, z), block.defaultBlockState())
            }
        }

        level.setBlockAndUpdate(position(4, 1, 4), Blocks.STONE.defaultBlockState())
        level.setBlockAndUpdate(position(4, 0, 4), Eln2Petroleum.GAS_BEARING_ROCK.get().defaultBlockState())
        level.setBlockAndUpdate(position(4, 1, 3), Blocks.STONE.defaultBlockState())
        bigBlock(4, 4, Eln2Petroleum.GAS_WELLHEAD_BLOCK_ITEM.get(), y = 2)

        val wellhead = level.getBlockEntity(position(4, 2, 4)) as GasWellheadBlockEntity
        val crank = part(4, 3, Eln2Kinetic.HAND_CRANK_PART, FacingDirection.SOUTH, y = 2).cellAs<HandCrankCell>()
        var ticks = 0

        wellhead.casings.insertItem(0, ItemStack(Eln2Petroleum.WELL_CASING.item.get(), 4), false)

        return@Scene {
            crank.push(false)

            if (ticks++ == 100) {
                wellhead.well.update(SECONDS_PER_TICK, DRILLING_WORK)
            }

            wellhead.tank.fluids.clear()
            wellhead.tank.incrementVersion()
        }
    }

    private val FLARE_STACK = Scene(
        "flare_stack",
        listOf(
            Shot("cold", Vec3(8.6, 3.2, 10.0), Vec3(4.5, 2.6, 4.5), 30),
            Shot("foot", Vec3(6.6, 1.8, 7.2), Vec3(4.5, 0.8, 4.5), 10),
            Shot("small", Vec3(9.6, 4.6, 11.0), Vec3(4.5, 4.4, 4.5), 120),
            Shot("large", Vec3(10.4, 5.0, 12.4), Vec3(4.5, 4.9, 4.5), 120),
            Shot("tip", Vec3(6.9, 6.2, 7.4), Vec3(4.5, 5.6, 4.5), 20)
        )
    ) {
        level.dayTime = 13400L
        floor(9, 9)
        bigBlock(4, 4, Eln2Petroleum.FLARE_STACK_BLOCK_ITEM.get())

        val flareStack = level.getBlockEntity(position(4, 0, 4)) as FlareStackBlockEntity
        val methane = Eln2ForgeFluids.METHANE.get()
        var ticks = 0

        return@Scene {
            ticks++

            if (ticks > 60) {
                val amount = if (ticks < 260) 1 else 14

                flareStack.tank.fill(FluidStack(methane, amount), IFluidHandler.FluidAction.EXECUTE)
            }
        }
    }

    private var stirredReactorPosition = BlockPos.ZERO

    private val STIRRED_REACTOR = Scene(
        "stirred_reactor",
        listOf(
            Shot("reacting", Vec3(5.9, 1.7, 6.6), Vec3(4.5, 0.6, 4.5), 120),
            Shot("window", Vec3(4.3, 0.9, 6.1), Vec3(4.5, 0.5, 4.5), 10),
            Shot("gearbox", Vec3(6.2, 1.9, 2.6), Vec3(4.5, 0.6, 4.2), 10),
            Shot("menu", Vec3(5.9, 1.7, 6.6), Vec3(4.5, 0.6, 4.5), 20) { useBlock(it, stirredReactorPosition) }
        )
    ) {
        floor(9, 9)
        bigBlock(4, 4, Eln2Processing.STIRRED_REACTOR_BLOCK.item.get())

        stirredReactorPosition = position(4, 0, 4)

        val reactor = level.getBlockEntity(stirredReactorPosition) as StirredReactorBlockEntity
        val crank = part(4, 3, Eln2Kinetic.HAND_CRANK_PART, FacingDirection.SOUTH).cellAs<HandCrankCell>()

        var ticks = 0

        return@Scene {
            if (ticks++ == 50) {
                listOf(Eln2ForgeFluids.PHENOL.get(), Eln2ForgeFluids.FORMALDEHYDE.get()).forEach {
                    reactor.tanks.pipeHandler.fill(FluidStack(it, 2600), IFluidHandler.FluidAction.EXECUTE)
                }

                reactor.cell.graph.runSuspended {
                    reactor.cell.thermal.thermalBody.temperature = Quantity(375.0, KELVIN)
                }
            }

            if (ticks > 50) {
                crank.push(false)
            }
        }
    }

    private val STEAM_POWER = Scene(
        "steam_power",
        listOf(
            Shot("overview", Vec3(14.5, 6.0, 15.5), Vec3(6.5, 1.0, 6.0), 60),
            Shot("turbine", Vec3(13.0, 3.6, 12.5), Vec3(9.8, 1.4, 7.5), 100),
            Shot("rotor", Vec3(10.4, 3.6, 10.2), Vec3(9.8, 1.6, 7.6), 10),
            Shot("turbine_back", Vec3(12.8, 3.2, 2.6), Vec3(9.6, 1.2, 7.5), 10),
            Shot("boiler", Vec3(1.0, 3.6, 13.2), Vec3(3.5, 1.2, 7.0), 10),
            Shot("grate", Vec3(3.5, 1.1, 11.6), Vec3(3.5, 0.6, 9.0), 10),
            Shot("boiler_back", Vec3(0.2, 3.4, 1.4), Vec3(3.5, 1.2, 7.0), 10)
        )
    ) {
        floor(16, 16)
        bigBlock(3, 9, Eln2SteamTurbine.PRESSURE_BOILER_BLOCK_ITEM.get())
        bigBlock(9, 8, Eln2SteamTurbine.STEAM_TURBINE_BLOCK_ITEM.get())

        val boiler = level.getBlockEntity(position(3, 0, 9)) as PressureBoilerBlockEntity
        val turbine = level.getBlockEntity(position(9, 0, 8)) as SteamTurbineBlockEntity

        boiler.feedHandler.fillThermal(
            FractionalFluidStack(Fluids.WATER, 1000.0),
            OptionalDouble.wrap(540.0),
            IFluidHandler.FluidAction.EXECUTE
        )

        return@Scene {
            boiler.cell.graph.runSuspended {
                boiler.cell.thermal.thermalBody.temperature = Quantity(1000.0, KELVIN)
            }

            boiler.feedHandler.fill(FluidStack(Fluids.WATER, 10), IFluidHandler.FluidAction.EXECUTE)

            turbine.cell.graph.runSuspended {
                turbine.fluidHandler.inputHandler.fillThermal(
                    FractionalFluidStack(Eln2ForgeFluids.PRESSURE_STEAM.get(), 640.0),
                    OptionalDouble.wrap(750.0),
                    IFluidHandler.FluidAction.EXECUTE
                )
                turbine.fluidHandler.coolingHandler.fill(
                    FluidStack(Fluids.WATER, 200), IFluidHandler.FluidAction.EXECUTE
                )
                turbine.fluidHandler.outputHandler.drainThermal(100.0, IFluidHandler.FluidAction.EXECUTE)
                turbine.cell.kinetic.node.angularVelocity = SHOWN_TURBINE_SPEED
                turbine.cell.thermal.thermalBody.temperature = Quantity(330.0, KELVIN)
            }
        }
    }

    private const val SHOWN_TURBINE_SPEED = 20.0

    private val STEAM_CRACKER = Scene(
        "steam_cracker",
        listOf(
            Shot("cold", Vec3(6.7, 2.4, 7.4), Vec3(4.5, 0.9, 4.5), 40),
            Shot("glowing", Vec3(6.7, 2.4, 7.4), Vec3(4.5, 0.9, 4.5), 160),
            Shot("coil", Vec3(4.9, 1.1, 6.4), Vec3(4.5, 0.7, 4.5), 10),
            Shot("back", Vec3(2.4, 2.6, 2.2), Vec3(4.5, 0.9, 4.5), 10)
        )
    ) {
        floor(9, 9)
        bigBlock(4, 4, Eln2Processing.STEAM_CRACKER_BLOCK_ITEM.get())

        val cracker = level.getBlockEntity(position(4, 0, 4)) as SteamCrackerBlockEntity
        var ticks = 0

        return@Scene {
            if (ticks++ > 50) {
                cracker.cell.graph.runSuspended {
                    cracker.cell.thermal.thermalBody.temperature = Quantity(1100.0, KELVIN)
                }

                listOf(Eln2ForgeFluids.METHANE.get(), Eln2ForgeFluids.STEAM.get()).forEach {
                    cracker.tanks.feedHandler.fill(FluidStack(it, 1000), IFluidHandler.FluidAction.EXECUTE)
                }

                cracker.tanks.productHandlers.forEach { it.drain(16000, IFluidHandler.FluidAction.EXECUTE) }
            }
        }
    }

    private var heatedReactionPosition = BlockPos.ZERO

    private fun SceneBuilder.heatedReaction(item: Item): HeatedReactionBlockEntity {
        floor(9, 9)
        bigBlock(4, 4, item)

        heatedReactionPosition = position(4, 0, 4)

        val source = part(2, 4, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

        part(3, 4, WIRE)
        part(5, 4, WIRE)
        part(6, 4, Eln2BasicComponents.GROUND_PART)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0
        }

        return level.getBlockEntity(heatedReactionPosition) as HeatedReactionBlockEntity
    }

    private val CONTROLLED_ATMOSPHERE_FURNACE = Scene(
        "controlled_atmosphere_furnace",
        listOf(
            Shot("cold", Vec3(5.9, 1.9, 6.6), Vec3(4.5, 0.6, 4.5), 20),
            Shot("treating", Vec3(5.9, 1.9, 6.6), Vec3(4.5, 0.6, 4.5), 140),
            Shot("tube", Vec3(4.5, 1.2, 6.0), Vec3(4.5, 0.7, 4.5), 10),
            Shot("back", Vec3(2.9, 2.0, 2.4), Vec3(4.5, 0.6, 4.5), 10),
            Shot("menu", Vec3(5.9, 1.9, 6.6), Vec3(4.5, 0.6, 4.5), 20) { useBlock(it, heatedReactionPosition) }
        )
    ) {
        val furnace = heatedReaction(Eln2Processing.CONTROLLED_ATMOSPHERE_FURNACE_BLOCK.item.get())
        var ticks = 0

        return@Scene {
            if (ticks++ == 30) {
                furnace.inventory.setStackInSlot(ReactionInventory.INPUT, ItemStack(Eln2Ingredients.SILICON.get(), 16))

                listOf(Eln2ForgeFluids.TRICHLOROSILANE_GAS.get(), Eln2ForgeFluids.HYDROGEN.get()).forEach {
                    furnace.tanks.pipeHandler.fill(FluidStack(it, 6000), IFluidHandler.FluidAction.EXECUTE)
                }

                furnace.cell.temperature = Quantity(1375.0, KELVIN)
            }
        }
    }

    private val CRYSTAL_PULLER = Scene(
        "crystal_puller",
        listOf(
            Shot("cold", Vec3(6.6, 2.4, 7.6), Vec3(4.5, 1.0, 4.5), 20),
            Shot("growing", Vec3(6.6, 2.4, 7.6), Vec3(4.5, 1.0, 4.5), 700),
            Shot("melt", Vec3(4.7, 1.0, 6.2), Vec3(4.5, 0.6, 4.5), 10),
            Shot("crystal", Vec3(4.9, 1.7, 6.2), Vec3(4.5, 1.1, 4.5), 700),
            Shot("back", Vec3(2.4, 2.6, 2.2), Vec3(4.5, 1.0, 4.5), 10),
            Shot("menu", Vec3(6.6, 2.4, 7.6), Vec3(4.5, 1.0, 4.5), 20) { useBlock(it, heatedReactionPosition) }
        )
    ) {
        val puller = heatedReaction(Eln2Processing.CRYSTAL_PULLER_BLOCK_ITEM.get())
        var ticks = 0

        return@Scene {
            if (ticks++ == 30) {
                puller.inventory.setStackInSlot(
                    ReactionInventory.INPUT, ItemStack(Eln2Ingredients.POLYSILICON.get(), 16)
                )
                puller.inventory.setStackInSlot(
                    ReactionInventory.CATALYST, ItemStack(Eln2Ingredients.PHOSPHORUS_DUST.get(), 4)
                )
                puller.cell.temperature = Quantity(1712.0, KELVIN)
            }
        }
    }

    private fun SceneBuilder.airMachine(x: Int, z: Int, item: Item, potential: Double): AirMachineBlockEntity {
        bigBlock(x, z, item)

        val source = part(x - 2, z, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

        part(x - 1, z, WIRE)
        part(x + 1, z, WIRE)
        part(x + 2, z, Eln2BasicComponents.GROUND_PART)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = potential
        }

        return level.getBlockEntity(position(x, 0, z)) as AirMachineBlockEntity
    }

    private val BIRKELAND_EYDE = Scene(
        "birkeland_eyde",
        listOf(
            Shot("overview", Vec3(9.0, 4.0, 13.2), Vec3(6.4, 1.3, 6.4), 80),
            Shot("horns", Vec3(4.9, 2.1, 10.4), Vec3(3.5, 1.7, 7.5), 10),
            Shot("tubes", Vec3(4.4, 1.0, 9.4), Vec3(3.5, 0.6, 7.5), 10),
            Shot("disc", Vec3(10.6, 2.1, 11.2), Vec3(9.5, 1.5, 6.5), 10),
            Shot("cabinet", Vec3(10.7, 1.2, 9.6), Vec3(9.5, 0.6, 7.5), 10),
            Shot("behind", Vec3(13.0, 3.6, 1.6), Vec3(9.0, 1.2, 6.0), 10)
        )
    ) {
        floor(13, 13)

        val machines = listOf(
            airMachine(3, 7, Eln2Chemistry.PRIMITIVE_BIRKELAND_EYDE_BLOCK_ITEM.get(), 240.0),
            airMachine(9, 7, Eln2Chemistry.BIRKELAND_EYDE_BLOCK_ITEM.get(), 400.0)
        )

        return@Scene {
            machines.forEach { machine ->
                machine.tanks.forEach { it.drain(16000, IFluidHandler.FluidAction.EXECUTE) }
            }
        }
    }

    private val GAS_MACHINES = Scene(
        "gas_machines",
        listOf(
            Shot("overview", Vec3(9.4, 3.8, 12.4), Vec3(6.2, 1.3, 6.8), 80),
            Shot("separator", Vec3(4.6, 2.2, 10.6), Vec3(3.4, 1.2, 7.0), 10),
            Shot("column", Vec3(8.2, 2.0, 9.9), Vec3(7.5, 1.4, 7.5), 10),
            Shot("sight_glass", Vec3(7.7, 1.3, 8.9), Vec3(7.5, 1.1, 7.5), 5),
            Shot("oven", Vec3(11.2, 1.6, 9.8), Vec3(10.5, 1.0, 7.5), 10),
            Shot("behind", Vec3(1.4, 3.0, 3.2), Vec3(6.0, 1.0, 7.0), 10)
        )
    ) {
        floor(13, 13)

        val separator = airMachine(3, 7, Eln2Chemistry.AIR_SEPARATOR_BLOCK_ITEM.get(), 240.0)

        bigBlock(7, 7, Eln2Chemistry.ABSORPTION_COLUMN_BLOCK_ITEM.get())
        bigBlock(10, 7, Eln2Chemistry.HYDROGEN_CHLORIDE_OVEN_BLOCK_ITEM.get())

        val column = level.getBlockEntity(position(7, 0, 7)) as FluidReactorBlockEntity
        val oven = level.getBlockEntity(position(10, 0, 7)) as HydrogenChlorideOvenBlockEntity

        fun FluidReactorBlockEntity.supply(vararg fluids: Fluid) {
            fluids.forEach { tanks.pipeHandler.fill(FluidStack(it, 2000), IFluidHandler.FluidAction.EXECUTE) }
            tanks.pipeHandler.drain(16000, IFluidHandler.FluidAction.EXECUTE)
        }

        return@Scene {
            separator.tanks.forEach { it.drain(16000, IFluidHandler.FluidAction.EXECUTE) }
            column.supply(Eln2ForgeFluids.NITROGEN_DIOXIDE.get(), Fluids.WATER)
            oven.supply(Eln2ForgeFluids.HYDROGEN.get(), Eln2ForgeFluids.CHLORINE.get())
            oven.ignite()
        }
    }

    private val KILN_AND_REACTOR = Scene(
        "kiln_and_reactor",
        listOf(
            Shot("overview", Vec3(9.6, 4.0, 12.6), Vec3(6.2, 1.2, 6.2), 80),
            Shot("kiln", Vec3(6.6, 3.0, 10.6), Vec3(3.6, 1.0, 6.4), 10),
            Shot("window", Vec3(4.2, 1.7, 9.6), Vec3(3.5, 1.1, 7.8), 10),
            Shot("kiln_side", Vec3(7.4, 1.4, 7.0), Vec3(3.6, 0.9, 6.6), 10),
            Shot("reactor", Vec3(8.4, 2.2, 10.6), Vec3(9.5, 1.5, 7.5), 10),
            Shot("beds", Vec3(9.3, 1.9, 9.4), Vec3(9.5, 1.7, 7.5), 10),
            Shot("behind", Vec3(12.0, 3.4, 2.4), Vec3(6.4, 1.0, 6.6), 10)
        )
    ) {
        floor(13, 13)

        bigBlock(3, 7, Eln2Chemistry.ROTARY_KILN_BLOCK_ITEM.get())
        part(3, 8, Eln2Kinetic.HAND_CRANK_PART, FacingDirection.NORTH)

        val kiln = level.getBlockEntity(position(3, 0, 7)) as RotaryKilnBlockEntity
        val reactor = catalyticReactor(9, 7)

        kiln.inventory.setStackInSlot(ReactionInventory.INPUT, ItemStack(Eln2Ingredients.MAGNETITE_DUST.get(), 64))

        kiln.inventory.setStackInSlot(
            ReactionInventory.CATALYST, ItemStack(Eln2Ingredients.SODIUM_CARBONATE_DUST.get(), 8)
        )

        return@Scene {
            kiln.cell.graph.runSuspended {
                kiln.cell.kinetic.node.angularVelocity = !kiln.options.ratedAngularVelocity
                kiln.cell.thermal.thermalBody.temperature = Quantity(1150.0, KELVIN)
            }

            reactor.tanks.pipeHandler.fill(
                FluidStack(Eln2ForgeFluids.SULFUR_DIOXIDE.get(), 2000), IFluidHandler.FluidAction.EXECUTE
            )

            reactor.tanks.pipeHandler.fill(
                FluidStack(Eln2ForgeFluids.OXYGEN.get(), 1000), IFluidHandler.FluidAction.EXECUTE
            )

            reactor.tanks.pipeHandler.drain(16000, IFluidHandler.FluidAction.EXECUTE)
        }
    }

    private val CERAMICS = Scene(
        "ceramics",
        listOf(
            Shot("overview", Vec3(9.8, 4.6, 13.0), Vec3(6.2, 0.9, 6.4), 100),
            Shot("furnace", Vec3(6.6, 2.8, 10.4), Vec3(4.2, 0.9, 6.4), 10),
            Shot("heap", Vec3(5.4, 2.6, 7.6), Vec3(4.0, 0.9, 5.6), 10),
            Shot("behind", Vec3(1.2, 2.2, 2.6), Vec3(4.4, 0.7, 5.8), 10),
            Shot("press", Vec3(10.2, 2.2, 10.6), Vec3(11.4, 1.5, 7.5), 10),
            Shot("mold", Vec3(11.0, 1.9, 9.2), Vec3(11.5, 1.4, 7.5), 10)
        )
    ) {
        floor(16, 13)

        val furnace = heatedMachine(4, 7, Eln2Chemistry.ACHESON_FURNACE_BLOCK_ITEM.get(), 400.0, 2350.0)
        val press = heatedMachine(11, 7, Eln2Chemistry.HOT_PRESS_BLOCK_ITEM.get(), 240.0, 2350.0)

        furnace.inventory.setStackInSlot(ReactionInventory.INPUT, ItemStack(Items.SAND, 64))
        furnace.inventory.setStackInSlot(ReactionInventory.CATALYST, ItemStack(Eln2Ingredients.COKE.get(), 64))

        press.inventory.setStackInSlot(
            ReactionInventory.INPUT, ItemStack(Eln2Ingredients.BORON_CARBIDE.get(), 64)
        )

        press.inventory.setStackInSlot(
            ReactionInventory.CATALYST, ItemStack(Eln2Ingredients.GRAPHITE_MOLD.get())
        )

        return@Scene null
    }

    private var coatingChamberPosition = BlockPos.ZERO

    private val CABLES = Scene(
        "cables",
        listOf(
            Shot("overview", Vec3(4.5, 3.2, 8.4), Vec3(4.5, 0.2, 4.0), 60),
            Shot("close", Vec3(6.6, 1.5, 6.0), Vec3(4.8, 0.1, 4.0), 10)
        )
    ) {
        floor(10, 9)

        val silicone = Eln2Wires.SILICONE_INSULATED_COPPER_ELECTRICAL_WIRE.part

        listOf(3 to WIRE, 5 to silicone).forEach { (z, cable) ->
            for (x in 2..7) {
                part(x, z, cable)
            }
        }

        part(4, 4, silicone)
        level.setBlockAndUpdate(position(8, 0, 5), Blocks.STONE_BRICKS.defaultBlockState())
        part(7, 5, silicone, face = Direction.WEST)

        return@Scene null
    }

    private fun SceneBuilder.signalReference(x: Int, z: Int, value: Double) {
        val reference = part(x, z, Eln2Signal.SIGNAL_REFERENCE_PART)

        reference.graph().runSuspended {
            reference.cellAs<SignalReferenceCell>().value = value
        }
    }

    private fun SceneBuilder.flowLine(z: Int, fluid: Fluid, device: Block): BlockEntity {
        val pipe = Eln2ForgeFluids.FLUID_PIPE_BLOCK.block.get().defaultBlockState()
        val tank = Eln2ForgeFluids.IRON_TANK.blockAndItem.item.get()

        listOf(2, 10).forEach { bigBlock(it, z, tank) }
        listOf(3, 4, 5, 7, 8, 9).forEach { level.setBlockAndUpdate(position(it, 0, z), pipe) }

        level.getBlockEntity(position(2, 0, z))!!
            .getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.EAST)
            .ifPresent { it.fill(FluidStack(fluid, 4000), IFluidHandler.FluidAction.EXECUTE) }

        return cellBlock(6, z, device)
    }

    private val FLOW_CONTROL = Scene(
        "flow_control",
        listOf(
            Shot("overview", Vec3(8.6, 5.2, 14.2), Vec3(6.4, 0.3, 6.4), 100),
            Shot("valve", Vec3(7.9, 2.0, 5.3), Vec3(6.5, 0.5, 3.4), 10),
            Shot("meter", Vec3(7.7, 2.1, 8.9), Vec3(6.5, 0.6, 7.3), 10),
            Shot("controller", Vec3(7.7, 2.1, 12.9), Vec3(6.5, 0.6, 11.3), 10),
            Shot("controller_behind", Vec3(5.2, 2.1, 9.4), Vec3(6.5, 0.6, 11.6), 10)
        )
    ) {
        floor(13, 15)

        flowLine(3, Eln2ForgeFluids.DIESEL.get(), Eln2FlowControl.SIGNAL_VALVE_BLOCK.block.get())
        flowLine(7, Eln2ForgeFluids.KEROSENE.get(), Eln2FlowControl.FLOW_METER_BLOCK.block.get())

        val controller = flowLine(
            11, Fluids.WATER, Eln2FlowControl.FLOW_CONTROLLER_BLOCK.block.get()
        ) as FlowControllerBlockEntity

        controller.cell.fullScale = 20.0
        signalReference(6, 4, 80.0)
        signalReference(6, 12, 60.0)
        listOf(6, 10).forEach { part(6, it, Eln2Signal.NIXIE_DISPLAY_PART) }

        return@Scene null
    }

    private var cobblestoneGeneratorPosition = BlockPos.ZERO

    private val COBBLESTONE_GENERATOR = Scene(
        "cobblestone_generator",
        listOf(
            Shot("overview", Vec3(8.4, 3.4, 9.6), Vec3(6.0, 0.4, 5.6), 160),
            Shot("kinetic", Vec3(4.6, 2.1, 7.4), Vec3(3.5, 0.7, 5.5), 10),
            Shot("electric", Vec3(9.9, 2.2, 7.3), Vec3(8.5, 0.7, 5.5), 10),
            Shot("above", Vec3(8.4, 2.4, 6.1), Vec3(8.5, 0.7, 5.5), 10),
            Shot("behind", Vec3(7.2, 1.9, 3.4), Vec3(8.5, 0.6, 5.5), 10),
            Shot("menu", Vec3(9.9, 2.2, 7.3), Vec3(8.5, 0.7, 5.5), 30) { useBlock(it, cobblestoneGeneratorPosition) }
        )
    ) {
        floor(13, 11)

        val kinetic = Eln2Processing.COBBLESTONE_GENERATOR_PRIMITIVE_KINETIC.blockAndItem.item.get()
        val electric = Eln2Processing.COBBLESTONE_GENERATOR_BRUSHED_DC_MOTOR.blockAndItem.item.get()

        cobblestoneGeneratorPosition = position(8, 0, 5)
        bigBlock(3, 5, kinetic)
        bigBlock(8, 5, electric)
        level.setBlockAndUpdate(position(3, 0, 4), Blocks.BARREL.defaultBlockState())

        val source = part(6, 5, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

        part(7, 5, WIRE)
        part(9, 5, WIRE)
        part(10, 5, Eln2BasicComponents.GROUND_PART)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 50.0
        }

        val crank = part(2, 5, Eln2Kinetic.HAND_CRANK_PART, FacingDirection.EAST).cellAs<HandCrankCell>()

        return@Scene {
            crank.push(false)
        }
    }

    private val THIN_FILMS = Scene(
        "thin_films",
        listOf(
            Shot("overview", Vec3(9.4, 4.2, 13.0), Vec3(6.4, 0.9, 6.6), 100),
            Shot("evaporation", Vec3(3.3, 2.3, 10.2), Vec3(4.5, 1.2, 7.5), 10),
            Shot("sputtering", Vec3(8.4, 2.3, 10.2), Vec3(9.5, 1.2, 7.5), 10),
            Shot("behind", Vec3(3.2, 2.4, 4.8), Vec3(4.5, 1.1, 7.5), 10),
            Shot("panels", Vec3(6.5, 3.2, 13.6), Vec3(6.5, 0.2, 11.0), 10),
            Shot("menu", Vec3(8.4, 2.3, 10.2), Vec3(9.5, 1.2, 7.5), 30) { useBlock(it, coatingChamberPosition) }
        )
    ) {
        floor(15, 14)
        coatingChamberPosition = position(9, 0, 7)

        val evaporating = heatedMachine(4, 7, Eln2ThinFilms.COATING_CHAMBER_BLOCK_ITEM.get(), 240.0, 1450.0)
        val sputtering = heatedMachine(9, 7, Eln2ThinFilms.COATING_CHAMBER_BLOCK_ITEM.get(), 240.0, 580.0)

        evaporating.inventory.setStackInSlot(
            ReactionInventory.INPUT, ItemStack(Eln2Ingredients.DOPED_WAFER.get(), 64)
        )

        evaporating.inventory.setStackInSlot(
            ReactionInventory.CATALYST, ItemStack(Eln2Ingredients.ALUMINIUM_INGOT.get(), 16)
        )

        sputtering.inventory.setStackInSlot(
            ReactionInventory.INPUT, ItemStack(Eln2Ingredients.PASSIVATED_WAFER.get(), 64)
        )

        sputtering.inventory.setStackInSlot(
            ReactionInventory.CATALYST, ItemStack(Eln2Ingredients.TITANIUM_INGOT.get(), 16)
        )

        listOf(
            Eln2Solar.PHOTOVOLTAIC_PANEL_PART,
            Eln2Solar.COATED_PHOTOVOLTAIC_PANEL_PART,
            Eln2Solar.PASSIVATED_PHOTOVOLTAIC_PANEL_PART
        ).forEachIndexed { index, panel ->
            for (z in 10..11) {
                part(4 + 2 * index, z, panel)
                part(5 + 2 * index, z, panel)
            }
        }

        return@Scene {
            sputtering.tanks.pipeHandler.fill(
                FluidStack(Eln2ForgeFluids.ARGON.get(), 4000), IFluidHandler.FluidAction.EXECUTE
            )
        }
    }

    private var moltenSaltPotPosition = BlockPos.ZERO

    private val LIGHT_METALS = Scene(
        "light_metals",
        listOf(
            Shot("overview", Vec3(10.6, 4.4, 13.2), Vec3(6.6, 0.9, 6.4), 100),
            Shot("pots", Vec3(6.8, 3.2, 10.6), Vec3(4.4, 0.8, 6.4), 10),
            Shot("bath", Vec3(4.6, 2.9, 8.2), Vec3(4.5, 0.9, 5.8), 10),
            Shot("frozen", Vec3(6.7, 2.9, 8.2), Vec3(6.5, 0.9, 5.8), 10),
            Shot("behind", Vec3(1.4, 2.6, 2.2), Vec3(4.6, 0.8, 6.0), 10),
            Shot("furnace", Vec3(9.8, 2.4, 11.6), Vec3(11.4, 1.6, 7.4), 10),
            Shot("arc", Vec3(11.8, 1.7, 9.4), Vec3(12.5, 1.6, 7.5), 10),
            Shot("menu", Vec3(5.2, 2.6, 10.4), Vec3(5.5, 0.9, 7.2), 30) {
                useBlock(it, moltenSaltPotPosition)
            }
        )
    ) {
        floor(16, 13)
        moltenSaltPotPosition = position(5, 0, 7)

        val source = part(2, 7, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

        part(3, 7, WIRE)

        val pots = (4..6).map { x ->
            bigBlock(x, 7, Eln2Metallurgy.MOLTEN_SALT_POT_BLOCK_ITEM.get())
            level.getBlockEntity(position(x, 0, 7)) as MoltenSaltPotBlockEntity
        }

        part(7, 7, WIRE)
        part(8, 7, Eln2BasicComponents.GROUND_PART)

        pots.forEach { it.process.inventory.fillForAluminium() }

        val furnace = heatedMachine(12, 7, Eln2Metallurgy.VACUUM_ARC_FURNACE_BLOCK_ITEM.get(), 400.0, 2100.0)

        furnace.inventory.setStackInSlot(
            ReactionInventory.INPUT, ItemStack(Eln2Ingredients.TITANIUM_SPONGE.get(), 64)
        )

        return@Scene {
            source.graph().runSuspended {
                source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0

                pots.take(2).forEach {
                    it.cell.bath.meltingTemperature = Quantity(1233.0, KELVIN)
                    it.cell.bath.meltCompletely()
                }
            }
        }
    }

    private fun MoltenSaltPotInventory.fillForAluminium() {
        setStackInSlot(MoltenSaltPotInventory.SALT, ItemStack(Eln2Ingredients.CRYOLITE.get(), 4))
        setStackInSlot(MoltenSaltPotInventory.FEED, ItemStack(Eln2Ingredients.ALUMINA.get(), 64))
        setStackInSlot(MoltenSaltPotInventory.ANODE, ItemStack(Eln2Ingredients.CARBON_ANODE.get(), 8))
    }

    private fun SceneBuilder.heatedMachine(
        x: Int,
        z: Int,
        item: Item,
        potential: Double,
        temperature: Double
    ): HeatedReactionBlockEntity {
        bigBlock(x, z, item)

        val source = part(x - 2, z, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)
        val machine = level.getBlockEntity(position(x, 0, z)) as HeatedReactionBlockEntity

        part(x - 1, z, WIRE)
        part(x + 1, z, WIRE)
        part(x + 2, z, Eln2BasicComponents.GROUND_PART)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = potential
            machine.cell.temperature = Quantity(temperature, KELVIN)
        }

        return machine
    }

    private fun SceneBuilder.catalyticReactor(x: Int, z: Int): HeatedReactionBlockEntity {
        val reactor = heatedMachine(x, z, Eln2Chemistry.CATALYTIC_REACTOR_BLOCK_ITEM.get(), 240.0, 720.0)

        reactor.inventory.setStackInSlot(
            ReactionInventory.CATALYST, ItemStack(Eln2Ingredients.VANADIUM_PENTOXIDE.get())
        )

        return reactor
    }

    private var heavyAssemblyStationPosition = BlockPos.ZERO

    private val HEAVY_ASSEMBLY_STATION = Scene(
        "heavy_assembly_station",
        listOf(
            Shot("overview", Vec3(10.2, 4.2, 12.0), Vec3(6.5, 0.9, 6.4), 100),
            Shot("arc", Vec3(8.6, 2.4, 8.6), Vec3(6.5, 1.0, 6.0), 10),
            Shot("behind", Vec3(2.6, 3.0, 2.6), Vec3(6.5, 0.9, 6.2), 30),
            Shot("cabinet", Vec3(5.4, 1.7, 10.4), Vec3(6.5, 0.6, 7.5), 10),
            Shot("menu", Vec3(8.6, 2.4, 10.6), Vec3(6.5, 0.9, 7.0), 30) {
                useBlock(it, heavyAssemblyStationPosition)
            }
        )
    ) {
        floor(13, 13)
        bigBlock(6, 7, Eln2Processing.HEAVY_ASSEMBLY_STATION_BLOCK_ITEM.get())

        heavyAssemblyStationPosition = position(6, 0, 7)

        val station = level.getBlockEntity(heavyAssemblyStationPosition) as HeavyAssemblyStationBlockEntity
        val source = part(4, 7, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

        part(5, 7, WIRE)
        part(7, 7, WIRE)
        part(8, 7, Eln2BasicComponents.GROUND_PART)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0
        }

        station.rods.setStackInSlot(0, ItemStack(Eln2Processing.WELDING_ROD.get(), 32))
        station.inventory.setStackInSlot(0, ItemStack(Eln2Ingredients.STEEL_TUBE.get(), 32))
        station.inventory.setStackInSlot(1, ItemStack(Eln2Ingredients.STEEL_PLATE.get(), 16))

        station.selectJob(
            HeavyAssemblyStationBlockEntity.jobs(level).indexOfFirst {
                it.output.`is`(Eln2Ingredients.STEEL_FRAME.get())
            }
        )

        return@Scene null
    }

    private var arcFurnacePosition = BlockPos.ZERO

    private fun openArcFurnace(minecraft: Minecraft) {
        val server = minecraft.singleplayerServer!!

        server.execute {
            ArcFurnaceBlock.openMenu(server.overworld(), arcFurnacePosition, server.playerList.players.first())
        }
    }

    private val ARC_FURNACE = Scene(
        "arc_furnace",
        listOf(
            Shot("cold", Vec3(10.6, 4.4, 11.6), Vec3(5.6, 1.2, 5.0), 100),
            Shot("melting", Vec3(10.6, 4.4, 11.6), Vec3(5.6, 1.2, 5.0), 60),
            Shot("panel", Vec3(6.8, 2.4, 9.6), Vec3(5.4, 1.1, 7.0), 20),
            Shot("roof", Vec3(3.0, 4.6, 2.2), Vec3(5.6, 2.0, 5.6), 20),
            Shot("door", Vec3(1.6, 1.8, 6.4), Vec3(5.0, 1.0, 5.0), 20),
            Shot("menu", Vec3(6.8, 2.4, 9.6), Vec3(5.4, 1.1, 7.0), 30, ::openArcFurnace)
        )
    ) {
        floor(12, 12)
        bigBlock(5, 7, Eln2Processing.ARC_FURNACE_BLOCK_ITEM.get())

        arcFurnacePosition = position(5, 0, 7)

        val furnace = level.getBlockEntity(arcFurnacePosition) as ArcFurnaceBlockEntity
        val source = part(3, 7, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)

        part(4, 7, WIRE)
        part(6, 7, WIRE)
        part(7, 7, Eln2BasicComponents.GROUND_PART)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = 240.0
        }

        for (slot in ArcFurnaceInventory.ELECTRODE_SLOTS) {
            furnace.inventory.setStackInSlot(slot, ItemStack(Eln2Processing.GRAPHITE_ELECTRODE.get()))
        }

        var ticks = 0

        return@Scene {
            if (ticks++ == 110) {
                furnace.inventory.setStackInSlot(0, ItemStack(Items.IRON_INGOT, 24))
                furnace.inventory.setStackInSlot(1, ItemStack(Eln2Ingredients.COKE.get(), 5))
                furnace.inventory.setStackInSlot(ArcFurnaceInventory.OUTPUT_SLOT, ItemStack(Eln2Ingredients.STEEL_INGOT.get(), 16))

                furnace.cell.graph.runSuspended {
                    furnace.cell.hearth.temperature = Eln2Processing.ARC_FURNACE_OPTIONS.workingTemperature
                }
            }
        }
    }

    val ALL = listOf(
        RotationAudit.SCENE,
        RotationAudit.PAUSE_SCENE,
        DRIVETRAIN,
        WATER_WHEEL,
        PUMPJACK,
        FLARE_STACK,
        GAS_WELLHEAD,
        DIESEL_ENGINE,
        GAS_TURBINE,
        ALTERNATOR,
        MINING_RIG,
        CENTRIFUGAL_PUMP,
        FUEL_BURNER,
        HEATERS_AND_BRAKE,
        CONVERTER_STATION,
        GRID_SWITCH,
        LARGE_TANK,
        GAS_STORAGE,
        FUEL_CELLS,
        OSCILLOSCOPE,
        INSTRUMENTS,
        TESLA_COIL,
        TESLA_COIL_ROD,
        TRANSPORTER,
        CRUCIBLE_FURNACE,
        HEAVY_ASSEMBLY_STATION,
        STIRRED_REACTOR,
        STEAM_CRACKER,
        STEAM_POWER,
        CONTROLLED_ATMOSPHERE_FURNACE,
        CRYSTAL_PULLER,
        BIRKELAND_EYDE,
        GAS_MACHINES,
        KILN_AND_REACTOR,
        CERAMICS,
        LIGHT_METALS,
        THIN_FILMS,
        FLOW_CONTROL,
        COBBLESTONE_GENERATOR,
        CABLES,
        ARC_FURNACE,
        BASIC_DC_MOTOR,
        INDUSTRIAL_DC_MOTOR,
        FUEL_LEAK,
        VARIABLE_SPEED_MOTOR,
        CONVEYOR_BELT,
        SORTING_BELT,
        ASSEMBLER,
        TELEMETRY,
        AGRICULTURE,
        HARVESTER,
        FRACTIONATION,
        EXOSKELETON,
        METAL_EQUIPMENT,
        STIRLING_ENGINE,
        COOLING_FAN,
        COOLING_FAN_LIFT,
        KINETIC_COOLING_FAN,
        SUCTION_COLLECTOR,
        RF_EXPORTER,
        INDUSTRIAL_BATTERY,
        BATTERY_CONTROLLER,
        DIAMOND_PRESS,
        CHAINSAW,
        MINERS_HELMET,
        DIVING_GEAR,
        PLATE_CARRIER,
        BUCKET_ELEVATOR,
        BUGGY,
        BUGGY_NIGHT,
        BUGGY_HILL,
        BUGGY_BANK,
        FLASHLIGHT,
        HAND_TOOLS,
        GRID_POLE,
        POWER_POLES,
        WALL_CABLES,
        WALL_CABLE_PREVIEW,
        TOWER_CULLING,
        SIGNAL_DEVICES,
        SMALL_DEVICES,
        ITEMS,
        CREATIVE_TABS,
        TOOLTIPS,
        SCREWDRIVER_BOX,
        RECIPE_PAGES,
        MACHINE_MENUS,
        LANDING_PARTICLES,
        RECIPE_TRANSFER,
        ADVANCEMENTS,
        DEPOSIT
    ) + GunScenes.ALL + GunSoundScenes.ALL + VehicleScenes.ALL + MachineScenes.ALL + HandbookScenes.ALL +
        ToolScenes.ALL + VillageScenes.ALL + SulfurSpringScenes.ALL + PowerGridScenes.ALL
}
