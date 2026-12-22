package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Open a place on the map. */
class OpenMapTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "open_map",
        description = "Shows a place in the maps app.",
        args = listOf(ArgSpec("place", ArgType.STRING, "Place or address", maxLength = 500)),
        risk = RiskLevel.MEDIUM,
        expect = "The phone does it or says why not."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.map(args["place"] as String))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
