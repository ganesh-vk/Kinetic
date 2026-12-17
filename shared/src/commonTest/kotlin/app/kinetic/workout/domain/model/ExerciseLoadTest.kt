package app.kinetic.workout.domain.model

import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.domain.stats.WarmupCalculator
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ExerciseLoadTest {
    private val ordinary = Exercise("builtin-pull-up", "Pull-up", equipment = setOf(Equipment.BODYWEIGHT))
    private val weighted = ordinary.copy(id = "builtin-weighted-pull-up", name = "Renamed")

    @Test fun `equipment and explicit catalog IDs control fields not exercise names`() {
        assertEquals(ExerciseLoad.BODYWEIGHT, ordinary.load)
        assertEquals(ExerciseLoad.BODYWEIGHT_PLUS_WEIGHT, weighted.load)
        assertEquals(ExerciseLoad.BODYWEIGHT_PLUS_WEIGHT, weighted.copy(id = "builtin-weighted-push-up").load)
        assertEquals(ExerciseLoad.BODYWEIGHT, ordinary.copy(id = "custom", name = "Weighted Pull-up").load)
        assertEquals(ExerciseLoad.BODYWEIGHT, ordinary.copy(equipment = setOf(Equipment.BODYWEIGHT, Equipment.NONE)).load)
        assertEquals(ExerciseLoad.WEIGHT, ordinary.copy(id = "custom", equipment = setOf(Equipment.BODYWEIGHT, Equipment.DUMBBELL)).load)
        assertEquals(ExerciseLoad.WEIGHT, weighted.copy(equipment = setOf(Equipment.DUMBBELL)).load)
        assertEquals(ExerciseLoad.WEIGHT, ordinary.copy(trackingType = ExerciseTrackingType.DURATION).load)
    }

    @Test fun `absent bodyweight is zero and recorded bodyweight is captured in performed load`() {
        for (bodyweight in listOf(0.0, 80.0)) {
            val plain = RecordedSet(reps = 8, weightKg = 0.0).withPerformedLoad(ordinary, null, bodyweight)
            assertEquals(bodyweight, plain.weightKg)
            assertEquals(bodyweight, plain.bodyweightKg)
            val added = RecordedSet(id = 1, reps = 8, weightKg = 20.0).withPerformedLoad(weighted, null, bodyweight)
            assertEquals(bodyweight + 20.0, added.weightKg)
            assertEquals(20.0, added.entryWeightKg(weighted))
            assertEquals(added, added.toEntity(1, 1).toDomain())
        }
    }

    @Test fun `relog and edits retain component and never add bodyweight again`() {
        val snapshot = RecordedSet(reps = 8, weightKg = 20.0).withPerformedLoad(weighted, null, 80.0)
        val relogged = snapshot.copy(weightKg = snapshot.entryWeightKg(weighted), reps = 10).withPerformedLoad(weighted, snapshot, 90.0)
        assertEquals(100.0, relogged.weightKg)
        assertEquals(80.0, relogged.bodyweightKg)
        val edited = snapshot.copy(weightKg = 25.0).withPerformedLoad(weighted, snapshot, 90.0)
        assertEquals(105.0, edited.weightKg)
        assertEquals(80.0, edited.bodyweightKg)
        val plain = snapshot.copy(weightKg = 0.0).withPerformedLoad(ordinary, snapshot, 90.0)
        assertEquals(snapshot.weightKg, plain.weightKg)
    }

    @Test fun `legacy rows keep exact performed values on reps edits without retrofitting bodyweight`() {
        for (load in listOf(null, 0.0, -20.0, 20.0, 100.0)) {
            val previous = RecordedSet(reps = 8, weightKg = load)
            val plain = previous.copy(weightKg = 0.0, reps = 10).withPerformedLoad(ordinary, previous, 80.0)
            val added = previous.copy(reps = 10).withPerformedLoad(weighted, previous, 80.0)
            assertEquals(load, plain.weightKg)
            assertEquals(load, added.weightKg)
            assertNull(plain.bodyweightKg)
            assertNull(added.bodyweightKg)
        }
    }

    @Test fun `snapshot validation rejects nonfinite negative and larger-than-total components`() {
        for (component in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY, 101.0)) {
            assertNotNull(RecordedSet(reps = 8, weightKg = 100.0, bodyweightKg = component).validationError(ExerciseTrackingType.WEIGHT_REPS, false))
        }
        assertNotNull(RecordedSet(reps = 8, weightKg = null, bodyweightKg = 80.0).validationError(ExerciseTrackingType.WEIGHT_REPS, false))
        assertNull(RecordedSet(reps = 8, weightKg = 100.0, bodyweightKg = 80.0).validationError(ExerciseTrackingType.WEIGHT_REPS))
    }

    @Test fun `standard weight metadata keeps untouched snapshots but edited performed weights clear their old component`() {
        val exercise = weighted.copy(equipment = setOf(Equipment.DUMBBELL))
        val previous = RecordedSet(reps = 8, weightKg = 100.0, bodyweightKg = 80.0)
        val unchanged = previous.copy(reps = 10).withPerformedLoad(exercise, previous, 90.0)
        assertEquals(100.0, unchanged.weightKg)
        assertEquals(80.0, unchanged.bodyweightKg)
        val edited = previous.copy(weightKg = 20.0).withPerformedLoad(exercise, previous, 90.0)
        assertEquals(20.0, edited.weightKg)
        assertNull(edited.bodyweightKg)
        assertNull(edited.validationError(ExerciseTrackingType.WEIGHT_REPS))
    }

    @Test fun `templates progression and warmups use added load not performed total`() {
        val set = RecordedSet(id = 1, reps = 10, weightKg = 100.0, bodyweightKg = 80.0)
        val session = WorkoutSession("body", name = "Body", startedAt = Instant.fromEpochMilliseconds(0), endedAt = Instant.fromEpochMilliseconds(1000),
            status = SessionStatus.COMPLETED, exercises = listOf(ExerciseInSession(exercise = weighted, order = 0, sets = listOf(set))))
        val template = session.toWorkoutTemplate()
        assertEquals(20.0, template.exercises.single().targetWeightKg)
        val rule = template.exercises.single().copy(progressionType = ProgressionType.PERCENTAGE, progressionPercentage = 10.0, progressionIncrementKg = 1.0)
        assertEquals(22.0, recommendProgression(rule, session)?.weightKg)
        assertEquals(20.0, WarmupCalculator.calculate(weighted.id, Instant.fromEpochMilliseconds(2000), listOf(session))?.reference?.loadKg)
    }
}
