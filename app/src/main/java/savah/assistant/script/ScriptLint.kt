package savah.assistant.script

import savah.assistant.core.ConditionType
import savah.assistant.core.FlowIssue
import savah.assistant.core.FlowVars
import savah.assistant.core.Workflow
import savah.assistant.logic.Expr

/**
 * Reads a script and says what is wrong or worth knowing, without running any of it. Pure Kotlin. Syntax that the engine does not
 * have (classes, async/await, `?.`) is named in plain words here, because the engine's own message for it ("missing ; before
 * statement") does not help anyone.
 */
object ScriptLint {

    private fun err(starts: IntArray, offset: Int, message: String, hint: String = "") =
        ScriptText.lineCol(starts, offset).let { ScriptProblem(it.first, it.second, ProblemLevel.ERROR, message, hint) }

    private fun warn(starts: IntArray, offset: Int, message: String, hint: String = "") =
        ScriptText.lineCol(starts, offset).let { ScriptProblem(it.first, it.second, ProblemLevel.WARNING, message, hint) }

    /** True for a problem that is about the way the code is written, so the engine's own syntax message would only repeat it. */
    fun isSyntaxClass(p: ScriptProblem): Boolean = p.isError && p.hint == SYNTAX_HINT

    const val SYNTAX_HINT = "Not available in Savah scripts"

