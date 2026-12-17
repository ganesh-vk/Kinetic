package app.kinetic.workout.timer

import android.app.NotificationManager
import android.app.NotificationChannel
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.kinetic.workout.shared.R
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RestTimerAudioTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val channelId = "timer-system-test-${java.util.UUID.randomUUID()}"
    private val legacyChannelId = "timer-legacy-test-${java.util.UUID.randomUUID()}"

    @Test
    fun expiryUsesSystemNotificationSoundAndReplacesOnlyTheBundledLegacyDefault() = withIsolatedChannels { manager ->
        val legacy = NotificationChannel(legacyChannelId, "Legacy", NotificationManager.IMPORTANCE_HIGH).apply {
            // An obsolete compiled resource ID must not survive an app update as the default.
            setSound(Uri.parse("android.resource://${context.packageName}/123"), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            enableVibration(true)
        }
        manager.createNotificationChannel(legacy)
        assertEquals(channelId, RestTimerExpiryReceiver.createChannel(context, channelId, legacyChannelId))
        val channel = manager.getNotificationChannel(channelId)
        assertEquals(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), channel.sound)
        assertEquals(AudioAttributes.USAGE_NOTIFICATION_EVENT, channel.audioAttributes.usage)
        assertFalse(channel.canBypassDnd())
        assertNotNull(manager.getNotificationChannel(legacyChannelId))
    }

    @Test
    fun legacyMuteIsNotBypassed() = withIsolatedChannels { manager ->
        val legacy = NotificationChannel(legacyChannelId, "Muted", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null)
            enableVibration(true)
        }
        manager.createNotificationChannel(legacy)
        assertEquals(legacyChannelId, RestTimerExpiryReceiver.createChannel(context, channelId, legacyChannelId))
        assertNull(manager.getNotificationChannel(channelId))
        assertNull(manager.getNotificationChannel(legacyChannelId).sound)
    }

    @Test
    fun loweredLegacyImportanceIsNotBypassed() = withIsolatedChannels { manager ->
        manager.createNotificationChannel(NotificationChannel(legacyChannelId, "Quiet", NotificationManager.IMPORTANCE_LOW).apply {
            setSound(Uri.parse("android.resource://${context.packageName}/123"), null)
            enableVibration(true)
        })
        assertEquals(legacyChannelId, RestTimerExpiryReceiver.createChannel(context, channelId, legacyChannelId))
        assertNull(manager.getNotificationChannel(channelId))
    }

    @Test
    fun customLegacySoundIsNotReplaced() = withIsolatedChannels { manager ->
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        manager.createNotificationChannel(NotificationChannel(legacyChannelId, "Custom", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(sound, null)
            enableVibration(true)
        })
        assertEquals(legacyChannelId, RestTimerExpiryReceiver.createChannel(context, channelId, legacyChannelId))
        assertEquals(sound, manager.getNotificationChannel(legacyChannelId).sound)
        assertNull(manager.getNotificationChannel(channelId))
    }

    @Test
    fun installedSystemChannelMuteIsNeverReset() = withIsolatedChannels { manager ->
        manager.createNotificationChannel(NotificationChannel(channelId, "Muted", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null)
        })
        assertEquals(channelId, RestTimerExpiryReceiver.createChannel(context, channelId, legacyChannelId))
        assertNull(manager.getNotificationChannel(channelId).sound)
    }

    private fun withIsolatedChannels(test: (NotificationManager) -> Unit) {
        assertNotEquals("app.kinetic.workout", context.packageName)
        val manager = context.getSystemService(NotificationManager::class.java)
        val ids = listOf(channelId, legacyChannelId)
        ids.forEach(manager::deleteNotificationChannel)
        try { test(manager) } finally { ids.forEach(manager::deleteNotificationChannel) }
    }

    @Test
    fun expiryNotificationChannelDoesNotDuplicateTheServiceChime() {
        RestTimerService.createNotificationChannel(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = manager.getNotificationChannel(RestTimerService.SILENT_EXPIRY_CHANNEL_ID)

        assertNotNull(channel)
        assertNull(channel.sound)
        assertFalse(channel.shouldVibrate())
    }

    @Test
    fun bundledChimeDecodesAsAnAudibleLengthAlarmClip() {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val player = MediaPlayer.create(context, R.raw.timer_chime, attributes, 0)
        assertNotNull(player)
        try {
            assertTrue(player.duration >= 1_000)
            assertTrue(player.duration <= 3_000)
        } finally {
            player.release()
        }
    }
}
