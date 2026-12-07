package ro.denis.scanner.ui.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.denis.scanner.ui.theme.ScannerColors
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class GlassContrastTest {

    @Test
    fun `all glass surface levels maintain at least 4_5 to 1 WCAG contrast over pure white backdrop`() {
        val pureWhite = Color.White
        val surfaces = listOf(
            "Floating" to compositeBaseAndSheen(
                backdrop = pureWhite,
                base = ScannerColors.GlassBaseEnd.copy(alpha = GlassLevel.Floating.baseAlpha),
                sheen = Color.White.copy(alpha = GlassLevel.Floating.sheenAlpha),
            ),
            "Sheet" to compositeBaseAndSheen(
                backdrop = pureWhite,
                base = ScannerColors.GlassBaseEnd.copy(alpha = GlassLevel.Sheet.baseAlpha),
                sheen = Color.White.copy(alpha = GlassLevel.Sheet.sheenAlpha),
            ),
            "Dialog" to compositeBaseAndSheen(
                backdrop = pureWhite,
                base = ScannerColors.GlassBaseEnd.copy(alpha = GlassLevel.Dialog.baseAlpha),
                sheen = Color.White.copy(alpha = GlassLevel.Dialog.sheenAlpha),
            ),
            "TextField" to compositeBaseAndSheen(
                backdrop = pureWhite,
                base = ScannerColors.GlassBaseEnd.copy(alpha = GlassLevel.Dialog.baseAlpha),
                sheen = ScannerColors.GlassTextFieldFill,
            ),
        )

        for ((name, background) in surfaces) {
            val primaryOnGlass = compositeOver(ScannerColors.OnSurface, background)
            val secondaryOnGlass = compositeOver(ScannerColors.OnSurfaceVariant, background)

            val primaryRatio = contrastRatio(primaryOnGlass, background)
            val secondaryRatio = contrastRatio(secondaryOnGlass, background)

            assertTrue(
                "$name primary contrast was $primaryRatio (< 4.5:1)",
                primaryRatio >= 4.5,
            )
            assertTrue(
                "$name secondary contrast was $secondaryRatio (< 4.5:1)",
                secondaryRatio >= 4.5,
            )
        }
    }

    private fun compositeBaseAndSheen(
        backdrop: Color,
        base: Color,
        sheen: Color,
    ): Color {
        val afterBase = compositeOver(base, backdrop)
        return compositeOver(sheen, afterBase)
    }

    private fun compositeOver(
        foreground: Color,
        background: Color,
    ): Color {
        val a = foreground.alpha
        val invA = 1f - a
        return Color(
            red = foreground.red * a + background.red * invA,
            green = foreground.green * a + background.green * invA,
            blue = foreground.blue * a + background.blue * invA,
            alpha = 1f,
        )
    }

    private fun contrastRatio(a: Color, b: Color): Double {
        val l1 = relativeLuminance(a)
        val l2 = relativeLuminance(b)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun linear(c: Float): Double = if (c <= 0.03928f) {
            c / 12.92
        } else {
            ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linear(color.red) +
            0.7152 * linear(color.green) +
            0.0722 * linear(color.blue)
    }
}
