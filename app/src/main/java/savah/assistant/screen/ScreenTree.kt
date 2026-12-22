package savah.assistant.screen

import savah.assistant.core.UiNode

/** Roadmap Step 3.2: turns the raw accessibility nodes into a short, indented tree. Pure Kotlin, unit tested. */
object ScreenTree {
    const val MAX_LINES = 120
    /** Fewer useful elements than this and the app is telling Accessibility almost nothing. */
    const val WEAK_BELOW = 3

    data class Tree(val lines: List<String>, val useful: Int, val total: Int) {
        val weak: Boolean get() = useful < WEAK_BELOW
    }

    /** Keeps only visible elements that say something or can be used. Indent follows the kept parents, not the raw depth. */
    fun build(nodes: List<UiNode>, maxLines: Int = MAX_LINES): Tree {
        val lines = ArrayList<String>()
        val parents = ArrayList<Int>()   // raw depths of the kept ancestors
        var useful = 0
        for (n in nodes) {
            while (parents.isNotEmpty() && parents.last() >= n.depth) parents.removeAt(parents.lastIndex)
            val text = clean(n.text)
            val desc = clean(n.description)
            if (!n.visible || (text.isEmpty() && desc.isEmpty() && !n.clickable && !n.scrollable)) continue
            useful++
            if (lines.size < maxLines) {
                val line = StringBuilder("  ".repeat(parents.size.coerceAtMost(10))).append(n.className)
                if (text.isNotEmpty()) line.append(" \"").append(text).append('"')
                if (desc.isNotEmpty() && desc != text) line.append(" (").append(desc).append(')')
                val id = n.viewId?.substringAfter(":id/").orEmpty()
                if (id.isNotEmpty()) line.append(" #").append(id)
                if (n.clickable) line.append(" [tap]")
                if (n.scrollable) line.append(" [scroll]")
                n.checked?.let { line.append(if (it) " [on]" else " [off]") }
                lines.add(line.toString())
            }
            parents.add(n.depth)
        }
        return Tree(lines, useful, nodes.size)
    }

    private fun clean(s: String?): String = s?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
}
