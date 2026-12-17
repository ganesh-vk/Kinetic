package app.kinetic.workout.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi

@Entity(
    tableName = "workout_sessions",
    indices = [
        Index("session_id", unique = true),
        Index("started_at"),
        Index("status"),
        Index(value = ["status", "started_at", "session_id"]),
        Index("template_id"),
    ],
)
@Serializable
data class WorkoutSessionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "row_id")
    val rowId: Long = 0,
    @ColumnInfo(name = "session_id")
    val sessionId: String,
    @ColumnInfo(name = "template_id")
    val templateId: String?,
    @ColumnInfo(name = "template_name_snapshot")
    val templateNameSnapshot: String?,
    @ColumnInfo(name = "name")
    val name: String,
    @ColumnInfo(name = "description")
    val description: String?,
    @ColumnInfo(name = "started_at")
    val startedAt: Instant,
    @ColumnInfo(name = "ended_at")
    val endedAt: Instant?,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "notes")
    val notes: String?,
    @ColumnInfo(name = "version")
    val version: Long,
    @ColumnInfo(name = "plan_id")
    val planId: String? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    @ColumnInfo(name = "photo_uris", defaultValue = "''")
    val photoUris: String = "",
)
