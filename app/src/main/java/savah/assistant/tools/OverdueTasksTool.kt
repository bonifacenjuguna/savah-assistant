package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OverdueTasksTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "overdue_tasks",
        description = "Open tasks whose due time has passed.",
        args = emptyList(),
        risk = RiskLevel.LOW,
        expect = "The answer is shown."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val a = args
            val l = data.tasks.list().filter { !it.done && it.dueAt != null && it.dueAt < data.nowMs() }
            ToolResult.Success(run { if (l.isEmpty()) "Nothing is overdue" else l.joinToString("\n") { "#${it.id} ${it.title}" + (it.dueAt?.let { d -> ", due " + savah.assistant.data.DueDate.show(d, data.zone) } ?: "") } })
        } catch (e: Exception) {
            ToolResult.Failure(e.message ?: "Could not read the input.")
        }
    }
}
