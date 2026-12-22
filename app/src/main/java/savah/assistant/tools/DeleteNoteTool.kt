package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Deletes a note, after your yes. */
class DeleteNoteTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "delete_note",
        description = "Deletes a note for good.",
        args = listOf(ArgSpec("id", ArgType.INTEGER, "The note number", min = 1.0, max = 1000000000.0)),
        risk = RiskLevel.HIGH,
        expect = "The note is gone."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val id = args["id"] as Long
            if (data.notes.list().none { it.id == id }) ToolResult.Failure("There is no note #$id.")
            else { data.notes.delete(id); ToolResult.Success("Note #$id deleted.") }
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
