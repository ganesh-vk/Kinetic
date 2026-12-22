package app.kinetic.workout.ui.screens.assistant.visual

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import app.kinetic.workout.assistant.visual.ColorRole
import app.kinetic.workout.assistant.visual.DRAWING_WIDTH
import app.kinetic.workout.assistant.visual.DrawnShape
import app.kinetic.workout.assistant.visual.ShapeKind
import app.kinetic.workout.assistant.visual.VisualBlock
import app.kinetic.workout.ui.theme.PaletteSlot
import app.kinetic.workout.ui.theme.paletteColor
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private const val MAX_DRAWING_DP = 560
private const val MAX_TEXT_SCALE = 1.3f
private const val ARROW_HEAD_ANGLE = 0.45f
private const val MIN_ARROW_HEAD = 8f
private const val ARROW_HEAD_WIDTHS = 4f
private const val CORNER = 2f
private const val DASH = 6f
private const val DASH_GAP = 4f
private const val RADIUS = 2
private const val START_ANGLE = 3
private const val SWEEP_ANGLE = 4
private const val HEIGHT = 3

/**
 * Shapes on a canvas [DRAWING_WIDTH] units wide, scaled to the space available. Paths are built once; text is
 * laid out again only when the size changes.
 */
@Composable
internal fun DrawingBlock(block: VisualBlock.Drawing) {
    val colors = drawingColors()
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val textStyle = MaterialTheme.typography.labelMedium
    val density = LocalDensity.current
    val paths = remember(block) { block.shapes.map(::shapePath) }
    // The label describes the drawing for screen readers; on screen the card title already names it.
    Spacer(
        Modifier.widthIn(max = MAX_DRAWING_DP.dp).fillMaxWidth().aspectRatio(DRAWING_WIDTH / block.height).clipToBounds()
            .described(block.label)
            .drawWithCache {
                val unit = size.width / DRAWING_WIDTH
                // Follow the user's text size, but only as far as a fixed drawing has room for.
                val textScale = unit * density.fontScale.coerceAtMost(MAX_TEXT_SCALE)
                val texts = block.shapes.map { shape -> shape.text?.let { layoutText(measurer, textStyle, it, shape.textSize * textScale) } }
                onDrawBehind {
                    block.shapes.forEachIndexed { index, shape ->
                        val text = texts[index]
                        val path = paths[index]
                        if (text != null) drawLabel(shape, text, unit, colors) else if (path != null) drawShape(shape, path, unit, colors)
                    }
                }
            },
    )
}

@Composable
private fun drawingColors(): Map<ColorRole, Color> {
    val scheme = MaterialTheme.colorScheme
    val success = paletteColor(PaletteSlot.Green)
    val warning = paletteColor(PaletteSlot.Yellow)
    return remember(scheme, success, warning) {
        ColorRole.entries.associateWith { role ->
            when (role) {
                ColorRole.Primary -> scheme.primary
                ColorRole.Secondary -> scheme.secondary
                ColorRole.Tertiary -> scheme.tertiary
                ColorRole.Text -> scheme.onSurface
                ColorRole.Muted -> scheme.onSurfaceVariant
                ColorRole.Surface -> scheme.surfaceContainerHighest
                ColorRole.Success -> success
                ColorRole.Warning -> warning
                ColorRole.Error -> scheme.error
            }
        }
    }
}

private fun CacheDrawScope.layoutText(measurer: TextMeasurer, style: TextStyle, text: String, sizePx: Float): TextLayoutResult =
    measurer.measure(
        text = text,
        style = style.copy(fontSize = sizePx.toSp(), lineHeight = (sizePx * LINE_HEIGHT).toSp(), textAlign = TextAlign.Center),
        constraints = Constraints(maxWidth = size.width.toInt().coerceAtLeast(1)),
    )

private const val LINE_HEIGHT = 1.25f

/** Text is centred on its point and nudged inside the canvas. */
private fun DrawScope.drawLabel(shape: DrawnShape, text: TextLayoutResult, unit: Float, colors: Map<ColorRole, Color>) {
    val (x, y) = shape.at
    val left = (x * unit - text.size.width / 2f).coerceIn(0f, (size.width - text.size.width).coerceAtLeast(0f))
    val top = (y * unit - text.size.height / 2f).coerceIn(0f, (size.height - text.size.height).coerceAtLeast(0f))
    drawText(text, colors.getValue(shape.fill ?: shape.stroke ?: ColorRole.Text), Offset(left, top), shape.opacity)
}

private fun DrawScope.drawShape(shape: DrawnShape, path: Path, unit: Float, colors: Map<ColorRole, Color>) {
    scale(unit, Offset.Zero) {
        val open = shape.kind == ShapeKind.Line || shape.kind == ShapeKind.Arrow
        shape.fill?.takeIf { shape.kind != ShapeKind.Arrow }?.let { drawPath(path, colors.getValue(it), shape.opacity, Fill) }
        val stroke = shape.stroke ?: ColorRole.Text.takeIf { shape.fill == null || open }
        if (stroke != null && shape.lineWidth > 0f) {
            val dash = if (shape.dashed) PathEffect.dashPathEffect(floatArrayOf(DASH, DASH_GAP)) else null
            drawPath(
                path,
                colors.getValue(stroke),
                shape.opacity,
                Stroke(shape.lineWidth, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash),
            )
        }
    }
}

/** Geometry in drawing units, or null for text and for path data the platform parser refuses. */
private fun shapePath(shape: DrawnShape): Path? {
    val at = shape.at
    return when (shape.kind) {
        ShapeKind.Text -> null
        ShapeKind.Path -> try {
            shape.path?.let { PathParser().parsePathString(it).toPath() }
        } catch (ignored: IllegalArgumentException) {
            null
        }
        ShapeKind.Line -> linePath(at)
        ShapeKind.Arrow -> linePath(at).apply { addArrowHead(at, shape.lineWidth) }
        ShapeKind.Rect -> Path().apply {
            val rect = Rect(at[0], at[1], at[0] + at[2], at[1] + at[HEIGHT])
            addRoundRect(androidx.compose.ui.geometry.RoundRect(rect, CORNER, CORNER))
        }
        ShapeKind.Circle -> Path().apply { addOval(Rect(Offset(at[0], at[1]), at[RADIUS])) }
        ShapeKind.Arc -> Path().apply { addArc(Rect(Offset(at[0], at[1]), at[RADIUS]), at[START_ANGLE], at[SWEEP_ANGLE]) }
    }
}

private fun linePath(at: List<Float>): Path = Path().apply {
    at.chunked(2).forEachIndexed { index, (x, y) -> if (index == 0) moveTo(x, y) else lineTo(x, y) }
}

private fun Path.addArrowHead(at: List<Float>, lineWidth: Float) {
    val (tip, tail) = at.chunked(2).takeLast(2).reversed()
    val angle = atan2(tip[1] - tail[1], tip[0] - tail[0])
    val length = maxOf(MIN_ARROW_HEAD, lineWidth * ARROW_HEAD_WIDTHS)
    listOf(-ARROW_HEAD_ANGLE, ARROW_HEAD_ANGLE).forEach { spread ->
        val back = angle + PI.toFloat() + spread
        moveTo(tip[0], tip[1])
        lineTo(tip[0] + length * cos(back), tip[1] + length * sin(back))
    }
}
