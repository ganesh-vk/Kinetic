package app.kinetic.workout.core.theme

/** Curated built-in color palette themes covering Dark, Light, and AMOLED options. */
object ThemePresets {
    /** Fresh-install theme. */
    const val DEFAULT_NAME: String = "Catppuccin Frappe"

    val sources: Map<String, String> = linkedMapOf(
        // Dark themes
        "Catppuccin Frappe" to """
            palette = 0=#51576d
            palette = 1=#e78284
            palette = 2=#a6d189
            palette = 3=#e5c890
            palette = 4=#8caaee
            palette = 5=#f4b8e4
            palette = 6=#81c8be
            palette = 7=#b5bfe2
            palette = 8=#626880
            palette = 9=#eda0a2
            palette = 10=#b9dba2
            palette = 11=#ecd7ae
            palette = 12=#adc2f3
            palette = 13=#f38ed8
            palette = 14=#98d2ca
            palette = 15=#a5adce
            background = #303446
            foreground = #c6d0f5
            cursor-color = #f2d5cf
            cursor-text = #303446
            selection-background = #f2d5cf
            selection-foreground = #303446
        """.trimIndent(),
        "Catppuccin Mocha" to """
            palette = 0=#45475a
            palette = 1=#f38ba8
            palette = 2=#a6e3a1
            palette = 3=#f9e2af
            palette = 4=#89b4fa
            palette = 5=#f5c2e7
            palette = 6=#94e2d5
            palette = 7=#bac2de
            palette = 8=#585b70
            palette = 9=#f38ba8
            palette = 10=#a6e3a1
            palette = 11=#f9e2af
            palette = 12=#89b4fa
            palette = 13=#f5c2e7
            palette = 14=#94e2d5
            palette = 15=#a6adc8
            background = #1e1e2e
            foreground = #cdd6f4
            cursor-color = #f5e0dc
            cursor-text = #1e1e2e
            selection-background = #585b70
            selection-foreground = #cdd6f4
        """.trimIndent(),
        "Tokyo Night" to """
            palette = 0=#15161e
            palette = 1=#f7768e
            palette = 2=#9ece6a
            palette = 3=#e0af68
            palette = 4=#7aa2f7
            palette = 5=#bb9af7
            palette = 6=#7dcfff
            palette = 7=#a9b1d6
            palette = 8=#414868
            palette = 9=#f7768e
            palette = 10=#9ece6a
            palette = 11=#e0af68
            palette = 12=#7aa2f7
            palette = 13=#bb9af7
            palette = 14=#7dcfff
            palette = 15=#c0caf5
            background = #1a1b26
            foreground = #c0caf5
            cursor-color = #c0caf5
            cursor-text = #15161e
            selection-background = #33467c
            selection-foreground = #c0caf5
        """.trimIndent(),
        "Dracula" to """
            palette = 0=#21222c
            palette = 1=#ff5555
            palette = 2=#50fa7b
            palette = 3=#f1fa8c
            palette = 4=#bd93f9
            palette = 5=#ff79c6
            palette = 6=#8be9fd
            palette = 7=#f8f8f2
            palette = 8=#6272a4
            palette = 9=#ff6e6e
            palette = 10=#69ff94
            palette = 11=#ffffa5
            palette = 12=#d6acff
            palette = 13=#ff92df
            palette = 14=#a4ffff
            palette = 15=#ffffff
            background = #282a36
            foreground = #f8f8f2
            cursor-color = #f8f8f2
            cursor-text = #282a36
            selection-background = #44475a
            selection-foreground = #f8f8f2
        """.trimIndent(),
        "Nord" to """
            palette = 0=#3b4252
            palette = 1=#bf616a
            palette = 2=#a3be8c
            palette = 3=#ebcb8b
            palette = 4=#81a1c1
            palette = 5=#b48ead
            palette = 6=#88c0d0
            palette = 7=#e5e9f0
            palette = 8=#4c566a
            palette = 9=#bf616a
            palette = 10=#a3be8c
            palette = 11=#ebcb8b
            palette = 12=#81a1c1
            palette = 13=#b48ead
            palette = 14=#8fbcbb
            palette = 15=#eceff4
            background = #2e3440
            foreground = #eceff4
            cursor-color = #eceff4
            cursor-text = #2e3440
            selection-background = #434c5e
            selection-foreground = #eceff4
        """.trimIndent(),
        "GitHub Dark" to """
            palette = 0=#484f58
            palette = 1=#ff7b72
            palette = 2=#3fb950
            palette = 3=#d29922
            palette = 4=#58a6ff
            palette = 5=#bc8cff
            palette = 6=#39c5cf
            palette = 7=#b1bac4
            palette = 8=#6e7681
            palette = 9=#ffa198
            palette = 10=#56d364
            palette = 11=#e3b341
            palette = 12=#79c0ff
            palette = 13=#d2a8ff
            palette = 14=#56d4dd
            palette = 15=#ffffff
            background = #0d1117
            foreground = #e6edf3
            cursor-color = #2f81f7
            cursor-text = #6fc1ff
            selection-background = #e6edf3
            selection-foreground = #0d1117
        """.trimIndent(),
        "Gruvbox Material Dark" to """
            palette = 0=#282828
            palette = 1=#ea6962
            palette = 2=#a9b665
            palette = 3=#d8a657
            palette = 4=#7daea3
            palette = 5=#d3869b
            palette = 6=#89b482
            palette = 7=#d4be98
            palette = 8=#7c6f64
            palette = 9=#ea6962
            palette = 10=#a9b665
            palette = 11=#d8a657
            palette = 12=#7daea3
            palette = 13=#d3869b
            palette = 14=#89b482
            palette = 15=#ddc7a1
            background = #282828
            foreground = #d4be98
            cursor-color = #d4be98
            cursor-text = #282828
            selection-background = #d4be98
            selection-foreground = #282828
        """.trimIndent(),

        // AMOLED themes (true black #000000)
        "AMOLED Pure Black" to """
            palette = 0=#1c1c1e
            palette = 1=#ff6961
            palette = 2=#30db5b
            palette = 3=#ffd426
            palette = 4=#409cff
            palette = 5=#da8fff
            palette = 6=#70d7ff
            palette = 7=#d1d1d6
            palette = 8=#48484a
            palette = 9=#ff8e86
            palette = 10=#6ee38b
            palette = 11=#ffe066
            palette = 12=#7ab8ff
            palette = 13=#e5b0ff
            palette = 14=#9be3ff
            palette = 15=#f2f2f2
            background = #000000
            foreground = #e6e6e6
            cursor-color = #409cff
            cursor-text = #000000
            selection-background = #163a63
            selection-foreground = #e6e6e6
        """.trimIndent(),
        "Catppuccin OLED" to """
            palette = 0=#313244
            palette = 1=#f38ba8
            palette = 2=#a6e3a1
            palette = 3=#f9e2af
            palette = 4=#89b4fa
            palette = 5=#f5c2e7
            palette = 6=#94e2d5
            palette = 7=#bac2de
            palette = 8=#45475a
            palette = 9=#f38ba8
            palette = 10=#a6e3a1
            palette = 11=#f9e2af
            palette = 12=#89b4fa
            palette = 13=#f5c2e7
            palette = 14=#94e2d5
            palette = 15=#a6adc8
            background = #000000
            foreground = #cdd6f4
            cursor-color = #89b4fa
            cursor-text = #000000
            selection-background = #313244
            selection-foreground = #cdd6f4
        """.trimIndent(),
        "Tokyo Night OLED" to """
            palette = 0=#15161e
            palette = 1=#f7768e
            palette = 2=#9ece6a
            palette = 3=#e0af68
            palette = 4=#7aa2f7
            palette = 5=#bb9af7
            palette = 6=#7dcfff
            palette = 7=#a9b1d6
            palette = 8=#2c3044
            palette = 9=#f7768e
            palette = 10=#9ece6a
            palette = 11=#e0af68
            palette = 12=#7aa2f7
            palette = 13=#bb9af7
            palette = 14=#7dcfff
            palette = 15=#c0caf5
            background = #000000
            foreground = #c0caf5
            cursor-color = #7aa2f7
            cursor-text = #000000
            selection-background = #24283b
            selection-foreground = #c0caf5
        """.trimIndent(),

        // Light themes
        "Catppuccin Latte" to """
            palette = 0=#bcc0cc
            palette = 1=#d20f39
            palette = 2=#40a02b
            palette = 3=#df8e1d
            palette = 4=#1e66f5
            palette = 5=#ea76cb
            palette = 6=#179299
            palette = 7=#5c5f77
            palette = 8=#acb0be
            palette = 9=#e7103f
            palette = 10=#46b02f
            palette = 11=#e49931
            palette = 12=#3878f6
            palette = 13=#ef95d7
            palette = 14=#19a1a8
            palette = 15=#6c6f85
            background = #eff1f5
            foreground = #4c4f69
            cursor-color = #dc8a78
            cursor-text = #eff1f5
            selection-background = #e6c8c3
            selection-foreground = #4c4f69
        """.trimIndent(),
        "GitHub Light" to """
            palette = 0=#24292e
            palette = 1=#cf222e
            palette = 2=#116329
            palette = 3=#4d2d00
            palette = 4=#0969da
            palette = 5=#8250df
            palette = 6=#1b7c83
            palette = 7=#6e7781
            palette = 8=#57606a
            palette = 9=#a40e26
            palette = 10=#1a7f37
            palette = 11=#633c01
            palette = 12=#218bff
            palette = 13=#a475f9
            palette = 14=#3192aa
            palette = 15=#8c959f
            background = #ffffff
            foreground = #24292f
            cursor-color = #0969da
            cursor-text = #ffffff
            selection-background = #b6e3ff
            selection-foreground = #24292f
        """.trimIndent(),
        "Gruvbox Material Light" to """
            palette = 0=#fbf1c7
            palette = 1=#c14a4a
            palette = 2=#6c782e
            palette = 3=#b47109
            palette = 4=#45707a
            palette = 5=#945e80
            palette = 6=#4c7a5d
            palette = 7=#654735
            palette = 8=#a89984
            palette = 9=#c14a4a
            palette = 10=#6c782e
            palette = 11=#b47109
            palette = 12=#45707a
            palette = 13=#945e80
            palette = 14=#4c7a5d
            palette = 15=#4f3829
            background = #fbf1c7
            foreground = #654735
            cursor-color = #654735
            cursor-text = #fbf1c7
            selection-background = #654735
            selection-foreground = #fbf1c7
        """.trimIndent(),
        "Flexoki Light" to """
            palette = 0=#100f0f
            palette = 1=#af3029
            palette = 2=#66800b
            palette = 3=#ad8301
            palette = 4=#205ea6
            palette = 5=#a02f6f
            palette = 6=#24837b
            palette = 7=#6f6e69
            palette = 8=#b7b5ac
            palette = 9=#d14d41
            palette = 10=#879a39
            palette = 11=#d0a215
            palette = 12=#4385be
            palette = 13=#ce5d97
            palette = 14=#3aa99f
            palette = 15=#cecdc3
            background = #fffcf0
            foreground = #100f0f
            cursor-color = #100f0f
            cursor-text = #fffcf0
            selection-background = #cecdc3
            selection-foreground = #100f0f
        """.trimIndent(),
    )

    /**
     * Retired built-in names mapped to their closest current preset. Saved preferences and
     * backups keep the old name; resolution follows this map so they never fall to the default.
     */
    val legacyAliases: Map<String, String> = mapOf(
        "Dracula OLED" to "AMOLED Pure Black",
        "Tokyo Night Day" to "Catppuccin Latte",
        "Solarized Light" to "Flexoki Light",
    )

    /** The current built-in name for [name] (itself or its alias target), or null if not built in. */
    fun canonicalName(name: String): String? = if (name in sources) name else legacyAliases[name]

    val default: PaletteTheme = PaletteTheme.parse(sources.getValue(DEFAULT_NAME)).getOrThrow()
}

typealias GhosttyThemes = ThemePresets
