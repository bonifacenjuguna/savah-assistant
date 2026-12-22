package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.Words

class SpellCheckTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "spell_check",
        description = "Says whether a word is in the dictionary and offers words that sound like it.",
        args = listOf(ArgSpec("word", ArgType.STRING, "One word", maxLength = 30)),
        risk = RiskLevel.LOW,
        expect = "Says whether a word is in the dictionary and offers words that sound like it."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val w = words ?: return ToolResult.Failure("The dictionary is not available in this registry.")
        return withContext(Dispatchers.IO) {
            val word = (args["word"] as String).trim()
            val found = w.lexicon.contains(word)
            val near = w.lexicon.suggest(word)
            ToolResult.Success((if (found) "\"$word\" is in the dictionary." else "\"$word\" is not in the dictionary.") +
                if (near.isEmpty()) "" else " Sounds like: ${near.joinToString()}.", mapOf("known" to found))
        }
    }
}
