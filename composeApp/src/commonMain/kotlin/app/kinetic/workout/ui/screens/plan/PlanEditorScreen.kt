@file:OptIn(ExperimentalComposeUiApi::class)

package app.kinetic.workout.ui.screens.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.domain.model.planshare.PlanImportChoice
import app.kinetic.workout.domain.model.planshare.PlanImportConflictKind
import app.kinetic.workout.ui.platform.rememberJsonShare
import app.kinetic.workout.presentation.plan.PlanEditorScreenModel
import app.kinetic.workout.presentation.plan.PlanEditorUiState
import app.kinetic.workout.ui.components.ChoiceBottomSheet
import app.kinetic.workout.ui.components.ChoiceBottomSheetOption
import app.kinetic.workout.ui.components.KineticCard
import app.kinetic.workout.ui.components.KineticTextFieldDefaults
import app.kinetic.workout.ui.components.KineticTopAppBar
import app.kinetic.workout.ui.platform.jsonFileName
import app.kinetic.workout.ui.platform.rememberPlanFileActions
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Add
import com.composables.icons.materialsymbols.outlined.Chevron_right
import com.composables.icons.materialsymbols.outlined.Drag_indicator
import com.composables.icons.materialsymbols.outlined.More_vert
import com.composables.icons.materialsymbols.outlinedfilled.Check
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private const val PLAN_DAYS_LIST_OFFSET = 2
private const val PREVIEW_EXERCISES_LIMIT = 3
internal const val PLAN_FILE_FALLBACK = "kinetic-plan"

@Composable
fun PlanEditorScreen(
    screenModel: PlanEditorScreenModel,
    planId: String? = null,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier,
    onNavigateToTemplateEditor: (String?, Int?) -> Unit = { _, _ -> },
) {
    val state by screenModel.state.collectAsState()
    val shareJson = rememberJsonShare(screenModel::setTransferError)
    val fileActions = rememberPlanFileActions(
        onPlanImported = screenModel::previewImportedPlan,
        onExported = {},
        onExportCancelled = {},
        onError = { message -> screenModel.setTransferError(message) },
    )

    LaunchedEffect(planId) {
        screenModel.loadPlan(planId)
    }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var validate by rememberSaveable(planId) { mutableStateOf(false) }
    fun submit(action: () -> Unit) {
        focus.clearFocus()
        validate = true
        when {
            state.planName.isBlank() -> scope.launch { listState.scrollToItem(0) }
            state.invalidDuration || state.invalidInterval -> scope.launch {
                listState.scrollToItem(listState.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1)
            }
            else -> action()
        }
    }

    var showExitConfirmation by remember { mutableStateOf(false) }
    val requestBack = {
        if (!state.isSaving) {
            if (screenModel.hasUnsavedChanges()) showExitConfirmation = true else onBack()
        }
    }
    BackHandler(enabled = !state.isLoading, onBack = requestBack)
    if (showExitConfirmation) {
        AlertDialog(
            onDismissRequest = { showExitConfirmation = false },
            title = { Text("Save changes?") },
            text = { Text("Discarding will lose your unsaved changes.") },
            confirmButton = {
                TextButton(onClick = { showExitConfirmation = false; submit { screenModel.savePlan(onSaved = onBack) } }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        showExitConfirmation = false
                        onBack()
                    }) { Text("Discard") }
                    TextButton(onClick = { showExitConfirmation = false }) { Text("Cancel") }
                }
            },
        )
    }

    PlanEditorContent(
        state = state,
        validate = validate,
        lazyListState = listState,
        onPlanNameChanged = screenModel::updatePlanName,
        onPlanDescriptionChanged = screenModel::updatePlanDescription,
        onDurationWeeksChanged = screenModel::updateDurationWeeks,
        onIndefiniteDurationChanged = screenModel::setIndefiniteDuration,
        onDeloadWeekToggled = screenModel::toggleDeloadWeek,
        onSetDeloadWeeks = screenModel::setDeloadWeeks,
        onPeriodicDeloadChanged = screenModel::setPeriodicDeload,
        onPeriodicDeloadWeeksChanged = screenModel::updatePeriodicDeloadWeeks,
        onAddDay = screenModel::addDay,
        onRemoveDay = screenModel::removeDay,
        onReorderDays = screenModel::reorderDays,
        onDayLabelChanged = screenModel::updateDayLabel,
        onAttachTemplate = screenModel::attachTemplate,
        onPrepareForTemplateCreation = { day, ready -> submit { screenModel.prepareForTemplateCreation(day, ready) } },
        onNavigateToTemplateEditor = onNavigateToTemplateEditor,
        onSave = { submit { screenModel.savePlan() } },
        onExport = {
            val fileName = jsonFileName(state.plan?.name.orEmpty(), PLAN_FILE_FALLBACK)
            screenModel.exportPlan { contents -> shareJson(contents, fileName) }
        },
        onSaveExport = {
            val fileName = jsonFileName(state.plan?.name.orEmpty(), PLAN_FILE_FALLBACK)
            screenModel.exportPlan { contents -> fileActions.export(contents, fileName) }
        },
        onImport = fileActions.import,
        onBack = requestBack,
        modifier = modifier,
    )

    state.planImportPreview?.let { preview ->
        PlanImportPreviewDialog(
            preview = preview,
            isBusy = state.isPlanTransferBusy,
            onCancel = screenModel::cancelPlanImport,
            onConfirm = screenModel::importPreviewedPlan,
        )
    }
}

