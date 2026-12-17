package app.kinetic.workout.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.datetime.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

private const val CENTER_FRACTION = 0.5f
private const val MONTH_ABBREVIATION_LENGTH = 3

internal data class ChartDateTick(
    val index: Int,
    val fraction: Float,
    val label: String,
)

internal fun sessionDateTicks(dates: List<LocalDate>, maxTicks: Int): List<ChartDateTick> {
    if (dates.isEmpty() || maxTicks <= 0) return emptyList()
    if (dates.first() == dates.last()) {
        return listOf(ChartDateTick(dates.lastIndex, CENTER_FRACTION, fullDateLabel(dates.last())))
    }

    val slots = maxTicks.coerceAtLeast(2)
    val firstDay = dates.first().toEpochDays()
    val spanDays = dates.last().toEpochDays() - firstDay
    val representativeIndices = dates.indices.filter { index ->
        index == 0 || index == dates.lastIndex || dates[index] != dates[index - 1]
    }.filterNot { index -> index != dates.lastIndex && dates[index] == dates.last() }
    val candidateIndices = if (representativeIndices.size <= slots) {
        representativeIndices
    } else {
        (0 until slots).map { slot ->
            val targetDay = firstDay + spanDays * slot.toDouble() / (slots - 1)
            representativeIndices.minBy { index -> abs(dates[index].toEpochDays() - targetDay) }
        }.distinct()
    }
    val minimumSpacing = 1.0 / slots
    val indices = buildList {
        add(candidateIndices.first())
        candidateIndices.drop(1).dropLast(1).forEach { index ->
            val fraction = (dates[index].toEpochDays() - firstDay).toDouble() / spanDays
            val previousFraction = (dates[last()].toEpochDays() - firstDay).toDouble() / spanDays
            if (fraction - previousFraction >= minimumSpacing && 1.0 - fraction >= minimumSpacing) add(index)
        }
        if (candidateIndices.last() != first()) add(candidateIndices.last())
    }
    return indices.map { index ->
        ChartDateTick(
            index = index,
            fraction = ((dates[index].toEpochDays() - firstDay).toDouble() / spanDays).toFloat(),
            label = contextualDateLabel(dates[index], dates.first(), index == dates.lastIndex),
        )
    }
}

internal fun weeklyDateTicks(dates: List<LocalDate>, maxTicks: Int): List<ChartDateTick> {
    if (dates.isEmpty() || maxTicks <= 0) return emptyList()
    if (dates.size == 1) return listOf(ChartDateTick(0, CENTER_FRACTION, fullDateLabel(dates.single())))

    val candidates = buildList {
        add(0)
        dates.indices.drop(1).forEach { index ->
            val previous = dates[index - 1]
            val date = dates[index]
            if (date.month != previous.month || date.year != previous.year) add(index)
        }
        add(dates.lastIndex)
    }.distinct()
    val indices = thinEvenly(candidates, maxTicks.coerceAtLeast(2))
    return indices.map { index ->
        val date = dates[index]
        val previousTickDate = indices.getOrNull(indices.indexOf(index) - 1)?.let(dates::get)
        val label = when {
            index == 0 -> monthYearLabel(date)
            index == dates.lastIndex && previousTickDate?.month == date.month &&
                previousTickDate.year == date.year -> dayMonthLabel(date)
            previousTickDate == null || previousTickDate.year != date.year -> monthYearLabel(date)
            else -> monthLabel(date)
        }
        ChartDateTick(index, index.toFloat() / dates.lastIndex, label)
    }
}

internal fun dateFractions(dates: List<LocalDate>): List<Float> {
    if (dates.isEmpty()) return emptyList()
    val firstDay = dates.first().toEpochDays()
    val spanDays = dates.last().toEpochDays() - firstDay
    if (spanDays == 0) return List(dates.size) { CENTER_FRACTION }
    return dates.map { date -> ((date.toEpochDays() - firstDay).toDouble() / spanDays).toFloat() }
}

private fun thinEvenly(indices: List<Int>, maxCount: Int): List<Int> {
    if (indices.size <= maxCount) return indices
    return (0 until maxCount).map { slot ->
        indices[(slot.toDouble() * (indices.lastIndex) / (maxCount - 1)).roundToInt()]
    }.distinct()
}

private fun contextualDateLabel(date: LocalDate, first: LocalDate, isLast: Boolean): String = when {
    date == first || isLast || date.year != first.year -> fullDateLabel(date)
    else -> dayMonthLabel(date)
}

private fun fullDateLabel(date: LocalDate): String = "${date.dayOfMonth} ${monthLabel(date)} ${shortYear(date)}"

private fun dayMonthLabel(date: LocalDate): String = "${date.dayOfMonth} ${monthLabel(date)}"

private fun monthYearLabel(date: LocalDate): String = "${monthLabel(date)} ${shortYear(date)}"

private fun monthLabel(date: LocalDate): String = date.month.name.take(MONTH_ABBREVIATION_LENGTH)
    .lowercase().replaceFirstChar(Char::uppercase)

private fun shortYear(date: LocalDate): String = date.year.toString().takeLast(2).padStart(2, '0')

@Composable
internal fun SparseDateAxis(
    ticks: List<ChartDateTick>,
    modifier: Modifier = Modifier,
) {
    Layout(
        content = {
            ticks.forEach { tick ->
                Text(
                    text = tick.label,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        },
        modifier = modifier.fillMaxWidth().height(22.dp),
    ) { measurables, constraints ->
        val height = constraints.maxHeight
        val width = constraints.maxWidth
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        layout(width, height) {
            placeables.forEachIndexed { index, placeable ->
                val centeredX = (width * ticks[index].fraction).roundToInt() - placeable.width / 2
                val x = centeredX.coerceIn(0, (width - placeable.width).coerceAtLeast(0))
                placeable.placeRelative(x, (height - placeable.height) / 2)
            }
        }
    }
}
