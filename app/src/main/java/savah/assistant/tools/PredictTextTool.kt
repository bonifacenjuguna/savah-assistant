package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.Words

class PredictTextTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "predict_text",
        description = "Suggests how to finish a sentence from what you usually say.",
        args = listOf(ArgSpec("text", ArgType.STRING, "The start (empty: what you usually say now)", required = false, maxLength = 200)),
        risk = RiskLevel.LOW,
        expect = "Suggests how to finish a sentence from what you usually say."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val w = words ?: return ToolResult.Failure("Learning is not available in this registry.")
        return withContext(Dispatchers.IO) {
            val found = w.learning.predict((args["text"] as? String).orEmpty(), java.time.LocalTime.now().hour)
            ToolResult.Success(if (found.isEmpty()) "Nothing to suggest yet." else found.joinToString("\n"), historyMessage = "${found.size} suggestion(s).")
        }
    }
}
