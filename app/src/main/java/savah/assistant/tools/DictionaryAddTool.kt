package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.Words

class DictionaryAddTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "dictionary_add",
        description = "Remembers that when Savah hears some words you mean others.",
        args = listOf(ArgSpec("heard", ArgType.STRING, "What gets heard", maxLength = 60), ArgSpec("meant", ArgType.STRING, "What you mean", maxLength = 100)),
        risk = RiskLevel.MEDIUM,
        expect = "Remembers that when Savah hears some words you mean others."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val w = words ?: return ToolResult.Failure("The dictionary is not available in this registry.")
        return withContext(Dispatchers.IO) {
            val problem = w.book.add(args["heard"] as String, args["meant"] as String)
            if (problem != null) ToolResult.Failure(problem) else ToolResult.Success("Saved: \"${args["heard"]}\" means \"${args["meant"]}\".")
        }
    }
}
