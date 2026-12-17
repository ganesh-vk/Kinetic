package app.kinetic.workout.presentation.workout

import androidx.compose.runtime.Immutable
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.ProgressionRecommendation
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.preferences.WeightUnit

@Immutable
data class ExerciseInSessionUi(
    val exercise: ExerciseInSession,
    val lastSessionSets: List<RecordedSet> = emptyList(),
    val suggestedSets: List<RecordedSet> = emptyList(),
    val warmupDrafts: List<RecordedSet> = emptyList(),
    val lastSessionNotes: String? = null,
    val unitOverride: WeightUnit? = null,
    val isDeload: Boolean = false,
    val progressionSuggestion: ProgressionRecommendation? = null,
)
