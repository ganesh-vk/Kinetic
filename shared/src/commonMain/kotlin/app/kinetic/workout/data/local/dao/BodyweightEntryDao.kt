package app.kinetic.workout.data.local.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import app.kinetic.workout.data.local.entity.BodyweightEntryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.Instant

@Dao
interface BodyweightEntryDao {
    @Query("SELECT * FROM bodyweight_entries ORDER BY recorded_at DESC")
    fun getAllEntries(): Flow<List<BodyweightEntryEntity>>

    // Match the check-in screen's merge: an explicit measurement weight takes precedence for a shared ID.
    @Query("""
        SELECT weight_kg FROM (
            SELECT id, recorded_at, weight_kg FROM measurement_check_ins WHERE weight_kg IS NOT NULL
            UNION ALL
            SELECT b.id, COALESCE(m.recorded_at, b.recorded_at), b.weight_kg
            FROM bodyweight_entries b LEFT JOIN measurement_check_ins m ON m.id = b.id
            WHERE m.weight_kg IS NULL
        ) ORDER BY recorded_at DESC, id DESC LIMIT 1
    """)
    suspend fun getLatestRecordedWeightKg(): Double?

    @Query("SELECT * FROM bodyweight_entries WHERE id = :id")
    suspend fun getEntryById(id: String): BodyweightEntryEntity?

    @Query("SELECT * FROM bodyweight_entries WHERE recorded_at BETWEEN :start AND :end ORDER BY recorded_at ASC")
    suspend fun getEntriesInRange(start: Instant, end: Instant): List<BodyweightEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntry(entry: BodyweightEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntries(entries: List<BodyweightEntryEntity>)

    @Update
    suspend fun updateEntry(entry: BodyweightEntryEntity): Int

    @Delete
    suspend fun deleteEntry(entry: BodyweightEntryEntity)
}
