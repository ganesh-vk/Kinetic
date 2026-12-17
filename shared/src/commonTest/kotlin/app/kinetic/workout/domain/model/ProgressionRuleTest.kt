package app.kinetic.workout.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.ZERO
import kotlin.time.Duration.Companion.days
import kotlinx.datetime.Instant

class ProgressionRuleTest {
    private val exercise = Exercise(id = "press", name = "Press")

    @Test
    fun `weighted bodyweight double progression starts added load at zero`() {
        val weighted = Exercise("builtin-weighted-pull-up", "Weighted", equipment = setOf(Equipment.BODYWEIGHT))
        val configured = template(ProgressionType.DOUBLE_PROGRESSION, min = 8, max = 10, increment = 2.5,
            targets = listOf(TemplateSetTarget(1, targetReps = 10))).copy(exercise = weighted)
        for (bodyweight in listOf(0.0, 80.0)) {
            val previous = session(sets = listOf(RecordedSet(id = 1, reps = 10, weightKg = bodyweight, bodyweightKg = bodyweight)))
                .let { it.copy(exercises = listOf(it.exercises.single().copy(exercise = weighted))) }
            val result = recommendProgression(configured, previous)
            assertEquals(2.5, result?.weightKg)
            assertEquals(8, result?.drafts?.single()?.reps)
            val notReady = previous.copy(exercises = previous.exercises.map { it.copy(sets = it.sets.map { set -> set.copy(reps = 8) }) })
            assertEquals(0.0, recommendProgression(configured, notReady)?.weightKg)
            assertEquals(9, recommendProgression(configured, notReady)?.drafts?.single()?.reps)
        }
    }

    @Test
    fun `ordinary reps-only exercises have no load progression even with legacy configured rules`() {
        val body = Exercise("plain", "Body", equipment = setOf(Equipment.BODYWEIGHT))
        val configured = template(ProgressionType.DOUBLE_PROGRESSION, min = 8, max = 10, increment = 2.5,
            targets = listOf(TemplateSetTarget(1, targetReps = 10))).copy(exercise = body)
        val previous = session(sets = listOf(RecordedSet(id = 1, reps = 10, weightKg = 80.0, bodyweightKg = 80.0)))
            .let { it.copy(exercises = listOf(it.exercises.single().copy(exercise = body))) }
        assertNull(recommendProgression(configured, previous))
        assertNull(recommendProgression(configured.copy(progressionType = ProgressionType.PERCENTAGE, progressionPercentage = 5.0), previous))
    }

    @Test
    fun `zero-load progression and deload remain finite while negative and nonfinite entry loads are excluded`() {
        val configured = template(ProgressionType.PERCENTAGE, increment = 2.5, percentage = 5.0,
            targets = listOf(TemplateSetTarget(1, targetReps = 10), TemplateSetTarget(2, targetReps = 10)))
        val previous = session(sets = listOf(RecordedSet(id = 1, reps = 10, weightKg = 0.0)))
        val result = recommendProgression(configured, previous, WorkoutPlanPhase.DELOAD, ProgressionDeloadReduction(50.0, 50.0))
        assertEquals(0.0, result?.weightKg)
        assertEquals(1, result?.drafts?.size)
        assertEquals(true, result?.isDeload)
        for (load in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertNull(recommendProgression(configured, session(sets = listOf(RecordedSet(id = 1, reps = 10, weightKg = load)))))
        }
    }

    @Test
    fun `double progression raises load only when every working set reaches max`() {
        val templateExercise = template(
            type = ProgressionType.DOUBLE_PROGRESSION,
            min = 8,
            max = 12,
            increment = 2.5,
            targets = listOf(
                TemplateSetTarget(1, SetType.Warmup, 8),
                TemplateSetTarget(2, SetType.Normal, 12),
                TemplateSetTarget(3, SetType.Normal, 12),
            ),
        )
        val previous = session(
            sets = listOf(
                RecordedSet(1, SetType.Warmup, 20, 200.0),
                RecordedSet(2, SetType.Normal, 12, 80.0),
                RecordedSet(3, SetType.Normal, 11, 80.0),
            ),
        )

        val recommendation = recommendProgression(templateExercise, previous)

        assertEquals(listOf(80.0, 80.0), recommendation?.drafts?.map { it.weightKg })
        assertEquals(listOf(12, 12), recommendation?.drafts?.map { it.reps })
        assertEquals("Keep 80 kg and repeat attainable reps until all working sets reach 12.", recommendation?.reason)
    }

