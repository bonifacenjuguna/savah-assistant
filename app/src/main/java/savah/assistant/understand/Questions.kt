package savah.assistant.understand

import savah.assistant.calendar.CalEvent
import savah.assistant.calendar.EventRules
import savah.assistant.data.NoteEntity
import savah.assistant.data.ReminderEntity
import savah.assistant.data.TaskEntity
import savah.assistant.lists.ListBook
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Questions about the person's own tasks, notes, reminders, events and lists, answered offline. */
object Questions {
    sealed class Query {
        data class OnDays(val from: LocalDate, val days: Int, val free: Boolean) : Query()
        data class Count(val what: String) : Query()
        object NextReminder : Query()
        data class When(val words: String) : Query()
        data class Notes(val words: String) : Query()
        data class Listed(val item: String, val list: String) : Query()
    }

    /** What the answer may look at. [events] is null when the calendar could not be read. */
    class Facts(
        val tasks: List<TaskEntity>, val notes: List<NoteEntity>, val reminders: List<ReminderEntity>,
        val events: List<CalEvent>?, val items: List<ListBook.Item>, val nowMs: Long, val zone: ZoneId
    )

    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)
    private val day = listOf(
        rx("""what(?:'s| is) (due|on|happening|planned)(?: on| for)? (.+)"""),
        rx("""what (?:do i have|have i got)( due| on| planned)?(?: on| for)? (.+)"""),
        rx("""(?:do i have|is there) (?:anything|something)( due| on| planned| happening)?(?: on| for)? (.+)"""),
        rx("""am i (free|busy)(?: on)? (.+)""")
    )
    private val count = rx("""how many (?:open |pending )?(tasks|notes|reminders)(?: do i have| have i got| are (?:there|left|open))?""")
    private val next = rx("""(?:when(?:'s| is)|what(?:'s| is)) my next reminder""")
    private val whenIs = rx("""when (?:is my|do i (?:have to|need to)|should i) (.+)""")
    private val noted = rx("""(?:did i (?:note|write)(?: down)?(?: anything| something)?|what did i (?:note|write)(?: down)?|do i have (?:a |any )?notes?) (?:about|on) (.+)""")
    private val listed = rx("""(?:is|are) (.+?) on (?:my |the )?(\p{L}+) list""")

    fun parse(input: String, today: LocalDate): Query? {
        val s = input.replace('’', '\'').replace(Regex("\\s+"), " ").trim().trimEnd('.', '!', '?', ' ')
        if (next.matches(s)) return Query.NextReminder
        count.matchEntire(s)?.let { return Query.Count(it.groupValues[1].lowercase()) }
        noted.matchEntire(s)?.let { return Query.Notes(it.groupValues[1]) }
        listed.matchEntire(s)?.let { return Query.Listed(it.groupValues[1], ListBook.listName(it.groupValues[2])) }
        whenIs.matchEntire(s)?.let { return Query.When(it.groupValues[1]) }
        for (r in day) {
            val m = r.matchEntire(s) ?: continue
            val kind = m.groupValues[1].trim().lowercase()
            val said = m.groupValues[2].trim().lowercase()
            val week = said == "this week" || said == "next week"
            // "today" and "this week" already mean the briefing and the week view, unless asked what is due or free.
            if ((said == "today" || week) && kind != "due" && kind != "free" && kind != "busy") return null
            val from = if (said == "this week") today else DateWords.day(said, today) ?: return null
            return Query.OnDays(from, if (week) 7 else 1, kind == "free" || kind == "busy")
        }
        return null
    }

    private val dayText = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    private val timeText = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)
    private fun words(text: String) = text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 1 && it !in setOf("my", "the", "to", "an", "of") }
    private fun has(text: String, wanted: List<String>) = text.lowercase().let { t -> wanted.all { it in t } }

    fun answer(q: Query, f: Facts): String {
        fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(f.zone)
        fun stamp(ms: Long) = at(ms).let { "${it.format(dayText)} at ${it.format(timeText)}" }
        val open = f.tasks.filter { !it.done }
        val waiting = f.reminders.filter { !it.done && it.remindAt >= f.nowMs }.sortedBy { it.remindAt }
        return when (q) {
            is Query.OnDays -> {
                val lines = (0L until q.days).flatMap { n ->
                    val d = q.from.plusDays(n)
                    val prefix = if (q.days > 1) "${d.format(dayText)}: " else ""
                    f.events.orEmpty().filter { EventRules.occursOn(it, d, f.zone) }.sortedBy { it.startMs }
                        .map { "$prefix${if (it.allDay) "All day" else at(it.startMs).format(timeText)} ${it.title}" } +
                        open.filter { t -> t.dueAt?.let { at(it).toLocalDate() == d } == true }.map { "${prefix}Task: ${it.title}" } +
                        waiting.filter { at(it.remindAt).toLocalDate() == d }.map { "${prefix}Reminder ${at(it.remindAt).format(timeText)}: ${it.title}" }
                }
                val span = if (q.days > 1) "that week" else "on ${q.from.format(dayText)}"
                val note = if (f.events == null) "\n(The calendar could not be read.)" else ""
                if (lines.isEmpty()) (if (q.free) "Yes, you look free $span." else "Nothing $span.") + note
                else (if (q.free) "Not completely. " else "") + "${lines.size} thing(s) $span:\n" + lines.take(30).joinToString("\n") + note
            }
            is Query.Count -> when (q.what) {
                "tasks" -> "${open.size} open task(s)."
                "notes" -> "${f.notes.size} note(s)."
                else -> "${waiting.size} reminder(s) waiting."
            }
            Query.NextReminder -> waiting.firstOrNull()?.let { "${it.title}: ${stamp(it.remindAt)}." } ?: "No reminders are waiting."
            is Query.When -> {
                val w = words(q.words)
                if (w.isEmpty()) return "Say what you are looking for."
                val hits = waiting.filter { has(it.title, w) }.map { "Reminder: ${it.title}, ${stamp(it.remindAt)}" } +
                    open.filter { has(it.title, w) }.map { "Task: ${it.title}, " + (it.dueAt?.let { d -> "due ${stamp(d)}" } ?: "no due date") } +
                    f.events.orEmpty().filter { it.endMs >= f.nowMs && has(it.title, w) }.sortedBy { it.startMs }.map { "Event: ${it.title}, ${stamp(it.startMs)}" }
                if (hits.isEmpty()) "I found nothing about \"${q.words}\"." else hits.take(5).joinToString("\n")
            }
            is Query.Notes -> {
                val w = words(q.words)
                val hits = if (w.isEmpty()) emptyList() else f.notes.filter { has(it.title + " " + it.body, w) }
                if (hits.isEmpty()) "No note mentions \"${q.words}\"." else hits.take(5).joinToString("\n") { "${it.title}: ${it.body.take(120)}" }
            }
            is Query.Listed -> f.items.firstOrNull { it.list == q.list && it.name.equals(q.item.trim(), ignoreCase = true) }
                ?.let { if (it.done) "It was on your ${q.list} list and is ticked off." else "Yes, ${it.name} is on your ${q.list} list." }
                ?: "No, ${q.item} is not on your ${q.list} list."
        }
    }
}
