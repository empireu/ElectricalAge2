package org.eln2.mc.gametest

import net.minecraft.core.BlockPos
import net.minecraft.gametest.framework.GameTest
import net.minecraft.gametest.framework.GameTestHelper
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.EntityType
import net.minecraft.world.entity.Mob
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraftforge.gametest.GameTestHolder
import net.minecraftforge.gametest.PrefixGameTestTemplate
import org.eln2.mc.MODID
import org.eln2.mc.common.cells.foundation.CellGraph
import org.eln2.mc.common.cells.foundation.CellGraphManager
import org.eln2.mc.common.content.LoadFault
import org.eln2.mc.common.content.SignalReferenceCell
import org.eln2.mc.common.content.TeslaCoilBlockEntity
import org.eln2.mc.common.content.TeslaCoilCell
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.mathematics.FacingDirection

@GameTestHolder(MODID)
@PrefixGameTestTemplate(false)
object TeslaCoilGameTests {
    private val POSITION = arenaPosition(8, 8)

    private val OPTIONS get() = Eln2PowerDevices.TESLA_COIL_OPTIONS

    private fun GameTestHelper.placeCoil(charge: Double = 0.0): TeslaCoilBlockEntity {
        placeBigBlockFacingNorth(POSITION, Eln2PowerDevices.TESLA_COIL_BLOCK_ITEM.get())

        val coil = getBlockEntity(POSITION) as? TeslaCoilBlockEntity
            ?: gameTestFail("Could not place a tesla coil at $POSITION")

        coil.cell.graph.runSuspended {
            coil.cell.store(!OPTIONS.charge.capacity * charge)
        }

        return coil
    }

    private fun GameTestHelper.connectSource(coil: TeslaCoilBlockEntity, potential: Double) {
        val source = placePart(6, 8, VOLTAGE_SOURCE_ITEM, FacingDirection.EAST)
        val positiveWire = placePart(7, 8, ELECTRICAL_WIRE_ITEM)
        val negativeWire = placePart(9, 8, ELECTRICAL_WIRE_ITEM)

        placePart(10, 8, GROUND_ITEM)

        listOf(positiveWire, negativeWire).forEach {
            checkThat(coil.cell.connections.contains(it.cell())) {
                "The coil is not connected to the wire at ${it.placement.position}"
            }
        }

        source.setSourcePotential(potential)
    }

    private fun GameTestHelper.placeMob(type: EntityType<out Mob>, position: BlockPos): Mob {
        setBlock(position.below(), Blocks.STONE)

        return spawnWithNoFreeWill(type, position)
    }

    private fun Mob.lostHealth() = maxHealth - health

