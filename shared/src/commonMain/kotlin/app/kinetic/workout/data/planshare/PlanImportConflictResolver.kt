package app.kinetic.workout.data.planshare

import app.kinetic.workout.domain.model.planshare.PlanShareExercise

import app.kinetic.workout.domain.model.planshare.PlanImportConflictKind
import app.kinetic.workout.domain.model.planshare.PlanImportChoice
import app.kinetic.workout.domain.model.planshare.PlanImportConflict
import app.kinetic.workout.domain.model.planshare.PlanImportExerciseResolution
import app.kinetic.workout.domain.model.planshare.PlanImportPreview
import app.kinetic.workout.domain.model.planshare.KineticPlanShare

import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutTemplate

object PlanImportConflictResolver {
    @Suppress("LongMethod")
    fun preview(
        share: KineticPlanShare,
        existingPlans: List<WorkoutPlan>,
        existingTemplates: List<WorkoutTemplate>,
        existingExercises: List<Exercise>,
    ): PlanImportPreview {
        require(KineticPlanShareValidator.isValid(share)) { "Invalid plan share" }

        val planIds = existingPlans.mapTo(linkedSetOf()) { it.id }
        val planNames = existingPlans.mapTo(linkedSetOf()) { normalize(it.name) }
        val plannedPlanId = uniqueId(share.plan.id, "plan", planIds)
        val plannedPlanName = uniqueName(share.plan.name, planNames)
        val conflicts = mutableListOf<PlanImportConflict>()
        if (share.plan.id in planIds) {
            conflicts += PlanImportConflict(
                kind = PlanImportConflictKind.PLAN_ID,
                sourceId = share.plan.id,
                sourceName = share.plan.name,
                existingId = share.plan.id,
                message = "A plan with this ID already exists; a new ID will be used.",
            )
        }
        if (normalize(share.plan.name) in planNames) {
            conflicts += PlanImportConflict(
                kind = PlanImportConflictKind.PLAN_NAME,
                sourceId = share.plan.id,
                sourceName = share.plan.name,
                existingId = existingPlans.firstOrNull { normalize(it.name) == normalize(share.plan.name) }?.id,
                message = "A plan with this name already exists; the imported plan will be renamed.",
            )
        }

        val templateIds = existingTemplates.mapTo(linkedSetOf()) { it.id }
        val templateNames = existingTemplates.mapTo(linkedSetOf()) { normalize(it.name) }
        val plannedTemplateIds = linkedMapOf<String, String>()
        val plannedTemplateNames = linkedMapOf<String, String>()
        share.templates.forEach { template ->
            val plannedId = uniqueId(template.id, "template", templateIds)
            templateIds += plannedId
            val plannedName = uniqueName(template.name, templateNames)
            templateNames += normalize(plannedName)
            plannedTemplateIds[template.id] = plannedId
            plannedTemplateNames[template.id] = plannedName
            if (template.id in existingTemplates.map { it.id }) {
                conflicts += PlanImportConflict(
                    kind = PlanImportConflictKind.TEMPLATE_ID,
                    sourceId = template.id,
                    sourceName = template.name,
                    existingId = template.id,
                    message = "A workout with this ID already exists; a new ID will be used.",
                )
            }
            if (normalize(template.name) in existingTemplates.map { normalize(it.name) }) {
                conflicts += PlanImportConflict(
                    kind = PlanImportConflictKind.TEMPLATE_NAME,
                    sourceId = template.id,
                    sourceName = template.name,
                    existingId = existingTemplates.firstOrNull { normalize(it.name) == normalize(template.name) }?.id,
                    message = "A workout with this name already exists; the imported workout will be renamed.",
                )
            }
        }

        val existingById = existingExercises.associateBy { it.id }
        val existingByName = existingExercises.groupBy { normalize(it.name) }
        val usedExerciseIds = existingExercises.mapTo(linkedSetOf()) { it.id }
        val resolutions = share.exercises.map { source ->
            val sameId = existingById[source.id]
            val sameName = existingByName[normalize(source.name)].orEmpty()
            val sameIdCompatible = sameId?.let { source.compatibleWith(it.toPlanShareExercise()) } == true
            val compatible = sameId?.takeIf { sameIdCompatible }
                ?: sameName.firstOrNull { source.compatibleWith(it.toPlanShareExercise()) }
            val targetId = compatible?.id
            val importedId = uniqueId(source.id, "exercise", usedExerciseIds)
            usedExerciseIds += importedId
            if (sameId != null && !sameIdCompatible) {
                conflicts += exerciseConflict(
                    source = source,
                    kind = PlanImportConflictKind.EXERCISE_DEFINITION,
                    existing = sameId,
                    candidates = existingExercises,
                    suggested = sameName.firstOrNull()?.id,
                )
            } else if (sameId == null && sameName.isNotEmpty() && targetId == null) {
                conflicts += exerciseConflict(
                    source = source,
                    kind = PlanImportConflictKind.EXERCISE_NAME,
                    existing = sameName.first(),
                    candidates = sameName,
                    suggested = sameName.firstOrNull()?.id,
                )
            }
            PlanImportExerciseResolution(
                sourceExerciseId = source.id,
                targetExerciseId = targetId,
                importedExerciseId = importedId,
                importedExerciseName = source.name,
            )
        }

        return PlanImportPreview(
            share = share,
            plannedPlanId = plannedPlanId,
            plannedPlanName = plannedPlanName,
            plannedTemplateIds = plannedTemplateIds,
            plannedTemplateNames = plannedTemplateNames,
            exerciseResolutions = resolutions,
            conflicts = conflicts.sortedWith(compareBy({ it.kind.name }, { it.sourceId })),
            durationWeeks = share.plan.durationWeeks,
            deloadWeeks = share.plan.deloadWeeks,
            periodicDeloadEveryWeeks = share.plan.periodicDeloadEveryWeeks,
            routineCount = share.plan.days.count { it.templateId != null },
            exerciseCount = share.templates.flatMap { it.exercises }.map { it.exerciseId }.distinct().size,
        )
    }

