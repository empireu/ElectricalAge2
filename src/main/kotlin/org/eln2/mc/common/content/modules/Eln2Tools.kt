@file:Suppress("unused")

package org.eln2.mc.common.content.modules

import org.ageseries.libage.data.*
import org.eln2.mc.common.content.CarbideLampOptions
import org.eln2.mc.common.content.ChainsawItem
import org.eln2.mc.common.content.ChainsawOptions
import org.eln2.mc.common.content.CoilgunItem
import org.eln2.mc.common.content.CoilgunOptions
import org.eln2.mc.common.content.DivingHelmetItem
import org.eln2.mc.common.content.DrillItem
import org.eln2.mc.common.content.DrillModel
import org.eln2.mc.common.content.ExoskeletonItem
import org.eln2.mc.common.content.ExoskeletonOptions
import org.eln2.mc.common.content.FlashlightItem
import org.eln2.mc.common.content.FlashlightModel
import org.eln2.mc.common.content.HandbookItem
import org.eln2.mc.common.content.MinersHelmetItem
import org.eln2.mc.common.content.OxygenTankItem
import org.eln2.mc.common.content.OxygenTankOptions
import org.eln2.mc.common.content.ScrewdriverItem
import org.eln2.mc.common.content.WrenchItem
import org.eln2.mc.common.items.ItemCategory
import org.eln2.mc.common.items.ItemRegistry.item
import org.eln2.mc.common.sounds.SoundRegistry.soundEventVariableRange
import org.joml.Vector3f

object Eln2Tools : ContentModule() {
    val HANDBOOK = item("handbook") { HandbookItem() }

    val WRENCH = item("wrench") { WrenchItem() }

    val SCREWDRIVER = item("screwdriver") { ScrewdriverItem() }

    val DRILL_MODEL = DrillModel(
        baseSpeed = 12.0f,
        powerDemand = Quantity(200.0, WATT),
        areaPowerDemandMultiplier = 2.0,
    )

    val DRILL = item("drill") {
        DrillItem(DRILL_MODEL)
    }

    val FLASHLIGHT_MODEL = FlashlightModel(
        powerDemand = Quantity(50.0, WATT),
        nominalIntensity = 1.0f,
        nominalRange = 24.0f,
        halfAngleDeg = 30.0f,
        color = Vector3f(1.0f, 0.95f, 0.8f),
    )

    val FLASHLIGHT = item("flashlight") {
        FlashlightItem(FLASHLIGHT_MODEL)
    }

    val COILGUN_OPTIONS = CoilgunOptions(
        storeCapacity = Quantity(12.0, KILO * JOULE),
        chargingPower = Quantity(400.0, WATT),
        shotEnergy = Quantity(2.0, KILO * JOULE),
        damage = 12.0,
        reach = 64.0,
        maximumTargets = 3,
        pierceFactor = 0.6,
        cooldown = 12
    )

    val COILGUN = item("coilgun") { CoilgunItem(COILGUN_OPTIONS) }

    val COILGUN_SHOT_SOUND = soundEventVariableRange("coilgun.shot")

    val CHAINSAW_OPTIONS = ChainsawOptions(
        storeCapacity = Quantity(30.0, KILO * JOULE),
        chargingPower = Quantity(400.0, WATT),
        energyPerBlock = Quantity(500.0, JOULE),
        woodSpeed = 14.0f,
        leavesSpeed = 20.0f,
        maximumLogs = 160,
        maximumSpread = 6,
        minimumLeaves = 6
    )

    val CHAINSAW = item("chainsaw") { ChainsawItem(CHAINSAW_OPTIONS) }

    val CHAINSAW_CUT_SOUND = soundEventVariableRange("chainsaw.cut")

    val EXOSKELETON_OPTIONS = ExoskeletonOptions(
        storeCapacity = Quantity(20.0, KILO * JOULE),
        restartEnergy = Quantity(2.0, KILO * JOULE),
        chargingPower = Quantity(400.0, WATT),
        walkingPower = Quantity(100.0, WATT),
        sprintingPower = Quantity(250.0, WATT),
        jumpEnergy = Quantity(800.0, JOULE),
        fallEnergyPerMeter = Quantity(800.0, JOULE),
        speedBonus = 0.3,
        stepHeightBonus = 0.5,
        jumpVelocityBonus = 0.14
    )

    val OXYGEN_TANK_OPTIONS = OxygenTankOptions(capacity = 4000, ticksPerMillibucket = 5)

    val DIVING_HELMET = item("diving_helmet") { DivingHelmetItem() }

    val OXYGEN_TANK = item("oxygen_tank") { OxygenTankItem(OXYGEN_TANK_OPTIONS) }

    val CARBIDE_LAMP_OPTIONS = CarbideLampOptions(
        ticksPerCarbide = 12000,
        intensity = 0.7f,
        range = 20.0f,
        halfAngle = 42.0f,
        color = Vector3f(1.0f, 0.88f, 0.62f)
    )

    val MINERS_HELMET = item("miners_helmet") { MinersHelmetItem(CARBIDE_LAMP_OPTIONS) }

    val EXOSKELETON = item("exoskeleton") {
        ExoskeletonItem(EXOSKELETON_OPTIONS)
    }

    init {
        assignCategory(
            ItemCategory.Gear,
            HANDBOOK, WRENCH, SCREWDRIVER, DRILL, CHAINSAW, FLASHLIGHT, COILGUN,
            EXOSKELETON, DIVING_HELMET, OXYGEN_TANK, MINERS_HELMET
        )
    }
}
