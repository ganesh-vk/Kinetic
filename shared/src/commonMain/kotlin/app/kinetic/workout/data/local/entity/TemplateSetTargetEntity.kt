package app.kinetic.workout.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(
    tableName = "template_set_targets",
    indices = [
        Index("template_id"),
        Index(value = ["template_id", "exercise_order", "set_order"], unique = true),
    ],
    foreignKeys = [
        ForeignKey(
            entity = WorkoutTemplateEntity::class,
            parentColumns = ["id"],
            childColumns = ["template_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
@Serializable
data class TemplateSetTargetEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "template_id")
    val templateId: String,
    @ColumnInfo(name = "exercise_order")
    val exerciseOrder: Int,
    @ColumnInfo(name = "set_order")
    val setOrder: Int,
    @ColumnInfo(name = "set_type")
    val setType: String,
    @ColumnInfo(name = "target_reps")
    val targetReps: Int?,
)
