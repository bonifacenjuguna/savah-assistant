package savah.assistant.tools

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

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        try {
            val q = (args["query"] as String).trim()
            val found = data.tasks.list().filter { (it.title + " " + it.notes).contains(q, true) }.map { "Task #${it.id} ${it.title}" } +
                data.notes.list().filter { (it.title + " " + it.body).contains(q, true) }.map { "Note #${it.id} ${it.title}" } +
                data.reminders.all().filter { it.title.contains(q, true) }.map { "Reminder #${it.id} ${it.title}" }
            ToolResult.Success(if (found.isEmpty()) "Nothing matches." else found.take(30).joinToString("\n"), historyMessage = "${found.size} match(es)")
        } catch (e: Exception) {
            ToolResult.Failure("Could not do it: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
