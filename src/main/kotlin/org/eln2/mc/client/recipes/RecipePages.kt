package org.eln2.mc.client.recipes

import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.level.ItemLike
import net.minecraft.world.level.material.Fluids
import net.minecraft.world.level.material.Fluid
import net.minecraftforge.fluids.FluidStack
import org.ageseries.libage.data.Energy
import org.ageseries.libage.data.JOULE
import org.ageseries.libage.data.KELVIN
import org.ageseries.libage.data.NEWTON_METER
import org.ageseries.libage.data.OHM
import org.ageseries.libage.data.Quantity
import org.ageseries.libage.data.Temperature
import org.ageseries.libage.data.classify
import org.eln2.mc.Eln2Config
import org.eln2.mc.common.content.modules.Eln2Chemistry
import org.eln2.mc.common.content.modules.Eln2ForgeFluids
import org.eln2.mc.common.content.modules.Eln2Ingredients
import org.eln2.mc.common.content.modules.Eln2Petroleum
import org.eln2.mc.common.content.modules.Eln2Processing
import org.eln2.mc.common.content.modules.Eln2SteamTurbine
import org.eln2.mc.common.content.processing.*
import org.eln2.mc.common.fluids.foundation.FluidTransformationManager
import org.eln2.mc.common.fluids.foundation.PhysicalFluidManager
import org.eln2.mc.common.recipes.foundation.CatalyzedSimpleProcessingRecipe
import org.eln2.mc.common.recipes.foundation.DirectSimpleProcessingRecipe
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val TICKS_PER_SECOND = 20.0

private fun formatDuration(seconds: Double): String {
    val total = seconds.roundToInt()
    val minutes = total / 60
    val rest = total % 60

    return when {
        minutes == 0 -> "$rest s"
        rest == 0 -> "$minutes min"
        else -> "$minutes min $rest s"
    }
}

private fun formatTemperature(temperature: Quantity<Temperature>) =
    Eln2Config.clientConfig.classifyWithOverride(temperature)

private fun formatTemperatures(minimum: Double, maximum: Double) =
    "${formatTemperature(Quantity(minimum, KELVIN))} - ${formatTemperature(Quantity(maximum, KELVIN))}"

private fun note(name: String) = Component.translatable("jei.eln2.note.$name")

private fun PageContent.time(seconds: Double, description: String = "time") {
    fact(FactIcon.Time, formatDuration(seconds), description)
}

//#region Machines

class SingleItemPage(name: String, machines: List<ItemLike>) :
    RecipePage<DirectSimpleProcessingRecipe>(name, DirectSimpleProcessingRecipe::class.java, machines)
{
    override fun describe(recipe: DirectSimpleProcessingRecipe, page: PageContent) {
        page.input(recipe.input)
        page.output(recipe.output)
        page.time(recipe.duration, "time_full_speed")
    }
}

class OilPressingPage(machines: List<ItemLike>) :
    RecipePage<OilPressingRecipe>("oil_pressing", OilPressingRecipe::class.java, machines, rows = 2)
{
    override fun describe(recipe: OilPressingRecipe, page: PageContent) {
        page.input(recipe.input.items.map { it.copyWithCount(recipe.inputCount) })
        page.output(recipe.outputFluid)
        page.output(recipe.outputItem)
        page.time(recipe.duration, "time_full_speed")
    }
}

class CatalyzedPage(name: String, machines: List<ItemLike>) : RecipePage<CatalyzedSimpleProcessingRecipe>(
    name, CatalyzedSimpleProcessingRecipe::class.java, machines, hasCatalysts = true
) {
    override fun describe(recipe: CatalyzedSimpleProcessingRecipe, page: PageContent) {
        page.input(recipe.input)
        page.catalyst(recipe.catalyst, note("not_consumed"))
        page.output(recipe.output)
        page.time(recipe.duration, "time_full_speed")
    }
}

