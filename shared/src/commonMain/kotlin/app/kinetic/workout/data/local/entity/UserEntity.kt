package app.kinetic.workout.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Entity(tableName = "users")
@Serializable
data class UserEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "username")
    val username: String?,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "first_name")
    val firstName: String?,
    @ColumnInfo(name = "last_name")
    val lastName: String?,
    @ColumnInfo(name = "bio")
    val bio: String?,
    @ColumnInfo(name = "profile_photo_url")
    val profilePhotoUrl: String?,
    @ColumnInfo(name = "birth_date")
    val birthDate: LocalDate?,
    @ColumnInfo(name = "gender")
    val gender: String?,
    @ColumnInfo(name = "experience_level")
    val experienceLevel: String,
    @ColumnInfo(name = "body_weight_kg")
    val bodyWeightKg: Double?,
    @ColumnInfo(name = "height_cm")
    val heightCm: Double?,
    @ColumnInfo(name = "preferences_json")
    val preferencesJson: String,
    @ColumnInfo(name = "created_at")
    val createdAt: Instant,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Instant,
    @ColumnInfo(name = "version")
    val version: Long,
)
