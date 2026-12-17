package app.kinetic.workout.platform

enum class HapticType {
    LIGHT,
    MEDIUM,
    HEAVY,
    SUCCESS,
    ERROR,
}

expect object HapticManager {
    fun performHaptic(type: HapticType)
}
