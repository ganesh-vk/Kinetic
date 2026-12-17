package app.kinetic.workout.presentation.exercise

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.Equipment
import app.kinetic.workout.domain.repository.ExerciseRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ImportExerciseCleanupScreenModelTest {
    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `creating an exercise from import cleanup persists it and merges the imported source`() = runTest {
        val imported = Exercise(
            id = "hevy-exercise-pulldown",
            name = "Lat Pulldown (Cable)",
        )
        val catalogExercise = Exercise(id = "builtin-row", name = "Barbell Row")
        val repository = FakeImportExerciseRepository(listOf(imported, catalogExercise))
        val screenModel = ImportExerciseCleanupScreenModel(repository)
        advanceUntilIdle()

        val created = Exercise(id = "custom-pulldown", name = "Kneeling Pulldown")
        screenModel.createAndMerge(imported.id, created)
        advanceUntilIdle()

        assertEquals(listOf(created), repository.createdExercises)
        assertEquals(imported.id to created.id, repository.mergeCalls.single())
        assertTrue(screenModel.state.value.reviews.isEmpty())
        assertTrue(screenModel.state.value.catalogExercises.any { it.id == created.id })
        assertEquals(
            "Merged into ${created.name}; imported names were saved as aliases",
            screenModel.state.value.message,
        )
        screenModel.onDispose()
    }

    @Test
    fun `duplicate create and merge is blocked before coroutine dispatch`() = runTest {
        val imported = Exercise(id = "hevy-exercise-pulldown", name = "Pulldown")
        val repository = FakeImportExerciseRepository(listOf(imported))
        val screenModel = ImportExerciseCleanupScreenModel(repository)
        advanceUntilIdle()
        val created = Exercise(id = "custom-pulldown", name = "Kneeling Pulldown")

        screenModel.createAndMerge(imported.id, created)
        screenModel.createAndMerge(imported.id, created)

        assertEquals(imported.id, screenModel.state.value.mergingExerciseId)
        advanceUntilIdle()
        assertEquals(listOf(created), repository.createdExercises)
        assertEquals(listOf(imported.id to created.id), repository.mergeCalls)
        screenModel.onDispose()
    }

    @Test
    fun `failed merge keeps the imported exercise available for retry`() = runTest {
        val imported = Exercise(id = "hevy-exercise-pulldown", name = "Pulldown")
        val catalogExercise = Exercise(id = "builtin-pulldown", name = "Lat Pulldown")
        val repository = FakeImportExerciseRepository(listOf(imported, catalogExercise)).apply {
            failMerge = true
        }
        val screenModel = ImportExerciseCleanupScreenModel(repository)
        advanceUntilIdle()

        screenModel.merge(imported.id, catalogExercise.id)
        advanceUntilIdle()

        assertEquals(imported.id, screenModel.state.value.reviews.single().exercise.id)
        assertEquals("Exercise could not be merged", screenModel.state.value.message)
        assertEquals(true, screenModel.state.value.isMessageError)
        assertEquals(null, screenModel.state.value.mergingExerciseId)
        screenModel.onDispose()
    }

    @Test
    fun `tracking type merge rejection is flagged as an error and success is not`() = runTest {
        val imported = Exercise(id = "hevy-exercise-pulldown", name = "Pulldown")
        val catalogExercise = Exercise(id = "builtin-pulldown", name = "Lat Pulldown")
        val repository = FakeImportExerciseRepository(listOf(imported, catalogExercise)).apply {
            mergeError = DomainError.ExerciseError.IncompatibleTrackingType
        }
        val screenModel = ImportExerciseCleanupScreenModel(repository)
        advanceUntilIdle()

        screenModel.merge(imported.id, catalogExercise.id)
        advanceUntilIdle()
        assertEquals("Tracking types must match before merging", screenModel.state.value.message)
        assertEquals(true, screenModel.state.value.isMessageError)

        repository.mergeError = null
        screenModel.merge(imported.id, catalogExercise.id)
        advanceUntilIdle()
        assertEquals(false, screenModel.state.value.isMessageError)
        screenModel.onDispose()
    }

    @Test
    fun `misspelled dumbbell import never suggests barbell exercise`() = runTest {
        val imported = Exercise(id = "hevy-exercise-incline", name = "INCLINE DUMBELL PRESS")
        val barbell = Exercise(
            id = "incline-barbell",
            name = "Incline Barbell Bench Press",
            aliases = listOf("Incline Bench Press"),
            equipment = setOf(Equipment.BARBELL),
        )
        val dumbbell = Exercise(
            id = "incline-dumbbell",
            name = "Incline Dumbbell Press",
            equipment = setOf(Equipment.DUMBBELL),
        )
        val screenModel = ImportExerciseCleanupScreenModel(
            FakeImportExerciseRepository(listOf(imported, barbell, dumbbell)),
        )
        advanceUntilIdle()

        assertEquals("incline-dumbbell", screenModel.state.value.reviews.single().suggestedMatch?.id)
        screenModel.onDispose()
    }

    @Test
    fun `cleanup does not suggest incompatible tracking types`() = runTest {
        val imported = Exercise(
            id = "hevy-exercise-hold", name = "Hold",
            trackingType = app.kinetic.workout.domain.model.ExerciseTrackingType.DURATION,
        )
        val screenModel = ImportExerciseCleanupScreenModel(
            FakeImportExerciseRepository(listOf(imported, Exercise(id = "hold", name = "Hold"))),
        )
        advanceUntilIdle()

        assertEquals(null, screenModel.state.value.reviews.single().suggestedMatch)
        screenModel.onDispose()
    }
}

private class FakeImportExerciseRepository(
    initialExercises: List<Exercise>,
) : ExerciseRepository {
    private val exercises = MutableStateFlow(initialExercises)
    val createdExercises = mutableListOf<Exercise>()
    val mergeCalls = mutableListOf<Pair<String, String>>()
    var failMerge = false
    var mergeError: DomainError? = null

    override fun getAllExercises(): Flow<List<Exercise>> = exercises

    override suspend fun getExerciseById(id: String): AppResult<Exercise> =
        exercises.value.firstOrNull { it.id == id }?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.ExerciseError.NotFound)

    override suspend fun searchExercises(query: String): List<Exercise> = emptyList()

    override suspend fun createExercise(exercise: Exercise): AppResult<Unit> {
        createdExercises += exercise
        exercises.value = (exercises.value + exercise).distinctBy { it.id }
        return AppResult.Success(Unit)
    }

    override suspend fun updateExercise(exercise: Exercise): AppResult<Unit> = AppResult.Success(Unit)

    override suspend fun mergeExercises(sourceExerciseId: String, targetExerciseId: String): AppResult<Exercise> {
        mergeCalls += sourceExerciseId to targetExerciseId
        if (failMerge) return AppResult.Error(DomainError.ExerciseError.NotFound)
        mergeError?.let { return AppResult.Error(it) }
        val source = exercises.value.first { it.id == sourceExerciseId }
        val target = exercises.value.first { it.id == targetExerciseId }
        val merged = target.copy(aliases = (target.aliases + source.name + source.aliases).distinct())
        exercises.value = exercises.value
            .filterNot { it.id == sourceExerciseId || it.id == targetExerciseId } + merged
        return AppResult.Success(merged)
    }

    override suspend fun deleteExercise(exercise: Exercise): AppResult<Unit> = AppResult.Success(Unit)
}
