@file:Suppress("MagicNumber")

package app.kinetic.workout.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.presentation.home.ActivityDay
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Chevron_left
import com.composables.icons.materialsymbols.outlined.Chevron_right
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private const val DAYS_IN_WEEK = 7

@Composable
fun ActivityHeatmap(
    activityDays: List<ActivityDay>,
    selectedMonth: LocalDate,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onMonthChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    firstDayOfWeek: FirstDayOfWeek = FirstDayOfWeek.MONDAY,
    selectedDay: LocalDate? = null,
    emptyDayMessage: String? = null,
    onDaySelected: (LocalDate) -> Unit = {},
) {
    val year = selectedMonth.year
    val monthNumber = selectedMonth.monthNumber

    val daysInMonth = getDaysInMonth(year, monthNumber)
    val firstDayOfMonth = LocalDate(year, monthNumber, 1)
    val dayOfWeekVal = firstDayOfMonth.dayOfWeek.ordinal // Monday=0, Tuesday=1...

    val firstDayOrdinal = firstDayOfWeek.ordinalFromMonday()
    val startPadding = (dayOfWeekVal - firstDayOrdinal + DAYS_IN_WEEK) % DAYS_IN_WEEK

    val monthNames = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )
    val monthName = monthNames.getOrNull(monthNumber - 1) ?: ""

    // Group activityDays by date (dayOfMonth) for lookup
    val tz = TimeZone.currentSystemDefault()
    val countMap = activityDays.associate { day ->
        val localDate = day.date.toLocalDateTime(tz).date
        localDate.dayOfMonth to day.workoutCount
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Month Selector Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    val prevMonth = if (monthNumber == 1) {
                        LocalDate(year - 1, 12, 1)
                    } else {
                        LocalDate(year, monthNumber - 1, 1)
                    }
                    onMonthChange(prevMonth)
                },
                enabled = canGoBack
            ) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Chevron_left,
                    contentDescription = "Previous month",
                    tint = if (canGoBack) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    }
                )
            }

            Text(
                text = "$monthName $year",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            IconButton(
                onClick = {
                    val nextMonth = if (monthNumber == 12) {
                        LocalDate(year + 1, 1, 1)
                    } else {
                        LocalDate(year, monthNumber + 1, 1)
                    }
                    onMonthChange(nextMonth)
                },
                enabled = canGoForward
            ) {
                Icon(
                    imageVector = MaterialSymbols.Outlined.Chevron_right,
                    contentDescription = "Next month",
                    tint = if (canGoForward) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Weekday Labels based on first day of week
        val weekdayLabels = weekdayHeadersFor(firstDayOfWeek)

        val totalCells = startPadding + daysInMonth
        val rows = (totalCells + DAYS_IN_WEEK - 1) / DAYS_IN_WEEK
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth()) {
                weekdayLabels.forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f),
                thickness = 1.dp,
            )

            Spacer(modifier = Modifier.height(4.dp))

            for (r in 0 until rows) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    for (c in 0 until DAYS_IN_WEEK) {
                        val cellIndex = r * DAYS_IN_WEEK + c
                        if (cellIndex < startPadding || cellIndex >= totalCells) {
                            Spacer(modifier = Modifier.weight(1f).height(48.dp))
                        } else {
                            val dayOfMonth = cellIndex - startPadding + 1
                            val date = LocalDate(year, monthNumber, dayOfMonth)
                            val workoutCount = countMap[dayOfMonth] ?: 0
                            val isPopulated = workoutCount > 0
                            val isSelected = selectedDay == date
                            val description = if (isPopulated) {
                                "$monthName $dayOfMonth, $year, $workoutCount " +
                                    (if (workoutCount == 1) "workout" else "workouts") +
                                    if (isSelected) ", selected" else ""
                            } else {
                                "$monthName $dayOfMonth, $year, no workouts" + if (isSelected) ", selected" else ""
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f).height(48.dp)
                                    .semantics {
                                        contentDescription = description
                                        selected = isSelected
                                    }
                                    .clickable { onDaySelected(date) },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .border(
                                                width = 1.dp,
                                                color = MaterialTheme.colorScheme.primary,
                                                shape = CircleShape,
                                            ),
                                    )
                                }
                                Text(
                                    text = dayOfMonth.toString(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (isPopulated) {
                                    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 9.dp)
                                        .size(3.dp).clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary))
                                }
                            }
                        }
                    }
                }
            }
        }

        if (activityDays.isEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "No workouts this month",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (emptyDayMessage != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = emptyDayMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

internal fun weekdayHeadersFor(firstDay: FirstDayOfWeek): List<String> {
    val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val start = firstDay.ordinalFromMonday()
    return (0 until DAYS_IN_WEEK).map { days[(start + it) % DAYS_IN_WEEK] }
}

internal fun FirstDayOfWeek.ordinalFromMonday(): Int = when (this) {
    FirstDayOfWeek.MONDAY -> 0
    FirstDayOfWeek.TUESDAY -> 1
    FirstDayOfWeek.WEDNESDAY -> 2
    FirstDayOfWeek.THURSDAY -> 3
    FirstDayOfWeek.FRIDAY -> 4
    FirstDayOfWeek.SATURDAY -> 5
    FirstDayOfWeek.SUNDAY -> 6
}

internal fun getDaysInMonth(year: Int, monthNumber: Int): Int = when (monthNumber) {
    1, 3, 5, 7, 8, 10, 12 -> 31
    4, 6, 9, 11 -> 30
    2 -> if ((year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)) 29 else 28
    else -> 30
}
