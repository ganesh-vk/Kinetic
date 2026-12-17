package app.kinetic.workout.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.kinetic.workout.ui.components.WorkoutPhotos
import app.kinetic.workout.ui.platform.copyPhotoToAppStorage
import app.kinetic.workout.ui.platform.copyPickedPhotos
import app.kinetic.workout.ui.platform.MAX_PHOTO_IMPORT_BYTES
import app.kinetic.workout.ui.platform.decodePhotoPreview
import app.kinetic.workout.ui.platform.MAX_PHOTO_PREVIEW_EDGE
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test

class WorkoutPhotosUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun dimensionAwareDecodeBoundsPixelsAndPreservesEncodedOriginal() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "preview-${System.nanoTime()}.png")
        val bytes = android.util.Base64.decode(
            "iVBORw0KGgoAAAANSUhEUgAAIAAAAAABCAIAAAD5Kbc3AAAAMUlEQVR4nO3CMREAAAwDofdvuhWRFY7qVFVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVXV8QMaV+HSCimsIgAAAABJRU5ErkJggg==",
            android.util.Base64.DEFAULT,
        )
        try {
            file.writeBytes(bytes)
            val preview = requireNotNull(decodePhotoPreview(file))
            org.junit.Assert.assertTrue(preview.width <= MAX_PHOTO_PREVIEW_EDGE)
            org.junit.Assert.assertTrue(preview.height <= MAX_PHOTO_PREVIEW_EDGE)
            preview.recycle()
            assertArrayEquals(bytes, file.readBytes())
            file.writeBytes(byteArrayOf(1))
            org.junit.Assert.assertNull(decodePhotoPreview(file))
        } finally {
            file.delete()
        }
    }

    @Test fun cancelledImportDeletesCopiesThatWereNotHandedToTheCaller() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = File(context.cacheDir, "photo-cancel-${System.nanoTime()}").apply { mkdirs() }
        try {
            var returned = false
            val job = launch(Dispatchers.Default) {
                val self = coroutineContext.job
                copyPickedPhotos(listOf(1, 2), root, relative = true) {
                    ByteArrayInputStream(byteArrayOf(1, 2)).use { copyPhotoToAppStorage(root, it, true) }
                        .also { self.cancel() }
                }
                returned = true
            }
            job.join()
            org.junit.Assert.assertFalse(returned)
            assertEquals(0, File(root, "check_in_photos").list().orEmpty().size)
        } finally {
            root.walkBottomUp().forEach { it.delete() }
        }
    }

    @Test fun boundedCopyRejectsEmptyAndOversizeStreamsWithoutDeletingRetainedOriginals() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = File(context.cacheDir, "photo-limit-${System.nanoTime()}").apply { mkdirs() }
        try {
            val original = copyPhotoToAppStorage(root, ByteArrayInputStream(byteArrayOf(1, 2)), true)
            val before = File(root, "check_in_photos").list()!!.toSet()
            for (length in listOf(0L, MAX_PHOTO_IMPORT_BYTES, MAX_PHOTO_IMPORT_BYTES + 1)) {
                val stream = object : InputStream() {
                    var remaining = length
                    override fun read(): Int = if (remaining-- > 0) 1 else -1
                    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                        if (remaining <= 0) return -1
                        val count = minOf(remaining, length.toLong()).toInt()
                        bytes.fill(1, offset, offset + count)
                        remaining -= count
                        return count
                    }
                }
                val result = runCatching { copyPhotoToAppStorage(root, stream, true) }
                if (length == MAX_PHOTO_IMPORT_BYTES) {
                    val accepted = File(root, result.getOrThrow())
                    assertEquals(MAX_PHOTO_IMPORT_BYTES, accepted.length())
                    accepted.delete()
                } else {
                    org.junit.Assert.assertTrue(result.isFailure)
                }
                assertEquals(before, File(root, "check_in_photos").list()!!.toSet())
                assertArrayEquals(byteArrayOf(1, 2), File(root, original).readBytes())
            }
        } finally {
            root.walkBottomUp().forEach { it.delete() }
        }
    }

    @Test fun appOwnedCopyWithRelativeReferenceRendersPreviewsAndRemovesWithoutRequiringPickerGrant() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val bytes = ByteArrayOutputStream().also { stream ->
            val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.BLUE)
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, stream)
            bitmap.recycle()
        }.toByteArray()
        val reference = ByteArrayInputStream(bytes).use { copyPhotoToAppStorage(context.filesDir, it, relative = true) }
        val ownedFile = File(context.filesDir, reference)
        try {
            assertArrayEquals(bytes, ownedFile.readBytes())
            val photos = mutableStateOf(listOf(reference))
            compose.setContent { MaterialTheme { WorkoutPhotos(photos.value, true, { photos.value = it }) } }
            compose.waitUntil(timeoutMillis = 5000) {
                compose.onAllNodesWithContentDescription("Workout photo 1").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Workout photo 1").assertIsDisplayed().performClick()
            compose.onNodeWithText("Workout photo").assertIsDisplayed()
            compose.onNodeWithText("Close").performClick()
            compose.onNodeWithText("Remove").performClick()
            compose.runOnIdle { assertEquals(emptyList<String>(), photos.value) }
            // As with check-in photos, removing references does not erase app-owned copies needed by local backups.
            assertArrayEquals(bytes, ownedFile.readBytes())
        } finally {
            ownedFile.delete()
        }
    }
}
