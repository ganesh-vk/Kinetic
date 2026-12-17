package app.kinetic.workout.timer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.CountDownTimer
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import app.kinetic.workout.shared.R

/** Optional live countdown display. The durable store/alarm, not this service, owns expiry. */
class RestTimerService : Service() {
    private var countDownTimer: CountDownTimer? = null
    private var countdownWakeLock: PowerManager.WakeLock? = null
    private var state: PersistedTimer? = null
    private val notificationDismissalGate = TimerNotificationDismissalGate()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISMISS) {
            notificationDismissalGate.dismiss(intent.getStringExtra(EXTRA_TIMER_INSTANCE_ID))
            return START_NOT_STICKY
        }
        val next = AndroidTimerStore(this).read()
        if (next == null) {
            // A start can race a stop or expiry. Stopping before startForeground crashes the app.
            startForeground(
                NOTIFICATION_ID,
                NotificationCompat.Builder(this, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_notification_timer)
                    .setSilent(true)
                    .build(),
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val continuation = state?.instanceId == next.instanceId
        state = next
        notificationDismissalGate.beginTimer(next.instanceId, continuation)
        // Every foreground-service start must satisfy the platform's foreground deadline.
        startForeground(NOTIFICATION_ID, createNotification(next))
        if (!notificationDismissalGate.shouldNotify()) stopForeground(STOP_FOREGROUND_REMOVE)
        countDownTimer?.cancel()
        releaseCountdownWakeLock()
        if (!next.paused) {
            // Best effort on-time ticking while alive; only the scheduled alarm survives process death.
            val remaining = next.remaining(timerClockMillis())
            countdownWakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:rest-countdown").apply {
                    setReferenceCounted(false)
                    acquire(remaining.coerceAtMost(Long.MAX_VALUE - WAKE_LOCK_GRACE_MILLIS) + WAKE_LOCK_GRACE_MILLIS)
                }
            countDownTimer = object : CountDownTimer(next.remaining(timerClockMillis()).coerceAtLeast(1L), TICK_MILLIS) {
                override fun onTick(millisUntilFinished: Long) {
                    if (AndroidTimerStore(this@RestTimerService).read()?.token != next.token) return
                    if (notificationDismissalGate.shouldNotify()) {
                        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, createNotification(next))
                    }
                }

                override fun onFinish() {
                    RestTimerExpiryReceiver.expire(this@RestTimerService, next.token)
                }
            }.start()
        }
        return START_NOT_STICKY
    }

    private fun createNotification(timer: PersistedTimer): Notification {
        val remaining = timer.remaining(timerClockMillis())
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        val progress = if (timer.totalMillis > 0L) {
            ((timer.totalMillis - remaining).coerceAtLeast(0L).toDouble() / timer.totalMillis * PROGRESS_MAX)
                .toInt().coerceIn(0, PROGRESS_MAX)
        } else PROGRESS_MAX
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(if (timer.paused) "Paused" else "Resting")
            .setSmallIcon(R.drawable.ic_notification_timer)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setRequestPromotedOngoing(true)
            .setProgress(PROGRESS_MAX, progress, false)
            .setStyle(NotificationCompat.ProgressStyle()
                .setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(PROGRESS_MAX)))
                .setProgress(progress))
            .setContentIntent(launch?.let {
                PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            })
            .setDeleteIntent(PendingIntent.getService(
                this, 1,
                Intent(this, RestTimerService::class.java).apply {
                    action = ACTION_DISMISS
                    data = Uri.parse("kinetic://rest-dismiss/${timer.instanceId}")
                    putExtra(EXTRA_TIMER_INSTANCE_ID, timer.instanceId)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ))
        // The system chronometer is the only running number, so it cannot drift from a stale text
        // update. It floors seconds; the offset makes it match the app's rounded-up countdown.
        if (!timer.paused) {
            builder.setWhen(System.currentTimeMillis() + remaining + CHRONOMETER_ROUNDING_MILLIS)
                .setUsesChronometer(true).setChronometerCountDown(true)
        } else {
            val seconds = timerRemainingSeconds(remaining)
            builder.setContentText("%d:%02d".format(seconds / 60, seconds % 60))
                .setShowWhen(false).setShortCriticalText("Paused")
        }
        return builder.build()
    }

    override fun onDestroy() {
        countDownTimer?.cancel()
        releaseCountdownWakeLock()
        super.onDestroy()
    }

    private fun releaseCountdownWakeLock() {
        countdownWakeLock?.let { if (it.isHeld) it.release() }
        countdownWakeLock = null
    }

    companion object {
        private const val PROGRESS_MAX = 100
        private const val TICK_MILLIS = 1_000L
        private const val CHRONOMETER_ROUNDING_MILLIS = 999L
        private const val WAKE_LOCK_GRACE_MILLIS = 5_000L
        const val CHANNEL_ID = "rest_timer_channel"
        const val SILENT_EXPIRY_CHANNEL_ID = "rest_timer_silent_expiry_channel"
        const val NOTIFICATION_ID = 1
        const val EXPIRY_NOTIFICATION_ID = 2
        const val ACTION_START = "app.kinetic.workout.timer.START"
        const val ACTION_DISMISS = "app.kinetic.workout.timer.DISMISS"
        const val EXTRA_TIMER_INSTANCE_ID = "timer_instance_id"

        fun createNotificationChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Rest Timer", NotificationManager.IMPORTANCE_LOW))
            // Retain the old silent channel/settings; all new expiry delivery uses one OS-owned audible channel.
            manager.createNotificationChannel(
                NotificationChannel(SILENT_EXPIRY_CHANNEL_ID, "Rest Timer silent alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    enableVibration(false)
                },
            )
            RestTimerExpiryReceiver.createChannel(context)
        }
    }
}
