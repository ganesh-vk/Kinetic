package app.kinetic.workout.ui.screens.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import app.kinetic.workout.domain.model.WorkoutPlanDay
import app.kinetic.workout.domain.model.WorkoutPlanPhase
import app.kinetic.workout.domain.model.WorkoutPlan
import app.kinetic.workout.domain.model.WorkoutPlanProgress
import app.kinetic.workout.domain.model.WorkoutTemplate
import app.kinetic.workout.presentation.workout.WorkoutScreenModel
import app.kinetic.workout.ui.platform.rememberJsonShare
import app.kinetic.workout.ui.components.ChoiceBottomSheet
import app.kinetic.workout.ui.components.ChoiceBottomSheetOption
import app.kinetic.workout.ui.platform.jsonFileName
import app.kinetic.workout.ui.platform.rememberPlanFileActions
import app.kinetic.workout.ui.screens.plan.PLAN_FILE_FALLBACK
import app.kinetic.workout.ui.screens.plan.PlanImportPreviewDialog
import app.kinetic.workout.presentation.workout.orderedWeekdays
import app.kinetic.workout.ui.components.KineticCard
import app.kinetic.workout.ui.components.PlanDayCard
import app.kinetic.workout.ui.components.PlanCompletionDialog
import app.kinetic.workout.ui.components.PlanPickerSheet
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Add
import com.composables.icons.materialsymbols.outlined.Close
import com.composables.icons.materialsymbols.outlined.Keyboard_arrow_down
import com.composables.icons.materialsymbols.outlined.More_vert

