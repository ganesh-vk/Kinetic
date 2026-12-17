@file:Suppress("MagicNumber")

package app.kinetic.workout.ui.components

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SetDurationTimerTest {
    @Test fun `blank timer starts at zero and uses elapsed clock not ticks`() {
        val timer = SetDurationTimer().start("", 1_000)
        assertTrue(timer.running)
        assertEquals("0", timer.seconds(1_999))
        assertEquals("12", timer.seconds(13_345))
        assertEquals(timer, timer.start("100", 20_000))
    }

    @Test fun `stop and resume preserve partial seconds and exclude paused time`() {
        val stopped = SetDurationTimer().start("30", 1_000).stop(2_700)
        assertFalse(stopped.running)
        assertEquals("31", stopped.seconds(99_000))
        val resumed = stopped.start("31", 99_000)
        assertEquals("32", resumed.seconds(99_300))
    }

    @Test fun `editing stopped time replaces elapsed base`() {
        val stopped = SetDurationTimer().start("30", 0).stop(1_700)
        assertEquals("6", stopped.start("5", 10_000).seconds(11_000))
        assertEquals("0", stopped.start("", 10_000).seconds(10_000))
        val subsecond = SetDurationTimer().start("", 0).stop(700)
        assertEquals("0", subsecond.start("", 10_000).seconds(10_500))
    }

    @Test fun `invalid values and backwards clock cannot produce negative duration`() {
        for (value in listOf("-1", "bad", "")) {
            assertEquals("0", SetDurationTimer().start(value, 1_000).seconds(500))
        }
        assertEquals("20", SetDurationTimer().start("20", 1_000).stop(500).seconds(0))
        assertTrue(SetDurationTimer().start(Long.MAX_VALUE.toString(), 0).elapsedMillis(5_000) > 0)
    }

    @Test fun `saved row inputs restore running and paused stopwatches without changing legacy drafts`() {
        val timer = SetDurationTimer().start("45", 1_000)
        for (state in listOf(timer, timer.stop(2_750))) {
            val input = SetInputState(setOrder = 3, durationSeconds = state.seconds(2_750), durationTimer = state)
            assertEquals(input, Json.decodeFromString<SetInputState>(Json.encodeToString(input)))
        }
        assertEquals(SetDurationTimer(), Json.decodeFromString<SetInputState>("""{"durationSeconds":"30"}""").durationTimer)
    }

    @Test fun `long treadmill durations never wrap to the last two minutes digits`() {
        assertEquals("100:01", formatDurationDigits(secondsToDurationDigits("6001")))
        assertEquals("6001", durationDigitsToSeconds(secondsToDurationDigits("6001")))
        assertEquals("60:00", formatDurationDigits(secondsToDurationDigits("3600")))
    }
}
