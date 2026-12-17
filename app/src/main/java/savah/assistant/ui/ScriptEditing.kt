package savah.assistant.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import savah.assistant.script.ScriptApi
import savah.assistant.script.ScriptLexer
import savah.assistant.script.ScriptText
import savah.assistant.script.Tok

/**
 * What a code editor does for you while you type, as plain functions on [TextFieldValue] so they can be tested without a screen:
 * keeping the indent of the line above, closing brackets and quotes, typing over a closing one that is already there, removing
 * a pair when its opening half is deleted, commenting lines, and tidying the indentation of a whole script.
 */
object ScriptEditing {
    private val CLOSER = mapOf('(' to ')', '[' to ']', '{' to '}')
    private val QUOTES = setOf('"', '\'', '`')
    private fun isWord(c: Char) = c.isLetterOrDigit() || c == '_' || c == '$'

    /** Called with the field's previous and new value. Returns the value to keep, which is [nv] unless a helper applies. */
    fun afterTyping(old: TextFieldValue, nv: TextFieldValue): TextFieldValue {
        val ot = old.text
        val nt = nv.text
        if (!nv.selection.collapsed || !old.selection.collapsed) return nv
        if (nt.length == ot.length + 1) return afterInsert(old, nv)
        if (nt.length == ot.length - 1) return afterDelete(old, nv)
        return nv
    }

    private fun afterInsert(old: TextFieldValue, nv: TextFieldValue): TextFieldValue {
        val ot = old.text
        val nt = nv.text
        val pos = nv.selection.start - 1
        if (pos < 0 || pos != old.selection.start || pos >= nt.length) return nv
        if (nt.removeRange(pos, pos + 1) != ot) return nv
        val typed = nt[pos]
        val next: Char? = if (pos + 1 < nt.length) nt[pos + 1] else null
        val prev: Char? = if (pos > 0) nt[pos - 1] else null

        if (typed == '\n') {
            val lineStart = ot.lastIndexOf('\n', pos - 1) + 1
            val before = ot.substring(lineStart, pos)
            val indent = before.takeWhile { it == ' ' || it == '\t' }
            val t = before.trimEnd()
            val opens = t.endsWith("{") || t.endsWith("(") || t.endsWith("[")
            val extra = if (opens) "  " else ""
            val closesRight = opens && next != null && (next == '}' || next == ')' || next == ']')
            val head = nt.substring(0, pos + 1)
            val tail = nt.substring(pos + 1)
            return if (closesRight) {
                val text = head + indent + extra + "\n" + indent + tail
                TextFieldValue(text, TextRange(pos + 1 + indent.length + extra.length))
            } else {
                TextFieldValue(head + indent + extra + tail, TextRange(pos + 1 + indent.length + extra.length))
            }
        }
        // typing a closing bracket or quote that is already there moves over it
        if ((typed == ')' || typed == ']' || typed == '}' || typed in QUOTES) && next == typed) {
            return TextFieldValue(ot, TextRange(pos + 1))
        }
        val closer = CLOSER[typed]
        if (closer != null) {
            if (next != null && isWord(next)) return nv
            return TextFieldValue(nt.substring(0, pos + 1) + closer + nt.substring(pos + 1), TextRange(pos + 1))
        }
        if (typed in QUOTES) {
            if (prev != null && isWord(prev)) return nv
            if (next != null && isWord(next)) return nv
            return TextFieldValue(nt.substring(0, pos + 1) + typed + nt.substring(pos + 1), TextRange(pos + 1))
        }
        return nv
    }

    private fun afterDelete(old: TextFieldValue, nv: TextFieldValue): TextFieldValue {
        val ot = old.text
        val nt = nv.text
        val d = nv.selection.start
        if (d < 0 || d >= ot.length || d != old.selection.start - 1) return nv
        if (ot.removeRange(d, d + 1) != nt) return nv
        val gone = ot[d]
        val closer = CLOSER[gone] ?: if (gone in QUOTES) gone else null
        if (closer != null && d < nt.length && nt[d] == closer) {
            return TextFieldValue(nt.removeRange(d, d + 1), TextRange(d))
        }
        return nv
    }