@Composable
private fun PlanEditorContent(
    state: PlanEditorUiState,
    validate: Boolean,
    lazyListState: androidx.compose.foundation.lazy.LazyListState,
    onPlanNameChanged: (String) -> Unit,
    onPlanDescriptionChanged: (String) -> Unit,
    onDurationWeeksChanged: (String) -> Unit,
    onIndefiniteDurationChanged: (Boolean) -> Unit,
    onDeloadWeekToggled: (Int) -> Unit,
    onSetDeloadWeeks: (Set<Int>) -> Unit,
    onPeriodicDeloadChanged: (Boolean) -> Unit,
    onPeriodicDeloadWeeksChanged: (String) -> Unit,
    onAddDay: () -> Unit,
    onRemoveDay: (Int) -> Unit,
    onReorderDays: (Int, Int) -> Unit,
    onDayLabelChanged: (Int, String) -> Unit,
    onAttachTemplate: (Int, String) -> Unit,
    onPrepareForTemplateCreation: (Int, () -> Unit) -> Unit,
    onNavigateToTemplateEditor: (String?, Int?) -> Unit,
    onSave: () -> Unit,
    onExport: () -> Unit,
    onSaveExport: () -> Unit,
    onImport: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var templatePickerDay by remember { mutableStateOf<Int?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current

    val reorderableState = rememberReorderableLazyListState(
        lazyListState = lazyListState,
        scrollThresholdPadding = WindowInsets.systemBars.asPaddingValues(),
    ) { from, to ->
        val fromIndex = from.index - PLAN_DAYS_LIST_OFFSET
        val toIndex = (to.index - PLAN_DAYS_LIST_OFFSET).coerceIn(0, state.days.lastIndex)
        if (fromIndex in state.days.indices && fromIndex != toIndex) {
            onReorderDays(fromIndex, toIndex)
        }
    }

    if (state.isLoading) {
        Box(
            modifier = modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        return
    }

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        KineticTopAppBar(
            title = if (state.plan == null) "New routine" else "Edit routine",
            onBack = onBack,
            actions = {
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(
                            imageVector = MaterialSymbols.Outlined.More_vert,
                            contentDescription = "More options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Import routine") },
                            onClick = {
                                showMenu = false
                                onImport()
                            },
                        )
                        if (state.plan != null) {
                            DropdownMenuItem(
                                text = { Text("Share routine") },
                                onClick = {
                                    showMenu = false
                                    onExport()
                                },
                                enabled = !state.isPlanTransferBusy,
                            )
                            DropdownMenuItem(
                                text = { Text("Save routine file") },
                                onClick = {
                                    showMenu = false
                                    onSaveExport()
                                },
                                enabled = !state.isPlanTransferBusy,
                            )
                        }
                    }
                }
            },
        )

        LazyColumn(
            state = lazyListState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val missingName = validate && state.planName.isBlank()
                    TextField(
                        value = state.planName,
                        onValueChange = onPlanNameChanged,
                        label = { Text("Routine name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = missingName,
                        supportingText = if (missingName) ({ Text("Enter a routine name") }) else null,
                        shape = KineticTextFieldDefaults.shape,
                        textStyle = MaterialTheme.typography.titleMedium,
                        colors = KineticTextFieldDefaults.colors(),
                    )
                    TextField(
                        value = state.planDescription,
                        onValueChange = onPlanDescriptionChanged,
                        label = { Text("Description (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 3,
                        shape = KineticTextFieldDefaults.shape,
                        colors = KineticTextFieldDefaults.colors(),
                    )
                }
            }
            item { EditorHeading("Workout days") }
            itemsIndexed(state.days, key = { index, day -> planDayKey(state, index, day) }) { index, day ->
                ReorderableItem(reorderableState, key = planDayKey(state, index, day)) { dragging ->
                    DayCard(
                        day = day,
                        dragging = dragging,
                        onRemove = { onRemoveDay(day.dayNumber) },
                        onLabelChanged = { onDayLabelChanged(day.dayNumber, it) },
                        onAttach = { focus.clearFocus(); templatePickerDay = day.dayNumber },
                        onEditTemplate = { onNavigateToTemplateEditor(day.template?.id, null) },
                        moveUp = if (index > 0) ({ onReorderDays(index, index - 1) }) else null,
                        moveDown = if (index < state.days.lastIndex) ({ onReorderDays(index, index + 1) }) else null,
                    )
                }
            }
            if (state.days.size < 7) {
                item {
                    FilledTonalButton(
                        onClick = {
                            focus.clearFocus()
                            onAddDay()
                            templatePickerDay = state.days.size + 1
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Icon(MaterialSymbols.Outlined.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Add workout day")
                    }
                }
            }
            item {
                Schedule(
                    state, validate, onDurationWeeksChanged, onIndefiniteDurationChanged, onDeloadWeekToggled,
                    onSetDeloadWeeks, onPeriodicDeloadChanged, onPeriodicDeloadWeeksChanged,
                )
            }
        }
        state.error?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Button(
            onClick = onSave,
            enabled = !state.isSaving && !state.isSaved,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 48.dp),
            shape = RoundedCornerShape(8.dp),
        ) {
            when {
                state.isSaving -> CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                state.isSaved -> Text("Saved", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                state.plan == null -> Text("Create routine")
                else -> Text("Save changes")
            }
        }
    }

    templatePickerDay?.let { dayNumber ->
        TemplatePickerDialog(
            templates = state.templates,
            selectedId = state.days.firstOrNull { it.dayNumber == dayNumber }?.template?.id,
            dayNumber = dayNumber,
            onTemplateSelected = { templateId ->
                onAttachTemplate(dayNumber, templateId)
                templatePickerDay = null
            },
            onCreateTemplate = {
                templatePickerDay = null
                onPrepareForTemplateCreation(dayNumber) {
                    onNavigateToTemplateEditor(null, dayNumber)
                }
            },
            onDismiss = { templatePickerDay = null },
        )
    }
}

// Day numbers are renumbered on every move, so they cannot identify a dragged row.
private fun planDayKey(state: PlanEditorUiState, index: Int, day: WorkoutPlanDay): Any =
    state.dayKeys.getOrNull(index) ?: "day-${day.dayNumber}"

@Composable
private fun EditorHeading(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 10.dp).semantics { heading() },
    )
}

