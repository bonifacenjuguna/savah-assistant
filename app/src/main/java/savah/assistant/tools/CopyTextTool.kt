package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Copies text to the clipboard. */
class CopyTextTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "copy_text",
        description = "Puts text on the clipboard.",
        args = listOf(ArgSpec("text", ArgType.STRING, "What to copy", maxLength = 2000)),
        risk = RiskLevel.MEDIUM,
        expect = "The text can be pasted."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.copy(args["text"] as String))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
