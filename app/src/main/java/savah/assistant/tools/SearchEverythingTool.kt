package savah.assistant.tools

import savah.assistant.data.NoteSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Search tasks, notes and reminders at once. */
class SearchEverythingTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "search_everything",
        description = "Searches tasks, notes and reminders together.",
        args = listOf(ArgSpec("query", ArgType.STRING, "What to look for", maxLength = 100)),
        risk = RiskLevel.LOW,
        expect = "Matching items."
    )

    internal fun has(text: String, words: List<String>): Boolean = NoteSearch.fold(text).let { t -> words.all { it in t } }

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val q = (args["query"] as String).trim()
            val ws = NoteSearch.words(q)
            require(ws.isNotEmpty()) { "no words to look for" }
            val items = data.tasks.list().map { Triple("Task #${it.id}", it.title, it.notes) } +
                data.notes.list().map { Triple("Note #${it.id}", it.title, it.body) } +
                data.reminders.all().map { Triple("Reminder #${it.id}", it.title, "") }
            // every word must appear; items whose title has them all come first
            val found = items.filter { has(it.second + " " + it.third, ws) }.sortedByDescending { has(it.second, ws) }.map { "${it.first} ${it.second}" }
            ToolResult.Success(if (found.isEmpty()) "Nothing matches." else found.take(30).joinToString("\n"), historyMessage = "${found.size} match(es)")
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
