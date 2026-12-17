package app.kinetic.workout.core.time

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant

interface ClockProvider {
    fun now(): Instant
}

object SystemClockProvider : ClockProvider {
    override fun now(): Instant = Clock.System.now()
}
