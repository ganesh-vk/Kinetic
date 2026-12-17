package app.kinetic.workout.presentation

import cafe.adriel.voyager.core.model.ScreenModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

abstract class BaseScreenModel(
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main
) : ScreenModel {
    protected val scope = CoroutineScope(SupervisorJob() + mainDispatcher)

    override fun onDispose() {
        scope.cancel()
    }
}
