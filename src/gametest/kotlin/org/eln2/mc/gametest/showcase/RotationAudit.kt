package org.eln2.mc.gametest.showcase

import dev.engine_room.flywheel.api.visualization.VisualizationManager
import dev.engine_room.flywheel.lib.instance.TransformedInstance
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.PauseScreen
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.world.item.Item
import net.minecraft.world.level.block.Blocks
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.sim.kinetic.KineticNode
import org.eln2.mc.LOG
import org.eln2.mc.common.cells.foundation.Cell
import org.eln2.mc.common.content.MultiJointCell
import org.eln2.mc.common.content.modules.Eln2Kinetic
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2Signal
import org.eln2.mc.common.parts.PartRegistry
import org.eln2.mc.common.parts.foundation.Part
import org.eln2.mc.gametest.cellAs
import org.eln2.mc.gametest.graph
import org.eln2.mc.mathematics.FacingDirection
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import java.lang.reflect.Modifier
import java.util.IdentityHashMap
import kotlin.math.abs

/**
 * Turns every machine together with a shaft and compares the rotations that are drawn.
 * */
object RotationAudit {
    private const val SPACING = 11
    private const val COLUMNS = 6
    private const val SHAFT_SPEED = 2.0
    private const val MAX_SHAFT_DISTANCE = 3
    private const val MIN_ROTATION = 0.01f
    private const val PARALLEL = 0.95f
    private const val SPEED_TOLERANCE = 0.25f
    private const val WATER_WHEEL_HEIGHT = 2

    private class Subject(
        val name: String,
        val height: Int,
        val place: SceneBuilder.(x: Int, z: Int, turned: Boolean) -> Unit
    )

    private class Trial(val name: String, val shaft: BlockPos, val machine: BlockPos, val axis: Direction.Axis, val drive: () -> Unit)

    private val SUBJECTS = listOf(
        part("shaft") { Eln2Kinetic.PRIMITIVE_STANDARD_IRON_STRAIGHT_JOINT.partInfo },
        part("hub") { Eln2Kinetic.PRIMITIVE_STANDARD_IRON_HUB_JOINT.partInfo },
        part("gearbox") { Eln2Kinetic.IRON_GEARBOX_2.partInfo },
        part("hand_crank") { Eln2Kinetic.HAND_CRANK_PART },
        part("flywheel") { Eln2Kinetic.IRON_FLYWHEEL_PART },
        part("clutch") { Eln2Kinetic.FRICTION_CLUTCH_PART },
        part("brake") { Eln2Kinetic.SHAFT_BRAKE_PART },
        part("basic_dc_motor") { Eln2Kinetic.BASIC_DC_MOTOR_PART },
        part("industrial_dc_motor") { Eln2Kinetic.INDUSTRIAL_DC_MOTOR_PART },
        part("alternator") { Eln2Kinetic.ALTERNATOR_PART },
        part("variable_speed_motor") { Eln2Kinetic.VARIABLE_SPEED_MOTOR_PART },
        part("tachometer") { Eln2Signal.TACHOMETER_PART },
        block("centrifugal_pump") { Eln2Kinetic.CENTRIFUGAL_PUMP_BLOCK.item.get() },
        block("stirling_engine") { Eln2Kinetic.STIRLING_ENGINE_BLOCK.item.get() },
        block("conveyor_belt") { Eln2Kinetic.CONVEYOR_BELT_BLOCK.item.get() },
        block("bucket_elevator") { Eln2Kinetic.BUCKET_ELEVATOR_BLOCK.item.get() },
        block("water_wheel", WATER_WHEEL_HEIGHT) { Eln2Kinetic.WATER_WHEEL_BLOCK_ITEM.get() },
        block("harvester") { Eln2Kinetic.HARVESTER_BLOCK_ITEM.get() },
        block("pumpjack") { Eln2Petroleum.PUMPJACK_BLOCK_ITEM.get() },
        block("gas_wellhead") { Eln2Petroleum.GAS_WELLHEAD_BLOCK_ITEM.get() },
        block("diesel_engine") { Eln2Petroleum.DIESEL_ENGINE_BLOCK_ITEM.get() },
        block("gas_turbine") { Eln2Petroleum.GAS_TURBINE_BLOCK_ITEM.get() },
        block("crucible_furnace") { Eln2Processing.CRUCIBLE_FURNACE_BLOCK.item.get() },
        block("stirred_reactor") { Eln2Processing.STIRRED_REACTOR_BLOCK.item.get() },
        block("diamond_press") { Eln2Processing.DIAMOND_PRESS_BLOCK_ITEM.get() },
        block("crusher") { Eln2Processing.CRUSHER_PRIMITIVE_KINETIC.blockAndItem.item.get() }
    )

    @Volatile
    private var trials = emptyList<Trial>()

    private var before = emptyMap<BlockPos, Map<String, Quaternionf>>()
    private var paused = emptyMap<BlockPos, Map<String, Quaternionf>>()

