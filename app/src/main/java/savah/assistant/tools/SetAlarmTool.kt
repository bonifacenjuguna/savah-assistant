package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Clock alarm. */
class SetAlarmTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "set_alarm",
        description = "Sets an alarm in the clock app.",
        args = listOf(ArgSpec("hour", ArgType.INTEGER, "0 to 23", min = 0.0, max = 23.0), ArgSpec("minute", ArgType.INTEGER, "0 to 59", min = 0.0, max = 59.0), ArgSpec("label", ArgType.STRING, "Name", maxLength = 500, required = false)),
        risk = RiskLevel.MEDIUM,
        expect = "The phone does it or says why not."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.alarm((args["hour"] as Long).toInt(), (args["minute"] as Long).toInt(), args["label"] as? String ?: "Savah"))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
