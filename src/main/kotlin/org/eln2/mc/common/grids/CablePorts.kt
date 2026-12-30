package org.eln2.mc.common.grids

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.level.Level
import net.minecraft.world.phys.HitResult
import org.ageseries.libage.data.Locator
import org.ageseries.libage.data.put
import org.ageseries.libage.data.requireLocator
import org.ageseries.libage.sim.Pole
import org.ageseries.libage.mathematics.geometry.Rotation2d
import org.ageseries.libage.mathematics.geometry.Vector3d
import org.eln2.mc.Locators
import org.eln2.mc.client.render.foundation.MyColor
import org.eln2.mc.common.cells.foundation.Cell
import org.eln2.mc.common.cells.foundation.CellAndContainerHandle
import org.eln2.mc.common.cells.foundation.CellCreateInfo
import org.eln2.mc.common.cells.foundation.CellEnvironment
import org.eln2.mc.common.cells.foundation.CellLayer
import org.eln2.mc.common.cells.foundation.CellProvider
import org.eln2.mc.common.cells.foundation.ElectricalSize
import org.eln2.mc.common.cells.foundation.SidedElectrical
import org.eln2.mc.common.cells.foundation.SidedElectricalMapped
import org.eln2.mc.common.cells.foundation.ifNode
import org.eln2.mc.common.parts.foundation.transformPartWorld
import org.eln2.mc.common.specs.foundation.SpecGeometry
import org.eln2.mc.extensions.cast
import org.eln2.mc.extensions.getViewRay
import org.eln2.mc.extensions.plus
import org.eln2.mc.extensions.vector3d
import org.eln2.mc.getPlayerPOVHitResult
import org.eln2.mc.mathematics.Base6Direction3d
import org.eln2.mc.mathematics.FacingDirection
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.min

/**
 * A side of a device where a wire can connect.
 * Its terminal connects to the same pin as a wire on that side.
 * */
class CablePort(val side: Base6Direction3d, val category: GridMaterialCategory, private val pole: Pole?) {
    val terminalID get() = FIRST_TERMINAL_ID + side.id

    val color get() = when {
        category == GridMaterialCategory.SignalGrid -> SIGNAL_COLOR
        pole == Pole.Positive -> POSITIVE_COLOR
        pole == Pole.Negative -> NEGATIVE_COLOR
        else -> POWER_COLOR
    }

    companion object {
        private const val FIRST_TERMINAL_ID = 1000
        private val SIGNAL_COLOR = MyColor(1.0f, 1.0f, 0.8f, 0.1f)
        private val POSITIVE_COLOR = MyColor(1.0f, 1.0f, 0.0f, 0.0f)
        private val NEGATIVE_COLOR = MyColor(1.0f, 0.0f, 0.0f, 1.0f)
        private val POWER_COLOR = MyColor(1.0f, 1.0f, 0.58f, 0.44f)
        private val SIDES = Base6Direction3d.entries.filter { it.isHorizontal }
        private val PORTS_BY_PROVIDER = ConcurrentHashMap<ResourceLocation, List<CablePort>>()

        fun findAll(provider: CellProvider<*>): List<CablePort> =
            PORTS_BY_PROVIDER.computeIfAbsent(provider.id) { findPorts(createSample(provider)) }

        private fun createSample(provider: CellProvider<*>): Cell {
            val locator = Locators.buildLocator {
                it.put(CELL_LAYER, CellLayer.Block)
                it.put(BLOCK, BlockPos.ZERO)
                it.put(SUBSTRATE_FACE, Direction.UP)
                it.put(CONVENTIONAL_FACING, FacingDirection.NORTH)
            }

            return provider.create(CellCreateInfo(locator, provider.id, CellEnvironment.STANDARD))
        }

        private fun findPorts(cell: Cell): List<CablePort> {
            if (!cell.hasCablePorts) {
                return emptyList()
            }

            return SIDES.mapNotNull { side ->
                val neighbor = findNeighbor(cell.locator, side)
                val pole = (cell as? SidedElectricalMapped<*>)?.electricalMap?.evaluateOrNull(cell.locator, neighbor)

                when ((cell as SidedElectrical<*>).getElectricalSizeOnSide(side, neighbor)) {
                    ElectricalSize.Standard, ElectricalSize.Any -> CablePort(side, GridMaterialCategory.MicroGrid, pole)
                    ElectricalSize.Signal -> CablePort(side, GridMaterialCategory.SignalGrid, pole)
                    null -> null
                }
            }
        }

        private fun findNeighbor(device: Locator, side: Base6Direction3d) = Locators.buildLocator {
            it.put(CELL_LAYER, CellLayer.Part)
            it.put(BLOCK, device.requireLocator(BLOCK) + device.transformPartWorld(side))
            it.put(SUBSTRATE_FACE, device.requireLocator(SUBSTRATE_FACE))
            it.put(CONVENTIONAL_FACING, FacingDirection.NORTH)
        }

        fun findNeighbor(device: Locator, terminalID: Int) =
            findSide(terminalID)?.let { findNeighbor(device, it) }

        fun isPort(terminalID: Int) = findSide(terminalID) != null

        fun findSide(device: Locator, terminalID: Int) = findSide(terminalID)?.let { device.transformPartWorld(it) }

        private fun findSide(terminalID: Int) = SIDES.firstOrNull { FIRST_TERMINAL_ID + it.id == terminalID }
    }
}

