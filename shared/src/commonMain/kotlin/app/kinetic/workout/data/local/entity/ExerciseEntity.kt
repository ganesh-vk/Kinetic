package app.kinetic.workout.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable

@Entity(
    tableName = "exercises",
    indices = [Index("name")],
)
@Serializable
data class ExerciseEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "aliases_json")
    val aliasesJson: String,
    @ColumnInfo(name = "description")
    val description: String?,
    @ColumnInfo(name = "primary_muscle_group")
    val primaryMuscleGroup: String?,
    @ColumnInfo(name = "secondary_muscle_groups_json")
    val secondaryMuscleGroupsJson: String,
    @ColumnInfo(name = "equipment_json")
    val equipmentJson: String,
    @ColumnInfo(name = "mechanics_type")
    val mechanicsType: String?,
    @ColumnInfo(name = "force_type")
    val forceType: String?,
    @ColumnInfo(name = "category")
    val category: String,
    @ColumnInfo(name = "default_rest_seconds")
    val defaultRestSeconds: Int = 90,
    @ColumnInfo(name = "weight_unit_override")
    val weightUnitOverride: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Instant,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Instant,
    @ColumnInfo(name = "tracking_type")
    val trackingType: String = "WEIGHT_REPS",
)
