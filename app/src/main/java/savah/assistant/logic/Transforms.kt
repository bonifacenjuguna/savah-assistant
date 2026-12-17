package savah.assistant.logic

import savah.assistant.core.FlowVars
import savah.assistant.vars.VarRules
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Variable transformations: small, safe changes to a value as it is used, written after a bar inside the braces.
 *
 *     {price|num|round:1}      {name|trim|upper}      {date|addDays:7}      {title|before: - |default:Untitled}
 *
 * A transform never changes the variable itself, only the text that is put in its place. Up to [MAX_STEPS] can be chained.
 * Everything here is pure text work: no screen, no storage, no waiting. A transform that cannot be applied (a bad number
 * of days, text that is not a date) gives null, and the placeholder is then left as typed, exactly like an unknown variable.
 * Pure Kotlin, unit-tested.
 */
object Transforms {
    const val MAX_STEPS = 6

    /** [min] and [max] are how many values may follow the name. A last value may itself contain colons. */
    class Spec(val name: String, val min: Int, val max: Int, val hint: String, val example: String)

    val ALL: List<Spec> = listOf(
        Spec("trim", 0, 0, "Remove spaces at both ends", "{name|trim}"),
        Spec("upper", 0, 0, "CAPITAL LETTERS", "{name|upper}"),
        Spec("lower", 0, 0, "small letters", "{name|lower}"),
        Spec("title", 0, 0, "Each Word Starts Big", "{name|title}"),
        Spec("len", 0, 0, "How many characters", "{name|len}"),
        Spec("reverse", 0, 0, "Backwards", "{name|reverse}"),
        Spec("left", 1, 1, "The first N characters", "{name|left:3}"),
        Spec("right", 1, 1, "The last N characters", "{name|right:3}"),
        Spec("mid", 2, 2, "N characters from a position (1 is the first)", "{name|mid:2:4}"),
        Spec("word", 1, 1, "The Nth word (1 is the first)", "{name|word:2}"),
        Spec("before", 1, 1, "Everything before some text", "{name|before:-}"),
        Spec("after", 1, 1, "Everything after some text", "{name|after:Total:}"),
        Spec("replace", 2, 2, "Swap some text for other text", "{name|replace:a:b}"),
        Spec("remove", 1, 1, "Take some text out", "{name|remove:,}"),
        Spec("count", 1, 1, "How many times some text appears", "{name|count:a}"),
        Spec("prefix", 1, 1, "Put text in front", "{name|prefix:#}"),
        Spec("suffix", 1, 1, "Put text at the end", "{name|suffix:%}"),
        Spec("pad", 1, 2, "Fill to a width (zeros by default)", "{n|pad:3}"),
        Spec("default", 1, 1, "Use this when the value is empty", "{name|default:none}"),
        Spec("num", 0, 0, "The one number inside text, like 1,234.50", "{price|num}"),
        Spec("digits", 0, 0, "Keep only the digits", "{phone|digits}"),
        Spec("int", 0, 0, "Drop the decimals", "{n|int}"),
        Spec("round", 0, 1, "Round to N decimals (0 by default)", "{n|round:2}"),
        Spec("floor", 0, 0, "Round down", "{n|floor}"),
        Spec("ceil", 0, 0, "Round up", "{n|ceil}"),
        Spec("abs", 0, 0, "Remove a minus sign", "{n|abs}"),
        Spec("addDays", 1, 1, "Move a date by N days (negative goes back)", "{date|addDays:7}"),
        Spec("addMinutes", 1, 1, "Move a time by N minutes", "{time|addMinutes:30}"),
        Spec("dayName", 0, 0, "The weekday of a date, like Mon", "{date|dayName}")
    )

    private val byName: Map<String, Spec> = ALL.associateBy { it.name.lowercase() }

    fun spec(name: String): Spec? = byName[name.lowercase()]

    /** One step of a chain: the transform's name and its values. */
    class Call(val name: String, val args: List<String>)

    /** Reads "|trim|left:5" into steps. Null when anything in it is not a transform Savah knows, or is given the wrong number of values. */
    fun parse(chain: String): List<Call>? {
        if (chain.isEmpty()) return emptyList()
        if (!chain.startsWith("|")) return null
        val parts = chain.substring(1).split('|')
        if (parts.size > MAX_STEPS) return null
        val out = ArrayList<Call>()
        for (p in parts) {
            val colon = p.indexOf(':')
            val name = (if (colon < 0) p else p.substring(0, colon)).trim()
            val rest: String? = if (colon < 0) null else p.substring(colon + 1)
            val sp = spec(name) ?: return null
            val args: List<String> = when {
                sp.max == 0 -> { if (rest != null) return null; emptyList() }
                rest == null -> { if (sp.min > 0) return null; emptyList() }
                sp.max == 1 -> listOf(rest.orEmpty())
                else -> {
                    val r = rest.orEmpty()
                    val c2 = r.indexOf(':')
                    if (c2 < 0) { if (sp.min > 1) return null; listOf(r) } else listOf(r.substring(0, c2), r.substring(c2 + 1))
                }
            }
            out += Call(sp.name, args)
        }
        return out
    }

