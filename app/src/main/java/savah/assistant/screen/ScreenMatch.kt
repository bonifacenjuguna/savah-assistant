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
        val whole = Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(s) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
        val word = nodes.indexOfFirst { it.visible && words(it).any { w -> whole.containsMatchIn(w) } }
        if (word >= 0) return word
        val part = nodes.indexOfFirst { it.visible && words(it).any { w -> w.contains(s, true) } }
        if (part >= 0) return part
        // last resort: ignore spaces and punctuation ("Wifi" finds "Wi-Fi"), only when exactly one element fits
        fun plain(t: String) = t.lowercase().filter { it.isLetterOrDigit() }
        val wanted = plain(s)
        if (wanted.isEmpty()) return -1
        return nodes.indices.singleOrNull { i -> nodes[i].visible && words(nodes[i]).any { w -> plain(w) == wanted } } ?: -1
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

    /**
     * How far a button is above or below words in the same column (0 when they share a line), or null when it is in
     * another column or too far away (more than three times the height of the words) to belong to them.
     */
    fun columnGap(labelLeft: Int, labelTop: Int, labelRight: Int, labelBottom: Int, left: Int, top: Int, right: Int, bottom: Int): Int? {
        if (right <= labelLeft || left >= labelRight) return null
        val gap = maxOf(0, top - labelBottom, labelTop - bottom)
        return gap.takeIf { it <= 3 * (labelBottom - labelTop) }
    }

    /** Is a switch at [top]..[bottom] on the same line as words at [labelTop]..[labelBottom] (allowing one line above or below)? */
    fun sameLine(labelTop: Int, labelBottom: Int, top: Int, bottom: Int): Boolean {
        val slack = labelBottom - labelTop
        return top <= labelBottom + slack && bottom >= labelTop - slack
    }

    private fun sameLine(label: UiNode, other: UiNode): Boolean {
        val a = label.bounds.split(' ').mapNotNull { it.toIntOrNull() }
        val b = other.bounds.split(' ').mapNotNull { it.toIntOrNull() }
        return a.size == 4 && b.size == 4 && sameLine(a[1], a[3], b[1], b[3])
    }

    /** On or off for the switch beside the element (looks up at most three levels), or null when there is none. */
    fun switchState(nodes: List<UiNode>, selector: String): Boolean? {
        var top = find(nodes, selector)
        if (top < 0) return null
        val label = nodes[top]
        for (level in 0..3) {
            var end = top + 1
            while (end < nodes.size && nodes[end].depth > nodes[top].depth) end++
            val found = nodes.subList(top, end).filter { it.checked != null }
            // more than one means we have climbed past the row into the list
            if (found.isNotEmpty()) return found.singleOrNull()?.takeIf { sameLine(label, it) }?.checked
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
