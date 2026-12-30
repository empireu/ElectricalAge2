package org.eln2.mc.gametest.showcase

import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.VOLT
import org.eln2.mc.common.content.GridConverterBlockEntity
import org.eln2.mc.common.content.GridConverterObject
import org.eln2.mc.common.content.GridPoleBlockEntity
import org.eln2.mc.common.content.HighPowerConverterBlockEntity
import org.eln2.mc.common.content.ResistanceHeaterBlockEntity
import org.eln2.mc.common.content.VoltageSourceCell
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2Grid
import org.eln2.mc.common.content.modules.Eln2HeatGenerators
import org.eln2.mc.common.content.modules.Eln2PowerDevices
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.gametest.MachinePorts
import org.eln2.mc.gametest.cellAs
import org.eln2.mc.gametest.connectTerminal
import org.eln2.mc.gametest.connectTerminals
import org.eln2.mc.gametest.graph
import org.eln2.mc.mathematics.FacingDirection

object PowerGridScenes {
    private const val INPUT_NEGATIVE = 0
    private const val INPUT_POSITIVE = 1
    private const val OUTPUT_NEGATIVE = 2
    private const val OUTPUT_POSITIVE = 3
    private const val RED = 0
    private const val BLUE = 1

    private const val PLANT_POTENTIAL = 800.0
    private const val WORKSHOP_POTENTIAL = 480.0
    private const val LOAD_POTENTIAL = 240.0
    private const val LOAD_RESISTANCE = 1.28

    private fun SceneBuilder.gridConverter(x: Int, z: Int, yaw: Float): GridConverterBlockEntity {
        bigBlock(x, z, Eln2PowerDevices.GRID_CONVERTER_BLOCK_ITEM.get(), yaw = yaw)

        return level.getBlockEntity(position(x, 0, z)) as GridConverterBlockEntity
    }

    private fun SceneBuilder.highPowerConverter(x: Int, z: Int): HighPowerConverterBlockEntity {
        bigBlock(x, z, Eln2PowerDevices.HIGH_POWER_CONVERTER_BLOCK_ITEM.get())

        return level.getBlockEntity(position(x, 0, z)) as HighPowerConverterBlockEntity
    }

    private fun SceneBuilder.pole(x: Int, z: Int) = level.getBlockEntity(position(x, 0, z)) as GridPoleBlockEntity

    private fun SceneBuilder.groundInterface(x: Int, z: Int): Part {
        part(x - 1, z, Eln2BasicComponents.GROUND_PART)

        return part(x, z, Eln2Grid.POWER_GRID_INTERFACE_PART)
    }

    private fun SceneBuilder.rheostat(x: Int, z: Int): ResistanceHeaterBlockEntity {
        MachinePorts.placeCellBlock(
            level, position(x, 0, z), Eln2HeatGenerators.RHEOSTAT_BLOCK.block.get().defaultBlockState()
        )

        return level.getBlockEntity(position(x, 0, z)) as ResistanceHeaterBlockEntity
    }

