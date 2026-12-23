package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.lists.ListBook
import savah.assistant.speech.Words

internal fun listArg() = ArgSpec("list", ArgType.STRING, "Which list (shopping when left out)", required = false, maxLength = 30)

internal fun Map<String, Any?>.list() = ListBook.listName(this["list"] as? String ?: "")

internal suspend fun onLists(words: Words?, block: (ListBook) -> ToolResult): ToolResult {
    val book = words?.lists ?: return ToolResult.Failure("Lists are not available in this registry.")
    return withContext(Dispatchers.IO) {
        try { block(book) } catch (e: Exception) { ToolResult.Failure("Could not use the list: ${e.message ?: e.javaClass.simpleName}") }
    }
}
