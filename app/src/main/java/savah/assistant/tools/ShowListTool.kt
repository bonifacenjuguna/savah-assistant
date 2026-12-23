package savah.assistant.tools

import savah.assistant.speech.Words

class ShowListTool(private val words: Words?) : Tool {
    override val spec = ToolSpec(
        name = "show_list",
        description = "Shows one list, or all lists with list = all.",
        args = listOf(listArg()),
        risk = RiskLevel.LOW,
        expect = "The result lists the items."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = onLists(words) { book ->
        val list = args.list()
        val text = if (list == "all") {
            book.names().joinToString("\n") { n -> "$n: " + book.items(n).count { !it.done } + " to get" }.ifEmpty { "You have no lists yet." }
        } else {
            val items = book.items(list)
            if (items.isEmpty()) "Your $list list is empty."
            else "Your $list list:\n" + items.joinToString("\n") { (if (it.done) "done: " else "- ") + it.name }
        }
        ToolResult.Success(text, historyMessage = "List shown")
    }
}
