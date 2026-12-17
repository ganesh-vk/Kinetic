package app.kinetic.workout.assistant

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import app.kinetic.workout.core.logging.Logger
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val TAG = "AssistantStore"
private const val KEYSTORE = "AndroidKeyStore"
private const val KEY_ALIAS = "kinetic.assistant"
private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val KEY_SIZE_BITS = 256
private const val GCM_TAG_BITS = 128
private const val GCM_IV_BYTES = 12

/**
 * A file encrypted with the assistant's non-exportable Android Keystore AES/GCM key, stored as
 * `iv || ciphertext` and replaced atomically. [label] names the contents in logs.
 */
internal class EncryptedFile(file: File, private val logger: Logger, private val label: String) {
    private val file = AtomicFile(file)

    fun read(): String? = readBytes()?.decodeToString()

    fun write(value: String) = writeBytes(value.encodeToByteArray())

    fun readBytes(): ByteArray? = try {
        val bytes = file.readFully()
        if (bytes.size <= GCM_IV_BYTES) {
            null
        } else {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, AssistantKey.get(), GCMParameterSpec(GCM_TAG_BITS, bytes, 0, GCM_IV_BYTES))
            cipher.doFinal(bytes, GCM_IV_BYTES, bytes.size - GCM_IV_BYTES)
        }
    } catch (ignored: FileNotFoundException) {
        null
    } catch (error: GeneralSecurityException) {
        logger.w(TAG, "Could not decrypt $label (${error::class.simpleName})")
        null
    } catch (error: IOException) {
        logger.w(TAG, "Could not read $label (${error::class.simpleName})")
        null
    }

    fun writeBytes(value: ByteArray) {
        val encrypted = try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, AssistantKey.get())
            cipher.iv + cipher.doFinal(value)
        } catch (error: GeneralSecurityException) {
            logger.e(TAG, "Could not encrypt $label (${error::class.simpleName})")
            return
        }
        val stream = try {
            file.startWrite()
        } catch (error: IOException) {
            logger.e(TAG, "Could not save $label (${error::class.simpleName})")
            return
        }
        try {
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (error: IOException) {
            file.failWrite(stream)
            logger.e(TAG, "Could not save $label (${error::class.simpleName})")
        }
    }

    fun delete() = file.delete()
}

/** One key for all assistant files; synchronized so concurrent first use cannot generate two. */
private object AssistantKey {
    @Synchronized
    fun get(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .build(),
        )
        return generator.generateKey()
    }
}
