package app.kinetic.workout.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.kinetic.workout.presentation.workout.TimerMode
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Close
import com.composables.icons.materialsymbols.outlined.Keyboard_arrow_down
import com.composables.icons.materialsymbols.outlinedfilled.Pause
import com.composables.icons.materialsymbols.outlinedfilled.Play_arrow

private const val SECONDS_PER_MINUTE = 60
private const val FULL_CIRCLE_DEGREES = 360f
private const val TWELVE_O_CLOCK_DEGREES = -90f

/**
 * Running rest timer or stopwatch: a floating capsule with a progress ring around pause/resume.
 * Tapping the time expands it to a large ring.
 */
@Composable
fun TimerBottomBar(
    mode: TimerMode,
    remainingSeconds: Int,
    totalSeconds: Int,
    isPaused: Boolean,
    onAddTime: (Int) -> Unit,
    onPauseResume: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = if (mode == TimerMode.TIMER) {
        if (totalSeconds > 0) (remainingSeconds.coerceIn(0, totalSeconds).toFloat() / totalSeconds).coerceIn(0f, 1f) else 0f
    } else {
        // The stopwatch ring sweeps once a minute like a second hand.
        (remainingSeconds.coerceAtLeast(0) % SECONDS_PER_MINUTE) / SECONDS_PER_MINUTE.toFloat()
    }
    // Ticks are one second apart; a matching linear tween drains the ring smoothly.
    val animatedProgressState = animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = if (mode == TimerMode.TIMER) 1_000 else 0, easing = LinearEasing),
    )
    var expanded by rememberSaveable { mutableStateOf(false) }
    val time = formatTime(remainingSeconds.coerceAtLeast(0))
    val timeColor = if (isPaused) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("timer-bottom-bar")
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
        ) {
            if (expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth().animateContentSize().padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TimerIconButton(
                            tag = "timer-collapse",
                            contentDescription = "Collapse timer",
                            onClick = { expanded = false },
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            imageVector = MaterialSymbols.Outlined.Keyboard_arrow_down,
                        )
                        CancelButton(onSkip)
                    }
                    Box(
                        modifier = Modifier
                            .size(184.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = "Collapse timer") { expanded = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        ProgressRing(
                            progressProvider = { animatedProgressState.value },
                            isPaused = isPaused,
                            strokeWidth = 8.dp,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Text(
                            text = time,
                            modifier = Modifier.testTag("timer-countdown"),
                            style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum", fontSize = 44.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = timeColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        if (mode == TimerMode.TIMER) AdjustButton(-15, onAddTime)
                        PauseResumeButton(isPaused, onPauseResume, size = 64.dp)
                        if (mode == TimerMode.TIMER) AdjustButton(15, onAddTime)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().animateContentSize().height(64.dp).padding(start = 8.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        ProgressRing(
                            progressProvider = { animatedProgressState.value },
                            isPaused = isPaused,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(44.dp),
                        )
                        PauseResumeButton(isPaused, onPauseResume, size = 36.dp, tonal = true)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button, onClickLabel = "Expand timer") { expanded = true }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = time,
                            modifier = Modifier.testTag("timer-countdown"),
                            style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.SemiBold,
                            color = timeColor,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (mode == TimerMode.TIMER) {
                        AdjustButton(-15, onAddTime)
                        AdjustButton(15, onAddTime)
                    }
                    CancelButton(onSkip)
                }
            }
        }
    }
}

@Composable
private fun ProgressRing(progressProvider: () -> Float, isPaused: Boolean, strokeWidth: Dp, modifier: Modifier) {
    val accent = MaterialTheme.colorScheme.primary.let { if (isPaused) it.copy(alpha = 0.45f) else it }
    val track = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
    Canvas(modifier = modifier) {
        val progress = progressProvider()
        val stroke = strokeWidth.toPx()
        val inset = stroke / 2
        val arcSize = Size(size.width - stroke, size.height - stroke)
        val topLeft = Offset(inset, inset)
        drawArc(track, 0f, FULL_CIRCLE_DEGREES, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke))
        drawArc(
            accent, TWELVE_O_CLOCK_DEGREES, FULL_CIRCLE_DEGREES * progress, useCenter = false, topLeft = topLeft, size = arcSize,
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
    }
}

@Composable
private fun PauseResumeButton(isPaused: Boolean, onClick: () -> Unit, size: Dp, tonal: Boolean = false) {
    val accent = MaterialTheme.colorScheme.primary
    TimerCircleButton(
        tag = "timer-pause-resume",
        onClick = onClick,
        containerColor = if (tonal) accent.copy(alpha = 0.14f) else accent,
        contentColor = if (tonal) accent else MaterialTheme.colorScheme.onPrimary,
        circleSize = size,
    ) {
        Icon(
            imageVector = if (isPaused) MaterialSymbols.OutlinedFilled.Play_arrow else MaterialSymbols.OutlinedFilled.Pause,
            contentDescription = if (isPaused) "Resume" else "Pause",
            modifier = Modifier.size(if (size > 48.dp) 28.dp else 20.dp),
        )
    }
}

@Composable
private fun CancelButton(onSkip: () -> Unit) {
    TimerIconButton(
        tag = "timer-cancel",
        contentDescription = "Cancel timer",
        onClick = onSkip,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        imageVector = MaterialSymbols.Outlined.Close,
    )
}

@Composable
private fun AdjustButton(seconds: Int, onAddTime: (Int) -> Unit) {
    TimerCircleButton(
        tag = if (seconds < 0) "timer-decrease" else "timer-increase",
        onClick = { onAddTime(seconds) },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Text(
            text = if (seconds < 0) "${seconds}s" else "+${seconds}s",
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun TimerIconButton(
    tag: String,
    contentDescription: String,
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    imageVector: ImageVector,
) {
    TimerCircleButton(
        tag = tag,
        onClick = onClick,
        containerColor = containerColor,
        contentColor = contentColor,
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** A circle centred in a touch target of at least 48 dp. */
@Composable
private fun TimerCircleButton(
    tag: String,
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    circleSize: Dp = 40.dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(maxOf(48.dp, circleSize))
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(circleSize)
                .clip(CircleShape)
                .background(containerColor),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                content()
            }
        }
    }
}

private fun formatTime(seconds: Int): String {
    val mins = seconds / 60
    val secs = seconds % 60
    return "${mins.toString().padStart(2, '0')}:${secs.toString().padStart(2, '0')}"
}
