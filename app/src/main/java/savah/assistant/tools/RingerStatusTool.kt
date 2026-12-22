package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Silent, vibrate or normal. */
class RingerStatusTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "ringer_status",
        description = "Tells the ringer mode and volume.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "The phone does it or says why not."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.ringer())
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
