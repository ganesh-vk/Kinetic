package app.kinetic.workout.domain.repository

interface AnalyticsCacheRepository {
    suspend fun get(cacheKey: String): String?

    suspend fun put(cacheKey: String, payload: String)

    suspend fun putIfCurrent(cacheKey: String, payload: String, generation: Long): Boolean {
        put(cacheKey, payload)
        return true
    }

    suspend fun invalidate()
}
