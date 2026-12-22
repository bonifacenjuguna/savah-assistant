package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.Words

class DictionaryRemoveTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "dictionary_remove",
        description = "Removes one entry from your dictionary.",
        args = listOf(ArgSpec("heard", ArgType.STRING, "The heard words of the entry", maxLength = 60)),
        risk = RiskLevel.MEDIUM,
        expect = "Removes one entry from your dictionary."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val w = words ?: return ToolResult.Failure("The dictionary is not available in this registry.")
        return withContext(Dispatchers.IO) {
            if (w.book.remove(args["heard"] as String)) ToolResult.Success("Removed \"${args["heard"]}\".") else ToolResult.Failure("No entry for \"${args["heard"]}\".")
        }
    }
}
