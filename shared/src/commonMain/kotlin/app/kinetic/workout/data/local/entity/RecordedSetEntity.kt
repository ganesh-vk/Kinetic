package app.kinetic.workout.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(
    tableName = "recorded_sets",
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
data class RecordedSetEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "session_exercise_id")
    val sessionExerciseId: Long,
    @ColumnInfo(name = "set_order")
    val setOrder: Int,
    @ColumnInfo(name = "set_type")
    val setType: String,
    @ColumnInfo(name = "reps")
    val reps: Int,
    @ColumnInfo(name = "weight_kg")
    val weightKg: Double?,
    @ColumnInfo(name = "duration_seconds")
    val durationSeconds: Long?,
    @ColumnInfo(name = "rpe")
    val rpe: Double?,
    @ColumnInfo(name = "rest_taken_seconds")
    val restTakenSeconds: Long?,
    @ColumnInfo(name = "distance_meters")
    val distanceMeters: Double?,
    @ColumnInfo(name = "notes")
    val notes: String?,
    @ColumnInfo(name = "bodyweight_kg", defaultValue = "NULL")
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val bodyweightKg: Double? = null,
)
