package app.kinetic.workout.ui.platform

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.Image
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import platform.Foundation.dataWithContentsOfFile
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class, kotlin.io.encoding.ExperimentalEncodingApi::class)
@Suppress("MagicNumber")
class PhotoStorageTest {
    @Test
    fun boundedFileCopyAndDimensionAwarePreviewPreserveRetainedOriginal() {
        val root = "${NSTemporaryDirectory()}kin196-${NSUUID().UUIDString}"
        val manager = NSFileManager.defaultManager
        manager.createDirectoryAtPath(root, true, null, null)
        val source = "$root/source.png"
        val retained = "$root/retained.jpg"
        val rejected = "$root/rejected.jpg"
        try {
            val png = Base64.decode(
                "iVBORw0KGgoAAAANSUhEUgAAIAAAAAABCAIAAAD5Kbc3AAAAMUlEQVR4nO3CMREAAAwDofdvuhWRFY7qVFVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVXV8QMaV+HSCimsIgAAAABJRU5ErkJggg==",
            )
            write(source, png)
            assertEquals(retained, copyBoundedPhoto(source, retained, false))
            assertEquals(png.size.toULong(), NSData.dataWithContentsOfFile(retained)?.length)
            val jpeg = assertNotNull(previewJpeg(retained))
            val bytes = ByteArray(jpeg.length.toInt())
            bytes.usePinned { platform.posix.memcpy(it.addressOf(0), jpeg.bytes, jpeg.length) }
            val preview = Image.makeFromEncoded(bytes)
            assertTrue(preview.width <= MAX_PHOTO_PREVIEW_EDGE)
            assertTrue(preview.height <= MAX_PHOTO_PREVIEW_EDGE)
            assertEquals(png.size.toULong(), NSData.dataWithContentsOfFile(retained)?.length)
            write(source, ByteArray(0))
            assertNull(copyBoundedPhoto(source, rejected, false))
            val chunk = ByteArray(8192)
            write(source, chunk, (MAX_PHOTO_IMPORT_BYTES / chunk.size + 1).toInt())
            assertNull(copyBoundedPhoto(source, rejected, false))
            assertTrue(!manager.fileExistsAtPath(rejected))
            assertTrue(manager.fileExistsAtPath(retained))
        } finally {
            manager.removeItemAtPath(root, null)
        }
    }

    @Test
    fun failedReadAfterPartialCopyRemovesOnlyNewFileAndClosesBothDescriptors() {
        var reads = 0
        assertFailedCopy(object : PhotoFileIo() {
            override fun read(file: Int, buffer: ByteArray): Long =
                if (++reads == 2) -1L else super.read(file, buffer)
        })
        assertEquals(2, reads)
    }

    @Test
    fun failedAndZeroWritesAfterShortWriteCleanPartialFiles() {
        for (failure in listOf(-1L, 0L)) {
            var writes = 0
            assertFailedCopy(object : PhotoFileIo() {
                override fun write(file: Int, buffer: ByteArray, offset: Int, length: Int): Long =
                    if (++writes == 2) failure else super.write(file, buffer, offset, minOf(length, 7))
            })
            assertEquals(2, writes)
        }
    }

    @Test
    fun failedCloseRejectsCopyAndRemovesPartialWithoutRetryingDescriptors() {
        assertFailedCopy(object : PhotoFileIo() {
            override fun close(file: Int): Int {
                assertEquals(0, super.close(file))
                return -1
            }
        })
    }

    @Test
    fun shortWritesCompleteAndExistingDestinationIsNeverOverwrittenOrRemoved() = withPhotoFiles { source, destination, retained ->
        val io = object : PhotoFileIo() {
            override fun write(file: Int, buffer: ByteArray, offset: Int, length: Int): Long =
                super.write(file, buffer, offset, minOf(length, 7))
        }
        assertEquals(destination, copyBoundedPhoto(source, destination, false, io))
        assertContentEquals(readBytes(source), readBytes(destination))
        val previous = readBytes(retained)
        assertNull(copyBoundedPhoto(source, retained, false))
        assertContentEquals(previous, readBytes(retained))
    }

    @Test
    fun sourceGrowthBeyondStreamingCapRemovesNewFile() {
        var reads = 0
        assertFailedCopy(object : PhotoFileIo() {
            override fun read(file: Int, buffer: ByteArray): Long {
                reads++
                return buffer.size.toLong()
            }
        })
        assertEquals(MAX_PHOTO_IMPORT_BYTES / 8192 + 1, reads.toLong())
    }

    @Test
    fun failedNormalizedJpegWriteRemovesNewCopy() = withPhotoFiles { source, destination, _ ->
        write(source, Base64.decode(
            "iVBORw0KGgoAAAANSUhEUgAAIAAAAAABCAIAAAD5Kbc3AAAAMUlEQVR4nO3CMREAAAwDofdvuhWRFY7qVFVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVVXV8QMaV+HSCimsIgAAAABJRU5ErkJggg==",
        ))
        var writes = 0
        val io = object : PhotoFileIo() {
            override fun write(file: Int, buffer: ByteArray, offset: Int, length: Int): Long =
                if (++writes == 2) -1L else super.write(file, buffer, offset, length)
        }
        assertNull(copyBoundedPhoto(source, destination, true, io))
        assertEquals(2, writes)
        assertTrue(!NSFileManager.defaultManager.fileExistsAtPath(destination))
    }

    private fun assertFailedCopy(io: PhotoFileIo) = withPhotoFiles { source, destination, retained ->
        val closedFiles = mutableSetOf<Int>()
        val trackingIo = object : PhotoFileIo() {
            override fun read(file: Int, buffer: ByteArray): Long = io.read(file, buffer)
            override fun write(file: Int, buffer: ByteArray, offset: Int, length: Int): Long = io.write(file, buffer, offset, length)
            override fun close(file: Int): Int {
                assertTrue(closedFiles.add(file), "Descriptor closed more than once")
                return io.close(file)
            }
        }
        val previous = readBytes(retained)
        assertNull(copyBoundedPhoto(source, destination, false, trackingIo))
        assertEquals(2, closedFiles.size)
        assertTrue(!NSFileManager.defaultManager.fileExistsAtPath(destination))
        assertContentEquals(previous, readBytes(retained))
    }

    private fun withPhotoFiles(test: (String, String, String) -> Unit) {
        val root = "${NSTemporaryDirectory()}kin197-${NSUUID().UUIDString}"
        val manager = NSFileManager.defaultManager
        assertTrue(manager.createDirectoryAtPath(root, true, null, null))
        try {
            val source = "$root/source.jpg"
            val retained = "$root/retained.jpg"
            write(source, ByteArray(16_384) { (it % 127).toByte() })
            write(retained, byteArrayOf(1, 2, 3))
            test(source, "$root/new.jpg", retained)
        } finally {
            assertTrue(manager.removeItemAtPath(root, null))
        }
    }

    private fun readBytes(path: String): ByteArray {
        val data = assertNotNull(NSData.dataWithContentsOfFile(path))
        return ByteArray(data.length.toInt()).also { bytes ->
            bytes.usePinned { platform.posix.memcpy(it.addressOf(0), data.bytes, data.length) }
        }
    }

    private fun write(path: String, bytes: ByteArray, repeats: Int = 1) {
        val file = requireNotNull(fopen(path, "wb"))
        try {
            if (bytes.isNotEmpty()) bytes.usePinned { pinned ->
                repeat(repeats) { assertEquals(bytes.size.toULong(), fwrite(pinned.addressOf(0), 1u, bytes.size.toULong(), file)) }
            }
        } finally {
            fclose(file)
        }
    }
}
