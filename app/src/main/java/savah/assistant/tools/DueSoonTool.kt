package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DueSoonTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "tasks_due_soon",
        description = "Open tasks due within some days.",
        args = listOf(ArgSpec("days", ArgType.INTEGER, "Days ahead", min = 1.0, max = 365.0)),
        risk = RiskLevel.LOW,
        expect = "The answer is shown."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val a = args
            val end = data.nowMs() + (a["days"] as Number).toLong() * 86_400_000
            val l = data.tasks.list().filter { !it.done && it.dueAt != null && it.dueAt in data.nowMs()..end }.sortedBy { it.dueAt }
            ToolResult.Success(run { if (l.isEmpty()) "Nothing is due" else l.joinToString("\n") { "#${it.id} ${it.title}" + (it.dueAt?.let { d -> ", due " + savah.assistant.data.DueDate.show(d, data.zone) } ?: "") } })
        } catch (e: Exception) {
            ToolResult.Failure(e.message ?: "Could not read the input.")
        }
    }
}