class AlloyingPage(machines: List<ItemLike>) : RecipePage<AlloyingRecipe>(
    "alloying", AlloyingRecipe::class.java, machines, rows = 2
) {
    override fun describe(recipe: AlloyingRecipe, page: PageContent) {
        page.input(recipe.inputItems)
        page.output(recipe.output)
        page.time(recipe.duration / TICKS_PER_SECOND)
        page.fact(
            FactIcon.Fuel,
            formatDuration(recipe.duration / TICKS_PER_SECOND),
            "furnace_fuel"
        )
    }
}

class CruciblePage(machines: List<ItemLike>) : RecipePage<AlloyingRecipe>(
    "crucible", AlloyingRecipe::class.java, machines, rows = 2
) {
    override fun describe(recipe: AlloyingRecipe, page: PageContent) {
        page.input(recipe.inputItems)
        page.output(recipe.output)
        page.time(recipe.duration / TICKS_PER_SECOND, "time_full_speed")
        page.fact(
            FactIcon.Temperature,
            formatTemperature(Eln2Processing.CRUCIBLE_FURNACE_OPTIONS.workingTemperature),
            "minimum_temperature"
        )
    }
}

class ReactingPage(machines: List<ItemLike>) : RecipePage<ReactingRecipe>(
    "reacting", ReactingRecipe::class.java, machines, rows = 2, hasCatalysts = true, factRows = 2
) {
    override fun describe(recipe: ReactingRecipe, page: PageContent) {
        val conditions = recipe.conditions

        page.reactants(recipe)
        recipe.outputFluids.forEach { page.output(it) }
        page.output(recipe.outputItem)
        page.time(!conditions.duration, "time_full_speed")
        page.fact(FactIcon.Energy, conditions.releasedHeat.classify(), "released_heat")
        page.fact(
            FactIcon.Temperature,
            formatTemperatures(!conditions.minTemperature, !conditions.maxTemperature),
            "reaction_temperature"
        )
    }
}

/**
 * For machines that don't control their temperature.
 * */
class FluidReactionPage(name: String, machines: List<ItemLike>) : RecipePage<ReactingRecipe>(
    name, ReactingRecipe::class.java, machines, rows = 2
) {
    override fun describe(recipe: ReactingRecipe, page: PageContent) {
        recipe.inputFluids.forEach { page.input(it) }
        recipe.outputFluids.forEach { page.output(it) }
        page.time(!recipe.conditions.duration)
    }
}

class HeatedReactionPage(
    name: String,
    machine: ItemLike,
    private val options: HeatedReactionOptions,
    rows: Int = 1,
    hasCatalysts: Boolean = true,
    factRows: Int = 2
) : RecipePage<ReactingRecipe>(
    name, ReactingRecipe::class.java, listOf(machine), rows, hasCatalysts, factRows
) {
    override fun describe(recipe: ReactingRecipe, page: PageContent) = page.heatedReaction(recipe, options)
}

class CalciningPage(machines: List<ItemLike>) : RecipePage<ReactingRecipe>(
    "calcining", ReactingRecipe::class.java, machines, rows = 2, hasCatalysts = true, factRows = 2
) {
    override fun describe(recipe: ReactingRecipe, page: PageContent) {
        val conditions = recipe.conditions

        page.reactants(recipe)
        recipe.outputFluids.forEach { page.output(it) }
        page.output(recipe.outputItem)
        page.time(!conditions.duration, "time_full_speed")
        page.fact(
            FactIcon.Temperature,
            formatTemperatures(!conditions.minTemperature, !conditions.maxTemperature),
            "reaction_temperature"
        )
    }
}

private fun PageContent.reactants(recipe: ReactingRecipe) {
    recipe.inputFluids.forEach { input(it) }

    if (!recipe.inputItem.isEmpty) {
        input(recipe.inputItem.items.map { it.copyWithCount(recipe.inputCount) })
    }

    if (recipe.catalyst.isEmpty) {
        return
    }

    if (recipe.catalystCount > 1) {
        input(recipe.catalyst.items.map { it.copyWithCount(recipe.catalystCount) })
    }
    else {
        val key = if (recipe.isCatalystUsedUp) {
            "additive"
        }
        else {
            "not_consumed"
        }

        catalyst(recipe.catalyst, note(key))
    }
}

