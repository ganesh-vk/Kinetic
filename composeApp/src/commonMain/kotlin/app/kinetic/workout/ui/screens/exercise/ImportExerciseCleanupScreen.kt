package app.kinetic.workout.ui.screens.exercise

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Info
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.presentation.exercise.ImportExerciseCleanupScreenModel
import app.kinetic.workout.presentation.exercise.ImportedExerciseReview
import app.kinetic.workout.ui.components.CreateExerciseSheet
import app.kinetic.workout.ui.components.ExercisePickerSheet
import app.kinetic.workout.ui.components.KineticCard
import app.kinetic.workout.ui.components.KineticTopAppBar

@Composable
fun ImportExerciseCleanupScreen(
    screenModel: ImportExerciseCleanupScreenModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by screenModel.state.collectAsState()
    var choosingFor by remember { mutableStateOf<ImportedExerciseReview?>(null) }
    var creatingFor by remember { mutableStateOf<ImportedExerciseReview?>(null) }
    var pendingMerge by remember { mutableStateOf<PendingMerge?>(null) }
    var showReviewInfo by remember { mutableStateOf(false) }

    if (showReviewInfo) {
        AlertDialog(
            onDismissRequest = { showReviewInfo = false },
            title = { Text("Imported exercises") },
            text = { Text("Merge Hevy-created exercises into your catalog. Imported names remain as aliases; workout history and templates move to the selected exercise.") },
            confirmButton = { TextButton(onClick = { showReviewInfo = false }) { Text("Close") } },
        )
    }

    fun requestMerge(review: ImportedExerciseReview, targetId: String) {
        state.catalogExercises.firstOrNull { it.id == targetId }?.let { target ->
            pendingMerge = PendingMerge(review, target)
        }
    }

    choosingFor?.let { review ->
        ExercisePickerSheet(
            exercises = state.catalogExercises,
            onDismiss = { choosingFor = null },
            onExerciseSelected = { targetId ->
                choosingFor = null
                requestMerge(review, targetId)
            },
            onCreateExercise = {
                choosingFor = null
                creatingFor = review
            },
        )
    }

    creatingFor?.let { review ->
        CreateExerciseSheet(
            onDismiss = { creatingFor = null },
            onSaved = { exercise ->
                creatingFor = null
                pendingMerge = PendingMerge(review, exercise, createTarget = true)
            },
        )
    }

    pendingMerge?.let { merge ->
        AlertDialog(
            onDismissRequest = { pendingMerge = null },
            title = { Text("Merge imported exercise?") },
            text = {
                Text(
                    "Merge ${merge.source.exercise.name} into ${merge.target.name}? " +
                        "Workout history and templates will move to the target, and the " +
                        "imported exercise will be removed. This cannot be undone.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingMerge = null
                        if (merge.createTarget) {
                            screenModel.createAndMerge(merge.source.exercise.id, merge.target)
                        } else {
                            screenModel.merge(merge.source.exercise.id, merge.target.id)
                        }
                    },
                ) {
                    Text("Merge")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingMerge = null }) { Text("Cancel") }
            },
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        KineticTopAppBar(
            title = "Imported exercises",
            onBack = onBack,
            actions = {
                IconButton(onClick = { showReviewInfo = true }) {
                    Icon(MaterialSymbols.Outlined.Info, contentDescription = "About imported exercises")
                }
            },
        )
        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.message?.let { message ->
                item {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = if (state.isMessageError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            if (state.reviews.isEmpty()) {
                item {
                    KineticCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("Catalog is clean", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "No imported custom exercises need review.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                items(state.reviews, key = { it.exercise.id }) { review ->
                    ImportedExerciseCard(
                        review = review,
                        isMerging = state.mergingExerciseId == review.exercise.id,
                        onMergeSuggested = { targetId -> requestMerge(review, targetId) },
                        onChoose = { choosingFor = review },
                        onKeep = { screenModel.keepSeparate(review.exercise.id) },
                    )
                }
            }
        }
    }
}

private data class PendingMerge(
    val source: ImportedExerciseReview,
    val target: Exercise,
    val createTarget: Boolean = false,
)

@Composable
private fun ImportedExerciseCard(
    review: ImportedExerciseReview,
    isMerging: Boolean,
    onMergeSuggested: (String) -> Unit,
    onChoose: () -> Unit,
    onKeep: () -> Unit,
) {
    KineticCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                Text(
                    review.exercise.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("Imported from Hevy", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            review.suggestedMatch?.let { suggestion ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                ) {
                    Text("Suggested match", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        suggestion.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (suggestion.aliases.isNotEmpty()) {
                        Text("Aliases: ${suggestion.aliases.joinToString().take(90)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (review.suggestedMatch != null) {
                Button(
                    onClick = { onMergeSuggested(review.suggestedMatch.id) },
                    enabled = !isMerging,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    if (isMerging) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(
                            "Merge into ${review.suggestedMatch.name}",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onChoose, enabled = !isMerging, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text("Choose match", style = MaterialTheme.typography.labelLarge)
                }
                TextButton(onClick = onKeep, enabled = !isMerging, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text("Skip for now", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
