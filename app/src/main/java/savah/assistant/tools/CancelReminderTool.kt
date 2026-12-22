package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Removes a reminder. */
class CancelReminderTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "cancel_reminder",
        description = "Removes a reminder and its alarm.",
        args = listOf(ArgSpec("id", ArgType.INTEGER, "The reminder number", min = 1.0, max = 1000000000.0)),
        risk = RiskLevel.MEDIUM,
        expect = "The reminder is gone."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val id = args["id"] as Long
            if (data.reminders.all().none { it.id == id }) ToolResult.Failure("There is no reminder #$id.")
            else { data.cancelReminder(id); ToolResult.Success("Reminder #$id removed.") }
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
