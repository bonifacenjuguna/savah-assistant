package savah.assistant.calendar

import savah.assistant.data.ReminderEntity
import savah.assistant.data.TaskEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class PlanKind { EVENT, TASK, REMINDER }

/**
 * One line of the Today screen. [startMs] is null for all-day events and for tasks due "today" without a time.
 * [clashesWith] holds the titles of timed events this one overlaps.
 */
data class PlanItem(
    val kind: PlanKind,
    val id: Long,
    val title: String,
    val startMs: Long?,
    val endMs: Long? = null,
    val done: Boolean = false,
    val clashesWith: List<String> = emptyList()
)

/** One day, merged from events, tasks and reminders. */
data class DayPlan(
    val day: LocalDate,
    val allDay: List<PlanItem>,
    val timed: List<PlanItem>,
    val dueToday: List<PlanItem>,
    val overdue: List<PlanItem>,
    val clashes: Int,
    val busyMinutes: Long
) {
    val isEmpty: Boolean get() = allDay.isEmpty() && timed.isEmpty() && dueToday.isEmpty() && overdue.isEmpty()
    val busy: Boolean get() = busyMinutes >= DayPlanner.BUSY_MINUTES

    /** One line for the top of the screen. */
    fun summary(): String {
        if (isEmpty) return "Nothing planned for this day."
        val all = allDay + timed + dueToday
        fun count(k: PlanKind, word: String): String? = all.count { it.kind == k }.takeIf { it > 0 }?.let { "$it $word${if (it == 1) "" else "s"}" }
        val parts = listOfNotNull(
            count(PlanKind.EVENT, "event"), count(PlanKind.TASK, "task"), count(PlanKind.REMINDER, "reminder"),
            overdue.size.takeIf { it > 0 }?.let { "$it overdue" },
            clashes.takeIf { it > 0 }?.let { "$it clash${if (it == 1) "" else "es"}" }
        ).toMutableList()
        if (busy) parts.add("busy day: ${busyMinutes / 60}h ${"%02d".format(busyMinutes % 60)}m of events")
        return parts.joinToString(", ")
    }
}

/** Step 2.5: puts the day together. Plain Kotlin: the screen only draws what this returns. */
object DayPlanner {
    /** A day with this much event time (8 hours, overlaps counted once) is called busy. */
    const val BUSY_MINUTES = 8 * 60L
    private val END_OF_DAY = LocalTime.of(23, 59)

    fun build(day: LocalDate, zone: ZoneId, nowMs: Long, tasks: List<TaskEntity>, reminders: List<ReminderEntity>, events: List<CalEvent>): DayPlan {
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()

        val onDay = events.filter { EventRules.occursOn(it, day, zone) }.distinctBy { it.id to it.startMs }
        val allDay = onDay.filter { it.allDay }.sortedBy { it.title.lowercase() }
            .map { PlanItem(PlanKind.EVENT, it.id, it.title, null) }

        val timedEvents = onDay.filter { !it.allDay }.sortedWith(compareBy({ it.startMs }, { it.endMs }, { it.title }))
        var clashes = 0
        val clashNames = HashMap<CalEvent, MutableList<String>>()
        for (i in timedEvents.indices) for (j in i + 1 until timedEvents.size) {
            val a = timedEvents[i]; val b = timedEvents[j]
            if (EventRules.overlap(a, b)) {
                clashes++
                clashNames.getOrPut(a) { mutableListOf() }.add(b.title)
                clashNames.getOrPut(b) { mutableListOf() }.add(a.title)
            }
        }

        val timed = mutableListOf<PlanItem>()
        timedEvents.forEach { timed.add(PlanItem(PlanKind.EVENT, it.id, it.title, it.startMs, it.endMs, clashesWith = clashNames[it].orEmpty())) }
        reminders.filter { it.remindAt in from until to }
            .forEach { timed.add(PlanItem(PlanKind.REMINDER, it.id, it.title, it.remindAt, done = it.done)) }

        val dueToday = mutableListOf<PlanItem>()
        for (t in tasks) {
            val due = t.dueAt ?: continue
            if (due !in from until to) continue
            val item = PlanItem(PlanKind.TASK, t.id, t.title, due, done = t.done)
            if (isDateOnly(due, zone)) dueToday.add(item.copy(startMs = null)) else timed.add(item)
        }
        timed.sortWith(compareBy({ it.startMs }, { it.kind.ordinal }, { it.title }))
        dueToday.sortWith(compareBy({ it.done }, { it.title.lowercase() }))

        val overdue = if (day != today) emptyList() else tasks
            .filter { !it.done && it.dueAt != null && it.dueAt < from }
            .sortedBy { it.dueAt }
            .map { PlanItem(PlanKind.TASK, it.id, it.title, it.dueAt) }

        return DayPlan(day, allDay, timed, dueToday, overdue, clashes, busyMinutes(timedEvents, from, to))
    }

    /** A task saved with only a date is due at 23:59 (see DueDate): that means "sometime today", not a time. */
    fun isDateOnly(ms: Long, zone: ZoneId): Boolean {
        val local = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime()
        return local == END_OF_DAY
    }

    private fun busyMinutes(events: List<CalEvent>, from: Long, to: Long): Long {
        var total = 0L
        var curStart = -1L
        var curEnd = -1L
        for (e in events.sortedBy { it.startMs }) {
            val s = maxOf(e.startMs, from)
            val en = minOf(e.endMs, to)
            if (en <= s) continue
            if (curEnd < 0) { curStart = s; curEnd = en }
            else if (s <= curEnd) curEnd = maxOf(curEnd, en)
            else { total += curEnd - curStart; curStart = s; curEnd = en }
        }
        if (curEnd >= 0) total += curEnd - curStart
        return total / 60_000L
    }
}