private fun PageContent.heatedReaction(recipe: ReactingRecipe, options: HeatedReactionOptions) {
    val conditions = recipe.conditions

    reactants(recipe)
    recipe.outputFluids.forEach { output(it) }
    output(recipe.outputItem)
    time(!conditions.duration)
    fact(FactIcon.Power, options.heater.holdingPower(conditions.middleTemperature).classify(), "holding_power")

    if (!conditions.absorbedPower > 0.0) {
        fact(FactIcon.Energy, (-conditions.releasedHeat).classify(), "absorbed_heat")
    }

    fact(
        FactIcon.Temperature,
        formatTemperatures(!conditions.minTemperature, !conditions.maxTemperature),
        "reaction_temperature"
    )
}

class MoltenElectrolysisPage(machine: ItemLike, private val options: MoltenSaltPotOptions) :
    RecipePage<MoltenElectrolysisRecipe>(
        "molten_electrolysis",
        MoltenElectrolysisRecipe::class.java,
        listOf(machine),
        rows = 2,
        hasCatalysts = true,
        factRows = 2
    )
{
    override fun describe(recipe: MoltenElectrolysisRecipe, page: PageContent) {
        val duration = options.duration(recipe.charge)

        val anodeNote = if (recipe.batchesPerAnode > 0) {
            Component.translatable("jei.eln2.note.wearing_anode", recipe.batchesPerAnode)
        }
        else {
            note("not_consumed")
        }

        page.input(recipe.feed.items.map { it.copyWithCount(recipe.feedCount) })
        page.catalyst(recipe.salt.items.map { it.copyWithCount(recipe.saltCount) }, note("molten_salt"))
        page.catalyst(recipe.anode, anodeNote)
        page.output(recipe.outputItem)
        page.output(recipe.outputFluid)
        page.time(!duration, "time_full_power")
        page.fact(FactIcon.Energy, Quantity<Energy>(!options.ratedPower * !duration).classify(), "energy")
        page.fact(FactIcon.Temperature, formatTemperature(recipe.meltingTemperature), "bath_melting_point")
    }
}

class CrackingPage(machines: List<ItemLike>) : RecipePage<ReactingRecipe>(
    "cracking", ReactingRecipe::class.java, machines, rows = 2, factRows = 2
) {
    override fun describe(recipe: ReactingRecipe, page: PageContent) {
        val conditions = recipe.conditions

        recipe.inputFluids.forEach { page.input(it) }
        recipe.outputFluids.forEach { page.output(it) }
        page.time(!conditions.duration)
        page.fact(FactIcon.Energy, (-conditions.releasedHeat).classify(), "absorbed_heat")
        page.fact(
            FactIcon.Temperature,
            formatTemperatures(!conditions.minTemperature, !conditions.maxTemperature),
            "reaction_temperature"
        )
    }
}

class WeldingPage(machines: List<ItemLike>) : RecipePage<AlloyingRecipe>(
    "welding", AlloyingRecipe::class.java, machines, rows = 4, hasCatalysts = true, factRows = 2
) {
    override fun describe(recipe: AlloyingRecipe, page: PageContent) {
        val options = Eln2Processing.HEAVY_ASSEMBLY_STATION_OPTIONS
        val rods = ItemStack(Eln2Processing.WELDING_ROD.get(), options.rodsNeeded(recipe))

        page.input(recipe.inputItems)
        page.catalyst(rods, note("used_up"))
        page.output(recipe.output)
        page.time(recipe.duration / TICKS_PER_SECOND, "time_full_power")
        page.fact(FactIcon.Energy, options.weldingEnergy(recipe).classify(), "energy")
        page.fact(FactIcon.Power, options.load.ratedPower.classify(), "rated_power")
    }
}

