package app.kinetic.workout.presentation.workout

import androidx.compose.runtime.Immutable
import app.kinetic.workout.domain.model.preferences.TimerPreferences
import app.kinetic.workout.timer.PersistedTimer
import app.kinetic.workout.timer.TimerServiceManager
import app.kinetic.workout.timer.timerRemainingSeconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Immutable
data class WorkoutTimerState(
    val timerMode: TimerMode = TimerMode.TIMER,
    val restTimerSeconds: Int = 0,
    val restTimerTotalSeconds: Int = 0,
    val isTimerRunning: Boolean = false,
    val isTimerPaused: Boolean = false,
)

/** Owns monotonic countdown/stopwatch transitions; the platform owns expiry alerts. */
internal class WorkoutTimerController(
    private val scope: CoroutineScope,
    private val timerServiceManager: TimerServiceManager,
    private val timerClock: () -> Long,
    private val onChanged: (WorkoutTimerState) -> Unit,
) {
    var timerPreferences: TimerPreferences = TimerPreferences()
    private var state = WorkoutTimerState()
        set(value) {
            field = value
            onChanged(value)
        }
    private var timerJob: Job? = null
    private var timerEndTimeMillis: Long = 0L
    private var timerDurationMillis: Long = 0L
    private var stopwatchStartedAtMillis: Long? = null
    private var stopwatchBaseMillis: Long = 0L

    fun recoverRestTimer() {
        if (state.isTimerRunning) return
        val recovered = timerServiceManager.recoverTimer() ?: return
        applyRecoveredTimer(recovered)
    }

    fun applyRecoveredTimer(recovered: PersistedTimer) {
        if (state.isTimerRunning) return
        timerDurationMillis = recovered.remainingMillis
        timerEndTimeMillis = if (recovered.paused) 0L else timerClock() + recovered.remainingMillis
        state = WorkoutTimerState(
            restTimerSeconds = timerRemainingSeconds(recovered.remainingMillis),
            restTimerTotalSeconds = timerRemainingSeconds(recovered.totalMillis),
            isTimerRunning = true,
            isTimerPaused = recovered.paused,
        )
        if (!recovered.paused) startTimerCountdown()
    }

    private fun cancelTimerJob() {
        timerJob?.cancel()
        timerJob = null
    }

    fun startRestTimer(durationSeconds: Int) {
        val safeDurationSeconds = durationSeconds.coerceAtLeast(0)
        cancelTimerJob()
        timerEndTimeMillis = 0L
        timerDurationMillis = safeDurationSeconds.toLong() * MILLIS_PER_SECOND
        stopwatchStartedAtMillis = null
        stopwatchBaseMillis = 0L
        if (safeDurationSeconds == 0) {
            timerServiceManager.stopTimer()
            state = state.copy(
                timerMode = TimerMode.TIMER,
                restTimerSeconds = 0,
                restTimerTotalSeconds = 0,
                isTimerRunning = false,
                isTimerPaused = false,
            )
            return
        }
        timerEndTimeMillis = timerClock() + timerDurationMillis
        timerServiceManager.startTimer(timerDurationMillis, timerPreferences)
        state = state.copy(
            timerMode = TimerMode.TIMER,
            restTimerSeconds = safeDurationSeconds,
            restTimerTotalSeconds = safeDurationSeconds,
            isTimerRunning = true,
            isTimerPaused = false,
        )
        startTimerCountdown()
    }

    fun startStopwatch() {
        cancelTimerJob()
        stopRestTimer()
        stopwatchBaseMillis = 0L
        stopwatchStartedAtMillis = timerClock()
        state = state.copy(
            timerMode = TimerMode.STOPWATCH,
            restTimerSeconds = 0,
            restTimerTotalSeconds = 0,
            isTimerRunning = true,
            isTimerPaused = false,
        )
        startStopwatchTicker()
    }

    fun pauseRestTimer() {
        if (!state.isTimerRunning || state.isTimerPaused) return

        if (state.timerMode == TimerMode.TIMER) {
            val remainingMillis = currentTimerRemainingMillis()
            val remainingSeconds = timerRemainingSeconds(remainingMillis)
            cancelTimerJob()
            timerDurationMillis = remainingMillis
            timerEndTimeMillis = 0L
            if (remainingSeconds == 0) {
                timerServiceManager.stopTimer()
                state = state.copy(
                    restTimerSeconds = 0,
                    isTimerRunning = false,
                    isTimerPaused = false,
                )
                return
            }
            timerServiceManager.pauseTimer(remainingMillis)
            state = state.copy(
                restTimerSeconds = remainingSeconds,
                isTimerPaused = true,
            )
        } else {
            val elapsedMillis = currentStopwatchElapsedMillis()
            cancelTimerJob()
            stopwatchBaseMillis = elapsedMillis
            stopwatchStartedAtMillis = null
            state = state.copy(
                restTimerSeconds = stopwatchSeconds(elapsedMillis),
                isTimerPaused = true,
            )
        }
    }

    fun resumeRestTimer() {
        if (!state.isTimerRunning || !state.isTimerPaused) return

        if (state.timerMode == TimerMode.TIMER) {
            val remainingMillis = timerDurationMillis.takeIf { it > 0L }
                ?: state.restTimerSeconds.toLong() * MILLIS_PER_SECOND
            if (remainingMillis <= 0L) {
                stopRestTimer()
                return
            }
            timerDurationMillis = remainingMillis
            timerEndTimeMillis = timerClock() + remainingMillis
            timerServiceManager.resumeTimer()
            state = state.copy(
                restTimerSeconds = timerRemainingSeconds(remainingMillis),
                isTimerPaused = false,
            )
            startTimerCountdown()
        } else {
            stopwatchStartedAtMillis = timerClock()
            state = state.copy(isTimerPaused = false)
            startStopwatchTicker()
        }
    }

    fun stopRestTimer() {
        cancelTimerJob()
        timerEndTimeMillis = 0L
        timerDurationMillis = 0L
        stopwatchStartedAtMillis = null
        stopwatchBaseMillis = 0L
        timerServiceManager.stopTimer()
        state = state.copy(
            restTimerSeconds = 0,
            restTimerTotalSeconds = 0,
            isTimerRunning = false,
            isTimerPaused = false,
        )
    }

    fun addRestTimerTime(seconds: Int) {
        if (state.timerMode == TimerMode.TIMER) {
            val adjustmentMillis = seconds.toLong() * MILLIS_PER_SECOND
            val newDurationMillis = (currentTimerRemainingMillis() + adjustmentMillis).coerceAtLeast(0L)
            val newTime = timerRemainingSeconds(newDurationMillis)
            if (newDurationMillis > 0L) {
                val newTotal = state.restTimerTotalSeconds + seconds.coerceAtLeast(0)
                cancelTimerJob()
                timerDurationMillis = newDurationMillis
                timerEndTimeMillis = if (state.isTimerPaused) 0L else timerClock() + timerDurationMillis
                timerServiceManager.continueTimer(timerDurationMillis, timerPreferences, newTotal.toLong() * MILLIS_PER_SECOND)
                if (state.isTimerPaused) {
                    timerServiceManager.pauseTimer(timerDurationMillis)
                }
                state = state.copy(
                    restTimerSeconds = newTime,
                    restTimerTotalSeconds = newTotal,
                    isTimerRunning = true,
                    isTimerPaused = state.isTimerPaused,
                )
                if (!state.isTimerPaused) startTimerCountdown()
            } else {
                stopRestTimer()
            }
        } else {
            val newDurationMillis = (currentStopwatchElapsedMillis() + seconds.toLong() * MILLIS_PER_SECOND)
                .coerceAtLeast(0L)
            stopwatchBaseMillis = newDurationMillis
            stopwatchStartedAtMillis = if (state.isTimerPaused) null else timerClock()
            state = state.copy(restTimerSeconds = stopwatchSeconds(newDurationMillis))
        }
    }

    private fun startTimerCountdown() {
        cancelTimerJob()
        timerJob = scope.launch {
            while (shouldTick(TimerMode.TIMER)) {
                delay(TICK_INTERVAL_MILLIS)
                val next = timerRemainingSeconds(currentTimerRemainingMillis())
                if (next == 0) {
                    timerEndTimeMillis = 0L
                    timerDurationMillis = 0L
                    state = state.copy(
                        restTimerSeconds = 0,
                        isTimerRunning = false,
                        isTimerPaused = false,
                    )
                    break
                }
                if (next != state.restTimerSeconds) {
                    state = state.copy(restTimerSeconds = next)
                }
            }
        }
    }

    private fun startStopwatchTicker() {
        cancelTimerJob()
        timerJob = scope.launch {
            while (shouldTick(TimerMode.STOPWATCH)) {
                delay(TICK_INTERVAL_MILLIS)
                val elapsed = currentStopwatchSeconds()
                if (elapsed != state.restTimerSeconds) {
                    state = state.copy(restTimerSeconds = elapsed)
                }
            }
        }
    }

    private fun shouldTick(mode: TimerMode): Boolean =
        state.isTimerRunning && !state.isTimerPaused && state.timerMode == mode

    private fun currentTimerRemainingMillis(): Long {
        if (timerEndTimeMillis == 0L) return timerDurationMillis.coerceAtLeast(0L)
        return (timerEndTimeMillis - timerClock()).coerceAtLeast(0L)
    }

    private fun currentStopwatchSeconds(): Int {
        return stopwatchSeconds(currentStopwatchElapsedMillis())
    }

    private fun currentStopwatchElapsedMillis(): Long {
        val runningMillis = stopwatchStartedAtMillis?.let { startedAt ->
            (timerClock() - startedAt).coerceAtLeast(0L)
        } ?: 0L
        return (stopwatchBaseMillis + runningMillis)
            .coerceAtMost(Int.MAX_VALUE.toLong() * MILLIS_PER_SECOND)
    }

    private fun stopwatchSeconds(elapsedMillis: Long): Int {
        return (elapsedMillis / MILLIS_PER_SECOND)
            .toInt()
    }

}

private const val MILLIS_PER_SECOND = 1_000L
private const val TICK_INTERVAL_MILLIS = 250L
