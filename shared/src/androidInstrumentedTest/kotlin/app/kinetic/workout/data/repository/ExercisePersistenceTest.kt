package app.kinetic.workout.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.data.local.database.DatabaseFactory
import app.kinetic.workout.data.local.database.KineticDatabase
import app.kinetic.workout.data.local.entity.RecordedSetEntity
import app.kinetic.workout.data.local.entity.SessionExerciseEntity
import app.kinetic.workout.data.local.entity.SessionPlannedSetTargetEntity
import app.kinetic.workout.data.local.entity.TemplateExerciseEntity
import app.kinetic.workout.data.local.entity.TemplateSetTargetEntity
import app.kinetic.workout.data.local.entity.WorkoutSessionEntity
import app.kinetic.workout.data.local.entity.WorkoutTemplateEntity
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.data.exercise.BuiltInExerciseDatabase
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.domain.model.preferences.WeightUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExercisePersistenceTest {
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
    @Suppress("LongMethod")
    fun updatingAReferencedExercisePreservesSessionAndTemplateRows() = runBlocking {
        val database = DatabaseFactory(context).create().also { this@ExercisePersistenceTest.database = it }
        val exercise = Exercise(id = EXERCISE_ID, name = "Bench Press", createdAt = NOW, updatedAt = NOW)
        database.exerciseDao().insertExercise(exercise.toEntity())
        database.workoutTemplateDao().insertTemplate(
            WorkoutTemplateEntity(TEMPLATE_ID, "Push", null, null, null),
        )
        database.workoutTemplateDao().insertExercises(
            listOf(
                TemplateExerciseEntity(
                    templateId = TEMPLATE_ID,
                    exerciseId = EXERCISE_ID,
                    exerciseOrder = 0,
                    targetSets = 3,
                    targetReps = 8,
                    targetWeightKg = 80.0,
                    restBetweenSetsSeconds = 90,
                    notes = null,
                ),
            ),
        )
        database.workoutSessionDao().insertSession(
            WorkoutSessionEntity(
                sessionId = SESSION_ID,
                templateId = TEMPLATE_ID,
                templateNameSnapshot = "Push",
                name = "Push",
                description = null,
                startedAt = NOW,
                endedAt = NOW,
                status = "COMPLETED",
                notes = null,
                version = 1,
            ),
        )
        database.workoutSessionDao().insertExercise(
            SessionExerciseEntity(
                sessionId = SESSION_ID,
                exerciseId = EXERCISE_ID,
                exerciseOrder = 0,
                targetSets = 3,
                targetReps = 8,
                targetWeightKg = 80.0,
                restBetweenSetsSeconds = 90,
                notes = null,
            ),
        )

        val result = ExerciseRepositoryImpl(database.exerciseDao()).updateExercise(
            exercise.copy(weightUnitOverride = WeightUnit.LBS),
        )

        assertTrue(result is AppResult.Success)
        assertEquals("LBS", database.exerciseDao().getExerciseById(EXERCISE_ID)?.weightUnitOverride)
        assertEquals(EXERCISE_ID, database.workoutTemplateDao().getExercisesForTemplate(TEMPLATE_ID).single().exerciseId)
        assertEquals(EXERCISE_ID, database.workoutSessionDao().getExercisesForSession(SESSION_ID).single().exerciseId)
    }

    @Test
    @Suppress("LongMethod")
    fun refreshingExistingBuiltInsPreservesEditsHistoryAndLoadsAcrossReopen() = runBlocking {
        val initial = DatabaseFactory(context).create().also { database = it }
        val previous = BuiltInExerciseDatabase.previousExercises.map { it.copy(createdAt = NOW, updatedAt = NOW) }
        val chinUpId = "builtin-chin-ups"
        val editedId = "builtin-weighted-pull-up"
        val edited = previous.first { it.id == editedId }.copy(
            description = "Personal technique notes",
            secondaryMuscleGroups = setOf(MuscleGroup.BICEPS, MuscleGroup.ABS),
            defaultRestSeconds = 17,
            weightUnitOverride = WeightUnit.LBS,
        ).toEntity()
        val custom = Exercise(
            id = EXERCISE_ID,
            name = "My custom pull",
            description = "Keep my definition",
            primaryMuscleGroup = MuscleGroup.BICEPS,
            secondaryMuscleGroups = setOf(MuscleGroup.FOREARMS),
            createdAt = NOW,
            updatedAt = NOW,
        ).toEntity()
        initial.exerciseDao().insertExercises(previous.map { if (it.id == editedId) edited else it.toEntity() } + custom)
        initial.workoutTemplateDao().insertTemplate(WorkoutTemplateEntity(TEMPLATE_ID, "Pull", null, null, null))
        initial.workoutTemplateDao().insertExercises(
            listOf(TemplateExerciseEntity(
                templateId = TEMPLATE_ID, exerciseId = chinUpId, exerciseOrder = 0,
                targetSets = 1, targetReps = 7, targetWeightKg = 12.5,
                restBetweenSetsSeconds = 101, notes = "Routine note",
            )),
        )
        val session = WorkoutSessionEntity(
            sessionId = SESSION_ID, templateId = TEMPLATE_ID, templateNameSnapshot = "Original routine name",
            name = "Completed pull", description = "History description", startedAt = NOW, endedAt = NOW,
            status = "COMPLETED", notes = "History notes", version = 1,
        )
        initial.workoutSessionDao().insertSession(session)
        val rowId = initial.workoutSessionDao().insertExercise(SessionExerciseEntity(
            sessionId = SESSION_ID, exerciseId = chinUpId, exerciseOrder = 0,
            targetSets = 1, targetReps = 7, targetWeightKg = 12.5,
            restBetweenSetsSeconds = 101, notes = "Occurrence note",
        ))
        initial.workoutSessionDao().insertSets(listOf(RecordedSetEntity(
            sessionExerciseId = rowId, setOrder = 0, setType = "NORMAL", reps = 7,
            weightKg = 82.5, durationSeconds = 23, rpe = 8.0, restTakenSeconds = 99,
            distanceMeters = 12.0, notes = "Recorded note", bodyweightKg = 70.0,
        )))
        initial.workoutSessionDao().insertPlannedSetTargets(listOf(SessionPlannedSetTargetEntity(
            sessionExerciseId = rowId, setOrder = 0, setType = "NORMAL", targetReps = 7,
        )))
        val beforeRows = initial.workoutSessionDao().getExercisesForSession(SESSION_ID)
        val beforeSets = initial.workoutSessionDao().getSetsForExercise(rowId)
        val beforeTargets = initial.workoutSessionDao().getPlannedSetTargetsForExercise(rowId)
        val beforeTemplate = initial.workoutTemplateDao().getExercisesForTemplate(TEMPLATE_ID)
        val beforeSession = initial.workoutSessionDao().getSessionById(SESSION_ID) ?: error("Missing seeded history")
        // Use the same coordinator for cache and exercise writes, as production does.
        val coordinator = UserDataWriteCoordinator()
        val cache = AnalyticsCacheRepositoryImpl(initial.analyticsCacheDao(), coordinator)
        cache.put("old-muscle-heat", "stale payload")
        val repository = ExerciseRepositoryImpl(initial.exerciseDao(), analyticsCacheRepository = cache, writeCoordinator = coordinator)

        repository.getAllExercises().first()

        val refreshed = initial.exerciseDao().getExerciseById(chinUpId) ?: error("Missing chin-up")
        assertEquals(
            setOf(MuscleGroup.BICEPS, MuscleGroup.FOREARMS, MuscleGroup.SHOULDERS, MuscleGroup.BACK),
            refreshed.toDomain().secondaryMuscleGroups,
        )
        assertEquals(MuscleGroup.LATS, refreshed.toDomain().primaryMuscleGroup)
        mapOf(
            "builtin-machine-hip-adduction" to MuscleGroup.ADDUCTORS,
            "builtin-hip-flexor-stretch" to MuscleGroup.HIP_FLEXORS,
            "builtin-tibialis-raise" to MuscleGroup.TIBIALIS_ANTERIOR,
        ).forEach { (id, muscle) ->
            assertEquals(muscle, initial.exerciseDao().getExerciseById(id)?.toDomain()?.primaryMuscleGroup)
        }
        mapOf(
            "builtin-wrist-roller" to Equipment.WRIST_ROLLER,
            "builtin-battle-ropes" to Equipment.BATTLE_ROPES,
            "builtin-outdoor-cycling" to Equipment.BICYCLE,
            "builtin-jump-rope" to Equipment.JUMP_ROPE,
            "builtin-sled-push" to Equipment.SLED,
        ).forEach { (id, equipment) ->
            assertEquals(setOf(equipment), initial.exerciseDao().getExerciseById(id)?.toDomain()?.equipment)
        }
        assertEquals(NOW, refreshed.createdAt)
        assertEquals(NOW, refreshed.updatedAt)
        // The untouched primary muscle follows the catalog; edited fields stay.
        assertEquals(edited.copy(primaryMuscleGroup = MuscleGroup.LATS.name), initial.exerciseDao().getExerciseById(editedId))
        assertEquals(custom, initial.exerciseDao().getExerciseById(EXERCISE_ID))
        assertTrue(!initial.exerciseDao().getExerciseById("builtin-seal-row")?.description.isNullOrBlank())
        assertEquals(beforeRows, initial.workoutSessionDao().getExercisesForSession(SESSION_ID))
        assertEquals(beforeSets, initial.workoutSessionDao().getSetsForExercise(rowId))
        assertEquals(beforeTargets, initial.workoutSessionDao().getPlannedSetTargetsForExercise(rowId))
        assertEquals(beforeTemplate, initial.workoutTemplateDao().getExercisesForTemplate(TEMPLATE_ID))
        val afterSession = initial.workoutSessionDao().getSessionById(SESSION_ID) ?: error("Missing history")
        assertTrue(afterSession.version > beforeSession.version)
        assertEquals(beforeSession.copy(version = afterSession.version), afterSession)
        assertEquals(null, cache.get("old-muscle-heat"))
        val correctedCatalog = initial.exerciseDao().getExercisesSnapshot().associateBy { it.id }
        initial.close()

        val reopened = DatabaseFactory(context).create().also { database = it }
        assertEquals(correctedCatalog, reopened.exerciseDao().getExercisesSnapshot().associateBy { it.id })
        assertEquals(beforeSets, reopened.workoutSessionDao().getSetsForExercise(rowId))
        val reopenedCache = AnalyticsCacheRepositoryImpl(reopened.analyticsCacheDao())
        reopenedCache.put("current-muscle-heat", "current payload")

        ExerciseRepositoryImpl(reopened.exerciseDao(), analyticsCacheRepository = reopenedCache).getAllExercises().first()

        assertEquals(correctedCatalog, reopened.exerciseDao().getExercisesSnapshot().associateBy { it.id })
        assertEquals(afterSession, reopened.workoutSessionDao().getSessionById(SESSION_ID))
        assertEquals(beforeRows, reopened.workoutSessionDao().getExercisesForSession(SESSION_ID))
        assertEquals(beforeSets, reopened.workoutSessionDao().getSetsForExercise(rowId))
        assertEquals(beforeTargets, reopened.workoutSessionDao().getPlannedSetTargetsForExercise(rowId))
        assertEquals(beforeTemplate, reopened.workoutTemplateDao().getExercisesForTemplate(TEMPLATE_ID))
        assertEquals("current payload", reopenedCache.get("current-muscle-heat"))
    }

    @Test
    @Suppress("LongMethod")
    fun mergingCoexistingSessionExercisesRetainsDistinctRowsAndData() = runBlocking {
        val database = DatabaseFactory(context).create().also { this@ExercisePersistenceTest.database = it }
        val target = Exercise(id = TARGET_EXERCISE_ID, name = "Barbell Bench Press", createdAt = NOW, updatedAt = NOW)
        val source = Exercise(id = SOURCE_EXERCISE_ID, name = "Bench Press", createdAt = NOW, updatedAt = NOW)
        database.exerciseDao().insertExercises(listOf(target.toEntity(), source.toEntity()))
        database.workoutSessionDao().insertSession(
            WorkoutSessionEntity(
                sessionId = SESSION_ID,
                templateId = null,
                templateNameSnapshot = null,
                name = "Push",
                description = null,
                startedAt = NOW,
                endedAt = NOW,
                status = "COMPLETED",
                notes = null,
                version = 1,
            ),
        )
        val targetRowId = database.workoutSessionDao().insertExercise(
            SessionExerciseEntity(
                sessionId = SESSION_ID,
                exerciseId = TARGET_EXERCISE_ID,
                exerciseOrder = 0,
                targetSets = 3,
                targetReps = 8,
                targetWeightKg = 80.0,
                restBetweenSetsSeconds = 120,
                notes = "Canonical note",
            ),
        )
        val sourceRowId = database.workoutSessionDao().insertExercise(
            SessionExerciseEntity(
                sessionId = SESSION_ID,
                exerciseId = SOURCE_EXERCISE_ID,
                exerciseOrder = 1,
                targetSets = 2,
                targetReps = 10,
                targetWeightKg = 35.0,
                restBetweenSetsSeconds = 90,
                notes = "Imported note",
            ),
        )
        database.workoutSessionDao().insertSets(
            listOf(
                RecordedSetEntity(
                    sessionExerciseId = targetRowId,
                    setOrder = 0,
                    setType = "NORMAL",
                    reps = 8,
                    weightKg = 80.0,
                    durationSeconds = null,
                    rpe = 8.0,
                    restTakenSeconds = 120,
                    distanceMeters = null,
                    notes = "Canonical set",
                ),
                RecordedSetEntity(
                    sessionExerciseId = sourceRowId,
                    setOrder = 0,
                    setType = "DROP",
                    reps = 10,
                    weightKg = 35.0,
                    durationSeconds = null,
                    rpe = null,
                    restTakenSeconds = 90,
                    distanceMeters = null,
                    notes = "Imported set",
                ),
            ),
        )
        database.workoutSessionDao().insertPlannedSetTargets(
            listOf(
                SessionPlannedSetTargetEntity(
                    sessionExerciseId = targetRowId,
                    setOrder = 0,
                    setType = "NORMAL",
                    targetReps = 8,
                ),
                SessionPlannedSetTargetEntity(
                    sessionExerciseId = sourceRowId,
                    setOrder = 0,
                    setType = "DROP",
                    targetReps = 10,
                ),
            ),
        )

        val beforeExercises = database.workoutSessionDao().getExercisesForSession(SESSION_ID)
        val beforeSets = beforeExercises.flatMap { database.workoutSessionDao().getSetsForExercise(it.id) }
        val beforeTargets = beforeExercises.flatMap {
            database.workoutSessionDao().getPlannedSetTargetsForExercise(it.id)
        }

        val result = ExerciseRepositoryImpl(database.exerciseDao()).mergeExercises(
            sourceExerciseId = SOURCE_EXERCISE_ID,
            targetExerciseId = TARGET_EXERCISE_ID,
        )

        assertTrue(result is AppResult.Success)
        assertEquals(null, database.exerciseDao().getExerciseById(SOURCE_EXERCISE_ID))
        val afterExercises = database.workoutSessionDao().getExercisesForSession(SESSION_ID)
        assertEquals(
            beforeExercises.map { it.copy(exerciseId = TARGET_EXERCISE_ID) },
            afterExercises,
        )
        assertEquals(beforeSets, afterExercises.flatMap { database.workoutSessionDao().getSetsForExercise(it.id) })
        assertEquals(
            beforeTargets,
            afterExercises.flatMap { database.workoutSessionDao().getPlannedSetTargetsForExercise(it.id) },
        )
    }

    @Test
    @Suppress("LongMethod")
    fun mergingCoexistingTemplateExercisesRetainsDistinctRowsAndData() = runBlocking {
        val database = DatabaseFactory(context).create().also { this@ExercisePersistenceTest.database = it }
        val target = Exercise(id = TARGET_EXERCISE_ID, name = "Barbell Bench Press", createdAt = NOW, updatedAt = NOW)
        val source = Exercise(id = SOURCE_EXERCISE_ID, name = "Bench Press", createdAt = NOW, updatedAt = NOW)
        database.exerciseDao().insertExercises(listOf(target.toEntity(), source.toEntity()))
        database.workoutTemplateDao().insertTemplate(
            WorkoutTemplateEntity(TEMPLATE_ID, "Push", null, null, null),
        )
        database.workoutTemplateDao().insertExercises(
            listOf(
                TemplateExerciseEntity(
                    templateId = TEMPLATE_ID,
                    exerciseId = TARGET_EXERCISE_ID,
                    exerciseOrder = 0,
                    targetSets = 3,
                    targetReps = 8,
                    targetWeightKg = 80.0,
                    restBetweenSetsSeconds = 120,
                    notes = "Canonical note",
                ),
                TemplateExerciseEntity(
                    templateId = TEMPLATE_ID,
                    exerciseId = SOURCE_EXERCISE_ID,
                    exerciseOrder = 1,
                    targetSets = 2,
                    targetReps = 10,
                    targetWeightKg = 35.0,
                    restBetweenSetsSeconds = 90,
                    notes = "Imported note",
                ),
            ),
        )
        database.workoutTemplateDao().insertSetTargets(
            listOf(
                TemplateSetTargetEntity(
                    templateId = TEMPLATE_ID,
                    exerciseOrder = 0,
                    setOrder = 0,
                    setType = "NORMAL",
                    targetReps = 8,
                ),
                TemplateSetTargetEntity(
                    templateId = TEMPLATE_ID,
                    exerciseOrder = 1,
                    setOrder = 0,
                    setType = "DROP",
                    targetReps = 10,
                ),
            ),
        )

        val beforeExercises = database.workoutTemplateDao().getExercisesForTemplate(TEMPLATE_ID)
        val beforeTargets = database.workoutTemplateDao().getSetTargetsForTemplate(TEMPLATE_ID)

        val result = ExerciseRepositoryImpl(database.exerciseDao()).mergeExercises(
            sourceExerciseId = SOURCE_EXERCISE_ID,
            targetExerciseId = TARGET_EXERCISE_ID,
        )

        assertTrue(result is AppResult.Success)
        assertEquals(null, database.exerciseDao().getExerciseById(SOURCE_EXERCISE_ID))
        assertEquals(
            beforeExercises.map { it.copy(exerciseId = TARGET_EXERCISE_ID) },
            database.workoutTemplateDao().getExercisesForTemplate(TEMPLATE_ID),
        )
        assertEquals(beforeTargets, database.workoutTemplateDao().getSetTargetsForTemplate(TEMPLATE_ID))
    }

    private companion object {
        const val DATABASE_NAME = "kinetic_v1.db"
        const val EXERCISE_ID = "exercise-reference"
        const val TARGET_EXERCISE_ID = "target-exercise"
        const val SOURCE_EXERCISE_ID = "source-exercise"
        const val TEMPLATE_ID = "template-reference"
        const val SESSION_ID = "session-reference"
        val NOW = Instant.parse("2026-06-01T08:05:00Z")
    }
}