class ArcSmeltingPage(machines: List<ItemLike>) : RecipePage<AlloyingRecipe>(
    "arc_smelting", AlloyingRecipe::class.java, machines, rows = 2, factRows = 2
) {
    override fun describe(recipe: AlloyingRecipe, page: PageContent) {
        val options = Eln2Processing.ARC_FURNACE_OPTIONS

        page.input(recipe.inputItems)
        page.output(recipe.output)
        page.time(recipe.duration / TICKS_PER_SECOND, "time_full_power")
        page.fact(FactIcon.Energy, options.meltEnergy(recipe).classify(), "energy")
        page.fact(FactIcon.Temperature, formatTemperature(options.workingTemperature), "minimum_temperature")
        page.fact(FactIcon.Power, options.load.ratedPower.classify(), "rated_power")
    }
}

class CokingPage(machines: List<ItemLike>) : RecipePage<CokingRecipe>(
    "coking", CokingRecipe::class.java, machines, rows = 2
) {
    override fun describe(recipe: CokingRecipe, page: PageContent) {
        page.input(recipe.inputItems)
        recipe.outputItems?.forEach { page.output(it) }
        page.output(recipe.outputFluid)
        page.time(recipe.duration / TICKS_PER_SECOND)
    }
}

class BurningPage(machines: List<ItemLike>) : RecipePage<BurningRecipe>(
    "burning", BurningRecipe::class.java, machines, rows = 2, factRows = 2
) {
    override fun describe(recipe: BurningRecipe, page: PageContent) {
        page.input(recipe.inputItems)
        page.output(recipe.outputItem)
        page.output(recipe.outputFluid)
        page.time(recipe.duration / TICKS_PER_SECOND)
        page.fact(
            FactIcon.Flame,
            formatTemperatures(recipe.minTemperature, recipe.maxTemperature),
            "gas_temperature"
        )
    }
}

class VulcanizingPage(machines: List<ItemLike>) : RecipePage<VulcanizingRecipe>(
    "vulcanizing", VulcanizingRecipe::class.java, machines, factRows = 2
) {
    override fun describe(recipe: VulcanizingRecipe, page: PageContent) {
        page.input(recipe.input)
        page.output(recipe.output)
        page.output(recipe.burnOutput, note("overheated"))
        page.time(recipe.duration)
        page.fact(
            FactIcon.Temperature,
            formatTemperatures(recipe.minTemperature, recipe.maxTemperature),
            "temperature_range"
        )
    }
}

class HydrogenReductionPage(machines: List<ItemLike>) : RecipePage<HydrogenReductionRecipe>(
    "hydrogen_reduction", HydrogenReductionRecipe::class.java, machines, rows = 2, factRows = 2
) {
    override fun describe(recipe: HydrogenReductionRecipe, page: PageContent) {
        val flowRate = HydrogenReductionFurnaceBlockEntity.HYDROGEN_FLOW_RATE * TICKS_PER_SECOND

        page.input(recipe.inputItems)
        page.input(FluidStack(Eln2ForgeFluids.HYDROGEN.get(), recipe.hydrogenAmount))
        page.output(recipe.output)
        page.time(recipe.hydrogenAmount / flowRate, "time_optimal_temperature")
        page.fact(FactIcon.Energy, Quantity(recipe.energyCost * recipe.hydrogenAmount, JOULE).classify(), "energy")
        page.fact(FactIcon.Temperature, formatTemperature(recipe.minimumTemperature), "minimum_temperature")
        page.fact(FactIcon.Flame, formatTemperature(recipe.optimalTemperature), "optimal_temperature")
    }
}

