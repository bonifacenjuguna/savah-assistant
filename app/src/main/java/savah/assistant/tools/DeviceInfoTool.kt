package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Phone model and uptime. */
class DeviceInfoTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "device_info",
        description = "Model, Android version and uptime.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "The phone does it or says why not."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.deviceInfo())
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
