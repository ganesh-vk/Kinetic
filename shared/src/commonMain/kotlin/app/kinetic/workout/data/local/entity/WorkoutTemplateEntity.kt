package app.kinetic.workout.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(
    tableName = "workout_templates",
    indices = [
        Index("id", unique = true),
        Index("name", unique = true),
    ],
)
@Serializable
data class WorkoutTemplateEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "name", collate = ColumnInfo.NOCASE)
    val name: String,
    @ColumnInfo(name = "description")
    val description: String?,
    @ColumnInfo(name = "estimated_duration_seconds")
    val estimatedDurationSeconds: Long?,
    @ColumnInfo(name = "notes")
    val notes: String?,
)