    /**
     * [granted] (when given) adds a warning for each permission the code needs and does not have. [supported] (when given) warns
     * about apps that are not in Supported Apps.
     */
    fun check(src: String, granted: Set<ScriptPermission>? = null, supported: Set<String>? = null): List<ScriptProblem> {
        val out = ArrayList<ScriptProblem>()
        if (src.length > ScriptCaps.MAX_SOURCE) out += ScriptProblem(0, 0, ProblemLevel.ERROR, "The script is longer than ${ScriptCaps.MAX_SOURCE} characters.")
        if (!ScriptScan.hasCode(src)) { out += ScriptProblem(0, 0, ProblemLevel.INFO, "The script is empty."); return out }

        val all = ScriptLexer.lex(src)
        val toks = all.filter { it.kind != Tok.SPACE && it.kind != Tok.COMMENT }
        val starts = ScriptText.lineStarts(src)
        fun text(i: Int) = src.substring(toks[i].start, toks[i].end)
        fun at(i: Int) = i >= 0 && i < toks.size
        fun punct(i: Int, ch: String) = at(i) && toks[i].kind == Tok.PUNCT && text(i) == ch

        // ---- syntax the engine does not have
        for (i in toks.indices) {
            val t = toks[i]
            val prevDot = punct(i - 1, ".")
            if (t.kind == Tok.IDENT && !prevDot) {
                val tx = text(i)
                when (tx) {
                    "class" -> if (at(i + 1) && toks[i + 1].kind == Tok.IDENT)
                        out += err(starts, t.start, "Classes are not available.", SYNTAX_HINT)
                    "async" -> if (at(i + 1) && (text(i + 1) == "function" || toks[i + 1].kind == Tok.IDENT || punct(i + 1, "(")))
                        out += err(starts, t.start, "async functions are not available, and not needed: every av call waits for its result.", SYNTAX_HINT)
                    "await" -> if (at(i + 1) && toks[i + 1].kind == Tok.IDENT)
                        out += err(starts, t.start, "await is not available, and not needed: every av call waits for its result. Remove it.", SYNTAX_HINT)
                    "import" -> if (at(i + 1) && (toks[i + 1].kind == Tok.STRING || punct(i + 1, "{") || punct(i + 1, "*")))
                        out += err(starts, t.start, "import is not available. A script is a single file.", SYNTAX_HINT)
                    "export" -> if (at(i + 1) && (toks[i + 1].kind == Tok.KEYWORD || toks[i + 1].kind == Tok.IDENT))
                        out += err(starts, t.start, "export is not available. A script is a single file.", SYNTAX_HINT)
                    "eval" -> if (punct(i + 1, "("))
                        out += warn(starts, t.start, "eval runs text as code. It is slow and hides mistakes. The usual limits still apply to it.")
                }
            }
            if (t.kind == Tok.PUNCT && text(i) == "?" && at(i + 1) && toks[i + 1].kind == Tok.PUNCT && toks[i + 1].start == t.end) {
                val nx = text(i + 1)
                if (nx == "?") out += err(starts, t.start, "?? is not available. Use  value !== null && value !== undefined ? value : fallback.", SYNTAX_HINT)
                else if (nx == "." && !(at(i + 2) && toks[i + 2].kind == Tok.NUMBER && toks[i + 2].start == toks[i + 1].end))
                    out += err(starts, t.start, "?. is not available. Check with if, or with && before the dot.", SYNTAX_HINT)
            }
            if (t.kind == Tok.KEYWORD && text(i) == "new" && at(i + 1) && toks[i + 1].kind == Tok.IDENT && text(i + 1) == "Function")
                out += warn(starts, t.start, "new Function builds code from text. It is slow and hides mistakes.")
        }

        // ---- the Savah API
        val facts = ScriptScan.analyze(src)
        for (u in facts.unknown) {
            val owner = u.name.substringBefore('.'); val member = u.name.substringAfter('.')
            val close = ScriptApi.closest(owner, member)
            out += ScriptProblem(u.line, u.column, ProblemLevel.ERROR, "$owner.$member is not part of the Savah API.",
                if (close != null) "Did you mean $owner.$close?" else "Open the API reference to see what is available.")
        }
        for (c in facts.calls) {
            val entry = ScriptApi.find(c.name) ?: continue
            if (c.isCall && !entry.isCall) out += ScriptProblem(c.line, c.column, ProblemLevel.ERROR, "${c.name} is a value, not a function. Remove the ().")
            val lit = c.literal
            when (c.name) {
                "vars.get", "vars.has" -> if (lit != null && !FlowVars.isValidName(lit))
                    out += ScriptProblem(c.line, c.column, ProblemLevel.ERROR, "“${lit.take(30)}” is not a valid variable name.", "Start with a letter. Use letters, digits and _ (up to 24).")
                "vars.set", "vars.add" -> if (lit != null) {
                    if (!FlowVars.isValidName(lit)) out += ScriptProblem(c.line, c.column, ProblemLevel.ERROR, "“${lit.take(30)}” is not a valid variable name.", "Start with a letter. Use letters, digits and _ (up to 24).")
                    else if (lit in FlowVars.SYSTEM) out += ScriptProblem(c.line, c.column, ProblemLevel.ERROR, "“$lit” is built in and cannot be changed.")
                }
                "av.check" -> if (lit != null && ConditionType.entries.none { it.name == lit })
                    out += ScriptProblem(c.line, c.column, ProblemLevel.ERROR, "“${lit.take(30)}” is not a condition type.", "Use a name such as VAR_EQUALS, ELEMENT_EXISTS or EXPR.")
                "av.expr", "av.formula" -> if (lit != null) {
                    val src2 = if (c.name == "av.formula") lit.trim().removePrefix("=") else lit
                    val parsed = Expr.parse(src2)
                    if (!parsed.ok) out += ScriptProblem(c.line, c.column, ProblemLevel.ERROR, (if (c.name == "av.expr") "Expression: " else "Formula: ") + (parsed.error ?: "not written correctly."))
                }
                "av.launch" -> if (lit != null && supported != null && lit !in supported)
                    out += ScriptProblem(c.line, c.column, ProblemLevel.WARNING, "“$lit” is not in Supported Apps, so av.launch will refuse it.", "Add the app in Supported Apps.")
            }
        }
        if (granted != null) {
            val firstUse = LinkedHashMap<ScriptPermission, ApiCall>()
            for (c in facts.calls) {
                val p = ScriptApi.find(c.name)?.needs ?: continue
                if (p !in granted && p !in firstUse) firstUse[p] = c
            }
            // calls whose need depends on their argument (av.check, av.expr)
            for (p in facts.needs) if (p !in granted && p !in firstUse) {
                val c = facts.calls.firstOrNull { it.name == "av.check" || it.name == "av.expr" || it.name == "av.formula" }
                if (c != null) firstUse[p] = c
            }
            for ((p, c) in firstUse) out += ScriptProblem(c.line, c.column, ProblemLevel.WARNING, "${c.name} needs the “${p.label}” permission.", "Open Permissions and allow it.")
        }

        // ---- loops that can only end at the limit
        for (i in toks.indices) {
            if (!(toks[i].kind == Tok.KEYWORD)) continue
            val tx = text(i)
            var bodyStart = -1
            if (tx == "while" && punct(i + 1, "(") && at(i + 2) && (text(i + 2) == "true" || text(i + 2) == "1") && punct(i + 3, ")")) bodyStart = i + 4
            if (tx == "for" && punct(i + 1, "(") && punct(i + 2, ";") && punct(i + 3, ";") && punct(i + 4, ")")) bodyStart = i + 5
            if (bodyStart < 0 || !punct(bodyStart, "{")) continue
            var depth = 0; var j = bodyStart; var exit = false
            while (j < toks.size) {
                if (punct(j, "{")) depth++
                else if (punct(j, "}")) { depth--; if (depth == 0) break }
                else if (toks[j].kind == Tok.KEYWORD && (text(j) == "break" || text(j) == "return" || text(j) == "throw")) exit = true
                else if (toks[j].kind == Tok.IDENT && (text(j) == "stop" || text(j) == "fail") && punct(j - 1, ".")) exit = true
                j++
            }
            if (!exit) out += warn(starts, toks[i].start, "This loop has no way out except the run limit.", "Add a break, a return, or av.stop() for when it should end.")
        }
        return out
    }
}

