package app.kinetic.workout.data.importer

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.model.HistoryFilter
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.validationError
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.SessionImportResult
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone

class HevyImporterTest {
    @Test
    fun inferredTemplatesDoNotCopyHistoricExerciseNotes() = runTest {
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(emptyList()), FakeSessionRepository())
        val prepared = importer.prepare(
            "title,start_time,end_time,exercise_title,set_index,set_type,weight_kg,reps,exercise_notes\n" +
                row("Upper", "1 Jun 2026, 08:05", "Bench Press", 70.0, 5) + ",Historic cue\n" +
                row("Upper", "2 Jun 2026, 08:05", "Bench Press", 70.0, 5) + ",Latest cue",
            TimeZone.UTC,
        )
        assertEquals(listOf("Historic cue", "Latest cue"), prepared.sessions.map { it.exercises.single().notes })
        assertEquals(null, prepared.templates.single().exercises.single().notes)
    }
    @Test
    fun superset_ids_are_ignored_and_every_exercise_is_imported_in_order() = runTest {
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(emptyList()), FakeSessionRepository())
        fun workout(day: Int) = listOf(
            "\"Upper\",\"$day Jun 2026, 08:05\",\"$day Jun 2026, 09:05\",\"Bench Press\",\"0\",0,normal,70,5",
            "\"Upper\",\"$day Jun 2026, 08:05\",\"$day Jun 2026, 09:05\",\"Cable Row\",\"0\",0,normal,50,8",
            "\"Upper\",\"$day Jun 2026, 08:05\",\"$day Jun 2026, 09:05\",\"Curl\",,0,normal,15,10",
            "\"Upper\",\"$day Jun 2026, 08:05\",\"$day Jun 2026, 09:05\",\"Plank\",\"1\",0,normal,0,1",
        )
        val prepared = importer.prepare(
            "\"title\",\"start_time\",\"end_time\",\"exercise_title\",\"superset_id\",\"set_index\",\"set_type\"," +
                "\"weight_kg\",\"reps\"\n" + (workout(1) + workout(2)).joinToString("\n"),
            TimeZone.UTC,
        )

        val names = listOf("Bench Press", "Cable Row", "Curl", "Plank")
        assertEquals(2, prepared.sessions.size)
        prepared.sessions.forEach { session -> assertEquals(names, session.exercises.map { it.exercise.name }) }
        assertEquals(names, prepared.templates.single().exercises.map { it.exercise.name })
        assertTrue(prepared.warnings.isEmpty())
    }

    @Test
    fun resolves_each_distinct_imported_name_once_including_unmatched_and_ambiguous_names() = runTest {
        val exercises = listOf(
            Exercise(id = "bench", name = "Bench Press"),
            Exercise(id = "first-row", name = "Cable Row"),
            Exercise(id = "second-row", name = "Cable Row"),
        )
        var catalogReads = 0
        val catalog = object : AbstractList<Exercise>() {
            override val size: Int get() = exercises.size
            override fun get(index: Int): Exercise {
                catalogReads++
                return exercises[index]
            }
        }
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(catalog), FakeSessionRepository())
        val names = listOf("Bench Press", "Unknown Lift", "Cable Row", "Bench Press", "Unknown Lift", "Cable Row")
        val prepared = importer.prepare(
            csvRows(*names.mapIndexed { index, name ->
                row("Workout ${index + 1}", "${index + 1} Jun 2026, 08:05", name, 70.0, 5)
            }.toTypedArray()),
            TimeZone.UTC,
        )

        // One matching pass per distinct name, plus a stored-ID lookup for the two names without a unique match.
        assertEquals(exercises.size * (names.distinct().size + 2), catalogReads)
        assertEquals(2, prepared.customExerciseCount)
        val expectedIds = listOf("bench", "hevy-exercise-756e6b6e6f776e206c696674", "hevy-exercise-6361626c6520726f77")
        assertEquals(
            expectedIds + expectedIds,
            prepared.sessions.map { it.exercises.single().exercise.id },
        )
    }

    @Test
    fun resolves_equipment_suffix_against_catalog_tokens() = runTest {
        val bench = Exercise(id = "bench", name = "Barbell Bench Press")
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(listOf(bench)), FakeSessionRepository())

        val prepared = importer.prepare(csv("Bench Press (Barbell)"), TimeZone.UTC)

        assertEquals("bench", prepared.sessions.single().exercises.single().exercise.id)
        assertEquals(0, prepared.customExerciseCount)
    }

    @Test
    fun misspelled_dumbbell_import_cannot_match_barbell_exercise() = runTest {
        val barbell = Exercise(
            id = "incline-barbell",
            name = "Incline Barbell Bench Press",
            aliases = listOf("Incline Bench Press"),
            equipment = setOf(Equipment.BARBELL),
        )
        val dumbbell = Exercise(
            id = "incline-dumbbell",
            name = "Incline Dumbbell Press",
            aliases = listOf("Incline Dumbbell Bench Press"),
            equipment = setOf(Equipment.DUMBBELL),
        )
        val importer = HevyImporter(
            HevyCsvParser(),
            FakeExerciseRepository(listOf(barbell, dumbbell)),
            FakeSessionRepository(),
        )

        val prepared = importer.prepare(csv("INCLINE DUMBELL PRESS"), TimeZone.UTC)

        assertEquals("incline-dumbbell", prepared.sessions.single().exercises.single().exercise.id)
        assertEquals(0, prepared.customExerciseCount)
    }

    @Test
    fun equipment_suffix_cannot_resolve_through_conflicting_generic_alias() = runTest {
        val barbell = Exercise(
            id = "incline-barbell",
            name = "Incline Barbell Bench Press",
            aliases = listOf("Incline Bench Press"),
            equipment = setOf(Equipment.BARBELL),
        )
        val dumbbell = Exercise(
            id = "incline-dumbbell",
            name = "Incline Dumbbell Press",
            aliases = listOf("Incline Dumbbell Bench Press"),
            equipment = setOf(Equipment.DUMBBELL),
        )
        val importer = HevyImporter(
            HevyCsvParser(),
            FakeExerciseRepository(listOf(barbell, dumbbell)),
            FakeSessionRepository(),
        )

        val prepared = importer.prepare(csv("Incline Bench Press (Dumbbell)"), TimeZone.UTC)

        assertEquals("incline-dumbbell", prepared.sessions.single().exercises.single().exercise.id)
    }

    @Test
    fun retains_a_kinetic_session_id_from_an_export() = runTest {
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(emptyList()), FakeSessionRepository())

        val prepared = importer.prepare(
            "\"title\",\"start_time\",\"end_time\",\"exercise_title\",\"set_index\",\"set_type\",\"weight_kg\",\"reps\",\"session_id\"\n" +
                "\"Upper\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"Bench Press\",0,normal,70,5,\"original-session\"",
            TimeZone.UTC,
        )

        assertEquals("original-session", prepared.sessions.single().sessionId)
    }

    @Test
    fun creates_stable_custom_exercises_and_skips_repeat_imports() = runTest {
        val sessions = FakeSessionRepository()
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(emptyList()), sessions)
        val first = importer.prepare(csv("Unusual Lift"), TimeZone.UTC)

        assertEquals("hevy-exercise-756e757375616c206c696674", first.sessions.single().exercises.single().exercise.id)
        assertEquals(1, first.customExerciseCount)
        val firstResult = importer.import(first)
        assertTrue(firstResult is AppResult.Success && firstResult.data.importedWorkoutCount == 1)

        val second = importer.prepare(csv("Unusual Lift"), TimeZone.UTC)
        assertEquals(1, second.duplicateWorkoutCount)
        assertEquals(0, second.customExerciseCount)
        assertTrue(second.sessions.isEmpty())
        val secondResult = importer.import(second)
        assertTrue(secondResult is AppResult.Success && secondResult.data.duplicateWorkoutCount == 1)
    }

    @Test
    fun reuses_the_stored_definition_of_a_renamed_previously_imported_custom_exercise() = runTest {
        val renamed = Exercise(
            id = "hevy-exercise-756e757375616c206c696674",
            name = "Renamed Lift",
            trackingType = ExerciseTrackingType.DURATION,
        )
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(listOf(renamed)), FakeSessionRepository())

        val prepared = importer.prepare(durationCsv("Unusual Lift"), TimeZone.UTC)
        val exercise = prepared.sessions.single().exercises.single()

        assertEquals(renamed, exercise.exercise)
        assertEquals(0, prepared.customExerciseCount)
    }

    @Test
    fun infers_duration_for_unmatched_exercises_with_duration_only_sets() = runTest {
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(emptyList()), FakeSessionRepository())

        val prepared = importer.prepare(durationCsv("Treadmill Walk"), TimeZone.UTC)
        val exercise = prepared.sessions.single().exercises.single()

        assertEquals(ExerciseTrackingType.DURATION, exercise.exercise.trackingType)
        assertEquals(1, exercise.sets.single().reps)
        assertEquals(null, exercise.sets.single().weightKg)
        assertEquals(45.seconds, exercise.sets.single().duration)
    }

    @Test
    fun does_not_infer_duration_or_replace_matched_catalog_metadata() = runTest {
        val catalogExercise = Exercise(
            id = "catalog-bench",
            name = "Barbell Bench Press",
            trackingType = ExerciseTrackingType.WEIGHT_REPS,
        )
        val importer = HevyImporter(
            HevyCsvParser(),
            FakeExerciseRepository(listOf(catalogExercise)),
            FakeSessionRepository(),
        )

        val prepared = importer.prepare(durationCsv("Barbell Bench Press"), TimeZone.UTC)
        val exercise = prepared.sessions.single().exercises.single()

        assertEquals(catalogExercise.id, exercise.exercise.id)
        assertEquals(ExerciseTrackingType.WEIGHT_REPS, exercise.exercise.trackingType)
        assertEquals(45.seconds, exercise.sets.single().duration)
    }

    @Test
    fun skips_catalog_duration_sets_without_a_whole_second_duration_and_imports_the_rest() = runTest {
        val treadmill = Exercise(id = "catalog-treadmill", name = "Treadmill", trackingType = ExerciseTrackingType.DURATION)
        val sessions = FakeSessionRepository()
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(listOf(treadmill)), sessions)
        val source =
            "\"title\",\"start_time\",\"end_time\",\"exercise_title\",\"set_index\",\"set_type\"," +
                "\"weight_kg\",\"reps\",\"distance_km\",\"duration_seconds\"\n" +
                "\"Cardio\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"Treadmill\",0,normal,,,,45\n" +
                "\"Cardio\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"Treadmill\",1,normal,,,1.5,\n" +
                "\"Cardio\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"Treadmill\",2,normal,,,,0.4\n" +
                "\"Cardio\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"Bench Press\",0,normal,70,5,,\n" +
                "\"Run\",\"2 Jun 2026, 08:05\",\"2 Jun 2026, 09:05\",\"Treadmill\",0,normal,,,3,"

        val prepared = importer.prepare(source, TimeZone.UTC)

        assertEquals(listOf("Skipped 3 sets without a duration for Treadmill."), prepared.warnings)
        assertEquals(1, prepared.workoutCount)
        assertEquals(2, prepared.exerciseCount)
        assertEquals(2, prepared.setCount)
        assertEquals(3, prepared.skippedRowCount)
        val cardio = prepared.sessions.single().exercises
        assertEquals(listOf(45.seconds), cardio.first { it.exercise.id == treadmill.id }.sets.map { it.duration })
        assertEquals(1, cardio.first { it.exercise.id == treadmill.id }.targetSets)
        assertTrue(cardio.all { exercise -> exercise.sets.all { it.validationError(exercise.exercise.trackingType, false) == null } })
        assertIs<AppResult.Success<*>>(importer.import(prepared))
        assertEquals(1, sessions.history.size)
    }

    @Test
    fun does_not_infer_duration_for_custom_sets_shorter_than_a_second() = runTest {
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(emptyList()), FakeSessionRepository())
        val source =
            "\"title\",\"start_time\",\"end_time\",\"exercise_title\",\"set_index\",\"set_type\"," +
                "\"weight_kg\",\"reps\",\"duration_seconds\"\n" +
                "\"Cardio\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"Quick Hold\",0,normal,,,0.4"

        val exercise = importer.prepare(source, TimeZone.UTC).sessions.single().exercises.single()

        assertEquals(ExerciseTrackingType.WEIGHT_REPS, exercise.exercise.trackingType)
        assertTrue(exercise.sets.all { it.validationError(exercise.exercise.trackingType, false) == null })
    }

    @Test
    fun classifies_repeated_custom_exercise_from_all_imported_occurrences() = runTest {
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(emptyList()), FakeSessionRepository())
        val source =
            "\"title\",\"start_time\",\"end_time\",\"exercise_title\",\"set_index\",\"set_type\"," +
                "\"weight_kg\",\"reps\",\"duration_seconds\"\n" +
                "\"Cardio\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"Mixed Custom\",0,normal,,1,45\n" +
                "\"Strength\",\"2 Jun 2026, 08:05\",\"2 Jun 2026, 09:05\",\"Mixed Custom\",0,normal,20,8,"

        val prepared = importer.prepare(source, TimeZone.UTC)

        assertEquals(
            listOf(ExerciseTrackingType.WEIGHT_REPS, ExerciseTrackingType.WEIGHT_REPS),
            prepared.sessions.map { it.exercises.single().exercise.trackingType },
        )
    }

    @Test
    fun maps_an_established_title_to_the_latest_occurrence_of_its_repeated_signature() = runTest {
        val sessions = FakeSessionRepository()
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(emptyList()), sessions)
        val prepared = importer.prepare(
            csvRows(
                row("Push-Day", "1 Jun 2026, 08:05", "Bench Press", 70.0, 5),
                row("Push Day", "2 Jun 2026, 08:05", "Bench Press", 72.5, 6),
                row("Push Day", "3 Jun 2026, 08:05", "Shoulder Press", 30.0, 8),
            ),
            TimeZone.UTC,
        )

        val template = prepared.templates.single()
        assertEquals("hevy-template-7075736820646179", template.id)
        assertEquals("Push Day", template.name)
        assertEquals(
            "hevy-exercise-62656e6368207072657373",
            template.exercises.single().exercise.id,
        )
        assertEquals(6, template.exercises.single().setTargets.single().targetReps)

        assertIs<AppResult.Success<*>>(importer.import(prepared))
        assertEquals(template, sessions.templates.single())
    }

    @Test
    fun does_not_invent_a_routine_from_a_one_off_workout() = runTest {
        val sessions = FakeSessionRepository()
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(emptyList()), sessions)

        val prepared = importer.prepare(csvRows(row("One off", "1 Jun 2026, 08:05", "Bench Press", 70.0, 5)), TimeZone.UTC)

        assertTrue(prepared.templates.isEmpty())
        assertIs<AppResult.Success<*>>(importer.import(prepared))
        assertEquals(1, sessions.history.size)
        assertTrue(sessions.templates.isEmpty())
    }

    @Test
    fun does_not_combine_manual_history_with_csv_rows_to_invent_a_routine() = runTest {
        val manual = WorkoutSession(
            sessionId = "manual-session",
            name = "Upper",
            startedAt = Instant.parse("2026-05-01T08:05:00Z"),
        )
        val importer = HevyImporter(
            HevyCsvParser(),
            FakeExerciseRepository(emptyList()),
            FakeSessionRepository(initialHistory = listOf(manual)),
        )

        val prepared = importer.prepare(csvRows(row("Upper", "1 Jun 2026, 08:05", "Bench Press", 70.0, 5)), TimeZone.UTC)

        assertTrue(prepared.templates.isEmpty())
    }

    @Test
    fun repeat_import_preserves_user_edits_to_the_same_template_without_duplicating_history() = runTest {
        val sessions = FakeSessionRepository()
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(emptyList()), sessions)
        val source = csvRows(
            row("Upper", "1 Jun 2026, 08:05", "Bench Press", 70.0, 5),
            row("Upper", "2 Jun 2026, 08:05", "Bench Press", 72.5, 6),
        )

        assertIs<AppResult.Success<*>>(importer.import(importer.prepare(source, TimeZone.UTC)))
        sessions.simulateTemplateEdit()
        assertIs<AppResult.Success<*>>(importer.import(importer.prepare(source, TimeZone.UTC)))

        assertEquals(2, sessions.history.size)
        assertEquals(listOf("hevy-template-7570706572"), sessions.templates.map { it.id })
        assertEquals("User edited template", sessions.templates.single().name)
        assertEquals(2, sessions.templateImportCalls)
    }

    @Test
    fun aggregate_failure_does_not_commit_history_or_templates() = runTest {
        val sessions = FakeSessionRepository(failAggregateImport = true)
        val importer = HevyImporter(HevyCsvParser(), FakeExerciseRepository(emptyList()), sessions)
        val prepared = importer.prepare(
            csvRows(
                row("Upper", "1 Jun 2026, 08:05", "Bench Press", 70.0, 5),
                row("Upper", "2 Jun 2026, 08:05", "Bench Press", 72.5, 6),
            ),
            TimeZone.UTC,
        )

        assertIs<AppResult.Error>(importer.import(prepared))
        assertTrue(sessions.history.isEmpty())
        assertTrue(sessions.templates.isEmpty())
    }

    private fun csv(exerciseName: String): String =
        "\"title\",\"start_time\",\"end_time\",\"exercise_title\",\"set_index\",\"set_type\",\"weight_kg\",\"reps\"\n" +
            "\"Upper\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"$exerciseName\",0,normal,70,5"

    private fun durationCsv(exerciseName: String): String =
        "\"title\",\"start_time\",\"end_time\",\"exercise_title\",\"set_index\",\"set_type\",\"weight_kg\",\"reps\"," +
            "\"duration_seconds\"\n" +
            "\"Cardio\",\"1 Jun 2026, 08:05\",\"1 Jun 2026, 09:05\",\"$exerciseName\",0,normal,,99,45"

    private fun csvRows(vararg rows: String): String =
        "\"title\",\"start_time\",\"end_time\",\"exercise_title\",\"set_index\",\"set_type\",\"weight_kg\",\"reps\"\n" +
            rows.joinToString("\n")

    private fun row(title: String, start: String, exercise: String, weight: Double, reps: Int): String =
        "\"$title\",\"$start\",\"${start.replace("08:05", "09:05")}\",\"$exercise\",0,normal,$weight,$reps"
}

