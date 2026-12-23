package savah.assistant.tools

import savah.assistant.speech.Speech

/** Is voice ready? Reads only. */
class SpeechStatusTool(private val speech: Speech) : Tool {
    override val spec = ToolSpec(
        name = "speech_status",
        description = "Says whether voice is ready: the speech model and the microphone permission.",
        risk = RiskLevel.LOW,
        expect = "Ready, or what is missing."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val s = speech.status()
        val missing = listOfNotNull(if (s.model == null) "a speech model" else null, if (!s.microphone) "the microphone permission" else null)
        return ToolResult.Success(if (missing.isEmpty()) "Voice is ready (${s.model})." else "Voice needs ${missing.joinToString(" and ")}. Open Menu > Voice > Voice.")
    }
}
