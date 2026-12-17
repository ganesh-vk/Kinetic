package app.kinetic.workout.core.display

import app.kinetic.workout.core.result.AppResult
import app.kinetic.workout.core.result.fold
import app.kinetic.workout.domain.model.preferences.WeightUnit
import app.kinetic.workout.domain.repository.UserRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class DisplaySettings(
    private val userRepository: UserRepository,
) {
    private val _weightUnit = MutableStateFlow(WeightUnit.KG)
    val weightUnit: StateFlow<WeightUnit> = _weightUnit.asStateFlow()

    private val _showExerciseNotes = MutableStateFlow(true)
    val showExerciseNotes: StateFlow<Boolean> = _showExerciseNotes.asStateFlow()

    private val _languageCode = MutableStateFlow("en")
    val languageCode: StateFlow<String> = _languageCode.asStateFlow()

    suspend fun loadFromPreferences() {
        userRepository.getUser().fold(
            onSuccess = { user ->
                _weightUnit.value = user.preferences.user.weightUnit
                _showExerciseNotes.value = user.preferences.ui.showExerciseNotes
                _languageCode.value = user.preferences.user.languageCode
            },
            onError = { /* use defaults */ },
        )
    }

    suspend fun setWeightUnit(unit: WeightUnit) {
        _weightUnit.value = unit
        val result = userRepository.updatePreferences { preferences ->
            preferences.copy(
                user = preferences.user.copy(weightUnit = unit),
            )
        }
        if (result is AppResult.Error && _weightUnit.value == unit) loadFromPreferences()
    }

    suspend fun setShowExerciseNotes(show: Boolean) {
        _showExerciseNotes.value = show
        val result = userRepository.updatePreferences { preferences ->
            preferences.copy(
                ui = preferences.ui.copy(showExerciseNotes = show),
            )
        }
        if (result is AppResult.Error && _showExerciseNotes.value == show) loadFromPreferences()
    }

    suspend fun setLanguageCode(code: String) {
        _languageCode.value = code
        val result = userRepository.updatePreferences { preferences ->
            preferences.copy(
                user = preferences.user.copy(languageCode = code),
            )
        }
        if (result is AppResult.Error && _languageCode.value == code) loadFromPreferences()
    }
}
