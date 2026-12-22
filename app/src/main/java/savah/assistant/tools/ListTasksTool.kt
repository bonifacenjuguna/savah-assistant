package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Open tasks with numbers. */
class ListTasksTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "list_tasks",
        description = "Lists the open tasks with their numbers.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "The result lists them."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val open = data.tasks.list().filter { !it.done }
            ToolResult.Success(if (open.isEmpty()) "No open tasks." else open.take(30).joinToString("\n") { "#${it.id} ${it.title}" }, historyMessage = "${open.size} open task(s)")
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
