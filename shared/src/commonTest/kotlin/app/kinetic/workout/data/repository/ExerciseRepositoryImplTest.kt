package app.kinetic.workout.data.repository

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.data.local.dao.ExerciseDao
import app.kinetic.workout.data.local.entity.ExerciseEntity
import app.kinetic.workout.data.mapper.toEntity
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseTrackingType
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.data.exercise.BuiltInExerciseDatabase
import app.kinetic.workout.data.mapper.toDomain
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.repository.AnalyticsCacheRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.datetime.Instant

class ExerciseRepositoryImplTest {
    @Test
    fun `catalog search uses ranked typo and alias matching without rewriting definitions`() = kotlinx.coroutines.test.runTest {
        val bench = Exercise("bench", "Bench Press", aliases = listOf("Chest Press"))
        val incline = Exercise("incline", "Incline Bench Press")
        val dao = FakeExerciseDao(incline.toEntity(), bench.toEntity())
        val repository = ExerciseRepositoryImpl(dao)
        val before = dao.rows.value
        assertEquals(listOf(bench, incline), repository.searchExercises("becnh press"))
        assertEquals(listOf(bench), repository.searchExercises("chest pres"))
        assertEquals(before, dao.rows.value)
    }

    @Test
    fun `create storage failures are not conflicts and diagnostics exclude private exception values`() = kotlinx.coroutines.test.runTest {
        val dao = object : ExerciseDao by FakeExerciseDao() {
            override suspend fun insertExercise(exercise: ExerciseEntity) {
                error("private notes and photo data")
            }
        }
        val logger = app.kinetic.workout.core.logging.RecordingRepositoryLogger()
        val repository = ExerciseRepositoryImpl(dao, logger = logger)
        assertEquals(AppResult.Error(DomainError.StorageError), repository.createExercise(Exercise("id", "Private name")))
        assertEquals(listOf("Failed to create exercise (IllegalStateException)"), logger.messages)
        assertEquals(listOf<Throwable?>(null), logger.throwables)
    }
    @Test
    fun `catalog seeding adds missing built-ins without overwriting existing exercises`() = kotlinx.coroutines.test.runTest {
        val customized = Exercise(id = "builtin-barbell-back-squat", name = "My Squat").toEntity()
        val dao = FakeExerciseDao(customized)

        ExerciseRepositoryImpl(dao).getAllExercises().first()

        assertEquals("My Squat", dao.rows.value.getValue(customized.id).name)
        assertTrue("builtin-incline-dumbbell-press" in dao.rows.value)
        assertTrue("builtin-smith-bench-press" in dao.rows.value)
    }

    @Test
    fun `existing catalog refresh is persisted once and invalidates muscle analytics without replacing user data`() = kotlinx.coroutines.test.runTest {
        val previous = BuiltInExerciseDatabase.previousExercises.first { it.id == "builtin-chin-ups" }
            .copy(defaultRestSeconds = 11, weightUnitOverride = WeightUnit.LBS).toEntity()
        val customized = Exercise("custom", "My exercise", description = "Personal notes").toEntity()
        val dao = FakeExerciseDao(previous, customized)
        var invalidations = 0
        val analytics = object : AnalyticsCacheRepository {
            override suspend fun get(cacheKey: String): String? = null
            override suspend fun put(cacheKey: String, payload: String) = Unit
            override suspend fun invalidate() { invalidations++ }
        }
        val repository = ExerciseRepositoryImpl(dao, analyticsCacheRepository = analytics)

        repository.getAllExercises().first()

        val refreshed = dao.rows.value.getValue(previous.id)
        assertEquals(MuscleGroup.LATS, refreshed.toDomain().primaryMuscleGroup)
        assertTrue(MuscleGroup.BACK in refreshed.toDomain().secondaryMuscleGroups)
        assertEquals(11, refreshed.defaultRestSeconds)
        assertEquals("LBS", refreshed.weightUnitOverride)
        assertEquals(previous.createdAt, refreshed.createdAt)
        assertEquals(previous.updatedAt, refreshed.updatedAt)
        assertEquals(customized, dao.rows.value.getValue(customized.id))
        assertEquals(null, dao.sessionReferenceChange)
        assertEquals(null, dao.templateReferenceChange)
        assertEquals(1, invalidations)
        val after = dao.rows.value
        val writes = dao.insertBatchCount

        repository.getAllExercises().first()

        assertEquals(after, dao.rows.value)
        assertEquals(writes, dao.insertBatchCount)
        assertEquals(1, invalidations)
    }

