package app.kinetic.workout.ui.theme

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import app.kinetic.workout.domain.model.preferences.ThemePreferences
import app.kinetic.workout.domain.usecase.UserUseCases
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ThemeStateHolder(userUseCases: UserUseCases) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _themePreferences = mutableStateOf(ThemePreferences())
    val themePreferences: State<ThemePreferences> = _themePreferences

    init {
        scope.launch {
            userUseCases.observeUser().collect { user ->
                _themePreferences.value = user?.preferences?.ui?.theme ?: ThemePreferences()
            }
        }
    }
}
