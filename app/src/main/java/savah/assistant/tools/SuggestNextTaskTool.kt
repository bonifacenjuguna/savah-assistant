package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Picks one open task: the earliest due first, then the oldest. */
class SuggestNextTaskTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "suggest_next_task",
        description = "Picks the open task to do next.",
        args = emptyList(),
        risk = RiskLevel.LOW,
        expect = "One task and why."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val t = data.tasks.list().filter { !it.done }.sortedWith(compareBy({ it.dueAt ?: Long.MAX_VALUE }, { it.createdAt })).firstOrNull()
            val due = t?.dueAt
            val why = if (due == null) "it has waited longest" else if (due < data.nowMs()) "it is overdue" else "it is due soonest"
            ToolResult.Success(if (t == null) "Nothing to do. Enjoy the break." else "Do \"${t.title}\" next, because $why.")
        } catch (e: Exception) {
            ToolResult.Failure("Could not read the tasks.")
        }
    }
}
