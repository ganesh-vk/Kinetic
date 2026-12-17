package app.kinetic.workout.presentation.workout

import app.kinetic.workout.timer.TimerServiceManager
import app.kinetic.workout.timer.PersistedTimer
import app.kinetic.workout.domain.model.preferences.TimerPreferences
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WorkoutTimerControllerTest {
    @Test
    fun `recovery restores remaining countdown without starting a new alert`() = runTest {
        var state = WorkoutTimerState()
        val service = RecordingTimerService().apply {
            recovered = PersistedTimer("saved", 10_000L, 8_750L, 10_000L)
        }
        val controller = WorkoutTimerController(backgroundScope, service, { 500L }) { state = it }
        controller.recoverRestTimer()
        assertEquals(9, state.restTimerSeconds)
        assertEquals(10, state.restTimerTotalSeconds)
        assertTrue(state.isTimerRunning)
        assertFalse(state.isTimerPaused)
        assertEquals(0, service.starts)
        controller.addRestTimerTime(15)
        assertEquals(25, state.restTimerTotalSeconds)
        assertEquals(25_000L, service.continuedTotal)
        controller.startStopwatch()
        controller.recoverRestTimer()
        assertEquals(TimerMode.STOPWATCH, state.timerMode)
        assertEquals(1, service.stops)
    }

    @Test
    fun `paused recovered countdown resumes without counting suspended time`() = runTest {
        var state = WorkoutTimerState()
        val service = RecordingTimerService().apply {
            recovered = PersistedTimer("paused", 0L, 8_750L, 10_000L, paused = true)
        }
        val controller = WorkoutTimerController(backgroundScope, service, { 500L }) { state = it }
        controller.recoverRestTimer()
        assertTrue(state.isTimerPaused)
        assertEquals(9, state.restTimerSeconds)
        controller.resumeRestTimer()
        assertFalse(state.isTimerPaused)
        assertEquals(0, service.starts)
    }
    @Test
    fun `countdown pause preserves milliseconds and resume excludes paused time`() = runTest {
        var clock = 0L
        var state = WorkoutTimerState()
        val service = RecordingTimerService()
        val controller = WorkoutTimerController(backgroundScope, service, { clock }) { state = it }
        controller.startRestTimer(10)
        clock = 1_250L
        controller.pauseRestTimer()
        assertEquals(8_750L, service.pausedAt)
        assertEquals(9, state.restTimerSeconds)
        clock = 20_000L
        controller.resumeRestTimer()
        clock = 20_750L
        controller.pauseRestTimer()
        assertEquals(8_000L, service.pausedAt)
        assertTrue(state.isTimerPaused)
    }

    @Test
    fun `stopwatch starting at clock origin preserves elapsed time across pause`() = runTest {
        var clock = 0L
        var state = WorkoutTimerState()
        val controller = WorkoutTimerController(backgroundScope, RecordingTimerService(), { clock }) { state = it }
        controller.startStopwatch()
        clock = 1_500L
        controller.pauseRestTimer()
        assertEquals(1, state.restTimerSeconds)
        clock = 30_000L
        controller.resumeRestTimer()
        clock = 30_500L
        controller.pauseRestTimer()
        assertEquals(2, state.restTimerSeconds)
    }

    @Test
    fun `adjusting a paused stopwatch keeps elapsed time paused`() = runTest {
        var clock = 100_000L
        var state = WorkoutTimerState()
        val controller = WorkoutTimerController(backgroundScope, RecordingTimerService(), { clock }) { state = it }
        controller.startStopwatch()
        clock = 110_000L
        controller.pauseRestTimer()
        controller.addRestTimerTime(15)
        assertEquals(25, state.restTimerSeconds)
        clock = 200_000L
        controller.addRestTimerTime(5)
        assertEquals(30, state.restTimerSeconds)
        controller.resumeRestTimer()
        clock = 202_000L
        controller.pauseRestTimer()
        assertEquals(32, state.restTimerSeconds)
    }

    @Test
    fun `reducing paused countdown to zero stops service and resets state`() = runTest {
        var state = WorkoutTimerState()
        val service = RecordingTimerService()
        val controller = WorkoutTimerController(backgroundScope, service, { 0L }) { state = it }
        controller.startRestTimer(10)
        controller.pauseRestTimer()
        controller.addRestTimerTime(-20)
        assertFalse(state.isTimerRunning)
        assertFalse(state.isTimerPaused)
        assertEquals(0, state.restTimerSeconds)
        assertEquals(1, service.stops)
    }
}

private class RecordingTimerService : TimerServiceManager {
    var recovered: PersistedTimer? = null
    var starts = 0
    var continuedTotal: Long? = null
    var pausedAt: Long? = null
    var stops = 0
    override fun recoverTimer(): PersistedTimer? = recovered
    override fun startTimer(durationMilliseconds: Long) { starts++ }
    override fun continueTimer(durationMilliseconds: Long, preferences: TimerPreferences, totalDurationMilliseconds: Long) {
        continuedTotal = totalDurationMilliseconds
    }
    override fun stopTimer() { stops++ }
    override fun pauseTimer(remainingMilliseconds: Long?) { pausedAt = remainingMilliseconds }
    override fun resumeTimer() = Unit
}
