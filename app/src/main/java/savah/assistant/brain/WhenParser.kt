package savah.assistant.brain

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** "in 10 minutes", "tomorrow at 9", "at 5:30 pm today". Null when unsure, so the brain asks instead of guessing. */
object WhenParser {
    private val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val relative = Regex("""in (\d{1,3}) ?(min(?:ute)?s?|h(?:ou)?rs?|days?)""", RegexOption.IGNORE_CASE)
    private val clock = Regex("""(?:(today|tomorrow|tonight) )?(?:at )?(\d{1,2})(?:[:.](\d{2}))? ?(am|pm)?(?: (today|tomorrow|tonight))?""", RegexOption.IGNORE_CASE)

    /** For tool arguments: turns a spoken time into the strict form, and leaves anything else as typed. */
    fun loose(text: String, nowMs: Long, zone: java.time.ZoneId): String {
        if (text.none { it.isLetter() || it == ':' }) return text
        return parse(text, LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone)) ?: text
    }

    fun parse(text: String, now: LocalDateTime): String? {
        val s = text.trim()
        relative.matchEntire(s)?.let {
            val n = it.groupValues[1].toLong()
            val at = when (it.groupValues[2].first().lowercaseChar()) { 'm' -> now.plusMinutes(n); 'h' -> now.plusHours(n); else -> now.plusDays(n) }
            return at.format(format)
        }
        // "friday at 5pm", "next monday at 9": the next such day after today.
        val first = s.removePrefix("on ").removePrefix("next ").substringBefore(' ')
        java.time.DayOfWeek.values().firstOrNull { it.name.equals(first, ignoreCase = true) }?.let { day ->
            val time = parse(s.substringAfter("$first ", ""), now.toLocalDate().atStartOfDay()) ?: return null
            val date = now.toLocalDate().with(java.time.temporal.TemporalAdjusters.next(day))
            return "$date ${time.substring(11)}"
        }
        val m = clock.matchEntire(s) ?: return null
        val day = m.groupValues[1].ifEmpty { m.groupValues[5] }.lowercase()
        var hour = m.groupValues[2].toInt()
        val minute = m.groupValues[3].ifEmpty { "0" }.toInt()
        val half = m.groupValues[4].lowercase()
        if (minute > 59 || hour > 23 || (half.isNotEmpty() && hour !in 1..12)) return null
        if (half.isNotEmpty()) hour = hour % 12 + if (half == "pm") 12 else 0
        else if (day == "tonight" && hour in 1..11) hour += 12
        var at = now.toLocalDate().atTime(hour, minute)
        if (day == "tomorrow") at = at.plusDays(1) else if (day.isEmpty() && !at.isAfter(now)) at = at.plusDays(1)
        return at.format(format)
    }
}