    /** Puts "// " in front of the lines the selection touches, or takes it away when they are all commented already. */
    fun toggleComment(v: TextFieldValue): TextFieldValue {
        val t = v.text
        val a = minOf(v.selection.start, v.selection.end)
        val b = maxOf(v.selection.start, v.selection.end)
        val first = t.lastIndexOf('\n', a - 1) + 1
        val lastEnd = t.indexOf('\n', b).let { if (it < 0) t.length else it }
        val block = t.substring(first, lastEnd)
        val lines = block.split('\n')
        val real = lines.filter { it.isNotBlank() }
        val allCommented = real.isNotEmpty() && real.all { it.trimStart().startsWith("//") }
        val minIndent = real.minOfOrNull { l -> l.length - l.trimStart().length } ?: 0
        val out = lines.map { l ->
            if (l.isBlank()) l
            else if (allCommented) {
                val i = l.indexOf("//")
                val rest = l.substring(i + 2).removePrefix(" ")
                l.substring(0, i) + rest
            } else l.substring(0, minOf(minIndent, l.length)) + "// " + l.substring(minOf(minIndent, l.length))
        }
        val newBlock = out.joinToString("\n")
        val delta = newBlock.length - block.length
        val text = t.substring(0, first) + newBlock + t.substring(lastEnd)
        val selEnd = (v.selection.end + delta).coerceIn(0, text.length)
        val selStart = if (v.selection.collapsed) selEnd else (v.selection.start + (if (v.selection.start > first) (out.first().length - lines.first().length) else 0)).coerceIn(0, text.length)
        return TextFieldValue(text, TextRange(selStart, selEnd))
    }

    /**
     * Re-indents a script by its brackets: two spaces per level, a line that starts with a closing bracket stepping back, trailing
     * spaces removed. Lines inside a multi-line comment, string or template are left exactly as they are.
     */
    fun tidy(src: String): String {
        if (src.isEmpty()) return src
        val toks = ScriptLexer.lex(src)
        val starts = ScriptText.lineStarts(src)
        val n = starts.size
        val untouched = BooleanArray(n)
        val delta = IntArray(n)
        val startsWithCloser = BooleanArray(n)
        val seenFirst = BooleanArray(n)
        for (t in toks) {
            val (l0, _) = ScriptText.lineCol(starts, t.start)
            val (l1, _) = ScriptText.lineCol(starts, maxOf(t.start, t.end - 1))
            if (t.kind == Tok.SPACE) continue
            if ((t.kind == Tok.COMMENT || t.kind == Tok.TEMPLATE || t.kind == Tok.STRING) && l1 > l0) for (l in (l0 + 1)..l1) untouched[l - 1] = true
            val li = l0 - 1
            if (!seenFirst[li]) {
                seenFirst[li] = true
                if (t.kind == Tok.PUNCT) { val c = src[t.start]; if (c == '}' || c == ')' || c == ']') startsWithCloser[li] = true }
            }
            if (t.kind == Tok.PUNCT) {
                val ch = src[t.start]
                if (ch == '{' || ch == '(' || ch == '[') delta[li]++
                else if (ch == '}' || ch == ')' || ch == ']') delta[li]--
            }
        }
        val sb = StringBuilder()
        var depth = 0
        for (i in 0 until n) {
            val from = starts[i]
            val to = if (i + 1 < n) starts[i + 1] - 1 else src.length
            val line = src.substring(from, maxOf(from, to))
            if (untouched[i]) sb.append(line)
            else {
                val body = line.trim()
                val level = maxOf(0, depth - (if (startsWithCloser[i]) 1 else 0))
                if (body.isNotEmpty()) sb.append("  ".repeat(level)).append(body)
            }
            if (i < n - 1) sb.append('\n')
            depth = maxOf(0, depth + delta[i])
        }
        return sb.toString()
    }

    /** The word being typed at [cursor], including a leading "av." style owner, or "" when there is none. */
    fun wordBefore(text: String, cursor: Int): String {
        var i = cursor.coerceIn(0, text.length)
        val end = i
        while (i > 0 && (isWord(text[i - 1]) || text[i - 1] == '.')) i--
        val w = text.substring(i, end)
        // not a suggestion target when it is the tail of a number or inside a string we cannot tell about: keep it simple
        return if (w.isNotEmpty() && w[0].isDigit()) "" else w
    }

