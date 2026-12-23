package savah.assistant.understand

import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Turns everyday wording into a command the rules already know ("it's too dark" into "torch on"). The wording lives in
 * resources/savah/understand.rules, which tools/understand-checks runs too, so keep this class and that script alike.
 */
object Rewriter {
    /** [guess] means the meaning was inferred, so voice asks before doing it. */
    data class Out(val text: String, val changed: Boolean, val guess: Boolean)

    private class Line(val kind: Char, val pattern: Pattern, val out: String)

    private val lines: List<Line> by lazy { load() }

    private fun load(): List<Line> {
        val text = Rewriter::class.java.getResourceAsStream("/savah/understand.rules")?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        val macros = LinkedHashMap<String, String>()
        fun expand(p: String) = macros.entries.fold(p) { s, (name, body) -> s.replace("{$name}", body) }
        fun compile(p: String) = Pattern.compile(expand(p), Pattern.CASE_INSENSITIVE)
        val out = mutableListOf<Line>()
        for (line in text.lines()) {
            if (line.isBlank() || line.startsWith("#")) continue
            val kind = line[0]
            val rest = line.substring(2)
            if (kind == 'F') { out += Line(kind, compile(rest), ""); continue }
            val left = rest.substringBefore(" => ")
            val right = rest.substringAfter(" => ")
            if (kind == 'D') macros[left] = expand(right) else out += Line(kind, compile(left), right)
        }
        return out
    }

    private val slot = Regex("\\$\\{(\\w+)\\}")

    private fun fill(template: String, m: Matcher) = slot.replace(template) { g ->
        val name = g.groupValues[1]
        val index = name.toIntOrNull()
        (if (index != null) m.group(index) else m.group(name)).orEmpty()
    }

    private fun replaceAll(line: Line, input: String): String {
        val m = line.pattern.matcher(input)
        val out = StringBuilder()
        var last = 0
        while (m.find()) {
            out.append(input, last, m.start()).append(fill(line.out, m))
            last = m.end()
        }
        return out.append(input.substring(last)).toString()
    }

    private fun tidy(text: String) = text.replace('’', '\'').replace(Regex("\\s+"), " ").trim().trimEnd('.', '!', '?', ' ', ',')

    private fun polite(text: String): String {
        var s = text
        var changed = true
        while (changed) {
            changed = false
            for (l in lines) if (l.kind == 'F') {
                val t = l.pattern.matcher(s).replaceFirst("").trim()
                if (t.isNotEmpty() && t != s) { s = t; changed = true }
            }
        }
        return s
    }

    /** Time wording made standard: "half an hour" into "30 minutes". */
    fun times(text: String): String = lines.filter { it.kind == 'T' }.fold(text) { s, l -> replaceAll(l, s) }

    fun rewrite(input: String): Out {
        val original = tidy(input)
        val s = polite(original)
        val timed = times(s)
        for (l in lines) {
            if (l.kind !in "RrMm") continue
            val m = l.pattern.matcher(if (l.kind == 'M' || l.kind == 'm') timed else s)
            if (!m.matches()) continue
            // A time Savah chose itself ("tomorrow" became 9:00) is a guess too.
            val invented = (l.kind == 'M' || l.kind == 'm') && timed != s && s.none { it.isDigit() } && timed.any { it.isDigit() }
            return Out(fill(l.out, m).trim(), true, l.kind.isLowerCase() || invented)
        }
        return Out(s, s != original, false)
    }
}
