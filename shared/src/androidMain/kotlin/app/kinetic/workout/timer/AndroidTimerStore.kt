package app.kinetic.workout.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.AtomicFile
import java.io.File
import java.util.UUID
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** All timer commands and expiry claims share this lock in the app's single process. */
internal class AndroidTimerStore(
    private val context: Context,
    private val clock: () -> Long = ::timerClockMillis,
) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "rest-timer.json"))
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val epoch: String get() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1).toString()

    fun read(): PersistedTimer? = synchronized(lock) { readLocked() }

    // Keep the service handoff ordered with recovery, replacement and the receiver's expiry claim.
    fun <T> orderedCommand(command: () -> T): T = synchronized(lock, command)

    fun recover(): PersistedTimer? = synchronized(lock) {
        val old = readLocked() ?: return@synchronized null
        // Never replay an overdue alert on app launch (including after a force-stop).
        if (old.remaining(clock()) == 0L) return@synchronized replace(old, null)
        replace(old, old)
    }

    fun start(duration: Long, continuation: Boolean = false, totalDuration: Long? = null): PersistedTimer? = synchronized(lock) {
        val old = readLocked()
        replace(old, if (duration <= 0L) null else PersistedTimer(
            token = UUID.randomUUID().toString(),
            deadlineMillis = clock() + duration,
            remainingMillis = duration,
            totalMillis = totalDuration ?: if (continuation) old?.totalMillis ?: duration else duration,
            clockEpoch = epoch,
            instanceId = if (continuation) old?.instanceId ?: UUID.randomUUID().toString() else UUID.randomUUID().toString(),
        ))
    }

    fun pause(): PersistedTimer? = synchronized(lock) {
        val old = readLocked() ?: return@synchronized null
        // Past its deadline the countdown has ended: keep it so its pending expiry alert is still delivered.
        if (old.canExpire(old.token, clock())) return@synchronized old
        val paused = old.pause(clock(), UUID.randomUUID().toString())
        replace(old, paused.takeIf { it.remainingMillis > 0L })
    }

    fun resume(): PersistedTimer? = synchronized(lock) {
        val old = readLocked() ?: return@synchronized null
        if (!old.paused) return@synchronized old
        replace(old, old.resume(clock(), UUID.randomUUID().toString()))
    }

    fun stop() = synchronized(lock) { replace(readLocked(), null); Unit }

    /** Persistence is cleared before delivery, so ticker/alarm/recreated receiver cannot duplicate it. */
    fun expire(token: String?, deliver: () -> Unit): Boolean = synchronized(lock) {
        val old = readLocked() ?: return@synchronized false
        if (!old.canExpire(token, clock())) return@synchronized false
        replace(old, null)
        deliver()
        true
    }

    private fun readLocked(): PersistedTimer? {
        // openRead inside readFully restores legacy backup-only state, even without a base file.
        val state = runCatching { Json.decodeFromString<PersistedTimer>(file.readFully().decodeToString()) }.getOrNull()
        if (state == null || state.clockEpoch != epoch) {
            file.delete()
            return null
        }
        return state
    }

    @Suppress("TooGenericExceptionCaught") // AtomicFile rollback must run for any serialization/I/O failure.
    private fun replace(old: PersistedTimer?, next: PersistedTimer?): PersistedTimer? {
        if (next == null) {
            file.delete()
        } else {
            val stream = file.startWrite()
            try {
                stream.write(Json.encodeToString(next).encodeToByteArray())
                file.finishWrite(stream)
            } catch (failure: Exception) {
                file.failWrite(stream)
                throw failure
            }
        }
        old?.let { alarms.cancel(alarmIntent(it.token)) }
        if (next != null && !next.paused) {
            // Deliberately inexact: no exact-alarm access or policy workaround.
            alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, next.deadlineMillis, alarmIntent(next.token))
        }
        return next
    }

    private fun alarmIntent(token: String): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, RestTimerExpiryReceiver::class.java).apply {
            data = Uri.parse("kinetic://rest-expiry/$token")
            putExtra(RestTimerService.EXTRA_TIMER_INSTANCE_ID, token)
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private val lock = Any()
    }
}
