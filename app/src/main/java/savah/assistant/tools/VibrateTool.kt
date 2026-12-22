package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A short buzz, handy as a flow signal. */
class VibrateTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "vibrate",
        description = "Vibrates the phone.",
        args = listOf(ArgSpec("ms", ArgType.INTEGER, "How long, 50 to 2000", min = 50.0, max = 2000.0)),
        risk = RiskLevel.LOW,
        expect = "The phone vibrates."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.vibrate(args["ms"] as Long))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
