package app.kinetic.workout.ui.screens.assistant

/** Characters that would be read as Markdown if converted maths went back into the source unescaped. */
private const val MARKDOWN_SPECIALS = "\\`*_[]<>#|~&$"
private const val LINE_START_SPECIALS = "-+="
private const val COMPOUND_CHARS = " +-−×·÷/="
private const val MAX_MATH_DEPTH = 40

private val MATH_HINT = Regex("""[\\^_=]""")
private val DISPLAY_MATH_HINT = Regex("""[\\^_=+*/<>]""")
private val STRONG_MATH_HINT = Regex("""\\[a-zA-Z]{2,}|[\^_]\{""")
private val SIMPLE_EXPRESSION = Regex("""[A-Za-z](?: ?[-+*/<>] ?[A-Za-z0-9.]+)*""")
private val PARTIAL_COMMAND = Regex("""\\[a-zA-Z]*$""")
private val SPACES = Regex("""[ \t]+""")

/** Commands that read as an operator or relation and take a space on both sides. */
private val OPERATORS = mapOf(
    "times" to "×", "cdot" to "·", "div" to "÷", "pm" to "±", "mp" to "∓",
    "approx" to "≈", "sim" to "~", "equiv" to "≡", "propto" to "∝",
    "le" to "≤", "leq" to "≤", "leqslant" to "≤", "ge" to "≥", "geq" to "≥", "geqslant" to "≥",
    "ne" to "≠", "neq" to "≠", "lt" to "<", "gt" to ">", "in" to "∈",
    "to" to "→", "rightarrow" to "→", "longrightarrow" to "→", "Rightarrow" to "⇒", "implies" to "⇒", "leftarrow" to "←",
)

private val SYMBOLS = mapOf(
    "infty" to "∞", "sum" to "∑", "prod" to "∏", "int" to "∫", "partial" to "∂", "circ" to "°", "degree" to "°",
    "ldots" to "…", "dots" to "…", "cdots" to "…", "uparrow" to "↑", "downarrow" to "↓",
    "lfloor" to "⌊", "rfloor" to "⌋", "lceil" to "⌈", "rceil" to "⌉", "langle" to "⟨", "rangle" to "⟩",
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ε", "varepsilon" to "ε", "eta" to "η",
    "theta" to "θ", "kappa" to "κ", "lambda" to "λ", "mu" to "μ", "pi" to "π", "rho" to "ρ", "sigma" to "σ", "tau" to "τ",
    "phi" to "φ", "varphi" to "φ", "omega" to "ω", "Delta" to "Δ", "Sigma" to "Σ", "Omega" to "Ω",
    "min" to "min", "max" to "max", "log" to "log", "ln" to "ln", "exp" to "exp", "sin" to "sin", "cos" to "cos", "tan" to "tan",
    "quad" to "  ", "qquad" to "  ", "left" to "", "right" to "", "big" to "", "Big" to "", "bigl" to "", "bigr" to "",
    "displaystyle" to "", "textstyle" to "",
)
private val FRACTIONS = setOf("frac", "dfrac", "tfrac", "cfrac")
private val DELIMITER_SIZES = setOf("left", "right")

/** Commands whose argument is shown as it is. */
private val WRAPPERS = setOf(
    "text", "textbf", "textit", "textrm", "mathrm", "mathbf", "mathit", "mathsf", "operatorname", "mbox",
    "boxed", "overline", "bar", "hat", "vec", "underline",
)

private val SUPERSCRIPTS = "0123456789+-=()nix".zip("⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿⁱˣ").toMap()
private val SUBSCRIPTS = "0123456789+-=()aeinxotmk".zip("₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎ₐₑᵢₙₓₒₜₘₖ").toMap()

/** Converts the LaTeX that models commonly write into readable plain text. Unknown commands stay as written. */
internal fun latexToText(latex: String): String {
    val text = LatexReader(latex).read()
        .lines()
        .map { it.replace(SPACES, " ").trim() }
        .filter { it.isNotEmpty() }
        .joinToString("\n")
    return text.ifEmpty { latex.trim() }
}

