package app.kinetic.workout.presentation.template

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.core.result.fold
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInTemplate
import app.kinetic.workout.domain.model.ProgressionType
import app.kinetic.workout.domain.model.progressionRule
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.TemplateSetTarget
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.withNormalizedSupersets
import app.kinetic.workout.domain.model.removeFromSuperset as ungroupSuperset
import app.kinetic.workout.domain.model.supersetWithNext as joinSuperset
import app.kinetic.workout.domain.model.preferences.RestDurationSource
import app.kinetic.workout.domain.usecase.ExerciseUseCases
import app.kinetic.workout.domain.usecase.TemplateUseCases
import app.kinetic.workout.domain.usecase.UserUseCases
import app.kinetic.workout.presentation.BaseScreenModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

data class TemplateEditorUiState(
    val templateId: String? = null,
    val name: String = "",
    val description: String = "",
    val exercises: List<ExerciseInTemplate> = emptyList(),
    val exerciseKeys: List<String> = emptyList(),
    val originalName: String = "",
    val originalDescription: String = "",
    val originalExercises: List<ExerciseInTemplate> = emptyList(),
    val allExercises: List<Exercise> = emptyList(),
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val showRestTimerDialog: Pair<Int, Int>? = null,
    val restPerTemplate: Boolean = false,
    val showSwapPickerForIndex: Int? = null,
) {
    val isDirty: Boolean
        get() = name != originalName ||
            description != originalDescription ||
            exercises != originalExercises
}

