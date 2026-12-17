package app.kinetic.workout.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import app.kinetic.workout.data.local.entity.MeasurementCheckInEntity
import app.kinetic.workout.data.local.entity.MeasurementDefinitionEntity
import app.kinetic.workout.data.local.entity.MeasurementValueEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MeasurementDao {
    @Query("SELECT * FROM measurement_definitions ORDER BY display_order, name")
    fun observeDefinitions(): Flow<List<MeasurementDefinitionEntity>>

    @Query("SELECT * FROM measurement_check_ins ORDER BY recorded_at DESC, id")
    fun observeCheckIns(): Flow<List<MeasurementCheckInEntity>>

    @Query("SELECT * FROM measurement_values ORDER BY check_in_id, definition_id")
    fun observeValues(): Flow<List<MeasurementValueEntity>>

    @Query("SELECT * FROM measurement_definitions WHERE id = :id")
    suspend fun getDefinition(id: String): MeasurementDefinitionEntity?

    @Query("SELECT * FROM measurement_definitions")
    suspend fun getDefinitions(): List<MeasurementDefinitionEntity>

    @Query("SELECT * FROM measurement_check_ins WHERE id = :id")
    suspend fun getCheckIn(id: String): MeasurementCheckInEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDefinitions(definitions: List<MeasurementDefinitionEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDefinition(definition: MeasurementDefinitionEntity)

    @Query("UPDATE measurement_definitions SET is_archived = 1 WHERE id = :id AND is_built_in = 0")
    suspend fun archiveDefinition(id: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCheckIn(checkIn: MeasurementCheckInEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertValues(values: List<MeasurementValueEntity>)

    @Query("DELETE FROM measurement_values WHERE check_in_id = :checkInId")
    suspend fun deleteValues(checkInId: String)

    @Query("DELETE FROM measurement_check_ins WHERE id = :id")
    suspend fun deleteCheckIn(id: String): Int

    @Transaction
    suspend fun replaceCheckIn(checkIn: MeasurementCheckInEntity, values: List<MeasurementValueEntity>) {
        deleteValues(checkIn.id)
        insertCheckIn(checkIn)
        insertValues(values)
    }
}
