package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.Words

class ListPhrasesTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "list_phrases",
        description = "Lists the phrases you taught.",
        args = listOf(),
        risk = RiskLevel.LOW,
        expect = "Lists the phrases you taught."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val w = words ?: return ToolResult.Failure("The phrase book is not available in this registry.")
        return withContext(Dispatchers.IO) {
            val all = w.phrases.entries()
            ToolResult.Success(if (all.isEmpty()) "You have not taught me a phrase yet." else all.take(40).joinToString("\n") { "${it.said} = ${it.meant}" } + if (all.size > 40) "\n... and ${all.size - 40} more." else "")
        }
    }
}
