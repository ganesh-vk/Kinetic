package app.kinetic.workout.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kinetic.workout.presentation.workout.TimerMode
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Play_arrow
import kotlinx.coroutines.launch
import kinetic.composeapp.generated.resources.Res
import kinetic.composeapp.generated.resources.cancel
import kinetic.composeapp.generated.resources.save
import kinetic.composeapp.generated.resources.start_timer
import kinetic.composeapp.generated.resources.stopwatch
import kinetic.composeapp.generated.resources.timer
import org.jetbrains.compose.resources.stringResource

private const val MAX_TIMER_SECONDS = 10 * 60 + 55

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimerBottomSheet(
    initialMode: TimerMode = TimerMode.TIMER,
    defaultSeconds: Int = 90,
    onDismiss: () -> Unit,
    onTimerStarted: (TimerMode, Int) -> Unit,
    onSelectionChanged: (TimerMode, Int) -> Unit = { _, _ -> },
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }
    var currentMode by remember { mutableStateOf(initialMode) }
    var secondsLeft by remember { mutableStateOf(normalizeTimerPickerSeconds(defaultSeconds)) }
    val modes = listOf(
        TimerMode.TIMER to stringResource(Res.string.timer),
        TimerMode.STOPWATCH to stringResource(Res.string.stopwatch),
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ModeToggle(
                modes = modes,
                selected = currentMode,
                onSelect = { mode ->
                    currentMode = mode
                    onSelectionChanged(currentMode, secondsLeft)
                },
            )

            Spacer(modifier = Modifier.height(28.dp))

            if (currentMode == TimerMode.TIMER) {
                TimerDurationControls(
                    seconds = secondsLeft,
                    onSecondsChange = { changed ->
                        secondsLeft = changed
                        onSelectionChanged(currentMode, changed)
                    },
                )
            } else {
                Text(
                    text = formatTime(0),
                    style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Spacer(modifier = Modifier.height(28.dp))

            Button(
                onClick = { onTimerStarted(currentMode, secondsLeft) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = CircleShape,
            ) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Play_arrow,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(Res.string.start_timer),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/**
 * Duration controls shared by the toolbar timer sheet and the per-exercise rest sheet:
 * time display, preset chips and minute/seconds wheels in five-second steps.
 */
@Composable
internal fun TimerDurationControls(
    seconds: Int,
    onSecondsChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = formatTime(seconds),
            style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )

        Spacer(modifier = Modifier.height(20.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TIMER_PRESETS.forEach { preset ->
                PresetChip(
                    label = formatPreset(preset),
                    selected = preset == seconds,
                    onClick = { onSecondsChange(preset) },
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        val selectedMinutes = seconds / 60
        val selectedSeconds = (seconds % 60) / 5 * 5
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            // One highlight band spans both wheels, like a native time picker.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(WHEEL_ITEM_HEIGHT)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                InlineWheelColumn(
                    values = (0..10).toList(),
                    selectedValue = selectedMinutes,
                    onSelected = { mins -> onSecondsChange(mins * 60 + selectedSeconds) },
                    label = { it.toString() },
                    modifier = Modifier.width(56.dp),
                    enabled = enabled,
                )
                WheelUnit("min")
                Spacer(modifier = Modifier.width(24.dp))
                InlineWheelColumn(
                    values = (0..11).map { it * 5 },
                    selectedValue = selectedSeconds,
                    onSelected = { secs -> onSecondsChange(selectedMinutes * 60 + secs) },
                    label = { it.toString().padStart(2, '0') },
                    modifier = Modifier.width(56.dp),
                    enabled = enabled,
                )
                WheelUnit("sec")
            }
        }
    }
}

/**
 * Per-exercise rest duration sheet, styled like [TimerBottomSheet] without the stopwatch mode.
 * Save persists any duration (including zero). Cancel discards the draft before saving.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestTimerBottomSheet(
    initialSeconds: Int,
    onDismiss: () -> Unit,
    onSave: (seconds: Int, onResult: (Boolean) -> Unit) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }
    var seconds by remember { mutableStateOf(normalizeTimerPickerSeconds(initialSeconds)) }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }

    fun saveDuration() {
        if (saving) return
        saving = true
        saveFailed = false
        onSave(seconds) { success ->
            if (!success) {
                saving = false
                saveFailed = true
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            TimerDurationControls(
                seconds = seconds,
                onSecondsChange = { changed -> if (!saving) seconds = changed },
                enabled = !saving,
            )

            if (saveFailed) {
                Text(
                    text = "Could not save rest duration. Try again.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !saving,
                    modifier = Modifier.weight(1f).height(56.dp),
                    shape = CircleShape,
                ) {
                    Text(
                        text = stringResource(Res.string.cancel),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Button(
                    onClick = ::saveDuration,
                    enabled = !saving,
                    modifier = Modifier.weight(1f).height(56.dp),
                    shape = CircleShape,
                ) {
                    Text(
                        text = stringResource(Res.string.save),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Suppress("MagicNumber") // Preset rest lengths in seconds.
private val TIMER_PRESETS = listOf(60, 90, 120, 180)
private val WHEEL_ITEM_HEIGHT = 48.dp

@Composable
private fun ModeToggle(
    modes: List<Pair<TimerMode, String>>,
    selected: TimerMode,
    onSelect: (TimerMode) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(4.dp),
    ) {
        modes.forEachIndexed { index, (mode, label) ->
            val isSelected = mode == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(mode) })
                    .testTag("timer-mode-$index"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun PresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean,
) {
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                else MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun WheelUnit(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun formatPreset(seconds: Int): String =
    "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

private fun formatTime(seconds: Int): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return "${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
}

internal fun normalizeTimerPickerSeconds(seconds: Int): Int {
    return seconds.coerceIn(0, MAX_TIMER_SECONDS) / 5 * 5
}

@Composable
private fun InlineWheelColumn(
    values: List<Int>,
    selectedValue: Int,
    onSelected: (Int) -> Unit,
    label: (Int) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean,
) {
    val itemHeight = WHEEL_ITEM_HEIGHT
    val visibleItems = 3
    val centerItemCount = visibleItems / 2
    val itemHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) { itemHeight.toPx() }
    val selectedItemIndex = values.indexOf(selectedValue).coerceIn(0, values.lastIndex)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selectedItemIndex)
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(selectedValue, itemHeightPx) {
        if (listState.firstVisibleItemIndex != selectedItemIndex ||
            listState.firstVisibleItemScrollOffset != 0
        ) {
            listState.animateScrollToItem(selectedItemIndex)
        }
    }

    LaunchedEffect(listState.isScrollInProgress, itemHeightPx) {
        if (!listState.isScrollInProgress) {
            val clampedIndex = wheelSelectionIndex(
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemScrollOffsetPx = listState.firstVisibleItemScrollOffset,
                itemHeightPx = itemHeightPx,
                itemCount = values.size,
            )
            if (values[clampedIndex] != selectedValue) {
                onSelected(values[clampedIndex])
            }
            if (listState.firstVisibleItemIndex != clampedIndex ||
                listState.firstVisibleItemScrollOffset != 0
            ) {
                listState.animateScrollToItem(clampedIndex)
            }
        }
    }

    Box(
        modifier = modifier.height(itemHeight * visibleItems),
        contentAlignment = Alignment.Center,
    ) {
        LazyColumn(
            state = listState,
            userScrollEnabled = enabled,
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            items(centerItemCount) {
                Spacer(modifier = Modifier.height(itemHeight))
            }
            items(values.size) { index ->
                val value = values[index]
                val isSelected = value == selectedValue
                Box(
                    modifier = Modifier
                        .height(itemHeight)
                        .fillMaxWidth()
                        .clickable(enabled = enabled, role = Role.Button) {
                            onSelected(value)
                            coroutineScope.launch {
                                listState.animateScrollToItem(index)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label(value),
                        fontSize = if (isSelected) 22.sp else 16.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
            items(centerItemCount) {
                Spacer(modifier = Modifier.height(itemHeight))
            }
        }
    }
}