/** The script side of "is this flow ready to run". */
object ScriptChecks {

    /** Everything wrong with [src], the engine's own syntax message included when the lint above did not already explain it. */
    fun all(src: String, granted: Set<ScriptPermission>? = null, supported: Set<String>? = null): List<ScriptProblem> {
        val lint = ScriptLint.check(src, granted, supported)
        if (!ScriptScan.hasCode(src) || src.length > ScriptCaps.MAX_SOURCE || lint.any { ScriptLint.isSyntaxClass(it) }) return lint
        val syntax = ScriptEngine.syntax(src)
        return if (syntax == null) lint else (listOf(syntax) + lint).sortedWith(compareBy({ it.level.ordinal }, { it.line }))
    }

    /** Problems of a script-run flow in the form the flow checker uses. A missing permission blocks, because the run would stop at that call. */
    fun issues(w: Workflow, supportedApps: Set<String>): List<FlowIssue> {
        val s = w.script ?: return listOf(FlowIssue(null, "The flow has no script."))
        val out = ArrayList<FlowIssue>()
        if (!s.language.available) { out += FlowIssue(null, "${s.language.label} scripts are not available yet. Switch the script to JavaScript."); return out }
        if (!s.hasCode()) { out += FlowIssue(null, "The script is empty. Write something, or open Examples."); return out }
        if (w.targetPackage.isNotBlank() && w.targetPackage !in supportedApps) out += FlowIssue(null, "The target app is not in Supported Apps.")
        for (p in all(s.source, s.granted, supportedApps)) {
            if (p.level == ProblemLevel.INFO) continue
            val missingPermission = p.level == ProblemLevel.WARNING && p.message.contains("permission")
            val where = if (p.line > 0) "Script, line ${p.line}: " else "Script: "
            out += FlowIssue(null, where + p.message, blocking = p.isError || missingPermission)
        }
        return out
    }
}
