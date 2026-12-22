package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Removes the reminders that were already shown. Waiting ones stay. */
class ClearShownRemindersTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "clear_shown_reminders",
        description = "Removes reminders that were already shown.",
        args = emptyList(),
        risk = RiskLevel.MEDIUM,
        expect = "Only waiting reminders are left."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val old = data.reminders.all().filter { it.done }
            old.forEach { data.cancelReminder(it.id) }
            ToolResult.Success("Removed ${old.size} shown reminder(s).")
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
