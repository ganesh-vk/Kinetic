package app.kinetic.workout

import androidx.compose.ui.window.ComposeUIViewController
import app.kinetic.workout.di.initKoin
import app.kinetic.workout.di.presentationModule

fun MainViewController() = ComposeUIViewController {
    initKoin(extraModules = listOf(presentationModule))
    App()
}
