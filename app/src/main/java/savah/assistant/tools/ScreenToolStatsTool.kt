package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where the tools find the saved action history. */
typealias HistorySource = () -> ActionHistory?

/** Step 4.1: how often each screen tool worked, counted from the saved action log. Changes nothing. */
class ScreenToolStatsTool(private val history: HistorySource) : Tool {
    override val spec = ToolSpec(
        name = "screen_tool_stats",
        description = "Success rate of each screen tool, from the saved action history.",
        risk = RiskLevel.LOW,
        expect = "The result lists the rates."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val log = history() ?: return ToolResult.Failure("The action history is not available.")
        val records = withContext(Dispatchers.IO) { log.recent(1000) }
        return ToolResult.Success(report(records))
    }

    companion object {
        val SCREEN_TOOLS = listOf("find_element", "tap", "tap_confirmed", "type_text", "scroll", "press_key", "wait_for")

        /** Only runs that were started count: a rejected or declined call never touched the screen. */
        fun report(records: List<ActionRecord>): String {
            val lines = SCREEN_TOOLS.mapNotNull { name ->
                val runs = records.filter { it.tool == name && (it.outcome == Outcome.OK || it.outcome == Outcome.FAILED || it.outcome == Outcome.NOT_VERIFIED) }
                if (runs.isEmpty()) null else runs.count { it.ok }.let { ok -> "$name: $ok of ${runs.size} ok (${ok * 100 / runs.size}%)" }
            }
            return if (lines.isEmpty()) "No screen tool has run yet." else lines.joinToString("\n")
        }
    }
}