    private fun exerciseConflict(
        source: PlanShareExercise,
        kind: PlanImportConflictKind,
        existing: Exercise,
        candidates: List<Exercise>,
        suggested: String?,
    ): PlanImportConflict {
        val choices = buildList {
            candidates
                .distinctBy { it.id }
                .sortedBy { it.id }
                .forEach { candidate ->
                    add(
                        PlanImportChoice(
                            targetExerciseId = candidate.id,
                            label = "Use ${candidate.name}",
                            suggested = candidate.id == suggested,
                        ),
                    )
                }
            add(PlanImportChoice(targetExerciseId = null, label = "Import as a new exercise", suggested = suggested == null))
        }
        return PlanImportConflict(
            kind = kind,
            sourceId = source.id,
            sourceName = source.name,
            existingId = existing.id,
            message = "The imported exercise differs from an existing catalog definition.",
            choices = choices,
        )
    }

    // Renamed values truncate the source before the suffix so they stay exportable.
    private fun uniqueId(source: String, prefix: String, occupied: Set<String>): String {
        if (source !in occupied) return source
        var suffix = 1
        var candidate: String
        do {
            val ending = if (suffix == 1) "-imported" else "-imported-$suffix"
            candidate = "$prefix-" + source.take(KineticPlanShareValidator.MAX_ID_LENGTH - prefix.length - 1 - ending.length) + ending
            suffix++
        } while (candidate in occupied)
        return candidate
    }

    private fun uniqueName(rawSource: String, occupied: Set<String>): String {
        // Other writers store trimmed names; untrimmed ones evade case-insensitive name checks.
        val source = rawSource.trim()
        if (normalize(source) !in occupied) return source
        var suffix = 1
        var candidate: String
        do {
            val ending = if (suffix == 1) " (Imported)" else " (Imported $suffix)"
            candidate = source.take(KineticPlanShareValidator.MAX_NAME_LENGTH - ending.length) + ending
            suffix++
        } while (normalize(candidate) in occupied)
        return candidate
    }

    private fun normalize(value: String): String = value.trim().lowercase()
}

private fun PlanShareExercise.compatibleWith(other: PlanShareExercise): Boolean =
    normalize(name) == normalize(other.name) &&
        aliases.map(::normalize).toSet() == other.aliases.map(::normalize).toSet() &&
        description.orEmpty().trim() == other.description.orEmpty().trim() &&
        primaryMuscleGroup.normalizedEnum() == other.primaryMuscleGroup.normalizedEnum() &&
        secondaryMuscleGroups.map { it.uppercase() }.toSet() == other.secondaryMuscleGroups.map { it.uppercase() }.toSet() &&
        equipment.map { it.uppercase() }.toSet() == other.equipment.map { it.uppercase() }.toSet() &&
        mechanicsType.normalizedEnum() == other.mechanicsType.normalizedEnum() &&
        forceType.normalizedEnum() == other.forceType.normalizedEnum() &&
        category.uppercase() == other.category.uppercase() &&
        defaultRestSeconds == other.defaultRestSeconds &&
        weightUnitOverride.normalizedEnum() == other.weightUnitOverride.normalizedEnum() &&
        trackingType.normalizedEnum() == other.trackingType.normalizedEnum()

private fun String?.normalizedEnum(): String? = this?.trim()?.uppercase()
private fun normalize(value: String): String = value.trim().lowercase()
