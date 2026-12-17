@file:Suppress("MagicNumber") // Fixture dimensions and pixel tolerances.

package app.kinetic.workout.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import app.kinetic.workout.core.theme.ThemePresets
import app.kinetic.workout.core.theme.PaletteTheme
import app.kinetic.workout.data.exercise.BuiltInExerciseDatabase
import app.kinetic.workout.domain.calculateBodyHeatScores
import app.kinetic.workout.domain.model.Exercise
import app.kinetic.workout.domain.model.ExerciseInSession
import app.kinetic.workout.domain.model.MuscleGroup
import app.kinetic.workout.domain.model.RecordedSet
import app.kinetic.workout.domain.model.SetType
import app.kinetic.workout.domain.model.WorkoutSession
import app.kinetic.workout.ui.components.ExerciseMuscleMap
import app.kinetic.workout.ui.components.BodyFigure
import app.kinetic.workout.ui.components.BodyHeatmap
import app.kinetic.workout.ui.components.BodyHeatmapView
import app.kinetic.workout.ui.components.CompactBodyHeatmap
import app.kinetic.workout.ui.components.bodySvgRegions
import app.kinetic.workout.ui.theme.KineticTheme
import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.abs

class BodyHeatmapRenderingTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun exercisePreviewUsesHalfIntensityForSecondaryEvenWithoutAPrimary() {
        var primary by mutableStateOf<MuscleGroup?>(null)
        var secondary by mutableStateOf(emptySet<MuscleGroup>())
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                ExerciseMuscleMap(primary, secondary, Modifier.requiredWidth(240.dp).height(180.dp)
                    .background(MaterialTheme.colorScheme.surface).testTag("preview"))
            }
        }
        val neutral = capture("preview", "preview-neutral").toPixelMap()
        composeRule.runOnIdle { secondary = setOf(MuscleGroup.CHEST) }
        val half = capture("preview", "preview-secondary").toPixelMap()
        composeRule.runOnIdle { primary = MuscleGroup.CHEST }
        val full = capture("preview", "preview-primary").toPixelMap()
        var total = 0f
        var partial = 0f
        for (y in 0 until full.height) for (x in 0 until full.width / 2) {
            val delta = abs(full[x, y].red - neutral[x, y].red)
            if (delta > 0.05f) {
                total += delta
                partial += abs(half[x, y].red - neutral[x, y].red)
            }
        }
        assertTrue(total > 1f)
        assertEquals(0.5f, partial / total, 0.05f)
    }

    @Test
    fun isolatedMusclesRenderBilaterallyInDarkTheme() = auditIsolatedMuscles("Catppuccin Mocha", "dark")

    @Test
    fun isolatedMusclesRenderBilaterallyInLightTheme() = auditIsolatedMuscles("Catppuccin Latte", "light")

    @Test
    fun isolatedMusclesRenderBilaterallyInAmoledTheme() = auditIsolatedMuscles("AMOLED Pure Black", "amoled")

    @Test
    fun builtInChinUpsRenderLatsAndUpperBackButKeepLumbarNeutral() {
        var scores by mutableStateOf<Map<MuscleGroup, Double>>(emptyMap())
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                BodyFigure(BodyHeatmapView.Back, scores, 1.0, showLabel = false,
                    modifier = Modifier.requiredWidth(180.dp).height(260.dp)
                        .background(MaterialTheme.colorScheme.surface).testTag("chin-up-back"))
            }
        }
        val neutral = capture("chin-up-back", "chin-up-neutral")
        val chinUp = BuiltInExerciseDatabase.exercises.single { it.id == "builtin-chin-ups" }
        composeRule.runOnIdle {
            scores = calculateBodyHeatScores(listOf(WorkoutSession(
                sessionId = "chin-up", name = "Chin Up", startedAt = Instant.fromEpochMilliseconds(0),
                exercises = listOf(ExerciseInSession(exercise = chinUp, order = 0,
                    sets = listOf(RecordedSet(id = 1, reps = 8, weightKg = 70.0)))),
            )))
        }
        val heated = capture("chin-up-back", "chin-up-logged")
        val before = neutral.toPixelMap()
        val after = heated.toPixelMap()
        val scale = minOf(heated.width / 1086f, heated.height / 1448f)
        val left = (heated.width - 1086f * scale) / 2f
        val top = (heated.height - 1448f * scale) / 2f
        fun difference(svgX: Float, svgY: Float): Float {
            val x = (left + svgX * scale).toInt()
            val y = (top + svgY * scale).toInt()
            return abs(before[x, y].red - after[x, y].red) + abs(before[x, y].green - after[x, y].green) +
                abs(before[x, y].blue - after[x, y].blue)
        }
        for (x in listOf(510f, 576f)) assertTrue("Upper back must light", difference(x, 360f) > 0.05f)
        for (x in listOf(510f, 576f)) assertEquals("Upper traps must stay neutral", 0f, difference(x, 250f), 0.01f)
        for (x in listOf(440f, 646f)) assertTrue("Lats must light", difference(x, 470f) > 0.05f)
        for (x in listOf(510f, 576f)) assertEquals("Lumbar must stay neutral", 0f, difference(x, 600f), 0.01f)
    }

    @Test
    fun loggedSetsUpdateDetailedAndCompactHeatmapsWithoutLightingWarmups() {
        var session by mutableStateOf(benchSession(emptyList()))
        composeRule.setContent {
            KineticTheme(ThemePresets.default) {
                Column(Modifier.requiredWidth(320.dp).background(MaterialTheme.colorScheme.surface)) {
                    BodyHeatmap(session = session)
                    CompactBodyHeatmap(session, Modifier.requiredWidth(76.dp).height(96.dp).testTag("compact"))
                    CompactBodyHeatmap(session, Modifier.requiredWidth(72.dp).height(48.dp).testTag("collapsed"))
                }
            }
        }
        val empty = capture("compact", "compact-empty")
        composeRule.runOnIdle {
            session = benchSession(listOf(RecordedSet(id = 1, reps = 10, weightKg = 20.0, setType = SetType.Warmup)))
        }
        val warmup = capture("compact", "compact-warmup")
        assertEquals(0, changedPixels(empty, warmup, 0, empty.width))
        composeRule.runOnIdle {
            session = session.copy(exercises = session.exercises.map {
                it.copy(sets = it.sets + RecordedSet(id = 2, reps = 8, weightKg = 60.0))
            })
        }
        val logged = capture("compact", "compact-logged-bench")
        assertTrue(changedPixels(empty, logged, 0, logged.width) > 10)
        capture("collapsed", "collapsed-logged-bench")
    }

    private fun auditIsolatedMuscles(themeName: String, prefix: String) {
        var scores by mutableStateOf<Map<MuscleGroup, Double>>(emptyMap())
        composeRule.setContent {
            KineticTheme(PaletteTheme.parse(ThemePresets.sources.getValue(themeName)).getOrThrow()) {
                Row(Modifier.requiredWidth(320.dp).height(260.dp).background(MaterialTheme.colorScheme.surface).testTag("figures")) {
                    BodyHeatmapView.entries.forEach { view ->
                        BodyFigure(view, scores, 1.0, showLabel = false, modifier = Modifier.weight(1f).height(260.dp))
                    }
                }
            }
        }
        val neutral = capture("figures", "$prefix-neutral")
        for (muscle in MuscleGroup.entries.filter { it != MuscleGroup.FULL_BODY }) {
            composeRule.runOnIdle { scores = mapOf(muscle to 1.0) }
            val heated = capture("figures", "$prefix-${muscle.name.lowercase()}")
            BodyHeatmapView.entries.forEachIndexed { index, view ->
                val start = index * heated.width / 2
                val middle = start + heated.width / 4
                val end = (index + 1) * heated.width / 2
                val left = changedPixels(neutral, heated, start, middle)
                val right = changedPixels(neutral, heated, middle, end)
                if (bodySvgRegions(view).any { it.muscleGroup == muscle }) {
                    assertTrue("$themeName $view $muscle: missing left highlight", left > 10)
                    assertTrue("$themeName $view $muscle: missing right highlight", right > 10)
                    assertTrue("$themeName $view $muscle: asymmetric highlight", abs(left - right) < (left + right) / 5)
                } else {
                    assertEquals("$themeName $view $muscle: unrelated region changed", 0, left + right)
                }
            }
        }
    }

    private fun capture(tag: String, name: String): ImageBitmap {
        composeRule.waitForIdle()
        val image = composeRule.onNodeWithTag(tag).captureToImage()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.getExternalFilesDir(null), "body-artwork").apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        return image
    }

    private fun changedPixels(before: ImageBitmap, after: ImageBitmap, start: Int, end: Int): Int {
        val a = before.toPixelMap()
        val b = after.toPixelMap()
        var changed = 0
        for (y in 0 until after.height) for (x in start until end) {
            if (abs(a[x, y].red - b[x, y].red) + abs(a[x, y].green - b[x, y].green) + abs(a[x, y].blue - b[x, y].blue) > 0.1f) changed++
        }
        return changed
    }

    private fun benchSession(sets: List<RecordedSet>) = WorkoutSession(
        sessionId = "bench", name = "Bench", startedAt = Instant.fromEpochMilliseconds(0),
        exercises = listOf(ExerciseInSession(
            exercise = Exercise("bench", "Bench Press", primaryMuscleGroup = MuscleGroup.CHEST,
                secondaryMuscleGroups = setOf(MuscleGroup.TRICEPS, MuscleGroup.SHOULDERS)),
            order = 1, sets = sets,
        )),
    )
}
