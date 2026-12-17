package app.kinetic.workout.presentation.workout

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RestTimerNotificationPermissionGateTest {

    @Test
    fun `requests only for a running countdown and only once`() {
        val gate = RestTimerNotificationPermissionGate()

        assertFalse(gate.consumeRequest("session-1", isTimerRunning = false, timerMode = TimerMode.TIMER))
        assertFalse(gate.consumeRequest("session-1", isTimerRunning = true, timerMode = TimerMode.STOPWATCH))
        assertTrue(gate.consumeRequest("session-1", isTimerRunning = true, timerMode = TimerMode.TIMER))
        assertFalse(gate.consumeRequest("session-1", isTimerRunning = true, timerMode = TimerMode.TIMER))
    }

    @Test
    fun `a new session can request after the prior session consumed its request`() {
        val gate = RestTimerNotificationPermissionGate()

        assertFalse(gate.consumeRequest(null, isTimerRunning = true, timerMode = TimerMode.TIMER))
        assertTrue(gate.consumeRequest("session-1", isTimerRunning = true, timerMode = TimerMode.TIMER))

        assertTrue(gate.consumeRequest("session-2", isTimerRunning = true, timerMode = TimerMode.TIMER))
    }
}
