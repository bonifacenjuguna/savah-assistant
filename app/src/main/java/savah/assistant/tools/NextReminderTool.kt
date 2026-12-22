package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class NextReminderTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "next_reminder",
        description = "The next reminder that is waiting.",
        args = emptyList(),
        risk = RiskLevel.LOW,
        expect = "The answer is shown."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val a = args
            val r = data.reminders.all().filter { !it.done }.minByOrNull { it.remindAt }
            ToolResult.Success(run { if (r == null) "No reminder is waiting" else "#${r.id} ${r.title} at ${savah.assistant.data.DueDate.show(r.remindAt, data.zone)}" })
        } catch (e: Exception) {
            ToolResult.Failure(e.message ?: "Could not read the input.")
        }
    }
}
