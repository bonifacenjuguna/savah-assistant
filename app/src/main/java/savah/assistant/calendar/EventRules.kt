package savah.assistant.calendar

import savah.assistant.data.DueDate
import savah.assistant.data.TaskRules
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * Step 2.4: how an event is written in a tool call, and which day an event belongs to.
 *
 * `start` is `2026-12-31` (an ALL-DAY event) or `2026-12-31 18:30` (a timed event). `end` is optional:
 * for a timed event it is a date and time after the start (without it the event lasts 60 minutes);
 * for an all-day event it is the LAST day, written as a date (without it the event is one day).
 * Past starts, impossible dates, an end before the start, a timed event over 7 days and an all-day event over 30 days are refused.
 */
object EventRules {
    const val MAX_TITLE = 200
    const val MAX_LOCATION = 200
    const val MAX_NOTES = 2000
    const val DEFAULT_MINUTES = 60L
    const val MAX_TIMED_DAYS = 7L
    const val MAX_ALL_DAY_DAYS = 30L
    private const val MINUTE = 60_000L
    private const val DAY = 24 * 60 * MINUTE

    sealed class Parsed {
        data class Ok(val event: NewEvent) : Parsed()
        data class Bad(val reason: String) : Parsed()
    }

    fun parse(title: String, start: String, end: String?, location: String, notes: String, nowMs: Long, zone: ZoneId): Parsed {
        val t = TaskRules.normalizeTitle(title)
        if (t.isEmpty()) return Parsed.Bad("An event needs a title.")
        if (t.length > MAX_TITLE) return Parsed.Bad("The title is too long (at most $MAX_TITLE characters).")
        val place = TaskRules.normalizeTitle(location)
        if (place.length > MAX_LOCATION) return Parsed.Bad("The location is too long (at most $MAX_LOCATION characters).")
        val text = notes.trim()
        if (text.length > MAX_NOTES) return Parsed.Bad("The notes are too long (at most $MAX_NOTES characters).")

        val s = when (val p = DueDate.parse(start, nowMs, zone, "start")) {
            is DueDate.Parsed.Bad -> return Parsed.Bad(p.reason)
            is DueDate.Parsed.None -> return Parsed.Bad("The start must be a date (2026-12-31) or a date and time (2026-12-31 18:30).")
            is DueDate.Parsed.At -> p
        }
        return if (s.dateOnly) allDay(t, s, end, place, text, nowMs, zone) else timed(t, s, end, place, text, nowMs, zone)
    }

    private fun allDay(title: String, s: DueDate.Parsed.At, end: String?, place: String, notes: String, nowMs: Long, zone: ZoneId): Parsed {
        val first = Instant.ofEpochMilli(s.ms).atZone(zone).toLocalDate()
        var last = first
        if (end != null) {
            val e = when (val p = DueDate.parse(end, nowMs, zone, "end")) {
                is DueDate.Parsed.Bad -> return Parsed.Bad(p.reason)
                is DueDate.Parsed.None -> return Parsed.Bad("The end must be a date (2026-12-31).")
                is DueDate.Parsed.At -> p
            }
            if (!e.dateOnly) return Parsed.Bad("An all-day event needs an end written as a date only (2026-12-31), or no end.")
            last = Instant.ofEpochMilli(e.ms).atZone(zone).toLocalDate()
            if (last.isBefore(first)) return Parsed.Bad("The end day is before the start day.")
            if (last.toEpochDay() - first.toEpochDay() + 1 > MAX_ALL_DAY_DAYS) return Parsed.Bad("An all-day event can last at most $MAX_ALL_DAY_DAYS days.")
        }
        return Parsed.Ok(NewEvent(title, utcMidnight(first), utcMidnight(last.plusDays(1)), true, place, notes))
    }

    private fun timed(title: String, s: DueDate.Parsed.At, end: String?, place: String, notes: String, nowMs: Long, zone: ZoneId): Parsed {
        var endMs = s.ms + DEFAULT_MINUTES * MINUTE
        if (end != null) {
            val e = when (val p = DueDate.parse(end, nowMs, zone, "end")) {
                is DueDate.Parsed.Bad -> return Parsed.Bad(p.reason)
                is DueDate.Parsed.None -> return Parsed.Bad("The end must be a date and time (2026-12-31 19:30).")
                is DueDate.Parsed.At -> p
            }
            if (e.dateOnly) return Parsed.Bad("The start has a time, so the end needs a time too (2026-12-31 19:30).")
            endMs = e.ms
        }
        if (endMs <= s.ms) return Parsed.Bad("The end must be after the start.")
        if (endMs - s.ms > MAX_TIMED_DAYS * DAY) return Parsed.Bad("A timed event can last at most $MAX_TIMED_DAYS days. Use an all-day event for longer.")
        return Parsed.Ok(NewEvent(title, s.ms, endMs, false, place, notes))
    }

    private fun utcMidnight(d: LocalDate): Long = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    /** True when [e] takes place on [day] (a day on the phone's clock). All-day events belong to their UTC dates, as Android stores them. */
    fun occursOn(e: CalEvent, day: LocalDate, zone: ZoneId): Boolean {
        if (e.allDay) {
            val first = Instant.ofEpochMilli(e.startMs).atZone(ZoneOffset.UTC).toLocalDate()
            var after = Instant.ofEpochMilli(e.endMs).atZone(ZoneOffset.UTC).toLocalDate()
            if (!after.isAfter(first)) after = first.plusDays(1)
            return !day.isBefore(first) && day.isBefore(after)
        }
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return if (e.endMs <= e.startMs) e.startMs in from until to else e.startMs < to && e.endMs > from
    }

    /** True when two timed events share some time. One that ends exactly when the next begins does not overlap it. */
    fun overlap(a: CalEvent, b: CalEvent): Boolean = !a.allDay && !b.allDay && a.startMs < b.endMs && b.startMs < a.endMs

    /** `2026-12-31 18:30 to 19:30`, `2026-12-31 (all day)` or `2026-12-30 to 2026-12-31 (all day)`. */
    fun span(startMs: Long, endMs: Long, allDay: Boolean, zone: ZoneId): String {
        if (allDay) {
            val first = Instant.ofEpochMilli(startMs).atZone(ZoneOffset.UTC).toLocalDate()
            var last = Instant.ofEpochMilli(endMs).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1)
            if (last.isBefore(first)) last = first
            return if (last == first) "$first (all day)" else "$first to $last (all day)"
        }
        val from = DueDate.show(startMs, zone)
        val to = DueDate.show(endMs, zone)
        return if (from.substring(0, 10) == to.substring(0, 10)) "$from to ${to.substring(11)}" else "$from to $to"
    }
}