@Composable
fun WorkoutScreen(
    screenModel: WorkoutScreenModel,
    onNavigateToPlanEditor: (String?) -> Unit,
    onNavigateToActiveWorkout: () -> Unit,
    onNavigateToTemplateEditor: (String?) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val state by screenModel.uiState.collectAsState()

    var showPlanPicker by remember { mutableStateOf(false) }
    var dayPendingRemoval by remember { mutableStateOf<Pair<String, WorkoutPlanDay>?>(null) }
    var templatePendingDeletion by remember { mutableStateOf<WorkoutTemplate?>(null) }
    var isTemplatesExpanded by rememberSaveable { mutableStateOf(false) }
    val fileActions = rememberPlanFileActions(
        onPlanImported = screenModel::previewImportedTemplate,
        onExported = {},
        onExportCancelled = {},
        onError = screenModel::setTemplateTransferError,
    )
    val routineFileActions = rememberPlanFileActions(
        onPlanImported = screenModel::previewImportedPlan,
        onExported = {},
        onExportCancelled = {},
        onError = screenModel::setTemplateTransferError,
    )
    val shareJson = rememberJsonShare(screenModel::setTemplateTransferError)
    val exportRoutine: (WorkoutPlan, Boolean) -> Unit = { routine, share ->
        val fileName = jsonFileName(routine.name, PLAN_FILE_FALLBACK)
        screenModel.exportPlan(routine.id) { contents ->
            if (share) shareJson(contents, fileName)
            else routineFileActions.export(contents, fileName)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
            ) {
                state.message?.let { msg ->
                    item {
                        KineticCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { screenModel.clearMessage() },
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Icon(
                                        imageVector = MaterialSymbols.Outlined.Close,
                                        contentDescription = "Dismiss",
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                val plan = state.activePlan
                item {
                    RoutineHeader(
                        plan,
                        canTransfer = !state.isPlanTransferBusy,
                        onSwitch = { showPlanPicker = true },
                        onEdit = onNavigateToPlanEditor,
                        onExport = exportRoutine,
                        onImport = routineFileActions.import,
                    )
                    state.planProgress?.takeIf { plan != null }?.let { RoutineTimeline(it) }
                    Spacer(Modifier.height(8.dp))
                }
                if (plan != null) item {
                    KineticCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        if (plan.days.isEmpty()) {
                            Text("No workout days in this routine", Modifier.padding(14.dp),
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        plan.days.forEachIndexed { index, day ->
                            if (index > 0) GroupDivider()
                            key(day.dayNumber) {
                                PlanDayCard(
                                    day = day,
                                    isHighlighted = day == state.nextWorkoutDay,
                                    onStart = {
                                        screenModel.startWorkout(
                                            templateId = day.template?.id,
                                            name = day.template?.name ?: "Workout",
                                            planDayIndex = screenModel.getDayIndex(plan, day),
                                            onStarted = onNavigateToActiveWorkout,
                                        )
                                    },
                                    onEdit = {
                                        val template = day.template
                                        if (template != null) onNavigateToTemplateEditor(template.id)
                                        else onNavigateToPlanEditor(plan.id)
                                    },
                                    onRemove = { dayPendingRemoval = plan.id to day },
                                    scheduledWeekday = state.scheduledWeekdays.getOrNull(day.dayNumber - 1),
                                    orderedWeekdays = orderedWeekdays(state.firstDayOfWeek),
                                    onScheduledWeekdayChange = { weekday ->
                                        screenModel.setPlanDayWeekday(plan.id, day.dayNumber - 1, weekday)
                                    },
                                )
                            }
                        }
                    }
                } else item {
                    KineticCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                            Text("No active routine", style = MaterialTheme.typography.titleMedium)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (state.plans.isNotEmpty()) TextButton(onClick = { showPlanPicker = true }) {
                                    Text("Select routine")
                                }
                                TextButton(onClick = { onNavigateToPlanEditor(null) }) { Text("New routine") }
                                TextButton(onClick = routineFileActions.import, enabled = !state.isPlanTransferBusy) {
                                    Text("Import routine")
                                }
                            }
                        }
                    }
                }

                item {
                    FilledTonalButton(
                        onClick = { screenModel.startWorkout(null, "Empty Workout", onStarted = onNavigateToActiveWorkout) },
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp)
                            .heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    ) {
                        Icon(MaterialSymbols.Outlined.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Empty workout")
                    }
                }

                item {
                    Spacer(Modifier.height(12.dp))
                    TemplatesHeader(state.templates.size, !state.isTemplateTransferBusy,
                        onNew = { onNavigateToTemplateEditor(null) }, onImport = fileActions.import)
                }
                val visibleTemplates = if (isTemplatesExpanded) state.templates else state.templates.take(TEMPLATE_PREVIEW_LIMIT)
                itemsIndexed(visibleTemplates, key = { _, template -> "template-${template.id}" }) { index, template ->
                    val corner = MaterialTheme.shapes.medium.topStart
                    val shape = RoundedCornerShape(
                        topStart = if (index == 0) corner else CornerSize(0.dp),
                        topEnd = if (index == 0) corner else CornerSize(0.dp),
                        bottomStart = if (index == visibleTemplates.lastIndex) corner else CornerSize(0.dp),
                        bottomEnd = if (index == visibleTemplates.lastIndex) corner else CornerSize(0.dp),
                    )
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(shape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)) {
                        WorkoutTemplateRow(
                            template = template,
                            onStart = { screenModel.startWorkout(template.id, template.name, onStarted = onNavigateToActiveWorkout) },
                            onEdit = { onNavigateToTemplateEditor(template.id) },
                            onDuplicate = { screenModel.duplicateTemplate(template) },
                            onDelete = { templatePendingDeletion = template },
                            onMoveUp = { screenModel.moveTemplate(template.id, -1) },
                            onMoveDown = { screenModel.moveTemplate(template.id, 1) },
                            canMoveUp = index > 0 && !state.isTemplateTransferBusy,
                            canMoveDown = index < state.templates.lastIndex && !state.isTemplateTransferBusy,
                            onShare = { screenModel.exportTemplate(template) { contents ->
                                shareJson(contents, jsonFileName(template.name, TEMPLATE_FILE_FALLBACK))
                            } },
                            onSaveFile = { screenModel.exportTemplate(template) { contents ->
                                fileActions.export(contents, jsonFileName(template.name, TEMPLATE_FILE_FALLBACK))
                            } },
                        )
                        if (index != visibleTemplates.lastIndex) GroupDivider()
                    }
                }
                if (state.templates.isEmpty()) item {
                    KineticCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Text("No templates yet", Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (state.templates.size > TEMPLATE_PREVIEW_LIMIT) item {
                    TextButton(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp),
                        onClick = { isTemplatesExpanded = !isTemplatesExpanded },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    ) { Text(if (isTemplatesExpanded) "Show less" else "Show all") }
                }
            }
        }

        dayPendingRemoval?.let { (planId, day) ->
            val workoutName = day.template?.name ?: day.label ?: "Workout ${day.dayNumber}"
            AlertDialog(
                onDismissRequest = { dayPendingRemoval = null },
                confirmButton = {
                    TextButton(
                        onClick = {
                            dayPendingRemoval = null
                            screenModel.removeDayFromPlan(planId, day)
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text("Remove")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { dayPendingRemoval = null }) { Text("Cancel") }
                },
                title = { Text("Remove workout?") },
                text = { Text("Remove $workoutName from this plan? The workout template will not be deleted.") },
            )
        }

        templatePendingDeletion?.let { template ->
            AlertDialog(
                onDismissRequest = { templatePendingDeletion = null },
                confirmButton = {
                    TextButton(
                        onClick = {
                            templatePendingDeletion = null
                            screenModel.deleteTemplate(template.id)
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { templatePendingDeletion = null }) { Text("Cancel") }
                },
                title = { Text("Delete template?") },
                text = { Text("Delete '${template.name}'? This cannot be undone.") },
            )
        }

        state.templateImportPreview?.let { preview ->
            AlertDialog(
                onDismissRequest = screenModel::cancelTemplateImport,
                title = { Text("Import template?") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(preview.importedName, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${preview.exerciseNames.size} exercises",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (preview.exerciseNames.isNotEmpty()) {
                            Text(
                                preview.exerciseNames.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        state.message?.let { error ->
                            Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = screenModel::importPreviewedTemplate, enabled = !state.isTemplateTransferBusy) {
                        Text("Import")
                    }
                },
                dismissButton = { TextButton(onClick = screenModel::cancelTemplateImport) { Text("Cancel") } },
            )
        }

        state.planImportPreview?.let { preview ->
            PlanImportPreviewDialog(
                preview = preview,
                isBusy = state.isPlanTransferBusy,
                onCancel = screenModel::cancelPlanImport,
                onConfirm = screenModel::importPreviewedPlan,
            )
        }

        // Plan Picker Sheet
        if (showPlanPicker) {
            PlanPickerSheet(
                plans = state.plans,
                activePlanId = state.activePlan?.id,
                onSelect = { screenModel.selectPlan(it) },
                onCreateNew = { onNavigateToPlanEditor(null) },
                onDismiss = { showPlanPicker = false },
            )
        }

        val completionPlan = state.completionPromptPlanId
            ?.let { planId -> state.plans.firstOrNull { it.id == planId } }
        completionPlan?.let { plan ->
            PlanCompletionDialog(
                plan = plan,
                isBusy = state.isPlanLifecycleBusy,
                onRepeat = { screenModel.repeatCompletedPlan() },
                onExtend = { weeks -> screenModel.extendCompletedPlan(weeks) },
                onArchive = { screenModel.archiveCompletedPlan() },
                onChooseAnother = {
                    screenModel.dismissPlanCompletion()
                    showPlanPicker = true
                },
                onDismiss = screenModel::dismissPlanCompletion,
            )
        }
    }
}

@Composable
private fun RoutineHeader(
    plan: WorkoutPlan?,
    canTransfer: Boolean,
    onSwitch: () -> Unit,
    onEdit: (String?) -> Unit,
    onExport: (WorkoutPlan, share: Boolean) -> Unit,
    onImport: () -> Unit,
) {
    var showMenu by remember(plan?.id) { mutableStateOf(false) }
    var showExport by remember(plan?.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Text("Routine", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (plan != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button, onClickLabel = "Switch routine", onClick = onSwitch),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(plan.name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleLarge)
                Icon(MaterialSymbols.Outlined.Keyboard_arrow_down, null, Modifier.size(20.dp))
            }
            Box {
                IconButton(onClick = { showMenu = true }) {
                    Icon(MaterialSymbols.Outlined.More_vert, contentDescription = "Routine options")
                }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(text = { Text("Edit routine") }, onClick = { showMenu = false; onEdit(plan.id) })
                    DropdownMenuItem(text = { Text("Switch routine") }, onClick = { showMenu = false; onSwitch() })
                    DropdownMenuItem(text = { Text("Export routine") }, enabled = canTransfer,
                        onClick = { showMenu = false; showExport = true })
                    DropdownMenuItem(text = { Text("Import routine") }, enabled = canTransfer,
                        onClick = { showMenu = false; onImport() })
                }
            }
        }
    }
    if (plan != null && showExport) {
        ChoiceBottomSheet(
            title = "Export routine",
            options = listOf(ChoiceBottomSheetOption(true, "Share"), ChoiceBottomSheetOption(false, "Save file")),
            selected = null,
            onSelect = { share ->
                showExport = false
                onExport(plan, share)
            },
            onDismiss = { showExport = false },
        )
    }
}

@Composable
private fun RoutineTimeline(progress: WorkoutPlanProgress) {
    val phaseLabel = when (progress.phase) {
        WorkoutPlanPhase.DELOAD -> "Deload"
        WorkoutPlanPhase.TRAINING -> "Training"
        null -> null
    }
    val timeline = when {
        progress.isArchived -> "Archived"
        progress.isIndefinite && progress.currentWeek != null -> "Week ${progress.currentWeek} · ${phaseLabel ?: "Training"}"
        progress.isIndefinite -> if (progress.blockStartedOn != null || progress.completedSessions > 0) {
            "Open-ended"
        } else {
            "Open-ended · Not started"
        }
        progress.currentWeek == null -> "Not started · ${progress.durationWeeks} weeks"
        else -> "Week ${progress.currentWeek} of ${progress.durationWeeks}" + (phaseLabel?.let { " · $it" } ?: "")
    }
    val phaseColor = if (progress.phase == WorkoutPlanPhase.DELOAD) MaterialTheme.colorScheme.tertiary
    else MaterialTheme.colorScheme.primary
    val percent = (progress.completionPercent ?: 0).takeIf { progress.expectedSessions != null }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        val stacked = maxWidth < 240.dp * LocalDensity.current.fontScale
        val label = if (progress.isComplete) "$timeline · Complete" else timeline
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (stacked || percent == null) Text(label, style = MaterialTheme.typography.bodySmall, color = phaseColor)
            if (percent != null) Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!stacked) Text(label, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodySmall,
                    color = phaseColor)
                LinearProgressIndicator(
                    progress = { percent / PERCENT_SCALE },
                    modifier = Modifier.weight(1f).height(5.dp),
                    color = phaseColor,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
                Text("$percent%", style = MaterialTheme.typography.bodySmall, color = phaseColor)
            }
        }
    }
}

