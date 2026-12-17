package app.kinetic.workout.presentation.reorder

// The template editor puts two non-exercise items before its reorderable exercise rows.
internal const val EXERCISE_CONTENT_START_INDEX = 2

internal data class ExerciseReorderIndexes(
    val fromIndex: Int,
    val toIndex: Int,
)

internal fun mapExerciseReorderIndexes(
    fromListIndex: Int,
    toListIndex: Int,
    exerciseCount: Int,
): ExerciseReorderIndexes? {
    if (exerciseCount <= 0) return null

    val fromIndex = fromListIndex - EXERCISE_CONTENT_START_INDEX
    if (fromIndex !in 0 until exerciseCount) return null

    val toIndex = (toListIndex - EXERCISE_CONTENT_START_INDEX)
        .coerceIn(0, exerciseCount - 1)
    return ExerciseReorderIndexes(fromIndex, toIndex)
}
