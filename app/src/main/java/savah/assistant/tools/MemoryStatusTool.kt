package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Free memory. */
class MemoryStatusTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "memory_status",
        description = "Tells free memory.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "The phone does it or says why not."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.memory())
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
