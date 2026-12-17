package app.kinetic.workout.assistant.tools

import app.kinetic.workout.core.display.displayWeightToKg
import app.kinetic.workout.domain.stats.OneRepMaxCalculator
import app.kinetic.workout.domain.stats.PlateMathCalculator
import app.kinetic.workout.domain.usecase.UserUseCases
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Pure calculators in the user's weight unit, using their bar and plate settings. */
internal class CalculatorTools(private val user: UserUseCases) {
    fun tools(): List<AssistantTool> = listOf(
        tool(
            "calculate_plates",
            "Plates per side to load a barbell to a target weight, using the user's bar and plates. Weights in the user's unit.",
            "Calculating plates",
            parameters(
                "weight" to numberParam("Target total weight."),
                "bar_weight" to numberParam("Bar weight; defaults to the user's setting."),
                required = listOf("weight"),
            ),
        ) { args -> plates(args) },
        tool(
            "estimate_one_rep_max",
            "Estimated one-rep max from a weight and reps, using the user's formula. Weight in the user's unit.",
            "Estimating one-rep max",
            parameters("weight" to numberParam("Weight lifted."), "reps" to integerParam("Reps completed."), required = listOf("weight", "reps")),
        ) { args -> oneRepMax(args) },
    )

    private suspend fun plates(args: ToolArgs): ToolAction {
        val preferences = user.preferencesOrDefault()
        val unit = preferences.user.weightUnit
        val targetKg = args.requireDouble("weight").displayWeightToKg(unit)
        val barKg = args.double("bar_weight")?.displayWeightToKg(unit) ?: preferences.workout.defaultBarWeightKg
        if (targetKg <= 0.0 || barKg < 0.0) return ToolAction.Done(toolError("Weights must be positive."))
        val loading = PlateMathCalculator.calculate(targetKg, barKg, preferences.workout.defaultPlateDenominations)
        return ToolAction.Done(
            toolResult {
                put("unit", unit.label())
                putWeight("bar", loading.barWeightKg, unit)
                putJsonArray("per_side") {
                    loading.platesPerSide.forEach { plate ->
                        addJsonObject {
                            putWeight("plate", plate.weightKg, unit)
                            put("count", plate.countPerSide)
                        }
                    }
                }
                putWeight("total", loading.totalWeightKg, unit)
                put("exact", loading.isExact)
            },
        )
    }

    private suspend fun oneRepMax(args: ToolArgs): ToolAction {
        val preferences = user.preferencesOrDefault()
        val unit = preferences.user.weightUnit
        val formula = preferences.workout.oneRepMaxCalculation
        val estimate = OneRepMaxCalculator.calculate(args.requireDouble("weight").displayWeightToKg(unit), args.requireInt("reps"), formula)
            ?: return ToolAction.Done(toolError("Can't estimate from these values."))
        return ToolAction.Done(
            toolResult {
                put("unit", unit.label())
                putWeight("estimated_one_rep_max", estimate, unit)
                put("formula", formula.name.lowercase())
            },
        )
    }
}
