package savah.assistant.tools

import savah.assistant.speech.Words

class AddToListTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "add_to_list",
        description = "Adds items to a list, for example milk, eggs and bread.",
        args = listOf(ArgSpec("items", ArgType.STRING, "Items, separated by commas or 'and'", maxLength = 300), listArg()),
        risk = RiskLevel.MEDIUM,
        expect = "The items are on the list."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = onLists(words) { book ->
        val list = args.list()
        val r = book.add(list, args["items"] as String)
        if (r.problem != null) ToolResult.Failure(r.problem)
        else if (r.added.isEmpty() && r.already.isEmpty()) ToolResult.Failure("There was nothing to add.")
        else ToolResult.Success(
            listOfNotNull(
                r.added.takeIf { it.isNotEmpty() }?.let { "Added to $list: ${it.joinToString(", ")}." },
                r.already.takeIf { it.isNotEmpty() }?.let { "Already there: ${it.joinToString(", ")}." }
            ).joinToString(" "), historyMessage = "${r.added.size} item(s) added"
        )
    }
}