    private val POWER_GRID = Scene(
        "power_grid",
        listOf(
            Shot("overview", Vec3(32.0, 13.0, 38.0), Vec3(31.0, 4.0, 10.0), 200),
            Shot("plant", Vec3(1.0, 7.0, 21.0), Vec3(8.0, 3.0, 8.0), 20),
            Shot("substation", Vec3(38.0, 8.0, 22.0), Vec3(46.0, 2.0, 8.0), 20),
            Shot("workshops", Vec3(63.0, 7.0, 22.0), Vec3(51.0, 1.0, 9.0), 20)
        )
    ) {
        floor(62, 30)

        val source = part(1, 8, Eln2BasicComponents.VOLTAGE_SOURCE_PART, FacingDirection.EAST)
        val plant = part(2, 8, Eln2Grid.POWER_GRID_INTERFACE_PART)
        val plantGround = groundInterface(2, 4)
        val stationGround = groundInterface(49, 8)
        val stepUp = listOf(gridConverter(5, 6, 180.0f), gridConverter(5, 11, 180.0f))
        val stepDown = listOf(gridConverter(45, 5, 0.0f), gridConverter(45, 10, 0.0f))
        val workshops = listOf(2, 6, 10, 14).map { highPowerConverter(51, it) }

        bigBlock(12, 8, Eln2Grid.LATTICE_TOWER_BLOCK_ITEM.get(), yaw = 90.0f)
        bigBlock(38, 8, Eln2Grid.LATTICE_TOWER_BLOCK_ITEM.get(), yaw = 90.0f)
        bigBlock(56, 14, Eln2Grid.DOUBLE_GRID_POLE_BLOCK_ITEM.get())
        bigBlock(56, 27, Eln2Grid.DOUBLE_GRID_POLE_BLOCK_ITEM.get())

        stepDown.forEach { it.cell.switchMode() }

        for (converter in stepUp) {
            connectTerminal(level, converter, GridConverterObject.LOW_POSITIVE, plant)
            connectTerminal(level, converter, GridConverterObject.LOW_NEGATIVE, plantGround)
            connectTerminals(level, converter, GridConverterObject.HIGH_POSITIVE, pole(12, 8), RED)
            connectTerminals(level, converter, GridConverterObject.HIGH_NEGATIVE, pole(12, 8), BLUE)
        }

        for (channel in listOf(RED, BLUE)) {
            connectTerminals(level, pole(12, 8), channel, pole(38, 8), channel)
            connectTerminals(level, pole(56, 14), channel, pole(56, 27), channel)
        }

        for (converter in stepDown) {
            connectTerminals(level, converter, GridConverterObject.HIGH_POSITIVE, pole(38, 8), RED)
            connectTerminals(level, converter, GridConverterObject.HIGH_NEGATIVE, pole(38, 8), BLUE)
            connectTerminal(level, converter, GridConverterObject.LOW_NEGATIVE, stationGround)
        }

        connectTerminals(
            level,
            stepDown[0], GridConverterObject.LOW_POSITIVE,
            stepDown[1], GridConverterObject.LOW_POSITIVE
        )

        workshops.forEachIndexed { index, workshop ->
            connectTerminals(
                level, stepDown[index / 2], GridConverterObject.LOW_POSITIVE, workshop, INPUT_POSITIVE
            )
            connectTerminal(level, workshop, INPUT_NEGATIVE, stationGround)
        }

        val loads = listOf(2, 6, 10).mapIndexed { index, z ->
            val positive = part(56, z, Eln2Grid.POWER_GRID_INTERFACE_PART)
            val negative = part(58, z, Eln2Grid.POWER_GRID_INTERFACE_PART)

            connectTerminal(level, workshops[index], OUTPUT_POSITIVE, positive)
            connectTerminal(level, workshops[index], OUTPUT_NEGATIVE, negative)

            rheostat(57, z)
        }

        connectTerminals(level, workshops[3], OUTPUT_POSITIVE, pole(56, 14), RED)
        connectTerminals(level, workshops[3], OUTPUT_NEGATIVE, pole(56, 14), BLUE)
        connectTerminal(level, pole(56, 27), RED, part(50, 27, Eln2Grid.POWER_GRID_INTERFACE_PART))
        connectTerminal(level, pole(56, 27), BLUE, part(52, 27, Eln2Grid.POWER_GRID_INTERFACE_PART))

        val farLoad = rheostat(51, 27)

        source.graph().runSuspended {
            source.cellAs<VoltageSourceCell>().voltageSource.source.potential = PLANT_POTENTIAL
            stepUp.forEach { it.cell.regulator.low.setPotential = PLANT_POTENTIAL }
            stepDown.forEach { it.cell.regulator.low.setPotential = WORKSHOP_POTENTIAL }
            workshops.forEach { it.cell.converter.setpointPotential = Quantity(LOAD_POTENTIAL, VOLT) }
            (loads + farLoad).forEach { it.cell.changeResistance(Quantity(LOAD_RESISTANCE, OHM)) }
        }

        return@Scene null
    }

    val ALL = listOf(POWER_GRID)
}