    private fun part(name: String, item: () -> PartRegistry.PartRegistryItem) = Subject(name, 0) { x, z, turned ->
        part(x, z, item(), if (turned) FacingDirection.EAST else FacingDirection.NORTH)
    }

    private fun block(name: String, height: Int = 0, item: () -> Item) = Subject(name, height) { x, z, turned ->
        val clickedHeight = if (height == 0) 0 else height + 1

        bigBlock(x, z, item(), clickedHeight, if (turned) -90.0f else 180.0f)
    }

    private fun shot(name: String, delay: Int, action: ((Minecraft) -> Unit)? = null) =
        Shot(name, Vec3(33.0, 42.0, 75.0), Vec3(33.0, 0.0, 36.0), delay, action)

    val SCENE = Scene(
        "rotation",
        listOf(
            shot("overview", 60),
            shot("before", 1) { before = sample(it) },
            shot("after", 1) { compare(before, sample(it)) }
        )
    ) {
        placeSubjects()
    }

    val PAUSE_SCENE = Scene(
        "pause",
        listOf(
            shot("overview", 60),
            shot("running", 1) { before = sample(it) },
            shot("paused", 40) { it.setScreen(PauseScreen(true)) },
            shot("still_paused", 40) { paused = sample(it) },
            shot("resumed", 1) {
                comparePaused(before, paused, sample(it))
                it.setScreen(null)
            }
        )
    ) {
        placeSubjects()
    }

    private fun SceneBuilder.placeSubjects(): () -> Unit {
        val rows = (2 * SUBJECTS.size + COLUMNS - 1) / COLUMNS

        floor(COLUMNS * SPACING, rows * SPACING)

        val result = ArrayList<Trial>()

        SUBJECTS.flatMap { listOf(Pair(it, false), Pair(it, true)) }.forEachIndexed { index, (subject, turned) ->
            val x = index % COLUMNS * SPACING + SPACING / 2
            val z = index / COLUMNS * SPACING + SPACING / 2
            val name = subject.name + if (turned) "_east" else "_north"

            subject.place(this, x, z, turned)

            val trial = attachShaft(name, x, subject.height, z)

            if (trial == null) {
                LOG.error("SHOWCASE FAILED ROTATION $name has no place for a shaft")
            }
            else {
                result.add(trial)
            }
        }

        trials = result

        return {
            result.forEach { it.drive() }
        }
    }

    private fun SceneBuilder.attachShaft(name: String, x: Int, y: Int, z: Int): Trial? {
        for (distance in 1..MAX_SHAFT_DISTANCE) {
            for (direction in Direction.Plane.HORIZONTAL) {
                val shaftX = x + direction.stepX * distance
                val shaftZ = z + direction.stepZ * distance

                if (!level.getBlockState(position(shaftX, y, shaftZ)).isAir) {
                    continue
                }

                val facing = if (direction.axis == Direction.Axis.Z) FacingDirection.NORTH else FacingDirection.EAST

                if (y > 0) {
                    level.setBlockAndUpdate(position(shaftX, y - 1, shaftZ), Blocks.SMOOTH_STONE.defaultBlockState())
                }

                val shaft = part(shaftX, shaftZ, Eln2Kinetic.PRIMITIVE_STANDARD_IRON_STRAIGHT_JOINT.partInfo, facing, y)
                val remote = shaft.cellAs<MultiJointCell>().connections.firstOrNull()

                if (remote == null) {
                    level.setBlockAndUpdate(position(shaftX, y, shaftZ), Blocks.AIR.defaultBlockState())
                    continue
                }

                val node = findNode(remote)

                return Trial(name, position(shaftX, y, shaftZ), position(x, y, z), direction.axis) {
                    shaft.graph().runSuspended {
                        node.angularVelocity = SHAFT_SPEED
                    }
                }
            }
        }

        return null
    }

    private fun findNode(cell: Cell): KineticNode {
        val kinetic = cell.objects.kineticObject

        if (cell is MultiJointCell) {
            return cell.kinetic.nodes.filterNotNull().first()
        }

        val fields = fieldsOf(kinetic.javaClass).filter { KineticNode::class.java.isAssignableFrom(it.type) }

        return fields.first().get(kinetic) as KineticNode
    }

    private fun fieldsOf(type: Class<*>) = generateSequence<Class<*>>(type) { it.superclass }
        .takeWhile { it.name.startsWith("org.eln2.") }
        .flatMap { it.declaredFields.asSequence() }
        .filter { !Modifier.isStatic(it.modifiers) && !it.type.isPrimitive }
        .onEach { it.isAccessible = true }

    private fun sample(minecraft: Minecraft): Map<BlockPos, Map<String, Quaternionf>> {
        val manager = checkNotNull(VisualizationManager.get(minecraft.level!!)) {
            "Flywheel is off"
        }

        val visuals = manager.blockEntities()
        val storage = visuals.javaClass.getMethod("getStorage").also { it.isAccessible = true }.invoke(visuals)
        val lookup = storage.javaClass.getMethod("visualAtPos", Long::class.javaPrimitiveType).also { it.isAccessible = true }

        return trials.flatMap { listOf(it.shaft, it.machine) }.associateWith { position ->
            val result = LinkedHashMap<String, Quaternionf>()
            val visual = lookup.invoke(storage, position.asLong())

            if (visual != null) {
                collect("", visual, 0, IdentityHashMap(), result)
            }

            result
        }
    }

