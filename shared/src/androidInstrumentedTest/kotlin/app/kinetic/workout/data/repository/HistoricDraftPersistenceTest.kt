package app.kinetic.workout.data.repository

import android.content.Context
import androidx.room.Room
import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.time.ClockProvider
import app.kinetic.workout.data.local.database.KineticDatabase
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.toWorkoutTemplate
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.seconds
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoricDraftPersistenceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var db: KineticDatabase? = null

    @Before fun setUp() { context.deleteDatabase(DB_NAME) }
    @After fun tearDown() { db?.close(); context.deleteDatabase(DB_NAME) }

    @Test fun reorderCatalogEditsAndNewExerciseStayUnwrittenUntilOneSaveAndSurviveReopen() = runBlocking {
        var database = openDatabase()
        val repository = repo(database)
        val bench = exercise("bench", "Bench")
        val squat = exercise("squat", "Squat")
        val first = (repository.importCompletedSessions(listOf(history("first", bench, squat), history("other", bench))) as AppResult.Success)
        assertEquals(2, first.data.importedWorkouts)
        val original = read(repository, "first")
        val other = read(repository, "other")
        val templateRepository = WorkoutTemplateRepositoryImpl(database.workoutTemplateDao(), database.exerciseDao())
        assertTrue(templateRepository.createTemplate(WorkoutTemplate("existing-template", "Existing template",
            exercises = listOf(ExerciseInTemplate(bench, order = 0)))) is AppResult.Success)
        val renamed = bench.copy(name = "Updated bench", weightUnitOverride = WeightUnit.LBS)
        val new = exercise("new", "New exercise")
        val edited = original.copy(name = "Edited workout", exercises = listOf(
            original.exercises[1].copy(order = 0),
            original.exercises[0].copy(order = 1, exercise = renamed),
            ExerciseInSession(sessionExerciseId = -1, exercise = new, order = 2, sets = listOf(RecordedSet(id = 1, reps = 3, weightKg = 30.0))),
            ExerciseInSession(sessionExerciseId = -2, exercise = new, order = 3, sets = listOf(RecordedSet(id = 1, reps = 4, weightKg = 35.0))),
        ))
        assertEquals(original, read(repository, "first"))
        assertEquals(other, read(repository, "other"))
        assertEquals(null, database.exerciseDao().getExerciseById("new"))
        assertTrue(repository.saveHistoricDraft(edited, mapOf("bench" to bench, "new" to null),
            mapOf("bench" to renamed, "new" to new)) is AppResult.Success)
        database.close()
        database = openDatabase()
        val reopened = repo(database)
        val saved = read(reopened, "first")
        assertEquals("Edited workout", saved.name)
        assertEquals(listOf("squat", "bench", "new", "new"), saved.exercises.map { it.exercise.id })
        assertEquals(listOf(0, 1, 2, 3), saved.exercises.map { it.order })
        assertEquals(4, saved.exercises.map { it.sessionExerciseId }.toSet().size)
        assertTrue(saved.exercises.all { it.sessionExerciseId > 0 })
        assertEquals(original.exercises.map { it.sessionExerciseId }.reversed(), saved.exercises.take(2).map { it.sessionExerciseId })
        assertEquals(listOf(3, 4), saved.exercises.takeLast(2).map { it.sets.single().reps })
        assertEquals(renamed, database.exerciseDao().getExerciseById("bench")!!.toDomain())
        val otherNow = read(reopened, "other")
        assertEquals(other.copy(exercises = other.exercises.map { it.copy(exercise = renamed) }),
            otherNow.copy(version = other.version))
        assertNotEquals(other.version, otherNow.version)
        assertTrue(saved.version > original.version)
        val referencedTemplate = (WorkoutTemplateRepositoryImpl(database.workoutTemplateDao(), database.exerciseDao())
            .getTemplateById("existing-template") as AppResult.Success).data
        assertEquals(renamed, referencedTemplate.exercises.single().exercise)
        val savedAgain = (reopened.saveHistoricDraft(saved.copy(notes = "Repeated save"), emptyMap()) as AppResult.Success).data
        assertEquals(saved.version + 1, savedAgain.version)
        assertEquals(savedAgain, read(reopened, "first"))
    }

    @Test fun staleSessionOrCatalogConflictRejectsAllDraftChanges() = runBlocking {
        val database = openDatabase()
        val repository = repo(database)
        val bench = exercise("bench", "Bench")
        assertEquals(1, (repository.importCompletedSessions(listOf(history("first", bench))) as AppResult.Success).data.importedWorkouts)
        val baseline = read(repository, "first")
        val renamed = bench.copy(name = "Changed")
        assertTrue(repository.updateSession(baseline.copy(notes = "Other writer")) is AppResult.Success)
        val stale = repository.saveHistoricDraft(baseline.copy(name = "Stale"), mapOf("bench" to bench), mapOf("bench" to renamed))
        assertEquals(AppResult.Error(DomainError.SessionError.VersionConflict), stale)
        assertEquals(bench.name, database.exerciseDao().getExerciseById("bench")!!.name)
        val fresh = read(repository, "first")
        // Catalog conflict with a fresh session snapshot is still checked in the same transaction.
        assertEquals(AppResult.Error(DomainError.SessionError.VersionConflict),
            repository.saveHistoricDraft(fresh.copy(name = "Stale catalog"),
                mapOf("bench" to bench.copy(name = "Incorrect baseline")), mapOf("bench" to renamed)))
        assertEquals(fresh, read(repository, "first"))
    }

    @Test fun newHistoricDraftCreatesCatalogAndSessionTogetherOrNeitherOnIdCollision() = runBlocking {
        val database = openDatabase()
        val repository = repo(database)
        val existing = exercise("bench", "Bench")
        val original = history("existing", existing)
        assertEquals(1, (repository.importCompletedSessions(listOf(original)) as AppResult.Success).data.importedWorkouts)
        val new = exercise("new", "New exercise")
        val newHistory = history("new-session", new, new).let { session -> session.copy(
            exercises = session.exercises.mapIndexed { index, occurrence -> occurrence.copy(sessionExerciseId = -1L - index) },
        ) }
        assertEquals(AppResult.Error(DomainError.SessionError.VersionConflict),
            repository.saveHistoricDraft(newHistory.copy(sessionId = "existing"),
                mapOf("new" to null), mapOf("new" to new), isNew = true))
        assertEquals(null, database.exerciseDao().getExerciseById("new"))
        assertTrue(repository.saveHistoricDraft(newHistory,
            mapOf("new" to null), mapOf("new" to new), isNew = true) is AppResult.Success)
        val saved = read(repository, "new-session")
        assertEquals(listOf("New exercise", "New exercise"), saved.exercises.map { it.exercise.name })
        assertEquals(2, saved.exercises.map { it.sessionExerciseId }.toSet().size)
        assertTrue(saved.exercises.all { it.sessionExerciseId > 0 })
        assertEquals(original.name, read(repository, "existing").name)
    }

    @Test fun failedSessionReplacementRollsBackNewAndEditedCatalogAndAllSessionVersions() = runBlocking {
        val database = openDatabase()
        val repository = repo(database)
        val bench = exercise("bench", "Bench")
        assertEquals(2, (repository.importCompletedSessions(listOf(history("first", bench), history("other", bench))) as AppResult.Success).data.importedWorkouts)
        val first = read(repository, "first")
        val other = read(repository, "other")
        database.useWriterConnection { connection -> connection.immediateTransaction {
            usePrepared("CREATE TRIGGER fail_history_replace BEFORE INSERT ON session_exercises " +
                "WHEN NEW.session_id = 'first' BEGIN SELECT RAISE(ABORT, 'forced failure'); END") { it.step() }
        } }
        val result = repository.saveHistoricDraft(first.copy(name = "Unsaved"),
            mapOf("bench" to bench, "new" to null),
            mapOf("bench" to bench.copy(name = "Unsaved bench"), "new" to exercise("new", "New")))
        assertEquals(AppResult.Error(DomainError.StorageError), result)
        assertEquals(first, read(repository, "first"))
        assertEquals(other, read(repository, "other"))
        assertEquals(bench.name, database.exerciseDao().getExerciseById("bench")!!.name)
        assertEquals(null, database.exerciseDao().getExerciseById("new"))
    }

    @Test fun explicitTemplateSurvivesDiscardWithoutSavingWorkoutOrCatalogDrafts() = runBlocking {
        var database = openDatabase()
        val repository = repo(database)
        val bench = exercise("bench", "Bench")
        val squat = exercise("squat", "Squat")
        assertTrue(repository.importCompletedSessions(listOf(history("first", bench, squat))) is AppResult.Success)
        val original = read(repository, "first")
        val draft = original.copy(name = "Unsaved workout", notes = "Template notes", exercises = listOf(
            original.exercises[1].copy(order = 0),
            original.exercises[0].copy(order = 1, exercise = bench.copy(name = "Unsaved catalog name")),
        ))
        val templates = WorkoutTemplateRepositoryImpl(database.workoutTemplateDao(), database.exerciseDao())
        assertTrue(templates.createTemplate(draft.toWorkoutTemplate(name = "Explicit template", id = "explicit-template")) is AppResult.Success)
        // Discard makes no workout/catalog write and must not delete the independently saved template.
        database.close()
        database = openDatabase()
        assertEquals(original, read(repo(database), "first"))
        assertEquals(bench, database.exerciseDao().getExerciseById(bench.id)!!.toDomain())
        val template = (WorkoutTemplateRepositoryImpl(database.workoutTemplateDao(), database.exerciseDao())
            .getTemplateById("explicit-template") as AppResult.Success).data
        assertEquals("Explicit template", template.name)
        assertEquals("Template notes", template.notes)
        assertEquals(listOf("squat", "bench"), template.exercises.map { it.exercise.id })
        assertEquals(listOf(8, 8), template.exercises.map { it.setTargets.single().targetReps })
    }

    @Test fun templateWithNewDependenciesSurvivesDiscardAndAllowsLaterWorkoutSaveWithoutCatalogRewrite() = runBlocking {
        var database = openDatabase()
        val sessions = repo(database)
        val bench = exercise("bench", "Bench")
        assertTrue(sessions.importCompletedSessions(listOf(history("first", bench))) is AppResult.Success)
        val original = read(sessions, "first")
        val new = exercise("new", "New exercise")
        val otherNew = exercise("other-new", "Other new exercise")
        val draft = original.copy(name = "Unsaved workout", notes = "Template notes", exercises = listOf(
            original.exercises.single().copy(exercise = bench.copy(name = "Unsaved catalog edit")),
            ExerciseInSession(sessionExerciseId = -1, exercise = new, order = 1, sets = listOf(RecordedSet(id = 1, reps = 3, weightKg = 30.0))),
            ExerciseInSession(sessionExerciseId = -2, exercise = otherNew, order = 2),
        ))
        val templates = WorkoutTemplateRepositoryImpl(database.workoutTemplateDao(), database.exerciseDao())
        val template = draft.toWorkoutTemplate(name = "Independent template", id = "independent-template")
        val dependencies = mapOf(new.id to new, otherNew.id to otherNew)
        assertTrue(templates.createTemplateWithNewExercises(template, dependencies) is AppResult.Success)
        // Discard only drops the workout draft: the explicitly saved template/dependencies remain.
        assertEquals(original, read(sessions, "first"))
        assertEquals(bench, database.exerciseDao().getExerciseById(bench.id)!!.toDomain())
        database.close()
        database = openDatabase()
        val reopened = repo(database)
        val savedTemplate = (WorkoutTemplateRepositoryImpl(database.workoutTemplateDao(), database.exerciseDao())
            .getTemplateById(template.id) as AppResult.Success).data
        assertEquals(listOf(bench, new, otherNew), savedTemplate.exercises.map { it.exercise })
        assertEquals("Template notes", savedTemplate.notes)
        assertEquals(original, read(reopened, "first"))
        assertEquals(new, database.exerciseDao().getExerciseById(new.id)!!.toDomain())
        assertEquals(otherNew, database.exerciseDao().getExerciseById(otherNew.id)!!.toDomain())
        // A concurrent change to an independently saved dependency must not be overwritten by workout Save.
        database.exerciseDao().insertExercise(new.copy(name = "Other writer").toEntity())
        assertEquals(original, read(reopened, "first"))
        assertEquals(AppResult.Error(DomainError.SessionError.VersionConflict),
            reopened.saveHistoricDraft(draft, dependencies, emptyMap()))
        assertEquals(original, read(reopened, "first"))
        assertEquals("Other writer", database.exerciseDao().getExerciseById(new.id)!!.name)
        database.exerciseDao().insertExercise(new.toEntity())
        // A later explicit workout Save uses the persisted dependencies as read-only conflict baselines.
        val saved = (reopened.saveHistoricDraft(draft.copy(exercises = draft.exercises.map {
            if (it.exercise.id == bench.id) it.copy(exercise = bench) else it
        }), dependencies, emptyMap()) as AppResult.Success).data
        assertEquals(original.version + 1, saved.version)
        assertEquals(new, saved.exercises[1].exercise)
    }

    @Test fun failedTemplateGraphInsertRollsBackEveryNewDependencyAndPreservesWorkoutAndCatalog() = runBlocking {
        val database = openDatabase()
        val sessions = repo(database)
        val bench = exercise("bench", "Bench")
        assertTrue(sessions.importCompletedSessions(listOf(history("first", bench))) is AppResult.Success)
        val original = read(sessions, "first")
        val new = exercise("new", "New exercise")
        val otherNew = exercise("other-new", "Other new exercise")
        val template = history("draft", bench.copy(name = "Unsaved catalog edit"), new, otherNew)
            .toWorkoutTemplate(name = "Failed template", id = "failed-template")
        database.useWriterConnection { connection -> connection.immediateTransaction {
            usePrepared("CREATE TRIGGER fail_new_template BEFORE INSERT ON template_set_targets " +
                "WHEN NEW.template_id = 'failed-template' BEGIN SELECT RAISE(ABORT, 'forced failure'); END") { it.step() }
        } }
        val templates = WorkoutTemplateRepositoryImpl(database.workoutTemplateDao(), database.exerciseDao())
        assertEquals(AppResult.Error(DomainError.StorageError), templates.createTemplateWithNewExercises(template,
            mapOf(new.id to new, otherNew.id to otherNew)))
        assertEquals(null, database.exerciseDao().getExerciseById(new.id))
        assertEquals(null, database.exerciseDao().getExerciseById(otherNew.id))
        assertEquals(null, database.workoutTemplateDao().getTemplateById(template.id))
        assertTrue(database.workoutTemplateDao().getExercisesForTemplate(template.id).isEmpty())
        assertTrue(database.workoutTemplateDao().getSetTargetsForTemplate(template.id).isEmpty())
        assertEquals(original, read(sessions, "first"))
        assertEquals(bench, database.exerciseDao().getExerciseById(bench.id)!!.toDomain())
        database.close()
        val reopened = openDatabase()
        assertEquals(null, reopened.exerciseDao().getExerciseById(new.id))
        assertEquals(null, reopened.exerciseDao().getExerciseById(otherNew.id))
        assertEquals(null, reopened.workoutTemplateDao().getTemplateById(template.id))
        assertEquals(original, read(repo(reopened), "first"))
    }

    @Test fun newDependencyConflictOrUnrelatedDependencyRejectsTemplateWithoutOverwritingCatalog() = runBlocking {
        val database = openDatabase()
        val sessions = repo(database)
        val bench = exercise("bench", "Bench")
        assertTrue(sessions.importCompletedSessions(listOf(history("first", bench))) is AppResult.Success)
        val original = read(sessions, "first")
        val colliding = bench.copy(name = "Must not overwrite")
        val new = exercise("new", "New exercise")
        val template = history("draft", colliding, new).toWorkoutTemplate(name = "Conflict", id = "conflict-template")
        val templates = WorkoutTemplateRepositoryImpl(database.workoutTemplateDao(), database.exerciseDao())
        assertEquals(AppResult.Error(DomainError.TemplateError.ExerciseConflict),
            templates.createTemplateWithNewExercises(template, mapOf(colliding.id to colliding, new.id to new)))
        assertEquals(original, read(sessions, "first"))
        assertEquals(bench, database.exerciseDao().getExerciseById(bench.id)!!.toDomain())
        assertEquals(null, database.exerciseDao().getExerciseById(new.id))
        assertEquals(null, database.workoutTemplateDao().getTemplateById(template.id))
        val unrelated = exercise("unrelated", "Unrelated")
        assertEquals(AppResult.Error(DomainError.TemplateError.ExerciseConflict),
            templates.createTemplateWithNewExercises(template, mapOf(new.id to new, unrelated.id to unrelated)))
        assertEquals(null, database.exerciseDao().getExerciseById(unrelated.id))
    }

    @Test fun newWorkoutCatalogConflictPreservesConcurrentDefinitionAndRejectsAllNewRows() = runBlocking {
        val database = openDatabase()
        val repository = repo(database)
        val baseline = exercise("bench", "Original")
        database.exerciseDao().insertExercise(baseline.toEntity())
        val new = exercise("new", "New")
        val draft = history("new-session", baseline.copy(weightUnitOverride = WeightUnit.LBS), new)
        val concurrent = baseline.copy(name = "Concurrent edit")
        database.exerciseDao().insertExercise(concurrent.toEntity())

        assertEquals(AppResult.Error(DomainError.SessionError.VersionConflict),
            repository.saveHistoricDraft(draft, mapOf(baseline.id to baseline, new.id to null),
                mapOf(baseline.id to draft.exercises.first().exercise, new.id to new), isNew = true))
        assertEquals(concurrent, database.exerciseDao().getExerciseById(baseline.id)!!.toDomain())
        assertEquals(null, database.exerciseDao().getExerciseById(new.id))
        assertEquals(null, database.workoutSessionDao().getSessionById(draft.sessionId))
        assertEquals(null, database.sessionSummaryDao().getSummaryBySessionId(draft.sessionId))
        database.close()
        val reopened = openDatabase()
        assertEquals(concurrent, reopened.exerciseDao().getExerciseById(baseline.id)!!.toDomain())
        assertEquals(null, reopened.exerciseDao().getExerciseById(new.id))
        assertEquals(null, reopened.workoutSessionDao().getSessionById(draft.sessionId))
    }

    @Test fun subMillisecondBaselineForTemplateSavedDependencyDoesNotBlockWorkoutSave() = runBlocking {
        val database = openDatabase()
        val sessions = repo(database)
        assertTrue(sessions.importCompletedSessions(listOf(history("first", exercise("bench", "Bench")))) is AppResult.Success)
        val original = read(sessions, "first")
        // Clocks finer than Room's millisecond column (API 34+, iOS) stamp newly created definitions.
        val created = NOW + 123.microseconds
        val new = Exercise("new", "New exercise", createdAt = created, updatedAt = created)
        val draft = original.copy(exercises = original.exercises + ExerciseInSession(sessionExerciseId = -1, exercise = new,
            order = 1, sets = listOf(RecordedSet(id = 1, reps = 3, weightKg = 30.0))))
        val templates = WorkoutTemplateRepositoryImpl(database.workoutTemplateDao(), database.exerciseDao())
        assertTrue(templates.createTemplateWithNewExercises(draft.toWorkoutTemplate(name = "Template", id = "template"),
            mapOf(new.id to new)) is AppResult.Success)
        // The editor keeps the in-memory definition as the baseline after the template save.
        val saved = (sessions.saveHistoricDraft(draft, mapOf(new.id to new), emptyMap()) as AppResult.Success).data
        assertEquals(original.version + 1, saved.version)
        assertEquals(listOf("bench", "new"), saved.exercises.map { it.exercise.id })
        assertEquals(new.copy(createdAt = NOW, updatedAt = NOW), saved.exercises[1].exercise)
    }

    @Test fun trackingChangeIsRejectedOnlyWhenOtherWorkoutsLogTheExercise() = runBlocking {
        val database = openDatabase()
        val repository = repo(database)
        val bench = exercise("bench", "Bench")
        val plank = exercise("plank", "Plank")
        assertEquals(2, (repository.importCompletedSessions(listOf(history("first", bench, plank), history("other", bench)))
            as AppResult.Success).data.importedWorkouts)
        val first = read(repository, "first")
        val timedBench = bench.copy(trackingType = ExerciseTrackingType.DURATION)
        val timedSets = listOf(RecordedSet(id = 1, reps = 1, weightKg = null, duration = 30.seconds))
        val draft = first.copy(exercises = first.exercises.map { it.copy(exercise = timedBench, sets = timedSets) })
        assertEquals(AppResult.Error(DomainError.ExerciseError.IncompatibleTrackingType),
            repository.saveHistoricDraft(draft, mapOf("bench" to bench), mapOf("bench" to timedBench)))
        assertEquals(bench, database.exerciseDao().getExerciseById("bench")!!.toDomain())
        assertEquals(first, read(repository, "first"))
        // Sets only in the edited workout are validated by the draft itself, so the change saves.
        val timedPlank = plank.copy(trackingType = ExerciseTrackingType.DURATION)
        val plankDraft = first.copy(exercises = first.exercises.map { occurrence ->
            if (occurrence.exercise.id == "plank") occurrence.copy(exercise = timedPlank, sets = timedSets) else occurrence
        })
        assertTrue(repository.saveHistoricDraft(plankDraft, mapOf("plank" to plank), mapOf("plank" to timedPlank)) is AppResult.Success)
        assertEquals(timedPlank, database.exerciseDao().getExerciseById("plank")!!.toDomain())
    }

    // Room stores catalog timestamps in milliseconds; fixtures compared with stored rows use the same precision.
    private fun exercise(id: String, name: String) = Exercise(id, name, createdAt = NOW, updatedAt = NOW)
    private fun history(id: String, vararg exercises: Exercise) = WorkoutSession(
        sessionId = id, name = id, startedAt = NOW, endedAt = NOW + 60.seconds,
        status = SessionStatus.COMPLETED,
        exercises = exercises.mapIndexed { index, exercise -> ExerciseInSession(
            exercise = exercise, order = index,
            sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 50.0)),
        ) },
    )
    private suspend fun read(repository: app.kinetic.workout.domain.repository.WorkoutSessionRepository, id: String) =
        (repository.getSessionById(id) as AppResult.Success).data
    private fun openDatabase() = Room.databaseBuilder<KineticDatabase>(context, DB_NAME)
        .setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build().also { db = it }
    private fun repo(database: KineticDatabase) = WorkoutSessionRepositoryImpl(
        database.workoutSessionDao(), database.exerciseDao(), database.workoutTemplateDao(),
        object : ClockProvider { override fun now() = NOW },
    )
    private companion object {
        const val DB_NAME = "kinetic_historic_draft.db"
        val NOW = Instant.parse("2026-10-03T08:00:00Z")
    }
}
