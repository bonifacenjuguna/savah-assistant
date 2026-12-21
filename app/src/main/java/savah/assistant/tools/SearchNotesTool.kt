package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.data.NoteSearch

/**
 * Roadmap Step 2.2: finds notes. LOW risk: it only reads. A note matches when every word of the query is in its title or text
 * (capitals and accents do not matter). No match is a normal answer ("No notes match"), not a failure.
 */
class SearchNotesTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "search_notes",
        description = "Finds saved notes whose title or text contains every word of the query. Capitals and accents do not matter. Changes nothing.",
        args = listOf(
            ArgSpec("query", ArgType.STRING, "The words to look for", maxLength = 100),
            ArgSpec("limit", ArgType.INTEGER, "At most how many notes to return (1 to 20, default 5)", required = false, min = 1.0, max = 20.0)
        ),
        risk = RiskLevel.LOW,
        expect = "The result lists the notes that match, or says that none do."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        val query = (args["query"] as? String).orEmpty()
        if (NoteSearch.words(query).isEmpty()) return@withContext ToolResult.Failure("The query has no words to look for.")
        val limit = ((args["limit"] as? Long) ?: 5L).toInt()
        val hits = data.notes.search(query, limit)
        if (hits.isEmpty()) {
            ToolResult.Success("No notes match '${query.trim()}'.", mapOf("count" to 0, "ids" to ""))
        } else {
            ToolResult.Success(
                "Found ${hits.size} note${if (hits.size == 1) "" else "s"} for '${query.trim()}':\n" + hits.joinToString("\n") { NoteSearch.line(it) },
                mapOf("count" to hits.size, "ids" to hits.joinToString(",") { it.id.toString() })
            )
        }
    }
}
