package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.Words

class FindWordsTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "find_words",
        description = "Finds words by pattern (c?t*) or made from letters. For crosswords and word games.",
        args = listOf(ArgSpec("query", ArgType.STRING, "A pattern with ? and *, or some letters", maxLength = 20), ArgSpec("mode", ArgType.STRING, "pattern or letters", required = false, allowed = listOf("pattern", "letters"))),
        risk = RiskLevel.LOW,
        expect = "Finds words by pattern (c?t*) or made from letters."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val w = words ?: return ToolResult.Failure("The dictionary is not available in this registry.")
        return withContext(Dispatchers.IO) {
            val q = (args["query"] as String).trim()
            val found = if (args["mode"] == "letters") w.lexicon.from(q) else w.lexicon.match(q)
            ToolResult.Success(if (found.isEmpty()) "No words found." else found.joinToString(", "))
        }
    }
}
