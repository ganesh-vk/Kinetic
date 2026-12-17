package app.kinetic.workout.navigation

import androidx.lifecycle.ViewModel
import app.kinetic.workout.presentation.assistant.AssistantSettingsScreenModel
import app.kinetic.workout.presentation.workout.ActiveWorkoutScreenModel
import app.kinetic.workout.ui.components.BottomNavScreen
import org.koin.core.Koin

/** AndroidX owns disposal across configuration changes; the router owns popped entries. */
internal class NavigationOwner(koin: Koin, val navigation: NavigationState) : ViewModel() {
    val models = EntryScreenModelStore(koin).also { store ->
        navigation.currentTabEntries.forEach(store::ensure)
    }
    val activeWorkoutModel = koin.get<ActiveWorkoutScreenModel>()

    /** Backs the Assistant section on the Settings tab root for the owner's lifetime. */
    private val assistantSectionLazy = lazy { koin.get<AssistantSettingsScreenModel>() }
    val assistantSectionModel: AssistantSettingsScreenModel by assistantSectionLazy

    fun ensure(destination: NavDestination) = models.ensure(destination)

    fun switchTab(tab: BottomNavScreen) {
        navigation.switchTab(tab)
        navigation.currentTabEntries.forEach(models::ensure)
    }

    fun navigateTo(destination: NavDestination) {
        ensureBackingModels(destination)
        navigation.navigateTo(destination)
    }

    fun replaceWith(destination: NavDestination) {
        ensureBackingModels(destination)
        navigation.replaceWith(destination)
        models.disposeExcept(navigation.liveEntries)
    }

    private fun ensureBackingModels(destination: NavDestination) {
        models.ensure(destination)
        when (destination) {
            NavDestination.MonthlyReport -> models.ensure(NavDestination.Data)
            NavDestination.RestTimerSettings -> models.ensure(NavDestination.Settings)
            else -> Unit
        }
    }

    fun returnToTabRoot() {
        navigation.returnToTabRoot()
        models.disposeExcept(navigation.liveEntries)
    }

    fun goBack(): Boolean = navigation.goBack().also {
        if (it) models.disposeExcept(navigation.liveEntries)
    }

    override fun onCleared() {
        models.disposeAll()
        activeWorkoutModel.onDispose()
        if (assistantSectionLazy.isInitialized()) assistantSectionModel.onDispose()
    }
}
