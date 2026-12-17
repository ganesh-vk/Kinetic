package app.kinetic.workout.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable

@Entity(
    tableName = "session_summaries",
    indices = [
        Index("session_id", unique = true),
        Index("completed_at"),
    ],
    foreignKeys = [
        ForeignKey(
            entity = WorkoutSessionEntity::class,
            parentColumns = ["session_id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
@Serializable
data class SessionSummaryEntity(
    @PrimaryKey
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "total_sets")
    val totalSets: Int,
    @ColumnInfo(name = "completed_sets")
    val completedSets: Int,
    @ColumnInfo(name = "total_volume_kg")
    val totalVolumeKg: Double,
    @ColumnInfo(name = "duration_seconds")
    val durationSeconds: Long?,
    @ColumnInfo(name = "personal_records_hit")
    /** Legacy persisted count; automatic records are derived from completed session history. */
    val personalRecordsHit: Int,
    @ColumnInfo(name = "started_at")
    val startedAt: Instant,
    @ColumnInfo(name = "completed_at")
    val completedAt: Instant,
)
