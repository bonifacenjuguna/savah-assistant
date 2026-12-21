package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.calendar.CalResult
import savah.assistant.calendar.CalendarMessages
import savah.assistant.calendar.EventRules
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException

/** Roadmap Step 2.4: reads events from the phone's calendar. LOW risk: changes nothing. No events is a normal answer. */
class ListEventsTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "list_events",
        description = "Lists calendar events from a date (default today) for 1 to 14 days. Changes nothing.",
        args = listOf(
            ArgSpec("date", ArgType.STRING, "First day, 2026-12-31 (default today)", required = false, maxLength = 10),
            ArgSpec("days", ArgType.INTEGER, "How many days (1 to 14, default 1)", required = false, min = 1.0, max = 14.0)
        ),
        risk = RiskLevel.LOW,
        expect = "The result lists the events of those days."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        val zone = data.zone
        val first = try {
            (args["date"] as? String)?.let { LocalDate.parse(it.trim()) } ?: Instant.ofEpochMilli(data.nowMs()).atZone(zone).toLocalDate()
        } catch (e: DateTimeParseException) {
            return@withContext ToolResult.Failure("The date '${args["date"]}' is not understood. Write 2026-12-31.")
        }
        val days = ((args["days"] as? Long) ?: 1L).toInt()
        val last = first.plusDays(days - 1L)
        val from = first.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = last.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val found = when (val r = data.calendar.between(from, to)) {
            is CalResult.Ok -> r.value
            else -> return@withContext ToolResult.Failure(CalendarMessages.problem(r))
        }
        val mine = found
            .filter { e -> (0 until days).any { EventRules.occursOn(e, first.plusDays(it.toLong()), zone) } }
            .distinctBy { it.id to it.startMs }
            .sortedWith(compareBy({ it.startMs }, { it.title }))
        val range = if (days == 1) "$first" else "$first to $last"
        if (mine.isEmpty()) return@withContext ToolResult.Success("No events on $range.", mapOf("count" to 0))
        val shown = mine.take(MAX_LINES)
        val lines = shown.joinToString("\n") { e ->
            "#${e.id} ${EventRules.span(e.startMs, e.endMs, e.allDay, zone)}  ${e.title}" + if (e.location.isNotEmpty()) " @ ${e.location}" else ""
        }
        val more = if (mine.size > shown.size) "\n... and ${mine.size - shown.size} more." else ""
        ToolResult.Success("${mine.size} event(s) on $range:\n$lines$more", mapOf("count" to mine.size))
    }

    private companion object { const val MAX_LINES = 30 }
}
