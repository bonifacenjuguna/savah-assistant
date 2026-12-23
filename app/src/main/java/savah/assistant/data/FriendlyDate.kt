package savah.assistant.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * A date and time as a person says it, for screens only: "today, 18:30", "tomorrow, 09:00", "Tue 5 Jan, 23:59".
 * The year is shown only when it is not this year. Tools keep using [DueDate.show], whose form they can read back.
 */
object FriendlyDate {
    fun show(ms: Long, nowMs: Long, zone: ZoneId, locale: Locale = Locale.getDefault()): String {
        val at = Instant.ofEpochMilli(ms).atZone(zone)
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val day = when (ChronoUnit.DAYS.between(today, at.toLocalDate())) {
            0L -> "today"
            1L -> "tomorrow"
            -1L -> "yesterday"
            else -> DateTimeFormatter.ofPattern(if (at.year == today.year) "EEE d MMM" else "EEE d MMM yyyy", locale).format(at)
        }
        return day + ", " + DateTimeFormatter.ofPattern("HH:mm", locale).format(at)
    }
}
