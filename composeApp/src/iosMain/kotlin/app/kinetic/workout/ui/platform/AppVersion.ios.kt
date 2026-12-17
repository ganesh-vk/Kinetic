package app.kinetic.workout.ui.platform

import androidx.compose.runtime.Composable
import platform.Foundation.NSBundle

@Composable
actual fun appVersionLabel(): String {
    val bundle = NSBundle.mainBundle
    val version = bundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: ""
    val build = bundle.objectForInfoDictionaryKey("CFBundleVersion") as? String
    return if (build.isNullOrEmpty()) version else "$version ($build)"
}
