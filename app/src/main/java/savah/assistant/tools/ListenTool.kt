package savah.assistant.tools

import savah.assistant.speech.ListenOutcome
import savah.assistant.speech.Speech
import savah.assistant.speech.SpokenText

/** Opens the microphone for one command. The message is only the words, so a flow can keep them in a variable. */
class ListenTool(private val speech: Speech) : Tool {
    override val spec = ToolSpec(
        name = "listen",
        description = "Listens to one spoken sentence, offline, and gives the words. Savah must be on screen.",
        args = listOf(
            ArgSpec("seconds", ArgType.INTEGER, "Longest time to listen (3 to 20, default 10)", required = false, min = 3.0, max = 20.0),
            ArgSpec("tidy", ArgType.BOOLEAN, "Write numbers and times as digits (default yes)", required = false)
        ),
        risk = RiskLevel.MEDIUM,
        expect = "The words that were said.",
        timeoutMs = 45_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val seconds = ((args["seconds"] as? Long) ?: 10L).toInt()
        return when (val heard = speech.listen(seconds)) {
            is ListenOutcome.Failed -> ToolResult.Failure(heard.reason)
            is ListenOutcome.Heard -> {
                val text = if (args["tidy"] == false) heard.text else SpokenText.tidy(heard.text)
                val count = heard.text.split(' ').count { it.isNotEmpty() }
                // The action history keeps how many words, never which.
                ToolResult.Success(text, mapOf("heard" to heard.text, "lag_ms" to heard.lagMs, "confidence" to heard.confidence), historyMessage = "Heard $count word(s).")
            }
        }
    }
}
