package app.kinetic.workout.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnitType
import app.kinetic.workout.ui.theme.createKineticTypography
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KineticTypographyTest {
    @Test
    fun everyMaterialRoleUsesTheProvidedFamilyAndScalableLegibleType() {
        val typography = createKineticTypography(FontFamily.Serif)
        val roles = listOf(
            typography.displayLarge, typography.displayMedium, typography.displaySmall,
            typography.headlineLarge, typography.headlineMedium, typography.headlineSmall,
            typography.titleLarge, typography.titleMedium, typography.titleSmall,
            typography.bodyLarge, typography.bodyMedium, typography.bodySmall,
            typography.labelLarge, typography.labelMedium, typography.labelSmall,
        )
        roles.forEach { style ->
            assertEquals(FontFamily.Serif, style.fontFamily)
            assertEquals(TextUnitType.Sp, style.fontSize.type)
            assertEquals(TextUnitType.Sp, style.lineHeight.type)
            assertEquals(TextUnitType.Sp, style.letterSpacing.type)
            assertTrue(style.fontSize.value >= 11f)
            assertTrue(style.lineHeight.value > style.fontSize.value)
            assertTrue(requireNotNull(style.fontWeight).weight <= FontWeight.SemiBold.weight)
        }
    }
}