@Composable
private fun TemplatesHeader(count: Int, canImport: Boolean, onNew: () -> Unit, onImport: () -> Unit) {
    var showMenu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Templates · $count", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Box {
            IconButton(onClick = { showMenu = true }) {
                Icon(MaterialSymbols.Outlined.Add, contentDescription = "Add template")
            }
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuItem(text = { Text("New template") }, onClick = { showMenu = false; onNew() })
                DropdownMenuItem(text = { Text("Import") }, enabled = canImport, onClick = { showMenu = false; onImport() })
            }
        }
    }
}

@Composable
private fun GroupDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
}

@Composable
private fun WorkoutTemplateRow(
    template: WorkoutTemplate,
    onStart: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onShare: () -> Unit,
    onSaveFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMenu by remember { mutableStateOf(false) }
    val totalSets = template.exercises.sumOf { it.setTargets.size }
    var showExport by remember { mutableStateOf(false) }
    Row(
        modifier = modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = "Edit template", onClick = onEdit)
            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(template.name, style = MaterialTheme.typography.titleMedium)
            Text("${template.exercises.size} ex · $totalSets sets", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box {
            IconButton(onClick = { showMenu = true }) {
                Icon(MaterialSymbols.Outlined.More_vert, contentDescription = "Template options")
            }
            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
            ) {
                DropdownMenuItem(
                    text = { Text("Start") },
                    onClick = { showMenu = false; onStart() },
                )
                DropdownMenuItem(
                    text = { Text("Edit") },
                    onClick = {
                        showMenu = false
                        onEdit()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Duplicate") },
                    onClick = {
                        showMenu = false
                        onDuplicate()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Move up") }, enabled = canMoveUp,
                    onClick = { showMenu = false; onMoveUp() },
                )
                DropdownMenuItem(
                    text = { Text("Move down") }, enabled = canMoveDown,
                    onClick = { showMenu = false; onMoveDown() },
                )
                DropdownMenuItem(
                    text = { Text("Export") },
                    onClick = { showMenu = false; showExport = true },
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "Delete",
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    onClick = {
                        showMenu = false
                        onDelete()
                    },
                )
            }
        }
    }
    if (showExport) {
        ChoiceBottomSheet(
            title = "Export template",
            options = listOf(ChoiceBottomSheetOption(true, "Share"), ChoiceBottomSheetOption(false, "Save file")),
            selected = null,
            onSelect = { share ->
                showExport = false
                if (share) onShare() else onSaveFile()
            },
            onDismiss = { showExport = false },
        )
    }
}

private const val TEMPLATE_PREVIEW_LIMIT = 3
private const val TEMPLATE_FILE_FALLBACK = "kinetic-template"
private const val PERCENT_SCALE = 100f
