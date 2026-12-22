package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Share sheet. */
class ShareTextTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "share_text",
        description = "Opens the share sheet.",
        args = listOf(ArgSpec("text", ArgType.STRING, "What to share", maxLength = 500)),
        risk = RiskLevel.MEDIUM,
        expect = "The phone does it or says why not."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.share(args["text"] as String))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
