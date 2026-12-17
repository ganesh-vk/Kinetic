package app.kinetic.workout.platform

expect object ShareManager {
    suspend fun shareFile(contents: String, fileName: String, mimeType: String): Boolean
}
