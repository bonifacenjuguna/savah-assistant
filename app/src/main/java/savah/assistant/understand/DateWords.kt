package savah.assistant.understand

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** Calendar dates as people say them: "5 January", "Jan 5th 2027", "the 5th", "next week", "in 2 weeks". */
object DateWords {
    private const val MONTH = "(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private const val NTH = "(?:st|nd|rd|th)"

    /** A regex for a written date, without capture groups, so other rules can include it. */
    const val PATTERN = "(?:\\d{1,2}$NTH? (?:of )?$MONTH(?: \\d{4})?|$MONTH \\d{1,2}$NTH?(?:,? \\d{4})?|the \\d{1,2}$NTH|next week|in \\d{1,2} weeks?)"

    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val dayMonth = Regex("(\\d{1,2})$NTH? (?:of )?($MONTH)(?: (\\d{4}))?")
    private val monthDay = Regex("($MONTH) (\\d{1,2})$NTH?(?:,? (\\d{4}))?")
    private val nth = Regex("the (\\d{1,2})$NTH")
    private val later = Regex("in (\\d{1,3}) (day|week)s?")

    private fun date(year: Int, month: Int, day: Int): LocalDate? = runCatching { LocalDate.of(year, month, day) }.getOrNull()

    /** The day [phrase] means, never in the past unless a year or "yesterday" says so. Null when it is not a date. */
    fun day(phrase: String, today: LocalDate): LocalDate? {
        val s = phrase.trim().lowercase()
        when (s) {
            "today", "leo" -> return today
            "tomorrow", "kesho" -> return today.plusDays(1)
            "yesterday" -> return today.minusDays(1)
            "next week" -> return today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
        }
        val bare = s.removePrefix("on ").removePrefix("next ").removePrefix("this ")
        DayOfWeek.values().firstOrNull { it.name.equals(bare, ignoreCase = true) }?.let { return today.with(TemporalAdjusters.next(it)) }
        later.matchEntire(s)?.let { val n = it.groupValues[1].toLong(); return if (it.groupValues[2] == "week") today.plusWeeks(n) else today.plusDays(n) }
        nth.matchEntire(bare)?.let { m ->
            val d = m.groupValues[1].toInt()
            return (0L..2L).asSequence().mapNotNull { today.plusMonths(it).let { x -> date(x.year, x.monthValue, d) } }.firstOrNull { !it.isBefore(today) }
        }
        val a = dayMonth.matchEntire(bare)
        val b = if (a == null) monthDay.matchEntire(bare) else null
        val d = (a?.groupValues?.get(1) ?: b?.groupValues?.get(2))?.toInt() ?: return null
        val name = a?.groupValues?.get(2) ?: b!!.groupValues[1]
        val month = months.indexOf(name.take(3)) + 1
        val year = (a?.groupValues?.get(3) ?: b!!.groupValues[3])
        if (year.isNotEmpty()) return date(year.toInt(), month, d)
        return (0..1).asSequence().mapNotNull { date(today.year + it, month, d) }.firstOrNull { !it.isBefore(today) }
    }
}