    @Test
    fun `double progression rounds increased load and excludes invalid warmups`() {
        val templateExercise = template(
            type = ProgressionType.DOUBLE_PROGRESSION,
            min = 5,
            max = 5,
            increment = 2.5,
            targets = listOf(
                TemplateSetTarget(1, SetType.Normal, 5),
                TemplateSetTarget(2, SetType.Normal, 5),
            ),
        )
        val previous = session(
            sets = listOf(
                RecordedSet(1, SetType.Warmup, 5, 200.0),
                RecordedSet(2, SetType.Normal, 5, 81.2),
                RecordedSet(3, SetType.Normal, 5, 81.2),
                RecordedSet(4, SetType.Normal, 0, 81.2),
                RecordedSet(5, SetType.Normal, 5, Double.NaN),
            ),
        )

        assertEquals(listOf(82.5, 82.5), recommendProgression(templateExercise, previous)?.drafts?.map { it.weightKg })
    }

    @Test
    fun `percentage progression keeps routine reps and rounds canonical load`() {
        val templateExercise = template(
            type = ProgressionType.PERCENTAGE,
            increment = 1.25,
            percentage = 5.0,
            targets = listOf(
                TemplateSetTarget(1, SetType.Normal, 8),
                TemplateSetTarget(2, SetType.Normal, 10),
            ),
        )
        val previous = session(
            sets = listOf(
                RecordedSet(1, SetType.Normal, 3, 100.0),
                RecordedSet(2, SetType.Normal, 10, 100.0),
            ),
        )

        val recommendation = recommendProgression(templateExercise, previous)

        assertEquals(listOf(105.0, 105.0), recommendation?.drafts?.map { it.weightKg })
        assertEquals(listOf(8, 10), recommendation?.drafts?.map { it.reps })
    }

    @Test
    fun `same template occurrence chooses latest earlier completed history`() {
        val templateExercise = template(
            type = ProgressionType.PERCENTAGE,
            increment = 2.5,
            percentage = 10.0,
            targets = listOf(TemplateSetTarget(1, SetType.Normal, 5)),
            order = 0,
        )
        val current = session(
            id = "current",
            startedAt = "2026-01-03T10:00:00Z",
            templateId = "routine",
            sets = emptyList(),
        )
        val older = session("older", "2026-01-01T10:00:00Z", 50.0)
        val latest = session("latest", "2026-01-02T10:00:00Z", 75.0)

        assertEquals(
            82.5,
            recommendProgression("routine", templateExercise, current, listOf(older, latest))?.weightKg,
        )
        assertNull(recommendProgression("other", templateExercise, current, listOf(latest)))
    }

    @Test
    fun `duplicate exercise does not fall back to a different template occurrence`() {
        val templateExercise = template(
            type = ProgressionType.PERCENTAGE,
            increment = 2.5,
            percentage = 10.0,
            targets = listOf(TemplateSetTarget(1, SetType.Normal, 5)),
            order = 1,
        )
        val previous = session(sets = listOf(RecordedSet(1, SetType.Normal, 5, 50.0)))

        assertNull(recommendProgression(templateExercise, previous))
    }

    @Test
    fun `deload transform is last and only changes draft targets`() {
        val templateExercise = template(
            type = ProgressionType.PERCENTAGE,
            increment = 1.25,
            percentage = 5.0,
            targets = listOf(
                TemplateSetTarget(1, SetType.Normal, 8),
                TemplateSetTarget(2, SetType.Normal, 8),
                TemplateSetTarget(3, SetType.Normal, 8),
            ),
        )
        val recommendation = recommendProgression(
            templateExercise,
            session(sets = listOf(RecordedSet(1, SetType.Normal, 8, 100.0))),
            planPhase = WorkoutPlanPhase.DELOAD,
            deloadReduction = ProgressionDeloadReduction(loadPercent = 50.0, setPercent = 50.0),
        )

        assertEquals(listOf(52.5, 52.5), recommendation?.drafts?.map { it.weightKg })
        assertEquals(true, recommendation?.isDeload)
        assertEquals(null, templateExercise.targetWeightKg)
    }