    /** Names the script declares itself, so they can be suggested while typing. */
    fun declaredNames(text: String): List<String> =
        Regex("\\b(?:var|let|const|function)\\s+([A-Za-z_$][A-Za-z0-9_$]*)").findAll(text).map { it.groupValues[1] }.distinct().toList()

    data class Suggestion(val label: String, val insert: String, val back: Int, val detail: String)

    fun suggestionsFor(text: String, cursor: Int, limit: Int = 8): List<Suggestion> {
        val w = wordBefore(text, cursor)
        if (w.length < 2 && !w.endsWith(".")) return emptyList()
        val out = ArrayList<Suggestion>()
        for (e in ScriptApi.suggest(w, limit)) out += Suggestion(e.member.ifEmpty { e.name }, e.snippet, e.back, e.signature)
        if (!w.contains('.')) {
            val lower = w.lowercase()
            for (k in ScriptLexer.KEYWORDS) if (k.startsWith(lower) && k != w) out += Suggestion(k, k + " ", 0, "keyword")
            for (n in declaredNames(text)) if (n.lowercase().startsWith(lower) && n != w) out += Suggestion(n, n, 0, "yours")
        }
        return out.distinctBy { it.label + it.insert }.take(limit)
    }
}

/**
 * The text of the editor and everything that goes with it: the cursor, undo and redo, and the breakpoints. Typing goes through
 * [onChange], which applies the typing helpers, remembers a step to undo to and moves the breakpoints with their lines.
 */
class ScriptEditorState(initial: String) {
    var value by mutableStateOf(TextFieldValue(initial))
        private set
    var breakpoints by mutableStateOf(emptySet<Int>())
        private set
    /** Asked of the editor view: scroll this line (1 based) into view. [revealTick] changes on every request, so asking for the same line twice works. */
    var revealLine by mutableIntStateOf(0)
        private set
    var revealTick by mutableIntStateOf(0)
        private set
    /** Bumped on every undo or redo step, so buttons that depend on them redraw. */
    var history by mutableIntStateOf(0)
        private set

    private val undoStack = ArrayList<TextFieldValue>()
    private val redoStack = ArrayList<TextFieldValue>()
    private var lastPush = 0L

    val text: String get() = value.text
    val canUndo: Boolean get() = history >= 0 && undoStack.isNotEmpty()
    val canRedo: Boolean get() = history >= 0 && redoStack.isNotEmpty()

    fun onChange(nv: TextFieldValue, now: Long = System.currentTimeMillis()) {
        val old = value
        if (nv.text == old.text) { value = nv; return }
        val applied = ScriptEditing.afterTyping(old, nv).let { it.copy(text = it.text.take(savah.assistant.script.ScriptCaps.MAX_SOURCE)) }
        record(old, now)
        shiftBreakpoints(old.text, applied.text)
        value = applied
    }

    private fun record(old: TextFieldValue, now: Long, force: Boolean = false) {
        if (force || undoStack.isEmpty() || now - lastPush > 700L) {
            undoStack += TextFieldValue(old.text, old.selection)
            if (undoStack.size > 100) undoStack.removeAt(0)
        }
        lastPush = now
        redoStack.clear()
        history++
    }

    /** Replaces everything (an example, a generated script), as one step that can be undone. */
    fun replaceAll(text: String, now: Long = System.currentTimeMillis()) {
        val old = value
        undoStack += TextFieldValue(old.text, old.selection)
        if (undoStack.size > 100) undoStack.removeAt(0)
        redoStack.clear()
        lastPush = 0L
        breakpoints = emptySet()
        value = TextFieldValue(text.take(savah.assistant.script.ScriptCaps.MAX_SOURCE), TextRange(0))
        history++
    }

    /** Sets the text without an undo step: the flow was changed from outside (an undo of the whole flow, a restore). */
    fun resetTo(text: String) {
        if (text == value.text) return
        undoStack.clear(); redoStack.clear()
        value = TextFieldValue(text, TextRange(minOf(value.selection.start, text.length)))
        history++
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        redoStack += TextFieldValue(value.text, value.selection)
        val prev = undoStack.removeAt(undoStack.lastIndex)
        shiftBreakpoints(value.text, prev.text)
        value = prev
        lastPush = 0L
        history++
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        undoStack += TextFieldValue(value.text, value.selection)
        val nxt = redoStack.removeAt(redoStack.lastIndex)
        shiftBreakpoints(value.text, nxt.text)
        value = nxt
        lastPush = 0L
        history++
    }

