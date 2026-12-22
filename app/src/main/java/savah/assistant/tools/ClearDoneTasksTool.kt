package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Delete finished tasks, after your yes. */
class ClearDoneTasksTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "clear_done_tasks",
        description = "Deletes all finished tasks.",
        args = listOf(),
        risk = RiskLevel.HIGH,
        expect = "Finished tasks are gone."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success("Deleted ${data.tasks.clearDone()} finished task(s).")
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
