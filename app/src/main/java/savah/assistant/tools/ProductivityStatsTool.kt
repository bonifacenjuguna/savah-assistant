package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Task and note statistics. */
class ProductivityStatsTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "productivity_stats",
        description = "Counts of tasks, notes and reminders.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "The counts."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val tasks = data.tasks.list()
            val done = tasks.count { it.done }
            val late = tasks.count { t -> !t.done && t.dueAt?.let { it < data.nowMs() } == true }
            ToolResult.Success("Tasks: ${tasks.size - done} open, $done done, $late overdue. Notes: ${data.notes.list().size}. Waiting reminders: ${data.reminders.all().count { !it.done }}.")
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
