package org.eln2.mc.gametest

import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.world.InteractionHand
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraftforge.common.capabilities.ForgeCapabilities
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.sim.kinetic.KineticNode
import org.eln2.mc.MODID
import org.eln2.mc.common.blocks.foundation.CellBlockEntity
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.cells.foundation.addPre
import org.eln2.mc.common.content.ClutchCell
import org.eln2.mc.common.content.DcMotorCell
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.HandCrankCell
import org.eln2.mc.common.content.MultiJointCell
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.content.processing.KineticProcessingCell
import org.eln2.mc.common.parts.PartRegistry
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.common.parts.foundation.PartUseInfo
import org.eln2.mc.extensions.data3D
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.FacingDirection
import kotlin.math.abs

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object DrivetrainGameTests {
    private const val FLYWHEEL_INERTIA = 0.5 * 1000.0 * 0.44 * 0.44
    private const val FLYWHEEL_BURST_VELOCITY = 50.0 * 2.0 * Math.PI
    private const val CRANK_FREE_VELOCITY = 18.0

    private val STRAIGHT_JOINT get() = Eln2Kinetic.PRIMITIVE_STANDARD_IRON_STRAIGHT_JOINT.partInfo

    private fun GameTestHelper.placeMotor(z: Int, potential: Double): Part {
        val source = placePart(5, z, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        placePart(6, z, ELECTRICAL_WIRE_ITEM)
        val motor = placePart(7, z, Eln2Kinetic.BASIC_DC_MOTOR_PART, FacingDirection.NORTH)
        placePart(8, z, ELECTRICAL_WIRE_ITEM)
        placePart(9, z, GROUND_ITEM)
        source.setSourcePotential(potential)

        return motor
    }

    private fun Part.setReference(value: Double) {
        graph().runSuspended {
            cellAs<SignalReferenceCell>().value = value
        }
    }

    private fun Part.motorNode() = cellAs<DcMotorCell>().kinetic.node

    private fun Part.shaftNode(direction: Base6Direction3d): KineticNode =
        cellAs<MultiJointCell>().kinetic.nodes[direction.data3D] ?: gameTestFail("No shaft on $direction")

    private fun Part.flywheelNode() = cellAs<FlywheelCell>().kinetic.node

    private fun <T> Part.read(action: () -> T) = graph().runSuspended { action() }

    private fun checkGearbox(helper: GameTestHelper, gearbox: PartRegistry.PartRegistryItem, ratio: Double) {
        val motor = helper.placeMotor(10, 10.0)
        val box = helper.placePart(7, 9, gearbox, FacingDirection.NORTH)
        val output = helper.placePart(7, 8, STRAIGHT_JOINT, FacingDirection.NORTH)

        checkConnected(motor, box)
        checkConnected(box, output)

        helper.startSequence()
            .thenExecuteAfter(80) {
                val (motorSpeed, outputSpeed) = motor.read {
                    Pair(motor.motorNode().angularVelocity, output.shaftNode(Base6Direction3d.Back).angularVelocity)
                }

                checkThat(abs(motorSpeed) > 1.0) {
                    "The motor did not spin, speed $motorSpeed"
                }

                checkClose(ratio, abs(outputSpeed / motorSpeed), ratio * 0.01, "Speed ratio")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun gearboxDoublesTheSpeedTowardsItsFastSide(helper: GameTestHelper) {
        checkGearbox(helper, Eln2Kinetic.IRON_GEARBOX_2.partInfo, 2.0)
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun gearboxQuadruplesTheSpeedTowardsItsFastSide(helper: GameTestHelper) {
        checkGearbox(helper, Eln2Kinetic.IRON_GEARBOX_4.partInfo, 4.0)
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun reversedGearboxReducesTheSpeed(helper: GameTestHelper) {
        val motor = helper.placeMotor(10, 10.0)
        helper.placePart(7, 9, Eln2Kinetic.IRON_GEARBOX_4.partInfo, FacingDirection.SOUTH)
        val output = helper.placePart(7, 8, STRAIGHT_JOINT, FacingDirection.NORTH)

        helper.startSequence()
            .thenExecuteAfter(80) {
                val ratio = motor.read {
                    output.shaftNode(Base6Direction3d.Back).angularVelocity / motor.motorNode().angularVelocity
                }

                checkClose(0.25, abs(ratio), 0.0025, "Speed ratio")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun flywheelTurnsItsLostEnergyIntoHeat(helper: GameTestHelper) {
        val flywheel = helper.placePart(7, 7, Eln2Kinetic.IRON_FLYWHEEL_PART)
        val speed = 100.0

        val heatBefore = flywheel.read {
            flywheel.flywheelNode().angularVelocity = speed
            flywheel.flywheelNode().heatFromFriction
        }

        helper.startSequence()
            .thenExecuteAfter(100) {
                val (energy, heat) = flywheel.read {
                    Pair(flywheel.flywheelNode().kineticEnergy, flywheel.flywheelNode().heatFromFriction - heatBefore)
                }

                val initialEnergy = 0.5 * FLYWHEEL_INERTIA * speed * speed

                checkThat(heat > 0.0) {
                    "The flywheel lost no energy to friction"
                }

                checkThat(energy > initialEnergy * 0.95) {
                    "The flywheel lost too much energy, $energy J remain of $initialEnergy J"
                }

                checkClose(initialEnergy, energy + heat, initialEnergy * 1e-4, "Kinetic energy and heat")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun flywheelKeepsTheShaftTurningWithoutPower(helper: GameTestHelper) {
        val flywheel = helper.placePart(7, 9, Eln2Kinetic.IRON_FLYWHEEL_PART)
        val joint = helper.placePart(7, 8, STRAIGHT_JOINT)

        checkConnected(flywheel, joint)

        flywheel.read {
            flywheel.flywheelNode().angularVelocity = 50.0
        }

        helper.startSequence()
            .thenExecuteAfter(100) {
                val (flywheelSpeed, jointSpeed) = flywheel.read {
                    Pair(
                        flywheel.flywheelNode().angularVelocity,
                        joint.shaftNode(Base6Direction3d.Back).angularVelocity
                    )
                }

                checkThat(abs(flywheelSpeed) > 45.0) {
                    "The flywheel slowed down to $flywheelSpeed rad/s"
                }

                checkClose(abs(flywheelSpeed), abs(jointSpeed), 0.1, "Speed of the joined shaft")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun flywheelBurstsAboveItsRatedSpeed(helper: GameTestHelper) {
        val position = arenaPosition(7, 7)
        val flywheel = helper.placePart(7, 7, Eln2Kinetic.IRON_FLYWHEEL_PART)

        flywheel.read {
            flywheel.flywheelNode().angularVelocity = FLYWHEEL_BURST_VELOCITY * 1.1
        }

        helper.succeedWhen {
            checkThat(helper.partOrNullAt(position) == null) {
                "The flywheel has not burst"
            }
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    @JvmStatic
    fun flywheelBelowItsRatedSpeedSurvives(helper: GameTestHelper) {
        val flywheel = helper.placePart(7, 7, Eln2Kinetic.IRON_FLYWHEEL_PART)

        flywheel.read {
            flywheel.flywheelNode().angularVelocity = FLYWHEEL_BURST_VELOCITY * 0.95
        }

        helper.startSequence()
            .thenExecuteAfter(80) {
                checkThat(helper.partOrNullAt(arenaPosition(7, 7)) != null) {
                    "The flywheel burst below its rated speed"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun steelFlywheelSurvivesMoreThanAnIronOne(helper: GameTestHelper) {
        val position = arenaPosition(7, 7)
        val flywheel = helper.placePart(7, 7, Eln2Kinetic.STEEL_FLYWHEEL_PART)

        fun spin(revolutionsPerSecond: Double) = flywheel.read {
            flywheel.flywheelNode().angularVelocity = revolutionsPerSecond * 2.0 * Math.PI
        }

        spin(90.0)

        helper.startSequence()
            .thenExecuteAfter(40) {
                checkThat(helper.partOrNullAt(position) != null) {
                    "The steel flywheel burst at 90 revolutions per second"
                }

                spin(100.0)
            }
            .thenExecuteAfter(40) {
                checkThat(helper.partOrNullAt(position) == null) {
                    "The steel flywheel has not burst at 100 revolutions per second"
                }
            }
            .thenSucceed()
    }

    private fun GameTestHelper.twistJoint(x: Int, joint: PartRegistry.PartRegistryItem, torque: Double) {
        val first = placePart(x, 8, Eln2Kinetic.STEEL_FLYWHEEL_PART)
        val middle = placePart(x, 7, joint)
        val second = placePart(x, 6, Eln2Kinetic.STEEL_FLYWHEEL_PART)

        checkConnected(first, middle)
        checkConnected(middle, second)

        val nodes = listOf(first.flywheelNode(), second.flywheelNode())

        middle.graph().runSuspended {
            middle.graph().simulationThreadSubscribers.addPre { _, _ ->
                nodes[0].externalTorque += torque
                nodes[1].externalTorque -= torque
            }
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun steelShaftHoldsTheTorqueThatBreaksAnIronOne(helper: GameTestHelper) {
        val torque = !Eln2SteamTurbine.STEAM_TURBINE_MODEL.maxTorque

        helper.twistJoint(4, STRAIGHT_JOINT, torque)
        helper.twistJoint(10, Eln2Kinetic.STEEL_STRAIGHT_JOINT.partInfo, torque)

        helper.startSequence()
            .thenExecuteAfter(100) {
                checkThat(helper.partOrNullAt(arenaPosition(4, 7)) == null) {
                    "The iron shaft holds $torque N m"
                }

                checkThat(helper.partOrNullAt(arenaPosition(10, 7)) != null) {
                    "The steel shaft broke at $torque N m"
                }

                val stress = helper.partAt(10, 7).let {
                    it.read { it.cellAs<MultiJointCell>().kinetic.maxTorqueForStress }
                }

                checkClose(torque, stress, torque * 0.05, "Torque in the steel shaft")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun steelShaftTurnsFasterThanAnIronOne(helper: GameTestHelper) {
        fun spin(x: Int, joint: PartRegistry.PartRegistryItem) {
            val flywheel = helper.placePart(x, 7, Eln2Kinetic.STEEL_FLYWHEEL_PART)
            val shaft = helper.placePart(x, 6, joint)

            checkConnected(flywheel, shaft)

            flywheel.read {
                val speed = 70.0 * 2.0 * Math.PI

                flywheel.flywheelNode().angularVelocity = speed
                shaft.cellAs<MultiJointCell>().kinetic.nodes.forEach { it?.angularVelocity = speed }
            }
        }

        spin(4, STRAIGHT_JOINT)
        spin(10, Eln2Kinetic.STEEL_STRAIGHT_JOINT.partInfo)

        helper.startSequence()
            .thenExecuteAfter(80) {
                checkThat(helper.partOrNullAt(arenaPosition(4, 6)) == null) {
                    "The iron shaft turns at 70 revolutions per second"
                }

                checkThat(helper.partOrNullAt(arenaPosition(10, 6)) != null) {
                    "The steel shaft broke at 70 revolutions per second"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun steelGearboxDoublesTheSpeed(helper: GameTestHelper) {
        checkGearbox(helper, Eln2Kinetic.STEEL_GEARBOX_2.partInfo, 2.0)
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun steelGearboxQuadruplesTheSpeed(helper: GameTestHelper) {
        checkGearbox(helper, Eln2Kinetic.STEEL_GEARBOX_4.partInfo, 4.0)
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun explosionGrowsWithTheStoredEnergy(helper: GameTestHelper) {
        val options = helper.placePart(7, 7, Eln2Kinetic.IRON_FLYWHEEL_PART).cellAs<FlywheelCell>().options

        checkClose(4.0, options.explosionRadius(Quantity(4.2e6, JOULE)).toDouble(), 1e-3, "Radius at 4.2 MJ")
        checkClose(2.0, options.explosionRadius(Quantity(4.2e6 / 8.0, JOULE)).toDouble(), 1e-3, "Radius at 525 kJ")
        checkClose(6.0, options.explosionRadius(Quantity(1e9, JOULE)).toDouble(), 1e-3, "Largest radius")
        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun crankedShaftApproachesTheFreeSpeed(helper: GameTestHelper) {
        val crank = helper.placePart(7, 7, Eln2Kinetic.HAND_CRANK_PART)
        val joint = helper.placePart(7, 6, STRAIGHT_JOINT)
        val player = helper.makeMockPlayer()

        checkConnected(crank, joint)

        helper.startSequence()
            .thenExecuteFor(80) {
                crank.onUsedBy(PartUseInfo(player, InteractionHand.MAIN_HAND))
            }
            .thenExecute {
                val (crankSpeed, jointSpeed) = crank.read {
                    Pair(
                        crank.cellAs<HandCrankCell>().kinetic.node.angularVelocity,
                        joint.shaftNode(Base6Direction3d.Back).angularVelocity
                    )
                }

                checkThat(crankSpeed > CRANK_FREE_VELOCITY * 0.9 && crankSpeed < CRANK_FREE_VELOCITY) {
                    "The crank turns at $crankSpeed rad/s"
                }

                checkClose(crankSpeed, abs(jointSpeed), 0.1, "Speed of the joined shaft")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun crankDoesNotBreakAWoodenGearboxWithoutALoad(helper: GameTestHelper) {
        val crank = helper.placePart(7, 7, Eln2Kinetic.HAND_CRANK_PART)
        val gearbox = helper.placePart(7, 6, Eln2Kinetic.WOODEN_GEARBOX_4.partInfo)
        val joint = helper.placePart(7, 5, Eln2Kinetic.WOODEN_STRAIGHT_JOINT.partInfo)
        val player = helper.makeMockPlayer()

        checkConnected(crank, gearbox)
        checkConnected(gearbox, joint)

        helper.startSequence()
            .thenExecuteFor(120) {
                crank.onUsedBy(PartUseInfo(player, InteractionHand.MAIN_HAND))
            }
            .thenExecute {
                val speed = crank.read { abs(joint.shaftNode(Base6Direction3d.Back).angularVelocity) }

                checkThat(speed > 2.0 * CRANK_FREE_VELOCITY) {
                    "The fast shaft only turns at $speed rad/s"
                }

                checkThat(helper.partOrNullAt(arenaPosition(7, 6)) != null) {
                    "The crank broke the gearbox"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun crankDrivesACrusherNextToIt(helper: GameTestHelper) {
        val crusherPosition = arenaPosition(8, 7)
        val crusherBlock = Eln2Processing.CRUSHER_PRIMITIVE_KINETIC.blockAndItem.block.get()

        helper.setBlock(crusherPosition, crusherBlock)

        val absolute = helper.absolutePos(crusherPosition)
        val player = helper.makeMockPlayer()

        crusherBlock.setPlacedBy(helper.level, absolute, helper.level.getBlockState(absolute), player, ItemStack.EMPTY)

        val crusher = helper.getBlockEntity(crusherPosition) as? CellBlockEntity<*>
            ?: gameTestFail("There is no crusher")

        val inventory = crusher.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve().orElse(null)
            ?: gameTestFail("The crusher has no inventory")

        inventory.insertItem(0, ItemStack(Items.IRON_INGOT), false)

        val crank = helper.placePart(7, 7, Eln2Kinetic.HAND_CRANK_PART, FacingDirection.EAST)

        checkThat(crusher.cell.connections.contains(crank.cell())) {
            "The crank did not connect to the crusher"
        }

        helper.startSequence()
            .thenExecuteFor(100) {
                crank.onUsedBy(PartUseInfo(player, InteractionHand.MAIN_HAND))
            }
            .thenExecute {
                val cell = crusher.cell as KineticProcessingCell
                val speed = crank.read { cell.processingSpeed }

                checkThat(speed > 0.3) {
                    "The crusher runs at ${speed * 100.0} percent of its speed"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun releasedCrankAppliesNoTorque(helper: GameTestHelper) {
        val crank = helper.placePart(7, 7, Eln2Kinetic.HAND_CRANK_PART)
        val cell = crank.cellAs<HandCrankCell>()

        cell.push(false)

        helper.startSequence()
            .thenExecuteAfter(4) {
                checkThat(crank.read { cell.appliedTorque } > 0.0) {
                    "The pushed crank applies no torque"
                }
            }
            .thenExecuteAfter(20) {
                checkClose(0.0, crank.read { cell.appliedTorque }, 1e-9, "Torque after the push")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun releasedCrankStopsWithinSeconds(helper: GameTestHelper) {
        val crank = helper.placePart(7, 7, Eln2Kinetic.HAND_CRANK_PART)
        val node = crank.cellAs<HandCrankCell>().kinetic.node

        crank.read {
            node.angularVelocity = CRANK_FREE_VELOCITY
        }

        helper.startSequence()
            .thenExecuteAfter(20) {
                val speed = crank.read { node.angularVelocity }

                checkThat(speed > 0.5 * CRANK_FREE_VELOCITY) {
                    "The crank already slowed down to $speed rad/s"
                }
            }
            .thenExecuteAfter(100) {
                checkClose(0.0, crank.read { node.angularVelocity }, 1e-6, "Speed after six seconds")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun clutchTransmitsRotationOnlyWithASignal(helper: GameTestHelper) {
        val motor = helper.placeMotor(10, 10.0)
        val clutch = helper.placePart(7, 9, Eln2Kinetic.FRICTION_CLUTCH_PART)
        val output = helper.placePart(7, 8, STRAIGHT_JOINT)
        val reference = helper.placePart(8, 9, Eln2Signal.SIGNAL_REFERENCE_PART)

        checkConnected(motor, clutch)
        checkConnected(clutch, output)
        checkConnected(reference, clutch)
        reference.setReference(0.0)

        fun speeds() = motor.read {
            Pair(abs(motor.motorNode().angularVelocity), abs(output.shaftNode(Base6Direction3d.Back).angularVelocity))
        }

        helper.startSequence()
            .thenExecuteAfter(60) {
                val (motorSpeed, outputSpeed) = speeds()

                checkThat(motorSpeed > 1.0) {
                    "The motor did not spin, speed $motorSpeed"
                }

                checkClose(0.0, outputSpeed, 1e-3, "Output speed of the released clutch")
                reference.setReference(100.0)
            }
            .thenExecuteAfter(60) {
                val (motorSpeed, outputSpeed) = speeds()

                checkClose(motorSpeed, outputSpeed, motorSpeed * 0.01, "Output speed of the engaged clutch")
                checkThat(clutch.read { clutch.cellAs<ClutchCell>().kinetic.prototype.locked }) {
                    "The engaged clutch did not lock"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 100)
    @JvmStatic
    fun usingTheClutchInvertsIt(helper: GameTestHelper) {
        val clutch = helper.placePart(7, 9, Eln2Kinetic.FRICTION_CLUTCH_PART)
        val cell = clutch.cellAs<ClutchCell>()

        clutch.onUsedBy(PartUseInfo(helper.makeMockPlayer(), InteractionHand.MAIN_HAND))

        helper.startSequence()
            .thenExecuteAfter(5) {
                checkClose(1.0, clutch.read { cell.kinetic.prototype.pressure }, 1e-6, "Pressure without a signal")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun slippingClutchTurnsTheLostEnergyIntoHeat(helper: GameTestHelper) {
        val driving = helper.placePart(7, 10, Eln2Kinetic.IRON_FLYWHEEL_PART)
        val clutch = helper.placePart(7, 9, Eln2Kinetic.FRICTION_CLUTCH_PART)
        val driven = helper.placePart(7, 8, Eln2Kinetic.IRON_FLYWHEEL_PART)
        val cell = clutch.cellAs<ClutchCell>()

        checkConnected(driving, clutch)
        checkConnected(clutch, driven)

        fun nodes() = listOf(driving.flywheelNode(), driven.flywheelNode(), cell.kinetic.front, cell.kinetic.back)
        fun kineticEnergy() = nodes().sumOf { it.kineticEnergy }
        fun heat() = cell.kinetic.prototype.heat + nodes().sumOf { it.heatFromFriction }

        var energyBefore = 0.0
        var heatBefore = 0.0

        clutch.read {
            driving.flywheelNode().angularVelocity = 40.0
            cell.kinetic.back.angularVelocity = 40.0
            energyBefore = kineticEnergy()
            heatBefore = heat()
            cell.normallyEngaged = true
        }

        helper.startSequence()
            .thenExecuteAfter(300) {
                clutch.read {
                    val drivingSpeed = driving.flywheelNode().angularVelocity
                    val drivenSpeed = driven.flywheelNode().angularVelocity
                    val lost = energyBefore - kineticEnergy()
                    val gained = heat() - heatBefore

                    checkClose(drivingSpeed, drivenSpeed, 0.05, "Speeds after engaging")
                    checkThat(drivingSpeed > 18.0 && drivingSpeed < 20.5) {
                        "Expected the flywheels to meet near 20 rad/s, got $drivingSpeed"
                    }

                    checkThat(cell.kinetic.prototype.heat > 0.4 * energyBefore) {
                        "The clutch only took ${cell.kinetic.prototype.heat} J of $energyBefore J"
                    }

                    checkClose(lost, gained, energyBefore * 0.01, "Heat for the lost energy")
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun drivetrainStateIsRestored(helper: GameTestHelper) {
        val clutch = helper.placePart(7, 9, Eln2Kinetic.FRICTION_CLUTCH_PART)
        val flywheel = helper.placePart(7, 8, Eln2Kinetic.IRON_FLYWHEEL_PART)
        val clutchCell = clutch.cellAs<ClutchCell>()
        val flywheelCell = flywheel.cellAs<FlywheelCell>()

        checkConnected(clutch, flywheel)

        val tag = clutch.read {
            clutchCell.normallyEngaged = true
            clutchCell.kinetic.back.angularVelocity = 12.0
            flywheelCell.kinetic.node.angularVelocity = 34.0
            clutchCell.graph.toNbt()
        }

        val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
        val restoredClutch = restored.getCellByLocator(clutchCell.locator) as ClutchCell
        val restoredFlywheel = restored.getCellByLocator(flywheelCell.locator) as FlywheelCell

        checkThat(restoredClutch.normallyEngaged) {
            "The clutch forgot that it is normally engaged"
        }

        checkClose(12.0, restoredClutch.kinetic.back.angularVelocity, 1e-9, "Restored clutch speed")
        checkClose(34.0, restoredFlywheel.kinetic.node.angularVelocity, 1e-9, "Restored flywheel speed")
        helper.succeed()
    }
}
