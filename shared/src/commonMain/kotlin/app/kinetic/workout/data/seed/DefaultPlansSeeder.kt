package app.kinetic.workout.data.seed

import app.kinetic.workout.domain.model.*
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.datetime.Clock

object DefaultPlansSeeder {

    fun getStronglifts5x5Plan(): WorkoutPlan {
        val now = Clock.System.now()
        val templateA = getStronglifts5x5TemplateA()
        val templateB = getStronglifts5x5TemplateB()
        return WorkoutPlan(
            id = "default-stronglifts-5x5",
            name = "StrongLifts 5x5",
            description = "Simple and effective barbell training program. Alternate between Workout A and B, 3x per week.",
            days = listOf(
                WorkoutPlanDay(dayNumber = 1, label = "Workout A", template = templateA),
                WorkoutPlanDay(dayNumber = 2, label = "Workout B", template = templateB),
                WorkoutPlanDay(dayNumber = 3, label = "Workout A", template = templateA),
            ),
            createdAt = now,
            updatedAt = now,
            version = 1,
            durationWeeks = DEFAULT_PLAN_DURATION_WEEKS,
        )
    }

    fun getStronglifts5x5TemplateA(): WorkoutTemplate {
        return WorkoutTemplate(
            id = "default-stronglifts-5x5-a",
            name = "StrongLifts 5x5 - Workout A",
            description = "Squat, Bench Press, Barbell Row - 5 sets of 5 reps each",
            exercises = listOf(
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-back-squat", name = "Barbell Back Squat"),
                    order = 1,
                    targetSets = 5,
                    targetReps = 5,
                    targetWeightKg = 60.0,
                    restBetweenSets = 180.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-bench-press-barbell", name = "Barbell Bench Press"),
                    order = 2,
                    targetSets = 5,
                    targetReps = 5,
                    targetWeightKg = 60.0,
                    restBetweenSets = 180.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-row", name = "Barbell Row"),
                    order = 3,
                    targetSets = 5,
                    targetReps = 5,
                    targetWeightKg = 60.0,
                    restBetweenSets = 180.seconds,
                ),
            ),
            estimatedDuration = 45.minutes,
        )
    }

    fun getStronglifts5x5TemplateB(): WorkoutTemplate {
        return WorkoutTemplate(
            id = "default-stronglifts-5x5-b",
            name = "StrongLifts 5x5 - Workout B",
            description = "Squat, Overhead Press, Deadlift - 5 sets of 5 reps each (1x5 for deadlift)",
            exercises = listOf(
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-back-squat", name = "Barbell Back Squat"),
                    order = 1,
                    targetSets = 5,
                    targetReps = 5,
                    targetWeightKg = 60.0,
                    restBetweenSets = 180.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-overhead-press", name = "Barbell Overhead Press"),
                    order = 2,
                    targetSets = 5,
                    targetReps = 5,
                    targetWeightKg = 40.0,
                    restBetweenSets = 180.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-deadlift", name = "Barbell Deadlift"),
                    order = 3,
                    targetSets = 1,
                    targetReps = 5,
                    targetWeightKg = 80.0,
                    restBetweenSets = 180.seconds,
                ),
            ),
            estimatedDuration = 45.minutes,
        )
    }

    fun getPPLPlan(): WorkoutPlan {
        val now = Clock.System.now()
        val push = getPushTemplate()
        val pull = getPullTemplate()
        val legs = getLegsTemplate()
        return WorkoutPlan(
            id = "default-ppl",
            name = "Push Pull Legs",
            description = "6-day split: Push, Pull, Legs, Push, Pull, Legs. Great for hypertrophy and strength.",
            days = listOf(
                WorkoutPlanDay(dayNumber = 1, label = "Push", template = push),
                WorkoutPlanDay(dayNumber = 2, label = "Pull", template = pull),
                WorkoutPlanDay(dayNumber = 3, label = "Legs", template = legs),
                WorkoutPlanDay(dayNumber = 4, label = "Push", template = push),
                WorkoutPlanDay(dayNumber = 5, label = "Pull", template = pull),
                WorkoutPlanDay(dayNumber = 6, label = "Legs", template = legs),
            ),
            durationWeeks = DEFAULT_PLAN_DURATION_WEEKS,
            createdAt = now,
            updatedAt = now,
            version = 1,
        )
    }

    fun getPushTemplate(): WorkoutTemplate {
        return WorkoutTemplate(
            id = "default-ppl-push",
            name = "Push Day",
            description = "Chest, Shoulders, Triceps",
            exercises = listOf(
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-bench-press-barbell", name = "Barbell Bench Press"),
                    order = 1, targetSets = 4, targetReps = 8, targetWeightKg = 70.0, restBetweenSets = 120.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-incline-dumbbell-press", name = "Incline Dumbbell Press"),
                    order = 2, targetSets = 3, targetReps = 10, targetWeightKg = 25.0, restBetweenSets = 90.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-dumbbell-shoulder-press", name = "Dumbbell Shoulder Press"),
                    order = 3, targetSets = 3, targetReps = 10, targetWeightKg = 20.0, restBetweenSets = 90.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-lateral-raise", name = "Lateral Raise"),
                    order = 4, targetSets = 3, targetReps = 15, targetWeightKg = 10.0, restBetweenSets = 60.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-triceps-pushdown", name = "Triceps Pushdown"),
                    order = 5, targetSets = 3, targetReps = 12, targetWeightKg = 20.0, restBetweenSets = 60.seconds,
                ),
            ),
            estimatedDuration = 60.minutes,
        )
    }

    fun getPullTemplate(): WorkoutTemplate {
        return WorkoutTemplate(
            id = "default-ppl-pull",
            name = "Pull Day",
            description = "Back, Biceps, Rear Delts",
            exercises = listOf(
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-deadlift", name = "Barbell Deadlift"),
                    order = 1, targetSets = 3, targetReps = 5, targetWeightKg = 100.0, restBetweenSets = 180.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-pull-ups", name = "Pull-ups"),
                    order = 2, targetSets = 3, targetReps = 8, restBetweenSets = 120.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-seated-cable-row", name = "Seated Cable Row"),
                    order = 3, targetSets = 3, targetReps = 10, targetWeightKg = 50.0, restBetweenSets = 90.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-face-pull", name = "Face Pull"),
                    order = 4, targetSets = 3, targetReps = 15, targetWeightKg = 15.0, restBetweenSets = 60.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-curl", name = "Barbell Curl"),
                    order = 5, targetSets = 3, targetReps = 12, targetWeightKg = 25.0, restBetweenSets = 60.seconds,
                ),
            ),
            estimatedDuration = 60.minutes,
        )
    }

    fun getLegsTemplate(): WorkoutTemplate {
        return WorkoutTemplate(
            id = "default-ppl-legs",
            name = "Leg Day",
            description = "Quads, Hamstrings, Glutes, Calves",
            exercises = listOf(
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-back-squat", name = "Barbell Back Squat"),
                    order = 1, targetSets = 4, targetReps = 8, targetWeightKg = 80.0, restBetweenSets = 180.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-romanian-deadlift", name = "Romanian Deadlift"),
                    order = 2, targetSets = 3, targetReps = 10, targetWeightKg = 70.0, restBetweenSets = 120.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-leg-press", name = "Leg Press"),
                    order = 3, targetSets = 3, targetReps = 12, targetWeightKg = 120.0, restBetweenSets = 90.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-leg-curl-lying", name = "Lying Leg Curl"),
                    order = 4, targetSets = 3, targetReps = 12, targetWeightKg = 30.0, restBetweenSets = 60.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-standing-calf-raise", name = "Standing Calf Raise"),
                    order = 5, targetSets = 4, targetReps = 15, targetWeightKg = 60.0, restBetweenSets = 60.seconds,
                ),
            ),
            estimatedDuration = 60.minutes,
        )
    }

    fun getUpperLowerPlan(): WorkoutPlan {
        val now = Clock.System.now()
        val upper = getUpperTemplate()
        val lower = getLowerTemplate()
        return WorkoutPlan(
            id = "default-upper-lower",
            name = "Upper Lower",
            description = "4-day split: Upper, Lower, Upper, Lower. Balanced for strength and size.",
            days = listOf(
                WorkoutPlanDay(dayNumber = 1, label = "Upper", template = upper),
                WorkoutPlanDay(dayNumber = 2, label = "Lower", template = lower),
                WorkoutPlanDay(dayNumber = 3, label = "Upper", template = upper),
                WorkoutPlanDay(dayNumber = 4, label = "Lower", template = lower),
            ),
            durationWeeks = DEFAULT_PLAN_DURATION_WEEKS,
            createdAt = now,
            updatedAt = now,
            version = 1,
        )
    }

    fun getUpperTemplate(): WorkoutTemplate {
        return WorkoutTemplate(
            id = "default-upper-lower-upper",
            name = "Upper Body",
            description = "Chest, Back, Shoulders, Arms",
            exercises = listOf(
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-bench-press-barbell", name = "Barbell Bench Press"),
                    order = 1, targetSets = 4, targetReps = 8, targetWeightKg = 70.0, restBetweenSets = 120.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-row", name = "Barbell Row"),
                    order = 2, targetSets = 4, targetReps = 8, targetWeightKg = 60.0, restBetweenSets = 120.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-overhead-press", name = "Barbell Overhead Press"),
                    order = 3, targetSets = 3, targetReps = 10, targetWeightKg = 40.0, restBetweenSets = 90.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-lat-pulldown", name = "Lat Pulldown"),
                    order = 4, targetSets = 3, targetReps = 10, targetWeightKg = 50.0, restBetweenSets = 90.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-hammer-curl", name = "Hammer Curl"),
                    order = 5, targetSets = 3, targetReps = 12, targetWeightKg = 15.0, restBetweenSets = 60.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-skull-crushers", name = "Skull Crushers"),
                    order = 6, targetSets = 3, targetReps = 12, targetWeightKg = 25.0, restBetweenSets = 60.seconds,
                ),
            ),
            estimatedDuration = 60.minutes,
        )
    }

    fun getLowerTemplate(): WorkoutTemplate {
        return WorkoutTemplate(
            id = "default-upper-lower-lower",
            name = "Lower Body",
            description = "Quads, Hamstrings, Glutes, Calves, Abs",
            exercises = listOf(
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-back-squat", name = "Barbell Back Squat"),
                    order = 1, targetSets = 4, targetReps = 8, targetWeightKg = 80.0, restBetweenSets = 180.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-romanian-deadlift", name = "Romanian Deadlift"),
                    order = 2, targetSets = 4, targetReps = 8, targetWeightKg = 70.0, restBetweenSets = 120.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-bulgarian-split-squat", name = "Bulgarian Split Squat"),
                    order = 3, targetSets = 3, targetReps = 10, targetWeightKg = 15.0, restBetweenSets = 90.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-leg-curl-lying", name = "Lying Leg Curl"),
                    order = 4, targetSets = 3, targetReps = 12, targetWeightKg = 30.0, restBetweenSets = 60.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-standing-calf-raise", name = "Standing Calf Raise"),
                    order = 5, targetSets = 4, targetReps = 15, targetWeightKg = 60.0, restBetweenSets = 60.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-hanging-leg-raise", name = "Hanging Leg Raise"),
                    order = 6, targetSets = 3, targetReps = 12, restBetweenSets = 60.seconds,
                ),
            ),
            estimatedDuration = 60.minutes,
        )
    }

    fun getStartingStrengthPlan(): WorkoutPlan {
        val now = Clock.System.now()
        val templateA = getStartingStrengthTemplateA()
        val templateB = getStartingStrengthTemplateB()
        return WorkoutPlan(
            id = "default-starting-strength",
            name = "Starting Strength",
            description = "Beginner full-body program. Alternate A/B workouts 3x per week.",
            days = listOf(
                WorkoutPlanDay(dayNumber = 1, label = "Workout A", template = templateA),
                WorkoutPlanDay(dayNumber = 2, label = "Workout B", template = templateB),
                WorkoutPlanDay(dayNumber = 3, label = "Workout A", template = templateA),
            ),
            durationWeeks = DEFAULT_PLAN_DURATION_WEEKS,
            createdAt = now,
            updatedAt = now,
            version = 1,
        )
    }

    fun getStartingStrengthTemplateA(): WorkoutTemplate {
        return WorkoutTemplate(
            id = "default-starting-strength-a",
            name = "Starting Strength - Workout A",
            description = "Squat 3x5, Bench Press 3x5, Deadlift 1x5",
            exercises = listOf(
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-back-squat", name = "Barbell Back Squat"),
                    order = 1, targetSets = 3, targetReps = 5, targetWeightKg = 60.0, restBetweenSets = 180.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-bench-press-barbell", name = "Barbell Bench Press"),
                    order = 2, targetSets = 3, targetReps = 5, targetWeightKg = 60.0, restBetweenSets = 180.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-deadlift", name = "Barbell Deadlift"),
                    order = 3, targetSets = 1, targetReps = 5, targetWeightKg = 80.0, restBetweenSets = 180.seconds,
                ),
            ),
            estimatedDuration = 45.minutes,
        )
    }

    fun getStartingStrengthTemplateB(): WorkoutTemplate {
        return WorkoutTemplate(
            id = "default-starting-strength-b",
            name = "Starting Strength - Workout B",
            description = "Squat 3x5, Overhead Press 3x5, Power Clean 5x3",
            exercises = listOf(
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-back-squat", name = "Barbell Back Squat"),
                    order = 1, targetSets = 3, targetReps = 5, targetWeightKg = 60.0, restBetweenSets = 180.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-overhead-press", name = "Barbell Overhead Press"),
                    order = 2, targetSets = 3, targetReps = 5, targetWeightKg = 40.0, restBetweenSets = 180.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-clean-and-press", name = "Clean and Press"),
                    order = 3, targetSets = 5, targetReps = 3, targetWeightKg = 50.0, restBetweenSets = 120.seconds,
                ),
            ),
            estimatedDuration = 45.minutes,
        )
    }

    fun getFullBodyPlan(): WorkoutPlan {
        val now = Clock.System.now()
        val fullBody = getFullBodyTemplate()
        return WorkoutPlan(
            id = "default-full-body",
            name = "Full Body",
            description = "3-day full body split. Great for beginners and intermediates.",
            days = listOf(
                WorkoutPlanDay(dayNumber = 1, label = "Full Body", template = fullBody),
                WorkoutPlanDay(dayNumber = 2, label = "Full Body", template = fullBody),
                WorkoutPlanDay(dayNumber = 3, label = "Full Body", template = fullBody),
            ),
            durationWeeks = DEFAULT_PLAN_DURATION_WEEKS,
            createdAt = now,
            updatedAt = now,
            version = 1,
        )
    }

    fun getFullBodyTemplate(): WorkoutTemplate {
        return WorkoutTemplate(
            id = "default-full-body-session",
            name = "Full Body Session",
            description = "Compound movements hitting all major muscle groups",
            exercises = listOf(
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-back-squat", name = "Barbell Back Squat"),
                    order = 1, targetSets = 3, targetReps = 8, targetWeightKg = 70.0, restBetweenSets = 120.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-bench-press-barbell", name = "Barbell Bench Press"),
                    order = 2, targetSets = 3, targetReps = 8, targetWeightKg = 60.0, restBetweenSets = 120.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-row", name = "Barbell Row"),
                    order = 3, targetSets = 3, targetReps = 8, targetWeightKg = 50.0, restBetweenSets = 120.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-barbell-overhead-press", name = "Barbell Overhead Press"),
                    order = 4, targetSets = 3, targetReps = 10, targetWeightKg = 35.0, restBetweenSets = 90.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-romanian-deadlift", name = "Romanian Deadlift"),
                    order = 5, targetSets = 3, targetReps = 10, targetWeightKg = 60.0, restBetweenSets = 90.seconds,
                ),
                ExerciseInTemplate(
                    exercise = Exercise(id = "builtin-plank", name = "Plank"),
                    order = 6, targetSets = 3, targetReps = 1, restBetweenSets = 60.seconds,
                ),
            ),
            estimatedDuration = 50.minutes,
        )
    }

    fun getAllDefaultPlans(): List<WorkoutPlan> = emptyList()

    fun getAllDefaultTemplates(): List<WorkoutTemplate> = emptyList()
}
