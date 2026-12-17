package app.kinetic.workout.presentation.workout

import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.WorkoutSession
import kotlinx.datetime.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CurrentExerciseTest {
    private val targets = listOf(TemplateSetTarget(1), TemplateSetTarget(2), TemplateSetTarget(3))

    private fun occurrence(id: Long, name: String, logged: List<Int> = emptyList(), group: Int? = null) =
        ExerciseInSession(id, Exercise(name, name), order = id.toInt() - 1, plannedSetTargets = targets,
            sets = logged.map { RecordedSet(id = it, reps = 8, weightKg = 50.0) }, supersetGroup = group)

    private fun session(vararg exercises: ExerciseInSession) =
        WorkoutSession("s", name = "Workout", startedAt = Instant.fromEpochMilliseconds(0), exercises = exercises.toList())

    @Test fun beforeAnySetIsLoggedTheFirstExerciseIsCurrent() {
        assertEquals(CurrentExercise("Bench", 1, 3), currentExercise(session(occurrence(1, "Bench"), occurrence(2, "Row")), null))
    }

    @Test fun lastLoggedExerciseStaysCurrentWhileItHasSetsLeft() {
        val workout = session(occurrence(1, "Bench"), occurrence(2, "Row", logged = listOf(1, 2)))
        assertEquals(CurrentExercise("Row", 3, 3), currentExercise(workout, 2))
    }

    @Test fun finishedExerciseMovesToTheNextOneThenWrapsToSkippedOnes() {
        val workout = session(
            occurrence(1, "Bench"),
            occurrence(2, "Row", logged = listOf(1, 2, 3)),
            occurrence(3, "Squat", logged = listOf(1, 2, 3)),
        )
        assertEquals("Bench", currentExercise(workout, 2)?.name)
        val withLater = session(occurrence(1, "Bench"), occurrence(2, "Row", logged = listOf(1, 2, 3)), occurrence(3, "Squat"))
        assertEquals("Squat", currentExercise(withLater, 2)?.name)
    }

    @Test fun skippedPlannedSetIsTheNextSet() {
        assertEquals(2, currentExercise(session(occurrence(1, "Bench", logged = listOf(1, 3))), 1)?.setNumber)
    }

    @Test fun supersetAlternatesToTheNextMember() {
        val workout = session(occurrence(1, "Bench", logged = listOf(1), group = 1), occurrence(2, "Row", group = 1), occurrence(3, "Squat"))
        assertEquals("Row", currentExercise(workout, 1)?.name)
        val back = session(occurrence(1, "Bench", logged = listOf(1), group = 1), occurrence(2, "Row", logged = listOf(1), group = 1))
        assertEquals("Bench", currentExercise(back, 2)?.name)
    }

    @Test fun unplannedExerciseIsDoneOnceASetIsLogged() {
        val adHoc = ExerciseInSession(1, Exercise("curl", "Curl"), order = 0)
        assertEquals("Set 1", currentExercise(session(adHoc), null)?.setLabel)
        assertNull(currentExercise(session(adHoc.copy(sets = listOf(RecordedSet(id = 1, reps = 10, weightKg = 10.0)))), 1))
    }

    @Test fun nothingLeftIsNull() {
        assertNull(currentExercise(session(occurrence(1, "Bench", logged = listOf(1, 2, 3))), 1))
    }
}
