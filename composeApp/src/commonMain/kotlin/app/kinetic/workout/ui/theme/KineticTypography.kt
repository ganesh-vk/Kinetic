@file:Suppress("MagicNumber") // Deliberate type scale in scalable pixels.

package app.kinetic.workout.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kinetic.composeapp.generated.resources.Res
import kinetic.composeapp.generated.resources.ibm_plex_sans_medium
import kinetic.composeapp.generated.resources.ibm_plex_sans_regular
import kinetic.composeapp.generated.resources.ibm_plex_sans_semibold
import org.jetbrains.compose.resources.Font

@Composable
internal fun kineticTypography(): Typography {
    val regular = Font(Res.font.ibm_plex_sans_regular, weight = FontWeight.Normal)
    val medium = Font(Res.font.ibm_plex_sans_medium, weight = FontWeight.Medium)
    val semibold = Font(Res.font.ibm_plex_sans_semibold, weight = FontWeight.SemiBold)
    val family = remember(regular, medium, semibold) { FontFamily(regular, medium, semibold) }
    return remember(family) { createKineticTypography(family) }
}

// The default also makes the scale usable without a resource-loading composition.
// Unsupported glyphs retain platform fallback; do not override the user's font scale.
internal fun createKineticTypography(family: FontFamily = FontFamily.SansSerif): Typography {
    fun style(size: Int, lineHeight: Int, weight: FontWeight = FontWeight.Normal, tracking: Float = 0f) = TextStyle(
        fontFamily = family,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = lineHeight.sp,
        letterSpacing = tracking.sp,
    )

    return Typography(
        displayLarge = style(48, 56, tracking = -0.5f),
        displayMedium = style(40, 48, tracking = -0.5f),
        displaySmall = style(32, 40, FontWeight.Medium, -0.25f),
        headlineLarge = style(28, 36, FontWeight.Medium, -0.25f),
        headlineMedium = style(24, 32, FontWeight.Medium, -0.25f),
        headlineSmall = style(22, 30, FontWeight.Medium),
        titleLarge = style(20, 28, FontWeight.SemiBold),
        titleMedium = style(16, 24, FontWeight.SemiBold),
        titleSmall = style(14, 20, FontWeight.Medium),
        bodyLarge = style(16, 24),
        bodyMedium = style(14, 22),
        bodySmall = style(12, 18),
        labelLarge = style(14, 20, FontWeight.Medium),
        labelMedium = style(12, 16, FontWeight.Medium),
        labelSmall = style(11, 16, FontWeight.Medium),
    )
}