class ElectrolysisPage(machines: List<ItemLike>) : RecipePage<AqueousElectrolysisRecipe>(
    "electrolysis", AqueousElectrolysisRecipe::class.java, machines, rows = 3, hasCatalysts = true
) {
    override fun describe(recipe: AqueousElectrolysisRecipe, page: PageContent) {
        val anode = note("anode")
        val cathode = note("cathode")

        page.catalyst(recipe.anodeElectrode, anode)

        when (recipe) {
            is NonSeparatedAqueousElectrolysisRecipe -> {
                page.input(recipe.inputFluid)
                page.output(recipe.outputGas)
                page.output(recipe.outputFluid)
            }
            is SeparatedAqueousElectrolysisRecipe -> {
                page.catalyst(recipe.separator, note("separator"))
                page.input(recipe.anodeInputFluid, anode)
                page.input(recipe.cathodeInputFluid, cathode)
                page.output(recipe.anodeOutputGas, anode)
                page.output(recipe.cathodeOutputGas, cathode)
                page.output(recipe.anodeOutputFluid, anode)
                page.output(recipe.cathodeOutputFluid, cathode)
            }
        }

        page.catalyst(recipe.cathodeElectrode, cathode)
        page.output(recipe.anodeOutputItem, anode)
        page.output(recipe.cathodeOutputItem, cathode)
        page.fact(FactIcon.Energy, Quantity(recipe.energyCost, JOULE).classify(), "energy")
        page.fact(FactIcon.Resistance, Quantity(recipe.resistance, OHM).classify(), "resistance")
    }
}

//#endregion

//#region Fluids

class PhaseChange(
    val fluid: Fluid,
    val amount: Int,
    val temperature: Quantity<Temperature>,
    val heat: Double,
    val isBoiling: Boolean,
    val products: List<FluidStack>
) {
    companion object {
        private const val AMOUNT = 1000

        private fun split(product: Fluid, residue: Fluid?, proportion: Int, productPerInput: Double) = listOfNotNull(
            FluidStack(product, (AMOUNT * proportion / 1000.0 * productPerInput).roundToInt()),
            residue?.let { FluidStack(it, (AMOUNT * (1000 - proportion) / 1000.0).roundToInt()) }
        )

        private fun expansionFactor(fluid: Fluid) = PhysicalFluidManager.requireProperties(fluid).gasExpansionFactor

        fun all() = FluidTransformationManager.transformationsByFluid.values.flatMap { transformation ->
            val boiling = transformation.boiling?.let {
                PhaseChange(
                    transformation.fluid,
                    AMOUNT,
                    it.temperature,
                    !it.enthalpy * AMOUNT,
                    true,
                    split(
                        it.resultGas, it.resultLiquidResidue, it.resultGasProportion,
                        expansionFactor(it.resultGas)
                    )
                )
            }

            val condensation = transformation.condensation?.let {
                val expansionFactor = expansionFactor(transformation.fluid)

                PhaseChange(
                    transformation.fluid,
                    AMOUNT,
                    it.temperature,
                    !it.enthalpy * AMOUNT / expansionFactor,
                    false,
                    split(it.resultLiquid, it.resultGasResidue, it.resultLiquidProportion, 1.0 / expansionFactor)
                )
            }

            listOfNotNull(boiling, condensation)
        }
    }
}

class PhaseChangePage(machines: List<ItemLike>) : RecipePage<PhaseChange>(
    "phase_change", PhaseChange::class.java, machines, factRows = 2
) {
    override fun describe(recipe: PhaseChange, page: PageContent) {
        val properties = PhysicalFluidManager.requireProperties(recipe.fluid)

        page.input(FluidStack(recipe.fluid, recipe.amount))
        recipe.products.forEach { page.output(it) }

        val temperature = formatTemperature(recipe.temperature)
        val heat = Quantity(recipe.heat, JOULE).classify()

        if (recipe.isBoiling) {
            page.fact(FactIcon.Flame, temperature, "boiling_point")
            page.fact(FactIcon.Heat, heat, "heat_taken")
        }
        else {
            page.fact(FactIcon.Cooling, temperature, "condensation_point")
            page.fact(FactIcon.Heat, heat, "heat_released")
        }

        page.fact(FactIcon.Density, properties.density.classify(), "density")
        page.fact(FactIcon.Temperature, properties.specificHeatCapacity.classify(), "specific_heat")
    }
}

