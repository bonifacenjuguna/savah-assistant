package savah.assistant.script

import savah.assistant.core.ActionType
import savah.assistant.core.FlowVars
import savah.assistant.core.Step

enum class Tok { KEYWORD, CONSTANT, STRING, TEMPLATE, NUMBER, COMMENT, REGEX, IDENT, PUNCT, SPACE }

class Token(val kind: Tok, val start: Int, val end: Int)

/**
 * A small JavaScript tokenizer. It is used for colouring the editor, for reading what a script asks for before it runs, and for the
 * friendly messages about syntax the engine does not have. It never fails: unfinished strings, comments and templates simply end
 * where the text ends, which is exactly what an editor needs while someone is typing.
 */
object ScriptLexer {
    val KEYWORDS = setOf(
        "var", "let", "const", "function", "return", "if", "else", "for", "while", "do", "break", "continue", "switch", "case", "default",
        "try", "catch", "finally", "throw", "new", "delete", "typeof", "instanceof", "in", "void", "with", "debugger"
    )
    val CONSTANTS = setOf("null", "true", "false", "undefined", "NaN", "Infinity", "this")

    private val REGEX_AFTER = setOf("return", "typeof", "case", "do", "else", "in", "instanceof", "new", "delete", "void", "throw")

    fun lex(src: String): List<Token> {
        val out = ArrayList<Token>()
        val n = src.length
        var i = 0
        var lastKind: Tok? = null
        var lastText = ""

        fun add(kind: Tok, start: Int, end: Int) {
            val e = if (end > n) n else end
            out += Token(kind, start, e)
            if (kind != Tok.SPACE && kind != Tok.COMMENT) { lastKind = kind; lastText = src.substring(start, e) }
        }

        fun regexAllowed(): Boolean {
            val k = lastKind ?: return true
            return when (k) {
                Tok.PUNCT -> lastText != ")" && lastText != "]" && lastText != "}"
                Tok.KEYWORD -> lastText in REGEX_AFTER
                else -> false
            }
        }

        while (i < n) {
            val c = src[i]
            when {
                c.isWhitespace() -> {
                    var j = i + 1
                    while (j < n && src[j].isWhitespace()) j++
                    add(Tok.SPACE, i, j); i = j
                }
                c == '/' && i + 1 < n && src[i + 1] == '/' -> {
                    var j = i + 2
                    while (j < n && src[j] != '\n') j++
                    add(Tok.COMMENT, i, j); i = j
                }
                c == '/' && i + 1 < n && src[i + 1] == '*' -> {
                    val close = src.indexOf("*/", i + 2)
                    val j = if (close < 0) n else close + 2
                    add(Tok.COMMENT, i, j); i = j
                }
                c == '"' || c == '\'' -> {
                    var j = i + 1
                    while (j < n && src[j] != c && src[j] != '\n') { if (src[j] == '\\' && j + 1 < n) j += 2 else j++ }
                    if (j < n && src[j] == c) j++
                    add(Tok.STRING, i, j); i = if (j > n) n else j
                }
                c == '`' -> {
                    var j = i + 1
                    var depth = 0
                    var closed = false
                    while (j < n) {
                        val ch = src[j]
                        if (ch == '\\') { j += 2; continue }
                        if (depth == 0 && ch == '`') { j++; closed = true; break }
                        if (ch == '$' && j + 1 < n && src[j + 1] == '{') { depth++; j += 2; continue }
                        if (depth > 0 && ch == '}') { depth--; j++; continue }
                        j++
                    }
                    if (!closed && j > n) j = n
                    add(Tok.TEMPLATE, i, j); i = if (j > n) n else j
                }
                c.isDigit() || (c == '.' && i + 1 < n && src[i + 1].isDigit()) -> {
                    var j = i + 1
                    while (j < n) {
                        val ch = src[j]
                        val exponentSign = (ch == '+' || ch == '-') && (src[j - 1] == 'e' || src[j - 1] == 'E') && !(src.startsWith("0x", i) || src.startsWith("0X", i))
                        if (ch.isLetterOrDigit() || ch == '.' || ch == '_' || exponentSign) j++ else break
                    }
                    add(Tok.NUMBER, i, j); i = j
                }
                c.isLetter() || c == '_' || c == '$' -> {
                    var j = i + 1
                    while (j < n && (src[j].isLetterOrDigit() || src[j] == '_' || src[j] == '$')) j++
                    val word = src.substring(i, j)
                    val afterDot = lastKind == Tok.PUNCT && lastText == "."
                    val kind = when {
                        afterDot -> Tok.IDENT
                        word in KEYWORDS -> Tok.KEYWORD
                        word in CONSTANTS -> Tok.CONSTANT
                        else -> Tok.IDENT
                    }
                    add(kind, i, j); i = j
                }
                c == '/' && regexAllowed() -> {
                    var j = i + 1
                    var inClass = false
                    var closed = false
                    while (j < n && src[j] != '\n') {
                        val ch = src[j]
                        if (ch == '\\') { j += 2; continue }
                        if (ch == '[') inClass = true else if (ch == ']') inClass = false
                        else if (ch == '/' && !inClass) { closed = true; break }
                        j++
                    }
                    if (closed) {
                        j++
                        while (j < n && src[j].isLetter()) j++
                        add(Tok.REGEX, i, j); i = if (j > n) n else j
                    } else { add(Tok.PUNCT, i, i + 1); i++ }
                }
                else -> { add(Tok.PUNCT, i, i + 1); i++ }
            }
        }
        return out
    }
}