class TemplateEditorScreenModel(
    private val templateUseCases: TemplateUseCases,
    private val exerciseUseCases: ExerciseUseCases,
    userUseCases: UserUseCases? = null,
) : BaseScreenModel() {
    private val _state = MutableStateFlow(TemplateEditorUiState())
    val state: StateFlow<TemplateEditorUiState> = _state.asStateFlow()

    init {
        userUseCases?.let { useCases ->
            scope.launch {
                useCases.observeUser().collect { user ->
                    val restPerTemplate = user?.preferences?.timer?.restDurationSource == RestDurationSource.TEMPLATE
                    _state.value = _state.value.copy(restPerTemplate = restPerTemplate)
                }
            }
        }
    }
    private var nextExerciseKey = 0
    private var loadJob: Job? = null
    private var initializedTemplateId: String? = null
    private var isInitialized = false

    fun load(templateId: String?) {
        if (shouldPreserveDraft(templateId)) {
            scope.launch {
                val exercises = exerciseUseCases.getAll().first()
                _state.value = _state.value.copy(allExercises = exercises)
            }
            return
        }
        initializedTemplateId = templateId
        isInitialized = true
        loadJob?.cancel()
        loadJob = scope.launch {
            _state.value = _state.value.copy(isLoading = true)

            val exercises = exerciseUseCases.getAll().first()

            if (templateId != null) {
                templateUseCases.getById(templateId).fold(
                    onSuccess = { template ->
                        _state.value = _state.value.copy(
                            templateId = template.id,
                            name = template.name,
                            description = template.description ?: "",
                            exercises = template.exercises,
                            exerciseKeys = template.exercises.mapIndexed { index, _ ->
                                "${template.id}:exercise:$index"
                            },
                            originalName = template.name,
                            originalDescription = template.description ?: "",
                            originalExercises = template.exercises,
                            allExercises = exercises,
                            isLoading = false,
                        )
                    },
                    onError = {
                        _state.value = _state.value.copy(
                            allExercises = exercises,
                            isLoading = false,
                            errorMessage = "Failed to load template"
                        )
                    }
                )
            } else {
                _state.value = _state.value.copy(
                    templateId = null,
                    name = "",
                    description = "",
                    exercises = emptyList(),
                    exerciseKeys = emptyList(),
                    originalName = "",
                    originalDescription = "",
                    originalExercises = emptyList(),
                    allExercises = exercises,
                    isLoading = false,
                )
            }
        }
    }

    fun updateName(name: String) {
        if (_state.value.isSaving) return
        _state.value = _state.value.copy(name = name)
    }

    fun updateDescription(description: String) {
        if (_state.value.isSaving) return
        _state.value = _state.value.copy(description = description)
    }

    fun addExercise(exercise: Exercise) {
        if (_state.value.isSaving) return
        val current = _state.value.exercises
        val setTargets = List(3) { TemplateSetTarget(order = it + 1, setType = SetType.Normal, targetReps = 10) }
        val newExercise = ExerciseInTemplate(
            exercise = exercise,
            order = (current.maxOfOrNull { it.order } ?: 0) + 1,
            targetSets = 3,
            targetReps = 10,
            restBetweenSets = exercise.defaultRestSeconds.toLong().seconds,
            setTargets = setTargets,
        )
        _state.value = _state.value.copy(
            exercises = current + newExercise,
            exerciseKeys = _state.value.exerciseKeys + newExerciseKey(),
        )
    }

    fun createExercise(exercise: Exercise, replaceIndex: Int? = null) {
        val state = _state.value
        if (state.isSaving) return
        _state.value = state.copy(isSaving = true, errorMessage = null)
        scope.launch {
            when (val result = exerciseUseCases.create(exercise)) {
                is AppResult.Success -> {
                    _state.value = _state.value.copy(
                        allExercises = (_state.value.allExercises + exercise).distinctBy { it.id },
                        isSaving = false,
                        errorMessage = null,
                    )
                    if (replaceIndex != null) {
                        swapExercise(replaceIndex, exercise)
                    } else {
                        addExercise(exercise)
                    }
                }
                is AppResult.Error -> {
                    _state.value = _state.value.copy(
                        isSaving = false,
                        errorMessage = "Failed to create exercise: ${result.error}",
                    )
                }
            }
        }
    }

    fun removeExercise(index: Int) {
        if (_state.value.isSaving) return
        val current = _state.value.exercises.toMutableList()
        if (index in current.indices) {
            current.removeAt(index)
            val keys = _state.value.exerciseKeys.toMutableList().apply { removeAt(index) }
            val reordered = current.mapIndexed { i, e -> e.copy(order = i + 1) }.withNormalizedSupersets()
            _state.value = _state.value.copy(exercises = reordered, exerciseKeys = keys)
        }
    }

    fun supersetWithNext(index: Int) = updateSupersets(index, ::joinSuperset)

    fun removeFromSuperset(index: Int) = updateSupersets(index, ::ungroupSuperset)

    private fun updateSupersets(index: Int, change: (List<Int?>, Int) -> List<Int?>) {
        if (_state.value.isSaving) return
        val current = _state.value.exercises
        if (index !in current.indices) return
        val groups = change(current.map { it.supersetGroup }, index)
        _state.value = _state.value.copy(exercises = current.mapIndexed { i, e -> e.copy(supersetGroup = groups[i]) })
    }

    fun updateExerciseTargets(index: Int, sets: Int?, reps: Int?, weightKg: Double?) {
        if (_state.value.isSaving) return
        if (weightKg?.let { !it.isFinite() || it < 0.0 } == true) return
        val current = _state.value.exercises.toMutableList()
        if (index in current.indices) {
            val updated = current[index].copy(
                targetSets = sets ?: current[index].targetSets,
                targetReps = reps ?: current[index].targetReps,
                targetWeightKg = weightKg ?: current[index].targetWeightKg,
            )
            current[index] = updated
            _state.value = _state.value.copy(exercises = current)
        }
    }

    fun updateProgressionType(index: Int, type: ProgressionType) {
        if (_state.value.isSaving) return
        val current = _state.value.exercises.toMutableList()
        if (index !in current.indices) return
        val exercise = current[index]
        val minReps = exercise.progressionMinReps ?: exercise.targetReps ?: DEFAULT_PROGRESSION_MIN_REPS
        val maxReps = exercise.progressionMaxReps ?: maxOf(minReps, exercise.targetReps ?: DEFAULT_PROGRESSION_MAX_REPS)
        val incrementKg = exercise.progressionIncrementKg ?: DEFAULT_PROGRESSION_INCREMENT_KG
        val percentage = exercise.progressionPercentage ?: DEFAULT_PROGRESSION_PERCENTAGE
        current[index] = exercise.copy(
            progressionType = type,
            progressionMinReps = minReps.takeIf { type == ProgressionType.DOUBLE_PROGRESSION },
            progressionMaxReps = maxReps.takeIf { type == ProgressionType.DOUBLE_PROGRESSION },
            progressionIncrementKg = incrementKg.takeIf { type != ProgressionType.NONE },
            progressionPercentage = percentage.takeIf { type == ProgressionType.PERCENTAGE },
        )
        _state.value = _state.value.copy(exercises = current)
    }

    fun updateProgression(
        index: Int,
        minReps: Int? = null,
        maxReps: Int? = null,
        incrementKg: Double? = null,
        percentage: Double? = null,
    ) {
        if (_state.value.isSaving) return
        val current = _state.value.exercises.toMutableList()
        if (index !in current.indices) return
        val exercise = current[index]
        current[index] = exercise.copy(
            progressionMinReps = minReps ?: exercise.progressionMinReps,
            progressionMaxReps = maxReps ?: exercise.progressionMaxReps,
            progressionIncrementKg = incrementKg ?: exercise.progressionIncrementKg,
            progressionPercentage = percentage ?: exercise.progressionPercentage,
        )
        _state.value = _state.value.copy(exercises = current)
    }

    fun addSet(exerciseIndex: Int) {
        if (_state.value.isSaving) return
        val current = _state.value.exercises.toMutableList()
        if (exerciseIndex in current.indices) {
            val ex = current[exerciseIndex]
            val newSetTargets = ex.setTargets + TemplateSetTarget(
                order = ex.setTargets.size + 1,
                setType = SetType.Normal,
                targetReps = ex.targetReps,
            )
            current[exerciseIndex] = ex.copy(
                targetSets = ex.targetSets + 1,
                setTargets = newSetTargets,
            )
            _state.value = _state.value.copy(exercises = current)
        }
    }

    fun removeSet(exerciseIndex: Int, setIndex: Int) {
        if (_state.value.isSaving) return
        val current = _state.value.exercises.toMutableList()
        if (exerciseIndex in current.indices && current[exerciseIndex].setTargets.size > 1) {
            val ex = current[exerciseIndex]
            val newSetTargets = ex.setTargets.toMutableList().apply { removeAt(setIndex) }
                .mapIndexed { i, target -> target.copy(order = i + 1) }
            current[exerciseIndex] = ex.copy(
                targetSets = ex.targetSets - 1,
                setTargets = newSetTargets,
            )
            _state.value = _state.value.copy(exercises = current)
        }
    }

    fun updateSetType(exerciseIndex: Int, setIndex: Int, setType: SetType) {
        if (_state.value.isSaving) return
        val current = _state.value.exercises.toMutableList()
        if (exerciseIndex in current.indices) {
            val ex = current[exerciseIndex]
            val newSetTargets = ex.setTargets.toMutableList().apply {
                if (setIndex in indices) {
                    this[setIndex] = this[setIndex].copy(setType = setType)
                }
            }
            current[exerciseIndex] = ex.copy(setTargets = newSetTargets)
            _state.value = _state.value.copy(exercises = current)
        }
    }

    fun updateSetReps(exerciseIndex: Int, setIndex: Int, reps: Int?) {
        if (_state.value.isSaving) return
        val current = _state.value.exercises.toMutableList()
        if (exerciseIndex in current.indices) {
            val ex = current[exerciseIndex]
            val newSetTargets = ex.setTargets.toMutableList().apply {
                if (setIndex in indices) {
                    this[setIndex] = this[setIndex].copy(targetReps = reps)
                }
            }
            current[exerciseIndex] = ex.copy(setTargets = newSetTargets)
            _state.value = _state.value.copy(exercises = current)
        }
    }

    fun updateRestTimer(exerciseIndex: Int, seconds: Int) {
        if (_state.value.isSaving) return
        val current = _state.value.exercises.toMutableList()
        if (exerciseIndex in current.indices) {
            val ex = current[exerciseIndex]
            current[exerciseIndex] = ex.copy(restBetweenSets = seconds.toLong().seconds)
            _state.value = _state.value.copy(exercises = current)
        }
    }

    fun moveExerciseUp(index: Int) {
        if (_state.value.isSaving) return
        val current = _state.value.exercises.toMutableList()
        if (index > 0 && index < current.size) {
            val keys = _state.value.exerciseKeys.toMutableList()
            val temp = current[index]
            current[index] = current[index - 1].copy(order = current[index].order)
            current[index - 1] = temp.copy(order = current[index - 1].order)
            val tempKey = keys[index]
            keys[index] = keys[index - 1]
            keys[index - 1] = tempKey
            _state.value = _state.value.copy(exercises = current.withNormalizedSupersets(), exerciseKeys = keys)
        }
    }

    fun moveExerciseDown(index: Int) {
        if (_state.value.isSaving) return
        val current = _state.value.exercises.toMutableList()
        if (index >= 0 && index < current.size - 1) {
            val keys = _state.value.exerciseKeys.toMutableList()
            val temp = current[index]
            current[index] = current[index + 1].copy(order = current[index].order)
            current[index + 1] = temp.copy(order = current[index + 1].order)
            val tempKey = keys[index]
            keys[index] = keys[index + 1]
            keys[index + 1] = tempKey
            _state.value = _state.value.copy(exercises = current.withNormalizedSupersets(), exerciseKeys = keys)
        }
    }

    fun reorderExercises(newOrderKeys: List<String>) {
        if (_state.value.isSaving) return
        val currentKeys = _state.value.exerciseKeys
        if (currentKeys.size != newOrderKeys.size || currentKeys.toSet() != newOrderKeys.toSet() || currentKeys == newOrderKeys) return
        val currentExercises = _state.value.exercises
        val keyToExercise = currentKeys.zip(currentExercises).toMap()
        val reordered = newOrderKeys.mapIndexed { index, key ->
            keyToExercise.getValue(key).copy(order = index + 1)
        }
        _state.value = _state.value.copy(
            exercises = reordered.withNormalizedSupersets(),
            exerciseKeys = newOrderKeys,
        )
    }

    fun reorderExercise(fromIndex: Int, toIndex: Int) {
        if (_state.value.isSaving) return
        val current = _state.value.exercises.toMutableList()
        if (fromIndex in current.indices) {
            val boundedToIndex = toIndex.coerceIn(0, current.lastIndex)
            if (fromIndex == boundedToIndex) return
            val item = current.removeAt(fromIndex)
            current.add(boundedToIndex, item)
            val keys = _state.value.exerciseKeys.toMutableList()
            val key = keys.removeAt(fromIndex)
            keys.add(boundedToIndex, key)
            val reordered = current.mapIndexed { i, e -> e.copy(order = i + 1) }.withNormalizedSupersets()
            _state.value = _state.value.copy(exercises = reordered, exerciseKeys = keys)
        }
    }

    fun swapExercise(index: Int, exercise: Exercise) {
        if (_state.value.isSaving) return
        val current = _state.value.exercises.toMutableList()
        if (index in current.indices) {
            val ex = current[index]
            val setTargets = List(3) { TemplateSetTarget(order = it + 1, setType = SetType.Normal, targetReps = 10) }
            current[index] = ExerciseInTemplate(
                exercise = exercise,
                order = ex.order,
                targetSets = 3,
                targetReps = 10,
                restBetweenSets = exercise.defaultRestSeconds.toLong().seconds,
                setTargets = setTargets,
                supersetGroup = ex.supersetGroup,
            )
            _state.value = _state.value.copy(exercises = current)
        }
    }

    fun setShowRestTimerDialog(value: Pair<Int, Int>?) {
        _state.value = _state.value.copy(showRestTimerDialog = value)
    }

    fun setShowSwapPickerForIndex(value: Int?) {
        _state.value = _state.value.copy(showSwapPickerForIndex = value)
    }

    fun save(onSaved: () -> Unit) {
        saveInternal {
            onSaved()
            true
        }
    }

    fun saveAndAwait(onSaved: suspend () -> Boolean) {
        saveInternal(onSaved)
    }

    private fun saveInternal(onSaved: suspend () -> Boolean) {
        val state = _state.value
        if (state.isSaving) return
        if (state.name.isBlank()) {
            _state.value = state.copy(errorMessage = "Name is required")
            return
        }
        if (state.exercises.any { !it.progressionRule.isValid }) {
            _state.value = state.copy(errorMessage = "Complete each progression rule with valid rep, load, and percentage values")
            return
        }

        _state.value = state.copy(isSaving = true, errorMessage = null)
        scope.launch {
            val template = WorkoutTemplate(
                id = state.templateId ?: newTemplateId(),
                name = state.name.trim(),
                description = state.description.trim().ifBlank { null },
                exercises = state.exercises,
            )

            try {
                val result = if (state.templateId != null) {
                    templateUseCases.update(template)
                } else {
                    templateUseCases.create(template)
                }

                when (result) {
                    is AppResult.Success -> {
                        // Keep the route's template id: a saved new template still re-enters with null.
                        isInitialized = true
                        _state.value = _state.value.copy(
                            templateId = template.id,
                            isSaving = true,
                            errorMessage = null,
                        )
                        val saved = onSaved()
                        _state.value = _state.value.copy(
                            isSaving = false,
                            errorMessage = if (saved) null else "Failed to attach workout to plan",
                        )
                    }
                    is AppResult.Error -> {
                        _state.value = _state.value.copy(
                            isSaving = false,
                            errorMessage = mapTemplateSaveError(result.error, template.name),
                        )
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    isSaving = false,
                    errorMessage = "Failed to save template: ${error.message ?: "unknown error"}",
                )
            }
        }
    }

    private fun shouldPreserveDraft(requestedTemplateId: String?): Boolean {
        if (!isInitialized) return false
        if (initializedTemplateId == requestedTemplateId) return true
        return requestedTemplateId == null && _state.value.templateId == null && _state.value.exercises.isNotEmpty()
    }

    private fun mapTemplateSaveError(error: DomainError, templateName: String): String = when (error) {
        DomainError.TemplateError.AlreadyExists -> "A workout template named '$templateName' already exists"
        DomainError.TemplateError.InvalidName -> "Template name is invalid"
        else -> "Failed to save template"
    }

    fun clearError() {
        _state.value = _state.value.copy(errorMessage = null)
    }

    private fun newExerciseKey(): String {
        nextExerciseKey += 1
        return "draft-exercise:$nextExerciseKey"
    }

    @OptIn(ExperimentalUuidApi::class)
    private fun newTemplateId(): String = Uuid.random().toString()
}

private const val DEFAULT_PROGRESSION_MIN_REPS = 8
private const val DEFAULT_PROGRESSION_MAX_REPS = 12
private const val DEFAULT_PROGRESSION_INCREMENT_KG = 1.25
private const val DEFAULT_PROGRESSION_PERCENTAGE = 2.5
