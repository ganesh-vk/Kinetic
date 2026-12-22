package app.kinetic.workout.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Entity(
    tableName = "template_exercises",
    indices = [
        Index("template_id"),
        Index("exercise_id"),
        Index(value = ["template_id", "exercise_order"], unique = true),
    ],
    foreignKeys = [
        ForeignKey(
            entity = WorkoutTemplateEntity::class,
            parentColumns = ["id"],
            childColumns = ["template_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["exercise_id"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
)
@Serializable
data class TemplateExerciseEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,
    @ColumnInfo(name = "template_id")
    val templateId: String,
    @ColumnInfo(name = "exercise_id")
    val exerciseId: String,
    @ColumnInfo(name = "exercise_order")
    val exerciseOrder: Int,
    @ColumnInfo(name = "target_sets")
    val targetSets: Int,
    @ColumnInfo(name = "target_reps")
    val targetReps: Int?,
    @ColumnInfo(name = "target_weight_kg")
    val targetWeightKg: Double?,
    @ColumnInfo(name = "rest_between_sets_seconds")
    val restBetweenSetsSeconds: Long,
    @ColumnInfo(name = "notes")
    val notes: String?,
    @ColumnInfo(name = "progression_type")
    val progressionType: String = "NONE",
    @ColumnInfo(name = "progression_min_reps")
    val progressionMinReps: Int? = null,
    @ColumnInfo(name = "progression_max_reps")
    val progressionMaxReps: Int? = null,
    @ColumnInfo(name = "progression_increment_kg")
    val progressionIncrementKg: Double? = null,
    @ColumnInfo(name = "progression_percentage")
    val progressionPercentage: Double? = null,
    /** Legacy column: older rows and backups may hold a value. Never read into the domain; always written as null. */
    @ColumnInfo(name = "superset_group", defaultValue = "NULL")
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    @kotlinx.serialization.EncodeDefault(kotlinx.serialization.EncodeDefault.Mode.NEVER)
    val supersetGroup: Int? = null,
)
