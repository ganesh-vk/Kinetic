package app.kinetic.workout.domain.model.planshare

enum class PlanImportConflictKind {
    PLAN_ID,
    PLAN_NAME,
    TEMPLATE_ID,
    TEMPLATE_NAME,
    EXERCISE_ID,
    EXERCISE_NAME,
    EXERCISE_DEFINITION,
}

data class PlanImportChoice(
    /** Existing exercise ID, or null to import a new definition. */
    val targetExerciseId: String?,
    val label: String,
    val suggested: Boolean = false,
)

data class PlanImportConflict(
    val kind: PlanImportConflictKind,
    val sourceId: String,
    val sourceName: String,
    val existingId: String? = null,
    val message: String,
    val choices: List<PlanImportChoice> = emptyList(),
)

data class PlanImportExerciseResolution(
    val sourceExerciseId: String,
    /** Existing ID when mapped; null means import the definition with [importedExerciseId]. */
    val targetExerciseId: String?,
    val importedExerciseId: String,
    val importedExerciseName: String,
)

data class PlanImportPreview(
    val share: KineticPlanShare,
    val plannedPlanId: String,
    val plannedPlanName: String,
    val plannedTemplateIds: Map<String, String>,
    val plannedTemplateNames: Map<String, String>,
    val exerciseResolutions: List<PlanImportExerciseResolution>,
    val conflicts: List<PlanImportConflict>,
    val durationWeeks: Int?,
    val deloadWeeks: List<Int>,
    val periodicDeloadEveryWeeks: Int? = null,
    val routineCount: Int,
    val exerciseCount: Int,
) {
    val hasUnresolvedConflicts: Boolean
        get() = conflicts.any { conflict ->
            conflict.kind == PlanImportConflictKind.EXERCISE_DEFINITION ||
                conflict.kind == PlanImportConflictKind.EXERCISE_ID
        }

    fun withExerciseChoices(choices: Map<String, String?>): PlanImportPreview {
        if (choices.isEmpty()) return this
        val updated = exerciseResolutions.map { resolution ->
            if (resolution.sourceExerciseId !in choices) return@map resolution
            val targetId = choices[resolution.sourceExerciseId]
            val target = share.exercises.first { it.id == resolution.sourceExerciseId }
            resolution.copy(
                targetExerciseId = targetId,
                importedExerciseId = resolution.importedExerciseId,
                importedExerciseName = target.name,
            )
        }
        return copy(exerciseResolutions = updated)
    }
}
