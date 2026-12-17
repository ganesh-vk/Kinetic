package app.kinetic.workout.timer

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.kinetic.workout.shared.R

class RestTimerExpiryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        expire(context, intent.getStringExtra(RestTimerService.EXTRA_TIMER_INSTANCE_ID))
    }

    companion object {
        const val CHANNEL_ID = "rest_timer_scheduled_expiry_system"
        internal const val LEGACY_CHANNEL_ID = "rest_timer_scheduled_expiry"

        internal fun expire(context: Context, token: String?) {
            AndroidTimerStore(context).expire(token) {
                val manager = context.getSystemService(NotificationManager::class.java)
                manager.cancel(RestTimerService.NOTIFICATION_ID)
                context.stopService(Intent(context, RestTimerService::class.java))
                if (NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                    val channelId = createChannel(context)
                    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
                    manager.notify(
                        RestTimerService.EXPIRY_NOTIFICATION_ID,
                        NotificationCompat.Builder(context, channelId)
                            .setSmallIcon(R.drawable.ic_notification_timer)
                            .setContentTitle("Rest complete")
                            .setAutoCancel(true)
                            .setContentIntent(launch?.let {
                                PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                            })
                            .build(),
                    )
                }
            }
        }

        internal fun createChannel(
            context: Context,
            channelId: String = CHANNEL_ID,
            legacyChannelId: String = LEGACY_CHANNEL_ID,
        ): String {
            val manager = context.getSystemService(NotificationManager::class.java)
            val legacy = manager.getNotificationChannel(legacyChannelId)
            // Channel sounds cannot be changed by the app after installation. Only replace
            // the old bundled default; never evade a user's mute, lower importance or sound.
            if (legacy != null && !canReplaceBundledDefault(context, legacy)) return legacyChannelId
            manager.createNotificationChannel(
                NotificationChannel(channelId, "Rest complete", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                    )
                    enableVibration(true)
                },
            )
            return channelId
        }

        private fun canReplaceBundledDefault(context: Context, channel: NotificationChannel): Boolean {
            val sound = channel.sound ?: return false
            return channel.importance == NotificationManager.IMPORTANCE_HIGH &&
                channel.shouldVibrate() &&
                sound.scheme == "android.resource" && sound.authority == context.packageName &&
                sound.path?.removePrefix("/")?.toIntOrNull() != null &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !channel.hasUserSetSound())
        }
    }
}
