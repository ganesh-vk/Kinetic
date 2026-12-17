package app.kinetic.workout.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable

@Entity(
    tableName = "measurement_check_ins",
    indices = [Index("recorded_at")],
)
@Serializable
data class MeasurementCheckInEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "recorded_at")
    val recordedAt: Instant,
    @ColumnInfo(name = "notes")
    val notes: String? = null,
    @ColumnInfo(name = "weight_kg")
    val weightKg: Double? = null,
    @ColumnInfo(name = "is_empty_stomach")
    val isEmptyStomach: Boolean? = null,
    @ColumnInfo(name = "photo_uris")
    val photoUris: String = "",
)
