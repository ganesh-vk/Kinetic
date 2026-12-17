@file:Suppress("MagicNumber")

package app.kinetic.workout.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.kinetic.workout.core.theme.PaletteTheme
import app.kinetic.workout.core.theme.ThemeMode
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.presentation.settings.SettingsScreenModel
import app.kinetic.workout.presentation.settings.SettingsUiState
import app.kinetic.workout.ui.components.KineticCard
import app.kinetic.workout.ui.theme.KineticTheme
import app.kinetic.workout.ui.theme.contrastRatio
import app.kinetic.workout.ui.theme.parseColorHex
import app.kinetic.workout.ui.components.KineticTextFieldDefaults
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Add
import com.composables.icons.materialsymbols.outlined.Chevron_right
import com.composables.icons.materialsymbols.outlined.Delete
import com.composables.icons.materialsymbols.outlined.Edit

private const val MIN_TEXT_CONTRAST = 4.5f

private enum class ThemeFilterCategory {
    ALL,
    DARK,
    LIGHT,
    AMOLED,
    CUSTOM;

    fun label(): String = when (this) {
        ALL -> "All"
        DARK -> "Dark"
        LIGHT -> "Light"
        AMOLED -> "AMOLED"
        CUSTOM -> "Custom"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThemeSettings(
    state: SettingsUiState,
    model: SettingsScreenModel,
    modifier: Modifier = Modifier,
) {
    var showThemePicker by rememberSaveable { mutableStateOf(false) }
    var editingTheme by rememberSaveable { mutableStateOf(false) }
    var editingOriginalName by rememberSaveable { mutableStateOf<String?>(null) }
    var draftName by rememberSaveable { mutableStateOf("") }
    var draftSource by rememberSaveable { mutableStateOf("") }
    var themeToDelete by remember { mutableStateOf<String?>(null) }

    val preferences = state.theme
    // Retired preset names display and highlight as the preset they resolve to.
    val currentThemeName = preferences.resolvedName(preferences.selectedTheme)
    val currentTheme = remember(preferences.selectedTheme, preferences.customThemes) {
        preferences.resolve()
    }

    KineticCard(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { showThemePicker = true }
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Theme",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(16.dp))
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                ThemeMiniSwatch(currentTheme)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = currentThemeName,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = MaterialSymbols.Outlined.Chevron_right,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }

    if (showThemePicker) {
        ThemePickerSheet(
            currentThemeName = currentThemeName,
            customThemes = preferences.customThemes,
            onSelectTheme = { name ->
                model.selectTheme(name)
            },
            onImportTheme = {
                editingOriginalName = null
                draftName = ""
                draftSource = ""
                model.clearThemeError()
                editingTheme = true
            },
            onEditTheme = { name ->
                editingOriginalName = name
                draftName = name
                draftSource = preferences.source(name)
                model.clearThemeError()
                editingTheme = true
            },
            onDeleteTheme = { name ->
                themeToDelete = name
            },
            onDismiss = { showThemePicker = false },
        )
    }

    if (editingTheme) {
        ThemeEditorDialog(
            name = draftName,
            source = draftSource,
            error = state.themeError,
            saving = state.isSavingTheme,
            isEditing = editingOriginalName != null,
            onNameChange = {
                draftName = it
                model.clearThemeError()
            },
            onSourceChange = {
                draftSource = it
                model.clearThemeError()
            },
            onDismiss = {
                if (!state.isSavingTheme) editingTheme = false
            },
            onSave = {
                model.saveCustomTheme(draftName, draftSource, editingOriginalName) {
                    editingTheme = false
                }
            },
        )
    }

    themeToDelete?.let { name ->
        AlertDialog(
            onDismissRequest = { themeToDelete = null },
            title = { Text("Delete $name?") },
            text = { Text("Selections using this theme will return to the default theme.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        model.deleteCustomTheme(name)
                        themeToDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { themeToDelete = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ThemeMiniSwatch(theme: PaletteTheme) {
    val bg = parseColorHex(theme.background)
    val accent = parseColorHex(theme.palette[4])
    val borderCol = parseColorHex(theme.foreground).copy(alpha = 0.25f)
    Box(
        modifier = Modifier
            .size(width = 24.dp, height = 16.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, borderCol, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(accent),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemePickerSheet(
    currentThemeName: String,
    customThemes: Map<String, String>,
    onSelectTheme: (String) -> Unit,
    onImportTheme: () -> Unit,
    onEditTheme: (String) -> Unit,
    onDeleteTheme: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedCategory by rememberSaveable { mutableStateOf(ThemeFilterCategory.ALL) }
    // Deleting the last custom theme hides the Custom chip; fall back to All.
    val activeCategory = selectedCategory.takeUnless {
        it == ThemeFilterCategory.CUSTOM && customThemes.isEmpty()
    } ?: ThemeFilterCategory.ALL

    val allThemeEntries = remember(customThemes) {
        // A custom theme saved before a preset of the same name was bundled shadows that preset.
        val presetEntries = ThemePresets.sources.filterKeys { it !in customThemes }.map { (name, source) ->
            val parsed = PaletteTheme.parse(source).getOrNull()
            Triple(name, parsed, false)
        }
        val customEntries = customThemes.map { (name, source) ->
            val parsed = PaletteTheme.parse(source).getOrNull()
            Triple(name, parsed, true)
        }
        presetEntries + customEntries
    }

    val filteredThemes = remember(allThemeEntries, activeCategory) {
        allThemeEntries.filter { (_, parsed, isCustom) ->
            when (activeCategory) {
                ThemeFilterCategory.ALL -> true
                ThemeFilterCategory.DARK -> parsed?.mode() == ThemeMode.DARK
                ThemeFilterCategory.LIGHT -> parsed?.mode() == ThemeMode.LIGHT
                ThemeFilterCategory.AMOLED -> parsed?.mode() == ThemeMode.AMOLED
                ThemeFilterCategory.CUSTOM -> isCustom
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Themes",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val categories = if (customThemes.isNotEmpty()) {
                    ThemeFilterCategory.values().toList()
                } else {
                    ThemeFilterCategory.values().filter { it != ThemeFilterCategory.CUSTOM }
                }
                categories.forEach { category ->
                    FilterChip(
                        modifier = Modifier.heightIn(min = 48.dp),
                        selected = activeCategory == category,
                        onClick = { selectedCategory = category },
                        label = { Text(category.label()) },
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(filteredThemes, key = { it.first }) { (name, theme, isCustom) ->
                    val isSelected = name == currentThemeName
                    ThemeItemRow(
                        name = name,
                        theme = theme,
                        isSelected = isSelected,
                        isCustom = isCustom,
                        onSelect = { onSelectTheme(name) },
                        onEdit = { onEditTheme(name) },
                        onDelete = { onDeleteTheme(name) },
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onImportTheme,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.small,
            ) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Add,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Import theme")
            }
        }
    }
}

@Composable
private fun ThemeItemRow(
    name: String,
    theme: PaletteTheme?,
    isSelected: Boolean,
    isCustom: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .selectable(
                selected = isSelected,
                role = Role.RadioButton,
                onClick = onSelect,
            ),
        shape = MaterialTheme.shapes.medium,
        color = if (isSelected) {
            MaterialTheme.colorScheme.surfaceContainerHighest
        } else {
            Color.Transparent
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (theme != null) {
                ThemePaletteSwatch(theme = theme)
                Spacer(Modifier.width(14.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = name,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    theme?.mode()?.let { mode ->
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Text(
                                text = mode.displayName(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            if (isCustom) {
                IconButton(onClick = onEdit, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = MaterialSymbols.Outlined.Edit,
                        contentDescription = "Edit theme",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = MaterialSymbols.Outlined.Delete,
                        contentDescription = "Delete theme",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }

            RadioButton(
                selected = isSelected,
                onClick = null,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

@Composable
private fun ThemePaletteSwatch(theme: PaletteTheme) {
    val bg = parseColorHex(theme.background)
    val fg = parseColorHex(theme.foreground)
    val borderCol = fg.copy(alpha = 0.20f)
    val dot1 = fg
    val dot2 = parseColorHex(theme.palette[4])
    val dot3 = parseColorHex(theme.palette[6])
    val dot4 = parseColorHex(theme.palette[5])

    Box(
        modifier = Modifier
            .size(width = 54.dp, height = 36.dp)
            .clip(MaterialTheme.shapes.small)
            .background(bg)
            .border(1.dp, borderCol, MaterialTheme.shapes.small)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(dot1, dot2, dot3, dot4).forEach { color ->
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(color),
                )
            }
        }
    }
}

@Composable
private fun ThemeEditorDialog(
    name: String,
    source: String,
    error: String?,
    saving: Boolean,
    isEditing: Boolean,
    onNameChange: (String) -> Unit,
    onSourceChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
) {
    val parsed = remember(source) { PaletteTheme.parse(source) }
    val clipboard = LocalClipboardManager.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = if (isEditing) "Edit theme" else "Import theme",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                ThemeTextField(
                    value = name,
                    onValueChange = onNameChange,
                    label = "Theme name",
                    placeholder = "e.g. Monokai Pro",
                    enabled = !saving,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Theme colors",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                clipboard.getText()?.text?.let(onSourceChange)
                            },
                            enabled = !saving,
                        ) {
                            Text("Paste")
                        }
                        if (source.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(source))
                                },
                            ) {
                                Text("Copy")
                            }
                        }
                    }
                }

                ThemeTextField(
                    value = source,
                    onValueChange = onSourceChange,
                    label = "Hex configuration",
                    placeholder = "background = #1a1b26\nforeground = #c0caf5\npalette = 0=#15161e\n...",
                    multiline = true,
                    enabled = !saving,
                )

                val message = error ?: if (source.isNotBlank()) parsed.exceptionOrNull()?.message else null
                if (message != null) {
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                parsed.getOrNull()?.let { theme ->
                    if (contrastRatio(parseColorHex(theme.background), parseColorHex(theme.foreground)) < MIN_TEXT_CONTRAST) {
                        Text(
                            text = "Low text contrast between foreground and background.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    ThemePreviewCard(theme)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss, enabled = !saving) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onSave,
                        enabled = !saving && parsed.isSuccess && name.isNotBlank(),
                    ) {
                        Text(if (saving) "Saving…" else "Save and apply")
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    multiline: Boolean = false,
    enabled: Boolean = true,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = if (placeholder.isNotEmpty()) {
            { Text(placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            null
        },
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = !multiline,
        minLines = if (multiline) 6 else 1,
        maxLines = if (multiline) 10 else 1,
        textStyle = MaterialTheme.typography.bodyMedium.copy(
            fontFamily = if (multiline) FontFamily.Monospace else MaterialTheme.typography.bodyMedium.fontFamily,
        ),
        shape = KineticTextFieldDefaults.shape,
        colors = KineticTextFieldDefaults.colors(),
    )
}

@Composable
private fun ThemePreviewCard(theme: PaletteTheme) {
    KineticTheme(theme) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Preview",
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainer,
                shape = MaterialTheme.shapes.medium,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = true, onCheckedChange = {})
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Set complete",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Button(
                onClick = {},
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = MaterialTheme.shapes.small,
            ) {
                Text("Start workout")
            }
        }
    }
}
