package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Waiting reminders. */
class ListRemindersTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "list_reminders",
        description = "Lists the waiting reminders with their numbers.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "The result lists them."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val waiting = data.reminders.all().filter { !it.done }
            ToolResult.Success(if (waiting.isEmpty()) "No waiting reminders." else waiting.take(30).joinToString("\n") { "#${it.id} ${it.title}, ${savah.assistant.data.DueDate.show(it.remindAt, data.zone)}" }, historyMessage = "${waiting.size} reminder(s)")
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