    @GameTest(template = ARENA)
    @JvmStatic
    fun teslaCoilKillsMonstersInReach(helper: GameTestHelper) {
        val coil = helper.placeCoil(charge = 1.0)
        val husk = helper.placeMob(EntityType.HUSK, arenaPosition(8, 4))

        helper.startSequence()
            .thenExecuteAfter(4) {
                checkThat(husk.lostHealth() > 5.0) {
                    "The husk only lost ${husk.lostHealth()} health"
                }

                val spent = (1.0 - coil.cell.chargeLevel.fraction) * !OPTIONS.charge.capacity

                checkClose(!OPTIONS.strikeEnergy, spent, 100.0, "Energy of a strike")
            }
            .thenExecuteAfter(2 * OPTIONS.strikeInterval) {
                checkThat(!husk.isAlive) {
                    "The husk still has ${husk.health} health"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun teslaCoilSparesPeacefulAndNamedCreatures(helper: GameTestHelper) {
        val coil = helper.placeCoil(charge = 1.0)

        val spared = listOf(
            helper.placeMob(EntityType.COW, arenaPosition(8, 5)),
            helper.placeMob(EntityType.ENDERMAN, arenaPosition(5, 8)),
            helper.placeMob(EntityType.ZOMBIFIED_PIGLIN, arenaPosition(11, 8)),
            helper.placeMob(EntityType.HUSK, arenaPosition(8, 11)).also {
                it.customName = Component.literal("Dave")
            }
        )

        helper.startSequence()
            .thenExecuteAfter(2 * OPTIONS.strikeInterval) {
                for (mob in spared) {
                    checkThat(mob.lostHealth() == 0.0f) {
                        "The coil attacked ${mob.type}"
                    }
                }

                checkThat(coil.cell.chargeLevel.fraction > 0.99) {
                    "The coil discharged to ${coil.cell.chargeLevel.fraction}"
                }

                spared[2].target = spared[0]
            }
            .thenExecuteAfter(OPTIONS.strikeInterval) {
                checkThat(spared[2].lostHealth() > 0.0f) {
                    "The coil ignored an angry piglin"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun teslaCoilCannotStrikeThroughWalls(helper: GameTestHelper) {
        helper.placeCoil(charge = 1.0)

        val husk = helper.placeMob(EntityType.HUSK, arenaPosition(8, 4))

        fun setWall(block: Block) {
            for (x in 7..9) {
                for (y in 0..4) {
                    helper.setBlock(arenaPosition(x, 5).above(y), block)
                }
            }
        }

        setWall(Blocks.GLASS)

        helper.startSequence()
            .thenExecuteAfter(2 * OPTIONS.strikeInterval) {
                checkThat(husk.lostHealth() == 0.0f) {
                    "The coil strikes through a wall"
                }

                setWall(Blocks.AIR)
            }
            .thenExecuteAfter(OPTIONS.strikeInterval) {
                checkThat(husk.lostHealth() > 0.0f) {
                    "The coil does not strike after the wall is gone"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun fullTeslaCoilStrikesLightningRodsAfterMonsters(helper: GameTestHelper) {
        val rod = arenaPosition(5, 8)
        val coil = helper.placeCoil(charge = 1.0)
        val husk = helper.placeMob(EntityType.HUSK, arenaPosition(8, 4))

        helper.setBlock(rod.below(), Blocks.STONE)
        helper.setBlock(rod, Blocks.LIGHTNING_ROD)

        fun isPowered() = helper.getBlockState(rod).getValue(BlockStateProperties.POWERED)

        helper.startSequence()
            .thenExecuteAfter(4) {
                checkThat(husk.lostHealth() > 0.0f && !isPowered()) {
                    "The coil strikes a rod before it strikes a monster"
                }

                husk.discard()
            }
            .thenExecuteAfter(2 * OPTIONS.strikeInterval) {
                checkThat(!isPowered() && coil.cell.chargeLevel.fraction > 0.8) {
                    "The coil wastes the energy for its defense on a rod"
                }

                coil.cell.graph.runSuspended {
                    coil.cell.store(!OPTIONS.charge.capacity)
                }
            }
            .thenExecuteAfter(7) {
                checkThat(isPowered()) {
                    "The full coil does not strike the rod"
                }

                val spent = (1.0 - coil.cell.chargeLevel.fraction) * !OPTIONS.charge.capacity

                checkClose(!OPTIONS.strikeEnergy, spent, 100.0, "Energy of a strike")
            }
            .thenExecuteAfter(10) {
                checkThat(!isPowered()) {
                    "The redstone pulse of the rod does not end"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun arcsJumpToMonstersNearby(helper: GameTestHelper) {
        val coil = helper.placeCoil(charge = 1.0)
        val husks = (0..3).map { helper.placeMob(EntityType.HUSK, arenaPosition(5 - it, 8)) }

        helper.startSequence()
            .thenExecuteAfter(4) {
                val damages = husks.map { it.lostHealth() }

                checkThat(damages[0] > damages[1] && damages[1] > damages[2] && damages[2] > 0.0f) {
                    "The damage does not get smaller with each jump, $damages"
                }

                checkThat(damages[3] == 0.0f) {
                    "The arc jumped more than ${OPTIONS.maxJumps} times, $damages"
                }

                checkThat(coil.cell.chargeLevel.fraction > 0.8) {
                    "Jumps cost extra energy, the charge is ${coil.cell.chargeLevel.fraction}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 500)
    @JvmStatic
    fun teslaCoilChargesFromTheGridAndThenOnlyCoversItsLosses(helper: GameTestHelper) {
        val coil = helper.placeCoil()

        helper.connectSource(coil, 240.0)

        val husk = helper.placeMob(EntityType.HUSK, arenaPosition(8, 4))

        helper.startSequence()
            .thenExecuteAfter(20) {
                checkClose(!OPTIONS.charge.load.ratedPower, !coil.cell.inputPower, 50.0, "Power while charging")

                checkThat(husk.lostHealth() == 0.0f) {
                    "The coil strikes before it has enough energy"
                }
            }
            .thenExecuteAfter(40) {
                checkThat(husk.lostHealth() > 0.0f) {
                    "The coil does not strike after charging"
                }

                husk.discard()
            }
            .thenExecuteAfter(340) {
                checkThat(coil.cell.chargeLevel.fraction > 0.99) {
                    "The coil is only charged to ${coil.cell.chargeLevel.fraction}"
                }

                checkClose(!OPTIONS.charge.leakage, !coil.cell.inputPower, 20.0, "Power when charged")
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA, timeoutTicks = 200)
    @JvmStatic
    fun signalSwitchesTheTeslaCoilOff(helper: GameTestHelper) {
        val coil = helper.placeCoil(charge = 1.0)
        val reference = helper.placePart(8, 9, Eln2Signal.SIGNAL_REFERENCE_PART)
        val referenceCell = reference.cellAs<SignalReferenceCell>()

        checkThat(coil.cell.connections.contains(reference.cell())) {
            "The coil is not connected to the signal"
        }

        helper.connectSource(coil, 240.0)

        val husk = helper.placeMob(EntityType.HUSK, arenaPosition(8, 4))

        helper.startSequence()
            .thenExecuteAfter(2 * OPTIONS.strikeInterval) {
                checkThat(husk.lostHealth() == 0.0f && coil.cell.fault == LoadFault.SwitchedOff) {
                    "The coil works without a signal, its fault is ${coil.cell.fault}"
                }

                coil.cell.graph.runSuspended { referenceCell.value = 100.0 }
            }
            .thenExecuteAfter(OPTIONS.strikeInterval) {
                checkThat(husk.lostHealth() > 0.0f && coil.cell.fault == null) {
                    "The coil does not work with a signal, its fault is ${coil.cell.fault}"
                }
            }
            .thenSucceed()
    }

    @GameTest(template = ARENA)
    @JvmStatic
    fun teslaCoilKeepsItsChargeWhenSaved(helper: GameTestHelper) {
        val coil = helper.placeCoil(charge = 0.5)
        val tag = coil.cell.graph.runSuspended { coil.cell.graph.toNbt() }
        val restored = CellGraph.fromNbt(tag, CellGraphManager(helper.level), helper.level)
        val cell = restored.getCellByLocator(coil.cell.locator) as TeslaCoilCell

        checkClose(0.5, cell.chargeLevel.fraction, 0.01, "Restored charge")
        helper.succeed()
    }
}
