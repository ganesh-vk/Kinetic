package app.kinetic.workout.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.kinetic.workout.data.local.entity.SessionSummaryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.Instant

@Dao
interface SessionSummaryDao {
    @Query("SELECT * FROM session_summaries WHERE session_id = :sessionId")
    suspend fun getSummaryBySessionId(sessionId: String): SessionSummaryEntity?

    @Query("SELECT * FROM session_summaries ORDER BY completed_at DESC")
    fun getAllSummaries(): Flow<List<SessionSummaryEntity>>

    @Query("SELECT * FROM session_summaries WHERE completed_at BETWEEN :start AND :end ORDER BY completed_at DESC")
    suspend fun getSummariesInRange(start: Instant, end: Instant): List<SessionSummaryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSummary(summary: SessionSummaryEntity)

    @Delete
    suspend fun deleteSummary(summary: SessionSummaryEntity)
}
