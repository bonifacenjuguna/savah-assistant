package savah.assistant.speech

data class Fix(val from: String, val to: String, val why: String)
data class Suggestion(val from: String, val to: String)
data class Correction(val original: String, val text: String, val fixes: List<Fix> = emptyList(), val suggestions: List<Suggestion> = emptyList())

/**
 * Step 5.2b: Savah's own layer between any speech engine and the command rules.
 * The person's entries always apply. Everything else changes only words that are NOT real words, and only in a place where
 * the answer is clear (a command word, or an app name after "open"). Anything less sure is only suggested.
 */
object Corrector {
    private val verbs = listOf("open", "launch", "start", "remind", "create", "switch", "search", "navigate", "calculate", "convert")
    private val openers = setOf("open", "launch", "start")
    private val joins = setOf("and", "then")
    private val ends = joins + setOf("remind", "set", "turn", "switch", "wake", "timer", "alarm")

    /** The person's own "when you hear X, I mean Y", in one pass, longest phrase first, so entries never chain. */
    fun personal(text: String, entries: List<WordBook.Entry>): Correction {
        if (entries.isEmpty() || text.isBlank()) return Correction(text, text)
        val meant = entries.associate { it.heard to it.meant }
        val any = meant.keys.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        val fixes = mutableListOf<Fix>()
        val out = Regex("(?<![\\p{L}\\p{N}'])(?:$any)(?![\\p{L}\\p{N}'])", RegexOption.IGNORE_CASE).replace(text) { m ->
            val to = meant[m.value.lowercase()] ?: m.value
            if (to != m.value) fixes += Fix(m.value, to, "your dictionary")
            to
        }
        return Correction(text, out, fixes)
    }

    fun commands(text: String, isWord: (String) -> Boolean, apps: List<String>, hints: List<String>): Correction {
        val words = text.split(' ').filter { it.isNotEmpty() }.toMutableList()
        val fixes = mutableListOf<Fix>()
        val suggestions = mutableListOf<Suggestion>()
        val appWords = apps.flatMap { it.lowercase().split(' ') }.toSet()
        fun known(w: String) = w.length < 3 || w.any { it.isDigit() } || w.lowercase() in appWords || isWord(w.lowercase())
        val done = mutableSetOf<Int>()
        var i = 0
        while (i < words.size) {
            val atStart = i == 0 || words[i - 1].lowercase() in joins
            if (atStart && words[i].lowercase() !in verbs && !known(words[i])) {
                verbs.filter { Sounds.alike(words[i], it) >= 0.75 }.singleOrNull()?.let {
                    fixes += Fix(words[i], it, "sounds like a command")
                    words[i] = it
                }
            }
            if (atStart && words[i].lowercase() in openers) {
                var end = i + 1
                while (end < words.size && words[end].lowercase() !in ends) end++
                if (end > i + 1) {
                    val said = words.subList(i + 1, end).joinToString(" ")
                    val joined = said.replace(" ", "").lowercase()
                    val scored = apps.distinct().map { it to Sounds.alike(joined, it.replace(" ", "")) }.sortedByDescending { it.second }
                    val best = scored.firstOrNull()
                    val clear = best != null && best.second >= 0.78 && (scored.size < 2 || best.second - scored[1].second >= 0.08)
                    val exact = best != null && best.second == 1.0
                    val unknown = words.subList(i + 1, end).any { !known(it) }
                    if (best != null && (exact || (clear && unknown))) {
                        if (!said.equals(best.first, ignoreCase = true)) {
                            fixes += Fix(said, best.first.lowercase(), "an app on this phone")
                            val rest = words.drop(end)
                            while (words.size > i + 1) words.removeAt(words.lastIndex)
                            words.addAll(best.first.lowercase().split(' '))
                            end = words.size
                            words.addAll(rest)
                        }
                    } else {
                        scored.filter { it.second >= 0.6 }.take(2).forEach { suggestions += Suggestion(said, it.first.lowercase()) }
                    }
                    (i + 1 until end).forEach { done += it }
                }
            }
            i++
        }
        words.forEachIndexed { n, w ->
            if (n in done || known(w)) return@forEachIndexed
            hints.distinct().map { it to Sounds.alike(w, it) }.filter { it.second >= 0.65 && !it.first.equals(w, true) }
                .maxByOrNull { it.second }?.let { suggestions += Suggestion(w, it.first) }
        }
        return Correction(text, words.joinToString(" "), fixes, suggestions.distinct())
    }

    /** "Teach my voice": where the engine differed from what was said, as entries the person may choose to keep. */
    fun teach(expected: String, heard: String): List<WordBook.Entry> {
        fun split(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}' ]"), " ").split(' ').filter { it.isNotEmpty() }
        val a = split(expected)
        val b = split(heard)
        val cost = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in 0..a.size) for (j in 0..b.size) cost[i][j] = if (i == 0) j else if (j == 0) i else
            minOf(cost[i - 1][j] + 1, cost[i][j - 1] + 1, cost[i - 1][j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        val out = mutableListOf<WordBook.Entry>()
        val meant = mutableListOf<String>()
        val got = mutableListOf<String>()
        fun flush() {
            if (meant.size in 1..3 && got.size in 1..3) {
                val e = WordBook.Entry(got.joinToString(" "), meant.joinToString(" "))
                if (WordBook.problem(e.heard, e.meant) == null) out += e
            }
            meant.clear()
            got.clear()
        }
        var i = a.size
        var j = b.size
        while (i > 0 || j > 0) {
            if (i > 0 && j > 0 && a[i - 1] == b[j - 1] && cost[i][j] == cost[i - 1][j - 1]) { flush(); i--; j-- }
            else if (i > 0 && j > 0 && cost[i][j] == cost[i - 1][j - 1] + 1) { meant.add(0, a[--i]); got.add(0, b[--j]) }
            else if (i > 0 && cost[i][j] == cost[i - 1][j] + 1) meant.add(0, a[--i])
            else got.add(0, b[--j])
        }
        flush()
        return out.reversed()
    }
}
