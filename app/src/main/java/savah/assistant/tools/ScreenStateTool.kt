package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Screen on or locked, for conditions. */
class ScreenStateTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "screen_state",
        description = "Tells whether the screen is on and locked.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "The phone does it or says why not."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.screenState())
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
