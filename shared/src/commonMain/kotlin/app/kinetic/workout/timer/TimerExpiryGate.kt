package app.kinetic.workout.timer

/**
 * Keeps a timer's expiry event one-shot and prevents a cancelled timer from
 * delivering a late expiry callback.
 */
internal class TimerExpiryGate {
    private var isOpen = false

    fun start() {
        isOpen = true
    }

    fun cancel() {
        isOpen = false
    }

    fun consume(remainingMilliseconds: Long): Boolean {
        if (!isOpen || remainingMilliseconds > 0L) return false
        isOpen = false
        return true
    }
}
