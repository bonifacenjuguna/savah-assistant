package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Browser search. */
class WebSearchTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "web_search",
        description = "Searches in the browser.",
        args = listOf(ArgSpec("query", ArgType.STRING, "What to search", maxLength = 500)),
        risk = RiskLevel.MEDIUM,
        expect = "The phone does it or says why not."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.webSearch(args["query"] as String))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
