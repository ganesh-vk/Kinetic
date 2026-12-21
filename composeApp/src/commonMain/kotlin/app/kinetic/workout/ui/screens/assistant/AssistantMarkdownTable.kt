package app.kinetic.workout.ui.screens.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

private val CELL_HORIZONTAL_PADDING = 10.dp
private val CELL_VERTICAL_PADDING = 8.dp
private val BORDER = 1.dp

/** Narrowest a column of longer text gets before the table scrolls instead. */
private val COMFORTABLE_COLUMN = 96.dp
private val WIDEST_WORD = 200.dp
private val WIDEST_SCROLLING_COLUMN = 240.dp
private val SCROLL_BAR_SPACE = 6.dp

/** A number, range or `sets × reps`, with an optional sign, currency and short unit. */
private val NUMERIC_CELL = Regex("""[~≈<>≤≥+\-−±$€£]*\d[\d.,:/×xX+\-–— ]*[a-zA-Z%°]{0,4}""")
private val EMPTY_CELLS = setOf("", "-", "–", "—", "n/a", "bw")

/** True when every filled cell of [column] is numeric, so aligning its digits helps comparison. */
internal fun isNumericColumn(rows: List<List<AnnotatedString>>, column: Int): Boolean {
    val filled = rows.mapNotNull { it.getOrNull(column)?.text?.trim() }.filter { it.lowercase() !in EMPTY_CELLS }
    return filled.isNotEmpty() && filled.all(NUMERIC_CELL::matches)
}

/** What a screen reader says for a row: each value with the header of its column. */
internal fun describeRow(header: List<AnnotatedString>, cells: List<AnnotatedString>): String =
    cells.mapIndexedNotNull { column, cell ->
        val title = header.getOrNull(column)?.text.orEmpty()
        when {
            cell.text.isBlank() -> null
            title.isBlank() -> cell.text
            else -> "$title: ${cell.text}"
        }
    }.joinToString(", ")

/**
 * Column widths for a table with [available] space, from the [natural] width of each column on one
 * line and the [minimum] it can wrap to. Fills the space when the columns fit, wrapping if needed.
 * Otherwise columns keep their natural width up to [widest] and the table scrolls.
 */
internal fun tableColumnWidths(natural: List<Int>, minimum: List<Int>, available: Int, widest: Int): List<Int> {
    val total = natural.sum()
    val least = minimum.sum()
    return when {
        natural.isEmpty() -> natural
        total <= available -> shareOut(base = natural, weights = natural, extra = available - total)
        least <= available -> shareOut(base = minimum, weights = natural.zip(minimum) { full, min -> full - min }, extra = available - least)
        else -> natural.zip(minimum) { full, min -> maxOf(min, minOf(full, widest)) }
    }
}

/** Adds [extra] to [base] in proportion to [weights], leaving nothing over. */
private fun shareOut(base: List<Int>, weights: List<Int>, extra: Int): List<Int> {
    val totalWeight = weights.sum().coerceAtLeast(1)
    val widths = base.zip(weights) { width, weight -> width + (extra.toLong() * weight / totalWeight).toInt() }.toMutableList()
    widths[widths.lastIndex] += base.sum() + extra - widths.sum()
    return widths
}

@Immutable
private data class TableLayout(val widths: List<Dp>, val alignments: List<ColumnAlignment>)

@Immutable
private data class RowCells(val cells: List<AnnotatedString>)

/** Remembers how wide each cell is, so a growing table only measures its new cells. */
private class CellMeasurer(private val measurer: TextMeasurer, private val density: Density, private val body: TextStyle, private val header: TextStyle) {
    private class Extent(val natural: Int, val minimum: Int)

    private val extents = mutableMapOf<Pair<AnnotatedString, Boolean>, Extent>()