class Fractionation(val plan: FractionationPlan, val trays: Int, val needsExactTrays: Boolean) {
    companion object {
        fun all(): List<Fractionation> {
            val options = Eln2Processing.FRACTIONATION_OPTIONS

            return FluidTransformationManager.transformationsByFluid.keys
                .filter { FractionationPlan.canFractionate(it) }
                .flatMap { feed ->
                    val plans = (0..options.maxTrays)
                        .mapNotNull { trays ->
                            FractionationPlan.create(feed, trays + 1, Quantity(AMBIENT_TEMPERATURE, KELVIN))
                        }
                        .distinctBy { it.cuts.size }

                    plans.map { Fractionation(it, it.cuts.size - 1, it !== plans.last()) }
                }
        }

        private const val AMBIENT_TEMPERATURE = 293.15
    }
}

class FractionationPage(machines: List<ItemLike>) : RecipePage<Fractionation>(
    "fractionation", Fractionation::class.java, machines, rows = 3, factRows = 2
) {
    override fun describe(recipe: Fractionation, page: PageContent) {
        val plan = recipe.plan

        page.input(FluidStack(plan.feed, FEED))

        plan.gas?.also {
            page.output(it.product, it.yield * FEED, note("from_top"))
        }

        plan.cuts.forEachIndexed { index, cut ->
            page.output(cut.product, cut.yield * FEED, note(if (index == 0) "from_condenser" else "from_trays"))
        }

        page.output(plan.residue, plan.residueYield * FEED, note("from_base"))

        when {
            recipe.trays == 0 && !recipe.needsExactTrays -> page.fact(FactIcon.Trays, "0", "trays_none")
            recipe.needsExactTrays -> page.fact(FactIcon.Trays, "${recipe.trays}", "trays_exact", recipe.trays)
            else -> page.fact(FactIcon.Trays, "${recipe.trays}+", "trays_minimum", recipe.trays)
        }

        page.fact(FactIcon.Heat, Quantity(!plan.baseHeat * FEED, JOULE).classify(), "column_heat")
        page.fact(FactIcon.Flame, formatTemperature(plan.baseTemperature), "base_temperature")
        page.fact(FactIcon.Cooling, formatTemperature(plan.condenserTemperature), "condenser_temperature")
    }

    companion object {
        private const val FEED = 1000
    }
}

class AirProcess(val machine: ItemLike, val options: AirMachineOptions)

/**
 * Shows what a machine makes from air in one second.
 * */
class AirPage(processes: List<AirProcess>) : RecipePage<AirProcess>(
    "air_processing", AirProcess::class.java, processes.map { it.machine }, rows = 2, hasCatalysts = true
) {
    override fun machineOf(recipe: AirProcess) = recipe.machine

    override fun describe(recipe: AirProcess, page: PageContent) {
        page.catalyst(ItemStack(recipe.machine), note("takes_air"))

        recipe.options.products.forEach {
            page.output(FluidStack(it.fluid, recipe.options.rate(it).roundToInt()))
        }

        page.time(1.0, "time_full_power")
        page.fact(FactIcon.Power, recipe.options.load.ratedPower.classify(), "rated_power")
    }
}

object LeadChamberProcess

class LeadChamberPage(machines: List<ItemLike>) : RecipePage<LeadChamberProcess>(
    "lead_chamber", LeadChamberProcess::class.java, machines, hasCatalysts = true
) {
    override fun describe(recipe: LeadChamberProcess, page: PageContent) {
        val sulfurDioxide = LeadChamberBlockEntity.LeadChamberSimulation.SULFUR_DIOXIDE_PER_ACID
        val steam = LeadChamberBlockEntity.LeadChamberSimulation.STEAM_PER_ACID
        val catalyst = LeadChamberBlockEntity.LeadChamberSimulation.MAX_CATALYST_FRACTION
        val rate = LeadChamberBlockEntity.LeadChamberSimulation.MAX_REACTION_RATE_MB_PER_TICK * TICKS_PER_SECOND * 60.0

        page.input(FluidStack(Eln2ForgeFluids.SULFUR_DIOXIDE.get(), (sulfurDioxide * ACID).toInt()))
        page.input(FluidStack(Eln2ForgeFluids.STEAM.get(), (steam * ACID).toInt()))
        page.catalyst(FluidStack(Eln2ForgeFluids.NITROGEN_DIOXIDE.get(), CATALYST), note("not_consumed"))
        page.output(FluidStack(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get(), ACID))
        page.fact(FactIcon.Rate, "%.1f mB/min".format(rate), "chamber_rate")
        page.fact(FactIcon.Catalyst, "${(catalyst * 100.0).roundToInt()} %", "chamber_catalyst")
    }

    companion object {
        private const val ACID = 10
        private const val CATALYST = 100
    }
}

