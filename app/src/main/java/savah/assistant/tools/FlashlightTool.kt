package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Torch on or off. */
class FlashlightTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "flashlight",
        description = "Turns the torch on or off.",
        args = listOf(ArgSpec("state", ArgType.STRING, "on or off", allowed = listOf("on", "off"))),
        risk = RiskLevel.MEDIUM,
        expect = "The torch changes."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.torch(args["state"] == "on"))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
