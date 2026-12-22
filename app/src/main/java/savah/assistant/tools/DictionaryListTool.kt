package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.Words

class DictionaryListTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "dictionary_list",
        description = "Lists your dictionary entries.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "Lists your dictionary entries."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val w = words ?: return ToolResult.Failure("The dictionary is not available in this registry.")
        return withContext(Dispatchers.IO) {
            val all = w.book.entries()
            ToolResult.Success(if (all.isEmpty()) "Your dictionary is empty." else all.take(40).joinToString("\n") { "${it.heard} = ${it.meant}" } + if (all.size > 40) "\n... and ${all.size - 40} more." else "")
        }
    }
}