    private fun collect(
        path: String,
        value: Any?,
        depth: Int,
        visited: IdentityHashMap<Any, Unit>,
        result: MutableMap<String, Quaternionf>
    ) {
        if (value == null || depth > MAX_DEPTH) {
            return
        }

        if (value is TransformedInstance) {
            result[path] = Matrix4f(value.pose).getUnnormalizedRotation(Quaternionf())
            return
        }

        if (visited.put(value, Unit) != null) {
            return
        }

        when {
            value is Array<*> -> value.forEachIndexed { index, item -> collect("$path[$index]", item, depth + 1, visited, result) }
            value is List<*> -> value.forEachIndexed { index, item -> collect("$path[$index]", item, depth + 1, visited, result) }
            value is Map<*, *> -> value.values.forEachIndexed { index, item -> collect("$path{$index}", item, depth + 1, visited, result) }
            value is BlockEntity || value is Part || value is Cell -> { }

            value.javaClass.name.startsWith("org.eln2.") -> fieldsOf(value.javaClass).forEach {
                collect("$path.${it.name}", it.get(value), depth + 1, visited, result)
            }
        }
    }

    private fun rotationBetween(first: Quaternionf, second: Quaternionf): Vector3f {
        val delta = Quaternionf(second).mul(Quaternionf(first).conjugate())

        if (delta.w < 0.0f) {
            delta.set(-delta.x, -delta.y, -delta.z, -delta.w)
        }

        return Vector3f(delta.x, delta.y, delta.z).mul(2.0f)
    }

    private fun rotationsAlong(
        axis: Direction.Axis,
        first: Map<String, Quaternionf>?,
        second: Map<String, Quaternionf>?
    ): Map<String, Float> {
        val result = LinkedHashMap<String, Float>()

        second.orEmpty().forEach { (path, rotation) ->
            val previous = first?.get(path)
                ?: return@forEach

            val vector = rotationBetween(previous, rotation)
            val component = if (axis == Direction.Axis.X) vector.x else vector.z

            if (vector.length() > MIN_ROTATION && abs(component) > PARALLEL * vector.length()) {
                result[path] = component
            }
        }

        return result
    }

    private fun compare(first: Map<BlockPos, Map<String, Quaternionf>>, second: Map<BlockPos, Map<String, Quaternionf>>) {
        trials.forEach { trial ->
            val shaft = rotationsAlong(trial.axis, first[trial.shaft], second[trial.shaft])
            val machine = rotationsAlong(trial.axis, first[trial.machine], second[trial.machine])
            val turned = shaft.values.firstOrNull() ?: 0.0f
            val axles = machine.values.filter { abs(abs(it) - abs(turned)) < SPEED_TOLERANCE * abs(turned) }

            val agrees = turned != 0.0f && axles.isNotEmpty() &&
                shaft.values.all { it * turned > 0.0f } &&
                axles.all { it * turned > 0.0f }

            val verdict = if (agrees) "SHOWCASE ROTATION OK" else "SHOWCASE FAILED ROTATION"

            LOG.info("$verdict ${trial.name} shaft ${describe(shaft)} machine ${describe(machine)}")
        }
    }

    private fun findTurned(
        trial: Trial,
        first: Map<BlockPos, Map<String, Quaternionf>>,
        second: Map<BlockPos, Map<String, Quaternionf>>
    ) = listOf(trial.shaft, trial.machine).flatMap { position ->
        second[position].orEmpty().filter { (path, rotation) ->
            val previous = first[position]?.get(path)

            previous != null && rotationBetween(previous, rotation).length() > MIN_ROTATION
        }.keys
    }

    private fun comparePaused(
        running: Map<BlockPos, Map<String, Quaternionf>>,
        first: Map<BlockPos, Map<String, Quaternionf>>,
        second: Map<BlockPos, Map<String, Quaternionf>>
    ) {
        trials.forEach { trial ->
            val turnedBefore = findTurned(trial, running, first)
            val turnedWhilePaused = findTurned(trial, first, second)

            val verdict = if (turnedBefore.isNotEmpty() && turnedWhilePaused.isEmpty()) {
                "SHOWCASE PAUSE OK"
            }
            else {
                "SHOWCASE FAILED PAUSE"
            }

            LOG.info("$verdict ${trial.name} turned before ${turnedBefore.size} while paused $turnedWhilePaused")
        }
    }

    private fun describe(rotations: Map<String, Float>) = rotations.entries.joinToString(prefix = "[", postfix = "]") { (path, value) ->
        "${path.substringAfter("parts")} ${"%.2f".format(value)}"
    }

    private const val MAX_DEPTH = 5
}
