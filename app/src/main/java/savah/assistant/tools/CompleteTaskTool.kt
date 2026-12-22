package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Tick a task. */
class CompleteTaskTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "complete_task",
        description = "Ticks a task as done.",
        args = listOf(ArgSpec("id", ArgType.INTEGER, "Task number", min = 1.0, max = 1000000000.0)),
        risk = RiskLevel.MEDIUM,
        expect = "The task is done."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val id = args["id"] as Long
            if (data.tasks.list().none { it.id == id }) ToolResult.Failure("There is no task #$id.")
            else { data.tasks.setDone(id, true); ToolResult.Success("Task #$id done.") }
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
