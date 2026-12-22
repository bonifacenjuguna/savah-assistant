package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Countdown timer. */
class SetTimerTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "set_timer",
        description = "Starts a timer in the clock app.",
        args = listOf(ArgSpec("seconds", ArgType.INTEGER, "1 to 86400", min = 1.0, max = 86400.0)),
        risk = RiskLevel.MEDIUM,
        expect = "The phone does it or says why not."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.timer((args["seconds"] as Long).toInt()))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