    fun widths(table: MarkdownNode.Table, available: Dp): List<Dp> = with(density) {
        val padding = (CELL_HORIZONTAL_PADDING * 2).roundToPx()
        val comfortable = COMFORTABLE_COLUMN.roundToPx()
        val columns = table.alignments.indices.map { column ->
            val cells = table.rows.mapNotNull { it.getOrNull(column) }.map { extent(it, isHeader = false) } +
                listOfNotNull(table.header.getOrNull(column)?.let { extent(it, isHeader = true) })
            Extent(natural = cells.maxOf { it.natural } + padding, minimum = cells.maxOf { it.minimum } + padding)
        }
        tableColumnWidths(
            natural = columns.map { it.natural },
            minimum = columns.map { maxOf(it.minimum, minOf(it.natural, comfortable)) },
            available = available.roundToPx(),
            widest = WIDEST_SCROLLING_COLUMN.roundToPx(),
        ).map { it.toDp() }
    }

    private fun extent(cell: AnnotatedString, isHeader: Boolean): Extent = extents.getOrPut(cell to isHeader) {
        val style = if (isHeader) header else body
        val layout = measurer.measure(text = cell, style = style, softWrap = false, density = density)
        val longestWord = ceil(layout.multiParagraph.intrinsics.minIntrinsicWidth).toInt() + 1
        val natural = layout.size.width + 1
        Extent(natural = natural, minimum = minOf(longestWord, natural, with(density) { WIDEST_WORD.roundToPx() }))
    }
}

/**
 * A table that fills the reply's width, wrapping its cells, and scrolls sideways as a whole only
 * when its columns would become too narrow to read.
 */
@Composable
internal fun AssistantMarkdownTable(table: MarkdownNode.Table, modifier: Modifier = Modifier) {
    if (table.alignments.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val bodyStyle = remember(typography) { typography.bodyMedium.copy(fontFeatureSettings = "tnum") }
    val headerStyle = remember(typography) { typography.labelLarge.copy(fontWeight = FontWeight.SemiBold) }
    val textMeasurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val measurer = remember(textMeasurer, density, bodyStyle, headerStyle) { CellMeasurer(textMeasurer, density, bodyStyle, headerStyle) }
    val shape = MaterialTheme.shapes.small

    BoxWithConstraints(modifier = modifier.fillMaxWidth().clip(shape).border(BORDER, colors.outlineVariant, shape)) {
        val available = maxWidth
        val layout = remember(table, measurer, available) { TableLayout(measurer.widths(table, available), table.alignments) }
        val width = layout.widths.fold(0.dp) { total, column -> total + column }
        val scroll = rememberScrollState()
        val scrolls = width > available + BORDER
        val container = if (scrolls) Modifier.fillMaxWidth().scrollCue(scroll, colors.outline).horizontalScroll(scroll) else Modifier
        Column(modifier = container.padding(bottom = if (scrolls) SCROLL_BAR_SPACE else 0.dp).width(width)) {
            val header = RowCells(table.header)
            TableRow(header, header = null, layout, headerStyle, colors.onSurface, Modifier.background(colors.surfaceContainerHigh))
            table.rows.forEach { cells ->
                HorizontalDivider(color = colors.outlineVariant)
                TableRow(RowCells(cells), header, layout, bodyStyle, LocalContentColor.current)
            }
        }
    }
}

/** One row; a body row is read out as a whole, each value with its [header]. */
@Composable
private fun TableRow(
    row: RowCells,
    header: RowCells?,
    layout: TableLayout,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val description = remember(header, row) { header?.let { describeRow(it.cells, row.cells) } }
    val semantics = if (description == null) Modifier else Modifier.semantics(mergeDescendants = true) { contentDescription = description }
    Row(modifier = modifier.fillMaxWidth().then(semantics)) {
        layout.widths.forEachIndexed { column, width ->
            MarkdownText(
                text = row.cells.getOrNull(column) ?: AnnotatedString(""),
                modifier = Modifier.width(width).padding(horizontal = CELL_HORIZONTAL_PADDING, vertical = CELL_VERTICAL_PADDING),
                style = style,
                color = color,
                textAlign = when (layout.alignments[column]) {
                    ColumnAlignment.Start -> TextAlign.Start
                    ColumnAlignment.Center -> TextAlign.Center
                    ColumnAlignment.End -> TextAlign.End
                },
            )
        }
    }
}
