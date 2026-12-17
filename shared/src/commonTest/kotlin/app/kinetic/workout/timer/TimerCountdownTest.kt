package app.kinetic.workout.timer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TimerCountdownTest {

    @Test
    fun `countdown keeps the initial second until it elapses`() {
        assertEquals(90, timerRemainingSeconds(90, 0L))
        assertEquals(90, timerRemainingSeconds(90, 999L))
        assertEquals(89, timerRemainingSeconds(90, 1_000L))
    }

    @Test
    fun `countdown clamps elapsed time and remaining milliseconds`() {
        assertEquals(0, timerRemainingSeconds(90, 90_000L))
        assertEquals(0, timerRemainingSeconds(90, 120_000L))
        assertEquals(2, timerRemainingSeconds(1_501L))
        assertEquals(Int.MAX_VALUE, timerRemainingSeconds(Long.MAX_VALUE))
        assertEquals(0, timerRemainingSeconds(-1L))
    }

    @Test
    fun `expiry gate only consumes a running timer once`() {
        val gate = TimerExpiryGate()

        assertFalse(gate.consume(0L))
        gate.start()
        assertFalse(gate.consume(1L))
        assertTrue(gate.consume(0L))
        assertFalse(gate.consume(0L))
    }

    @Test
    fun `expiry gate ignores a late callback after cancellation and resets on restart`() {
        val gate = TimerExpiryGate()

        gate.start()
        gate.cancel()
        assertFalse(gate.consume(0L))

        gate.start()
        assertTrue(gate.consume(0L))
    }

    @Test
    fun `notification dismissal persists through continuation and resets for a new timer`() {
        val gate = TimerNotificationDismissalGate()

        gate.beginTimer(timerId = "timer-1", isContinuation = false)
        assertTrue(gate.shouldNotify())
        gate.dismiss("timer-1")
        repeat(3) {
            gate.beginTimer(timerId = "timer-1", isContinuation = true)
            assertFalse(gate.shouldNotify())
        }

        gate.beginTimer(timerId = "timer-2", isContinuation = false)
        assertTrue(gate.shouldNotify())
        gate.dismiss("timer-1")
        assertTrue(gate.shouldNotify())
    }
}
