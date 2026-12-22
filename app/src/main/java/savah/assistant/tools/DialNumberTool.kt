package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Dialler, you press call. */
class DialNumberTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "dial_number",
        description = "Opens the dialler. You press call.",
        args = listOf(ArgSpec("number", ArgType.STRING, "Phone number", maxLength = 30)),
        risk = RiskLevel.MEDIUM,
        expect = "The phone does it or says why not."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.dial(args["number"] as String))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
