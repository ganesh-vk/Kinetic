@file:Suppress("MagicNumber")

package app.kinetic.workout.ui.screens.data.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kinetic.workout.domain.model.preferences.FirstDayOfWeek
import app.kinetic.workout.presentation.data.ReportMonth
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

private const val DAYS_IN_WEEK = 7

@Composable
fun MonthlyCalendarHeatmap(
    month: ReportMonth,
    workoutDates: Set<LocalDate>,
    streakWeeks: Int,
    firstDayOfWeek: FirstDayOfWeek,
    modifier: Modifier = Modifier,
) {
    DataSection(title = "Workout days", modifier = modifier) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(buildAnnotatedString {
                append(workoutDates.size.toString())
                withStyle(MaterialTheme.typography.bodyMedium.toSpanStyle().copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )) {
                    append(" training days")
                }
            }, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface)
            Text("$streakWeeks-week streak", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val calendarWidth = maxOf(maxWidth, 238.dp * LocalDensity.current.fontScale)
            Box(Modifier.horizontalScroll(rememberScrollState()).width(calendarWidth)) {
                MonthCalendarGrid(month, workoutDates, firstDayOfWeek)
            }
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                Text("Workout", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(DataVisualStyle.track))
                Text("No workout", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun MonthCalendarGrid(
    month: ReportMonth,
    workoutDates: Set<LocalDate>,
    firstDayOfWeek: FirstDayOfWeek,
) {
    val weekdayHeaders = weekdayHeadersFor(firstDayOfWeek)
    val firstDayOfMonth = LocalDate(month.year, month.month, 1)
    val nextMonthStart = firstDayOfMonth.plus(1, DateTimeUnit.MONTH)
    val totalDaysInMonth = nextMonthStart.minus(1, DateTimeUnit.DAY).dayOfMonth

    val firstDayOrdinal = firstDayOfWeek.ordinalFromMonday()
    val startOffset = (firstDayOfMonth.dayOfWeek.ordinal - firstDayOrdinal + DAYS_IN_WEEK) % DAYS_IN_WEEK
    val fontScale = LocalDensity.current.fontScale
    val accent = MaterialTheme.colorScheme.primary
    val restSurface = DataVisualStyle.track.copy(alpha = 0.45f)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            weekdayHeaders.forEach { header ->
                Text(
                    text = header,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        val totalCells = startOffset + totalDaysInMonth
        val rows = (totalCells + DAYS_IN_WEEK - 1) / DAYS_IN_WEEK

        for (rowIndex in 0 until rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                for (colIndex in 0 until DAYS_IN_WEEK) {
                    val cellIndex = rowIndex * DAYS_IN_WEEK + colIndex
                    val dayNum = cellIndex - startOffset + 1
                    if (dayNum in 1..totalDaysInMonth) {
                        val date = LocalDate(month.year, month.month, dayNum)
                        val hasWorkout = date in workoutDates
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(2.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (hasWorkout) accent.copy(alpha = 0.14f) else restSurface)
                                .heightIn(min = 40.dp * fontScale)
                                .clearAndSetSemantics {
                                    contentDescription = "$date: ${if (hasWorkout) "Workout" else "No workout"}"
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = dayNum.toString(),
                                fontSize = 14.sp,
                                fontWeight = if (hasWorkout) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (hasWorkout) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (hasWorkout) {
                                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(3.dp)
                                    .clip(CircleShape).background(accent))
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

private fun weekdayHeadersFor(firstDay: FirstDayOfWeek): List<String> {
    val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val start = firstDay.ordinalFromMonday()
    return (0 until DAYS_IN_WEEK).map { days[(start + it) % DAYS_IN_WEEK] }
}

private fun FirstDayOfWeek.ordinalFromMonday(): Int = when (this) {
    FirstDayOfWeek.MONDAY -> 0
    FirstDayOfWeek.TUESDAY -> 1
    FirstDayOfWeek.WEDNESDAY -> 2
    FirstDayOfWeek.THURSDAY -> 3
    FirstDayOfWeek.FRIDAY -> 4
    FirstDayOfWeek.SATURDAY -> 5
    FirstDayOfWeek.SUNDAY -> 6
}
