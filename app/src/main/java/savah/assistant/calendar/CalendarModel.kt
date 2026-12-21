package savah.assistant.calendar

/*
 * Roadmap Step 2.4: what Savah knows about the phone's calendar. Plain Kotlin, no Android: the real calendar is behind
 * [CalendarAccess] (AndroidCalendarAccess.kt) and the unit tests use a pretend one.
 *
 * Android's rule for all-day events: the start and the end are midnight UTC (not local midnight), and the end is the
 * midnight AFTER the last day. [CalEvent] and [NewEvent] keep exactly that, so nothing is converted on the way in or out.
 */

/** One event read from the calendar. */
data class CalEvent(
    val id: Long,
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val allDay: Boolean,
    val location: String = ""
)

/** One event to write. [startMs] and [endMs] follow the all-day rule above when [allDay] is true. */
data class NewEvent(
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val allDay: Boolean,
    val location: String = "",
    val notes: String = ""
)

/** How a calendar question ended. Denied and NoCalendar are normal answers (the person can fix them), not crashes. */
sealed class CalResult<out T> {
    data class Ok<T>(val value: T) : CalResult<T>()
    object Denied : CalResult<Nothing>()
    object NoCalendar : CalResult<Nothing>()
    data class Failed(val reason: String) : CalResult<Nothing>()
}

/** The calendar behind the tools and the Today screen. Every method may block: call it off the main thread. */
interface CalendarAccess {
    fun canRead(): Boolean
    fun canWrite(): Boolean
    fun insert(event: NewEvent): CalResult<Long>
    /** Events that touch the time from [fromMs] to [toMs] (a little extra on each side is allowed: callers filter with [EventRules.occursOn]). */
    fun between(fromMs: Long, toMs: Long): CalResult<List<CalEvent>>
    fun get(id: Long): CalResult<CalEvent?>
}

/** One writable calendar on the phone, as the provider describes it. */
data class CalendarRow(val id: Long, val primary: Boolean, val visible: Boolean, val sync: Boolean)

object CalendarPicker {
    /** The calendar a new event goes into: visible first, then the primary one, then one that syncs, then the lowest id. Null when there is none. */
    fun choose(rows: List<CalendarRow>): Long? =
        rows.sortedWith(compareBy({ !it.visible }, { !it.primary }, { !it.sync }, { it.id })).firstOrNull()?.id
}

/** The sentences the person reads when the calendar cannot be used. */
object CalendarMessages {
    const val DENIED = "Calendar permission is off. Open Menu > Plan > Today and tap Allow calendar (or run scripts\\setup_adb.ps1)."
    const val NO_CALENDAR = "The phone has no calendar that can be written to. Open the Calendar app once and add an account or a local calendar."

    fun problem(r: CalResult<*>): String = when (r) {
        is CalResult.Denied -> DENIED
        is CalResult.NoCalendar -> NO_CALENDAR
        is CalResult.Failed -> "The calendar could not be used: ${r.reason}"
        is CalResult.Ok -> ""
    }
}
