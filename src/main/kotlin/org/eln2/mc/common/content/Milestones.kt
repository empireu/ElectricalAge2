@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package org.eln2.mc.common.content

import com.google.gson.JsonObject
import com.google.gson.JsonSyntaxException
import net.minecraft.advancements.critereon.AbstractCriterionTriggerInstance
import net.minecraft.advancements.critereon.ContextAwarePredicate
import net.minecraft.advancements.critereon.DeserializationContext
import net.minecraft.advancements.critereon.SerializationContext
import net.minecraft.advancements.critereon.SimpleCriterionTrigger
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.util.GsonHelper
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import org.ageseries.libage.data.requireLocator
import org.eln2.mc.Locators
import org.eln2.mc.OnServerThread
import org.eln2.mc.common.cells.foundation.Cell
import org.eln2.mc.resource

enum class Milestone(val id: String) {
    HandCrankTurned("hand_crank_turned"),
    WaterWheelTurning("water_wheel_turning"),
    LampLit("lamp_lit"),
    SteamTurbineRunning("steam_turbine_running"),
    OilStruck("oil_struck"),
    DieselEngineRunning("diesel_engine_running"),
    DieselEngineLoaded("diesel_engine_loaded"),
    GasTurbineLoaded("gas_turbine_loaded"),
    CableMelted("cable_melted"),
    MachineDestroyed("machine_destroyed"),
    FlywheelBurst("flywheel_burst"),
    BoilerBurst("boiler_burst"),
    Transported("transported");

    fun createCriterion() = MilestoneTrigger.Instance(ContextAwarePredicate.ANY, this)

    @OnServerThread
    fun reach(player: ServerPlayer) {
        MilestoneTrigger.trigger(player, this)
    }

    @OnServerThread
    fun reachNear(level: Level, position: Vec3) {
        if (level !is ServerLevel) {
            return
        }

        level.players().toList().forEach { player ->
            if (player.position().closerThan(position, RADIUS)) {
                reach(player)
            }
        }
    }

    @OnServerThread
    fun reachNear(cell: Cell) {
        reachNear(cell.graph.level, cell.locator.requireLocator(Locators.BLOCK).center)
    }

    companion object {
        private const val RADIUS = 48.0

        fun byId(id: String) = entries.firstOrNull { it.id == id }
    }
}

object MilestoneTrigger : SimpleCriterionTrigger<MilestoneTrigger.Instance>() {
    private const val MILESTONE = "milestone"

    private val ID = resource("milestone")

    override fun getId() = ID

    override fun createInstance(
        pJson: JsonObject,
        pPredicate: ContextAwarePredicate,
        pDeserializationContext: DeserializationContext
    ): Instance {
        val id = GsonHelper.getAsString(pJson, MILESTONE)

        val milestone = Milestone.byId(id)
            ?: throw JsonSyntaxException("Unknown milestone $id")

        return Instance(pPredicate, milestone)
    }

    fun trigger(player: ServerPlayer, milestone: Milestone) {
        trigger(player) {
            it.milestone == milestone
        }
    }

    class Instance(player: ContextAwarePredicate, val milestone: Milestone) :
        AbstractCriterionTriggerInstance(ID, player)
    {
        override fun serializeToJson(pConditions: SerializationContext): JsonObject =
            super.serializeToJson(pConditions).also {
                it.addProperty(MILESTONE, milestone.id)
            }
    }
}

class SustainedMilestone(private val cell: Cell, private val milestone: Milestone, private val holdTime: Double) {
    private var heldFor = 0.0

    @OnServerThread
    fun update(dt: Double, isHeld: Boolean) {
        if (!isHeld) {
            heldFor = 0.0
            return
        }

        heldFor += dt

        if (heldFor >= holdTime) {
            heldFor = 0.0
            milestone.reachNear(cell)
        }
    }
}
