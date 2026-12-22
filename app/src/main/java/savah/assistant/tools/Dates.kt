package savah.assistant.tools

import java.time.LocalDate

/** Reads yyyy-mm-dd, or the words today, tomorrow and yesterday. */
object Dates {
    fun read(text: String, today: LocalDate = LocalDate.now()): LocalDate = when (val t = text.trim().lowercase()) {
        "today" -> today
        "tomorrow" -> today.plusDays(1)
        "yesterday" -> today.minusDays(1)
        else -> LocalDate.parse(t)
    }
}
