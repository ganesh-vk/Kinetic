package app.kinetic.workout.ui.screens.assistant

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.annotator.annotatorSettings
import com.mikepenz.markdown.annotator.buildMarkdownAnnotatedString
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes

private val TABLE_COLUMN_MIN_WIDTH = 72.dp
private val TABLE_COLUMN_MAX_WIDTH = 240.dp
private val TABLE_CELL_HORIZONTAL_PADDING = 10.dp
private val TABLE_CELL_VERTICAL_PADDING = 8.dp

/** Cell nodes of each table row, header row first. Separator rows are dropped. */
internal fun tableRows(table: ASTNode): List<List<ASTNode>> =
    table.children
        .filter { it.type == GFMElementTypes.HEADER || it.type == GFMElementTypes.ROW }
        .map { row -> row.children.filter { it.type == GFMTokenTypes.CELL } }

/**
 * GFM table for assistant replies: cells wrap, columns are sized to their content within
 * [TABLE_COLUMN_MIN_WIDTH]..[TABLE_COLUMN_MAX_WIDTH], and a table wider than the screen
 * scrolls horizontally as a whole from the left edge.
 */
@Composable
internal fun AssistantMarkdownTable(model: MarkdownComponentModel) {
    val settings = annotatorSettings()
    val bodyStyle = model.typography.table
    val headerStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
    val rows: List<List<AnnotatedString>> = remember(model.content, model.node, bodyStyle, headerStyle) {
        tableRows(model.node).map { cells ->
            cells.map { cell -> buildAnnotatedString { buildMarkdownAnnotatedString(model.content, cell, settings) } }
        }
    }
    if (rows.isEmpty()) return

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val columnWidths: List<Dp> = remember(rows, density, bodyStyle, headerStyle) {
        val columnCount = rows.maxOf { it.size }
        List(columnCount) { column ->
            val contentWidthPx = rows.withIndex().maxOf { (rowIndex, cells) ->
                val cell = cells.getOrNull(column) ?: return@maxOf 0
                val style = if (rowIndex == 0) headerStyle else bodyStyle
                textMeasurer.measure(text = cell, style = style, softWrap = false, density = density).size.width
            }
            val contentWidth = with(density) { contentWidthPx.toDp() } + TABLE_CELL_HORIZONTAL_PADDING * 2
            contentWidth.coerceIn(TABLE_COLUMN_MIN_WIDTH, TABLE_COLUMN_MAX_WIDTH)
        }
    }
    val tableWidth = columnWidths.fold(0.dp) { total, width -> total + width }
    val headerColor = MaterialTheme.colorScheme.onSurfaceVariant
    val bodyColor = LocalContentColor.current
    val dividerColor = MaterialTheme.colorScheme.outlineVariant

    Box(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Column(modifier = Modifier.width(tableWidth)) {
            rows.forEachIndexed { rowIndex, cells ->
                if (rowIndex > 0) HorizontalDivider(color = dividerColor)
                Row(verticalAlignment = Alignment.Top) {
                    columnWidths.forEachIndexed { column, width ->
                        Text(
                            text = cells.getOrNull(column) ?: AnnotatedString(""),
                            modifier = Modifier
                                .width(width)
                                .padding(horizontal = TABLE_CELL_HORIZONTAL_PADDING, vertical = TABLE_CELL_VERTICAL_PADDING),
                            style = if (rowIndex == 0) headerStyle else bodyStyle,
                            color = if (rowIndex == 0) headerColor else bodyColor,
                        )
                    }
                }
            }
        }
    }
}
