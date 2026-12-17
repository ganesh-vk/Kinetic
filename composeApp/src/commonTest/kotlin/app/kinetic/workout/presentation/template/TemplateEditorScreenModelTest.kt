package app.kinetic.workout.presentation.template

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.ExperienceLevel
import app.kinetic.workout.domain.model.User
import app.kinetic.workout.domain.model.preferences.KineticPreferences
import app.kinetic.workout.domain.model.preferences.RestDurationSource
import app.kinetic.workout.domain.model.preferences.TimerPreferences
import app.kinetic.workout.domain.repository.UserRepository
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.domain.usecase.user.GetUserUseCase
import app.kinetic.workout.domain.usecase.user.ObserveUserUseCase
import app.kinetic.workout.domain.usecase.user.SaveUserUseCase
import app.kinetic.workout.domain.usecase.user.UpdatePreferencesUseCase
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import app.kinetic.workout.domain.usecase.ExerciseUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.exercise.CreateExerciseUseCase
import app.kinetic.workout.domain.usecase.exercise.GetAllExercisesUseCase
import app.kinetic.workout.domain.usecase.exercise.GetExerciseByIdUseCase
import app.kinetic.workout.domain.usecase.exercise.SearchExercisesUseCase
import app.kinetic.workout.domain.usecase.template.CreateTemplateUseCase
import app.kinetic.workout.domain.usecase.template.DeleteTemplateUseCase
import app.kinetic.workout.domain.usecase.template.GetAllTemplatesUseCase
import app.kinetic.workout.domain.usecase.template.GetTemplateByIdUseCase
import app.kinetic.workout.domain.usecase.template.UpdateTemplateUseCase
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class TemplateEditorScreenModelTest {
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
    fun `template rest controls follow the rest duration preference`() = runTest {
        val user = MutableStateFlow<User?>(restUser(RestDurationSource.EXERCISE))
        val users = object : UserRepository {
            override fun observeUser(): Flow<User?> = user
            override suspend fun getUser(): AppResult<User> = AppResult.Error(DomainError.UserError.NotFound)
            override suspend fun saveUser(user: User): AppResult<User> = AppResult.Success(user)
            override suspend fun updatePreferences(preferences: KineticPreferences): AppResult<User> =
                AppResult.Error(DomainError.UserError.NotFound)
        }
        val model = TemplateEditorScreenModel(
            templateUseCases(FakeTemplateRepository()),
            exerciseUseCases(FakeExerciseRepository(emptyList())),
            UserUseCases(GetUserUseCase(users), ObserveUserUseCase(users), SaveUserUseCase(users), UpdatePreferencesUseCase(users)),
        )
        model.load(null)
        advanceUntilIdle()
        assertFalse(model.state.value.restPerTemplate)
        user.value = restUser(RestDurationSource.TEMPLATE)
        advanceUntilIdle()
        assertTrue(model.state.value.restPerTemplate)
        model.onDispose()
    }

    private fun restUser(source: RestDurationSource) = User(
        id = "user", username = null, displayName = "User", firstName = null, lastName = null, bio = null,
        profilePhotoUrl = null, birthDate = null, gender = null, experienceLevel = ExperienceLevel.BEGINNER,
        bodyWeight = null, height = null,
        preferences = KineticPreferences(timer = TimerPreferences(restDurationSource = source)),
        createdAt = Instant.fromEpochMilliseconds(0), updatedAt = Instant.fromEpochMilliseconds(0), version = 1,
    )

    @Test
    fun `planned zero load saves while negative and nonfinite target updates are rejected`() = runTest {
        val exercise = Exercise("bench", "Bench")
        val repository = FakeTemplateRepository()
        val model = TemplateEditorScreenModel(templateUseCases(repository), exerciseUseCases(FakeExerciseRepository(listOf(exercise))))
        model.load(null)
        advanceUntilIdle()
        model.addExercise(exercise)
        model.updateExerciseTargets(0, null, null, 0.0)
        for (load in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            model.updateExerciseTargets(0, null, null, load)
            assertEquals(0.0, model.state.value.exercises.single().targetWeightKg)
        }
        model.updateName("Zero load")
        model.save {}
        advanceUntilIdle()
        assertEquals(0.0, repository.savedTemplate!!.exercises.single().targetWeightKg)
    }

    @Test
    fun `supersets link consecutive exercises survive swaps and dissolve when an exercise moves out`() = runTest {
        val exercises = listOf("a", "b", "c", "d").map { Exercise(id = "exercise-$it", name = it.uppercase()) }
        val templateRepository = FakeTemplateRepository()
        val model = TemplateEditorScreenModel(templateUseCases(templateRepository), exerciseUseCases(FakeExerciseRepository(exercises)))
        model.load(templateId = null)
        advanceUntilIdle()
        exercises.forEach(model::addExercise)
        fun groups() = model.state.value.exercises.map { it.supersetGroup }

        model.supersetWithNext(0)
        model.supersetWithNext(1)
        assertEquals(listOf(1, 1, 1, null), groups())
        model.swapExercise(1, exercises[3])
        assertEquals(listOf(1, 1, 1, null), groups())

        model.moveExerciseDown(2)
        assertEquals(listOf(1, 1, null, null), groups())
        model.removeFromSuperset(0)
        assertEquals(listOf(null, null, null, null), groups())

        model.supersetWithNext(2)
        model.removeExercise(3)
        assertEquals(listOf(null, null, null), groups())

        model.supersetWithNext(0)
        model.updateName("Superset template")
        model.save {}
        advanceUntilIdle()
        assertEquals(listOf(1, 1, null), templateRepository.savedTemplate?.exercises?.map { it.supersetGroup })
    }

    @Test
    fun `bounded reorder is saved with contiguous template orders`() = runTest {
        val exercises = listOf(
            Exercise(id = "exercise-a", name = "A"),
            Exercise(id = "exercise-b", name = "B"),
            Exercise(id = "exercise-c", name = "C"),
        )
        val templateRepository = FakeTemplateRepository()
        val screenModel = TemplateEditorScreenModel(
            templateUseCases = templateUseCases(templateRepository),
            exerciseUseCases = exerciseUseCases(FakeExerciseRepository(exercises)),
        )

        screenModel.load(templateId = null)
        advanceUntilIdle()
        exercises.forEach(screenModel::addExercise)

        screenModel.reorderExercise(fromIndex = 0, toIndex = 99)
        assertEquals(listOf("exercise-b", "exercise-c", "exercise-a"), screenModel.state.value.exercises.map { it.exercise.id })

        screenModel.updateName("Test template")
        screenModel.save {}
        advanceUntilIdle()

        assertEquals(
            listOf("exercise-b", "exercise-c", "exercise-a"),
            templateRepository.savedTemplate?.exercises?.map { it.exercise.id },
        )
        assertEquals(listOf(1, 2, 3), templateRepository.savedTemplate?.exercises?.map { it.order })
    }

    @Test
    fun `reorder preserves duplicate row identity and saves final order`() = runTest {
        val exercise = Exercise(id = "exercise-a", name = "A")
        val templateRepository = FakeTemplateRepository()
        val screenModel = TemplateEditorScreenModel(
            templateUseCases = templateUseCases(templateRepository),
            exerciseUseCases = exerciseUseCases(FakeExerciseRepository(listOf(exercise))),
        )

        screenModel.load(templateId = null)
        advanceUntilIdle()
        screenModel.addExercise(exercise)
        screenModel.addExercise(exercise)
        screenModel.updateExerciseTargets(index = 0, sets = null, reps = 5, weightKg = null)

        val initialKeys = screenModel.state.value.exerciseKeys
        assertEquals(2, initialKeys.toSet().size)

        screenModel.reorderExercise(fromIndex = 0, toIndex = 1)

        assertEquals(listOf(initialKeys[1], initialKeys[0]), screenModel.state.value.exerciseKeys)
        assertEquals(listOf(10, 5), screenModel.state.value.exercises.map { it.targetReps })

        screenModel.updateName("Duplicate template")
        screenModel.save {}
        advanceUntilIdle()

        assertEquals(listOf("exercise-a", "exercise-a"), templateRepository.savedTemplate?.exercises?.map { it.exercise.id })
        assertEquals(listOf(1, 2), templateRepository.savedTemplate?.exercises?.map { it.order })
        assertEquals(listOf(10, 5), templateRepository.savedTemplate?.exercises?.map { it.targetReps })
    }

    @Test
    fun `reorderExercises with new order keys updates state order and marks dirty`() = runTest {
        val exercises = listOf(
            Exercise(id = "exercise-a", name = "A"),
            Exercise(id = "exercise-b", name = "B"),
            Exercise(id = "exercise-c", name = "C"),
        )
        val templateRepository = FakeTemplateRepository()
        val screenModel = TemplateEditorScreenModel(
            templateUseCases = templateUseCases(templateRepository),
            exerciseUseCases = exerciseUseCases(FakeExerciseRepository(exercises)),
        )

        screenModel.load(templateId = null)
        advanceUntilIdle()
        exercises.forEach(screenModel::addExercise)

        val initialKeys = screenModel.state.value.exerciseKeys
        val reversedKeys = initialKeys.reversed()

        screenModel.reorderExercises(reversedKeys)

        assertEquals(reversedKeys, screenModel.state.value.exerciseKeys)
        assertEquals(listOf("exercise-c", "exercise-b", "exercise-a"), screenModel.state.value.exercises.map { it.exercise.id })
        assertEquals(listOf(1, 2, 3), screenModel.state.value.exercises.map { it.order })
        assertTrue(screenModel.state.value.isDirty)
    }

    @Test
    fun `reorderExercises ignores invalid keys or no-op reorder`() = runTest {
        val exercises = listOf(
            Exercise(id = "exercise-a", name = "A"),
            Exercise(id = "exercise-b", name = "B"),
        )
        val screenModel = TemplateEditorScreenModel(
            templateUseCases = templateUseCases(FakeTemplateRepository()),
            exerciseUseCases = exerciseUseCases(FakeExerciseRepository(exercises)),
        )

        screenModel.load(templateId = null)
        advanceUntilIdle()
        exercises.forEach(screenModel::addExercise)

        val initialKeys = screenModel.state.value.exerciseKeys
        screenModel.reorderExercises(initialKeys)
        assertEquals(initialKeys, screenModel.state.value.exerciseKeys)

        screenModel.reorderExercises(listOf("invalid-1", "invalid-2"))
        assertEquals(initialKeys, screenModel.state.value.exerciseKeys)
    }

    @Test
    fun `adding to a template uses the next persisted order when rows have a gap`() = runTest {
        val exercises = listOf(
            Exercise(id = "exercise-a", name = "A"),
            Exercise(id = "exercise-b", name = "B"),
            Exercise(id = "exercise-c", name = "C"),
        )
        val templateRepository = FakeTemplateRepository(
            loadedTemplate = WorkoutTemplate(
                id = "template-1",
                name = "Gapped template",
                exercises = listOf(
                    ExerciseInTemplate(exercises[0], order = 1),
                    ExerciseInTemplate(exercises[1], order = 3),
                ),
            ),
        )
        val screenModel = TemplateEditorScreenModel(
            templateUseCases = templateUseCases(templateRepository),
            exerciseUseCases = exerciseUseCases(FakeExerciseRepository(exercises)),
        )

        screenModel.load(templateId = "template-1")
        advanceUntilIdle()
        screenModel.addExercise(exercises[2])

        assertEquals(listOf(1, 3, 4), screenModel.state.value.exercises.map { it.order })

        screenModel.save {}
        advanceUntilIdle()

        assertEquals(listOf("exercise-a", "exercise-b", "exercise-c"), templateRepository.savedTemplate?.exercises?.map { it.exercise.id })
        assertEquals(listOf(1, 3, 4), templateRepository.savedTemplate?.exercises?.map { it.order })
    }

    @Test
    fun `loaded template is clean until an editable field changes`() = runTest {
        val exercise = Exercise(id = "exercise-a", name = "A")
        val template = WorkoutTemplate(
            id = "template-1",
            name = "Workout",
            description = "Description",
            exercises = listOf(
                ExerciseInTemplate(
                    exercise = exercise,
                    order = 1,
                    targetSets = 2,
                    targetReps = 8,
                    restBetweenSets = 60.seconds,
                    setTargets = listOf(
                        TemplateSetTarget(order = 1, targetReps = 8),
                        TemplateSetTarget(order = 2, targetReps = 8),
                    ),
                ),
            ),
        )
        val screenModel = templateEditorScreenModel(
            templateRepository = FakeTemplateRepository(loadedTemplate = template),
            exercises = listOf(exercise),
        )

        screenModel.load(templateId = template.id)
        advanceUntilIdle()

        assertFalse(screenModel.state.value.isDirty)

        screenModel.updateName("Updated workout")
        assertTrue(screenModel.state.value.isDirty)
        screenModel.updateName(template.name)
        assertFalse(screenModel.state.value.isDirty)

        screenModel.updateDescription("Updated description")
        assertTrue(screenModel.state.value.isDirty)
        screenModel.updateDescription(template.description.orEmpty())
        assertFalse(screenModel.state.value.isDirty)

        screenModel.updateRestTimer(exerciseIndex = 0, seconds = 90)
        assertTrue(screenModel.state.value.isDirty)
        screenModel.updateRestTimer(exerciseIndex = 0, seconds = 60)
        assertFalse(screenModel.state.value.isDirty)

        screenModel.updateSetType(exerciseIndex = 0, setIndex = 0, setType = SetType.Warmup)
        assertTrue(screenModel.state.value.isDirty)
        screenModel.updateSetType(exerciseIndex = 0, setIndex = 0, setType = SetType.Normal)
        assertFalse(screenModel.state.value.isDirty)

        screenModel.updateSetReps(exerciseIndex = 0, setIndex = 0, reps = 10)
        assertTrue(screenModel.state.value.isDirty)
        screenModel.updateSetReps(exerciseIndex = 0, setIndex = 0, reps = 8)
        assertFalse(screenModel.state.value.isDirty)
    }

    @Test
    fun `structural edits are dirty and returning to the loaded structure is clean`() = runTest {
        val exercises = listOf(
            Exercise(id = "exercise-a", name = "A"),
            Exercise(id = "exercise-b", name = "B"),
        )
        val template = WorkoutTemplate(
            id = "template-1",
            name = "Workout",
            exercises = exercises.mapIndexed { index, exercise ->
                ExerciseInTemplate(exercise = exercise, order = index + 1)
            },
        )
        val screenModel = templateEditorScreenModel(
            templateRepository = FakeTemplateRepository(loadedTemplate = template),
            exercises = exercises,
        )

        screenModel.load(templateId = template.id)
        advanceUntilIdle()
        assertFalse(screenModel.state.value.isDirty)

        screenModel.addSet(exerciseIndex = 0)
        assertTrue(screenModel.state.value.isDirty)
        screenModel.removeSet(exerciseIndex = 0, setIndex = 3)
        assertFalse(screenModel.state.value.isDirty)

        screenModel.moveExerciseDown(index = 0)
        assertTrue(screenModel.state.value.isDirty)
        screenModel.moveExerciseUp(index = 1)
        assertFalse(screenModel.state.value.isDirty)

        screenModel.addExercise(exercises[0])
        assertTrue(screenModel.state.value.isDirty)
        screenModel.removeExercise(index = 2)
        assertFalse(screenModel.state.value.isDirty)
    }

    @Test
    fun `new template exposes its saved id to the caller`() = runTest {
        val templateRepository = FakeTemplateRepository()
        val screenModel = TemplateEditorScreenModel(
            templateUseCases = templateUseCases(templateRepository),
            exerciseUseCases = exerciseUseCases(FakeExerciseRepository(emptyList())),
        )

        screenModel.load(templateId = null)
        advanceUntilIdle()
        assertFalse(screenModel.state.value.isDirty)
        screenModel.updateName("New workout")

        var savedId: String? = null
        screenModel.save { savedId = screenModel.state.value.templateId }
        advanceUntilIdle()

        assertEquals(templateRepository.savedTemplate?.id, savedId)
        assertEquals(templateRepository.savedTemplate?.id, screenModel.state.value.templateId)
    }

    @Test
    fun `a newer load cancels an older destination load`() = runTest {
        val template = WorkoutTemplate(id = "template-1", name = "Old destination")
        val screenModel = templateEditorScreenModel(
            templateRepository = FakeTemplateRepository(loadedTemplate = template),
            exercises = emptyList(),
        )

        screenModel.load(template.id)
        screenModel.load(templateId = null)
        advanceUntilIdle()

        assertEquals(null, screenModel.state.value.templateId)
        assertEquals("", screenModel.state.value.name)
        assertFalse(screenModel.state.value.isDirty)
    }

    @Test
    fun `created exercise is persisted and applied to the template editor`() = runTest {
        val existing = Exercise(id = "existing", name = "Existing")
        val exerciseRepository = FakeExerciseRepository(listOf(existing))
        val templateRepository = FakeTemplateRepository()
        val screenModel = TemplateEditorScreenModel(
            templateUseCases = templateUseCases(templateRepository),
            exerciseUseCases = exerciseUseCases(exerciseRepository),
        )
        screenModel.load(templateId = null)
        advanceUntilIdle()

        val created = Exercise(id = "created", name = "Created")
        screenModel.createExercise(created)
        advanceUntilIdle()

        assertEquals(listOf(created), exerciseRepository.createdExercises)
        assertEquals(listOf("created"), screenModel.state.value.exercises.map { it.exercise.id })
        assertEquals(listOf("existing", "created"), screenModel.state.value.allExercises.map { it.id })

        screenModel.updateName("Created template")
        screenModel.save {}
        advanceUntilIdle()

        assertEquals(listOf("created"), templateRepository.savedTemplate?.exercises?.map { it.exercise.id })
    }

    @Test
    fun `created exercise from swap replaces the selected template exercise`() = runTest {
        val existing = Exercise(id = "existing", name = "Existing")
        val exerciseRepository = FakeExerciseRepository(listOf(existing))
        val screenModel = TemplateEditorScreenModel(
            templateUseCases = templateUseCases(FakeTemplateRepository()),
            exerciseUseCases = exerciseUseCases(exerciseRepository),
        )
        screenModel.load(templateId = null)
        advanceUntilIdle()
        screenModel.addExercise(existing)

        val created = Exercise(id = "created", name = "Created")
        screenModel.createExercise(created, replaceIndex = 0)
        advanceUntilIdle()

        assertEquals(listOf(created), exerciseRepository.createdExercises)
        assertEquals(listOf("created"), screenModel.state.value.exercises.map { it.exercise.id })
    }

    @Test
    fun `exercise creation blocks duplicate creation and template save before dispatch`() = runTest {
        val exerciseRepository = FakeExerciseRepository(emptyList())
        val templateRepository = FakeTemplateRepository()
        val screenModel = TemplateEditorScreenModel(
            templateUseCases = templateUseCases(templateRepository),
            exerciseUseCases = exerciseUseCases(exerciseRepository),
        )
        screenModel.load(templateId = null)
        advanceUntilIdle()
        screenModel.updateName("Template")
        val created = Exercise(id = "created", name = "Created")

        screenModel.createExercise(created)
        screenModel.createExercise(created)
        screenModel.save {}

        assertTrue(screenModel.state.value.isSaving)
        advanceUntilIdle()
        assertEquals(listOf(created), exerciseRepository.createdExercises)
        assertEquals(null, templateRepository.savedTemplate)
    }

    @Test
    fun `edits are ignored while a save is in progress`() = runTest {
        val screenModel = templateEditorScreenModel(
            templateRepository = FakeTemplateRepository(),
            exercises = emptyList(),
        )
        screenModel.load(templateId = null)
        advanceUntilIdle()
        screenModel.updateName("Saved name")

        screenModel.saveAndAwait { false }
        screenModel.updateName("Late edit")
        advanceUntilIdle()

        assertEquals("Saved name", screenModel.state.value.name)
    }

    @Test
    fun `duplicate template name error surfaces in state`() = runTest {
        val exercise = Exercise(id = "ex1", name = "Squat")
        val templateRepository = FakeTemplateRepository(
            saveResult = AppResult.Error(DomainError.TemplateError.AlreadyExists),
        )
        val screenModel = templateEditorScreenModel(templateRepository, listOf(exercise))
        screenModel.load(templateId = null)
        advanceUntilIdle()

        screenModel.updateName("Existing Template")
        screenModel.addExercise(exercise)
        screenModel.save {}
        advanceUntilIdle()

        assertEquals("A workout template named 'Existing Template' already exists", screenModel.state.value.errorMessage)
    }

    @Test
    fun `re-calling load with the same template id preserves uncommitted edits`() = runTest {
        val exercise = Exercise(id = "ex1", name = "Squat")
        val template = WorkoutTemplate(id = "t1", name = "Original Name")
        val templateRepository = FakeTemplateRepository(loadedTemplate = template)
        val screenModel = templateEditorScreenModel(templateRepository, listOf(exercise))
        screenModel.load(templateId = "t1")
        advanceUntilIdle()

        screenModel.updateName("Edited Unsaved Name")

        // Re-call load on the same ID
        screenModel.load(templateId = "t1")
        advanceUntilIdle()

        assertEquals("Edited Unsaved Name", screenModel.state.value.name)
    }

    @Test
    fun `re-entering a saved new template keeps the draft when plan attachment failed`() = runTest {
        val exercise = Exercise(id = "ex1", name = "Squat")
        val templateRepository = FakeTemplateRepository()
        val screenModel = templateEditorScreenModel(templateRepository, listOf(exercise))
        screenModel.load(templateId = null)
        advanceUntilIdle()
        screenModel.updateName("Leg day")
        screenModel.addExercise(exercise)

        screenModel.saveAndAwait { false }
        advanceUntilIdle()
        val savedId = templateRepository.savedTemplate?.id
        assertEquals(savedId, screenModel.state.value.templateId)

        // The destination keeps its null route argument, e.g. when returning from reorder.
        screenModel.load(templateId = null)
        advanceUntilIdle()

        assertEquals(savedId, screenModel.state.value.templateId)
        assertEquals("Leg day", screenModel.state.value.name)
        assertEquals(listOf(exercise), screenModel.state.value.exercises.map { it.exercise })
    }

    private fun exerciseUseCases(repository: ExerciseRepository) = ExerciseUseCases(
        getAll = GetAllExercisesUseCase(repository),
        getById = GetExerciseByIdUseCase(repository),
        search = SearchExercisesUseCase(repository),
        create = CreateExerciseUseCase(repository),
    )

    private fun templateUseCases(repository: WorkoutTemplateRepository) = TemplateUseCases(
        getAll = GetAllTemplatesUseCase(repository),
        getById = GetTemplateByIdUseCase(repository),
        create = CreateTemplateUseCase(repository),
        update = UpdateTemplateUseCase(repository),
        delete = DeleteTemplateUseCase(repository),
    )

    private fun templateEditorScreenModel(
        templateRepository: FakeTemplateRepository,
        exercises: List<Exercise>,
    ) = TemplateEditorScreenModel(
        templateUseCases = templateUseCases(templateRepository),
        exerciseUseCases = exerciseUseCases(FakeExerciseRepository(exercises)),
    )
}

