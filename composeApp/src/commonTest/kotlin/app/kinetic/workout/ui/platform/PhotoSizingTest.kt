package app.kinetic.workout.ui.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PhotoSizingTest {
    @Test
    fun sampling_bounds_portrait_landscape_and_extreme_dimensions() {
        assertEquals(1, photoSampleSize(2048, 2048))
        assertEquals(2, photoSampleSize(2049, 10))
        assertEquals(4, photoSampleSize(8000, 6000))
        assertEquals(16, photoSampleSize(8000, 6000, PHOTO_THUMBNAIL_EDGE))
        assertTrue(photoSampleSize(Int.MAX_VALUE, Int.MAX_VALUE, 0) > 0)
        for ((width, height) in listOf(6000 to 8000, 100000 to 1, Int.MAX_VALUE to Int.MAX_VALUE)) {
            val sample = photoSampleSize(width, height)
            assertTrue(width.toLong() <= MAX_PHOTO_PREVIEW_EDGE.toLong() * sample)
            assertTrue(height.toLong() <= MAX_PHOTO_PREVIEW_EDGE.toLong() * sample)
        }
    }
}
