package app.kinetic.workout.platform

import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import platform.UIKit.UINotificationFeedbackGenerator
import platform.UIKit.UINotificationFeedbackType

actual object HapticManager {
    actual fun performHaptic(type: HapticType) {
        when (type) {
            HapticType.LIGHT -> {
                val generator = UIImpactFeedbackGenerator(style = UIImpactFeedbackStyle.UIImpactFeedbackStyleLight)
                generator.impactOccurred()
            }
            HapticType.MEDIUM -> {
                val generator = UIImpactFeedbackGenerator(style = UIImpactFeedbackStyle.UIImpactFeedbackStyleMedium)
                generator.impactOccurred()
            }
            HapticType.HEAVY -> {
                val generator = UIImpactFeedbackGenerator(style = UIImpactFeedbackStyle.UIImpactFeedbackStyleHeavy)
                generator.impactOccurred()
            }
            HapticType.SUCCESS -> {
                val generator = UINotificationFeedbackGenerator()
                generator.notificationOccurred(UINotificationFeedbackType.UINotificationFeedbackTypeSuccess)
            }
            HapticType.ERROR -> {
                val generator = UINotificationFeedbackGenerator()
                generator.notificationOccurred(UINotificationFeedbackType.UINotificationFeedbackTypeError)
            }
        }
    }
}
