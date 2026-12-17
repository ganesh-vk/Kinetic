package app.kinetic.workout.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

private val MONTH_NAMES = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December"
)

private val ITEM_HEIGHT = 48.dp
private const val VISIBLE_ITEMS = 5
private const val DAY_COLUMN_WEIGHT = 0.7f
private const val MONTH_COLUMN_WEIGHT = 1.5f

@Composable
fun ScrollableDatePickerDialog(
    initialDate: LocalDate?,
    title: String = "Date of birth",
    onDismiss: () -> Unit,
    onDateSelected: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentYear = Clock.System.todayIn(TimeZone.currentSystemDefault()).year
    val years = (currentYear downTo 1940).toList()

    val initialDay = initialDate?.dayOfMonth ?: 1
    val initialMonth = initialDate?.monthNumber ?: 1
    val initialYear = normalizedPickerYear(initialDate?.year ?: currentYear, currentYear)

    var selectedDay by remember { mutableIntStateOf(initialDay) }
    var selectedMonth by remember { mutableIntStateOf(initialMonth) }
    var selectedYear by remember { mutableIntStateOf(initialYear) }

    AlertDialog(
        modifier = modifier,
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$selectedDay ${MONTH_NAMES[selectedMonth - 1]} $selectedYear",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    WheelPicker(
                        items = (1..daysInMonth(selectedYear, selectedMonth)).map { it.toString() },
                        selectedIndex = selectedDay - 1,
                        onSelectedChange = { index -> selectedDay = index + 1 },
                        testTag = "date-picker-day-wheel",
                        modifier = Modifier.weight(DAY_COLUMN_WEIGHT)
                    )
                    WheelPicker(
                        items = MONTH_NAMES,
                        compactItems = MONTH_NAMES.map { it.take(3) },
                        selectedIndex = selectedMonth - 1,
                        onSelectedChange = { index ->
                            val month = index + 1
                            selectedMonth = month
                            selectedDay = selectedDay.coerceAtMost(daysInMonth(selectedYear, month))
                        },
                        testTag = "date-picker-month-wheel",
                        modifier = Modifier.weight(MONTH_COLUMN_WEIGHT)
                    )
                    WheelPicker(
                        items = years.map { it.toString() },
                        selectedIndex = years.indexOf(selectedYear).coerceAtLeast(0),
                        onSelectedChange = { index ->
                            val year = years[index]
                            selectedYear = year
                            selectedDay = selectedDay.coerceAtMost(daysInMonth(year, selectedMonth))
                        },
                        testTag = "date-picker-year-wheel",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onDateSelected(dateForPickerSelection(selectedYear, selectedMonth, selectedDay))
            }) {
                Text("Done")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun WheelPicker(
    items: List<String>,
    selectedIndex: Int,
    onSelectedChange: (Int) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    compactItems: List<String>? = null,
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val textStyle = MaterialTheme.typography.bodyMedium
    BoxWithConstraints(modifier = modifier.selectableGroup()) {
        val requestedItemHeight = ITEM_HEIGHT * density.fontScale.coerceAtLeast(1f)
        val itemHeight = requestedItemHeight.coerceAtMost(maxHeight)
        val itemHeightPx = with(density) { itemHeight.toPx() }
        // Whole, odd row counts keep the selected item and highlight at the same centre.
        val fittingItems = (maxHeight / requestedItemHeight).toInt().coerceIn(1, VISIBLE_ITEMS)
        val visibleItems = if (fittingItems % 2 == 0) fittingItems - 1 else fittingItems
        val centerItemCount = visibleItems / 2
        val compactLabels = compactItems?.takeIf {
            items.any { label ->
                textMeasurer.measure(
                    text = label,
                    style = textStyle.copy(fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
                    constraints = Constraints(minWidth = constraints.maxWidth, maxWidth = constraints.maxWidth),
                    softWrap = false,
                    maxLines = 1,
                    density = density,
                ).didOverflowWidth
            }
        }
        val listState = rememberLazyListState(
            initialFirstVisibleItemIndex = selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        )

        LaunchedEffect(selectedIndex, itemHeightPx, visibleItems) {
            listState.animateScrollToItem(selectedIndex.coerceIn(0, items.lastIndex))
        }

        LaunchedEffect(listState.isScrollInProgress, itemHeightPx, visibleItems) {
            if (!listState.isScrollInProgress) {
                val centeredIndex = wheelSelectionIndex(
                    firstVisibleItemIndex = listState.firstVisibleItemIndex,
                    firstVisibleItemScrollOffsetPx = listState.firstVisibleItemScrollOffset,
                    itemHeightPx = itemHeightPx,
                    itemCount = items.size,
                )
                if (centeredIndex != selectedIndex) {
                    onSelectedChange(centeredIndex)
                }
                if (listState.firstVisibleItemIndex != centeredIndex ||
                    listState.firstVisibleItemScrollOffset != 0
                ) {
                    listState.animateScrollToItem(centeredIndex)
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth().height(itemHeight * visibleItems)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .testTag(testTag)
                    .fillMaxWidth()
                    .height(itemHeight * visibleItems),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(centerItemCount) {
                    Spacer(modifier = Modifier.height(itemHeight))
                }
                items(items.size) { index ->
                    val isSelected = index == selectedIndex
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(itemHeight)
                            .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelectedChange(index) })
                            .semantics {
                                if (compactLabels != null) contentDescription = items[index]
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = compactLabels?.get(index) ?: items[index],
                            modifier = Modifier.fillMaxWidth(),
                            style = textStyle,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            softWrap = false,
                            maxLines = 1
                        )
                    }
                }
                items(centerItemCount) {
                    Spacer(modifier = Modifier.height(itemHeight))
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight * centerItemCount)
                    .align(Alignment.TopCenter)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.95f),
                                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f),
                                Color.Transparent
                            )
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight * centerItemCount)
                    .align(Alignment.BottomCenter)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f),
                                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.95f)
                            )
                        )
                    )
            )
        }
    }
}

internal fun wheelSelectionIndex(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffsetPx: Int,
    itemHeightPx: Float,
    itemCount: Int,
): Int {
    if (itemCount <= 0) return 0

    val nextItem = if (itemHeightPx > 0f && firstVisibleItemScrollOffsetPx > itemHeightPx / 2f) 1 else 0
    return (firstVisibleItemIndex + nextItem).coerceIn(0, itemCount - 1)
}

internal fun dateForPickerSelection(year: Int, month: Int, day: Int): LocalDate {
    return LocalDate(year, month, day.coerceIn(1, daysInMonth(year, month)))
}

internal fun normalizedPickerYear(year: Int, currentYear: Int): Int = year.coerceIn(1940, currentYear)

private fun daysInMonth(year: Int, month: Int): Int {
    return when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
        else -> 30
    }
}
