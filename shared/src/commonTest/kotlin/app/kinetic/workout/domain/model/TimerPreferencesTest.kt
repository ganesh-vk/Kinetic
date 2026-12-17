package app.kinetic.workout.domain.model

import app.kinetic.workout.domain.model.preferences.TimerPreferences
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class TimerPreferencesTest {
    @Test
    fun legacyPreferencesRemainReadableWithRetiredCountdownFlag() {
        val preferences = Json.decodeFromString<TimerPreferences>("""{"defaultRestTimeSeconds":120,"autoStartRestTimer":true}""")
        assertEquals(120, preferences.defaultRestTimeSeconds)
        assertEquals(true, preferences.autoStartRestTimer)
        assertFalse(preferences.autoStartStopwatch)
        assertFalse(preferences.pickerStopwatch)
        assertNull(preferences.pickerDurationSeconds)
    }

    @Test
    fun zeroManualDurationAndLegacyContradictoryFlagsRoundTrip() {
        val preferences = Json.decodeFromString<TimerPreferences>(
            """{"defaultRestTimeSeconds":0,"autoStartRestTimer":true,"autoStartStopwatch":true}""",
        )
        assertEquals(0, preferences.defaultRestTimeSeconds)
        assertEquals(true, preferences.autoStartStopwatch)
        assertEquals(preferences, Json.decodeFromString<TimerPreferences>(Json.encodeToString(preferences)))
    }
}
