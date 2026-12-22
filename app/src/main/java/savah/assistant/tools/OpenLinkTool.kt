package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Opens a web link. */
class OpenLinkTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "open_link",
        description = "Opens a web link in the browser. Savah itself stays offline.",
        args = listOf(ArgSpec("url", ArgType.STRING, "Starts with http:// or https://", maxLength = 500)),
        risk = RiskLevel.MEDIUM,
        expect = "The browser opens."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val typed = (args["url"] as String).trim()
            // "example.com/page" gets https; anything with another scheme is still refused.
            val url = if (Regex("[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}(/\\S*)?").matches(typed)) "https://$typed" else typed
            if (!url.startsWith("https://") && !url.startsWith("http://")) ToolResult.Failure("The link must start with http:// or https://")
            else ToolResult.Success(phone.link(url))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