    @Test
    fun `indefinite periodic timeline phase reduces active progression targets`() {
        val templateExercise = template(
            type = ProgressionType.PERCENTAGE,
            increment = 1.25,
            percentage = 5.0,
            targets = listOf(TemplateSetTarget(1, SetType.Normal, 8)),
        )
        val plan = WorkoutPlan(
            id = "open", name = "Open", durationWeeks = null,
            days = listOf(WorkoutPlanDay(1, template = WorkoutTemplate("template", "Routine"))),
            blockStartedOn = kotlinx.datetime.LocalDate(2026, 1, 1), periodicDeloadEveryWeeks = 4,
            createdAt = Instant.parse("2025-12-01T00:00:00Z"),
        )
        val completedWeeks = List(3) { index ->
            WorkoutSession(
                sessionId = "week-$index", templateId = "template", planId = plan.id, name = "Routine",
                startedAt = Instant.parse("2026-01-01T12:00:00Z") + (index * 7).days, status = SessionStatus.COMPLETED,
            )
        }
        val phase = calculateWorkoutPlanTimeline(plan, completedWeeks, today = kotlinx.datetime.LocalDate(2026, 1, 22)).phase
        val recommendation = recommendProgression(
            templateExercise,
            session(sets = listOf(RecordedSet(1, SetType.Normal, 8, 100.0))),
            planPhase = phase,
            deloadReduction = ProgressionDeloadReduction(),
        )
        assertEquals(WorkoutPlanPhase.DELOAD, phase)
        assertEquals(true, recommendation?.isDeload)
        assertEquals(62.5, recommendation?.weightKg)
    }

    @Test
    fun `deload targets keep warm-ups and at least one working set`() {
        val targets = listOf(
            TemplateSetTarget(1, SetType.Warmup, 10),
            TemplateSetTarget(2, SetType.Normal, 8),
            TemplateSetTarget(3, SetType.Normal, 8),
            TemplateSetTarget(4, SetType.Normal, 8),
            TemplateSetTarget(5, SetType.Failure, 8),
        )
        assertEquals(listOf(1, 2, 3, 4), targets.deloadSetTargets(ProgressionDeloadReduction()).map { it.order })
        assertEquals(listOf(1, 2), targets.take(3).deloadSetTargets(ProgressionDeloadReduction(setPercent = 10.0)).map { it.order })
        assertEquals(62.5, deloadLoadKg(105.0, ProgressionDeloadReduction(), 2.5))
        assertEquals(0.6, deloadLoadKg(1.0, ProgressionDeloadReduction(), 2.5))
        assertNull(deloadLoadKg(0.0, ProgressionDeloadReduction(), 2.5))
    }

    private fun template(
        type: ProgressionType,
        min: Int? = null,
        max: Int? = null,
        increment: Double,
        percentage: Double? = null,
        targets: List<TemplateSetTarget>,
        order: Int = 0,
    ) = ExerciseInTemplate(
        exercise = exercise,
        order = order,
        targetSets = targets.size,
        targetReps = targets.lastOrNull()?.targetReps,
        restBetweenSets = ZERO,
        setTargets = targets,
        progressionType = type,
        progressionMinReps = min,
        progressionMaxReps = max,
        progressionIncrementKg = increment,
        progressionPercentage = percentage,
    )

    private fun session(
        id: String = "previous",
        startedAt: String = "2026-01-01T10:00:00Z",
        templateId: String? = null,
        sets: List<RecordedSet>,
    ) = WorkoutSession(
        sessionId = id,
        templateId = templateId,
        name = id,
        exercises = listOf(ExerciseInSession(exercise = exercise, order = 0, sets = sets)),
        startedAt = Instant.parse(startedAt),
        endedAt = Instant.parse(startedAt),
        status = SessionStatus.COMPLETED,
    )

    private fun session(id: String, startedAt: String, loadKg: Double) = session(
        id = id,
        startedAt = startedAt,
        templateId = "routine",
        sets = listOf(RecordedSet(1, SetType.Normal, 5, loadKg)),
    )
}
