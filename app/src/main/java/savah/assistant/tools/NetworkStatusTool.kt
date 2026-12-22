package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Wi-Fi, mobile data or offline. */
class NetworkStatusTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "network_status",
        description = "Tells how the phone is connected.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "The result names the connection."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.network())
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
