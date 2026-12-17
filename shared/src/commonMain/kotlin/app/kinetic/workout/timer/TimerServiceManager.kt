package app.kinetic.workout.timer

import app.kinetic.workout.domain.model.preferences.TimerPreferences

interface TimerServiceManager {
    /** Recovers an unexpired platform-owned countdown without restarting its deadline or alert. */
    fun recoverTimer(): PersistedTimer? = null

    fun startTimer(durationMilliseconds: Long)

    /** Compatibility overload; legacy expiry-alert fields are ignored by platform managers. */
    fun startTimer(durationMilliseconds: Long, preferences: TimerPreferences) {
        startTimer(durationMilliseconds)
    }

    /** Updates an existing countdown without starting a new timer instance. */
    fun continueTimer(durationMilliseconds: Long, preferences: TimerPreferences) {
        startTimer(durationMilliseconds, preferences)
    }

    fun continueTimer(durationMilliseconds: Long, preferences: TimerPreferences, totalDurationMilliseconds: Long) {
        continueTimer(durationMilliseconds, preferences)
    }

    fun stopTimer()
    fun pauseTimer(remainingMilliseconds: Long? = null)
    fun resumeTimer()
}
