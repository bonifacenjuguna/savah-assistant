package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.calendar.CalResult
import savah.assistant.calendar.CalendarMessages
import savah.assistant.calendar.EventRules
import savah.assistant.data.TaskRules

/**
 * Roadmap Step 2.4: adds an event to the phone's calendar (the one the Calendar app shows). MEDIUM risk: it changes the person's calendar.
 * Refused: an empty title, a start in the past, an end before the start, and the same event twice (same title and start) unless `allow_duplicate`.
 * An event that overlaps another one is still added, and the message names what it overlaps.
 */
class CreateEventTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "create_event",
        description = "Adds an event to the phone's calendar. start is 2026-12-31 (all-day) or 2026-12-31 18:30. Without end a timed event lasts 60 minutes.",
        args = listOf(
            ArgSpec("title", ArgType.STRING, "Name of the event", maxLength = EventRules.MAX_TITLE),
            ArgSpec("start", ArgType.STRING, "Start: 2026-12-31 (all-day event) or 2026-12-31 18:30", maxLength = 30),
            ArgSpec("end", ArgType.STRING, "End: date and time after the start, or for all-day the last day (optional)", required = false, maxLength = 30),
            ArgSpec("location", ArgType.STRING, "Where (optional)", required = false, maxLength = EventRules.MAX_LOCATION),
            ArgSpec("notes", ArgType.STRING, "More detail (optional)", required = false, maxLength = EventRules.MAX_NOTES),
            ArgSpec("allow_duplicate", ArgType.BOOLEAN, "True to add it even when the same title already starts at that time (default false)", required = false)
        ),
        risk = RiskLevel.MEDIUM,
        expect = "The event appears in the phone's calendar app."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        val zone = data.zone
        val parsed = EventRules.parse(
            (args["title"] as? String).orEmpty(), (args["start"] as? String).orEmpty(), args["end"] as? String,
            (args["location"] as? String).orEmpty(), (args["notes"] as? String).orEmpty(), data.nowMs(), zone
        )
        val event = when (parsed) {
            is EventRules.Parsed.Bad -> return@withContext ToolResult.Failure(parsed.reason)
            is EventRules.Parsed.Ok -> parsed.event
        }
        val calendar = data.calendar
        if (!calendar.canWrite()) return@withContext ToolResult.Failure(CalendarMessages.DENIED)

        val nearby = when (val r = calendar.between(event.startMs, event.endMs)) {
            is CalResult.Ok -> r.value
            else -> return@withContext ToolResult.Failure(CalendarMessages.problem(r))
        }
        val same = nearby.firstOrNull { it.startMs == event.startMs && it.allDay == event.allDay && TaskRules.sameTitle(it.title, event.title) }
        if (same != null && args["allow_duplicate"] != true) {
            return@withContext ToolResult.Failure("An event named '${same.title}' already starts then (#${same.id}). Nothing was added. Use allow_duplicate=true to add it anyway.")
        }
        val clashes = if (event.allDay) emptyList() else nearby.filter { !it.allDay && it.startMs < event.endMs && event.startMs < it.endMs }

        when (val r = calendar.insert(event)) {
            is CalResult.Ok -> {
                val clash = if (clashes.isEmpty()) "" else " Overlaps: " + clashes.joinToString(", ") { "'${it.title}'" } + "."
                ToolResult.Success(
                    "Added event #${r.value}: ${event.title} (${EventRules.span(event.startMs, event.endMs, event.allDay, zone)}).$clash",
                    mapOf("id" to r.value, "title" to event.title, "start_ms" to event.startMs)
                )
            }
            else -> ToolResult.Failure(CalendarMessages.problem(r))
        }
    }

    /** Reads the event back from the calendar: same title and start time as reported. */
    override suspend fun verify(args: Map<String, Any?>, result: ToolResult.Success): Verification = withContext(Dispatchers.IO) {
        val id = result.data["id"] as? Long ?: return@withContext Verification.NotChecked("The result has no event number.")
        when (val r = data.calendar.get(id)) {
            is CalResult.Ok ->
                if (r.value != null && r.value.title == result.data["title"] && r.value.startMs == result.data["start_ms"]) Verification.Verified("Event #$id is in the phone's calendar.")
                else Verification.NotVerified("Event #$id was not found in the calendar after it was added.")
            else -> Verification.NotChecked(CalendarMessages.problem(r))
        }
    }
}
