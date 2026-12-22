package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Play or pause, next, previous. */
class MediaControlTool(private val phone: PhoneControl) : Tool {
    override val spec = ToolSpec(
        name = "media_control",
        description = "Controls the music or video that is playing.",
        args = listOf(ArgSpec("action", ArgType.STRING, "What to press", allowed = listOf("play_pause", "next", "previous"))),
        risk = RiskLevel.MEDIUM,
        expect = "The player reacts."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            ToolResult.Success(phone.media(args["action"] as String))
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
