package app.kinetic.workout.data.importer

import app.kinetic.workout.application.WorkoutImportService
import app.kinetic.workout.application.PreparedHevyImport
import app.kinetic.workout.application.HevyImportResult

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseNameMatcher
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.toWorkoutTemplate
import app.kinetic.workout.domain.model.withNormalizedSupersets
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import kotlin.time.Duration.Companion.ZERO
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone

class HevyImporter(
    private val parser: HevyCsvParser,
    private val exerciseRepository: ExerciseRepository,
    private val sessionRepository: WorkoutSessionRepository,
    private val exporter: HevyCsvExporter = HevyCsvExporter(),
) : WorkoutImportService {
    override suspend fun exportCompletedWorkouts(
        timeZone: TimeZone,
    ): String = exporter.export(
        sessionRepository.observeHistory(HistoryFilter(status = SessionStatus.COMPLETED)).first(),
        timeZone,
    )

    override suspend fun prepare(
        csv: String,
        timeZone: TimeZone,
    ): PreparedHevyImport {
        val source = parser.parse(csv, timeZone)
        val catalog = exerciseRepository.getAllExercises().first()
        val existingIds = sessionRepository.observeHistory().first().mapTo(hashSetOf()) { it.sessionId }
        val customExercises = linkedMapOf<String, Exercise>()
        val importedExercises = source.workouts.flatMap { it.exercises }
        val matchedExercises = importedExercises.distinctBy { it.name }
            .associate { it.name to findExercise(it.name, catalog) }
        val parsed = source.withoutUntimedDurationSets(matchedExercises)
        val customTrackingTypes = importedExercises.filter { matchedExercises[it.name] == null }
            .groupBy { customExerciseId(it.name) }
            .mapValues { (_, occurrences) -> occurrences.inferTrackingType() }
        val duplicateWorkoutCount = parsed.workouts.count { it.sessionId() in existingIds }
        val parsedSessions = parsed.workouts.map { workout ->
            WorkoutSession(
                sessionId = workout.sessionId(),
                name = workout.name,
                description = workout.description,
                exercises = workout.exercises.mapIndexed { exerciseIndex, importedExercise ->
                    val exercise = matchedExercises[importedExercise.name]
                        ?: customExercises.getOrPut(customExerciseId(importedExercise.name)) {
                            Exercise(
                                id = customExerciseId(importedExercise.name),
                                name = importedExercise.name,
                                trackingType = customTrackingTypes.getValue(customExerciseId(importedExercise.name)),
                            )
                        }
                    ExerciseInSession(
                        exercise = exercise,
                        order = exerciseIndex,
                        targetSets = importedExercise.sets.size,
                        restBetweenSets = ZERO,
                        notes = importedExercise.notes,
                        sets = importedExercise.sets.normalizedFor(exercise.trackingType),
                    )
                }.withSupersetGroups(workout),
                startedAt = workout.startedAt,
                endedAt = workout.endedAt,
                status = SessionStatus.COMPLETED,
                version = 1,
            )
        }
        val sessions = parsedSessions.filterNot { it.sessionId in existingIds }
        val newExerciseIds = sessions.flatMapTo(hashSetOf()) { session ->
            session.exercises.map { it.exercise.id }
        }
        val templates = inferTemplates(parsedSessions)
        return PreparedHevyImport(
            sessions = sessions,
            templates = templates,
            workoutCount = parsed.workouts.size,
            duplicateWorkoutCount = duplicateWorkoutCount,
            exerciseCount = parsed.exerciseCount,
            setCount = parsed.setCount,
            customExerciseCount = customExercises.keys.count { it in newExerciseIds },
            skippedRowCount = parsed.skippedRows,
            warnings = parsed.warnings,
        )
    }

    private fun inferTemplates(parsedSessions: List<WorkoutSession>): List<WorkoutTemplate> {
        val routines = parsedSessions
            .distinctBy { it.sessionId }
            .groupBy { routineKey(it.name) }
            .mapValues { (_, workouts) ->
                workouts.groupBy(::exerciseSignature)
                    .filterValues { it.size >= MIN_ROUTINE_OCCURRENCES }
                    .values
                    .maxWithOrNull(
                        compareBy<List<WorkoutSession>> { it.size }
                            .thenBy { sessions -> sessions.maxOf { it.startedAt } },
                    )
            }
            .filterValues { it != null }
        return routines.map { (normalizedTitle, matchingWorkouts) ->
            val representative = requireNotNull(matchingWorkouts).maxWith(
                compareBy<WorkoutSession> { it.startedAt }
                    .thenBy { it.endedAt }
                    .thenBy { it.sessionId },
            )
            val stableSuffix = normalizedTitle.toStableSuffix()
            representative.toWorkoutTemplate(
                name = representative.name,
                id = "hevy-template-$stableSuffix",
            ).let { template ->
                template.copy(exercises = template.exercises.map { it.copy(notes = null) })
            }
        }.sortedBy { normalizeName(it.name) }
    }

    override suspend fun import(prepared: PreparedHevyImport): AppResult<HevyImportResult> =
        when (val result = sessionRepository.importCompletedSessionsAndTemplates(prepared.sessions, prepared.templates)) {
            is AppResult.Success -> AppResult.Success(
                HevyImportResult(
                    importedWorkoutCount = result.data.importedWorkouts,
                    duplicateWorkoutCount = prepared.duplicateWorkoutCount + result.data.skippedWorkouts,
                    customExerciseCount = prepared.customExerciseCount,
                    skippedRowCount = prepared.skippedRowCount,
                    warnings = prepared.warnings,
                ),
            )
            is AppResult.Error -> result
        }

    private fun findExercise(name: String, catalog: List<Exercise>): Exercise? {
        return ExerciseNameMatcher.findUniqueExact(name, catalog)
            // An earlier import's exercise (since renamed or now ambiguous) is never replaced by the
            // repository, so reuse its stored definition and validate sets against its tracking type.
            ?: catalog.firstOrNull { it.id == customExerciseId(name) }
    }

    private fun normalizeName(value: String): String = buildString {
        var previousWasSpace = true
        value.lowercase().forEach { character ->
            when {
                character.isLetterOrDigit() -> {
                    append(character)
                    previousWasSpace = false
                }
                !previousWasSpace -> {
                    append(' ')
                    previousWasSpace = true
                }
            }
        }
    }.trim()

    private fun customExerciseId(name: String): String =
        "hevy-exercise-${stableSourceSuffix(name)}"

    private fun List<HevyExercise>.inferTrackingType(): ExerciseTrackingType {
        val importedSets = flatMap { it.sets }
        val hasPositiveDuration = importedSets.isNotEmpty() && importedSets.all { set ->
            set.duration?.let { duration -> duration.isFinite() && duration.inWholeSeconds > 0 } == true
        }
        val hasPositiveLoad = importedSets.any { set ->
            set.bodyweightKg != null || set.weightKg?.let { weight -> weight.isFinite() && weight > 0.0 } == true
        }
        return if (hasPositiveDuration && !hasPositiveLoad) {
            ExerciseTrackingType.DURATION
        } else {
            ExerciseTrackingType.WEIGHT_REPS
        }
    }

    /**
     * Duration exercises need a whole-second duration, so their sets without one
     * (e.g. distance-only cardio) are skipped with a warning; emptied exercises and
     * workouts are dropped as the parser drops them.
     */
    private fun HevyImportData.withoutUntimedDurationSets(matchedExercises: Map<String, Exercise?>): HevyImportData {
        val skippedByExercise = linkedMapOf<String, Int>()
        val keptWorkouts = workouts.mapNotNull { workout ->
            val exercises = workout.exercises.mapNotNull { exercise ->
                if (matchedExercises[exercise.name]?.trackingType != ExerciseTrackingType.DURATION) return@mapNotNull exercise
                val timedSets = exercise.sets.filter { set -> set.duration?.let { it.isFinite() && it.inWholeSeconds > 0 } == true }
                val skipped = exercise.sets.size - timedSets.size
                if (skipped > 0) skippedByExercise[exercise.name] = (skippedByExercise[exercise.name] ?: 0) + skipped
                exercise.copy(sets = timedSets.mapIndexed { index, set -> set.copy(id = index + 1) })
                    .takeIf { timedSets.isNotEmpty() }
            }
            workout.copy(exercises = exercises).takeIf { exercises.isNotEmpty() }
        }
        if (skippedByExercise.isEmpty()) return this
        require(keptWorkouts.isNotEmpty()) { "No valid workouts were found in the selected file." }
        return copy(
            workouts = keptWorkouts,
            warnings = warnings + skippedByExercise.map { (name, count) ->
                "Skipped $count ${if (count == 1) "set" else "sets"} without a duration for $name."
            },
            skippedRows = skippedRows + skippedByExercise.values.sum(),
        )
    }

    private fun List<RecordedSet>.normalizedFor(trackingType: ExerciseTrackingType): List<RecordedSet> =
        if (trackingType == ExerciseTrackingType.DURATION) {
            map { set -> set.copy(reps = 1, weightKg = null) }
        } else {
            this
        }

    /** Each distinct source `superset_id` becomes a group; one used by a single exercise is not a superset. */
    private fun List<ExerciseInSession>.withSupersetGroups(workout: HevyWorkout): List<ExerciseInSession> {
        val supersetIds = workout.exercises.mapNotNull { it.supersetId }.distinct()
        return zip(workout.exercises) { occurrence, source ->
            occurrence.copy(supersetGroup = source.supersetId?.let { supersetIds.indexOf(it) + 1 })
        }.withNormalizedSupersets()
    }

    private fun exerciseSignature(session: WorkoutSession): String =
        session.exercises.joinToString("|") { it.exercise.id }

    private fun String.toStableSuffix(): String =
        encodeToByteArray().joinToString("") { it.toUByte().toString(HEX_RADIX).padStart(2, '0') }

    private fun stableSourceSuffix(value: String): String =
        normalizeName(value).ifBlank { value }.toStableSuffix()

    private fun routineKey(name: String): String =
        normalizeName(name).ifBlank { "raw:${name.toStableSuffix()}" }

    private fun HevyWorkout.sessionId(): String = sessionId ?:
        "hevy-${startedAt.toEpochMilliseconds()}-${endedAt.toEpochMilliseconds()}-${stableSourceSuffix(name)}"

    private companion object {
        const val MIN_ROUTINE_OCCURRENCES = 2
        const val HEX_RADIX = 16
    }
}
