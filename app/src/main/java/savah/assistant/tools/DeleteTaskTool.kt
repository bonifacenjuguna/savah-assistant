package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Deletes a task, after your yes. */
class DeleteTaskTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "delete_task",
        description = "Deletes a task for good.",
        args = listOf(ArgSpec("id", ArgType.INTEGER, "The task number", min = 1.0, max = 1000000000.0)),
        risk = RiskLevel.HIGH,
        expect = "The task is gone."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val id = args["id"] as Long
            if (data.tasks.list().none { it.id == id }) ToolResult.Failure("There is no task #$id.")
            else { data.tasks.delete(id); ToolResult.Success("Task #$id deleted.") }
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
