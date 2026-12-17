package app.kinetic.workout.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import app.kinetic.workout.domain.model.DEFAULT_PLAN_DURATION_WEEKS
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Entity(
    tableName = "workout_plans",
    indices = [
        Index("id", unique = true),
        Index("name", unique = true),
    ],
)
@Serializable
data class WorkoutPlanEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "name", collate = ColumnInfo.NOCASE)
    val name: String,
    @ColumnInfo(name = "description")
    val description: String?,
    @ColumnInfo(name = "created_at")
    val createdAt: Instant,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Instant,
    @ColumnInfo(name = "version")
    val version: Long,
    @ColumnInfo(name = "duration_weeks")
    val durationWeeks: Int? = DEFAULT_PLAN_DURATION_WEEKS,
    @ColumnInfo(name = "block_started_on")
    val blockStartedOn: LocalDate? = null,
    /** Fixed one-based week array, or a tagged periodic schedule object. */
    @ColumnInfo(name = "deload_weeks_json")
    val deloadWeeksJson: String = "[]",
    @ColumnInfo(name = "archived_at")
    val archivedAt: Instant? = null,
)
