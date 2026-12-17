package app.kinetic.workout.domain.stats

import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.core.display.displayWeightToKg
import app.kinetic.workout.core.display.kgToDisplay
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.Instant
import kotlin.math.abs

class WarmupCalculatorTest {
    private val exercise = Exercise(id = "bench", name = "Bench Press")
    private val currentStartedAt = Instant.parse("2026-08-12T10:00:00Z")

    @Test
    fun uses_latest_prior_session_and_top_working_load() {
        val older = session("older", "2026-08-01T10:00:00Z", load = 100.0)
        val latest = session(
            "latest",
            "2026-08-12T09:00:00Z",
            sets = listOf(
                RecordedSet(reps = 10, weightKg = 80.0),
                RecordedSet(reps = 5, weightKg = 100.0),
                RecordedSet(reps = 8, weightKg = 120.0, setType = SetType.Warmup),
            ),
        )

        val plan = WarmupCalculator.calculate("bench", currentStartedAt, listOf(older, latest))

        assertEquals("latest", plan?.reference?.sessionId)
        assertEquals(100.0, plan?.reference?.loadKg)
        assertEquals(listOf(40.0, 60.0, 75.0), plan?.suggestions?.map { it.weightKg })
        assertEquals(listOf(8, 5, 3), plan?.suggestions?.map { it.reps })
    }

    @Test
    fun excludes_warmups_invalid_values_and_later_or_in_progress_sessions() {
        val invalidLatest = session(
            "invalid",
            "2026-08-11T10:00:00Z",
            status = SessionStatus.COMPLETED,
            sets = listOf(
                RecordedSet(reps = 8, weightKg = Double.NaN),
                RecordedSet(reps = 8, weightKg = 0.0),
                RecordedSet(reps = 0, weightKg = 100.0),
                RecordedSet(reps = 8, weightKg = 100.0, setType = SetType.Warmup),
            ),
        )
        val inProgress = session("active", "2026-08-11T11:00:00Z", status = SessionStatus.IN_PROGRESS, load = 200.0)
        val later = session("later", "2026-08-13T10:00:00Z", load = 300.0)
        val prior = session("prior", "2026-08-10T10:00:00Z", load = 80.0)

        val plan = WarmupCalculator.calculate("bench", currentStartedAt, listOf(later, inProgress, invalidLatest, prior))

        assertEquals("prior", plan?.reference?.sessionId)
        assertEquals(80.0, plan?.reference?.loadKg)
    }

    @Test
    fun considers_duplicate_exercise_rows_and_same_timestamp_tie_break() {
        val sessionA = session(
            "a",
            "2026-08-11T10:00:00Z",
            sets = listOf(RecordedSet(reps = 5, weightKg = 60.0)),
            duplicateRowLoad = 80.0,
        )
        val sessionB = session("b", "2026-08-11T10:00:00Z", load = 100.0)

        val plan = WarmupCalculator.calculate("bench", currentStartedAt, listOf(sessionA, sessionB))

        assertEquals("b", plan?.reference?.sessionId)
        assertEquals(100.0, plan?.reference?.loadKg)
    }

    @Test
    fun rounds_and_drops_duplicate_light_loads_without_zero_sets() {
        val plan = WarmupCalculator.calculate(
            "bench",
            currentStartedAt,
            listOf(session("light", "2026-08-11T10:00:00Z", load = 1.5)),
        )

        assertEquals(listOf(1.25), plan?.suggestions?.map { it.weightKg })
    }

    @Test
    fun suggestions_use_standard_1_25_kg_increments() {
        val suggestions = WarmupCalculator.calculate(
            "bench",
            currentStartedAt,
            listOf(session("fractional", "2026-08-11T10:00:00Z", load = 83.0)),
        )?.suggestions.orEmpty()

        assertEquals(listOf(33.75, 50.0, 62.5), suggestions.map { it.weightKg })
        assertTrue(suggestions.all { abs(it.weightKg / 1.25 - (it.weightKg / 1.25).toInt()) < 0.000001 })
    }

    @Test
    fun pound_suggestions_round_to_5_lb_and_display_clean_pound_values() {
        val suggestions = WarmupCalculator.calculate(
            "bench",
            currentStartedAt,
            listOf(session("display", "2026-08-11T10:00:00Z", load = 225.0.displayWeightToKg(WeightUnit.LBS))),
            WeightUnit.LBS,
        )?.suggestions.orEmpty()

        assertEquals(listOf("90", "135", "170"), suggestions.map { it.weightKg.kgToDisplay(WeightUnit.LBS) })
    }

    @Test
    fun returns_empty_for_missing_exercise_or_no_eligible_history() {
        val other = session("other", "2026-08-11T10:00:00Z", exerciseId = "row", load = 100.0)
        val warmupOnly = session(
            "warmup-only",
            "2026-08-10T10:00:00Z",
            sets = listOf(RecordedSet(reps = 10, weightKg = 40.0, setType = SetType.Warmup)),
        )

        assertNull(WarmupCalculator.calculate("bench", currentStartedAt, listOf(other, warmupOnly)))
    }

    @Test
    fun pre_sorted_history_matches_unsorted_calculation() {
        val older = session("older", "2026-08-01T10:00:00Z", load = 100.0)
        val latest = session("latest", "2026-08-11T10:00:00Z", load = 120.0)
        val inProgress = session("active", "2026-08-12T08:00:00Z", load = 140.0, status = SessionStatus.IN_PROGRESS)
        val history = listOf(older, inProgress, latest)

        val sorted = WarmupCalculator.sortHistoryNewestFirst(history)
        assertEquals(listOf("latest", "older"), sorted.map { it.sessionId })
        assertEquals(
            WarmupCalculator.calculate("bench", currentStartedAt, history, WeightUnit.KG),
            WarmupCalculator.calculateFromSortedHistory("bench", currentStartedAt, sorted, WeightUnit.KG),
        )
    }

    private fun session(
        id: String,
        startedAt: String,
        load: Double = 60.0,
        status: SessionStatus = SessionStatus.COMPLETED,
        exerciseId: String = "bench",
        sets: List<RecordedSet> = listOf(RecordedSet(reps = 8, weightKg = load)),
        duplicateRowLoad: Double? = null,
    ) = WorkoutSession(
        sessionId = id,
        name = id,
        startedAt = Instant.parse(startedAt),
        endedAt = Instant.parse(startedAt).plus(kotlin.time.Duration.parse("1h")),
        status = status,
        exercises = listOf(
            ExerciseInSession(exercise = exercise.copy(id = exerciseId), order = 0, sets = sets),
            *(duplicateRowLoad?.let {
                arrayOf(ExerciseInSession(exercise = exercise.copy(id = exerciseId), order = 1, sets = listOf(RecordedSet(reps = 5, weightKg = it))))
            } ?: emptyArray()),
        ),
    )
}
