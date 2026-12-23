package savah.assistant.tools

import savah.assistant.speech.Words

class RemoveListItemTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "remove_list_item",
        description = "Removes one item from a list.",
        args = listOf(ArgSpec("item", ArgType.STRING, "The item", maxLength = 60), listArg()),
        risk = RiskLevel.MEDIUM,
        expect = "The item is gone."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = onLists(words) { book ->
        book.remove(args.list(), args["item"] as String)?.let { ToolResult.Success("Removed ${it.name}.", historyMessage = "Item removed") }
            ?: ToolResult.Failure("\"${args["item"]}\" is not on your ${args.list()} list.")
    }
}
