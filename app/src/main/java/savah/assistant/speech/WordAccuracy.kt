package savah.assistant.speech

/** How close a transcript is to what was meant: word errors (changed, missing, extra), as in speech benchmarks. */
object WordAccuracy {
    data class Score(val errors: Int, val words: Int) {
        val percent: Int get() = if (words == 0) 0 else (100 - errors * 100 / words).coerceAtLeast(0)
    }

    fun words(text: String): List<String> =
        SpokenText.numbers(text.lowercase().replace(Regex("[^a-z0-9' ]"), " ")).replace("'", "").split(' ').filter { it.isNotEmpty() }

    fun score(expected: String, heard: String): Score {
        val a = words(expected)
        val b = words(heard)
        var row = IntArray(b.size + 1) { it }
        for (i in 1..a.size) {
            val next = IntArray(b.size + 1)
            next[0] = i
            for (j in 1..b.size) next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            row = next
        }
        return Score(row[b.size], a.size)
    }
}
