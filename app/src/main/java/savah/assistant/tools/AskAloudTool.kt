package savah.assistant.tools

import kotlinx.coroutines.delay
import savah.assistant.speech.ListenOutcome
import savah.assistant.speech.Replies
import savah.assistant.speech.SayResult
import savah.assistant.speech.Speech
import savah.assistant.speech.SpeechOutput
import savah.assistant.speech.SpokenText

/** For flows: ask the person a question out loud and give back the answer. */
class AskAloudTool(private val output: SpeechOutput, private val speech: Speech) : Tool {
    override val spec = ToolSpec(
        name = "ask_aloud",
        description = "Asks a question out loud, listens, and gives the answer. With yes_no the answer is just yes or no. Savah must be on screen.",
        args = listOf(
            ArgSpec("question", ArgType.STRING, "The question", maxLength = 300),
            ArgSpec("expect", ArgType.STRING, "What kind of answer (default words)", required = false, allowed = listOf("words", "yes_no")),
            ArgSpec("seconds", ArgType.INTEGER, "Longest time to listen (3 to 20, default 8)", required = false, min = 3.0, max = 20.0)
        ),
        risk = RiskLevel.MEDIUM,
        expect = "The person's answer.",
        timeoutMs = 120_000
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        // A question nobody heard must not be answered by whatever the microphone picks up.
        when (val said = output.say(args["question"] as String)) {
            SayResult.Spoken -> {}
            SayResult.Interrupted -> return ToolResult.Failure("The question was stopped.")
            is SayResult.Skipped -> return ToolResult.Failure("Could not ask. ${said.reason}")
            is SayResult.Failed -> return ToolResult.Failure("Could not ask. ${said.reason}")
        }
        delay(SETTLE_MS)   // let the question die away before the microphone opens
        val heard = when (val h = speech.listen(((args["seconds"] as? Long) ?: 8L).toInt())) {
            is ListenOutcome.Failed -> return ToolResult.Failure(h.reason)
            is ListenOutcome.Heard -> SpokenText.tidy(h.text)
        }
        if (args["expect"] != "yes_no") return ToolResult.Success(heard, historyMessage = "Asked and got an answer.")
        val yes = Replies.yesNo(heard) ?: return ToolResult.Failure("That was not a clear yes or no.")
        return ToolResult.Success(if (yes) "yes" else "no", historyMessage = "Asked and got an answer.")
    }

    private companion object { const val SETTLE_MS = 350L }
}
