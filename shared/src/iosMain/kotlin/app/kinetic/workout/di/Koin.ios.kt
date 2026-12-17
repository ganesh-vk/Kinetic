package app.kinetic.workout.di

import app.kinetic.workout.assistant.IosConversationFiles
import app.kinetic.workout.assistant.KeychainSecureStore
import app.kinetic.workout.assistant.history.ConversationFiles
import app.kinetic.workout.assistant.settings.SecureStore
import app.kinetic.workout.core.logging.IosLogger
import app.kinetic.workout.core.logging.Logger
import app.kinetic.workout.data.local.database.DatabaseFactory
import app.kinetic.workout.notification.UnsupportedWorkoutReminderScheduler
import app.kinetic.workout.notification.WorkoutReminderScheduler
import app.kinetic.workout.timer.IosTimerServiceManager
import app.kinetic.workout.timer.TimerServiceManager
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.dsl.module

private val iosPlatformModule = module {
    single { DatabaseFactory() }
    single<Logger> { IosLogger() }
    single<TimerServiceManager>(createdAtStart = true) { IosTimerServiceManager() }
    single<WorkoutReminderScheduler> { UnsupportedWorkoutReminderScheduler }
    single<SecureStore> { KeychainSecureStore(get()) }
    single<ConversationFiles> { IosConversationFiles(get()) }
}

fun initKoin(extraModules: List<Module> = emptyList()) {
    if (GlobalContext.getKoinApplicationOrNull() != null) return

    startKoin {
        modules(iosPlatformModule + sharedModules + extraModules)
    }
}
