package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Text draft, you press send. */
class ComposeSmsTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "compose_sms",
        description = "Writes a text message. You press send.",
        args = listOf(ArgSpec("number", ArgType.STRING, "Phone number", maxLength = 30), ArgSpec("text", ArgType.STRING, "Message", maxLength = 500)),
        risk = RiskLevel.MEDIUM,
        expect = "The phone does it or says why not."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.sms(args["number"] as String, args["text"] as String))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
