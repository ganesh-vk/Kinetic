package app.kinetic.workout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import app.kinetic.workout.navigation.AppNavigator
import app.kinetic.workout.ui.theme.KineticTheme
import app.kinetic.workout.ui.theme.ThemeStateHolder
import org.koin.compose.KoinContext
import org.koin.compose.koinInject

@Composable
fun App() {
    KoinContext {
        val themeStateHolder = koinInject<ThemeStateHolder>()
        val themePreferences by themeStateHolder.themePreferences

        KineticTheme(theme = themePreferences.resolve()) {
            AppNavigator()
        }
    }
}
