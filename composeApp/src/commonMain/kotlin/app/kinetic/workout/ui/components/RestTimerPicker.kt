package app.kinetic.workout.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun RestTimerPickerDialog(
    initialSeconds: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
    title: String = "Rest between sets",
    onStart: ((Int) -> Unit)? = null,
) {
    val normalizedInitialSeconds = normalizeTimerPickerSeconds(initialSeconds)
    val initialMinutes = normalizedInitialSeconds / 60
    val initialSecondsRemainder = normalizedInitialSeconds % 60

    var selectedMinutes by remember { mutableIntStateOf(initialMinutes.coerceIn(0, 10)) }
    var selectedSeconds by remember { mutableIntStateOf(initialSecondsRemainder.coerceIn(0, 55)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val totalSeconds = selectedMinutes * 60 + selectedSeconds
                Text(
                    text = "${selectedMinutes.toString().padStart(2, '0')}:${selectedSeconds.toString().padStart(2, '0')}",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "$totalSeconds seconds",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(modifier = Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WheelColumn(
                        values = (0..10).toList(),
                        selectedValue = selectedMinutes,
                        onSelected = { selectedMinutes = it },
                        label = { "$it" },
                        modifier = Modifier.width(80.dp),
                    )
                    Text(
                        text = ":",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    WheelColumn(
                        values = (0..11).map { it * 5 },
                        selectedValue = selectedSeconds,
                        onSelected = { selectedSeconds = it },
                        label = { it.toString().padStart(2, '0') },
                        modifier = Modifier.width(80.dp),
                    )
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = { onConfirm(selectedMinutes * 60 + selectedSeconds) }) {
                    Text(if (onStart == null) "OK" else "Save")
                }
                if (onStart != null) {
                    TextButton(
                        onClick = { onStart(selectedMinutes * 60 + selectedSeconds) },
                        enabled = selectedMinutes * 60 + selectedSeconds > 0,
                    ) { Text("Start") }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun WheelColumn(
    values: List<Int>,
    selectedValue: Int,
    onSelected: (Int) -> Unit,
    label: (Int) -> String,
    modifier: Modifier = Modifier,
    visibleItems: Int = 5,
) {
    val itemHeight = 48.dp
    val centerItemCount = visibleItems / 2
    val itemHeightPx = with(LocalDensity.current) { itemHeight.toPx() }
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
        modifier = modifier
            .height(itemHeight * visibleItems)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(itemHeight)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )

        LazyColumn(
            state = listState,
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
                        .clickable {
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
                        else MaterialTheme.colorScheme.onSurfaceVariant,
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
