package app.kinetic.workout.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.room.useWriterConnection
import androidx.room.immediateTransaction
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.time.ClockProvider
import app.kinetic.workout.data.exercise.BuiltInExerciseDatabase
import app.kinetic.workout.data.local.database.DatabaseFactory
import app.kinetic.workout.data.local.database.KineticDatabase
import app.kinetic.workout.data.local.entity.AnalyticsCacheEntity
import app.kinetic.workout.data.local.entity.BodyweightEntryEntity
import app.kinetic.workout.data.local.entity.ExerciseEntity
import app.kinetic.workout.data.local.entity.MeasurementCheckInEntity
import app.kinetic.workout.data.local.entity.MeasurementDefinitionEntity
import app.kinetic.workout.data.local.entity.MeasurementValueEntity
import app.kinetic.workout.data.local.entity.PlanDayEntity
import app.kinetic.workout.data.local.entity.RecordedSetEntity
import app.kinetic.workout.data.local.entity.SessionExerciseEntity
import app.kinetic.workout.data.local.entity.SessionPlannedSetTargetEntity
import app.kinetic.workout.data.local.entity.SessionSummaryEntity
import app.kinetic.workout.data.local.entity.TemplateExerciseEntity
import app.kinetic.workout.data.local.entity.TemplateSetTargetEntity
import app.kinetic.workout.data.local.entity.UserEntity
import app.kinetic.workout.data.local.entity.WorkoutPlanEntity
import app.kinetic.workout.data.local.entity.WorkoutSessionEntity
import app.kinetic.workout.data.local.entity.WorkoutTemplateEntity
import app.kinetic.workout.data.measurement.BuiltInMeasurements
import app.kinetic.workout.data.seed.DefaultPlansSeeder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppDataPersistenceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var database: KineticDatabase? = null

    @Before
    fun setUp() {
        context.deleteDatabase(DATABASE_NAME)
    }

    @After
    fun tearDown() {
        database?.close()
        context.deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun workoutPhotoReferencesSurviveBackupRestoreAndAreRemovedWithClearAll() = runBlocking {
        val db = openDatabase()
        insertCompleteUserGraph(db)
        val photos = "check_in_photos/photo_front.jpg\ncheck_in_photos/photo_side.jpg"
        assertEquals(1, db.workoutSessionDao().updateSessionPhotos(SESSION_ID, photos))
        val repo = appDataRepository(db)
        val backup = (repo.exportBackup() as AppResult.Success).data
        assertTrue(backup.contains("\"version\":3"))
        assertTrue(repo.clearAllAppData() is AppResult.Success)
        assertTrue(repo.restoreBackup(backup) is AppResult.Success)
        assertEquals(photos, db.workoutSessionDao().getSessionById(SESSION_ID)!!.photoUris)
        db.close()
        val reopened = openDatabase()
        assertEquals(photos, reopened.workoutSessionDao().getSessionById(SESSION_ID)!!.photoUris)
        assertTrue(appDataRepository(reopened).clearAllAppData() is AppResult.Success)
        assertNull(reopened.workoutSessionDao().getSessionById(SESSION_ID))
    }

    @Test
    fun userDataSurvivesDatabaseReopenAndClearAllRemovesItBeforeAnotherReopen() = runBlocking {
        val initialDatabase = openDatabase()
        val sessionExerciseId = insertCompleteUserGraph(initialDatabase)
        initialDatabase.close()

        val reopenedDatabase = openDatabase()
        assertCompleteUserGraphExists(reopenedDatabase, sessionExerciseId)

        val result = appDataRepository(reopenedDatabase).clearAllAppData()
        assertTrue(result is AppResult.Success<Unit>)
        reopenedDatabase.close()

        val databaseAfterClear = openDatabase()
        assertUserGraphWasDeletedAndDefaultsRestored(databaseAfterClear, sessionExerciseId)
    }

    @Test
    fun legacySupersetGroupsAreDroppedFromExportsAndOldBackups() = runBlocking {
        val db = openDatabase()
        insertCompleteUserGraph(db)
        db.useWriterConnection { connection ->
            connection.immediateTransaction {
                usePrepared("UPDATE template_exercises SET superset_group = 1") { it.step() }
                usePrepared("UPDATE session_exercises SET superset_group = 1") { it.step() }
            }
        }
        val repo = appDataRepository(db)
        val exported = (repo.exportBackup() as AppResult.Success).data
        assertTrue(exported.contains("\"version\":1"))
        assertTrue(!exported.contains("supersetGroup"))

        val old = exported.replaceFirst("\"version\":1", "\"version\":5")
            .replace("\"restBetweenSetsSeconds\":", "\"supersetGroup\":1,\"restBetweenSetsSeconds\":")
        assertTrue(old.contains("supersetGroup"))
        assertTrue(repo.restoreBackup(old) is AppResult.Success)
        assertTrue(db.appDataDao().getAllTemplateExercises().all { it.supersetGroup == null })
        assertTrue(db.appDataDao().getAllSessionExercises().all { it.supersetGroup == null })
    }

    @Test
    fun fullBackupRoundTripPreservesRelationshipsAndInvalidRestoreIsAtomic() = runBlocking {
        val database = openDatabase()
        val sessionExerciseId = insertCompleteUserGraph(database)
        val repository = appDataRepository(database)
        val exported = (repository.exportBackup() as AppResult.Success).data

        database.bodyweightEntryDao().insertEntry(
            BodyweightEntryEntity("later", NOW, 81.0, null, isEmptyStomach = false),
        )
        assertTrue(repository.restoreBackup(exported) is AppResult.Success<Unit>)
        assertCompleteUserGraphExists(database, sessionExerciseId)
        assertNull(database.bodyweightEntryDao().getEntryById("later"))

        val unsupported = exported.replace("\"version\":1", "\"version\":99")
        assertTrue(repository.restoreBackup(unsupported) is AppResult.Error)
        assertCompleteUserGraphExists(database, sessionExerciseId)

        val corruptRelationship = exported.replace(
            "\"sessionExerciseId\":$sessionExerciseId",
            "\"sessionExerciseId\":999999",
        )
        assertTrue(repository.restoreBackup(corruptRelationship) is AppResult.Error)
        assertCompleteUserGraphExists(database, sessionExerciseId)

        database.bodyweightEntryDao().insertEntry(BodyweightEntryEntity("write-failure-marker", NOW, 82.0, null))
        database.useWriterConnection { connection ->
            connection.immediateTransaction {
                usePrepared(
                    "CREATE TRIGGER fail_backup_restore BEFORE INSERT ON users " +
                        "BEGIN SELECT RAISE(ABORT, 'forced restore failure'); END",
                ) { statement -> statement.step() }
            }
        }
        try {
            assertTrue(repository.restoreBackup(exported) is AppResult.Error)
            assertCompleteUserGraphExists(database, sessionExerciseId)
            assertNotNull(database.bodyweightEntryDao().getEntryById("write-failure-marker"))
        } finally {
            database.useWriterConnection { connection ->
                connection.immediateTransaction {
                    usePrepared("DROP TRIGGER fail_backup_restore") { statement -> statement.step() }
                }
            }
        }
    }

    private fun openDatabase(): KineticDatabase = DatabaseFactory(context).create().also { database = it }

    @Suppress("LongMethod")
    private suspend fun insertCompleteUserGraph(database: KineticDatabase): Long {
        database.userDao().upsertUser(
            UserEntity(
                id = USER_ID,
                username = null,
                displayName = "Test user",
                firstName = null,
                lastName = null,
                bio = null,
                profilePhotoUrl = null,
                birthDate = null,
                gender = null,
                experienceLevel = "BEGINNER",
                bodyWeightKg = null,
                heightCm = null,
                preferencesJson = "{}",
                createdAt = NOW,
                updatedAt = NOW,
                version = 1,
            ),
        )
        database.exerciseDao().insertExercise(
            ExerciseEntity(
                id = EXERCISE_ID,
                name = "Test exercise",
                aliasesJson = "[]",
                description = null,
                primaryMuscleGroup = null,
                secondaryMuscleGroupsJson = "[]",
                equipmentJson = "[]",
                mechanicsType = null,
                forceType = null,
                category = "OTHER",
                createdAt = NOW,
                updatedAt = NOW,
            ),
        )
        database.workoutTemplateDao().insertTemplateWithExercises(
            template = WorkoutTemplateEntity(TEMPLATE_ID, "Test template", null, null, null),
            exercises = listOf(
                TemplateExerciseEntity(
                    templateId = TEMPLATE_ID,
                    exerciseId = EXERCISE_ID,
                    exerciseOrder = 0,
                    targetSets = 1,
                    targetReps = 5,
                    targetWeightKg = null,
                    restBetweenSetsSeconds = 90,
                    notes = null,
                ),
            ),
            setTargets = listOf(
                TemplateSetTargetEntity(
                    templateId = TEMPLATE_ID,
                    exerciseOrder = 0,
                    setOrder = 0,
                    setType = "Normal",
                    targetReps = 5,
                ),
            ),
        )
        database.workoutPlanDao().insertPlanWithDays(
            plan = WorkoutPlanEntity(PLAN_ID, "Test plan", null, NOW, NOW, 1),
            days = listOf(PlanDayEntity(planId = PLAN_ID, dayNumber = 1, label = null, templateId = TEMPLATE_ID)),
        )
        database.workoutSessionDao().insertSession(
            WorkoutSessionEntity(
                sessionId = SESSION_ID,
                templateId = TEMPLATE_ID,
                templateNameSnapshot = "Test template",
                name = "Test session",
                description = null,
                startedAt = NOW,
                endedAt = NOW,
                status = "COMPLETED",
                notes = null,
                version = 1,
            ),
        )
        val sessionExerciseId = database.workoutSessionDao().insertExercise(
            SessionExerciseEntity(
                sessionId = SESSION_ID,
                exerciseId = EXERCISE_ID,
                exerciseOrder = 0,
                targetSets = 1,
                targetReps = 5,
                targetWeightKg = null,
                restBetweenSetsSeconds = 90,
                notes = null,
            ),
        )
        database.workoutSessionDao().insertPlannedSetTargets(
            listOf(SessionPlannedSetTargetEntity(sessionExerciseId = sessionExerciseId, setOrder = 0, setType = "Normal", targetReps = 5)),
        )
        database.workoutSessionDao().insertSets(
            listOf(
                RecordedSetEntity(
                    sessionExerciseId = sessionExerciseId,
                    setOrder = 0,
                    setType = "Normal",
                    reps = 5,
                    weightKg = 50.0,
                    durationSeconds = null,
                    rpe = null,
                    restTakenSeconds = null,
                    distanceMeters = null,
                    notes = null,
                ),
            ),
        )
        database.sessionSummaryDao().insertSummary(
            SessionSummaryEntity(SESSION_ID, 1, 1, 250.0, 60, 0, NOW, NOW),
        )
        database.bodyweightEntryDao().insertEntry(
            BodyweightEntryEntity(BODYWEIGHT_ID, NOW, 80.0, null, isEmptyStomach = true),
        )
        database.measurementDao().insertDefinitions(BuiltInMeasurements.definitions)
        database.measurementDao().insertDefinition(MeasurementDefinitionEntity(MEASUREMENT_DEFINITION_ID, "Left Calf", false, false, 4))
        database.measurementDao().replaceCheckIn(
            MeasurementCheckInEntity(MEASUREMENT_CHECK_IN_ID, NOW, "morning"),
            listOf(MeasurementValueEntity(MEASUREMENT_CHECK_IN_ID, MEASUREMENT_DEFINITION_ID, 38.5)),
        )
        database.analyticsCacheDao().put(AnalyticsCacheEntity(CACHE_KEY, "cached"))
        return sessionExerciseId
    }

    private suspend fun assertCompleteUserGraphExists(database: KineticDatabase, sessionExerciseId: Long) {
        assertEquals(USER_ID, database.userDao().getUser()?.id)
        assertNotNull(database.exerciseDao().getExerciseById(EXERCISE_ID))
        assertNotNull(database.workoutTemplateDao().getTemplateById(TEMPLATE_ID))
        assertEquals(1, database.workoutTemplateDao().getExercisesForTemplate(TEMPLATE_ID).size)
        assertEquals(1, database.workoutTemplateDao().getSetTargetsForTemplate(TEMPLATE_ID).size)
        assertNotNull(database.workoutPlanDao().getPlanById(PLAN_ID))
        assertEquals(1, database.workoutPlanDao().getDaysForPlan(PLAN_ID).size)
        assertNotNull(database.workoutSessionDao().getSessionById(SESSION_ID))
        assertEquals(1, database.workoutSessionDao().getExercisesForSession(SESSION_ID).size)
        assertEquals(1, database.workoutSessionDao().getPlannedSetTargetsForExercise(sessionExerciseId).size)
        assertEquals(1, database.workoutSessionDao().getSetsForExercise(sessionExerciseId).size)
        assertNotNull(database.sessionSummaryDao().getSummaryBySessionId(SESSION_ID))
        assertEquals(true, database.bodyweightEntryDao().getEntryById(BODYWEIGHT_ID)?.isEmptyStomach)
        assertEquals("Left Calf", database.measurementDao().getDefinition(MEASUREMENT_DEFINITION_ID)?.name)
        assertEquals(MEASUREMENT_CHECK_IN_ID, database.measurementDao().getCheckIn(MEASUREMENT_CHECK_IN_ID)?.id)
        assertEquals(38.5, database.measurementDao().observeValues().first().single().valueCm, 0.0)
        assertEquals("cached", database.analyticsCacheDao().get(CACHE_KEY))
    }

    private suspend fun assertUserGraphWasDeletedAndDefaultsRestored(
        database: KineticDatabase,
        sessionExerciseId: Long,
    ) {
        assertEquals("default-user", database.userDao().getUser()?.id)
        assertNull(database.exerciseDao().getExerciseById(EXERCISE_ID))
        assertNull(database.workoutTemplateDao().getTemplateById(TEMPLATE_ID))
        assertNull(database.workoutPlanDao().getPlanById(PLAN_ID))
        assertNull(database.workoutSessionDao().getSessionById(SESSION_ID))
        assertTrue(database.workoutSessionDao().getPlannedSetTargetsForExercise(sessionExerciseId).isEmpty())
        assertTrue(database.workoutSessionDao().getSetsForExercise(sessionExerciseId).isEmpty())
        assertNull(database.sessionSummaryDao().getSummaryBySessionId(SESSION_ID))
        assertNull(database.bodyweightEntryDao().getEntryById(BODYWEIGHT_ID))
        assertNull(database.measurementDao().getDefinition(MEASUREMENT_DEFINITION_ID))
        assertNull(database.measurementDao().getCheckIn(MEASUREMENT_CHECK_IN_ID))
        assertEquals(BuiltInMeasurements.definitions, database.measurementDao().getDefinitions())
        assertNull(database.analyticsCacheDao().get(CACHE_KEY))
        assertEquals(BuiltInExerciseDatabase.exercises.size, database.exerciseDao().getExerciseCount())
        assertEquals(DefaultPlansSeeder.getAllDefaultTemplates().size, database.workoutTemplateDao().getAllTemplates().first().size)
        assertEquals(DefaultPlansSeeder.getAllDefaultPlans().size, database.workoutPlanDao().getAllPlans().first().size)
    }

    private fun appDataRepository(database: KineticDatabase) = AppDataRepositoryImpl(
        database = database,
        appDataDao = database.appDataDao(),
        exerciseDao = database.exerciseDao(),
        templateDao = database.workoutTemplateDao(),
        planDao = database.workoutPlanDao(),
        userDao = database.userDao(),
        clockProvider = object : ClockProvider {
            override fun now(): Instant = NOW
        },
    )

    private companion object {
        const val DATABASE_NAME = "kinetic_v1.db"
        const val USER_ID = "test-user"
        const val EXERCISE_ID = "test-exercise"
        const val TEMPLATE_ID = "test-template"
        const val PLAN_ID = "test-plan"
        const val SESSION_ID = "test-session"
        const val BODYWEIGHT_ID = "test-bodyweight"
        const val MEASUREMENT_DEFINITION_ID = "test-left-calf"
        const val MEASUREMENT_CHECK_IN_ID = "test-check-in"
        const val CACHE_KEY = "test-cache"
        val NOW = Instant.parse("2026-08-06T00:00:00Z")
    }
}