private class LatexReader(private val source: String) {
    private var position = 0
    private var depth = 0

    /** Reads to the end of the source, or past the brace closing the current group. */
    fun read(inGroup: Boolean = false): String {
        val out = StringBuilder()
        while (position < source.length) {
            when (val char = source[position++]) {
                '\\' -> out.append(command())
                '{' -> out.append(group())
                '}' -> if (inGroup) return out.toString()
                '^' -> out.append(script(argument(), SUPERSCRIPTS, "^"))
                '_' -> out.append(script(argument(), SUBSCRIPTS, "_"))
                '&' -> Unit
                '~', '\n' -> out.append(' ')
                else -> out.append(char)
            }
        }
        return out.toString()
    }

    /** Reads a group whose opening brace is already consumed. */
    private fun group(): String {
        if (depth >= MAX_MATH_DEPTH) return "{"
        depth++
        return read(inGroup = true).also { depth-- }
    }

    private fun argument(): String {
        while (source.getOrNull(position)?.isWhitespace() == true) position++
        return when (val char = source.getOrNull(position)) {
            null, '}' -> ""
            '{' -> {
                position++
                group()
            }
            '\\' -> {
                position++
                command()
            }
            else -> {
                position++
                char.toString()
            }
        }
    }

    private fun command(): String {
        val start = position
        while (source.getOrNull(position)?.let { it in 'a'..'z' || it in 'A'..'Z' } == true) position++
        val name = source.substring(start, position)
        return if (name.isEmpty()) escapedChar() else namedCommand(name)
    }

    private fun escapedChar(): String = when (val char = source.getOrNull(position++)) {
        null, '!' -> ""
        '\\' -> "\n"
        ',', ';', ':', ' ' -> " "
        else -> char.toString()
    }

    private fun namedCommand(name: String): String = when (name) {
        in FRACTIONS -> fraction()
        in WRAPPERS -> argument()
        in OPERATORS -> " ${OPERATORS[name]} "
        "sqrt" -> root()
        "begin", "end" -> {
            argument()
            ""
        }
        in SYMBOLS -> {
            // `\left.` and `\right.` are invisible delimiters.
            if (name in DELIMITER_SIZES && source.getOrNull(position) == '.') position++
            SYMBOLS.getValue(name)
        }
        else -> if (source.getOrNull(position) == '{') "\\$name{${argument()}}" else "\\$name"
    }

    private fun fraction(): String {
        val top = grouped(argument())
        val bottom = grouped(argument())
        val spacer = if (source.getOrNull(position)?.isLetterOrDigit() == true) " " else ""
        return if (bottom.isEmpty()) top else "$top/$bottom$spacer"
    }

    private fun root(): String {
        var degree = ""
        if (source.getOrNull(position) == '[') {
            val end = source.indexOf(']', position)
            if (end > 0) {
                degree = script(source.substring(position + 1, end), SUPERSCRIPTS, "")
                position = end + 1
            }
        }
        return "$degree√${grouped(argument())}"
    }

    private fun grouped(text: String): String {
        val trimmed = text.trim()
        val compound = trimmed.any { it in COMPOUND_CHARS }
        return if (compound && !isParenthesised(trimmed)) "($trimmed)" else trimmed
    }

    private fun isParenthesised(text: String): Boolean =
        text.startsWith('(') && text.indexOf(')') == text.lastIndex

    private fun script(argument: String, glyphs: Map<Char, Char>, marker: String): String {
        val text = argument.trim()
        val plainWord = text.length > 1 && text.any { it.isLetter() }
        return when {
            text.isEmpty() -> ""
            text == "°" -> text
            !plainWord && text.all { it in glyphs } -> text.map(glyphs::getValue).joinToString("")
            text.any { it in COMPOUND_CHARS } -> "$marker($text)"
            else -> "$marker$text"
        }
    }
}

/**
 * Replaces LaTeX maths in a Markdown block with readable text, leaving code, currency and escaped
 * characters alone. While the reply is [streaming], maths still missing its closing marker is
 * converted as far as it goes.
 */
internal fun replaceMath(block: String, streaming: Boolean = false): String =
    if ('$' in block || '\\' in block) MathReplacer(block, streaming).run() else block