//#endregion

//#region Other Processes

class TreeExtractionPage(machines: List<ItemLike>) : RecipePage<TreeExtractionManager.Entry>(
    "tree_extraction", TreeExtractionManager.Entry::class.java, machines
) {
    override fun describe(recipe: TreeExtractionManager.Entry, page: PageContent) {
        fun seconds(progress: Double, interval: Int) =
            ceil(1.0 / progress).coerceAtLeast(1.0) * interval / TICKS_PER_SECOND

        val shortest = seconds(recipe.maxBaseProgress, TreeTapPart.MIN_INTERVAL)
        val longest = seconds(recipe.minBaseProgress, TreeTapPart.MAX_INTERVAL)

        page.input(listOf(ItemStack(recipe.log)), note("living_tree"))
        page.output(ItemStack(recipe.resultItem))
        page.fact(FactIcon.Time, "${formatDuration(shortest)} - ${formatDuration(longest)}", "time")
    }
}

object OilPumping

class PumpingPage(machines: List<ItemLike>) : RecipePage<OilPumping>(
    "pumping", OilPumping::class.java, machines, hasCatalysts = true, factRows = 2
) {
    override fun describe(recipe: OilPumping, page: PageContent) {
        val options = Eln2Petroleum.PUMPJACK_OPTIONS

        page.input(listOf(ItemStack(Eln2Petroleum.OIL_BEARING_ROCK.get())), note("oil_below"))
        page.catalyst(ItemStack(Eln2Petroleum.WELL_CASING.item.get()), note("well_casing"))
        page.output(Eln2ForgeFluids.CRUDE_OIL.get(), options.strokeVolume, note("wellhead"))
        page.output(Eln2ForgeFluids.METHANE.get(), options.strokeVolume * options.gasPerOil, note("wellhead_side"))
        page.fact(FactIcon.Shaft, options.shaftTurnsPerStroke.toString(), "turns_per_stroke")
        page.fact(FactIcon.Torque, options.drillingTorque.classify(), "drilling_torque")
        page.drillingEnergy(options.drillingEnergy(STONE_HARDNESS))
    }
}

object GasExtraction

class GasExtractionPage(machines: List<ItemLike>) : RecipePage<GasExtraction>(
    "gas_extraction", GasExtraction::class.java, machines, hasCatalysts = true, factRows = 2
) {
    override fun describe(recipe: GasExtraction, page: PageContent) {
        val options = Eln2Petroleum.GAS_WELLHEAD_OPTIONS

        page.input(listOf(ItemStack(Eln2Petroleum.GAS_BEARING_ROCK.get())), note("gas_below"))
        page.catalyst(ItemStack(Eln2Petroleum.WELL_CASING.item.get()), note("well_casing"))
        page.output(Eln2ForgeFluids.METHANE.get(), options.maxFlowRate)
        page.fact(FactIcon.Rate, "%.0f mB/s".format(options.maxFlowRate), "gas_flow")
        page.fact(FactIcon.Torque, options.drillingTorque.classify(), "drilling_torque")
        page.drillingEnergy(options.drillingEnergy(STONE_HARDNESS))
    }
}

object SteamBoiling