private class FakeExerciseRepository(private val exercises: List<Exercise>) : ExerciseRepository {
    override fun getAllExercises(): Flow<List<Exercise>> = flowOf(exercises)
    override suspend fun getExerciseById(id: String): AppResult<Exercise> =
        exercises.firstOrNull { it.id == id }?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.ExerciseError.NotFound)
    override suspend fun searchExercises(query: String): List<Exercise> = emptyList()
    override suspend fun createExercise(exercise: Exercise): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun updateExercise(exercise: Exercise): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun mergeExercises(sourceExerciseId: String, targetExerciseId: String): AppResult<Exercise> =
        AppResult.Error(DomainError.ExerciseError.NotFound)
    override suspend fun deleteExercise(exercise: Exercise): AppResult<Unit> = AppResult.Success(Unit)
}

private class FakeSessionRepository(
    private val failAggregateImport: Boolean = false,
    initialHistory: List<WorkoutSession> = emptyList(),
) : WorkoutSessionRepository {
    private val sessions = MutableStateFlow(initialHistory)
    private val importedTemplates = linkedMapOf<String, WorkoutTemplate>()
    val history: List<WorkoutSession> get() = sessions.value
    val templates: List<WorkoutTemplate> get() = importedTemplates.values.toList()
    var templateImportCalls: Int = 0
        private set

    fun simulateTemplateEdit() {
        val id = importedTemplates.keys.single()
        importedTemplates[id] = importedTemplates.getValue(id).copy(name = "User edited template")
    }

    override suspend fun importCompletedSessions(sessions: List<WorkoutSession>): AppResult<SessionImportResult> {
        val existing = this.sessions.value.mapTo(hashSetOf()) { it.sessionId }
        val newSessions = sessions.filterNot { it.sessionId in existing }
        this.sessions.value += newSessions
        return AppResult.Success(SessionImportResult(newSessions.size, sessions.size - newSessions.size))
    }

    override suspend fun importCompletedSessionsAndTemplates(
        sessions: List<WorkoutSession>,
        templates: List<WorkoutTemplate>,
    ): AppResult<SessionImportResult> {
        templateImportCalls++
        if (failAggregateImport) return AppResult.Error(DomainError.SessionError.ImportFailed)
        val sessionResult = importCompletedSessions(sessions)
        val newTemplates = templates.filterNot { it.id in importedTemplates }
        newTemplates.forEach { importedTemplates[it.id] = it }
        return when (sessionResult) {
            is AppResult.Success -> AppResult.Success(sessionResult.data.copy(importedTemplates = newTemplates.size))
            is AppResult.Error -> sessionResult
        }
    }

    override suspend fun getActiveSession(): WorkoutSession? = null
    override suspend fun getSessionById(sessionId: String): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override fun observeActiveSession(): Flow<WorkoutSession?> = flowOf(null)
    override fun observeHistory(filter: HistoryFilter): Flow<List<WorkoutSession>> = sessions
    override suspend fun startSession(
        templateId: String?,
        name: String,
        description: String?,
        startedAt: Instant?,
        planId: String?,
    ): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun logSet(sessionId: String, exerciseOrder: Int, set: RecordedSet): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun deleteSet(sessionId: String, exerciseOrder: Int, setOrder: Int): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun completeSession(sessionId: String, endedAt: Instant?): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun updateSession(session: WorkoutSession): AppResult<WorkoutSession> = AppResult.Success(session)
    override suspend fun deleteSession(sessionId: String): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun getLastSetsForExercise(exerciseId: String): List<RecordedSet> = emptyList()
    override suspend fun addExerciseToSession(sessionId: String, exerciseId: String, order: Int): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun swapExerciseInSession(sessionId: String, oldExerciseOrder: Int, newExerciseId: String): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun reorderExercises(sessionId: String, sessionExerciseIds: List<Long>): AppResult<Unit> = AppResult.Success(Unit)
    override suspend fun updateExerciseNotes(sessionId: String, exerciseOrder: Int, notes: String?): AppResult<WorkoutSession> = AppResult.Error(DomainError.SessionError.NotFound)
    override suspend fun getLastExerciseNotes(exerciseId: String): String? = null
}
