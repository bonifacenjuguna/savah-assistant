package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.Words

class ForgetPhraseTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "forget_phrase",
        description = "Forgets one phrase you taught.",
        args = listOf(ArgSpec("phrase", ArgType.STRING, "The phrase to forget", maxLength = 80)),
        risk = RiskLevel.MEDIUM,
        expect = "The phrase no longer means anything special."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val w = words ?: return ToolResult.Failure("The phrase book is not available in this registry.")
        return withContext(Dispatchers.IO) {
            if (w.phrases.remove(args["phrase"] as String)) ToolResult.Success("Forgotten: \"${args["phrase"]}\".")
            else ToolResult.Failure("I never learned \"${args["phrase"]}\".")
        }
    }
}