class SteamBoilingPage(machines: List<ItemLike>) : RecipePage<SteamBoiling>(
    "steam_boiling", SteamBoiling::class.java, machines, factRows = 2
) {
    override fun describe(recipe: SteamBoiling, page: PageContent) {
        val options = Eln2SteamTurbine.PRESSURE_BOILER_OPTIONS

        page.input(FluidStack(Fluids.WATER, 10))
        page.output(FluidStack(Eln2ForgeFluids.PRESSURE_STEAM.get(), 1000))
        page.fact(FactIcon.Pressure, options.workingPressure.classify(), "working_pressure")
        page.fact(FactIcon.Temperature, formatTemperature(options.softeningTemperature), "tube_temperature")
        page.fact(FactIcon.Flame, formatTemperature(options.shockTemperature), "glowing_tubes")
    }
}

object SteamExpanding

class SteamExpandingPage(machines: List<ItemLike>) : RecipePage<SteamExpanding>(
    "steam_expanding", SteamExpanding::class.java, machines, factRows = 2
) {
    override fun describe(recipe: SteamExpanding, page: PageContent) {
        val model = Eln2SteamTurbine.STEAM_TURBINE_MODEL

        page.input(FluidStack(Eln2ForgeFluids.PRESSURE_STEAM.get(), 1000))
        page.output(FluidStack(Fluids.WATER, 10))
        page.fact(FactIcon.Shaft, model.ratedAngularVelocity.classify(), "best_speed")
        page.fact(FactIcon.Rate, "%.0f mB/s".format(model.maxFlowRate), "steam_flow")
        page.fact(FactIcon.Torque, model.maxTorque.classify(), "standstill_torque")
    }
}

private const val STONE_HARDNESS = 1.5

private fun PageContent.drillingEnergy(joules: Double) =
    fact(FactIcon.Energy, Quantity<Energy>(joules).classify(), "drilling_energy")

object FertilizerProduction

class FertilizerPage(machines: List<ItemLike>) : RecipePage<FertilizerProduction>(
    "fertilizer", FertilizerProduction::class.java, machines, factRows = 2
) {
    override fun describe(recipe: FertilizerProduction, page: PageContent) {
        val options = Eln2Processing.FERTILIZER_PLANT_OPTIONS

        page.input(FluidStack(Eln2ForgeFluids.AMMONIA.get(), options.ammonia.toInt()))
        page.input(FluidStack(Eln2ForgeFluids.DILUTE_SULFURIC_ACID.get(), options.acid.toInt()))
        page.output(ItemStack(Eln2Processing.FERTILIZER.get(), options.fertilizer))
        page.time(!options.energy / !options.load.ratedPower, "time_full_power")
        page.fact(FactIcon.Energy, options.energy.classify(), "energy")
        page.fact(FactIcon.Power, options.load.ratedPower.classify(), "rated_power")
    }
}

object DiamondPressing

class DiamondPressingPage(machines: List<ItemLike>) : RecipePage<DiamondPressing>(
    "diamond_pressing", DiamondPressing::class.java, machines, factRows = 3
) {
    override fun describe(recipe: DiamondPressing, page: PageContent) {
        val options = Eln2Processing.DIAMOND_PRESS_OPTIONS

        page.input(
            listOf(
                ItemStack(Eln2Ingredients.COKE.get(), options.cokePerDiamond),
                ItemStack(Eln2Ingredients.COKE_DUST.get(), options.cokePerDiamond)
            )
        )
        page.output(ItemStack(Items.DIAMOND))
        page.time(!options.pressingTime)
        page.fact(FactIcon.Pressure, options.workingPressure.classify(), "minimum_pressure")
        page.fact(FactIcon.Temperature, formatTemperature(options.workingTemperature), "minimum_temperature")
        page.fact(FactIcon.Power, options.load.ratedPower.classify(), "heater_power")
        page.fact(FactIcon.Shaft, options.minimumAngularVelocity.classify(), "minimum_speed")
        page.fact(
            FactIcon.Torque,
            Quantity(options.torque(!options.reliefPressure), NEWTON_METER).classify(),
            "maximum_torque"
        )
    }
}

//#endregion
