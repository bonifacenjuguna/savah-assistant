package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Battery level and charging. */
class BatteryStatusTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "battery_status",
        description = "Tells the battery level and whether it is charging.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "The result shows the level."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.battery())
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
