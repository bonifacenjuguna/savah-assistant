package savah.assistant.tools

import savah.assistant.speech.ListenOptions
import savah.assistant.speech.ListenOutcome
import savah.assistant.speech.Speech
import savah.assistant.speech.SpokenText
import savah.assistant.speech.Words
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Opens the microphone for one command. The message is only the words, so a flow can keep them in a variable. */
class ListenTool(private val speech: Speech, private val words: Words? = null) : Tool {
    override val spec = ToolSpec(
        name = "listen",
        description = "Listens to one spoken sentence, offline, and gives the words. Savah must be on screen.",
        args = listOf(
            ArgSpec("seconds", ArgType.INTEGER, "Longest time to listen (3 to 20, default 10)", required = false, min = 3.0, max = 20.0),
            ArgSpec("tidy", ArgType.BOOLEAN, "Apply your dictionary and write numbers as digits (default yes)", required = false),
            ArgSpec("manual", ArgType.BOOLEAN, "Wait for Send instead of ending on a pause", required = false)
        ),
        risk = RiskLevel.MEDIUM,
        expect = "The words that were said.",
        timeoutMs = 120_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val seconds = ((args["seconds"] as? Long) ?: 10L).toInt()
        return when (val heard = speech.listen(ListenOptions(seconds, args["manual"] == true))) {
            is ListenOutcome.Failed -> ToolResult.Failure(heard.reason)
            is ListenOutcome.Heard -> {
                val raw = if (args["tidy"] == false) heard.text else SpokenText.tidy(heard.text)
                val fixed = if (args["tidy"] == false) null else words?.let { w -> withContext(Dispatchers.IO) { w.correct(heard.text, SpokenText::tidy) } }
                val text = fixed?.text ?: raw
                val count = heard.text.split(' ').count { it.isNotEmpty() }
                // The action history keeps how many words, never which.
                ToolResult.Success(text, mapOf("heard" to heard.text, "lag_ms" to heard.lagMs, "confidence" to heard.confidence, "raw" to raw, "unsure" to heard.unsure,
                    "fixes" to fixed?.fixes.orEmpty().map { it.from to it.to }, "suggestions" to fixed?.suggestions.orEmpty().map { it.from to it.to }), historyMessage = "Heard $count word(s).")
            }
        }
    }
}
