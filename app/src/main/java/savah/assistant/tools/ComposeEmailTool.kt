package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Email draft, you press send. */
class ComposeEmailTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "compose_email",
        description = "Writes an email. You press send.",
        args = listOf(ArgSpec("to", ArgType.STRING, "Address", maxLength = 500), ArgSpec("subject", ArgType.STRING, "Subject", maxLength = 500), ArgSpec("body", ArgType.STRING, "Message", maxLength = 500)),
        risk = RiskLevel.MEDIUM,
        expect = "The phone does it or says why not."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.email(args["to"] as String, args["subject"] as String, args["body"] as String))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
