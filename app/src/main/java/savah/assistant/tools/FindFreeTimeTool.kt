package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Free time finder. */
class FindFreeTimeTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "find_free_time",
        description = "Finds free gaps today between 08:00 and 20:00.",
        args = listOf(ArgSpec("minutes", ArgType.INTEGER, "Length needed, 15 to 480", min = 15.0, max = 480.0)),
        risk = RiskLevel.LOW,
        expect = "The free gaps."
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
            val need = (args["minutes"] as Long) * 60_000L
            val end = today.atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
            var from = maxOf(now, today.atTime(8, 0).atZone(zone).toInstant().toEpochMilli())
            val gaps = ArrayList<String>()
            fun clock(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().withSecond(0).withNano(0).toString()
            fun add(a: Long, b: Long) { if (b - a >= need) gaps += "${clock(a)} to ${clock(b)}" }
            plan(today).timed.filter { it.kind == savah.assistant.calendar.PlanKind.EVENT }.sortedBy { it.startMs ?: 0L }.forEach {
                val a = it.startMs ?: return@forEach
                add(from, minOf(a, end))
                from = maxOf(from, it.endMs ?: a)
            }
            add(from, end)
            ToolResult.Success(if (gaps.isEmpty()) "No free gap that long today." else "Free: " + gaps.joinToString(", "))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
