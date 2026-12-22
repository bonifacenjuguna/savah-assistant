package savah.assistant.screen

import savah.assistant.core.UiNode

/** Steps 4.1 and 4.2: finding elements and comparing two looks at the screen. Pure Kotlin, unit tested. */
object ScreenMatch {
    private val RISKY = Regex("\\b(send|pay|buy|purchase|order|checkout|delete|remove|uninstall|erase|reset|format|transfer|withdraw|call|post|publish|confirm)\\b", RegexOption.IGNORE_CASE)

    private fun id(n: UiNode) = n.viewId?.substringAfter(":id/").orEmpty()
    private fun words(n: UiNode) = listOfNotNull(n.text, n.description).filter { it.isNotBlank() }

    /** Index of the element named by [selector]: view id or exact words first, then words that contain it. -1 when none. */
    fun find(nodes: List<UiNode>, selector: String): Int {
        val s = selector.trim()
        if (s.isEmpty()) return -1
        val exact = nodes.indexOfFirst { it.visible && (it.viewId == s || id(it) == s || words(it).any { w -> w.equals(s, true) }) }
        if (exact >= 0) return exact
        return nodes.indexOfFirst { it.visible && words(it).any { w -> w.contains(s, true) } }
    }

    fun has(nodes: List<UiNode>, text: String): Boolean =
        nodes.any { it.visible && words(it).any { w -> w.contains(text.trim(), true) } }

    /** The element and everything in the tappable row around it (that row is what a tap really presses). */
    fun row(nodes: List<UiNode>, index: Int): List<UiNode> {
        var top = index
        var depth = nodes[index].depth
        var i = index
        while (!nodes[top].clickable && i > 0) {
            i--
            if (nodes[i].depth < depth) {
                depth = nodes[i].depth
                if (nodes[i].clickable) top = i
            }
        }
        var end = top + 1
        while (end < nodes.size && nodes[end].depth > nodes[top].depth) end++
        return nodes.subList(top, end)
    }

    /** On or off for the switch beside the element (looks up at most three levels), or null when there is none. */
    fun switchState(nodes: List<UiNode>, selector: String): Boolean? {
        var top = find(nodes, selector)
        if (top < 0) return null
        for (level in 0..3) {
            var end = top + 1
            while (end < nodes.size && nodes[end].depth > nodes[top].depth) end++
            nodes.subList(top, end).firstNotNullOfOrNull { it.checked }?.let { return it }
            val depth = nodes[top].depth
            while (top >= 0 && nodes[top].depth >= depth) top--
            if (top < 0) break
        }
        return null
    }

    /** The word that makes a tap on this element something to ask about first, or null. */
    fun risky(nodes: List<UiNode>, index: Int): String? =
        row(nodes, index).flatMap { words(it) + id(it).replace('_', ' ') }
            .firstNotNullOfOrNull { RISKY.find(it)?.value?.lowercase() }

    fun labels(nodes: List<UiNode>): List<String> =
        nodes.filter { it.visible }.flatMap { n -> words(n).map { w -> n.checked?.let { "$w [${if (it) "on" else "off"}]" } ?: w } }

    fun print(nodes: List<UiNode>): List<String> =
        nodes.filter { it.visible }.map { "${it.text}|${it.description}|${it.checked}|${it.bounds}" }
}
