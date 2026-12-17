package app.kinetic.workout.assistant

import android.content.Context
import app.kinetic.workout.assistant.settings.SecureStore
import app.kinetic.workout.core.logging.Logger
import java.io.File

/** Assistant settings as one [EncryptedFile] under `noBackupFilesDir` (never part of Auto Backup). */
internal class AndroidSecureStore(context: Context, logger: Logger) : SecureStore {
    private val file = EncryptedFile(File(context.noBackupFilesDir, "assistant.bin"), logger, "assistant settings")

    override fun read(): String? = synchronized(this) { file.read() }

    override fun write(value: String): Unit = synchronized(this) { file.write(value) }
}
