package savah.assistant.tools

import savah.assistant.speech.SpeechOutput

class StopSpeakingTool(private val output: SpeechOutput) : Tool {
    override val spec = ToolSpec(
        name = "stop_speaking",
        description = "Stops Savah talking.",
        risk = RiskLevel.LOW,
        expect = "Savah is quiet."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        output.stop()
        return ToolResult.Success("Quiet now.")
    }
}
