package savah.assistant.core

enum class LogLevel(val letter: Char) { DEBUG('D'), INFO('I'), WARN('W'), ERROR('E') }

/**
 * One line of the app log, split into the parts the Dev Console colours.
 * [stampEnd] is where the time stamp ends and [headEnd] where "E/Tag:" ends. Both are -1 for a continuation line
 * (for example a stack trace line), which has no head and takes the colour of the line before it.
 */
data class LogLine(val text: String, val level: LogLevel, val stampEnd: Int, val headEnd: Int) {
    val isContinuation: Boolean get() = headEnd < 0
}

/** Reads the log format written by [AppLog]: `2026-12-18 10:47:03.123 E/Tag: message`. Pure Kotlin, so it is unit tested. */
object LogLines {
    private val HEAD = Regex("^(\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d{3}) ([DIWE])/[^:\\s]*:")

    fun parse(text: String): List<LogLine> {
        var last = LogLevel.INFO
        return text.split('\n').filter { it.isNotEmpty() }.map { raw ->
            val m = HEAD.find(raw)
            if (m == null) {
                LogLine(raw, last, -1, -1)
            } else {
                val level = LogLevel.entries.first { it.letter == m.groupValues[2][0] }
                last = level
                LogLine(raw, level, m.groups[1]!!.range.last + 1, m.range.last + 1)
            }
        }
    }

    /** Counts per level, for a one-line summary. */
    fun counts(lines: List<LogLine>): Map<LogLevel, Int> =
        LogLevel.entries.associateWith { l -> lines.count { it.level == l && !it.isContinuation } }
}
