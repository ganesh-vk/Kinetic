package app.kinetic.workout.ui.platform

import androidx.compose.runtime.Composable
import app.kinetic.workout.timer.IosTimerServiceManager
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

@Composable
@OptIn(ExperimentalForeignApi::class)
actual fun rememberWorkoutReminderPermissionRequester(onResult: (Boolean) -> Unit): () -> Unit = {
    UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(
        UNAuthorizationOptionAlert or UNAuthorizationOptionSound,
    ) { granted, _ ->
        dispatch_async(dispatch_get_main_queue()) {
            if (granted) IosTimerServiceManager().refreshSchedule()
            onResult(granted)
        }
    }
}
