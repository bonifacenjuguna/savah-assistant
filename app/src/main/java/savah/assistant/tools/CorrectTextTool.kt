package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.Words

class CorrectTextTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "correct_text",
        description = "Corrects a text with your dictionary and app names. Changes nothing else.",
        args = listOf(ArgSpec("text", ArgType.STRING, "The text", maxLength = 1000)),
        risk = RiskLevel.LOW,
        expect = "Corrects a text with your dictionary and app names."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val w = words ?: return ToolResult.Failure("The dictionary is not available in this registry.")
        return withContext(Dispatchers.IO) {
            val c = w.correct(args["text"] as String)
            val note = if (c.fixes.isEmpty()) "Nothing to fix." else "Fixed ${c.fixes.size}."
            ToolResult.Success(c.text, mapOf("text" to c.text, "fixes" to c.fixes.size), historyMessage = note)
        }
    }
}
