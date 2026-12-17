package app.kinetic.workout.ui.components

import androidx.compose.ui.unit.dp

internal object SetTableLayout {
    // 8 dp + half of the 16 dp touch-padding around the 32 dp check target aligns visually with 16 dp content edges.
    val HorizontalPadding = 8.dp
    val ColumnSpacing = 4.dp
    val SetWidth = 48.dp
    // Weight, reps and RPE/RIR share one width so their cells align evenly across rows.
    const val PreviousWeight = 1.2f
    const val WeightWeight = 1f
    const val RepsWeight = 1f
    const val DurationWeight = WeightWeight + RepsWeight
    const val TrackingWeight = 1f
    val CompleteWidth = 48.dp
}

// Keep the original column table on phones; reflow only when scaled text cannot fit.
private const val ACTIONS_AND_GAPS_DP = 112f
private const val TRACKED_VALUES_DP = 168f
private const val BASIC_VALUES_DP = 148f
internal fun useStackedSetLayout(widthDp: Float, fontScale: Float, hasTracking: Boolean): Boolean =
    widthDp < ACTIONS_AND_GAPS_DP + (if (hasTracking) TRACKED_VALUES_DP else BASIC_VALUES_DP) * fontScale
