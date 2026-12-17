package app.kinetic.workout.platform

import app.kinetic.workout.core.result.runCatchingCancellable
import kotlinx.coroutines.IO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSString
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene

actual object ShareManager {
    actual suspend fun shareFile(contents: String, fileName: String, mimeType: String): Boolean {
        return runCatchingCancellable {
            val fileUrl = withContext(Dispatchers.IO) {
                val url = checkNotNull(NSURL.fileURLWithPath(NSTemporaryDirectory()).URLByAppendingPathComponent(fileName))
                check((contents as NSString).writeToURL(url, true, NSUTF8StringEncoding, null))
                url
            }
            withContext(Dispatchers.Main) {
                val rootViewController = checkNotNull(UIApplication.sharedApplication.firstKeyWindow?.rootViewController)
                val activityViewController = UIActivityViewController(
                    activityItems = listOf(fileUrl),
                    applicationActivities = null,
                )
                activityViewController.popoverPresentationController?.apply {
                    sourceView = rootViewController.view
                    sourceRect = rootViewController.view.bounds
                }
                rootViewController.presentViewController(
                    viewControllerToPresent = activityViewController,
                    animated = true,
                    completion = null,
                )
            }
        }.isSuccess
    }
}

private val UIApplication.firstKeyWindow: UIWindow?
    get() = connectedScenes
        .filterIsInstance<UIWindowScene>()
        .firstOrNull { it.activationState == UISceneActivationStateForegroundActive }
        ?.keyWindow