/**
 * The terminals for the [CablePort]s of a device.
 * They are the same every time the device is loaded, so they are neither saved nor sent to the client.
 * @param base The center of the side of the device that is on the substrate.
 * @param size The size of the device, with the normal of the substrate as Y.
 * */
class CablePortTerminals(
    private val level: Level,
    private val locator: Locator,
    private val base: Vector3d,
    private val size: Vector3d,
    ports: List<CablePort>,
    private val cellAccessor: () -> Cell
) {
    private val terminals = GridTerminalSystem(level)

    val containerID: UUID = UUID.nameUUIDFromBytes("${level.dimension().location()} $locator".toByteArray())

    init {
        ports.forEach(::defineTerminal)
        terminals.initializeDerived(containerID)
    }

    private fun defineTerminal(port: CablePort) {
        val outwards = locator.transformPartWorld(port.side).vector3d
        val isAlongX = port.side == Base6Direction3d.Left || port.side == Base6Direction3d.Right
        val depth = if (isAlongX) {
            size.x
        }
        else {
            size.z
        }
        val width = min(WIDTH, size.x + size.z - depth)
        val height = min(HEIGHT, size.y)
        val distance = (depth - DEPTH) / 2.0
        val box = SpecGeometry.boundingBox(
            base + outwards * (distance + PROTRUSION),
            Rotation2d.identity,
            if (isAlongX) {
                Vector3d(DEPTH, height, width)
            }
            else {
                Vector3d(width, height, DEPTH)
            },
            locator.requireLocator(Locators.CONVENTIONAL_FACING),
            locator.requireLocator(Locators.SUBSTRATE_FACE)
        )
        val normal = locator.requireLocator(Locators.SUBSTRATE_FACE).vector3d
        val attachment = base + outwards * distance + normal * (port.category.wallRadius ?: (height / 2.0))

        terminals.defineTerminal<GridTerminal>(
            port.terminalID,
            TerminalFactories.createForCell(
                locator, attachment, box, port.color, listOf(port.category), cellAccessor
            )
        )
    }

    fun mapTo(cell: Cell) {
        cell.ifNode<GridNode> { it.mapMissing(terminals) }
    }

    fun pick(player: LivingEntity): GridTerminal? {
        if (terminals.instances.isEmpty() || player !is Player) {
            return null
        }

        val terminal = terminals.pick(player) ?: return null
        val ray = player.getViewRay()
        val hit = getPlayerPOVHitResult(level, player)
        val distance = terminal.intersect(ray)!! distanceTo ray.origin

        return terminal.takeIf {
            hit.type == HitResult.Type.BLOCK && distance <= (hit.location.cast() distanceTo ray.origin) + PICK_DEPTH
        }
    }

    fun findByEndpointID(endpointID: UUID) = terminals.getByEndpointID(endpointID)

    fun collectStagingCells(results: MutableSet<CellAndContainerHandle>) = terminals.collectStagingCells(results)

    val instances get() = terminals.instances

    companion object {
        private const val WIDTH = 6.0 / 16.0
        private const val HEIGHT = 6.0 / 16.0
        private const val DEPTH = 3.0 / 16.0
        private const val PROTRUSION = 0.25 / 16.0
        private const val PICK_DEPTH = 3.0 / 16.0
    }
}

/**
 * Finds the direction in which [point] is close to the side of a device, along the substrate.
 * It is null when the point is close to the middle.
 * */
fun findNearestSide(center: Vector3d, size: Vector3d, substrate: Direction.Axis?, point: Vector3d): Direction? {
    val offset = point - center

    fun nearness(direction: Direction) = (offset dot direction.vector3d) / abs(size dot direction.vector3d) * 2.0

    return Direction.entries
        .filter { it.axis != substrate }
        .maxBy(::nearness)
        .takeIf { nearness(it) > SIDE_NEARNESS }
}

private const val SIDE_NEARNESS = 0.4
