package app.kinetic.workout.domain.model

/** Interactive catalog search; import matching deliberately retains its stricter rules. */
fun searchExercises(exercises: List<Exercise>, query: String): List<Exercise> =
    searchExercises(exercises, query, { it.name }, { it.aliases })

fun <T> searchExercises(
    exercises: List<T>,
    query: String,
    name: (T) -> String,
    aliases: (T) -> List<String> = { emptyList() },
): List<T> {
    val normalized = normalizeSearch(query)
    if (normalized.isBlank()) return exercises
    return exercises.mapNotNull { exercise ->
        val score = (listOf(name(exercise)) + aliases(exercise)).mapIndexedNotNull { index, candidateName ->
            searchScore(normalized, normalizeSearch(candidateName))?.let { it * 2 + if (index == 0) 0 else 1 }
        }.minOrNull()
        score?.let { exercise to it }
    }.sortedWith(compareBy<Pair<T, Int>> { it.second }.thenBy { name(it.first).lowercase() })
        .map { it.first }
}

private fun normalizeSearch(value: String): String = value.lowercase()
    .map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
    .split(' ').filter(String::isNotBlank).joinToString(" ")

@Suppress("MagicNumber")
private fun searchScore(query: String, name: String): Int? {
    if (name == query) return 0
    if (name.startsWith(query)) return 100
    if (name.contains(query)) return 200
    val queryTokens = query.split(' ')
    val nameTokens = name.split(' ')
    var penalty = 0
    for (token in queryTokens) {
        val best = nameTokens.mapNotNull { candidate ->
            when {
                candidate == token -> 0
                candidate.startsWith(token) -> 1
                token.length < 4 -> null
                else -> {
                    val limit = if (token.length >= 6) 2 else 1
                    searchEditDistance(token, candidate, limit)?.let { 10 + it }
                }
            }
        }.minOrNull() ?: return null
        penalty += best
    }
    return 300 + penalty * 10 + (nameTokens.size - queryTokens.size).coerceAtLeast(0)
}

/** Small edit-distance matrix, including adjacent transpositions (e.g. "becnh"). */
@Suppress("MagicNumber")
private fun searchEditDistance(source: String, target: String, limit: Int): Int? {
    if (kotlin.math.abs(source.length - target.length) > limit || source.length > 64 || target.length > 64) return null
    val cols = target.length + 1
    var prevPrev = IntArray(cols)
    var prev = IntArray(cols) { it }
    var curr = IntArray(cols)
    for (row in 1..source.length) {
        curr[0] = row
        for (column in 1..target.length) {
            val cost = if (source[row - 1] == target[column - 1]) 0 else 1
            var best = minOf(
                prev[column] + 1,
                curr[column - 1] + 1,
                prev[column - 1] + cost,
            )
            if (row > 1 && column > 1 && source[row - 1] == target[column - 2] && source[row - 2] == target[column - 1]) {
                best = minOf(best, prevPrev[column - 2] + 1)
            }
            curr[column] = best
        }
        val recycled = prevPrev
        prevPrev = prev
        prev = curr
        curr = recycled
    }
    return prev[target.length].takeIf { it <= limit }
}
