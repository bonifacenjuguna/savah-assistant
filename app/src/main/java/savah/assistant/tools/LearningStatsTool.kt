package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.Words

class LearningStatsTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "learning_stats",
        description = "Shows what Savah has learned from you.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "Shows what Savah has learned from you."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val w = words ?: return ToolResult.Failure("Learning is not available in this registry.")
        return withContext(Dispatchers.IO) {
            ToolResult.Success(w.learning.summary())
        }
    }
}
