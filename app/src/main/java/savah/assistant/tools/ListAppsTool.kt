package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Installed apps. */
class ListAppsTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "list_apps",
        description = "Lists installed apps.",
        args = listOf(ArgSpec("contains", ArgType.STRING, "Part of a name", maxLength = 500, required = false)),
        risk = RiskLevel.LOW,
        expect = "The phone does it or says why not."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.apps((args["contains"] as? String).orEmpty()))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
