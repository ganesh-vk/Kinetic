package app.kinetic.workout.domain.model.preferences

import kotlinx.serialization.Serializable

private const val STANDARD_LARGE_PLATE_KG = 20.0
private const val STANDARD_MEDIUM_PLATE_KG = 15.0
private const val STANDARD_SMALL_PLATE_KG = 10.0
private const val STANDARD_CHANGE_PLATE_KG = 5.0
private const val STANDARD_SMALL_CHANGE_PLATE_KG = 2.5
private const val STANDARD_FRACTIONAL_PLATE_KG = 1.25
private const val STANDARD_OLYMPIC_BAR_KG = 20.0

@Serializable
data class WorkoutPreferences(
    val defaultRestTimeSeconds: Int = 90,
    val autoStartTimer: Boolean = false,
    val plateMathEnabled: Boolean = false,
    val defaultBarWeightKg: Double = STANDARD_OLYMPIC_BAR_KG,
    val defaultPlateDenominations: List<Double> =
        listOf(
            STANDARD_LARGE_PLATE_KG,
            STANDARD_MEDIUM_PLATE_KG,
            STANDARD_SMALL_PLATE_KG,
            STANDARD_CHANGE_PLATE_KG,
            STANDARD_SMALL_CHANGE_PLATE_KG,
            STANDARD_FRACTIONAL_PLATE_KG,
        ),
    val warmupSetSuggestions: Boolean = true,
    val prNotificationEnabled: Boolean = true,
    val showLastWorkoutValues: Boolean = true,
    val defaultSetsPerExercise: Int = 3,
    val expectedTrainingDaysPerWeek: Int = 3,
    val volumeTrackingEnabled: Boolean = true,
    val oneRepMaxCalculation: OneRepMaxFormula = OneRepMaxFormula.EPLEY,
    val lastCompletedPlanDayIndex: Int? = null,
    val lastCompletedPlanId: String? = null,
    val selectedPlanId: String? = null,
    val pendingSessionId: String? = null,
    val pendingPlanDayIndex: Int? = null,
    val pendingPlanId: String? = null,
    /** ISO weekday numbers (Monday = 1) by zero-based plan-day index. */
    val planDayWeekdays: Map<String, List<Int>> = emptyMap(),
    /** A scheduling-only cursor used when the current occurrence is skipped. */
    val upNextPlanDayIndices: Map<String, Int> = emptyMap(),
    /** ISO local dates for explicitly moved or skipped occurrences. */
    val upNextDates: Map<String, String> = emptyMap(),
    /** Bounded local event history used by the Data-tab adherence report. */
    val planAdherenceEvents: List<PlanAdherenceEvent> = emptyList(),
    /** User-selected template order; newly created templates follow these IDs. */
    val templateOrder: List<String> = emptyList(),
)

@Serializable
enum class OneRepMaxFormula {
    EPLEY,
    BRZYCKI,
    LANDER,
    LOMBARDI,
}