private enum class Deload { None, Final, Custom, Periodic }

@Composable
private fun Schedule(
    state: PlanEditorUiState,
    validate: Boolean,
    onDurationWeeksChanged: (String) -> Unit,
    onIndefiniteDurationChanged: (Boolean) -> Unit,
    onDeloadWeekToggled: (Int) -> Unit,
    onSetDeloadWeeks: (Set<Int>) -> Unit,
    onPeriodicDeloadChanged: (Boolean) -> Unit,
    onPeriodicDeloadWeeksChanged: (String) -> Unit,
) {
    val duration = state.durationWeeksInput.toIntOrNull()?.takeIf { !state.isIndefiniteDuration && it > 1 }
    // Only pre-existing indefinite routines can retain fixed weeks on save.
    val weeks = if (state.isIndefiniteDuration && (state.plan == null || state.plan.durationWeeks != null)) {
        emptySet()
    } else {
        state.visibleDeloadWeeks
    }
    var custom by rememberSaveable(duration, state.plan?.id) { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val selected = when {
        state.isPeriodicDeload -> Deload.Periodic
        custom -> Deload.Custom
        weeks.isEmpty() -> Deload.None
        weeks == setOf(duration) -> Deload.Final
        else -> Deload.Custom
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        EditorHeading("Schedule")
        KineticCard {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Row(
                    Modifier.fillMaxWidth().toggleable(
                        value = state.isIndefiniteDuration,
                        role = Role.Switch,
                        onValueChange = { focus.clearFocus(); onIndefiniteDurationChanged(it) },
                    ).heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("No end date", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(checked = state.isIndefiniteDuration, onCheckedChange = null)
                }
                if (!state.isIndefiniteDuration) {
                    WeeksField("Duration (weeks)", state.durationWeeksInput, onDurationWeeksChanged, validate && state.invalidDuration)
                }
                Row(
                    Modifier.fillMaxWidth().clickable { focus.clearFocus(); choosing = true }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Deload", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            when (selected) {
                                Deload.None -> "None"
                                Deload.Final -> "Final week ($duration)"
                                Deload.Periodic -> "Repeating"
                                Deload.Custom -> if (weeks.isEmpty()) "Choose weeks" else "Weeks: ${weeks.sorted().joinToString()}"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(MaterialSymbols.Outlined.Chevron_right, contentDescription = null)
                }
                if (state.isPeriodicDeload) {
                    WeeksField("Interval (weeks)", state.periodicDeloadWeeksInput, onPeriodicDeloadWeeksChanged, validate && state.invalidInterval)
                } else if (duration != null && selected == Deload.Custom) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(duration) { index ->
                            val week = index + 1
                            FilterChip(
                                selected = week in weeks,
                                onClick = { custom = true; onDeloadWeekToggled(week) },
                                label = { Text("Week $week") },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
            }
        }
    }
    if (choosing) {
        ChoiceBottomSheet(
            title = "Deload schedule",
            options = buildList {
                add(ChoiceBottomSheetOption(Deload.None, "No deload"))
                if (duration != null) {
                    add(ChoiceBottomSheetOption(Deload.Final, "Final week ($duration)"))
                    add(ChoiceBottomSheetOption(Deload.Custom, "Custom weeks"))
                }
                add(ChoiceBottomSheetOption(Deload.Periodic, "Repeating interval"))
            },
            selected = selected,
            onSelect = {
                choosing = false
                custom = it == Deload.Custom
                onPeriodicDeloadChanged(it == Deload.Periodic)
                if (it == Deload.None) onSetDeloadWeeks(emptySet())
                if (it == Deload.Final && duration != null) onSetDeloadWeeks(setOf(duration))
            },
            onDismiss = { choosing = false },
        )
    }
}

@Composable
private fun WeeksField(label: String, value: String, onChange: (String) -> Unit, invalid: Boolean) {
    TextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        isError = invalid,
        supportingText = if (invalid) ({ Text("Enter at least 1 week") }) else null,
        shape = KineticTextFieldDefaults.shape,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        colors = KineticTextFieldDefaults.colors(),
    )
}

@Composable
private fun sh.calvin.reorderable.ReorderableCollectionItemScope.DayCard(
    day: WorkoutPlanDay,
    dragging: Boolean,
    onRemove: () -> Unit,
    onLabelChanged: (String) -> Unit,
    onAttach: () -> Unit,
    onEditTemplate: () -> Unit,
    moveUp: (() -> Unit)?,
    moveDown: (() -> Unit)?,
) {
    var menu by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val template = day.template
    val title = "Day ${day.dayNumber}"
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (dragging) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                MaterialSymbols.Outlined.Drag_indicator,
                contentDescription = "Reorder $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.draggableHandle().size(48.dp).padding(12.dp),
            )
            Column(
                Modifier.weight(1f).clickable(
                    onClickLabel = if (template == null) "Attach workout" else "Change workout",
                    onClick = onAttach,
                ).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    day.label?.let { "$title · $it" } ?: title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    template?.name ?: "Attach workout",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (template == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                if (template != null) WorkoutPreview(template)
            }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(MaterialSymbols.Outlined.More_vert, contentDescription = "$title options")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (template != null) {
                        DropdownMenuItem(text = { Text("Edit workout") }, onClick = { menu = false; onEditTemplate() })
                        DropdownMenuItem(text = { Text("Change workout") }, onClick = { menu = false; onAttach() })
                    }
                    DropdownMenuItem(text = { Text("Edit day label") }, onClick = { menu = false; editing = true })
                    if (moveUp != null) DropdownMenuItem(text = { Text("Move up") }, onClick = { menu = false; moveUp() })
                    if (moveDown != null) DropdownMenuItem(text = { Text("Move down") }, onClick = { menu = false; moveDown() })
                    DropdownMenuItem(
                        text = { Text("Remove day", color = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; onRemove() },
                    )
                }
            }
        }
    }
    if (editing) {
        var label by rememberSaveable { mutableStateOf(day.label.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(title) },
            text = {
                TextField(
                    value = label,
                    onValueChange = { label = it },
                    singleLine = true,
                    label = { Text("Day label") },
                    shape = KineticTextFieldDefaults.shape,
                    colors = KineticTextFieldDefaults.dialogColors(),
                )
            },
            confirmButton = { TextButton(onClick = { onLabelChanged(label); editing = false }) { Text("Done") } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun WorkoutPreview(template: WorkoutTemplate) {
    val count = template.exercises.size
    val names = template.exercises.take(PREVIEW_EXERCISES_LIMIT).joinToString { it.exercise.name }
    Text(
        text = (if (count == 1) "1 exercise" else "$count exercises") +
            (if (names.isBlank()) "" else " · $names") + (if (count > PREVIEW_EXERCISES_LIMIT) "…" else ""),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TemplatePickerDialog(
    templates: List<WorkoutTemplate>,
    onTemplateSelected: (String) -> Unit,
    onCreateTemplate: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    selectedId: String? = null,
    dayNumber: Int? = null,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = modifier.fillMaxWidth().heightIn(max = 560.dp).navigationBarsPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(dayNumber?.let { "Day $it" } ?: "Attach workout", style = MaterialTheme.typography.titleLarge)
            if (templates.isEmpty()) {
                Text("No saved workouts", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(templates, key = { it.id }) { template ->
                        TextButton(
                            onClick = { onTemplateSelected(template.id) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = template.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                WorkoutPreview(template)
                            }
                            if (template.id == selectedId) {
                                Icon(MaterialSymbols.OutlinedFilled.Check, contentDescription = "Current workout")
                            }
                        }
                    }
                }
            }
            TextButton(onClick = onCreateTemplate, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Create new workout")
            }
        }
    }
}

@Composable
internal fun PlanImportPreviewDialog(
    preview: app.kinetic.workout.domain.model.planshare.PlanImportPreview,
    isBusy: Boolean,
    onCancel: () -> Unit,
    onConfirm: (Map<String, String?>) -> Unit,
) {
    var choices by remember(preview) {
        mutableStateOf(preview.exerciseResolutions.associate { it.sourceExerciseId to it.targetExerciseId })
    }
    val durationLabel = preview.durationWeeks?.let { "$it weeks" } ?: "Indefinite"
    AlertDialog(
        onDismissRequest = { if (!isBusy) onCancel() },
        title = { Text("Preview routine import") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 500.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Text("${preview.plannedPlanName} · $durationLabel")
                    Text(
                        text = preview.periodicDeloadEveryWeeks?.let { "Deload every $it weeks" }
                            ?: if (preview.deloadWeeks.isEmpty()) "No deload weeks" else "Deload weeks: ${preview.deloadWeeks.joinToString()}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text("${preview.routineCount} workouts · ${preview.exerciseCount} exercises", style = MaterialTheme.typography.bodySmall)
                }
                if (preview.conflicts.isNotEmpty()) {
                    item { Text("Conflicts", style = MaterialTheme.typography.titleSmall) }
                    items(preview.conflicts, key = { "${it.kind}-${it.sourceId}" }) { conflict ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(conflict.message, style = MaterialTheme.typography.bodySmall)
                            if (conflict.choices.isNotEmpty() && conflict.kind in setOf(
                                    PlanImportConflictKind.EXERCISE_DEFINITION,
                                    PlanImportConflictKind.EXERCISE_ID,
                                    PlanImportConflictKind.EXERCISE_NAME,
                                )
                            ) {
                                ExerciseChoiceMenu(
                                    sourceId = conflict.sourceId,
                                    currentId = choices[conflict.sourceId],
                                    choices = conflict.choices,
                                    onChoice = { target -> choices = choices + (conflict.sourceId to target) },
                                )
                            }
                        }
                    }
                } else {
                    item { Text("No conflicts found.", style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(choices) }, enabled = !isBusy) {
                Text(if (isBusy) "Importing…" else "Import routine")
            }
        },
        dismissButton = { TextButton(onClick = onCancel, enabled = !isBusy) { Text("Cancel") } },
    )
}

@Composable
private fun ExerciseChoiceMenu(
    sourceId: String,
    currentId: String?,
    choices: List<PlanImportChoice>,
    onChoice: (String?) -> Unit,
) {
    var expanded by remember(sourceId) { mutableStateOf(false) }
    val current = choices.firstOrNull { it.targetExerciseId == currentId }?.label ?: "Import as a new exercise"
    Box {
        TextButton(onClick = { expanded = true }) { Text(current) }
        if (expanded) {
            ChoiceBottomSheet(
                title = "Exercise match",
                options = choices.map { choice ->
                    ChoiceBottomSheetOption(
                        choice.targetExerciseId,
                        if (choice.suggested) "${choice.label} (Suggested)" else choice.label,
                    )
                },
                selected = currentId,
                onSelect = { target -> onChoice(target); expanded = false },
                onDismiss = { expanded = false },
            )
        }
    }
}
