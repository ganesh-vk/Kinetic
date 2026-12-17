@file:OptIn(ExperimentalComposeUiApi::class)

package app.kinetic.workout.ui.screens.template

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.kinetic.workout.presentation.template.TemplateEditorScreenModel
import app.kinetic.workout.presentation.template.TemplateEditorUiState
import app.kinetic.workout.ui.components.KineticTopAppBar
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Drag_indicator
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
fun TemplateExerciseReorderScreen(
    state: TemplateEditorUiState,
    screenModel: TemplateEditorScreenModel,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)
    val screenModifier = modifier.fillMaxSize().testTag("template-exercise-reorder-screen")

    if (state.exercises.isEmpty()) {
        Column(modifier = screenModifier) {
            KineticTopAppBar(
                title = "Reorder exercises",
                onBack = onBack,
            )
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "No exercises to reorder",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    TextButton(onClick = onBack) {
                        Text("Return")
                    }
                }
            }
        }
        return
    }

    val modelOrder = state.exerciseKeys
    var draftOrder by remember(modelOrder) { mutableStateOf(modelOrder) }
    var dragWasActive by remember { mutableStateOf(false) }
    val lazyListState = rememberLazyListState()
    val reorderableState = rememberReorderableLazyListState(
        lazyListState = lazyListState,
        scrollThresholdPadding = WindowInsets.systemBars.asPaddingValues(),
    ) { from, to ->
        if (from.index in draftOrder.indices && to.index in draftOrder.indices) {
            draftOrder = draftOrder.toMutableList().apply {
                add(to.index, removeAt(from.index))
            }
        }
    }
    val isDragging = reorderableState.isAnyItemDragging

    LaunchedEffect(modelOrder) {
        if (!reorderableState.isAnyItemDragging) {
            draftOrder = modelOrder
        }
    }
    LaunchedEffect(isDragging) {
        if (isDragging) {
            dragWasActive = true
        } else if (dragWasActive) {
            dragWasActive = false
            if (!state.isSaving && draftOrder != modelOrder) {
                screenModel.reorderExercises(draftOrder)
            } else if (state.isSaving) {
                draftOrder = modelOrder
            }
        }
    }

    val exerciseByKey = remember(state.exercises, state.exerciseKeys) {
        state.exerciseKeys.zip(state.exercises).toMap()
    }
    val draftExercises = draftOrder.mapNotNull { key -> exerciseByKey[key]?.let { key to it } }

    Column(modifier = screenModifier) {
        KineticTopAppBar(
            title = "Reorder exercises",
            onBack = onBack,
        )
        LazyColumn(
            state = lazyListState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            itemsIndexed(
                items = draftExercises,
                key = { _, item -> item.first },
            ) { index, (key, exerciseInTemplate) ->
                ReorderableItem(
                    reorderableState,
                    key = key,
                ) { isItemDragging ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .longPressDraggableHandle()
                            .background(
                                if (isItemDragging) {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            )
                            .semantics {
                                contentDescription = "Hold to move ${exerciseInTemplate.exercise.name}"
                            }
                            .testTag("template-exercise-reorder-row-$key")
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = exerciseInTemplate.exercise.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = MaterialSymbols.Outlined.Drag_indicator,
                            contentDescription = "Reorder handle",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                if (index < draftExercises.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
        }
    }
}
