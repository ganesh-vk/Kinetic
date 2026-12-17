package app.kinetic.workout.di

import android.content.Context
import app.kinetic.workout.assistant.AndroidConversationFiles
import app.kinetic.workout.assistant.AndroidSecureStore
import app.kinetic.workout.assistant.history.ConversationFiles
import app.kinetic.workout.assistant.settings.SecureStore
import app.kinetic.workout.core.logging.AndroidLogger
import app.kinetic.workout.core.logging.Logger
import app.kinetic.workout.data.local.database.DatabaseFactory
import app.kinetic.workout.notification.AndroidWorkoutReminderScheduler
import app.kinetic.workout.notification.WorkoutReminderScheduler
import app.kinetic.workout.platform.initShareManager
import app.kinetic.workout.timer.AndroidTimerServiceManager
import app.kinetic.workout.timer.TimerServiceManager
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.module

private fun androidPlatformModule(context: Context) = module {
    single { DatabaseFactory(context) }
    single<Logger> { AndroidLogger() }
    single<TimerServiceManager> { AndroidTimerServiceManager(context) }
    single<WorkoutReminderScheduler> { AndroidWorkoutReminderScheduler(context) }
    single<SecureStore> { AndroidSecureStore(context, get()) }
    single<ConversationFiles> { AndroidConversationFiles(context, get()) }
}

// Synchronized: the home-screen widget and MainActivity can both start Koin.
@Synchronized
fun initKoin(context: Context, extraModules: List<Module> = emptyList()) {
    if (GlobalContext.getKoinApplicationOrNull() != null) return
    initShareManager(context)

    startKoin {
        androidContext(context.applicationContext)
        // Singletons outlive the launching Activity; never retain it.
        modules(androidPlatformModule(context.applicationContext) + sharedModules + extraModules)
    }
}
