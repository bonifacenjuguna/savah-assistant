package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.TalkStore

class VoiceStatsTool(private val store: TalkStore?) : Tool {
    override val spec = ToolSpec(
        name = "voice_stats",
        description = "How voice commands have gone: how many, how many worked and how fast. Counts only, no words.",
        risk = RiskLevel.LOW,
        expect = "Shows the counts and average times."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        store?.let { ToolResult.Success(it.numbers().summary()) } ?: ToolResult.Failure("Voice settings are not available in this registry.")
    }
}
