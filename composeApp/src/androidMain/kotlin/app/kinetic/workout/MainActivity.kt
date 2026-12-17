package app.kinetic.workout

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.luminance
import app.kinetic.workout.ui.theme.ThemeStateHolder
import app.kinetic.workout.ui.theme.parseColorHex
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.kinetic.workout.composeapp.BuildConfig
import app.kinetic.workout.data.seed.DevDataSeeder
import app.kinetic.workout.di.initKoin
import app.kinetic.workout.di.presentationModule
import app.kinetic.workout.domain.repository.ExerciseRepository
import app.kinetic.workout.domain.repository.WorkoutPlanRepository
import app.kinetic.workout.domain.repository.WorkoutSessionRepository
import app.kinetic.workout.domain.repository.WorkoutTemplateRepository
import app.kinetic.workout.widget.HomeWidgetUpdates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        initKoin(this, extraModules = listOf(presentationModule))
        HomeWidgetUpdates.start(this)

        seedDevDataIfNeeded()

        setContent {
            val holder = remember { GlobalContext.get().get<ThemeStateHolder>() }
            val theme = holder.themePreferences.value.resolve()
            val dark = parseColorHex(theme.background).luminance() < parseColorHex(theme.foreground).luminance()
            LaunchedEffect(dark) {
                val transparent = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            App()
        }
    }

    private fun seedDevDataIfNeeded() {
        if (!BuildConfig.IS_DEV) return

        CoroutineScope(Dispatchers.IO).launch {
            val koin = GlobalContext.get()
            val seeder = DevDataSeeder(
                sessionRepository = koin.get<WorkoutSessionRepository>(),
                planRepository = koin.get<WorkoutPlanRepository>(),
                templateRepository = koin.get<WorkoutTemplateRepository>(),
                exerciseRepository = koin.get<ExerciseRepository>(),
            )
            seeder.seedIfDevMode(isDevBuild = true)
        }
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App()
}
