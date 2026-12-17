package app.kinetic.workout.timer

import android.os.SystemClock

actual fun timerClockMillis(): Long = SystemClock.elapsedRealtime()
