package app.kinetic.workout.ui.screens.assistant

import kotlin.test.Test
import kotlin.test.assertEquals

class AssistantMarkdownMathTest {
    @Test
    fun `common formulas become readable text`() {
        assertEquals("1RM = w × (1 + r/30)", latexToText("""1RM = w \times (1 + r/30)"""))
        assertEquals("(w × r)/30", latexToText("""\frac{w \times r}{30}"""))
        assertEquals("(total volume)/sets", latexToText("""\dfrac{\text{total volume}}{\text{sets}}"""))
        assertEquals("√x + ³√(a+b)", latexToText("""\sqrt{x} + \sqrt[3]{a+b}"""))
        assertEquals("x² + 10⁻³ + W_max + v₀ + e^(a b)", latexToText("""x^2 + 10^{-3} + W_{max} + v_0 + e^{a b}"""))
        assertEquals("80% ≤ x ≤ 90°", latexToText("""80\% \leq x \le 90^\circ"""))
        assertEquals("a = b\nc = d", latexToText("""\begin{aligned} a &= b \\ c &= d \end{aligned}"""))
        assertEquals("(1 + r/30)", latexToText("""\left(1 + \frac{r}{30}\right)"""))
    }

    @Test
    fun `unknown and broken input stays legible`() {
        assertEquals("""\weird{x} + 1""", latexToText("""\weird{x} + 1"""))
        assertEquals("w", latexToText("""\frac{w"""))
        assertEquals("}", latexToText("}"))
        assertEquals("", latexToText(""))
        latexToText("{".repeat(5_000))
        latexToText("""\frac""".repeat(2_000))
    }

    @Test
    fun `maths is found by its delimiters`() {
        assertEquals("So w × r now", replaceMath("""So \(w \times r\) now"""))
        assertEquals("a/b", replaceMath("""$$\frac{a}{b}$$"""))
        assertEquals("- x:\n  a ≈ b", replaceMath("- x:\n  \\[\n  a \\approx b\n  \\]"))
        assertEquals("Let w be load and x² too", replaceMath("Let \$w\$ be load and \$x^2\$ too"))
    }

    @Test
    fun `converted maths cannot turn into markdown`() {
        assertEquals("""a \* b \* c""", replaceMath("""\(a * b * c\)"""))
        assertEquals("""\-5 + x""", replaceMath("""$$-5 + x$$"""))
    }

    @Test
    fun `prices code and escapes are left alone`() {
        listOf(
            "It costs \$20 and \$30.",
            "\$20-\$30 a month, or 5\$",
            "US\$20 vs US\$30_000",
            "Escaped \\\$x^2\\\$ here",
            "Code `\$x^2\$` and ``\\(a\\)``",
            "```\n\$\$x^2\$\$\n\\(a\\)\n```",
            "~~~\n\\[a = b\\]\n~~~",
            "\\[optional extra\\]",
            "Unclosed \\(a = b",
            "Rated \$\$ and \$\$ places",
        ).forEach { assertEquals(it, replaceMath(it)) }
    }

    @Test
    fun `unfinished maths is converted while streaming`() {
        assertEquals("So w × ", replaceMath("""So \(w \times \fr""", streaming = true).let { if (it.endsWith(' ')) it else "$it " })
        assertEquals("a/b", replaceMath("""$$\frac{a}{b}$""", streaming = true))
        assertEquals("Costs \$20", replaceMath("Costs \$20", streaming = true))
    }
}