private class MathReplacer(private val source: String, private val streaming: Boolean) {
    private val out = StringBuilder(source.length)
    private var position = 0

    fun run(): String {
        while (position < source.length) {
            if (position == 0 || source[position - 1] == '\n') skipFence()
            when (source.getOrNull(position)) {
                null -> Unit
                '`' -> copyTo(codeSpanEnd(source, position) ?: runEnd(source, position))
                '\\' -> escape()
                '$' -> dollar()
                else -> copyTo(position + 1)
            }
        }
        return out.toString()
    }

    private fun copyTo(end: Int) {
        out.append(source, position, end)
        position = end
    }

    private fun skipFence() {
        val fence = openingFence(lineAt(source, position)) ?: return
        do {
            copyTo(nextLineStart(source, position))
        } while (position < source.length && !fence.isClosedBy(lineAt(source, position)))
        if (position < source.length) copyTo(nextLineStart(source, position))
    }

    private fun escape() {
        val close = when (source.getOrNull(position + 1)) {
            '(' -> "\\)"
            '[' -> "\\]"
            else -> null
        }
        val replaced = close != null && replace(close) { content ->
            MATH_HINT.containsMatchIn(content) || content.trim().none { it.isWhitespace() } || SIMPLE_EXPRESSION.matches(content.trim())
        }
        if (!replaced) copyTo(minOf(position + 2, source.length))
    }

    private fun dollar() {
        val replaced = when {
            source.startsWith("$$", position) -> replace("$$") { content -> DISPLAY_MATH_HINT.containsMatchIn(content) || SIMPLE_EXPRESSION.matches(content.trim()) }
            source.getOrNull(position - 1)?.isLetterOrDigit() == true -> false
            else -> replaceInlineDollar()
        }
        if (!replaced) copyTo(runEnd(source, position))
    }

    /** `$w \times r$`, told apart from prices by its spacing, what follows it and what it contains. */
    private fun replaceInlineDollar(): Boolean {
        val start = position + 1
        val lineEnd = lineEnd(source, position)
        val end = source.indexOf('$', start).takeIf { it in start until lineEnd }
        if (end == null) {
            val rest = source.substring(start, lineEnd)
            val unfinished = streaming && lineEnd == source.length && STRONG_MATH_HINT.containsMatchIn(rest)
            if (unfinished) append(rest, lineEnd)
            return unfinished
        }
        val content = source.substring(start, end)
        val spaced = content.isEmpty() || content.first().isWhitespace() || content.last().isWhitespace()
        val isMath = when {
            spaced || source.getOrNull(end + 1)?.isDigit() == true -> false
            content.first().isDigit() -> '\\' in content || '^' in content
            else -> MATH_HINT.containsMatchIn(content) || SIMPLE_EXPRESSION.matches(content)
        }
        if (isMath) append(content, end + 1)
        return isMath
    }

    private inline fun replace(close: String, isMath: (String) -> Boolean): Boolean {
        val start = position + 2
        val end = source.indexOf(close, start)
        if (end < 0 && !streaming) return false
        val content = source.substring(start, if (end < 0) source.length else end)
        if (content.isBlank() && end >= 0 || !isMath(content)) return false
        append(content, if (end < 0) source.length else end + close.length)
        return true
    }

    private fun append(content: String, end: Int) {
        val finished = if (end == source.length && streaming) content.trimEnd('$').replace(PARTIAL_COMMAND, "") else content
        val lineStart = source.lastIndexOf('\n', position - 1) + 1
        val indent = source.substring(lineStart).takeWhile { it == ' ' || it == '>' }
        if (finished.isNotBlank()) out.append(escapeMarkdown(latexToText(finished)).replace("\n", "\n$indent"))
        position = end
    }
}

private fun escapeMarkdown(text: String): String = buildString(text.length) {
    text.forEachIndexed { index, char ->
        val startsLine = index == 0 || text[index - 1] == '\n'
        if (char in MARKDOWN_SPECIALS || startsLine && char in LINE_START_SPECIALS) append('\\')
        append(char)
    }
}
