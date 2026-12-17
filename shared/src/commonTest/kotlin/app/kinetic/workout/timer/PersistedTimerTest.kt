package app.kinetic.workout.timer

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PersistedTimerTest {
    @Test
    fun `serialized deadline survives recreation without restarting duration`() {
        val original = PersistedTimer("start", 10_000L, 10_000L, 10_000L)
        val recovered = Json.decodeFromString<PersistedTimer>(Json.encodeToString(original))
        assertEquals(7_500L, recovered.remaining(2_500L))
        assertFalse(recovered.canExpire("start", 9_999L))
        assertTrue(recovered.canExpire("start", 10_000L))
    }

    @Test
    fun `pause resume use authoritative deadline and invalidate old scheduled token`() {
        val original = PersistedTimer("start", 10_000L, 10_000L, 10_000L)
        val paused = original.pause(1_250L, "pause")
        assertEquals(8_750L, paused.remaining(100_000L))
        assertFalse(paused.canExpire("start", 100_000L))
        assertFalse(paused.canExpire("pause", 100_000L))
        val resumed = paused.resume(100_000L, "resume")
        assertEquals(108_750L, resumed.deadlineMillis)
        assertFalse(resumed.canExpire("start", 200_000L))
        assertFalse(resumed.canExpire("pause", 200_000L))
        assertTrue(resumed.canExpire("resume", 108_750L))
        assertEquals(original.instanceId, resumed.instanceId)
    }

    @Test
    fun `reset and continuation cannot accept an older expiry`() {
        val reset = PersistedTimer("reset", 20_000L, 10_000L, 10_000L)
        assertFalse(reset.canExpire("old", 30_000L))
        val extended = reset.copy(token = "extend", deadlineMillis = 40_000L)
        assertFalse(extended.canExpire("reset", 50_000L))
        assertFalse(extended.canExpire("extend", 39_999L))
        assertTrue(extended.canExpire("extend", 40_000L))
    }
}
