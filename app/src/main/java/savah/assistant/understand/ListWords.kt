package savah.assistant.understand

import savah.assistant.lists.ListBook
import savah.assistant.tools.ToolCall

/** Sentences about lists. [open] is what is still to get, so "got the milk" only counts when milk is on a list. */
object ListWords {
    class Read(val call: ToolCall, val guess: Boolean = false)

    private const val LIST = """(?:my |the )?((?!(?:my|the|a|an|this|that|do)\b)\p{L}+) list"""
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    /** These belong to tasks and other things, not to lists. */
    private val notMine = rx("""\b(?:to[ -]?do|task|tasks|contact|play|phrase) ?lists?\b""")
    private val add = rx("""(?:add|put|write|weka) (?!(?:a )?(?:task|note|reminder)\b)(.+?) (?:to|on|in|into|onto) $LIST""")
    private val colon = rx("""(?:add to )?$LIST ?: ?(.+)""")
    private val out = rx("""(?:we(?:'re| are)|i(?:'m| am)) (?:out of|running (?:low on|out of)) (.+)""")
    private val show = rx("""(?:(?:what(?:'s| is) (?:on|in)|show(?: me)?|read(?: me)?|open|check) )?$LIST""")
    private val showAll = rx("""(?:show |read |what(?:'s| is) on )?(?:me )?(?:all )?my lists""")
    private val remove = rx("""(?:remove|delete|take) (.+?) (?:from|off) $LIST""")
    private val clearDone = rx("""(?:clear|remove|delete) (?:the )?(?:bought|ticked|done) (?:items|things|stuff)(?: (?:from|on) $LIST)?""")
    private val clear = rx("""(?:clear|empty|delete|wipe) $LIST""")
    private val tick = rx("""(?:tick|cross|check) (?:off )?(.+?)(?: off)?(?: (?:on|from) $LIST)?""")
    private val got = rx("""(?:i(?:'ve| have)? )?(?:already )?(?:got|bought|picked up) (?:the |some )?(.+)""")

    fun read(input: String, open: List<ListBook.Item> = emptyList()): Read? {
        val s = input.replace('’', '\'').replace(Regex("\\s+"), " ").trim().trimEnd('.', '!', '?', ' ')
            .replace(rx("^(?:please |kindly |can you |could you )"), "").replace(rx(" (?:please|for me)$"), "")
        if (notMine.containsMatchIn(s)) return null
        fun call(tool: String, vararg args: Pair<String, Any?>, guess: Boolean = false) = Read(ToolCall(tool, args.toMap()), guess)
        fun name(raw: String) = ListBook.listName(raw)
        fun onList(item: String) = open.firstOrNull { !it.done && it.name.equals(item.trim(), ignoreCase = true) }

        add.matchEntire(s)?.let { return call("add_to_list", "items" to it.groupValues[1], "list" to name(it.groupValues[2])) }
        colon.matchEntire(s)?.let { return call("add_to_list", "items" to it.groupValues[2], "list" to name(it.groupValues[1])) }
        out.matchEntire(s)?.let { return call("add_to_list", "items" to it.groupValues[1], "list" to ListBook.DEFAULT, guess = true) }
        if (showAll.matches(s)) return call("show_list", "list" to "all")
        show.matchEntire(s)?.let { return call("show_list", "list" to name(it.groupValues[1])) }
        remove.matchEntire(s)?.let { return call("remove_list_item", "item" to it.groupValues[1], "list" to name(it.groupValues[2])) }
        clearDone.matchEntire(s)?.let { return call("clear_list", "list" to name(it.groupValues[1]), "done_only" to true) }
        clear.matchEntire(s)?.let { return call("clear_list", "list" to name(it.groupValues[1])) }
        tick.matchEntire(s)?.let { m ->
            val item = m.groupValues[1]
            val list = m.groupValues[2].ifEmpty { onList(item)?.list.orEmpty() }
            if (list.isNotEmpty()) return call("tick_item", "item" to item, "list" to name(list))
        }
        got.matchEntire(s)?.let { m -> onList(m.groupValues[1])?.let { return call("tick_item", "item" to it.name, "list" to it.list, guess = true) } }
        return null
    }
}
