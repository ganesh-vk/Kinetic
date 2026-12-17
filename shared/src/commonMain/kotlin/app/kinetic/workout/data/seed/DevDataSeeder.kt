package app.kinetic.workout.data.seed

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.*
import app.kinetic.workout.domain.repository.*
import kotlinx.coroutines.flow.first
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class DevDataSeeder(
    private val sessionRepository: WorkoutSessionRepository,
    private val planRepository: WorkoutPlanRepository,
    private val templateRepository: WorkoutTemplateRepository,
    private val exerciseRepository: ExerciseRepository,
) {
    suspend fun seedIfDevMode(isDevBuild: Boolean) {
        if (!isDevBuild) return

        val existingSessions = sessionRepository.observeHistory().first()
        if (existingSessions.isNotEmpty()) return

        seedFakeSessions()
    }

    private suspend fun seedFakeSessions() {
        val now = Clock.System.now()

        val exercises = listOf(
            Exercise(
                id = "dev-bench-press",
                name = "Barbell Bench Press",
                primaryMuscleGroup = MuscleGroup.CHEST,
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS, MuscleGroup.SHOULDERS),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
            ),
            Exercise(
                id = "dev-squat",
                name = "Barbell Squat",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES, MuscleGroup.HAMSTRINGS),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
            ),
            Exercise(
                id = "dev-deadlift",
                name = "Barbell Deadlift",
                primaryMuscleGroup = MuscleGroup.BACK,
                secondaryMuscleGroups = setOf(MuscleGroup.HAMSTRINGS, MuscleGroup.GLUTES),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
            ),
            Exercise(
                id = "dev-overhead-press",
                name = "Overhead Press",
                primaryMuscleGroup = MuscleGroup.SHOULDERS,
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
            ),
            Exercise(
                id = "dev-barbell-row",
                name = "Barbell Row",
                primaryMuscleGroup = MuscleGroup.BACK,
                secondaryMuscleGroups = setOf(MuscleGroup.BICEPS),
                equipment = setOf(Equipment.BARBELL),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
            ),
            Exercise(
                id = "dev-pull-up",
                name = "Pull-up",
                primaryMuscleGroup = MuscleGroup.BACK,
                secondaryMuscleGroups = setOf(MuscleGroup.BICEPS),
                equipment = setOf(Equipment.BODYWEIGHT),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PULL,
            ),
            Exercise(
                id = "dev-dumbbell-curl",
                name = "Dumbbell Curl",
                primaryMuscleGroup = MuscleGroup.BICEPS,
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PULL,
            ),
            Exercise(
                id = "dev-tricep-pushdown",
                name = "Tricep Pushdown",
                primaryMuscleGroup = MuscleGroup.TRICEPS,
                equipment = setOf(Equipment.CABLE),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
            ),
            Exercise(
                id = "dev-leg-press",
                name = "Leg Press",
                primaryMuscleGroup = MuscleGroup.QUADS,
                secondaryMuscleGroups = setOf(MuscleGroup.GLUTES),
                equipment = setOf(Equipment.MACHINE),
                mechanicsType = MechanicsType.COMPOUND,
                forceType = ForceType.PUSH,
            ),
            Exercise(
                id = "dev-lateral-raise",
                name = "Lateral Raise",
                primaryMuscleGroup = MuscleGroup.SHOULDERS,
                equipment = setOf(Equipment.DUMBBELL),
                mechanicsType = MechanicsType.ISOLATION,
                forceType = ForceType.PUSH,
            ),
        )

        exercises.forEach { exercise ->
            exerciseRepository.createExercise(exercise)
        }

        for (weekOffset in 0..51) {
            // Skip ~1 in 6 weeks for realism (deload/missed week)
            if (weekOffset % 6 == 5) continue

            val weekStart = now.minus((weekOffset * 7).days)
            val progressionFactor = 1.0 + (weekOffset.toDouble() / 52.0) * 0.25

            val session1Time = weekStart.minus(1.days)
            createAndCompleteSession(
                name = "Push Day",
                startedAt = session1Time,
                exercises = listOf(
                    ExerciseInSession(
                        exercise = exercises[0],
                        order = 0,
                        sets = listOf(
                            RecordedSet(setType = SetType.Normal, reps = 8, weightKg = (60.0 * progressionFactor).roundTo(0.5), rpe = 7.0),
                            RecordedSet(setType = SetType.Normal, reps = 8, weightKg = (60.0 * progressionFactor).roundTo(0.5), rpe = 7.5),
                            RecordedSet(setType = SetType.Normal, reps = 7, weightKg = (60.0 * progressionFactor).roundTo(0.5), rpe = 8.0),
                            RecordedSet(setType = SetType.Normal, reps = 6, weightKg = (60.0 * progressionFactor).roundTo(0.5), rpe = 8.5),
                        )
                    ),
                    ExerciseInSession(
                        exercise = exercises[3],
                        order = 1,
                        sets = listOf(
                            RecordedSet(setType = SetType.Normal, reps = 8, weightKg = (40.0 * progressionFactor).roundTo(0.5), rpe = 7.0),
                            RecordedSet(setType = SetType.Normal, reps = 8, weightKg = (40.0 * progressionFactor).roundTo(0.5), rpe = 7.5),
                            RecordedSet(setType = SetType.Normal, reps = 7, weightKg = (40.0 * progressionFactor).roundTo(0.5), rpe = 8.0),
                        )
                    ),
                    ExerciseInSession(
                        exercise = exercises[7],
                        order = 2,
                        sets = listOf(
                            RecordedSet(setType = SetType.Normal, reps = 12, weightKg = (25.0 * progressionFactor).roundTo(0.5), rpe = 7.0),
                            RecordedSet(setType = SetType.Normal, reps = 12, weightKg = (25.0 * progressionFactor).roundTo(0.5), rpe = 7.5),
                            RecordedSet(setType = SetType.Normal, reps = 10, weightKg = (25.0 * progressionFactor).roundTo(0.5), rpe = 8.0),
                        )
                    ),
                    ExerciseInSession(
                        exercise = exercises[9],
                        order = 3,
                        sets = listOf(
                            RecordedSet(setType = SetType.Normal, reps = 15, weightKg = (10.0 * progressionFactor).roundTo(0.5), rpe = 7.0),
                            RecordedSet(setType = SetType.Normal, reps = 15, weightKg = (10.0 * progressionFactor).roundTo(0.5), rpe = 7.5),
                            RecordedSet(setType = SetType.Normal, reps = 12, weightKg = (10.0 * progressionFactor).roundTo(0.5), rpe = 8.0),
                        )
                    ),
                )
            )

            val session2Time = weekStart.minus(3.days)
            createAndCompleteSession(
                name = "Pull Day",
                startedAt = session2Time,
                exercises = listOf(
                    ExerciseInSession(
                        exercise = exercises[2],
                        order = 0,
                        sets = listOf(
                            RecordedSet(setType = SetType.Normal, reps = 5, weightKg = (100.0 * progressionFactor).roundTo(0.5), rpe = 7.0),
                            RecordedSet(setType = SetType.Normal, reps = 5, weightKg = (100.0 * progressionFactor).roundTo(0.5), rpe = 7.5),
                            RecordedSet(setType = SetType.Normal, reps = 5, weightKg = (100.0 * progressionFactor).roundTo(0.5), rpe = 8.0),
                        )
                    ),
                    ExerciseInSession(
                        exercise = exercises[4],
                        order = 1,
                        sets = listOf(
                            RecordedSet(setType = SetType.Normal, reps = 8, weightKg = (70.0 * progressionFactor).roundTo(0.5), rpe = 7.0),
                            RecordedSet(setType = SetType.Normal, reps = 8, weightKg = (70.0 * progressionFactor).roundTo(0.5), rpe = 7.5),
                            RecordedSet(setType = SetType.Normal, reps = 7, weightKg = (70.0 * progressionFactor).roundTo(0.5), rpe = 8.0),
                        )
                    ),
                    ExerciseInSession(
                        exercise = exercises[5],
                        order = 2,
                        sets = listOf(
                            RecordedSet(setType = SetType.Normal, reps = 8, weightKg = 0.0, rpe = 7.0),
                            RecordedSet(setType = SetType.Normal, reps = 7, weightKg = 0.0, rpe = 7.5),
                            RecordedSet(setType = SetType.Normal, reps = 6, weightKg = 0.0, rpe = 8.0),
                        )
                    ),
                    ExerciseInSession(
                        exercise = exercises[6],
                        order = 3,
                        sets = listOf(
                            RecordedSet(setType = SetType.Normal, reps = 12, weightKg = (15.0 * progressionFactor).roundTo(0.5), rpe = 7.0),
                            RecordedSet(setType = SetType.Normal, reps = 12, weightKg = (15.0 * progressionFactor).roundTo(0.5), rpe = 7.5),
                            RecordedSet(setType = SetType.Normal, reps = 10, weightKg = (15.0 * progressionFactor).roundTo(0.5), rpe = 8.0),
                        )
                    ),
                )
            )

            val session3Time = weekStart.minus(5.days)
            createAndCompleteSession(
                name = "Leg Day",
                startedAt = session3Time,
                exercises = listOf(
                    ExerciseInSession(
                        exercise = exercises[1],
                        order = 0,
                        sets = listOf(
                            RecordedSet(setType = SetType.Normal, reps = 8, weightKg = (80.0 * progressionFactor).roundTo(0.5), rpe = 7.0),
                            RecordedSet(setType = SetType.Normal, reps = 8, weightKg = (80.0 * progressionFactor).roundTo(0.5), rpe = 7.5),
                            RecordedSet(setType = SetType.Normal, reps = 7, weightKg = (80.0 * progressionFactor).roundTo(0.5), rpe = 8.0),
                            RecordedSet(setType = SetType.Normal, reps = 6, weightKg = (80.0 * progressionFactor).roundTo(0.5), rpe = 8.5),
                        )
                    ),
                    ExerciseInSession(
                        exercise = exercises[8],
                        order = 1,
                        sets = listOf(
                            RecordedSet(setType = SetType.Normal, reps = 10, weightKg = (120.0 * progressionFactor).roundTo(0.5), rpe = 7.0),
                            RecordedSet(setType = SetType.Normal, reps = 10, weightKg = (120.0 * progressionFactor).roundTo(0.5), rpe = 7.5),
                            RecordedSet(setType = SetType.Normal, reps = 8, weightKg = (120.0 * progressionFactor).roundTo(0.5), rpe = 8.0),
                        )
                    ),
                    ExerciseInSession(
                        exercise = exercises[2],
                        order = 2,
                        sets = listOf(
                            RecordedSet(setType = SetType.Normal, reps = 5, weightKg = (100.0 * progressionFactor).roundTo(0.5), rpe = 7.0),
                            RecordedSet(setType = SetType.Normal, reps = 5, weightKg = (100.0 * progressionFactor).roundTo(0.5), rpe = 7.5),
                            RecordedSet(setType = SetType.Normal, reps = 5, weightKg = (100.0 * progressionFactor).roundTo(0.5), rpe = 8.0),
                        )
                    ),
                )
            )
        }
    }

    private fun Double.roundTo(nearest: Double): Double {
        return (kotlin.math.round(this / nearest)).toLong() * nearest
    }

    private suspend fun createAndCompleteSession(
        name: String,
        startedAt: Instant,
        exercises: List<ExerciseInSession>,
    ) {
        val result = sessionRepository.startSession(templateId = null, name = name, startedAt = startedAt)
        if (result is AppResult.Success) {
            val sessionId = result.data.sessionId
            exercises.forEach { exerciseInSession ->
                sessionRepository.addExerciseToSession(sessionId, exerciseInSession.exercise.id, exerciseInSession.order)
                exerciseInSession.sets.forEach { set ->
                    sessionRepository.logSet(sessionId, exerciseInSession.order, set)
                }
            }
            // End session ~45-60 minutes after start for realism
            val endedAt = startedAt + (45..60).random().minutes
            sessionRepository.completeSession(sessionId, endedAt = endedAt)
        }
    }
}
