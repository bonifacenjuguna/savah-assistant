package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Today in one message. */
class DailyBriefingTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "daily_briefing",
        description = "One summary of today: events, tasks and reminders.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "The result describes today."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val zone = data.zone
            val now = data.nowMs()
            val day = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val found = runCatching { data.calendar.between(from, to) }.getOrNull()
            val events = when (found) { is savah.assistant.calendar.CalResult.Ok -> found.value; else -> emptyList() }
            val plan = savah.assistant.calendar.DayPlanner.build(day, zone, now, data.tasks.list(), data.reminders.all(), events)
            val items = (plan.overdue + plan.allDay + plan.timed + plan.dueToday).filter { !it.done }.take(20)
            val note = if (found is savah.assistant.calendar.CalResult.Ok) "" else "\n(Calendar events could not be read.)"
            ToolResult.Success(plan.summary() + items.joinToString("") { "\n- ${it.title}" } + note, historyMessage = plan.summary())
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
