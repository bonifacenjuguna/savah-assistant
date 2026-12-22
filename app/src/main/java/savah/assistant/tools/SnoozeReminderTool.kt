package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Snooze a reminder. */
class SnoozeReminderTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "snooze_reminder",
        description = "Moves a reminder to later.",
        args = listOf(ArgSpec("id", ArgType.INTEGER, "Reminder number", min = 1.0, max = 1000000000.0), ArgSpec("minutes", ArgType.INTEGER, "1 to 10080", min = 1.0, max = 10080.0)),
        risk = RiskLevel.MEDIUM,
        expect = "The reminder has a new time."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val id = args["id"] as Long
            val old = data.reminders.get(id)
            if (old == null) ToolResult.Failure("There is no reminder #$id.")
            else {
                val at = data.nowMs() + (args["minutes"] as Long) * 60_000L
                val fresh = data.reminders.insert(savah.assistant.data.ReminderEntity(title = old.title, remindAt = at, createdAt = data.nowMs()))
                data.schedule(fresh, at)
                data.cancelReminder(id)
                ToolResult.Success("Snoozed to ${savah.assistant.data.DueDate.show(at, data.zone)} as #$fresh.")
            }
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
