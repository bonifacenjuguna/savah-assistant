package savah.assistant.tools

import savah.assistant.speech.Words

class ClearListTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "clear_list",
        description = "Empties a list, or only its ticked items with done_only = true.",
        args = listOf(listArg(), ArgSpec("done_only", ArgType.BOOLEAN, "Only ticked items", required = false)),
        risk = RiskLevel.MEDIUM,
        expect = "The items are gone."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = onLists(words) { book ->
        val n = book.clear(args.list(), args["done_only"] == true)
        ToolResult.Success("Cleared $n item(s) from ${args.list()}.", historyMessage = "$n item(s) cleared")
    }
}
