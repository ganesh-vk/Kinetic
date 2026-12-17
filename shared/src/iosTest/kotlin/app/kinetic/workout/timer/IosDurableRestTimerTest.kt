package app.kinetic.workout.timer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.Foundation.NSDate
import platform.Foundation.NSRunLoop
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUUID
import platform.Foundation.runUntilDate
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter

@OptIn(ExperimentalForeignApi::class)
class IosDurableRestTimerTest {
    @Test
    fun overdueWallDeadlineRemovesStillPendingIntervalNotification() {
        val suite = "kinetic.timer.test." + NSUUID().UUIDString
        val defaults = NSUserDefaults(suiteName = suite)
        val manager = IosTimerServiceManager(defaults)
        val center = UNUserNotificationCenter.currentNotificationCenter()
        var token: String? = null
        try {
            val timer = PersistedTimer(
                token = IosTimerServiceManager.TOKEN_PREFIX + NSUUID().UUIDString,
                deadlineMillis = 1L,
                remainingMillis = DURATION,
                totalMillis = DURATION,
            )
            token = timer.token
            val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(
                NATIVE_INTERVAL_SECONDS, repeats = false,
            )
            // Insert directly: no manager scheduling completion may independently cancel this fixture.
            var added = false
            var addFailed = false
            center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(
                timer.token, UNMutableNotificationContent(), trigger,
            )) { error ->
                addFailed = error != null
                added = true
            }
            awaitNative { added }
            assertFalse(addFailed, "Native fixture notification could not be scheduled")
            // Confirm a real interval request exists before simulating a wall-clock jump.
            awaitNative { pendingTokens(center).contains(timer.token) }
            defaults.setObject(Json.encodeToString(timer), forKey = "kinetic.restTimer.v1")
            assertNull(manager.recoverTimer())
            assertNull(defaults.stringForKey("kinetic.restTimer.v1"))
            awaitNative { !pendingTokens(center).contains(timer.token) }
            assertFalse(manager.consumeForegroundExpiry(timer.token))
        } finally {
            manager.stopTimer()
            token?.let { center.removePendingNotificationRequestsWithIdentifiers(listOf(it)) }
            defaults.removePersistentDomainForName(suite)
        }
    }

    private fun pendingTokens(center: UNUserNotificationCenter): List<String> {
        var tokens: List<String>? = null
        center.getPendingNotificationRequestsWithCompletionHandler { requests ->
            tokens = requests.map { (it as UNNotificationRequest).identifier }
        }
        awaitNative { tokens != null }
        return assertNotNull(tokens)
    }

    private fun awaitNative(condition: () -> Boolean) {
        val deadline = NSDate().timeIntervalSince1970 + NATIVE_TIMEOUT_SECONDS
        while (!condition() && NSDate().timeIntervalSince1970 < deadline) {
            NSRunLoop.currentRunLoop.runUntilDate(NSDate(timeIntervalSinceNow = NATIVE_POLL_SECONDS))
        }
        assertTrue(condition(), "Native notification operation did not complete")
    }

    @Test
    fun foregroundExpiryEventConsumesCurrentTokenOnlyOnceAndRejectsResetToken() {
        val manager = IosTimerServiceManager()
        manager.stopTimer()
        try {
            manager.startTimer(DURATION)
            val first = assertNotNull(manager.recoverTimer())
            assertTrue(manager.consumeForegroundExpiry(first.token))
            assertFalse(manager.consumeForegroundExpiry(first.token))
            manager.startTimer(DURATION)
            val next = assertNotNull(manager.recoverTimer())
            assertFalse(manager.consumeForegroundExpiry(first.token))
            manager.pauseTimer()
            assertFalse(manager.consumeForegroundExpiry(next.token))
        } finally {
            manager.stopTimer()
        }
    }

    @Test
    fun timerDeadlineAndPauseSurviveManagerRecreationAndCancel() {
        val manager = IosTimerServiceManager()
        manager.stopTimer()
        try {
            manager.startTimer(DURATION)
            val first = assertNotNull(manager.recoverTimer())
            val recreated = assertNotNull(IosTimerServiceManager().recoverTimer())
            assertEquals(first.token, recreated.token)
            assertEquals(first.deadlineMillis, recreated.deadlineMillis)
            manager.pauseTimer()
            val paused = assertNotNull(IosTimerServiceManager().recoverTimer())
            assertTrue(paused.paused)
            assertNotEquals(first.token, paused.token)
            assertFalse(manager.consumeForegroundExpiry(first.token))
            manager.resumeTimer()
            val resumed = assertNotNull(IosTimerServiceManager().recoverTimer())
            assertFalse(resumed.paused)
            assertNotEquals(paused.token, resumed.token)
            assertFalse(manager.consumeForegroundExpiry(paused.token))
            manager.stopTimer()
            assertNull(IosTimerServiceManager().recoverTimer())
            assertFalse(manager.consumeForegroundExpiry(resumed.token))
        } finally {
            manager.stopTimer()
        }
    }

    companion object {
        private const val DURATION = 3_600_000L
        private const val NATIVE_TIMEOUT_SECONDS = 10.0
        private const val NATIVE_POLL_SECONDS = 0.01
        private const val NATIVE_INTERVAL_SECONDS = 3_600.0
    }
}
