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
import app.kinetic.workout.data.local.dao.WorkoutSessionDao
import app.kinetic.workout.data.local.dao.SessionReplacementGraph
import app.kinetic.workout.data.local.entity.PlanDayEntity
import app.kinetic.workout.data.local.entity.WorkoutPlanEntity
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SessionStatus
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.usecase.session.resolveSetLoad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.cancelAndJoin
import kotlinx.datetime.Instant
import kotlin.time.Duration.Companion.seconds
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ActiveExercisePersistenceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var database: KineticDatabase? = null

    @Before
    fun setUp() { context.deleteDatabase(DATABASE_NAME) }

    @After
    fun tearDown() {
        database?.close()
        context.deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun ordinaryBodyweightLogsZeroOrRecordedLoadAndDoesNotRecalculateOnRelogOrReopen() = runBlocking {
        val db = openDatabase()
        val repo = repository(db)
        val exercise = Exercise("plain", "Plain", equipment = setOf(app.kinetic.workout.domain.model.Equipment.BODYWEIGHT))
        db.exerciseDao().insertExercise(exercise.toEntity())
        val session = (repo.startSession(name = "Body") as AppResult.Success).data
        repo.addExerciseToSession(session.sessionId, exercise.id, 0)
        val entry = RecordedSet(id = 1, reps = 8, weightKg = 0.0)
        val absent = (repo.resolveSetLoad(exercise, entry, null) as AppResult.Success).data
        assertEquals(0.0, absent.weightKg)
        assertEquals(0.0, absent.bodyweightKg)
        assertTrue(repo.logSet(session.sessionId, 0, absent) is AppResult.Success)
        db.bodyweightEntryDao().insertEntry(app.kinetic.workout.data.local.entity.BodyweightEntryEntity("body", NOW, 80.0, null))
        val measured = (repo.resolveSetLoad(exercise, entry.copy(id = 2), null) as AppResult.Success).data
        assertEquals(80.0, measured.weightKg)
        assertEquals(80.0, measured.bodyweightKg)
        assertTrue(repo.logSet(session.sessionId, 0, measured) is AppResult.Success)
        val relogged = (repo.resolveSetLoad(exercise, entry.copy(reps = 10), absent) as AppResult.Success).data
        assertEquals(0.0, relogged.weightKg)
        assertTrue(repo.logSet(session.sessionId, 0, relogged) is AppResult.Success)
        db.close()
        val reopened = openDatabase()
        val saved = (repository(reopened).getSessionById(session.sessionId) as AppResult.Success).data
        assertEquals(listOf(0.0, 80.0), saved.exercises.single().sets.map { it.weightKg })
        assertEquals(listOf(0.0, 80.0), saved.exercises.single().sets.map { it.bodyweightKg })
    }

    @Test
    @Suppress("LongMethod") // Real recorded-source merge, bodyweight snapshots and full durable/export flow.
    fun bodyweightSnapshotsUseLatestRecordedSourceAndSurviveRelogEditReopenAndCsvBackup() = runBlocking {
        val db = openDatabase()
        val repo = repository(db)
        assertEquals(AppResult.Success(0.0), repo.getLatestBodyweightKg())
        db.measurementDao().insertDefinitions(app.kinetic.workout.data.measurement.BuiltInMeasurements.definitions)
        UserRepositoryImpl(db.userDao(), object : ClockProvider { override fun now() = NOW }).getUser()
        db.userDao().upsertUser(db.userDao().getUser()!!.copy(bodyWeightKg = 99.0))
        assertEquals(AppResult.Success(0.0), repo.getLatestBodyweightKg())
        db.bodyweightEntryDao().insertEntry(app.kinetic.workout.data.local.entity.BodyweightEntryEntity("shared", NOW, 80.0, null, null))
        db.measurementDao().insertCheckIn(app.kinetic.workout.data.local.entity.MeasurementCheckInEntity("shared", NOW, weightKg = 81.0))
        assertEquals(AppResult.Success(81.0), repo.getLatestBodyweightKg())
        db.bodyweightEntryDao().insertEntry(app.kinetic.workout.data.local.entity.BodyweightEntryEntity("new", NOW + 1.seconds, 82.0, null, null))
        assertEquals(AppResult.Success(82.0), repo.getLatestBodyweightKg())
        val exercise = Exercise("builtin-weighted-pull-up", "Weighted", equipment = setOf(app.kinetic.workout.domain.model.Equipment.BODYWEIGHT))
        db.exerciseDao().insertExercise(exercise.toEntity())
        val session = (repo.startSession(name = "Body") as AppResult.Success).data
        repo.addExerciseToSession(session.sessionId, exercise.id, 0)
        val entry = RecordedSet(id = 1, reps = 8, weightKg = 20.0)
        val performed = (repo.resolveSetLoad(exercise, entry, null) as AppResult.Success).data
        assertEquals(102.0, performed.weightKg)
        assertEquals(82.0, performed.bodyweightKg)
        assertTrue(repo.logSet(session.sessionId, 0, performed) is AppResult.Success)
        db.measurementDao().insertCheckIn(app.kinetic.workout.data.local.entity.MeasurementCheckInEntity("later", NOW + 2.seconds, weightKg = 90.0))
        val relog = (repo.resolveSetLoad(exercise, entry.copy(reps = 10), performed) as AppResult.Success).data
        assertEquals(102.0, relog.weightKg)
        assertEquals(82.0, relog.bodyweightKg)
        assertTrue(repo.logSet(session.sessionId, 0, relog) is AppResult.Success)
        val completed = (repo.completeSession(session.sessionId, NOW + 60.seconds) as AppResult.Success).data
        db.close()
        val reopened = openDatabase()
        val reader = repository(reopened)
        val saved = (reader.getSessionById(session.sessionId) as AppResult.Success).data
        assertEquals(relog, saved.exercises.single().sets.single())
        val edited = (reader.resolveSetLoad(exercise, entry.copy(weightKg = 25.0), relog) as AppResult.Success).data
        assertEquals(107.0, edited.weightKg)
        assertEquals(82.0, edited.bodyweightKg)
        assertTrue(reader.updateSession(saved.copy(exercises = listOf(saved.exercises.single().copy(sets = listOf(edited))))) is AppResult.Success)
        val csv = app.kinetic.workout.data.importer.HevyCsvExporter().export(listOf(completed), kotlinx.datetime.TimeZone.UTC)
        val parsed = app.kinetic.workout.data.importer.HevyCsvParser().parse(csv, kotlinx.datetime.TimeZone.UTC).workouts.single().exercises.single().sets.single()
        assertEquals(102.0, parsed.weightKg)
        assertEquals(82.0, parsed.bodyweightKg)
        val data = AppDataRepositoryImpl(reopened, reopened.appDataDao(), reopened.exerciseDao(),
            reopened.workoutTemplateDao(), reopened.workoutPlanDao(), reopened.userDao(), object : ClockProvider { override fun now() = NOW })
        val exported = data.exportBackup()
        assertTrue("Valid measurement graph must export: $exported", exported is AppResult.Success)
        val backup = (exported as AppResult.Success).data
        val decoded = app.kinetic.workout.data.backup.KineticBackupCodec.decode(backup) as app.kinetic.workout.data.backup.KineticBackupDecodeResult.Success
        assertEquals(82.0, decoded.backup.recordedSets.single().bodyweightKg)
    }

    @Test
    fun zeroPlannedAndRecordedLoadsSurviveCompletionEditReopenAndExport() = runBlocking {
        val db = openDatabase()
        val exercise = Exercise("zero-load", "Zero load")
        db.exerciseDao().insertExercise(exercise.toEntity())
        val templates = WorkoutTemplateRepositoryImpl(db.workoutTemplateDao(), db.exerciseDao())
        val template = WorkoutTemplate("zero-template", "Zero", exercises = listOf(ExerciseInTemplate(exercise, 0, targetWeightKg = 0.0)))
        assertTrue(templates.createTemplate(template) is AppResult.Success)
        for (load in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertTrue(templates.updateTemplate(template.copy(exercises = listOf(template.exercises.single().copy(targetWeightKg = load)))) is AppResult.Error)
        }
        val repo = repository(db)
        val session = (repo.startSession(templateId = template.id, name = "Zero") as AppResult.Success).data
        assertEquals(0.0, session.exercises.single().targetWeightKg)
        val zero = RecordedSet(id = 1, reps = 8, weightKg = 0.0, rpe = 8.0)
        assertTrue(repo.logSet(session.sessionId, 0, zero) is AppResult.Success)
        val completed = (repo.completeSession(session.sessionId, NOW + 60.seconds) as AppResult.Success).data
        val edited = zero.copy(reps = 10, rpe = 8.5)
        assertTrue(repo.updateSession(completed.copy(exercises = listOf(completed.exercises.single().copy(sets = listOf(edited))))) is AppResult.Success)
        db.close()
        val reopened = openDatabase()
        val persisted = (repository(reopened).getSessionById(session.sessionId) as AppResult.Success).data
        assertEquals(edited, persisted.exercises.single().sets.single())
        val savedTemplate = (WorkoutTemplateRepositoryImpl(reopened.workoutTemplateDao(), reopened.exerciseDao()).getTemplateById(template.id) as AppResult.Success).data
        assertEquals(0.0, savedTemplate.exercises.single().targetWeightKg)
        val csv = app.kinetic.workout.data.importer.HevyCsvExporter().export(listOf(persisted), kotlinx.datetime.TimeZone.UTC)
        val parsed = app.kinetic.workout.data.importer.HevyCsvParser().parse(csv, kotlinx.datetime.TimeZone.UTC)
        assertEquals(0.0, parsed.workouts.single().exercises.single().sets.single().weightKg)
    }

    @Test
    fun durationValidationSurvivesRealPersistenceAndCsvExport() = runBlocking {
        val db = openDatabase()
        val timed = Exercise("timed", "Timed", trackingType = app.kinetic.workout.domain.model.ExerciseTrackingType.DURATION)
        db.exerciseDao().insertExercise(timed.toEntity())
        val repo = repository(db)
        val session = (repo.startSession(name = "Timed workout") as AppResult.Success).data
        val added = (repo.addExerciseToSession(session.sessionId, timed.id, 0) as AppResult.Success).data
        val valid = RecordedSet(id = 1, reps = 1, weightKg = null, duration = 1.seconds, rpe = 10.0, distanceMeters = 0.0)
        val subsecond = valid.copy(duration = kotlin.time.Duration.parse("999ms"))
        assertEquals(AppResult.Error(DomainError.SessionError.InvalidDuration), repo.logSet(session.sessionId, 0, subsecond))
        assertEquals(added, repo.getActiveSession())
        assertTrue(repo.logSet(session.sessionId, 0, valid) is AppResult.Success)
        assertTrue(repo.completeSession(session.sessionId, NOW + 60.seconds) is AppResult.Success)
        db.close()
        val reopened = repository(openDatabase())
        val persisted = (reopened.getSessionById(session.sessionId) as AppResult.Success).data
        assertEquals(valid, persisted.exercises.single().sets.single())
        val csv = app.kinetic.workout.data.importer.HevyCsvExporter().export(listOf(persisted), kotlinx.datetime.TimeZone.UTC)
        val parsed = app.kinetic.workout.data.importer.HevyCsvParser().parse(csv, kotlinx.datetime.TimeZone.UTC)
        assertEquals(1.seconds, parsed.workouts.single().exercises.single().sets.single().duration)
    }

    @Test
    fun validationContractPersistsReopensAndExportsNewAndLegacyRecords() = runBlocking {
        val db = openDatabase()
        val repo = repository(db)
        val session = seedAndStart(repo)
        val valid = RecordedSet(id = 1, reps = 8, weightKg = 60.0, rpe = 10.0, distanceMeters = 0.0, restTaken = 0.seconds)
        for (invalid in listOf(valid.copy(rpe = Double.NaN), valid.copy(rpe = 10.1), valid.copy(distanceMeters = -1.0), valid.copy(weightKg = Double.MAX_VALUE))) {
            assertTrue(repo.logSet(session.sessionId, 0, invalid) is AppResult.Error)
            assertEquals(session, repo.getActiveSession())
        }
        assertTrue(repo.logSet(session.sessionId, 0, valid) is AppResult.Success)
        val completed = (repo.completeSession(session.sessionId, NOW + 60.seconds) as AppResult.Success).data
        val legacySets = listOf(RecordedSet(id = 1, reps = 8, weightKg = null),
            RecordedSet(id = 2, reps = 0, weightKg = -20.0, rpe = 11.0, distanceMeters = -1.0))
        val legacy = WorkoutSession(sessionId = "legacy", name = "Legacy", startedAt = NOW, endedAt = NOW,
            status = SessionStatus.COMPLETED, exercises = listOf(ExerciseInSession(exercise = Exercise("bench", "Bench"), order = 0, sets = legacySets)))
        assertTrue(repo.importCompletedSessions(listOf(legacy)) is AppResult.Success)
        db.close()
        val reopened = openDatabase()
        val reader = repository(reopened)
        val saved = (reader.getSessionById(completed.sessionId) as AppResult.Success).data
        assertEquals(completed, saved)
        assertEquals(valid, saved.exercises.first().sets.single())
        val old = (reader.getSessionById("legacy") as AppResult.Success).data
        assertEquals(legacySets, old.exercises.single().sets)
        val csv = app.kinetic.workout.data.importer.HevyCsvExporter().export(listOf(saved, old), kotlinx.datetime.TimeZone.UTC)
        assertTrue(csv.contains("\"11.0\""))
        UserRepositoryImpl(reopened.userDao(), object : ClockProvider { override fun now() = NOW }).getUser()
        val backupRepo = AppDataRepositoryImpl(reopened, reopened.appDataDao(), reopened.exerciseDao(),
            reopened.workoutTemplateDao(), reopened.workoutPlanDao(), reopened.userDao(), object : ClockProvider { override fun now() = NOW })
        val backup = (backupRepo.exportBackup() as AppResult.Success).data
        val decoded = app.kinetic.workout.data.backup.KineticBackupCodec.decode(backup)
        assertTrue(decoded is app.kinetic.workout.data.backup.KineticBackupDecodeResult.Success)
        val graph = reader.getSessionById("legacy")
        assertEquals(AppResult.Success(old), graph)
    }

    @Test
    fun productionDiSuppliesLoggersAndStorageFailuresAreNotConflicts() = runBlocking {
        val db = openDatabase()
        val messages = mutableListOf<String>()
        val logger = object : app.kinetic.workout.core.logging.Logger {
            override fun d(tag: String, message: String) = Unit
            override fun i(tag: String, message: String) = Unit
            override fun w(tag: String, message: String, throwable: Throwable?) = e(tag, message, throwable)
            override fun e(tag: String, message: String, throwable: Throwable?) {
                assertNull(throwable)
                messages += message
            }
        }
        val koinApp = org.koin.dsl.koinApplication {
            modules(app.kinetic.workout.di.dataModule, org.koin.dsl.module {
                single<KineticDatabase> { db }
                single<app.kinetic.workout.core.logging.Logger> { logger }
            })
        }
        try {
            db.useWriterConnection { connection -> connection.immediateTransaction {
                for (table in listOf("exercises", "workout_templates", "workout_plans", "users")) {
                    usePrepared("CREATE TRIGGER reject_$table BEFORE INSERT ON $table BEGIN SELECT RAISE(ABORT, 'private note/photo content'); END") { it.step() }
                }
            } }
            val koin = koinApp.koin
            assertEquals(AppResult.Error(DomainError.StorageError), koin.get<app.kinetic.workout.domain.repository.ExerciseRepository>().createExercise(Exercise("id", "Exercise")))
            assertEquals(AppResult.Error(DomainError.StorageError), koin.get<app.kinetic.workout.domain.repository.WorkoutTemplateRepository>().createTemplate(WorkoutTemplate("id", "Template")))
            val plans = koin.get<app.kinetic.workout.domain.repository.WorkoutPlanRepository>()
            assertEquals(AppResult.Error(DomainError.StorageError), plans.createPlan(app.kinetic.workout.domain.model.WorkoutPlan("id", "Plan")))
            assertEquals(AppResult.Error(DomainError.StorageError), koin.get<app.kinetic.workout.domain.repository.UserRepository>().updateProfile("Valid", null))
            koin.get<app.kinetic.workout.domain.repository.WorkoutSessionRepository>()
            koin.get<app.kinetic.workout.domain.repository.AppDataRepository>()
            koin.get<app.kinetic.workout.domain.repository.MeasurementRepository>()
            koin.get<app.kinetic.workout.domain.repository.BodyweightEntryRepository>()
            koin.get<app.kinetic.workout.domain.repository.PlanTransferRepository>()
            assertEquals(4, messages.size)
            assertTrue(messages.none { it.contains("private") })
        } finally { koinApp.close() }
    }

    @Test
    @Suppress("LongMethod")
    fun everyGraphMutationRejectsPreviouslyReadSnapshotsAcrossIndependentRepositories() = runBlocking {
        val db = openDatabase()
        val reader = repository(db)
        val writer = repository(db) // Deliberately independent mutexes.
        seedAndStart(reader)
        val mutations: List<Pair<String, suspend (WorkoutSession) -> Unit>> = listOf(
            "log" to { s -> assertTrue(writer.logSet(s.sessionId, 0, RecordedSet(id = 1, reps = 8, weightKg = 60.0)) is AppResult.Success) },
            "delete set" to { s -> assertTrue(writer.deleteSet(s.sessionId, 0, 1) is AppResult.Success) },
            "add" to { s -> assertTrue(writer.addExerciseToSession(s.sessionId, "bench", 2) is AppResult.Success) },
            "swap" to { s -> assertTrue(writer.swapExerciseInSession(s.sessionId, 0, "bench") is AppResult.Success) },
            "reorder" to { s -> assertTrue(writer.reorderExercises(s.sessionId, s.exercises.reversed().map { it.sessionExerciseId }) is AppResult.Success) },
            "notes by order" to { s -> assertTrue(writer.updateExerciseNotes(s.sessionId, 0, "order note") is AppResult.Success) },
            "notes by identity" to { s -> assertTrue(writer.updateExerciseNotesById(s.sessionId, s.exercises.first().sessionExerciseId, "identity note") is AppResult.Success) },
            "rest" to { s -> assertTrue(writer.updateExerciseRest(s.sessionId, s.exercises.first().sessionExerciseId, 180) is AppResult.Success) },
            "photos" to { s -> assertTrue(writer.updateSessionPhotos(s.sessionId, listOf("check_in_photos/photo_a.jpg")) is AppResult.Success) },
            "definition" to { s -> db.exerciseDao().insertExercise(s.exercises.first().exercise.copy(name = "Renamed bench").toEntity()) },
            "bulk definition" to { s -> db.exerciseDao().insertExercises(listOf(s.exercises.first().exercise.copy(name = "Bulk renamed").toEntity())) },
            "aliases" to { _ -> db.exerciseDao().updateAliases("bench", "[\"Press\"]", NOW) },
            "planned targets" to { s ->
                val occurrence = s.exercises.first { it.plannedSetTargets.isNotEmpty() }
                val target = db.workoutSessionDao().getPlannedSetTargetsForExercise(occurrence.sessionExerciseId).first()
                db.workoutSessionDao().insertPlannedSetTargets(listOf(target.copy(targetReps = 12)))
            },
            "remove occurrence" to { s -> db.workoutSessionDao().deleteExerciseByOrder(s.sessionId, 0) },
        )
        for ((label, mutate) in mutations) {
            val stale = reader.getActiveSession()!!
            mutate(stale)
            val current = writer.getActiveSession()!!
            assertTrue("$label must advance version", current.version > stale.version)
            assertEquals("$label must reject stale graph", AppResult.Error(DomainError.SessionError.VersionConflict), reader.updateSession(stale.copy(name = "Stale")))
            assertEquals(current, reader.getActiveSession())
        }
        val beforeFailure = reader.getActiveSession()!!
        assertTrue(writer.updateExerciseNotesById(beforeFailure.sessionId, Long.MAX_VALUE, "Missing") is AppResult.Error)
        assertEquals(beforeFailure, reader.getActiveSession())
        db.close()
        assertEquals(beforeFailure, repository(openDatabase()).getActiveSession())
    }

    @Test
    fun replacementChecksVersionInsideTransactionAfterRepositoryPrecheck() = runBlocking {
        val db = openDatabase()
        val writer = repository(db)
        val stale = seedAndStart(writer)
        val interceptedDao = object : WorkoutSessionDao by db.workoutSessionDao() {
            override suspend fun replaceSession(graph: SessionReplacementGraph): Boolean {
                assertTrue(writer.updateExerciseNotesById(stale.sessionId, stale.exercises.first().sessionExerciseId, "Interleaved") is AppResult.Success)
                return db.workoutSessionDao().replaceSession(graph)
            }
        }
        val reader = WorkoutSessionRepositoryImpl(interceptedDao, db.exerciseDao(), db.workoutTemplateDao(),
            object : ClockProvider { override fun now() = NOW })
        assertEquals(AppResult.Error(DomainError.SessionError.VersionConflict), reader.updateSession(stale.copy(name = "Overwrite")))
        val retained = writer.getActiveSession()!!
        assertEquals("Workout", retained.name)
        assertEquals("Interleaved", retained.exercises.first().notes)
        assertEquals(stale.version + 1, retained.version)
    }

    @Test
    fun failedVersionAdvanceRollsBackSetWriteAndKeepsSnapshotValid() = runBlocking {
        val db = openDatabase()
        val repo = repository(db)
        val session = seedAndStart(repo)
        db.useWriterConnection { connection -> connection.immediateTransaction {
            usePrepared("CREATE TRIGGER reject_version BEFORE UPDATE OF version ON workout_sessions " +
                "BEGIN SELECT RAISE(ABORT, 'forced version failure'); END") { it.step() }
        } }
        assertEquals(AppResult.Error(DomainError.StorageError), repo.logSet(session.sessionId, 0, RecordedSet(id = 1, reps = 8, weightKg = 60.0)))
        assertEquals(session, repo.getActiveSession())
        db.close()
        assertEquals(session, repository(openDatabase()).getActiveSession())
    }

    @Test
    fun definitionMergeAdvancesAllDependentSessionsAndRestrictedDeleteRollsBackVersion() = runBlocking {
        val db = openDatabase()
        val repo = repository(db)
        val active = seedAndStart(repo)
        val history = (repo.getSessionById("history") as AppResult.Success).data
        db.exerciseDao().insertExercise(Exercise("replacement", "Replacement").toEntity())
        assertTrue(db.exerciseDao().mergeExercise("bench", "replacement", "[]", NOW))
        val merged = repo.getActiveSession()!!
        assertTrue(merged.version > active.version)
        val mergedHistory = (repo.getSessionById("history") as AppResult.Success).data
        assertTrue(mergedHistory.version > history.version)
        assertEquals(history.exercises.single().sets, mergedHistory.exercises.single().sets)
        assertEquals(AppResult.Error(DomainError.SessionError.VersionConflict), repo.updateSession(history))
        assertTrue(runCatching { db.exerciseDao().deleteExerciseById("replacement") }.isFailure)
        assertEquals(merged, repo.getActiveSession())
        assertEquals(AppResult.Error(DomainError.SessionError.VersionConflict), repo.updateSession(active))
    }

    @Test
    @Suppress("LongMethod")
    fun exposedGraphFlowsEmitForChildOnlyChangesWithoutParentWrites() = runBlocking {
        val db = openDatabase()
        val repo = repository(db)
        val session = seedAndStart(repo)
        val templates = WorkoutTemplateRepositoryImpl(db.workoutTemplateDao(), db.exerciseDao())
        val plans = WorkoutPlanRepositoryImpl(db.workoutPlanDao(), db.workoutTemplateDao(), db.exerciseDao())
        db.workoutPlanDao().insertPlanWithDays(
            WorkoutPlanEntity("plan", "Plan", null, NOW, NOW, 1),
            listOf(PlanDayEntity(planId = "plan", dayNumber = 1, label = null, templateId = "template")),
        )
        val activeValues = Channel<WorkoutSession?>(Channel.UNLIMITED)
        val templateValues = Channel<List<WorkoutTemplate>>(Channel.UNLIMITED)
        val planValues = Channel<List<app.kinetic.workout.domain.model.WorkoutPlan>>(Channel.UNLIMITED)
        val jobs = listOf(
            launch(start = CoroutineStart.UNDISPATCHED) { repo.observeActiveSession().collect { activeValues.send(it) } },
            launch(start = CoroutineStart.UNDISPATCHED) { templates.getAllTemplates().collect { templateValues.send(it) } },
            launch(start = CoroutineStart.UNDISPATCHED) { plans.getAllPlans().collect { planValues.send(it) } },
        )
        try {
            activeValues.awaitValue { it != null }
            templateValues.awaitValue { it.isNotEmpty() }
            planValues.awaitValue { it.isNotEmpty() }
            val parent = db.workoutSessionDao().getSessionById(session.sessionId)
            val templateParent = db.workoutTemplateDao().getTemplateById("template")
            val planParent = db.workoutPlanDao().getPlanById("plan")
            val row = session.exercises.first()
            // Raw helpers intentionally isolate child invalidation from version/parent invalidation.
            db.workoutSessionDao().updateExerciseNotesByIdRaw(session.sessionId, row.sessionExerciseId, "Child note")
            activeValues.awaitValue { it?.exercises?.first()?.notes == "Child note" }
            db.workoutSessionDao().insertSetsRaw(listOf(RecordedSet(id = 1, reps = 9, weightKg = 60.0).toEntity(row.sessionExerciseId, 1)))
            activeValues.awaitValue { it?.exercises?.first()?.sets?.singleOrNull()?.reps == 9 }
            val targets = db.workoutSessionDao().getPlannedSetTargetsForExercise(row.sessionExerciseId)
            db.workoutSessionDao().insertPlannedSetTargetsRaw(listOf(targets.first().copy(targetReps = 11)))
            activeValues.awaitValue { it?.exercises?.first()?.plannedSetTargets?.first()?.targetReps == 11 }
            db.exerciseDao().insertExerciseRaw(row.exercise.copy(name = "Child definition").toEntity())
            activeValues.awaitValue { it?.exercises?.first()?.exercise?.name == "Child definition" }
            templateValues.awaitValue { it.first().exercises.first().exercise.name == "Child definition" }
            planValues.awaitValue { it.first().days.first().template?.exercises?.first()?.exercise?.name == "Child definition" }
            val templateRow = db.workoutTemplateDao().getExercisesForTemplate("template").first()
            db.workoutTemplateDao().insertExercises(listOf(templateRow.copy(notes = "Template child")))
            templateValues.awaitValue { it.first().exercises.first().notes == "Template child" }
            planValues.awaitValue { it.first().days.first().template?.exercises?.first()?.notes == "Template child" }
            val target = db.workoutTemplateDao().getSetTargetsForTemplate("template").first()
            db.workoutTemplateDao().insertSetTargets(listOf(target.copy(targetReps = 13)))
            templateValues.awaitValue { it.first().exercises.first().setTargets.first().targetReps == 13 }
            planValues.awaitValue { it.first().days.first().template?.exercises?.first()?.setTargets?.first()?.targetReps == 13 }
            db.workoutTemplateDao().deleteTemplate(templateParent!!)
            templateValues.awaitValue { it.isEmpty() }
            planValues.awaitValue { it.first().days.first().template == null }
            db.workoutPlanDao().deleteDaysForPlan("plan")
            planValues.awaitValue { it.first().days.isEmpty() }
            db.workoutPlanDao().insertDays(listOf(PlanDayEntity(planId = "plan", dayNumber = 1, label = null, templateId = "template")))
            planValues.awaitValue { it.first().days.size == 1 && it.first().days.first().template == null }
            assertEquals(parent, db.workoutSessionDao().getSessionById(session.sessionId))
            assertEquals(planParent, db.workoutPlanDao().getPlanById("plan"))
        } finally {
            jobs.forEach { it.cancelAndJoin() }
        }
    }

    @Test
    fun workoutPhotosSurviveActiveAndCompletedReopenAndRemovalAndWorkoutDeletion() = runBlocking {
        var db = openDatabase()
        var repo = repository(db)
        val session = seedAndStart(repo)
        val photos = listOf("check_in_photos/photo_front.jpg", "check_in_photos/photo_side.jpg")
        assertTrue(repo.updateSessionPhotos(session.sessionId, photos) is AppResult.Success)
        assertTrue(repo.updateSessionPhotos(session.sessionId, listOf("../../private.jpg")) is AppResult.Error)
        db.close()
        db = openDatabase()
        repo = repository(db)
        assertEquals(photos, repo.getActiveSession()!!.photoUris)
        assertTrue(repo.logSet(session.sessionId, 0, RecordedSet(id = 1, reps = 8, weightKg = 60.0)) is AppResult.Success)
        assertTrue(repo.completeReviewedSession(session.sessionId, NOW + 120.seconds, "Reviewed", null) is AppResult.Success)
        db.close()
        db = openDatabase()
        repo = repository(db)
        assertEquals(photos, (repo.getSessionById(session.sessionId) as AppResult.Success).data.photoUris)
        assertTrue(repo.updateSessionPhotos(session.sessionId, photos.take(1)) is AppResult.Success)
        db.close()
        db = openDatabase()
        repo = repository(db)
        assertEquals(photos.take(1), (repo.getSessionById(session.sessionId) as AppResult.Success).data.photoUris)
        assertTrue(repo.deleteSession(session.sessionId) is AppResult.Success)
        assertTrue(repo.getSessionById(session.sessionId) is AppResult.Error)
    }

    @Test
    fun changedTemplateSinceReviewRejectsCompletionWithoutOverwritingUserEdits() = runBlocking {
        val db = openDatabase()
        val repo = repository(db)
        val session = seedAndStart(repo)
        assertTrue(repo.logSet(session.sessionId, 0, RecordedSet(id = 1, reps = 8, weightKg = 60.0)) is AppResult.Success)
        val templates = WorkoutTemplateRepositoryImpl(db.workoutTemplateDao(), db.exerciseDao())
        val original = (templates.getTemplateById("template") as AppResult.Success).data
        val edited = original.copy(exercises = original.exercises.map { it.copy(notes = "Edited after review") })
        assertTrue(templates.updateTemplate(edited) is AppResult.Success)
        assertTrue(repo.completeReviewedSession(session.sessionId, NOW + 120.seconds, "Reviewed", null, original, original) is AppResult.Error)
        assertEquals(SessionStatus.IN_PROGRESS, repo.getActiveSession()!!.status)
        assertEquals(listOf("Edited after review", "Edited after review"), db.workoutTemplateDao().getExercisesForTemplate("template").map { it.notes })
    }

    @Test
    fun reviewedCompletionPersistsMetadataAndChosenStructureAcrossReopen() = runBlocking {
        val db = openDatabase()
        val repo = repository(db)
        val session = seedAndStart(repo)
        assertTrue(repo.logSet(session.sessionId, 0, RecordedSet(id = 1, reps = 8, weightKg = 60.0)) is AppResult.Success)
        val original = (WorkoutTemplateRepositoryImpl(db.workoutTemplateDao(), db.exerciseDao()).getTemplateById("template") as AppResult.Success).data
        val changed = original.copy(exercises = original.exercises.reversed().mapIndexed { index, exercise -> exercise.copy(order = index) })
        val saved = repo.completeReviewedSession(session.sessionId, NOW + 120.seconds, "Reviewed title", "Workout note", changed, original)
        assertTrue(saved is AppResult.Success)
        assertEquals(NOW + 120.seconds, (saved as AppResult.Success).data.endedAt)
        db.close()
        val reopened = openDatabase()
        val result = (repository(reopened).getSessionById(session.sessionId) as AppResult.Success).data
        assertEquals(SessionStatus.COMPLETED, result.status)
        assertEquals("Reviewed title", result.name)
        assertEquals("Workout note", result.notes)
        assertEquals(120.seconds, result.actualDuration)
        assertEquals(listOf("User instructions", "Imported cue"), reopened.workoutTemplateDao().getExercisesForTemplate("template").map { it.notes })
    }

    @Test
    fun failedTemplateWriteRollsBackCompletionAndReviewMetadataThenKeepExistingCanRetry() = runBlocking {
        val db = openDatabase()
        val repo = repository(db)
        val session = seedAndStart(repo)
        assertTrue(repo.logSet(session.sessionId, 0, RecordedSet(id = 1, reps = 8, weightKg = 60.0)) is AppResult.Success)
        val original = (WorkoutTemplateRepositoryImpl(db.workoutTemplateDao(), db.exerciseDao()).getTemplateById("template") as AppResult.Success).data
        db.useWriterConnection { connection -> connection.immediateTransaction {
            usePrepared("CREATE TRIGGER fail_template BEFORE INSERT ON template_exercises BEGIN SELECT RAISE(ABORT, 'forced failure'); END") { it.step() }
        } }
        assertTrue(repo.completeReviewedSession(session.sessionId, NOW + 120.seconds, "Reviewed", "Note", original) is AppResult.Error)
        val retained = repo.getActiveSession()!!
        assertEquals("Workout", retained.name)
        assertNull(retained.notes)
        assertNull(retained.endedAt)
        assertNull(db.sessionSummaryDao().getSummaryBySessionId(session.sessionId))
        assertEquals(listOf("Imported cue", "User instructions"), db.workoutTemplateDao().getExercisesForTemplate("template").map { it.notes })
        assertTrue(repo.completeReviewedSession(session.sessionId, NOW + 120.seconds, "Reviewed", "Note") is AppResult.Success)
    }

    @Test
    fun removalPreservesSurvivorIdsAndLogsAcrossReopenAndRejectsStaleGraph() = runBlocking {
        val db = openDatabase()
        val repository = repository(db)
        val session = seedAndStart(repository)
        val survivor = session.exercises.last()
        assertTrue(repository.logSet(session.sessionId, survivor.order, RecordedSet(id = 7, reps = 8, weightKg = 60.0)) is AppResult.Success)
        assertTrue(repository.updateExerciseNotesById(session.sessionId, survivor.sessionExerciseId, "Keep") is AppResult.Success)
        val latest = repository.getActiveSession()!!
        val kept = latest.exercises.last().copy(order = 0)
        assertTrue(repository.updateSession(latest.copy(exercises = listOf(kept))) is AppResult.Success)
        assertTrue(repository.updateSession(latest) is AppResult.Error)
        db.close()
        val reopened = repository(openDatabase()).getActiveSession()!!
        assertEquals(listOf(kept), reopened.exercises)
        assertEquals(latest.version + 1, reopened.version)
    }

    @Test
    fun guidanceNotesStayIntactAndActiveNotesAndRestSurviveReorderAndReopen() = runBlocking {
        val db = openDatabase()
        val repository = repository(db)
        val session = seedAndStart(repository)
        assertTrue(session.exercises.all { it.notes == null })
        val first = session.exercises.first().sessionExerciseId
        val second = session.exercises.last().sessionExerciseId
        assertTrue(repository.updateExerciseNotesById(session.sessionId, first, "New text") is AppResult.Success)
        assertTrue(repository.reorderExercises(session.sessionId, listOf(second, first)) is AppResult.Success)
        assertTrue(repository.updateExerciseNotesById(session.sessionId, first, null) is AppResult.Success)
        assertTrue(repository.updateExerciseRest(session.sessionId, first, 180) is AppResult.Success)
        assertEquals(listOf("Imported cue", "User instructions"), db.workoutTemplateDao().getExercisesForTemplate("template").map { it.notes })
        assertEquals("Historic note", (repository.getSessionById("history") as AppResult.Success).data.exercises.single().notes)
        assertEquals(0L, db.workoutTemplateDao().getExercisesForTemplate("template").first().restBetweenSetsSeconds)
        db.close()
        val reopened = repository(openDatabase()).getActiveSession()!!
        assertTrue(reopened.exercises.all { it.notes == null })
        assertEquals(180.seconds, reopened.exercises.first { it.sessionExerciseId == first }.restBetweenSets)
        assertEquals(45.seconds, reopened.exercises.first { it.sessionExerciseId == second }.restBetweenSets)
        assertTrue(reopened.exercises.all { it.exercise.defaultRestSeconds == 180 })
    }

    @Test
    fun failingDefaultWriteRollsBackActiveOccurrenceRest() = runBlocking {
        val db = openDatabase()
        val repository = repository(db)
        val session = seedAndStart(repository)
        db.useWriterConnection { connection ->
            connection.immediateTransaction {
                usePrepared("CREATE TRIGGER fail_rest BEFORE UPDATE OF default_rest_seconds ON exercises " +
                    "BEGIN SELECT RAISE(ABORT, 'forced rest failure'); END") { it.step() }
            }
        }
        assertTrue(repository.updateExerciseRest(session.sessionId, session.exercises.first().sessionExerciseId, 180) is AppResult.Error)
        val reloaded = repository.getActiveSession()!!
        assertEquals(0.seconds, reloaded.exercises.first().restBetweenSets)
        assertEquals(120, reloaded.exercises.first().exercise.defaultRestSeconds)
        assertEquals(session.version, reloaded.version)
    }

    @Test
    fun legacySupersetGroupsNeverBlockStartReorderReplaceEditOrFinish() = runBlocking {
        val db = openDatabase()
        val repo = repository(db)
        val seeded = seedAndStart(repo)
        assertTrue(repo.deleteSession(seeded.sessionId) is AppResult.Success)
        setLegacyGroups(db)
        val templates = WorkoutTemplateRepositoryImpl(db.workoutTemplateDao(), db.exerciseDao())
        val template = (templates.getTemplateById("template") as AppResult.Success).data
        val started = (repo.startSession("template", "Workout") as AppResult.Success).data
        suspend fun groups() = db.workoutSessionDao().getExercisesForSession(started.sessionId).map { it.supersetGroup }
        assertEquals(listOf(null, null), groups())

        setLegacyGroups(db)
        val ids = started.exercises.map { it.sessionExerciseId }
        assertTrue(repo.reorderExercises(started.sessionId, ids.reversed()) is AppResult.Success)
        assertEquals(ids.reversed(), repo.getActiveSession()!!.exercises.map { it.sessionExerciseId })
        assertTrue(repo.swapExerciseInSession(started.sessionId, 0, "bench") is AppResult.Success)
        assertEquals(null, groups().first())
        val active = repo.getActiveSession()!!
        assertTrue(repo.updateSession(active.copy(exercises = active.exercises.map { it.copy(notes = "Edited") })) is AppResult.Success)
        assertEquals(listOf(null, null), groups())

        setLegacyGroups(db)
        assertTrue(repo.logSet(started.sessionId, 0, RecordedSet(id = 1, reps = 8, weightKg = 60.0)) is AppResult.Success)
        assertTrue(repo.completeReviewedSession(started.sessionId, NOW + 60.seconds, "Workout", null,
            template = template, expectedTemplate = template) is AppResult.Success)
        assertEquals(listOf(null, null), db.workoutTemplateDao().getExercisesForTemplate("template").map { it.supersetGroup })
    }

    private suspend fun setLegacyGroups(db: KineticDatabase) = db.useWriterConnection { connection ->
        connection.immediateTransaction {
            usePrepared("UPDATE template_exercises SET superset_group = 1") { it.step() }
            usePrepared("UPDATE session_exercises SET superset_group = 1") { it.step() }
        }
    }

    private fun openDatabase() = Room.databaseBuilder<KineticDatabase>(context, DATABASE_NAME)
        .setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build().also { database = it }

    private fun repository(db: KineticDatabase) = WorkoutSessionRepositoryImpl(
        sessionDao = db.workoutSessionDao(), exerciseDao = db.exerciseDao(), templateDao = db.workoutTemplateDao(),
        clockProvider = object : ClockProvider { override fun now() = NOW },
        bodyweightDao = db.bodyweightEntryDao(),
    )

    private suspend fun seedAndStart(repository: WorkoutSessionRepositoryImpl): WorkoutSession {
        val exercise = Exercise("bench", "Bench", defaultRestSeconds = 120)
        val historic = WorkoutSession(
            sessionId = "history", name = "History", startedAt = NOW, endedAt = NOW, status = SessionStatus.COMPLETED,
            exercises = listOf(ExerciseInSession(exercise = exercise, order = 0, notes = "Historic note",
                sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 60.0)))),
        )
        val template = WorkoutTemplate("template", "Template", exercises = listOf(
            ExerciseInTemplate(exercise, order = 0, notes = "Imported cue"),
            ExerciseInTemplate(exercise, order = 1, notes = "User instructions", restBetweenSets = 45.seconds),
        ))
        assertTrue(repository.importCompletedSessionsAndTemplates(listOf(historic), listOf(template)) is AppResult.Success)
        return (repository.startSession("template", "Workout") as AppResult.Success).data
    }

    private companion object {
        const val DATABASE_NAME = "kinetic_active_exercise_regression.db"
        val NOW = Instant.parse("2026-10-01T08:00:00Z")
    }
}

private suspend fun <T> Channel<T>.awaitValue(predicate: (T) -> Boolean): T = withTimeout(10_000) {
    var value = receive()
    while (!predicate(value)) value = receive()
    value
}
