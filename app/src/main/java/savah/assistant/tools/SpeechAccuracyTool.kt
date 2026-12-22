package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.data.NoteAddResult
import savah.assistant.speech.AccuracyLog
import savah.assistant.speech.WordAccuracy
import java.time.Instant
import java.time.format.DateTimeFormatter

/** Scores a transcript against what was meant, and keeps the result when a condition is given. */
class SpeechAccuracyTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "speech_accuracy",
        description = "Scores heard words against expected words. With a condition (quiet or noisy) the score is saved.",
        args = listOf(
            ArgSpec("expected", ArgType.STRING, "What was meant", maxLength = 200),
            ArgSpec("heard", ArgType.STRING, "What the app heard", maxLength = 500),
            ArgSpec("condition", ArgType.STRING, "Where you tested", required = false, allowed = listOf("quiet", "noisy")),
            ArgSpec("lag_ms", ArgType.INTEGER, "Milliseconds from your last word to the text", required = false, min = 0.0, max = 60_000.0),
            ArgSpec("model", ArgType.STRING, "Name of the speech model tested", required = false, maxLength = 80)
        ),
        risk = RiskLevel.MEDIUM,
        expect = "The percentage of words that were right."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val expected = args["expected"] as String
        val heard = args["heard"] as String
        val score = WordAccuracy.score(expected, heard)
        if (score.words == 0) return ToolResult.Failure("The expected text has no words.")
        val message = "${score.percent}% right (${score.errors} word error(s) in ${score.words} words)."
        val condition = args["condition"] as? String ?: return ToolResult.Success(message)
        return withContext(Dispatchers.IO) {
            val old = data.notes.list().filter { it.title == AccuracyLog.TITLE }
            val at = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").format(Instant.ofEpochMilli(data.nowMs()).atZone(data.zone))
            val line = AccuracyLog.line(at, condition, score.percent, args["lag_ms"] as? Long, expected, heard, args["model"] as? String)
            // Save the new note first, then remove the old one, so a failure never loses earlier results.
            when (data.notes.add(AccuracyLog.TITLE, AccuracyLog.add(old.firstOrNull()?.body.orEmpty(), line))) {
                is NoteAddResult.Added -> { old.forEach { data.notes.delete(it.id) }; ToolResult.Success("$message Saved ($condition).") }
                else -> ToolResult.Failure("$message The result could not be saved.")
            }
        }
    }
}
