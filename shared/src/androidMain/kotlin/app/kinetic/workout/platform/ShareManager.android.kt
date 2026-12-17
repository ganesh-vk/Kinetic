package app.kinetic.workout.platform

import app.kinetic.workout.core.result.runCatchingCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

private var context: Context? = null

fun initShareManager(ctx: Context) {
    context = ctx.applicationContext
}

actual object ShareManager {
    actual suspend fun shareFile(contents: String, fileName: String, mimeType: String): Boolean {
        val ctx = context ?: return false
        return runCatchingCancellable {
            val uri = withContext(Dispatchers.IO) {
                val exportDirectory = File(ctx.cacheDir, "exports").apply { mkdirs() }
                val exportFile = File(exportDirectory, fileName).apply { writeText(contents, Charsets.UTF_8) }
                FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", exportFile)
            }
            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TITLE, fileName)
                    clipData = android.content.ClipData.newRawUri(fileName, uri)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                ctx.startActivity(Intent.createChooser(intent, fileName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }.isSuccess
    }
}
