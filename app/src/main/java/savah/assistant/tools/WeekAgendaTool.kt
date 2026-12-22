package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Seven-day overview. */
class WeekAgendaTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "week_agenda",
        description = "The next 7 days in one list.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "Seven lines, one per day."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val zone = data.zone
            val now = data.nowMs()
            val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            fun plan(day: java.time.LocalDate): savah.assistant.calendar.DayPlan {
                val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
                val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val found = runCatching { data.calendar.between(from, to) }.getOrNull()
                val events = when (found) { is savah.assistant.calendar.CalResult.Ok -> found.value; else -> throw IllegalStateException("the calendar could not be read") }
                return savah.assistant.calendar.DayPlanner.build(day, zone, now, data.tasks.list(), data.reminders.all(), events)
            }
            val lines = (0L..6L).map { val d = today.plusDays(it); "$d: ${plan(d).summary()}" }
            ToolResult.Success(lines.joinToString("\n"), historyMessage = "Week agenda")
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