/** Line and column arithmetic. Lines and columns start at 1. */
object ScriptText {
    fun lineStarts(src: String): IntArray {
        var count = 1
        for (ch in src) if (ch == '\n') count++
        val starts = IntArray(count)
        var k = 1
        for (i in src.indices) if (src[i] == '\n') { starts[k++] = i + 1 }
        return starts
    }

    fun lineCol(starts: IntArray, offset: Int): Pair<Int, Int> {
        val r = java.util.Arrays.binarySearch(starts, offset)
        val idx = if (r >= 0) r else -r - 2
        val line = if (idx < 0) 0 else idx
        return Pair(line + 1, offset - starts[line] + 1)
    }

    fun lineCount(src: String): Int = src.count { it == '\n' } + 1

    /** The text of line [line] (1 based), without its line break. Empty when there is no such line. */
    fun lineText(src: String, line: Int): String {
        if (line < 1) return ""
        val starts = lineStarts(src)
        if (line > starts.size) return ""
        val from = starts[line - 1]
        val to = if (line < starts.size) starts[line] - 1 else src.length
        return src.substring(from, maxOf(from, to))
    }

    /** Offset of the start of [line] (1 based), clamped to the text. */
    fun offsetOf(src: String, line: Int): Int {
        val starts = lineStarts(src)
        return starts[(line - 1).coerceIn(0, starts.size - 1)]
    }

    /** The text of a string token without its quotes, with the common escapes undone. */
    fun unquote(token: String): String {
        if (token.length < 2) return ""
        val body = token.substring(1, if (token.last() == token.first()) token.length - 1 else token.length)
        if (!body.contains('\\')) return body
        val sb = StringBuilder()
        var i = 0
        while (i < body.length) {
            val ch = body[i]
            if (ch == '\\' && i + 1 < body.length) {
                when (val nx = body[i + 1]) {
                    'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                    else -> sb.append(nx)
                }
                i += 2
            } else { sb.append(ch); i++ }
        }
        return sb.toString()
    }
}

/** A use of the Savah API found in the text. [literal] is the first argument when it was typed as a plain string. */
class ApiCall(val name: String, val line: Int, val column: Int, val literal: String?, val isCall: Boolean = true)

/** What reading a script (not running it) shows. */
class ScriptFacts(
    val calls: List<ApiCall>,
    val unknown: List<ApiCall>,
    val needs: Set<ScriptPermission>,
    val varsRead: Set<String>,
    val varsWritten: Set<String>,
    val lineCount: Int
) {
    fun count(name: String): Int = calls.count { it.name == name }
    fun literals(name: String): List<String> = calls.filter { it.name == name }.mapNotNull { it.literal }
    /** True when the script looks at the screen at all. */
    val readsScreen: Boolean get() = ScriptPermission.SCREEN_READ in needs
}

object ScriptScan {
    @Volatile private var memo: Pair<String, ScriptFacts>? = null

    private val SCREEN_FUNCTIONS = Regex("\\b(onScreen|screenText|appActive)\\s*\\(")

    fun hasCode(src: String): Boolean = ScriptLexer.lex(src).any { it.kind != Tok.SPACE && it.kind != Tok.COMMENT }

    fun isBlank(src: String): Boolean = !hasCode(src)

    /** Reads the script. Cached for the last text, so asking again while the text has not changed costs nothing. */
    fun analyze(src: String): ScriptFacts {
        val m = memo
        if (m != null && m.first == src) return m.second
        val f = compute(src)
        memo = Pair(src, f)
        return f
    }

