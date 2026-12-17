package app.kinetic.workout.domain.model.preferences

import kotlinx.serialization.Serializable

@Serializable
data class TimerPreferences(
    /** Manual clock default only; automatic rest uses the exercise configuration. */
    val defaultRestTimeSeconds: Int = 90,
    /** Legacy JSON field, retained for old preferences/backups; ignored at runtime. */
    val autoStartRestTimer: Boolean = false,
    val autoStartStopwatch: Boolean = false,
    /** Whether automatic rest uses the exercise's rest or the workout template's rest for it. */
    val restDurationSource: RestDurationSource = RestDurationSource.EXERCISE,
    val pickerStopwatch: Boolean = false,
    val pickerDurationSeconds: Int? = null,
    /** Legacy backup field; expiry vibration is always enabled at runtime. */
    val vibrateOnTimerComplete: Boolean = true,
    /** Legacy backup field; platform timer services own expiry audio behavior. */
    val playSoundOnTimerComplete: Boolean = true,
    val showTimerOverlay: Boolean = true,
    val timerPosition: TimerPosition = TimerPosition.BOTTOM,
    val timerFontSize: TimerFontSize = TimerFontSize.MEDIUM,
    val showTimerInStatusBar: Boolean = false,
    val countdownStyle: CountdownStyle = CountdownStyle.NUMERIC,
)

@Serializable
enum class RestDurationSource {
    EXERCISE,
    TEMPLATE,
}

@Serializable
enum class TimerPosition {
    TOP,
    BOTTOM,
    FLOATING,
}

@Serializable
enum class TimerFontSize {
    SMALL,
    MEDIUM,
    LARGE,
}

@Serializable
enum class CountdownStyle {
    NUMERIC,
    ANALOG,
    MINIMAL,
}
