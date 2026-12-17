package app.kinetic.workout.domain.model

object ExerciseNameMatcher {
    fun findUniqueExact(sourceName: String, catalog: List<Exercise>): Exercise? {
        val candidates = sourceNameCandidates(sourceName)
        val sourceSignature = tokenSignature(sourceName)
        return catalog.filter { exercise ->
            equipmentIsCompatible(sourceName, exercise) &&
                (listOf(exercise.name) + exercise.aliases).any { targetName ->
                    normalize(targetName) in candidates || tokenSignature(targetName) == sourceSignature
                }
        }.singleOrNull()
    }

    fun similarity(sourceNames: List<String>, target: Exercise): Double {
        if (sourceNames.any { !equipmentIsCompatible(it, target) }) return 0.0
        return sourceNames.maxOf { sourceName ->
            (listOf(target.name) + target.aliases).maxOf { targetName ->
                val sourceNormalized = normalize(sourceName)
                val sourceBase = normalize(sourceName.replace(TRAILING_EQUIPMENT, ""))
                val targetNormalized = normalize(targetName)
                when {
                    sourceNormalized == targetNormalized || sourceBase == targetNormalized -> 1.0
                    else -> tokenSimilarity(sourceNormalized, targetNormalized)
                }
            }
        }
    }

    private fun equipmentIsCompatible(sourceName: String, target: Exercise): Boolean {
        val sourceEquipment = equipmentTokens(sourceName)
        if (sourceEquipment.isEmpty()) return true
        val targetEquipment = target.equipment.ifEmpty { equipmentTokens(target.name) }
        return targetEquipment.containsAll(sourceEquipment)
    }

    private fun equipmentTokens(value: String): Set<Equipment> = normalize(value)
        .replace("smith machine", "smith")
        .replace("ez bar", "ezbar")
        .replace("medicine ball", "medicineball")
        .split(' ')
        .mapNotNullTo(mutableSetOf()) { EQUIPMENT_TOKENS[it] }

    private fun sourceNameCandidates(name: String): Set<String> {
        val baseName = name.replace(TRAILING_EQUIPMENT, "").trim()
        return setOf(normalize(name), normalize(baseName))
    }

    private fun tokenSignature(value: String): List<String> =
        normalize(value).split(' ').filter(String::isNotBlank).sorted()

    private fun tokenSimilarity(source: String, target: String): Double {
        val sourceTokens = source.split(' ').filter(String::isNotBlank).toSet()
        val targetTokens = target.split(' ').filter(String::isNotBlank).toSet()
        val union = sourceTokens union targetTokens
        return if (union.isEmpty()) 0.0 else (sourceTokens intersect targetTokens).size.toDouble() / union.size
    }

    private fun normalize(value: String): String = buildString {
        var previousWasSpace = true
        value.lowercase().forEach { character ->
            when {
                character.isLetterOrDigit() -> {
                    append(character)
                    previousWasSpace = false
                }
                !previousWasSpace -> {
                    append(' ')
                    previousWasSpace = true
                }
            }
        }
    }.trim().split(' ').filter(String::isNotBlank).joinToString(" ") { token ->
        TOKEN_CORRECTIONS[token] ?: token
    }

    private val TOKEN_CORRECTIONS = mapOf(
        "dumbell" to "dumbbell",
        "dumbells" to "dumbbells",
    )
    private val EQUIPMENT_TOKENS = mapOf(
        "barbell" to Equipment.BARBELL,
        "dumbbell" to Equipment.DUMBBELL,
        "dumbbells" to Equipment.DUMBBELL,
        "cable" to Equipment.CABLE,
        "machine" to Equipment.MACHINE,
        "kettlebell" to Equipment.KETTLEBELL,
        "bands" to Equipment.BANDS,
        "band" to Equipment.BANDS,
        "smith" to Equipment.SMITH_MACHINE,
        "trx" to Equipment.TRX,
        "ezbar" to Equipment.EZ_BAR,
        "medicineball" to Equipment.MEDICINE_BALL,
        "bodyweight" to Equipment.BODYWEIGHT,
    )
    private val TRAILING_EQUIPMENT = Regex(
        """\s*\((?:barbell|dumbbells?|dumbells?|cable|machine|kettlebell|bands?|smith(?: machine)?|ez[ -]bar|medicine ball|bodyweight|trx)\)\s*$""",
        RegexOption.IGNORE_CASE,
    )
}
