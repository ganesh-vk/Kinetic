package app.kinetic.workout.ui.screens.assistant

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Check
import com.composables.icons.materialsymbols.outlined.Content_copy
import kotlinx.coroutines.delay

private const val COPIED_MILLIS = 2_000L
private val CODE_PADDING = 12.dp
private val COPY_TARGET = 48.dp
private val COPY_ICON = 18.dp
private val FADE_WIDTH = 28.dp
private val THUMB_HEIGHT = 3.dp

/** A code block: its language, a copy action, and lines that scroll sideways instead of wrapping. */
@Composable
internal fun AssistantMarkdownCode(code: MarkdownNode.Code, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth().background(colors.surfaceContainerHigh, MaterialTheme.shapes.medium)) {
        DisableSelection {
            Row(modifier = Modifier.fillMaxWidth().padding(start = CODE_PADDING), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = code.language.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                CopyCodeButton(code.text)
            }
        }
        val scroll = rememberScrollState()
        Text(
            text = code.text,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
            color = colors.onSurface,
            softWrap = false,
            modifier = Modifier
                .fillMaxWidth()
                .scrollCue(scroll, colors.outline)
                .horizontalScroll(scroll)
                .padding(start = CODE_PADDING, end = CODE_PADDING, bottom = CODE_PADDING),
        )
    }
}

@Composable
private fun CopyCodeButton(text: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    if (copied) {
        LaunchedEffect(Unit) {
            delay(COPIED_MILLIS)
            copied = false
        }
    }
    IconButton(
        onClick = {
            clipboard.setText(AnnotatedString(text))
            copied = true
        },
        modifier = Modifier.size(COPY_TARGET),
    ) {
        Icon(
            if (copied) MaterialSymbols.Outlined.Check else MaterialSymbols.Outlined.Content_copy,
            contentDescription = if (copied) "Copied" else "Copy code",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(COPY_ICON),
        )
    }
}

/**
 * Shows that content scrolls sideways: it fades out at an edge with more behind it, above a thin
 * position bar. Draws nothing when everything fits.
 */
internal fun Modifier.scrollCue(state: ScrollState, thumbColor: Color): Modifier = this
    .graphicsLayer { compositingStrategy = if (state.isScrollable) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
    .drawWithContent {
        drawContent()
        if (state.isScrollable) drawScrollCue(state, thumbColor)
    }

/** The maximum is [Int.MAX_VALUE] until the content has been measured. */
private val ScrollState.isScrollable: Boolean get() = maxValue in 1 until Int.MAX_VALUE

private fun ContentDrawScope.drawScrollCue(state: ScrollState, thumbColor: Color) {
    val fade = FADE_WIDTH.toPx()
    val rtl = layoutDirection == LayoutDirection.Rtl
    val moreOnLeft = if (rtl) state.canScrollForward else state.canScrollBackward
    val moreOnRight = if (rtl) state.canScrollBackward else state.canScrollForward
    if (moreOnLeft) {
        val brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = fade)
        drawRect(brush, size = Size(fade, size.height), blendMode = BlendMode.DstIn)
    }
    if (moreOnRight) {
        val left = size.width - fade
        val brush = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = left, endX = size.width)
        drawRect(brush, topLeft = Offset(left, 0f), size = Size(fade, size.height), blendMode = BlendMode.DstIn)
    }
    val height = THUMB_HEIGHT.toPx()
    val thumb = size.width * size.width / (size.width + state.maxValue)
    val progress = (size.width - thumb) * state.value / state.maxValue
    drawRoundRect(
        color = thumbColor,
        topLeft = Offset(if (rtl) size.width - thumb - progress else progress, size.height - height),
        size = Size(thumb, height),
        cornerRadius = CornerRadius(height / 2),
    )
}
