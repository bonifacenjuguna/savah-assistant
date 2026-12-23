package savah.assistant.tools

import savah.assistant.speech.Words

class TickItemTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "tick_item",
        description = "Ticks an item off a list, or unticks it with done = false.",
        args = listOf(ArgSpec("item", ArgType.STRING, "The item", maxLength = 60), listArg(), ArgSpec("done", ArgType.BOOLEAN, "Ticked or not", required = false)),
        risk = RiskLevel.MEDIUM,
        expect = "The item is ticked."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = onLists(words) { book ->
        val done = args["done"] != false
        book.tick(args.list(), args["item"] as String, done)
            ?.let { ToolResult.Success((if (done) "Ticked " else "Unticked ") + it.name + ".", historyMessage = "Item ticked") }
            ?: ToolResult.Failure("\"${args["item"]}\" is not on your ${args.list()} list.")
    }
}
