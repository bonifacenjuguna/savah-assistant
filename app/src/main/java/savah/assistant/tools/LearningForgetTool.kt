package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.Words

class LearningForgetTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "learning_forget",
        description = "Forgets one learned sentence or correction.",
        args = listOf(ArgSpec("what", ArgType.STRING, "The sentence, or the heard words", maxLength = 200)),
        risk = RiskLevel.MEDIUM,
        expect = "Forgets one learned sentence or correction."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val w = words ?: return ToolResult.Failure("Learning is not available in this registry.")
        return withContext(Dispatchers.IO) {
            if (w.learning.forget(args["what"] as String)) ToolResult.Success("Forgotten.", historyMessage = "Forgotten.") else ToolResult.Failure("Savah had not learned that.")
        }
    }
}
