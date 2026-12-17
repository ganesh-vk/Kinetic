package app.kinetic.workout.timer

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.usleep

class IosTimerClockTest {
    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun continuousClockAdvancesWhileProcessIsAlive() {
        val before = timerClockMillis()

        usleep(20_000u)

        assertTrue(timerClockMillis() > before)
    }
}
