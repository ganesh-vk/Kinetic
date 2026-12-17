package app.kinetic.workout.timer

/** Keeps a dismissed rest-timer notification hidden until a genuinely new timer starts. */
internal class TimerNotificationDismissalGate {
    private var activeTimerId: String? = null
    private var dismissed = false

    fun beginTimer(timerId: String, isContinuation: Boolean) {
        if (!isContinuation) {
            activeTimerId = timerId
            dismissed = false
        }
    }

    fun dismiss(timerId: String?) {
        if (timerId == activeTimerId) dismissed = true
    }

    fun shouldNotify(): Boolean = !dismissed
}
