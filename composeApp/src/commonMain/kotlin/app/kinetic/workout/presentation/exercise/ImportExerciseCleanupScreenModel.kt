package app.kinetic.workout.presentation.exercise

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.DomainError
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseNameMatcher
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.presentation.BaseScreenModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ImportedExerciseReview(
    val exercise: Exercise,
    val suggestedMatch: Exercise?,
)

data class ImportExerciseCleanupUiState(
    val reviews: List<ImportedExerciseReview> = emptyList(),
    val catalogExercises: List<Exercise> = emptyList(),
    val isLoading: Boolean = true,
    val mergingExerciseId: String? = null,
    val message: String? = null,
    val isMessageError: Boolean = false,
)

class ImportExerciseCleanupScreenModel(
    private val exerciseRepository: ExerciseRepository,
) : BaseScreenModel() {
    private val _state = MutableStateFlow(ImportExerciseCleanupUiState())
    val state: StateFlow<ImportExerciseCleanupUiState> = _state.asStateFlow()
    private val keptExerciseIds = mutableSetOf<String>()

    init {
        scope.launch {
            exerciseRepository.getAllExercises().collect { exercises ->
                val catalog = exercises.filterNot { it.id.isHevyCustomExerciseId() }
                val reviews = exercises
                    .filter { it.id.isHevyCustomExerciseId() && it.id !in keptExerciseIds }
                    .map { imported ->
                        ImportedExerciseReview(
                            exercise = imported,
                            suggestedMatch = findSuggestedMatch(imported, catalog),
                        )
                    }
                _state.value = _state.value.copy(
                    reviews = reviews,
                    catalogExercises = catalog,
                    isLoading = false,
                )
            }
        }
    }

    fun keepSeparate(exerciseId: String) {
        keptExerciseIds += exerciseId
        _state.value = _state.value.copy(
            reviews = _state.value.reviews.filterNot { it.exercise.id == exerciseId },
            message = "Skipped for now",
            isMessageError = false,
        )
    }

    fun merge(sourceExerciseId: String, targetExerciseId: String) {
        if (_state.value.mergingExerciseId != null) return
        _state.value = _state.value.copy(mergingExerciseId = sourceExerciseId, message = null)
        scope.launch { mergeInternal(sourceExerciseId, targetExerciseId) }
    }

    fun createAndMerge(sourceExerciseId: String, exercise: Exercise) {
        if (_state.value.mergingExerciseId != null) return
        _state.value = _state.value.copy(mergingExerciseId = sourceExerciseId, message = null)
        scope.launch {
            when (val result = exerciseRepository.createExercise(exercise)) {
                is AppResult.Success -> {
                    _state.value = _state.value.copy(
                        catalogExercises = (_state.value.catalogExercises + exercise).distinctBy { it.id },
                    )
                    mergeInternal(sourceExerciseId, exercise.id)
                }
                is AppResult.Error -> {
                    _state.value = _state.value.copy(
                        mergingExerciseId = null,
                        message = "Exercise could not be created",
                        isMessageError = true,
                    )
                }
            }
        }
    }

    private suspend fun mergeInternal(sourceExerciseId: String, targetExerciseId: String) {
        _state.value = _state.value.copy(mergingExerciseId = sourceExerciseId, message = null)
        when (val result = exerciseRepository.mergeExercises(sourceExerciseId, targetExerciseId)) {
            is AppResult.Success -> {
                _state.value = _state.value.copy(
                    mergingExerciseId = null,
                    message = "Merged into ${result.data.name}; imported names were saved as aliases",
                    isMessageError = false,
                )
            }
            is AppResult.Error -> {
                val message = if (result.error == DomainError.ExerciseError.IncompatibleTrackingType) {
                    "Tracking types must match before merging"
                } else {
                    "Exercise could not be merged"
                }
                _state.value = _state.value.copy(
                    mergingExerciseId = null,
                    message = message,
                    isMessageError = true,
                )
            }
        }
    }

    private fun findSuggestedMatch(imported: Exercise, catalog: List<Exercise>): Exercise? {
        val importedNames = listOf(imported.name) + imported.aliases
        val scored = catalog
            .filter { it.trackingType == imported.trackingType }
            .map { candidate -> candidate to ExerciseNameMatcher.similarity(importedNames, candidate) }
            .filter { it.second >= 0.5 }
            .sortedByDescending { it.second }
        val best = scored.firstOrNull() ?: return null
        return best.first.takeIf { scored.drop(1).none { it.second == best.second } }
    }

    private fun String.isHevyCustomExerciseId(): Boolean = startsWith("hevy-exercise-")

}
