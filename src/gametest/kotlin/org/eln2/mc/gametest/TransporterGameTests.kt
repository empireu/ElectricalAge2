package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.Mob
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.ChunkPos
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.Vec3
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.common.util.FakePlayerFactory
import net.minecraftforge.event.entity.EntityTeleportEvent
import net.minecraftforge.eventbus.api.EventPriority
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.ageseries.libage.data.requireLocator
import org.eln2.mc.Locators
import org.eln2.mc.MODID
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.TransporterBlockEntity
import org.eln2.mc.common.content.TransporterCardItem
import org.eln2.mc.common.content.TransporterDestination
import org.eln2.mc.common.content.TransporterOutcome
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.extensions.minus
import org.eln2.mc.mathematics.FacingDirection
import java.util.function.Consumer

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object TransporterGameTests {
    private const val FACING_NORTH = 180.0f
    private const val FACING_EAST = -90.0f
    private const val ENTITY_TICKING_RADIUS = 2

    private val OPTIONS get() = Eln2PowerDevices.TRANSPORTER_OPTIONS
    private val ORIGIN = arenaPosition(4, 10)
    private val RECEIVER = arenaPosition(11, 10)

    private fun placeTransporter(
        level: ServerLevel,
        position: BlockPos,
        yaw: Float,
        charge: Double
    ): TransporterBlockEntity {
        val floor = position.below()
        val player = FakePlayerFactory.getMinecraft(level)
        val item = Eln2PowerDevices.TRANSPORTER_BLOCK_ITEM.get()
        val hit = BlockHitResult(Vec3.atCenterOf(floor).add(0.0, 0.5, 0.0), Direction.UP, floor, false)

        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState())
        player.moveTo(position.x + 0.5, position.y + 4.0, position.z + 0.5, yaw, 90.0f)
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack(item))
        item.useOn(UseOnContext(player, InteractionHand.MAIN_HAND, hit))

        val transporter = level.getBlockEntity(position) as? TransporterBlockEntity
            ?: gameTestFail("Could not place a transporter at $position")

        transporter.setCharge(charge)

        return transporter
    }

    private fun GameTestHelper.placeTransporter(position: BlockPos, yaw: Float = FACING_NORTH, charge: Double = 1.0) =
        placeTransporter(level, absolutePos(position), yaw, charge)

    private fun TransporterBlockEntity.setCharge(charge: Double) {
        cell.graph.runSuspended {
            cell.store(-!OPTIONS.charge.capacity)
            cell.store(!OPTIONS.charge.capacity * charge)
        }
    }

    private val TransporterBlockEntity.energy get() = !cell.storedEnergy

    private fun TransporterBlockEntity.leadTo(other: TransporterBlockEntity) {
        selectDestination(TransporterDestination(other.address, null))
    }

    private fun TransporterBlockEntity.deckPosition(x: Double, z: Double) = padCenter.add(x, 0.5, z)

    private fun GameTestHelper.placeCow(position: Vec3): Mob {
        val cow = EntityType.COW.create(level)!!

        cow.isNoAi = true
        cow.setPersistenceRequired()
        cow.moveTo(position.x, position.y, position.z, 30.0f, 0.0f)
        level.addFreshEntity(cow)

        return cow
    }

    private fun checkPosition(entity: Entity, expected: Vec3) {
        checkThat(entity.position().closerThan(expected, 0.2)) {
            "Expected ${entity.name.string} at $expected, it is at ${entity.position()}"
        }
    }

    private fun checkOutcome(transporter: TransporterBlockEntity, expected: TransporterOutcome) {
        checkThat(transporter.outcome == expected) {
            "Expected the outcome $expected, got ${transporter.outcome}"
        }
    }

    @GameTest(template = ARENA, timeoutTicks = 150)
    @JvmStatic
    fun transporterMovesEverythingOnItsPad(helper: GameTestHelper) {
        val origin = helper.placeTransporter(ORIGIN)
        val receiver = helper.placeTransporter(RECEIVER, charge = 0.5)
        val cow = helper.placeCow(origin.deckPosition(-0.8, 0.5))
        val itemPosition = origin.deckPosition(0.6, -0.7)

        val itemEntity = ItemEntity(
            helper.level, itemPosition.x, itemPosition.y, itemPosition.z,
            ItemStack(Items.DIAMOND, 5), 0.0, 0.0, 0.0
        )

        val bystander = helper.placeCow(origin.padCenter.add(0.0, 0.5, 3.0))
        val bystanderPosition = bystander.position()

        helper.level.addFreshEntity(itemEntity)
        origin.leadTo(receiver)

        val initialOriginEnergy = origin.energy
        val initialReceiverEnergy = receiver.energy

        origin.activate()
        checkOutcome(origin, TransporterOutcome.Started)

        helper.startSequence()
            .thenExecuteAfter(OPTIONS.duration - 5) {
                checkPosition(cow, origin.deckPosition(-0.8, 0.5))
            }
            .thenExecuteAfter(10) {
                checkOutcome(origin, TransporterOutcome.Completed)
                checkPosition(cow, receiver.deckPosition(-0.8, 0.5))
                checkPosition(itemEntity, receiver.deckPosition(0.6, -0.7))
                checkPosition(bystander, bystanderPosition)
                checkClose(30.0, cow.yRot.toDouble(), 0.5, "Rotation")

                val volume = cow.bbWidth.toDouble() * cow.bbWidth * cow.bbHeight + 0.25 * 0.25 * 0.25
                val expected = OPTIONS.transportEnergy(volume, 7.0)

                checkClose(expected, initialOriginEnergy - origin.energy, 2000.0, "Energy used at the origin")

                checkClose(
                    !OPTIONS.receptionEnergy, initialReceiverEnergy - receiver.energy, 2000.0,
                    "Energy used at the destination"
                )
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 150)
    @JvmStatic
    fun passengersThatStayBehindCostNoEnergy(helper: GameTestHelper) {
        val origin = helper.placeTransporter(ORIGIN)
        val receiver = helper.placeTransporter(RECEIVER, charge = 0.5)
        val staying = helper.placeCow(origin.deckPosition(-0.7, 0.0))
        val leaving = helper.placeCow(origin.deckPosition(0.7, 0.0))
        val initialEnergy = origin.energy

        val refusal = Consumer<EntityTeleportEvent> {
            if (it.entity === staying) {
                it.isCanceled = true
            }
        }

        MinecraftForge.EVENT_BUS.addListener(
            EventPriority.NORMAL, false, EntityTeleportEvent::class.java, refusal
        )

        origin.leadTo(receiver)
        origin.activate()

        helper.startSequence()
            .thenExecuteAfter(OPTIONS.duration + 5) {
                MinecraftForge.EVENT_BUS.unregister(refusal)

                checkPosition(staying, origin.deckPosition(-0.7, 0.0))
                checkPosition(leaving, receiver.deckPosition(0.7, 0.0))

                val volume = leaving.bbWidth.toDouble() * leaving.bbWidth * leaving.bbHeight
                val expected = OPTIONS.transportEnergy(volume, 7.0)

                checkClose(expected, initialEnergy - origin.energy, 2000.0, "Energy used for one of two cows")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 150)
    @JvmStatic
    fun transportThatNobodyMayTakeCostsNoEnergy(helper: GameTestHelper) {
        val origin = helper.placeTransporter(ORIGIN)
        val receiver = helper.placeTransporter(RECEIVER, charge = 0.5)
        val wither = EntityType.WITHER.create(helper.level)!!
        val position = origin.deckPosition(0.0, 0.0)
        val initialEnergies = listOf(origin.energy, receiver.energy)

        wither.isNoAi = true
        wither.moveTo(position.x, position.y, position.z, 0.0f, 0.0f)
        helper.level.addFreshEntity(wither)
        origin.leadTo(receiver)
        origin.activate()

        helper.startSequence()
            .thenExecuteAfter(OPTIONS.duration + 5) {
                val isAtOrigin = wither.position().closerThan(position, 0.5)

                wither.discard()

                checkThat(isAtOrigin) {
                    "The wither was transported"
                }

                checkThat(origin.outcome != TransporterOutcome.Completed) {
                    "The transporter reports that it is done"
                }

                checkClose(initialEnergies[0], origin.energy, 2000.0, "Energy at the origin")
                checkClose(initialEnergies[1], receiver.energy, 2000.0, "Energy at the destination")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 150)
    @JvmStatic
    fun ridersArriveTogetherWithTheirMounts(helper: GameTestHelper) {
        val origin = helper.placeTransporter(ORIGIN)
        val receiver = helper.placeTransporter(RECEIVER)
        val mount = helper.placeCow(origin.deckPosition(0.0, 0.0))
        val rider = helper.placeCow(origin.deckPosition(0.0, 0.0))

        checkThat(rider.startRiding(mount, true)) {
            "The cow does not ride the other cow"
        }

        origin.leadTo(receiver)
        origin.activate()

        helper.startSequence()
            .thenExecuteAfter(OPTIONS.duration + 5) {
                checkOutcome(origin, TransporterOutcome.Completed)
                checkPosition(mount, receiver.deckPosition(0.0, 0.0))

                checkThat(rider.position().closerThan(receiver.padCenter, 2.5)) {
                    "The rider is at ${rider.position()} instead of ${receiver.padCenter}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 150)
    @JvmStatic
    fun arrivalFollowsTheRotationOfThePad(helper: GameTestHelper) {
        val origin = helper.placeTransporter(ORIGIN)
        val receiver = helper.placeTransporter(arenaPosition(9, 4), yaw = FACING_EAST)

        checkThat(receiver.representativeFacing == Direction.EAST) {
            "The receiver faces ${receiver.representativeFacing}"
        }

        val towardConsole = Vec3.atLowerCornerOf(origin.representativeFacing.normal).scale(-0.9)
        val cow = helper.placeCow(origin.deckPosition(towardConsole.x, towardConsole.z))

        origin.leadTo(receiver)
        origin.activate()

        helper.startSequence()
            .thenExecuteAfter(OPTIONS.duration + 5) {
                val towardOtherConsole = Vec3.atLowerCornerOf(receiver.representativeFacing.normal).scale(-0.9)

                checkPosition(cow, receiver.deckPosition(towardOtherConsole.x, towardOtherConsole.z))
                checkClose(120.0, cow.yRot.toDouble(), 0.5, "Rotation")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun transporterRefusesTripsThatCannotWork(helper: GameTestHelper) {
        val origin = helper.placeTransporter(ORIGIN)
        val receiver = helper.placeTransporter(RECEIVER)

        origin.activate()
        checkOutcome(origin, TransporterOutcome.NoDestination)

        origin.leadTo(receiver)
        origin.activate()
        checkOutcome(origin, TransporterOutcome.Empty)

        val position = origin.deckPosition(0.0, 0.0)
        val cow = helper.placeCow(position)

        origin.setCharge(0.05)
        origin.activate()
        checkOutcome(origin, TransporterOutcome.NotEnoughEnergy)

        origin.setCharge(1.0)
        receiver.setCharge(0.0)
        origin.activate()
        checkOutcome(origin, TransporterOutcome.Started)

        fun checkFailure(outcome: TransporterOutcome) {
            checkOutcome(origin, outcome)
            checkPosition(cow, position)
            checkClose(!OPTIONS.charge.capacity, origin.energy, 5000.0, "Energy after a failed trip")
            origin.setCharge(1.0)
        }

        val obstacle = BlockPos.containing(receiver.padCenter.add(0.0, 1.5, 0.0))

        helper.startSequence()
            .thenExecuteAfter(OPTIONS.duration + 5) {
                checkFailure(TransporterOutcome.DestinationUnpowered)
                receiver.setCharge(1.0)
                helper.level.setBlockAndUpdate(obstacle, Blocks.STONE.defaultBlockState())
                origin.activate()
            }
            .thenExecuteAfter(OPTIONS.duration + 5) {
                checkFailure(TransporterOutcome.DestinationBlocked)
                helper.level.setBlockAndUpdate(obstacle, Blocks.AIR.defaultBlockState())
                origin.activate()
                checkOutcome(origin, TransporterOutcome.Started)
                origin.activate()
                checkOutcome(origin, TransporterOutcome.Busy)
                helper.level.destroyBlock(receiver.blockPos, false)
            }
            .thenExecuteAfter(OPTIONS.duration + 5) {
                checkFailure(TransporterOutcome.DestinationMissing)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 400)
    @JvmStatic
    fun signalStartsTheTransporterOnce(helper: GameTestHelper) {
        val origin = helper.placeTransporter(ORIGIN)
        val receiver = helper.placeTransporter(RECEIVER)
        val reference = helper.placePart(ORIGIN.south(), Eln2Signal.SIGNAL_REFERENCE_PART)
        val referenceCell = reference.cellAs<SignalReferenceCell>()

        checkThat(origin.cell.connections.contains(referenceCell)) {
            "The transporter is not connected to the signal"
        }

        origin.leadTo(receiver)

        val first = helper.placeCow(origin.deckPosition(0.0, 0.0))
        var second: Mob? = null

        fun setSignal(value: Double) {
            referenceCell.graph.runSuspended { referenceCell.value = value }
        }

        helper.startSequence()
            .thenExecuteAfter(10) {
                checkThat(origin.outcome == null) {
                    "The transporter started without a signal"
                }

                setSignal(100.0)
            }
            .thenExecuteAfter(OPTIONS.duration + 10) {
                checkPosition(first, receiver.deckPosition(0.0, 0.0))
                second = helper.placeCow(origin.deckPosition(0.0, 0.0))
            }
            .thenExecuteAfter(OPTIONS.duration + 10) {
                checkPosition(second!!, origin.deckPosition(0.0, 0.0))
                setSignal(0.0)
            }
            .thenExecuteAfter(10) {
                setSignal(100.0)
            }
            .thenExecuteAfter(OPTIONS.duration + 10) {
                checkPosition(second!!, receiver.deckPosition(0.0, 0.0))
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun cardsSelectTheDestination(helper: GameTestHelper) {
        val origin = helper.placeTransporter(ORIGIN)
        val receiver = helper.placeTransporter(RECEIVER)
        val player = helper.makeMockPlayer()
        val card = ItemStack(Eln2PowerDevices.TRANSPORTER_CARD.get())

        player.setItemInHand(InteractionHand.MAIN_HAND, card)
        receiver.interact(player, InteractionHand.MAIN_HAND)

        checkThat(TransporterCardItem.getAddress(card) == receiver.address && receiver.destination == null) {
            "The card did not store the location of the first transporter"
        }

        receiver.interact(player, InteractionHand.MAIN_HAND)

        checkThat(receiver.destination == null) {
            "The transporter leads to itself"
        }

        card.hoverName = Component.literal("Home")
        origin.interact(player, InteractionHand.MAIN_HAND)

        checkThat(origin.destination == TransporterDestination(receiver.address, "Home")) {
            "The destination is ${origin.destination}"
        }

        val delegate = BlockPos.containing(origin.padCenter)
        val hit = BlockHitResult(Vec3.atCenterOf(delegate), Direction.UP, delegate, false)

        card.useOn(UseOnContext(player, InteractionHand.MAIN_HAND, hit))

        checkThat(TransporterCardItem.getAddress(card) == origin.address) {
            "Using the card on the pad does not store its location"
        }

        val restored = TransporterBlockEntity(origin.blockPos, origin.blockState)

        restored.load(origin.saveWithoutMetadata())

        checkThat(restored.destination == origin.destination) {
            "The destination was restored as ${restored.destination}"
        }

        helper.succeed()
    }

    @GameTest(template = ARENA, timeoutTicks = 600)
    @JvmStatic
    fun transporterReachesUnloadedPlacesInOtherDimensions(helper: GameTestHelper) {
        val nether = helper.level.server.getLevel(Level.NETHER)
            ?: gameTestFail("There is no nether")

        val position = BlockPos(1000, 100, 1000)

        for (offset in BlockPos.betweenClosed(position.offset(-2, 0, -4), position.offset(2, 4, 2))) {
            nether.setBlockAndUpdate(offset, Blocks.AIR.defaultBlockState())
        }

        val origin = helper.placeTransporter(ORIGIN)
        val receiver = placeTransporter(nether, position, FACING_NORTH, 1.0)
        val address = receiver.address
        val deck = receiver.deckPosition(0.0, 0.0)
        val cell = receiver.cell

        origin.leadTo(receiver)
        helper.placeCow(origin.deckPosition(0.0, 0.0))

        helper.startSequence()
            .thenWaitUntil {
                checkThat(!nether.isLoaded(position)) {
                    "The destination is still loaded"
                }

                checkThat(cell.container == null) {
                    "The cell at the destination is still bound to its block entity"
                }
            }
            .thenExecute {
                checkThat(cell.locator.requireLocator(Locators.BLOCK) == position) {
                    "The cell at the destination moved"
                }

                origin.activate()
                checkOutcome(origin, TransporterOutcome.Started)

                ChunkPos.rangeClosed(ChunkPos(position), ENTITY_TICKING_RADIUS).forEach {
                    nether.getChunk(it.x, it.z)
                }
            }
            .thenWaitUntil {
                checkOutcome(origin, TransporterOutcome.Completed)
            }
            .thenExecute {
                val arrived = nether.getEntitiesOfClass(Mob::class.java, AABB.ofSize(deck, 1.0, 1.0, 1.0))

                checkThat(arrived.size == 1 && arrived[0].type == EntityType.COW) {
                    "Expected a cow at $deck, found $arrived"
                }

                arrived[0].discard()
                nether.destroyBlock(address.position, false)
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 150)
    @JvmStatic
    fun transporterMovesPlayers(helper: GameTestHelper) {
        val origin = helper.placeTransporter(ORIGIN)
        val receiver = helper.placeTransporter(RECEIVER)
        val player = helper.placeServerPlayer(ORIGIN)
        val start = origin.deckPosition(0.3, 0.0)

        player.moveTo(start.x, start.y, start.z, 0.0f, 0.0f)
        origin.leadTo(receiver)
        origin.activate()

        helper.startSequence()
            .thenExecuteAfter(OPTIONS.duration + 5) {
                val position = player.position()

                player.leave()
                checkOutcome(origin, TransporterOutcome.Completed)

                checkThat(position.closerThan(receiver.deckPosition(0.3, 0.0), 0.3)) {
                    "The player is at $position, ${position - receiver.padCenter} from the pad"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun transporterChargesFromTheGrid(helper: GameTestHelper) {
        val position = arenaPosition(7, 10)
        val transporter = helper.placeTransporter(position, charge = 0.0)
        val source = helper.placePart(position.offset(-3, 0, 0), VOLTAGE_SOURCE_ITEM, facing = FacingDirection.EAST)
        val positiveWires = listOf(-2, -1).map { helper.placePart(position.offset(it, 0, 0), ELECTRICAL_WIRE_ITEM) }
        val negativeWire = helper.placePart(position.offset(1, 0, 0), ELECTRICAL_WIRE_ITEM)

        helper.placePart(position.offset(2, 0, 0), GROUND_ITEM)

        listOf(positiveWires.last(), negativeWire).forEach {
            checkThat(transporter.cell.connections.contains(it.cell())) {
                "The transporter is not connected to the wire at ${it.placement.position}"
            }
        }

        source.setSourcePotential(240.0)

        helper.startSequence()
            .thenExecuteAfter(20) {
                checkClose(!OPTIONS.charge.load.ratedPower, !transporter.cell.inputPower, 100.0, "Power")
            }
            .thenExecuteAfter(100) {
                val expected = !OPTIONS.charge.load.ratedPower * 100.0 * SECONDS_PER_TICK

                checkThat(transporter.energy > expected) {
                    "Only stored ${transporter.energy} J"
                }
            }
            .thenSucceed()
    }
}
