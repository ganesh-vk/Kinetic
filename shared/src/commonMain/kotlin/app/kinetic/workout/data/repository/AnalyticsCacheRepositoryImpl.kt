package app.kinetic.workout.data.repository

import app.kinetic.workout.application.StaleUserDataWriteException
import app.kinetic.workout.application.UserDataWriteCoordinator
import app.kinetic.workout.data.local.dao.AnalyticsCacheDao
import app.kinetic.workout.data.local.entity.AnalyticsCacheEntity
import app.kinetic.workout.domain.repository.AnalyticsCacheRepository

class AnalyticsCacheRepositoryImpl(
    private val dao: AnalyticsCacheDao,
    private val writeCoordinator: UserDataWriteCoordinator = UserDataWriteCoordinator(),
) : AnalyticsCacheRepository {
    override suspend fun get(cacheKey: String): String? = dao.get(cacheKey)

    override suspend fun put(cacheKey: String, payload: String) {
        writeCoordinator.withWrite {
            dao.put(AnalyticsCacheEntity(cacheKey, payload))
        }
    }

    override suspend fun putIfCurrent(cacheKey: String, payload: String, generation: Long): Boolean =
        try {
            writeCoordinator.withWrite(generation) {
                dao.put(AnalyticsCacheEntity(cacheKey, payload))
            }
            true
        } catch (_: StaleUserDataWriteException) {
            false
        }

    override suspend fun invalidate() {
        writeCoordinator.withWrite {
            dao.invalidate()
        }
    }
}
