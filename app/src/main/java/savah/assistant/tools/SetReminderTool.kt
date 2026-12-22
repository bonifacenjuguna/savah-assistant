package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.data.DueDate
import savah.assistant.data.ReminderEntity

/** Roadmap Step 2.3: saves a reminder and sets its alarm. */
class SetReminderTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "set_reminder",
        description = "Shows a notification at a date and time, written 2026-12-31 18:30.",
        args = listOf(
            ArgSpec("title", ArgType.STRING, "What to remind about", maxLength = 200),
            ArgSpec("at", ArgType.STRING, "Date and time", maxLength = 30)
        ),
        risk = RiskLevel.MEDIUM,
        expect = "A notification appears at that time."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        val title = (args["title"] as? String).orEmpty().trim()
        val now = data.nowMs()
        val at = DueDate.parse(savah.assistant.brain.WhenParser.loose((args["at"] as? String).orEmpty(), now, data.zone), now, data.zone)
        when {
            title.isEmpty() -> ToolResult.Failure("The title is empty.")
            at !is DueDate.Parsed.At || at.dateOnly ->
                ToolResult.Failure("Write a future date and time, for example 2026-12-31 18:30.")
            else -> {
                val id = data.reminders.insert(ReminderEntity(title = title, remindAt = at.ms, createdAt = now))
                val exact = data.schedule(id, at.ms)
                val note = if (exact) "" else " (may be late: exact alarms are off)"
                ToolResult.Success("Reminder #$id set for ${DueDate.show(at.ms, data.zone)}$note", mapOf("id" to id))
            }
        }
    }
}
