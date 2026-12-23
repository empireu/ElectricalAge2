package org.eln2.mc.gametest.showcase

import net.minecraft.world.phys.Vec3
import org.eln2.mc.common.content.ClutchCell
import org.eln2.mc.common.content.HandCrankCell
import org.eln2.mc.common.content.VoltageSourceCell
import org.eln2.mc.common.content.modules.Eln2BasicComponents
import org.eln2.mc.common.content.modules.Eln2Kinetic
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

    val ALL = listOf(DRIVETRAIN)
}
