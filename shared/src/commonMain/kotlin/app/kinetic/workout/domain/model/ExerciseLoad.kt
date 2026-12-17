package app.kinetic.workout.domain.model

enum class ExerciseLoad { WEIGHT, BODYWEIGHT, BODYWEIGHT_PLUS_WEIGHT }

/** Only unambiguous bodyweight-only equipment and explicit catalog identities change load semantics. */
val Exercise.load: ExerciseLoad
    get() = when {
        trackingType != ExerciseTrackingType.WEIGHT_REPS || Equipment.BODYWEIGHT !in equipment -> ExerciseLoad.WEIGHT
        id in WEIGHTED_BODYWEIGHT_IDS -> ExerciseLoad.BODYWEIGHT_PLUS_WEIGHT
        equipment.all { it == Equipment.BODYWEIGHT || it == Equipment.NONE } -> ExerciseLoad.BODYWEIGHT
        else -> ExerciseLoad.WEIGHT
    }

private val WEIGHTED_BODYWEIGHT_IDS = setOf("builtin-weighted-pull-up", "builtin-weighted-push-up")

/** Legacy loads have no component: display and preserve them verbatim, never infer old bodyweight. */
fun RecordedSet.entryWeightKg(exercise: Exercise): Double? = when (exercise.load) {
    ExerciseLoad.WEIGHT -> weightKg
    ExerciseLoad.BODYWEIGHT -> 0.0
    ExerciseLoad.BODYWEIGHT_PLUS_WEIGHT -> weightKg?.minus(bodyweightKg ?: 0.0)
}

/** Resolve entry load once. Reps/effort edits retain old snapshots, including legacy null components. */
fun RecordedSet.withPerformedLoad(exercise: Exercise, previous: RecordedSet?, latestBodyweightKg: Double): RecordedSet {
    if (exercise.load == ExerciseLoad.WEIGHT) {
        return if (previous != null && weightKg == previous.weightKg) copy(bodyweightKg = previous.bodyweightKg) else copy(bodyweightKg = null)
    }
    val added = if (exercise.load == ExerciseLoad.BODYWEIGHT) 0.0 else weightKg ?: 0.0
    if (previous != null && (exercise.load == ExerciseLoad.BODYWEIGHT || weightKg == previous.entryWeightKg(exercise))) {
        return copy(weightKg = previous.weightKg, bodyweightKg = previous.bodyweightKg)
    }
    val bodyweight = previous?.bodyweightKg ?: latestBodyweightKg
    return copy(weightKg = bodyweight + added, bodyweightKg = bodyweight)
}
