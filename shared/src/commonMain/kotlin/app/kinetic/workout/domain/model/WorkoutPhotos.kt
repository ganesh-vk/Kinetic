package app.kinetic.workout.domain.model

const val MAX_WORKOUT_PHOTOS = 10

/** Only picker-owned relative references; never arbitrary paths from an imported backup. */
fun validWorkoutPhotos(photos: List<String>): Boolean = photos.size <= MAX_WORKOUT_PHOTOS &&
    photos.distinct().size == photos.size && photos.all {
        it.startsWith("check_in_photos/photo_") && it.endsWith(".jpg") &&
            it.removePrefix("check_in_photos/").all { char -> char.isLetterOrDigit() || char in "_-." } &&
            ".." !in it
    }
