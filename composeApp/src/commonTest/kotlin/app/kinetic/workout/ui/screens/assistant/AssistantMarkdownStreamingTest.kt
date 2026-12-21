package app.kinetic.workout.ui.screens.assistant

import kotlin.test.Test
import kotlin.test.assertEquals

class AssistantMarkdownStreamingTest {
    private fun check(vararg cases: Pair<String, String>) =
        cases.forEach { (partial, shown) -> assertEquals(shown, completeStreamingBlock(partial), "for: $partial") }

    @Test
    fun `open emphasis and code are closed`() = check(
        "**bold" to "**bold**",
        "**bold te" to "**bold te**",
        "**bold*" to "**bold**",
        "**bold**" to "**bold**",
        "**bold " to "**bold**",
        "a *b" to "a *b*",
        "***both" to "***both***",
        "**a *b" to "**a *b***",
        "~~old" to "~~old~~",
        "use `cod" to "use `cod`",
        "``a`b" to "``a`b``",
        "- item\n- **Sq" to "- item\n- **Sq**",
        "**a\nb" to "**a\nb**",
    )

    @Test
    fun `markers with nothing after them are hidden`() = check(
        "text **" to "text",
        "text `" to "text",
        "text\n-" to "text",
        "- a\n- " to "- a",
        "- a\n- [ ]" to "- a",
        "Intro\n#" to "Intro",
        "Intro\n---" to "Intro",
        "1. a\n2" to "1. a",
        "**" to "",
        "**[" to "",
        "> " to "",
        "a<b" to "a",
        "line\\" to "line",
    )

    @Test
    fun `unfinished links show their text`() = check(
        "see [the gui" to "see the gui",
        "see [the guide]" to "see the guide",
        "see [the guide](https://exa" to "see the guide",
        "see ![photo](https://exa" to "see photo",
        "**[a](http" to "**a**",
        "see [guide](https://a.com)" to "see [guide](https://a.com)",
        "[1]: https://exa" to "",
        "a [note] b" to "a [note] b",
    )

    @Test
    fun `literals are never taken for markup`() = check(
        "5 * 3" to "5 * 3",
        "3*8" to "3*8",
        "3*8*8" to "3*8*8",
        "snake_case" to "snake_case",
        "snake_case_na" to "snake_case_na",
        "it is \$20" to "it is \$20",
        "~8 reps" to "~8 reps",
        "a \\*b" to "a \\*b",
        "x < 5 and y" to "x < 5 and y",
        "R&D" to "R&D",
    )

    @Test
    fun `tables wait for a whole header and then show at once`() = check(
        "| A | B" to "",
        "Text\n| A | B" to "Text",
        "| A | B |\n" to "| A | B |\n|---|---|",
        "| A | B |\n|:-" to "| A | B |\n|:-|---|",
        "| A | B |\n|---|---|\n|" to "| A | B |\n|---|---|",
        "| A | B |\n|---|---|\n| **a" to "| A | B |\n|---|---|\n| **a**",
        "| A | B |\n|---|---|\n| a* | b |" to "| A | B |\n|---|---|\n| a* | b |",
    )

    @Test
    fun `code blocks never show their fences`() = check(
        "``" to "",
        "```kot" to "```",
        "```kotlin\n" to "```kotlin\n",
        "```\nx **y\n``" to "```\nx **y\n",
        "```\nx **y" to "```\nx **y",
        "- ```\n  a\n  ```\n- **b" to "- ```\n  a\n  ```\n- **b**",
    )
}