    @Test
    fun `refresh retains customized muscle tags and only fills untouched catalog fields`() = kotlinx.coroutines.test.runTest {
        val previous = BuiltInExerciseDatabase.previousExercises.first { it.id == "builtin-chin-ups" }
        val customTags = setOf(MuscleGroup.BICEPS)
        val edited = previous.copy(secondaryMuscleGroups = customTags).toEntity()
        val expansion = BuiltInExerciseDatabase.previousExercises.first { it.id == "builtin-seal-row" }.toEntity()
        val dao = FakeExerciseDao(edited, expansion)

        ExerciseRepositoryImpl(dao).getAllExercises().first()

        // Only the untouched primary muscle follows the catalog; the edited tags stay.
        assertEquals(edited.copy(primaryMuscleGroup = MuscleGroup.LATS.name), dao.rows.value.getValue(edited.id))
        assertTrue(!dao.rows.value.getValue(expansion.id).description.isNullOrBlank())
        assertTrue(MuscleGroup.LATS in dao.rows.value.getValue(expansion.id).toDomain().secondaryMuscleGroups)
    }

    @Test
    fun `old persisted muscle and equipment approximations receive enum corrections without rewriting preferences`() = kotlinx.coroutines.test.runTest {
        val ids = setOf(
            "builtin-machine-hip-adduction", "builtin-butterfly-stretch", "builtin-hip-flexor-stretch", "builtin-tibialis-raise",
            "builtin-wrist-roller", "builtin-battle-ropes", "builtin-outdoor-cycling", "builtin-jump-rope", "builtin-sled-push",
        )
        val original = BuiltInExerciseDatabase.previousExercises.filter { it.id in ids }
            .map { it.copy(defaultRestSeconds = 13, weightUnitOverride = WeightUnit.LBS).toEntity() }
        val dao = FakeExerciseDao(*original.toTypedArray())
        val repository = ExerciseRepositoryImpl(dao)

        repository.getAllExercises().first()

        original.forEach { before ->
            val expected = BuiltInExerciseDatabase.exercises.first { it.id == before.id }.toEntity()
                .copy(defaultRestSeconds = before.defaultRestSeconds, weightUnitOverride = before.weightUnitOverride)
            assertEquals(expected, dao.rows.value.getValue(before.id), before.id)
        }
        val refreshed = dao.rows.value
        repository.getAllExercises().first()
        assertEquals(refreshed, dao.rows.value)
    }

    @Test
    fun `update persists the exercise weight unit override`() = kotlinx.coroutines.test.runTest {
        val existing = Exercise(id = "exercise", name = "Bench Press")
        val dao = FakeExerciseDao(existing.toEntity())
        val repository = ExerciseRepositoryImpl(dao)

        val result = repository.updateExercise(existing.copy(weightUnitOverride = WeightUnit.LBS))

        assertIs<AppResult.Success<Unit>>(result)
        assertEquals("LBS", dao.rows.value.getValue(existing.id).weightUnitOverride)
        assertEquals(
            WeightUnit.LBS,
            assertIs<AppResult.Success<Exercise>>(repository.getExerciseById(existing.id)).data.weightUnitOverride,
        )
    }

    @Test
    fun `update rejects tracking type changes once sets are recorded`() = kotlinx.coroutines.test.runTest {
        val existing = Exercise(id = "exercise", name = "Bench Press")
        val dao = FakeExerciseDao(existing.toEntity()).apply { recordedSets = 1 }
        val repository = ExerciseRepositoryImpl(dao)

        val result = repository.updateExercise(existing.copy(trackingType = ExerciseTrackingType.DURATION))

        assertEquals(DomainError.ExerciseError.IncompatibleTrackingType, assertIs<AppResult.Error>(result).error)
        assertEquals("WEIGHT_REPS", dao.rows.value.getValue(existing.id).trackingType)
        dao.recordedSets = 0
        assertIs<AppResult.Success<Unit>>(repository.updateExercise(existing.copy(trackingType = ExerciseTrackingType.DURATION)))
    }

    @Test
    fun `merge retargets references deletes source and preserves imported names as aliases`() =
        kotlinx.coroutines.test.runTest {
            val target = Exercise(
                id = "builtin-bench",
                name = "Barbell Bench Press",
                aliases = listOf("Barbell Press"),
            )
            val source = Exercise(
                id = "hevy-exercise-bench-press",
                name = "Bench Press (Barbell)",
                aliases = listOf("Imported Bench"),
            )
            val dao = FakeExerciseDao(target.toEntity(), source.toEntity())
            val repository = ExerciseRepositoryImpl(dao)

            val result = repository.mergeExercises(source.id, target.id)

            val merged = assertIs<AppResult.Success<Exercise>>(result).data
            assertEquals(
                listOf("Barbell Press", "Bench Press (Barbell)", "Imported Bench"),
                merged.aliases,
            )
            assertEquals(source.id to target.id, dao.sessionReferenceChange)
            assertEquals(source.id to target.id, dao.templateReferenceChange)
            assertFalse(source.id in dao.rows.value)
            assertTrue(target.id in dao.rows.value)
        }

