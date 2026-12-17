package app.kinetic.workout.timer

import kotlinx.cinterop.ExperimentalForeignApi
import platform.darwin.NSObject
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationPresentationOptionAlert
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/** Retained because UNUserNotificationCenter's delegate is weak. */
@OptIn(ExperimentalForeignApi::class)
internal object RestTimerNotificationDelegate : NSObject(), UNUserNotificationCenterDelegateProtocol {
    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        willPresentNotification: UNNotification,
        withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
    ) {
        dispatch_async(dispatch_get_main_queue()) {
            val token = willPresentNotification.request.identifier
            val stale = token.startsWith(IosTimerServiceManager.TOKEN_PREFIX) && !IosTimerServiceManager().consumeForegroundExpiry(token)
            withCompletionHandler(if (stale) 0uL else UNNotificationPresentationOptionAlert or UNNotificationPresentationOptionSound)
        }
    }
}
