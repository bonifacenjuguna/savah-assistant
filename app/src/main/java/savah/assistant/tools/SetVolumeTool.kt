package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Media volume in percent. */
class SetVolumeTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "set_volume",
        description = "Sets the media volume.",
        args = listOf(ArgSpec("percent", ArgType.INTEGER, "Media volume, 0 to 100", min = 0.0, max = 100.0)),
        risk = RiskLevel.MEDIUM,
        expect = "The media volume changes."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.volume((args["percent"] as Long).toInt()))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
