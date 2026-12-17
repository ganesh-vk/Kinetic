package app.kinetic.workout.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(
    tableName = "session_planned_set_targets",
    indices = [
        Index("session_exercise_id"),
        Index(value = ["session_exercise_id", "set_order"], unique = true),
    ],
    foreignKeys = [
        ForeignKey(
            entity = SessionExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_exercise_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
@Serializable
data class SessionPlannedSetTargetEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "session_exercise_id")
    val sessionExerciseId: Long,
    @ColumnInfo(name = "set_order")
    val setOrder: Int,
    @ColumnInfo(name = "set_type")
    val setType: String,
    @ColumnInfo(name = "target_reps")
    val targetReps: Int?,
)
