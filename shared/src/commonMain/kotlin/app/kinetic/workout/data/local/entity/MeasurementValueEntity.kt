package app.kinetic.workout.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import kotlinx.serialization.Serializable

@Entity(
    tableName = "measurement_values",
    primaryKeys = ["check_in_id", "definition_id"],
    indices = [Index("definition_id")],
    foreignKeys = [
        ForeignKey(
            entity = MeasurementCheckInEntity::class,
            parentColumns = ["id"],
            childColumns = ["check_in_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = MeasurementDefinitionEntity::class,
            parentColumns = ["id"],
            childColumns = ["definition_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
)
@Serializable
data class MeasurementValueEntity(
    @ColumnInfo(name = "check_in_id")
    val checkInId: String,
    @ColumnInfo(name = "definition_id")
    val definitionId: String,
    @ColumnInfo(name = "value_cm")
    val valueCm: Double,
)