    private fun compute(src: String): ScriptFacts {
        val toks = ScriptLexer.lex(src).filter { it.kind != Tok.SPACE && it.kind != Tok.COMMENT }
        val starts = ScriptText.lineStarts(src)
        fun text(i: Int) = src.substring(toks[i].start, toks[i].end)
        fun punct(i: Int, ch: String) = i >= 0 && i < toks.size && toks[i].kind == Tok.PUNCT && text(i) == ch
        fun literalAt(i: Int): String? =
            if (i < toks.size && toks[i].kind == Tok.STRING && (punct(i + 1, ",") || punct(i + 1, ")"))) ScriptText.unquote(text(i)) else null

        val calls = ArrayList<ApiCall>()
        val unknown = ArrayList<ApiCall>()
        val needs = LinkedHashSet<ScriptPermission>()
        val read = LinkedHashSet<String>()
        val written = LinkedHashSet<String>()

        var i = 0
        while (i < toks.size) {
            val t = toks[i]
            if (t.kind == Tok.IDENT) {
                val name = text(i)
                val afterDot = punct(i - 1, ".")
                if (!afterDot && name in ScriptApi.owners && punct(i + 1, ".") && i + 2 < toks.size && toks[i + 2].kind == Tok.IDENT) {
                    val full = name + "." + text(i + 2)
                    val lc = ScriptText.lineCol(starts, t.start)
                    val isCall = punct(i + 3, "(")
                    val lit = if (isCall) literalAt(i + 4) else null
                    val call = ApiCall(full, lc.first, lc.second, lit, isCall)
                    val entry = ScriptApi.find(full)
                    if (entry == null) unknown += call
                    else {
                        calls += call
                        entry.needs?.let { needs += it }
                        when (full) {
                            "av.check" -> if (lit != null) {
                                if (lit.startsWith("VAR_") || lit == "EXPR" || lit == "LOGIC") needs += ScriptPermission.VARIABLES
                                if (lit.startsWith("ELEMENT_") || lit.startsWith("TEXT_") || lit == "APP_ACTIVE") needs += ScriptPermission.SCREEN_READ
                            }
                            "av.expr", "av.formula" -> if (lit != null && SCREEN_FUNCTIONS.containsMatchIn(lit)) needs += ScriptPermission.SCREEN_READ
                            "vars.get", "vars.has" -> if (lit != null && FlowVars.isValidName(lit)) read += lit
                            "vars.set" -> if (lit != null && FlowVars.isValidName(lit)) written += lit
                            "vars.add" -> if (lit != null && FlowVars.isValidName(lit)) { read += lit; written += lit }
                        }
                    }
                    i += 3
                    continue
                }
                if (!afterDot && name == "sleep" && punct(i + 1, "(")) {
                    val lc = ScriptText.lineCol(starts, t.start)
                    calls += ApiCall("sleep", lc.first, lc.second, null)
                }
            }
            i++
        }
        return ScriptFacts(calls, unknown, needs, read, written, ScriptText.lineCount(src))
    }

    /**
     * The steps a script amounts to, written as ordinary flow steps. The flow's other tools (the safety review, the scheduler's
     * "does this need the screen" check, the apps list in Smart Analysis) read a flow through its steps, so a script flow is shown
     * to them in the only terms they know. Targets are kept when they were typed as plain text, so "taps Pay now" is noticed.
     */
    fun steps(src: String): List<Step> {
        val out = ArrayList<Step>()
        for (c in analyze(src).calls) {
            val s = when (c.name) {
                "av.click" -> Step(ActionType.CLICK, c.literal ?: "…")
                "av.scrollForward" -> Step(ActionType.SCROLL_FORWARD, c.literal ?: "")
                "av.scrollBack" -> Step(ActionType.SCROLL_BACKWARD, c.literal ?: "")
                "av.back" -> Step(ActionType.BACK)
                "av.home" -> Step(ActionType.HOME)
                "av.launch" -> Step(ActionType.LAUNCH_APP, c.literal ?: "")
                "av.screenshot" -> Step(ActionType.SCREENSHOT)
                "av.toast" -> Step(ActionType.NOTIFY, "")
                "av.read", "av.text" -> Step(ActionType.READ_TEXT, "")
                "av.readScreen" -> Step(ActionType.READ_OCR, "")
                "vars.set", "vars.add" -> Step(ActionType.SET_VAR, "")
                else -> null
            }
            if (s != null && out.size < 200) out += s
        }
        return out
    }
}
