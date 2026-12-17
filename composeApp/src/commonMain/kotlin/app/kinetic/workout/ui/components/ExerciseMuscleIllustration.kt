@file:Suppress("MagicNumber")

package app.kinetic.workout.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.model.MuscleGroup

@Composable
fun ExerciseMuscleIllustration(
    muscleGroup: MuscleGroup?,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
) {
    val base = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
    val highlight = MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = this.size.minDimension * 0.07f
            val centerX = this.size.width / 2f
            drawCircle(base, radius = this.size.minDimension * 0.08f, center = Offset(centerX, this.size.height * 0.18f))
            drawLine(base, Offset(centerX, this.size.height * 0.27f), Offset(centerX, this.size.height * 0.64f), stroke, StrokeCap.Round)
            drawLine(base, Offset(centerX, this.size.height * 0.34f), Offset(this.size.width * 0.24f, this.size.height * 0.54f), stroke, StrokeCap.Round)
            drawLine(base, Offset(centerX, this.size.height * 0.34f), Offset(this.size.width * 0.76f, this.size.height * 0.54f), stroke, StrokeCap.Round)
            drawLine(base, Offset(centerX, this.size.height * 0.62f), Offset(this.size.width * 0.34f, this.size.height * 0.88f), stroke, StrokeCap.Round)
            drawLine(base, Offset(centerX, this.size.height * 0.62f), Offset(this.size.width * 0.66f, this.size.height * 0.88f), stroke, StrokeCap.Round)
            drawMuscleHighlight(muscleGroup, highlight)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMuscleHighlight(
    muscleGroup: MuscleGroup?,
    color: Color,
) {
    val width = size.width
    val height = size.height
    fun oval(left: Float, top: Float, right: Float, bottom: Float) {
        drawOval(color, topLeft = Offset(width * left, height * top), size = Size(width * (right - left), height * (bottom - top)))
    }
    fun spot(x: Float, y: Float, radius: Float = 0.07f) {
        drawCircle(color, radius = size.minDimension * radius, center = Offset(width * x, height * y))
    }
    when (muscleGroup) {
        MuscleGroup.CHEST, MuscleGroup.BACK -> oval(0.37f, 0.3f, 0.63f, 0.45f)
        MuscleGroup.LATS -> oval(0.36f, 0.36f, 0.64f, 0.52f)
        MuscleGroup.SHOULDERS -> { spot(0.37f, 0.33f); spot(0.63f, 0.33f) }
        MuscleGroup.BICEPS, MuscleGroup.TRICEPS -> { spot(0.32f, 0.44f); spot(0.68f, 0.44f) }
        MuscleGroup.FOREARMS -> { spot(0.25f, 0.54f, 0.055f); spot(0.75f, 0.54f, 0.055f) }
        MuscleGroup.ABS, MuscleGroup.OBLIQUES -> oval(0.4f, 0.44f, 0.6f, 0.63f)
        MuscleGroup.LOWER_BACK -> oval(0.4f, 0.52f, 0.6f, 0.64f)
        MuscleGroup.GLUTES -> oval(0.39f, 0.59f, 0.61f, 0.7f)
        MuscleGroup.QUADS, MuscleGroup.HAMSTRINGS -> { oval(0.31f, 0.65f, 0.45f, 0.81f); oval(0.55f, 0.65f, 0.69f, 0.81f) }
        MuscleGroup.CALVES -> { spot(0.32f, 0.84f, 0.055f); spot(0.68f, 0.84f, 0.055f) }
        MuscleGroup.ADDUCTORS -> { oval(0.42f, 0.69f, 0.49f, 0.81f); oval(0.51f, 0.69f, 0.58f, 0.81f) }
        MuscleGroup.HIP_FLEXORS -> { spot(0.41f, 0.66f, 0.055f); spot(0.59f, 0.66f, 0.055f) }
        MuscleGroup.TIBIALIS_ANTERIOR -> { oval(0.29f, 0.81f, 0.35f, 0.9f); oval(0.65f, 0.81f, 0.71f, 0.9f) }
        MuscleGroup.TRAPS -> oval(0.4f, 0.25f, 0.6f, 0.35f)
        MuscleGroup.FULL_BODY -> drawRect(color.copy(alpha = 0.28f), topLeft = Offset.Zero, size = size)
        null -> Unit
    }
}
