package app.kinetic.workout.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import app.kinetic.workout.domain.calculateBodyHeatScores
import app.kinetic.workout.domain.muscleWeights
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.WorkoutSession
import kinetic.composeapp.generated.resources.Res
import kinetic.composeapp.generated.resources.backbody_shading
import kinetic.composeapp.generated.resources.frontbody_shading
import org.jetbrains.compose.resources.painterResource

@Composable
fun BodyHeatmap(
    session: WorkoutSession,
    modifier: Modifier = Modifier,
    title: String = "Muscles",
) {
    BodyHeatmap(
        heatScores = remember(session) { calculateBodyHeatScores(listOf(session)) },
        modifier = modifier,
        title = title,
    )
}

@Composable
fun CompactBodyHeatmap(
    session: WorkoutSession,
    modifier: Modifier = Modifier,
) {
    val heatScores = remember(session) { calculateBodyHeatScores(listOf(session)) }
    val maxScore = heatScores.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BodyFigure(
            view = BodyHeatmapView.Front,
            heatScores = heatScores,
            maxScore = maxScore,
            showLabel = false,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        BodyFigure(
            view = BodyHeatmapView.Back,
            heatScores = heatScores,
            maxScore = maxScore,
            showLabel = false,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
}

@Composable
fun BodyHeatmap(
    heatScores: Map<MuscleGroup, Double>,
    modifier: Modifier = Modifier,
    title: String = "Muscles",
) {
    val maxScore = heatScores.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
    val activeGroups = heatScores.count { it.value > 0.0 }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (activeGroups == 1) "1 group" else "$activeGroups groups",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (activeGroups == 0) {
            EmptyBodyHeatmap(modifier = Modifier.fillMaxWidth().height(220.dp))
        } else {
            val figureModifier = Modifier.weight(1f).height(260.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BodyFigure(
                    view = BodyHeatmapView.Front,
                    heatScores = heatScores,
                    maxScore = maxScore,
                    modifier = figureModifier,
                )
                BodyFigure(
                    view = BodyHeatmapView.Back,
                    heatScores = heatScores,
                    maxScore = maxScore,
                    modifier = figureModifier,
                )
            }
        }
    }
}

@Composable
private fun EmptyBodyHeatmap(modifier: Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BodyFigure(
                view = BodyHeatmapView.Front,
                heatScores = emptyMap(),
                maxScore = 1.0,
                modifier = Modifier.weight(1f).height(220.dp),
            )
            BodyFigure(
                view = BodyHeatmapView.Back,
                heatScores = emptyMap(),
                maxScore = 1.0,
                modifier = Modifier.weight(1f).height(220.dp),
            )
        }
        Text(
            text = "Log sets to light up targeted muscles",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun ExerciseMuscleMap(primary: MuscleGroup?, secondary: Set<MuscleGroup>, modifier: Modifier = Modifier) {
    val weights = remember(primary, secondary) { muscleWeights(primary, secondary) }
    Row(modifier, horizontalArrangement = Arrangement.Center) {
        BodyHeatmapView.entries.forEach { view ->
            BodyFigure(view, weights, maxScore = 1.0, showLabel = false, directOpacity = true,
                modifier = Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
internal fun BodyFigure(
    view: BodyHeatmapView,
    heatScores: Map<MuscleGroup, Double>,
    maxScore: Double,
    showLabel: Boolean = true,
    directOpacity: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val baseTint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    val heatColor = MaterialTheme.colorScheme.primary
    val body = if (view == BodyHeatmapView.Front) renderedFrontBody else renderedBackBody
    val shading = painterResource(if (view == BodyHeatmapView.Front) Res.drawable.frontbody_shading else Res.drawable.backbody_shading)

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawInBodySvgViewport {
                drawPath(body.silhouette, baseTint)
                clipPath(body.silhouette) {
                    drawBodyHeat(body.regions, heatScores, maxScore, heatColor, directOpacity)
                    drawBodyShading(shading)
                }
            }
        }
        if (showLabel) {
            Text(
                text = if (view == BodyHeatmapView.Front) "Front" else "Back",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

internal enum class BodyHeatmapView { Front, Back }

internal fun bodySvgRegions(view: BodyHeatmapView): List<BodySvgPathData> =
    if (view == BodyHeatmapView.Front) frontBodySvgPaths else backBodySvgPaths

private data class RenderedBodySvg(
    val silhouette: Path,
    val regions: Map<MuscleGroup, Path>,
)

private val renderedFrontBody by lazy { renderBodySvg(BodyHeatmapView.Front) }
private val renderedBackBody by lazy { renderBodySvg(BodyHeatmapView.Back) }

@Suppress("MagicNumber") // Matrix translation column.
private fun renderBodySvg(view: BodyHeatmapView): RenderedBodySvg {
    val silhouette = if (view == BodyHeatmapView.Front) frontBodySvgSilhouette else backBodySvgSilhouette
    val regions = bodySvgRegions(view).filter { it.muscleGroup != null }.groupBy { it.muscleGroup!! }
        .mapValues { (_, regions) ->
            regions.map { region ->
                PathParser().parsePathString(region.pathData).toPath().apply {
                    if (region.mirrored) {
                        transform(Matrix().apply {
                            scale(-1f, 1f)
                            this[3, 0] = BODY_SVG_WIDTH
                        })
                    }
                }
            }.reduce { combined, path -> Path.combine(PathOperation.Union, combined, path) }
        }
    return RenderedBodySvg(PathParser().parsePathString(silhouette).toPath(), regions)
}

private fun DrawScope.drawInBodySvgViewport(block: DrawScope.() -> Unit) {
    val svgScale = minOf(size.width / BODY_SVG_WIDTH, size.height / BODY_SVG_HEIGHT)
    val left = (size.width - BODY_SVG_WIDTH * svgScale) / 2f
    val top = (size.height - BODY_SVG_HEIGHT * svgScale) / 2f

    translate(left = left, top = top) {
        scale(scale = svgScale, pivot = Offset.Zero) {
            block()
        }
    }
}

// The SVG encodes depth as black opacity. Lift only the light-facing contours
// (low opacity), fading to zero by the midtones so heat colours stay distinct.
@Suppress("MagicNumber") // RGBA matrix coefficients and offsets in 0–255 units.
private val bodyHighlights = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0f, 0f, 0f, 0f, 255f,
            0f, 0f, 0f, 0f, 255f,
            0f, 0f, 0f, 0f, 255f,
            0f, 0f, 0f, -0.65f, 56f,
        ),
    ),
)

private fun DrawScope.drawBodyShading(shading: Painter) {
    val viewport = Size(BODY_SVG_WIDTH, BODY_SVG_HEIGHT)
    with(shading) {
        draw(size = viewport, colorFilter = bodyHighlights)
        draw(size = viewport, alpha = 0.90f)
    }
}

private fun DrawScope.drawBodyHeat(
    regions: Map<MuscleGroup, Path>,
    scores: Map<MuscleGroup, Double>,
    maxScore: Double,
    heatColor: Color,
    directOpacity: Boolean,
) {
    regions.forEach { (group, path) ->
        val score = scores[group] ?: return@forEach
        if (score <= 0.0) return@forEach

        val intensity = (score / maxScore).coerceIn(0.0, 1.0).toFloat()
        val fill = heatColor.copy(alpha = if (directOpacity) intensity else 0.20f + (0.60f * intensity))
        drawPath(path, fill)
    }
}