    /** Null when the chain can be used, otherwise a sentence about it (never about the value it will meet). */
    fun check(chain: String): String? {
        if (chain.isEmpty()) return null
        if (parse(chain) != null) return null
        val parts = chain.removePrefix("|").split('|')
        if (parts.size > MAX_STEPS) return "At most $MAX_STEPS transforms can be chained."
        for (p in parts) {
            val name = p.substringBefore(':').trim()
            val sp = spec(name) ?: return "There is no transform called \"${name.take(20)}\"."
            if (sp.max == 0 && p.contains(':')) return "${sp.name} does not take a value."
            if (sp.min > 0 && !p.contains(':')) {
                val sample = sp.example.substringAfter('|').trimEnd('}')
                return sp.name + " needs a value, like " + sample + "."
            }
        }
        return "That transform is not written correctly."
    }

    /** Applies a whole chain. Null when it cannot be used or a step cannot be applied. */
    fun apply(value: String, chain: String): String? {
        val calls = parse(chain) ?: return null
        var v = value
        for (c in calls) v = applyOne(c.name, v, c.args) ?: return null
        return v.take(FlowVars.MAX_VALUE)
    }

    /** One transform on its own. [args] are the values after the name. Null when it cannot be applied. Never throws. */
    fun applyOne(name: String, value: String, args: List<String>): String? =
        runCatching { run1(name.lowercase(), value, args) }.getOrNull()?.take(FlowVars.MAX_VALUE)

    private fun number(s: String): Double? = VarRules.parseNumber(s) ?: VarRules.extractNumber(s)
    private fun whole(s: String): Int? = s.trim().toIntOrNull()
    private fun fmt(d: Double): String = VarRules.fmt(d)

    private fun run1(n: String, v: String, a: List<String>): String? {
        when (n) {
            "trim" -> return v.trim()
            "upper" -> return v.uppercase(Locale.ROOT)
            "lower" -> return v.lowercase(Locale.ROOT)
            "title" -> return v.split(' ').joinToString(" ") { w -> w.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) } }
            "len" -> return v.length.toString()
            "reverse" -> return v.reversed()
            "left" -> { val k = whole(a[0]) ?: return null; return if (k in 0..FlowVars.MAX_VALUE) v.take(k) else null }
            "right" -> { val k = whole(a[0]) ?: return null; return if (k in 0..FlowVars.MAX_VALUE) v.takeLast(k) else null }
            "mid" -> {
                val start = whole(a[0]) ?: return null
                val count = whole(a[1]) ?: return null
                if (start < 1 || count < 0) return null
                if (start > v.length) return ""
                return v.substring(start - 1, minOf(v.length, start - 1 + count))
            }
            "word" -> {
                val k = whole(a[0]) ?: return null
                if (k < 1) return null
                val words = v.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                return words.getOrNull(k - 1) ?: ""
            }
            "before" -> { if (a[0].isEmpty()) return null; val i = v.indexOf(a[0]); return if (i < 0) "" else v.substring(0, i) }
            "after" -> { if (a[0].isEmpty()) return null; val i = v.indexOf(a[0]); return if (i < 0) "" else v.substring(i + a[0].length) }
            "replace" -> { if (a[0].isEmpty()) return null; return v.replace(a[0], a.getOrElse(1) { "" }) }
            "remove" -> { if (a[0].isEmpty()) return null; return v.replace(a[0], "") }
            "count" -> {
                if (a[0].isEmpty()) return null
                var c = 0; var i = 0
                while (true) { i = v.indexOf(a[0], i); if (i < 0) break; c++; i += a[0].length }
                return c.toString()
            }
            "prefix" -> return a[0] + v
            "suffix" -> return v + a[0]
            "pad" -> {
                val w = whole(a[0]) ?: return null
                if (w !in 0..100) return null
                val c = a.getOrNull(1)?.takeIf { it.isNotEmpty() }?.first() ?: '0'
                return v.padStart(w, c)
            }
            "default" -> return if (v.isBlank()) a[0] else v
            "num" -> return number(v)?.let { fmt(it) } ?: ""
            "digits" -> return v.filter { it in '0'..'9' }
            "int" -> return number(v)?.let { fmt(if (it < 0) Math.ceil(it) else Math.floor(it)) } ?: ""
            "floor" -> return number(v)?.let { fmt(Math.floor(it)) } ?: ""
            "ceil" -> return number(v)?.let { fmt(Math.ceil(it)) } ?: ""
            "abs" -> return number(v)?.let { fmt(Math.abs(it)) } ?: ""
            "round" -> {
                val places = if (a.isEmpty()) 0 else (whole(a[0]) ?: return null)
                if (places !in 0..8) return null
                val d = number(v) ?: return ""
                return fmt(BigDecimal.valueOf(d).setScale(places, RoundingMode.HALF_UP).toDouble())
            }
            "adddays" -> {
                val days = whole(a[0]) ?: return null
                if (days < -36_500 || days > 36_500) return null
                return LocalDate.parse(v.trim()).plusDays(days.toLong()).toString()
            }
            "addminutes" -> {
                val mins = whole(a[0]) ?: return null
                if (mins < -100_000 || mins > 100_000) return null
                val m = Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(v.trim()) ?: return null
                val h = m.groupValues[1].toInt(); val mi = m.groupValues[2].toInt()
                if (h > 23 || mi > 59) return null
                val total = Math.floorMod(h * 60 + mi + mins, 1440)
                return "%02d:%02d".format(Locale.US, total / 60, total % 60)
            }
            "dayname" -> return LocalDate.parse(v.trim()).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
        }
        return null
    }
}
