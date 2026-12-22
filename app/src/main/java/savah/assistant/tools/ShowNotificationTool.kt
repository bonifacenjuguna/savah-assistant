package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Notification, good for flows. */
class ShowNotificationTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "show_notification",
        description = "Shows a notification.",
        args = listOf(ArgSpec("title", ArgType.STRING, "Heading", maxLength = 500), ArgSpec("text", ArgType.STRING, "Message", maxLength = 500)),
        risk = RiskLevel.MEDIUM,
        expect = "The phone does it or says why not."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.notify(args["title"] as String, args["text"] as String))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
