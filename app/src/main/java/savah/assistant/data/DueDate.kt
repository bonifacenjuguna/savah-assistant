package savah.assistant.data

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Step 2.2: how a due time is written in a tool call, and the rule for a due time in the past.
 *
 * Accepted: `2026-12-31` (the task is due at the END of that day, 23:59, so "today" is never in the past),
 * `2026-12-31 18:30` or `2026-12-31T18:30` (optionally with seconds), and `none` (only meaningful when updating: it removes the due time).
 * Refused: anything else, a date that does not exist (2026-02-30), a time already past, and a date more than 10 years away (a typo like 2062).
 * Times are on the phone's own clock and time zone.
 */
object DueDate {
    sealed class Parsed {
        /** A real moment. [dateOnly] is true when only a day was given (the moment is then 23:59 of that day). */
        data class At(val ms: Long, val dateOnly: Boolean) : Parsed()
        /** The word `none`: no due time. */
        object None : Parsed()
        data class Bad(val reason: String) : Parsed()
    }

    private val SHAPE = Regex("^(\\d{4})-(\\d{2})-(\\d{2})(?:[T ](\\d{2}):(\\d{2})(?::(\\d{2}))?)?$")
    private val SHOWN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    const val MAX_YEARS_AHEAD = 10

    fun parse(text: String, nowMs: Long, zone: ZoneId, what: String = "due time"): Parsed {
        val orNone = if (what == "due time") " (or none)" else ""
        val t = text.trim()
        if (t.equals("none", ignoreCase = true)) return Parsed.None
        val m = SHAPE.matchEntire(t) ?: return Parsed.Bad("The $what '$t' is not understood. Write 2026-12-31 or 2026-12-31 18:30$orNone.")
        val dateOnly = m.groupValues[4].isEmpty()
        val moment: LocalDateTime = try {
            val date = LocalDate.of(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
            if (dateOnly) LocalDateTime.of(date, LocalTime.of(23, 59))
            else LocalDateTime.of(date, LocalTime.of(m.groupValues[4].toInt(), m.groupValues[5].toInt(), m.groupValues[6].ifEmpty { "0" }.toInt()))
        } catch (e: DateTimeException) {
            return Parsed.Bad("The $what '$t' is not a real date and time.")
        }
        val ms = moment.atZone(zone).toInstant().toEpochMilli()
        if (ms < nowMs) return Parsed.Bad("The $what ${show(ms, zone)} is in the past. Use now or a later time.")
        val limit = java.time.Instant.ofEpochMilli(nowMs).atZone(zone).plusYears(MAX_YEARS_AHEAD.toLong()).toInstant().toEpochMilli()
        if (ms > limit) return Parsed.Bad("The $what ${show(ms, zone)} is more than $MAX_YEARS_AHEAD years away. Is the year right?")
        return Parsed.At(ms, dateOnly)
    }

    /** `2026-12-31 18:30` on the phone's clock. */
    fun show(ms: Long, zone: ZoneId): String = SHOWN.format(java.time.Instant.ofEpochMilli(ms).atZone(zone))
}
