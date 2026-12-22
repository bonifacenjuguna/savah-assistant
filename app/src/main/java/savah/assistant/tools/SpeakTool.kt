package savah.assistant.tools

import savah.assistant.speech.SayResult
import savah.assistant.speech.SpeechOutput

/** Says a sentence out loud. The history keeps only its length, never the words. */
class SpeakTool(private val output: SpeechOutput) : Tool {
    override val spec = ToolSpec(
        name = "speak",
        description = "Says a sentence out loud with an offline voice. Follows quiet hours and the headphones-only setting.",
        args = listOf(ArgSpec("text", ArgType.STRING, "What to say", maxLength = 1000)),
        risk = RiskLevel.MEDIUM,
        expect = "The sentence is heard.",
        timeoutMs = 120_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val text = (args["text"] as String).trim()
        if (text.isEmpty()) return ToolResult.Failure("There is nothing to say.")
        return when (val r = output.say(text)) {
            SayResult.Spoken -> ToolResult.Success("Said it.", historyMessage = "Said ${text.length} characters.")
            SayResult.Interrupted -> ToolResult.Success("Stopped before the end.")
            is SayResult.Skipped -> ToolResult.Failure("Not said. ${r.reason}")
            is SayResult.Failed -> ToolResult.Failure(r.reason)
        }
    }
}