    /** Types [s] at the cursor as the keyboard would, so brackets and quotes pair up. */
    fun type(s: String) {
        val v = value
        val a = minOf(v.selection.start, v.selection.end)
        val b = maxOf(v.selection.start, v.selection.end)
        val t = v.text.substring(0, a) + s + v.text.substring(b)
        onChange(TextFieldValue(t, TextRange(a + s.length)))
    }

    /** Puts [s] at the cursor exactly as given, with the cursor [back] characters from its end. */
    fun insert(s: String, back: Int = 0) {
        val v = value
        val a = minOf(v.selection.start, v.selection.end)
        val b = maxOf(v.selection.start, v.selection.end)
        val t = v.text.substring(0, a) + s + v.text.substring(b)
        onChange(TextFieldValue(t, TextRange((a + s.length - back).coerceIn(0, t.length))))
    }

    /** Replaces the [typedLength] characters before the cursor with [s]. */
    fun complete(typedLength: Int, s: String, back: Int) {
        val v = value
        val end = v.selection.end.coerceIn(0, v.text.length)
        val start = (end - typedLength).coerceAtLeast(0)
        val t = v.text.substring(0, start) + s + v.text.substring(end)
        onChange(TextFieldValue(t, TextRange((start + s.length - back).coerceIn(0, t.length))))
    }

    fun toggleComment() { onChange(ScriptEditing.toggleComment(value)) }

    fun tidy() {
        val t = ScriptEditing.tidy(value.text)
        if (t != value.text) onChange(TextFieldValue(t, TextRange(minOf(value.selection.start, t.length))), 0L)
    }

    fun goToLine(line: Int) {
        val off = ScriptText.offsetOf(value.text, line)
        value = value.copy(selection = TextRange(off))
        revealLine = line
        revealTick++
    }

    /** Selects [start] to [end] and brings it into view. */
    fun select(start: Int, end: Int) {
        val n = value.text.length
        val a = start.coerceIn(0, n); val b = end.coerceIn(0, n)
        value = value.copy(selection = TextRange(a, b))
        revealLine = value.text.substring(0, a).count { it == '\n' } + 1
        revealTick++
    }

    /** Replaces the whole text as one step that can be undone, without any typing helper (find and replace uses this). */
    fun setText(text: String, cursor: Int) {
        val old = value
        record(old, System.currentTimeMillis(), true)
        shiftBreakpoints(old.text, text)
        value = TextFieldValue(text.take(savah.assistant.script.ScriptCaps.MAX_SOURCE), TextRange(cursor.coerceIn(0, text.length)))
    }

    fun toggleBreakpoint(line: Int) {
        if (line < 1) return
        breakpoints = if (line in breakpoints) breakpoints - line else breakpoints + line
    }

    fun clearBreakpoints() { breakpoints = emptySet() }

    private fun shiftBreakpoints(oldT: String, newT: String) {
        if (breakpoints.isEmpty()) return
        val delta = ScriptText.lineCount(newT) - ScriptText.lineCount(oldT)
        if (delta == 0) return
        var p = 0
        val lim = minOf(oldT.length, newT.length)
        while (p < lim && oldT[p] == newT[p]) p++
        val line = oldT.substring(0, p).count { it == '\n' } + 1
        val max = ScriptText.lineCount(newT)
        breakpoints = breakpoints.mapNotNull { b ->
            when {
                b <= line -> b
                delta > 0 -> b + delta
                b <= line - delta -> null
                else -> b + delta
            }
        }.filter { it in 1..max }.toSet()
    }

    /** Where the cursor is: 1 based line and column. */
    fun cursor(): Pair<Int, Int> {
        val off = value.selection.end.coerceIn(0, value.text.length)
        val before = value.text.substring(0, off)
        val line = before.count { it == '\n' } + 1
        return Pair(line, off - (before.lastIndexOf('\n') + 1) + 1)
    }
}
