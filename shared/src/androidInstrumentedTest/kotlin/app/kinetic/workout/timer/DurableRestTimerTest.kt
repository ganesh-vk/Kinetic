package app.kinetic.workout.timer

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DurableRestTimerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var clock = timerClockMillis()
    private val store get() = AndroidTimerStore(context) { clock }

    @Before
    fun prepare() {
        // Only the library's isolated instrumentation app owns these timer files/alarms.
        assertNotEquals("app.kinetic.workout", context.packageName)
        store.stop()
    }

    @After
    fun cleanup() { store.stop() }

    @Test
    fun deadlineAndPauseSurviveStoreRecreationAndCancelRejectsOldAlarm() {
        val started = store.start(DURATION)!!
        clock += ELAPSED
        val recreated = store.read()!!
        assertEquals(started.deadlineMillis, recreated.deadlineMillis)
        assertEquals(DURATION - ELAPSED, recreated.remaining(clock))
        val paused = store.pause()!!
        clock += DURATION
        assertEquals(DURATION - ELAPSED, store.read()!!.remaining(clock))
        assertFalse(store.expire(started.token) { error("Stale alert") })
        assertFalse(store.expire(paused.token) { error("Paused alert") })
        val resumed = store.resume()!!
        assertNotEquals(paused.token, resumed.token)
        assertEquals(clock + DURATION - ELAPSED, resumed.deadlineMillis)
        store.stop()
        clock += DURATION
        assertFalse(store.expire(resumed.token) { error("Canceled alert") })
        assertNull(store.read())
    }

    @Test
    fun resetAndExtensionInvalidateStaleScheduledExpiry() {
        val first = store.start(DURATION)!!
        val reset = store.start(DURATION)!!
        assertNotEquals(first.instanceId, reset.instanceId)
        val extended = store.start(DURATION * 2, continuation = true, totalDuration = DURATION * 2)!!
        assertEquals(DURATION * 2, store.read()!!.totalMillis)
        assertEquals(reset.instanceId, extended.instanceId)
        assertNotEquals(reset.token, extended.token)
        clock += DURATION
        assertFalse(store.expire(first.token) { error("Stale reset") })
        assertFalse(store.expire(reset.token) { error("Stale extension") })
        assertFalse(store.expire(extended.token) { error("Early alert") })
        clock += DURATION
        var deliveries = 0
        assertTrue(store.expire(extended.token) { deliveries++ })
        assertFalse(store.expire(extended.token) { deliveries++ })
        assertEquals(1, deliveries)
        assertNull(store.read())
    }

    @Test
    fun simultaneousTickerAndRecreatedAlarmReceiverCanClaimOnlyOnce() {
        val token = store.start(DURATION)!!.token
        clock += DURATION
        val executor = Executors.newFixedThreadPool(2)
        val start = CountDownLatch(1)
        try {
            val claims = (1..2).map {
                executor.submit<Boolean> { start.await(); store.expire(token) {} }
            }
            start.countDown()
            assertEquals(1, claims.count { it.get() })
            assertNull(store.read())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun backupOnlyAtomicFileRecoversBeforeCheckingBaseExistence() {
        val timer = store.start(DURATION)!!
        val base = File(context.noBackupFilesDir, "rest-timer.json")
        val backup = File(context.noBackupFilesDir, "rest-timer.json.bak")
        assertTrue(base.renameTo(backup))
        assertFalse(base.exists())
        assertTrue(backup.exists())
        assertEquals(timer, store.recover())
        assertTrue(base.exists())
        assertFalse(backup.exists())
        assertEquals(timer, store.read())
    }

    @Test
    fun overduePauseKeepsTimerForItsExpiryAlert() {
        val started = store.start(DURATION)!!
        clock += DURATION
        assertEquals(started, store.pause())
        var deliveries = 0
        assertTrue(store.expire(started.token) { deliveries++ })
        assertEquals(1, deliveries)
        assertNull(store.read())
    }

    @Test
    fun overdueRecoveryClearsStateWithoutReplayingExpiry() {
        val token = store.start(DURATION)!!.token
        clock += DURATION
        assertNull(store.recover())
        assertFalse(store.expire(token) { error("Replayed alert") })
        assertNull(store.read())
    }

    @Test
    fun aDifferentBootEpochOrCorruptTimerFileCannotRecoverOrAlert() {
        val timer = store.start(DURATION)!!
        val file = File(context.noBackupFilesDir, "rest-timer.json")
        store.stop()
        file.writeText(Json.encodeToString(timer.copy(clockEpoch = "different-boot")))
        assertNull(store.recover())
        assertFalse(store.expire(timer.token) { error("Old boot alert") })
        file.writeText("not timer JSON")
        assertNull(store.recover())
        assertFalse(file.exists())
    }

    @Test
    fun scheduledExpiryUsesOrdinaryAudibleChannelWithoutDndBypass() {
        RestTimerExpiryReceiver.createChannel(context)
        val channel = context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(RestTimerExpiryReceiver.CHANNEL_ID)
        assertNotNull(channel.sound)
        assertTrue(channel.shouldVibrate())
        assertFalse(channel.canBypassDnd())
        assertEquals(AudioAttributes.USAGE_NOTIFICATION_EVENT, channel.audioAttributes.usage)
    }

    companion object {
        private const val DURATION = 3_600_000L
        private const val ELAPSED = 1_250L
    }
}