private class FakeExerciseRepository(
    private val exercises: List<Exercise>,
) : ExerciseRepository {
    val createdExercises = mutableListOf<Exercise>()

    override fun getAllExercises(): Flow<List<Exercise>> = flowOf(exercises)

    override suspend fun getExerciseById(id: String): AppResult<Exercise> =
        exercises.firstOrNull { it.id == id }?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.ExerciseError.NotFound)

    override suspend fun searchExercises(query: String): List<Exercise> =
        exercises.filter { it.name.contains(query, ignoreCase = true) }

    override suspend fun createExercise(exercise: Exercise): AppResult<Unit> {
        createdExercises += exercise
        return AppResult.Success(Unit)
    }

    override suspend fun updateExercise(exercise: Exercise): AppResult<Unit> = AppResult.Success(Unit)

    override suspend fun mergeExercises(sourceExerciseId: String, targetExerciseId: String): AppResult<Exercise> =
        AppResult.Error(DomainError.ExerciseError.NotFound)

    override suspend fun deleteExercise(exercise: Exercise): AppResult<Unit> = AppResult.Success(Unit)
}

private class FakeTemplateRepository(
    private val loadedTemplate: WorkoutTemplate? = null,
    private val saveResult: AppResult<Unit> = AppResult.Success(Unit),
) : WorkoutTemplateRepository {
    var savedTemplate: WorkoutTemplate? = null

    override fun getAllTemplates(): Flow<List<WorkoutTemplate>> = emptyFlow()

    override suspend fun getTemplateById(id: String): AppResult<WorkoutTemplate> =
        loadedTemplate?.takeIf { it.id == id }?.let { AppResult.Success(it) }
            ?: AppResult.Error(DomainError.TemplateError.NotFound)

    override suspend fun createTemplate(template: WorkoutTemplate): AppResult<Unit> {
        savedTemplate = template
        return saveResult
    }

    override suspend fun updateTemplate(template: WorkoutTemplate): AppResult<Unit> {
        savedTemplate = template
        return saveResult
    }

    override suspend fun deleteTemplate(id: String): AppResult<Unit> = AppResult.Success(Unit)
}
