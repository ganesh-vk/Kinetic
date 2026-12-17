package app.kinetic.workout.timer

import app.kinetic.workout.domain.model.preferences.TimerPreferences
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import platform.Foundation.NSDate
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUUID
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Local notifications own delivery while the app is suspended or terminated. Main-thread commands only. */
@OptIn(ExperimentalForeignApi::class)
class IosTimerServiceManager internal constructor(private val defaults: NSUserDefaults) : TimerServiceManager {
    constructor() : this(NSUserDefaults.standardUserDefaults)
    private val center = UNUserNotificationCenter.currentNotificationCenter()
    init {
        if (center.delegate == null) center.delegate = RestTimerNotificationDelegate
    }
    private fun now(): Long = (NSDate().timeIntervalSince1970 * MILLIS_PER_SECOND).toLong()
    private fun token(): String = TOKEN_PREFIX + NSUUID().UUIDString

    private fun read(): PersistedTimer? = defaults.stringForKey(KEY)?.let {
        runCatching { Json.decodeFromString<PersistedTimer>(it) }.getOrNull()
    }

    override fun startTimer(durationMilliseconds: Long) {
        replace(if (durationMilliseconds <= 0L) null else PersistedTimer(
            token(), now() + durationMilliseconds, durationMilliseconds, durationMilliseconds,
        ))
    }

    override fun continueTimer(durationMilliseconds: Long, preferences: TimerPreferences) {
        val total = read()?.totalMillis ?: durationMilliseconds
        continueTimer(durationMilliseconds, preferences, total)
    }

    override fun continueTimer(durationMilliseconds: Long, preferences: TimerPreferences, totalDurationMilliseconds: Long) {
        replace(if (durationMilliseconds <= 0L) null else PersistedTimer(
            token(), now() + durationMilliseconds, durationMilliseconds, totalDurationMilliseconds,
        ))
    }

    override fun pauseTimer(remainingMilliseconds: Long?) {
        val old = read() ?: return
        // Past its deadline the countdown has ended: leave its scheduled alert in place.
        if (old.canExpire(old.token, now())) return
        val next = old.pause(now(), token())
        replace(next.takeIf { it.remainingMillis > 0L })
    }

    override fun resumeTimer() {
        val old = read() ?: return
        if (old.paused) replace(old.resume(now(), token()))
    }

    override fun stopTimer() = replace(null)

    override fun recoverTimer(): PersistedTimer? {
        val old = read() ?: return null
        val remaining = old.remaining(now())
        if (remaining == 0L) {
            // The OS may already have delivered it. Never replay an expired alert on launch.
            replace(null)
            return null
        }
        return old.copy(remainingMillis = remaining)
    }

    private fun replace(next: PersistedTimer?) {
        val old = read()
        if (next == null) defaults.removeObjectForKey(KEY)
        else defaults.setObject(Json.encodeToString(next), forKey = KEY)
        old?.let {
            center.removePendingNotificationRequestsWithIdentifiers(listOf(it.token))
            center.removeDeliveredNotificationsWithIdentifiers(listOf(it.token))
        }
        if (next != null && !next.paused) schedule(next)
    }

    /** Retry scheduling after the explicit user permission request succeeds. */
    fun refreshSchedule() {
        read()?.takeIf { !it.paused && it.remaining(now()) > 0L }?.let(::schedule)
    }

    internal fun consumeForegroundExpiry(token: String): Boolean {
        val timer = read() ?: return false
        // The OS trigger, not wall time (which the user can change), establishes native expiry.
        if (timer.token != token || timer.paused) return false
        defaults.removeObjectForKey(KEY)
        center.removePendingNotificationRequestsWithIdentifiers(listOf(token))
        return true
    }

    private fun schedule(timer: PersistedTimer) {
        val content = UNMutableNotificationContent().apply {
            title = "Rest complete"
            sound = UNNotificationSound.defaultSound
        }
        val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(
            (timer.remaining(now()).toDouble() / MILLIS_PER_SECOND).coerceAtLeast(1.0), repeats = false,
        )
        center.addNotificationRequest(UNNotificationRequest.requestWithIdentifier(timer.token, content, trigger)) { _ ->
            // A completion can arrive after pause/reset/cancel. Remove that stale request, not the new one.
            dispatch_async(dispatch_get_main_queue()) {
                if (read()?.token != timer.token) {
                    center.removePendingNotificationRequestsWithIdentifiers(listOf(timer.token))
                    center.removeDeliveredNotificationsWithIdentifiers(listOf(timer.token))
                }
            }
        }
    }

    companion object {
        private const val KEY = "kinetic.restTimer.v1"
        private const val MILLIS_PER_SECOND = 1_000L
        internal const val TOKEN_PREFIX = "kinetic.rest."
    }
}