    @Test
    fun `merge retargets coexisting session occurrences`() = kotlinx.coroutines.test.runTest {
        val target = Exercise(id = "target", name = "Target")
        val source = Exercise(id = "source", name = "Source")
        val dao = FakeExerciseDao(target.toEntity(), source.toEntity()).apply {
            sessionsContainingBoth = 1
        }

        val result = ExerciseRepositoryImpl(dao).mergeExercises(source.id, target.id)

        assertIs<AppResult.Success<Exercise>>(result)
        assertFalse(source.id in dao.rows.value)
        assertEquals(source.id to target.id, dao.sessionReferenceChange)
    }

    @Test
    fun `merge retargets coexisting template occurrences`() = kotlinx.coroutines.test.runTest {
        val target = Exercise(id = "target", name = "Target")
        val source = Exercise(id = "source", name = "Source")
        val dao = FakeExerciseDao(target.toEntity(), source.toEntity()).apply {
            templatesContainingBoth = 1
        }

        val result = ExerciseRepositoryImpl(dao).mergeExercises(source.id, target.id)

        assertIs<AppResult.Success<Exercise>>(result)
        assertFalse(source.id in dao.rows.value)
        assertEquals(source.id to target.id, dao.templateReferenceChange)
    }

    @Test
    fun `merge rejects exercises with incompatible tracking types`() = kotlinx.coroutines.test.runTest {
        val target = Exercise(id = "target", name = "Target")
        val source = Exercise(
            id = "source",
            name = "Source",
            trackingType = ExerciseTrackingType.DURATION,
        )
        val dao = FakeExerciseDao(target.toEntity(), source.toEntity())

        val result = ExerciseRepositoryImpl(dao).mergeExercises(source.id, target.id)

        assertEquals(
            AppResult.Error(DomainError.ExerciseError.IncompatibleTrackingType),
            result,
        )
        assertTrue(source.id in dao.rows.value)
        assertEquals(null, dao.sessionReferenceChange)
        assertEquals(null, dao.templateReferenceChange)
    }
}

private class FakeExerciseDao(vararg exercises: ExerciseEntity) : ExerciseDao {
    override suspend fun advanceSessionVersions(exerciseId: String) = Unit
    val rows = MutableStateFlow(exercises.associateBy { it.id })
    var sessionReferenceChange: Pair<String, String>? = null
    var templateReferenceChange: Pair<String, String>? = null
    var sessionsContainingBoth = 0
    var templatesContainingBoth = 0
    var insertBatchCount = 0
    var recordedSets = 0

    override fun getAllExercises(): Flow<List<ExerciseEntity>> =
        MutableStateFlow(rows.value.values.toList())

    override suspend fun getExercisesSnapshot(): List<ExerciseEntity> = rows.value.values.toList()

    override suspend fun getExerciseById(id: String): ExerciseEntity? = rows.value[id]

    override suspend fun getExerciseCount(): Int = rows.value.size

    override suspend fun getExerciseIds(): List<String> = rows.value.keys.toList()

    override suspend fun searchExercises(query: String): List<ExerciseEntity> =
        rows.value.values.filter { it.name.contains(query, ignoreCase = true) }

    override suspend fun insertExerciseRaw(exercise: ExerciseEntity) {
        rows.value = rows.value + (exercise.id to exercise)
    }

    override suspend fun insertExercisesRaw(exercises: List<ExerciseEntity>) {
        insertBatchCount++
        rows.value = rows.value + exercises.associateBy { it.id }
    }

    override suspend fun replaceSessionExerciseReferencesRaw(sourceExerciseId: String, targetExerciseId: String) {
        sessionReferenceChange = sourceExerciseId to targetExerciseId
    }

    override suspend fun replaceTemplateExerciseReferences(sourceExerciseId: String, targetExerciseId: String) {
        templateReferenceChange = sourceExerciseId to targetExerciseId
    }

    override suspend fun countSessionsContainingBoth(sourceExerciseId: String, targetExerciseId: String) =
        sessionsContainingBoth

    override suspend fun countTemplatesContainingBoth(sourceExerciseId: String, targetExerciseId: String) =
        templatesContainingBoth

    override suspend fun countRecordedSets(exerciseId: String) = recordedSets

    override suspend fun countRecordedSetsOutsideSession(exerciseId: String, sessionId: String) = recordedSets

    override suspend fun deleteExerciseByIdRaw(exerciseId: String) {
        rows.value = rows.value - exerciseId
    }

    override suspend fun updateAliasesRaw(exerciseId: String, aliasesJson: String, updatedAt: Instant) {
        val exercise = rows.value.getValue(exerciseId)
        rows.value = rows.value + (
            exerciseId to exercise.copy(
                aliasesJson = aliasesJson,
                updatedAt = updatedAt,
            )
        )
    }

    override suspend fun deleteExercise(exercise: ExerciseEntity) {
        rows.value = rows.value - exercise.id
    }
}
