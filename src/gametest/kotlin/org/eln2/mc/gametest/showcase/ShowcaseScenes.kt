package org.eln2.mc.gametest.showcase

import net.minecraft.core.BlockPos
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.Vec3
import org.eln2.mc.LOG
import org.eln2.mc.common.content.ClutchCell
import org.eln2.mc.common.content.FlywheelCell
import org.eln2.mc.common.content.HandCrankCell
import org.eln2.mc.common.content.OilReservoir
import org.eln2.mc.common.content.PumpjackBlockEntity
import org.eln2.mc.common.content.VoltageSourceCell
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.content.modules.Eln2Wires
import org.eln2.mc.gametest.cellAs
import org.eln2.mc.gametest.graph
import org.eln2.mc.mathematics.FacingDirection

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

        val flywheel = part(5, 7, Eln2Kinetic.IRON_FLYWHEEL_PART, FacingDirection.EAST)
        val flywheelCell = flywheel.cellAs<FlywheelCell>()

        return@Scene {
            flywheelCell.graph.runSuspended {
                flywheelCell.kinetic.node.angularVelocity = 45.0
            }
        }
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
            val deposit = OilReservoir.survey(level, remaining.first())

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

    val ALL = listOf(DRIVETRAIN, PUMPJACK, DEPOSIT)
}
