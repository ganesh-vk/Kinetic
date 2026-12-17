package app.kinetic.workout.timer

import android.content.Context
import android.content.Intent
import app.kinetic.workout.domain.model.preferences.TimerPreferences

class AndroidTimerServiceManager(private val context: Context) : TimerServiceManager {
    private val store = AndroidTimerStore(context)

    override fun startTimer(durationMilliseconds: Long) = store.orderedCommand {
        refreshService(store.start(durationMilliseconds))
    }

    override fun continueTimer(durationMilliseconds: Long, preferences: TimerPreferences) = store.orderedCommand {
        refreshService(store.start(durationMilliseconds, continuation = true))
    }

    override fun continueTimer(
        durationMilliseconds: Long,
        preferences: TimerPreferences,
        totalDurationMilliseconds: Long,
    ) = store.orderedCommand {
        refreshService(store.start(durationMilliseconds, continuation = true, totalDuration = totalDurationMilliseconds))
    }

    override fun recoverTimer(): PersistedTimer? = store.orderedCommand {
        val state = store.recover() ?: return@orderedCommand null
        val remaining = state.remaining(timerClockMillis())
        refreshService(state)
        state.copy(remainingMillis = remaining)
    }

    override fun stopTimer() = store.orderedCommand {
        store.stop()
        stopService()
    }

    private fun stopService() {
        context.stopService(Intent(context, RestTimerService::class.java))
        context.getSystemService(android.app.NotificationManager::class.java).cancel(RestTimerService.EXPIRY_NOTIFICATION_ID)
    }

    override fun pauseTimer(remainingMilliseconds: Long?) = store.orderedCommand {
        refreshService(store.pause())
    }

    override fun resumeTimer() = store.orderedCommand {
        refreshService(store.resume())
    }

    // Use the committed result. The service still checks durable state on delivery, including stale starts.
    private fun refreshService(state: PersistedTimer?) {
        if (state == null) {
            stopService()
            return
        }
        context.getSystemService(android.app.NotificationManager::class.java).cancel(RestTimerService.EXPIRY_NOTIFICATION_ID)
        context.startForegroundService(Intent(context, RestTimerService::class.java).apply {
            action = RestTimerService.ACTION_START
            putExtra(RestTimerService.EXTRA_TIMER_INSTANCE_ID, state.token)
        })
    }
}
