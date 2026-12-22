package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Free and total storage. */
class StorageStatusTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "storage_status",
        description = "Tells free and total storage.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "The result shows free space."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.storage())
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
