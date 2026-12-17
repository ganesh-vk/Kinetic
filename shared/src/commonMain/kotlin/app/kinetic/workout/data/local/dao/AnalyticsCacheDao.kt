package app.kinetic.workout.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.kinetic.workout.data.local.entity.AnalyticsCacheEntity

@Dao
interface AnalyticsCacheDao {
    @Query("SELECT payload FROM analytics_cache WHERE cache_key = :cacheKey")
    suspend fun get(cacheKey: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(cache: AnalyticsCacheEntity)

    @Query("DELETE FROM analytics_cache")
    suspend fun invalidate()
}
