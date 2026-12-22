package savah.assistant.speech

/** The speech test results, kept as one ordinary note so they are searchable and backed up like any note. */
object AccuracyLog {
    const val TITLE = "Speech test log"
    const val MAX_LINES = 40
    private const val MAX_CHARS = 4_800

    data class Entry(val condition: String, val percent: Int, val lagMs: Long?)

    fun line(at: String, condition: String, percent: Int, lagMs: Long?, expected: String, heard: String, model: String? = null): String {
        fun clean(s: String) = s.replace('|', ' ').replace(Regex("\\s+"), " ").trim().take(80)
        return "$at | $condition | $percent% | ${lagMs ?: "-"} ms | ${clean(expected)} => ${clean(heard)}" + if (model == null) "" else " | ${clean(model)}"
    }

    /** The newest line first, old lines dropped so the note never grows past its limit. */
    fun add(body: String, line: String): String {
        val lines = (listOf(line) + body.lines().filter { it.isNotBlank() }).take(MAX_LINES).toMutableList()
        while (lines.size > 1 && lines.sumOf { it.length + 1 } > MAX_CHARS) lines.removeAt(lines.lastIndex)
        return lines.joinToString("\n")
    }

    fun entries(body: String): List<Entry> = body.lines().mapNotNull { l ->
        val p = l.split('|').map { it.trim() }
        if (p.size < 5) return@mapNotNull null
        val percent = p[2].removeSuffix("%").toIntOrNull() ?: return@mapNotNull null
        Entry(p[1], percent, p[3].removeSuffix(" ms").toLongOrNull())
    }

    fun summary(body: String): String {
        val all = entries(body)
        if (all.isEmpty()) return "No speech tests saved yet."
        return all.groupBy { it.condition }.toSortedMap().entries.joinToString("\n") { (condition, list) ->
            val lags = list.mapNotNull { it.lagMs }
            "$condition: ${list.sumOf { it.percent } / list.size}% of words right, ${list.size} test(s)" +
                if (lags.isEmpty()) "" else ", ${lags.sum() / lags.size} ms after you stop"
        }
    }
}
