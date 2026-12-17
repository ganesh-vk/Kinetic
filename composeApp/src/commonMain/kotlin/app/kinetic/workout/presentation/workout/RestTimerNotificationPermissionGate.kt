package app.kinetic.workout.presentation.workout

/** Limits the notification permission prompt to one running countdown per workout session. */
internal class RestTimerNotificationPermissionGate {
    private var requestedSessionId: String? = null

    fun consumeRequest(sessionId: String?, isTimerRunning: Boolean, timerMode: TimerMode): Boolean {
        if (
            sessionId == null ||
            sessionId == requestedSessionId ||
            !isTimerRunning ||
            timerMode != TimerMode.TIMER
        ) {
            return false
        }
        requestedSessionId = sessionId
        return true
    }
}
