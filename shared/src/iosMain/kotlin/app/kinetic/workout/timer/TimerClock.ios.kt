package app.kinetic.workout.timer

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import platform.darwin.mach_continuous_time
import platform.darwin.mach_timebase_info
import platform.darwin.mach_timebase_info_data_t

@OptIn(ExperimentalForeignApi::class)
actual fun timerClockMillis(): Long = memScoped {
    val timebase = alloc<mach_timebase_info_data_t>()
    mach_timebase_info(timebase.ptr)
    val nanoseconds = mach_continuous_time().toDouble() * timebase.numer.toDouble() / timebase.denom.toDouble()
    (nanoseconds / 1_000_000.0).toLong()
}
