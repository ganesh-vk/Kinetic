package app.kinetic.workout.ui.screens.data.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Search
import com.composables.icons.materialsymbols.outlinedfilled.Check
import app.kinetic.workout.domain.model.searchExercises

@Composable
internal fun <T> DataSelectionSheet(
    title: String,
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    exerciseAliases: Map<T, List<String>>? = null,
) {
    GroupedDataSelectionSheet(title, listOf(null to options), selected, onSelect, onDismiss, exerciseAliases)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> GroupedDataSelectionSheet(
    title: String,
    groups: List<Pair<String?, List<Pair<T, String>>>>,
    selected: T?,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
    exerciseAliases: Map<T, List<String>>? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    // Groups made of exercises use fuzzy alias search; other groups match by name.
    val filteredGroups = remember(groups, query, exerciseAliases) {
        groups.map { (groupTitle, options) ->
            groupTitle to if (exerciseAliases != null && options.all { it.first in exerciseAliases }) {
                searchExercises(options, query, { it.second }, { exerciseAliases[it.first].orEmpty() })
            } else {
                options.filter { it.second.contains(query.trim(), ignoreCase = true) }
            }
        }.filter { it.second.isNotEmpty() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DataVisualStyle.surface,
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 560.dp).navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            TextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Search") },
                leadingIcon = { Icon(MaterialSymbols.Outlined.Search, null) },
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = MaterialTheme.colorScheme.primary,
                    focusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).selectableGroup()) {
                if (filteredGroups.isEmpty()) {
                    item(key = "empty") {
                        Text(if (groups.all { it.second.isEmpty() }) "No data yet" else "No matches",
                            Modifier.padding(vertical = 20.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                filteredGroups.forEach { (groupTitle, options) ->
                    if (groupTitle != null) {
                        item(key = "header:$groupTitle") {
                            Text(groupTitle, Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(
                        items = options,
                        key = { (value, label) -> "option:${groupTitle.orEmpty()}:$value:$label" },
                    ) { (value, label) ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                .selectable(selected = value == selected, role = Role.RadioButton) { onSelect(value) }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            if (value == selected) Icon(MaterialSymbols.OutlinedFilled.Check, null,
                                tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}
