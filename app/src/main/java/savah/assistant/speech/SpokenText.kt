package savah.assistant.speech

/**
 * Turns what the recogniser writes ("set a timer for ten minutes") into what the command rules read ("set a timer for
 * 10 minutes"). Numbers change only where they are clearly a quantity or a time, so a title like "buy one get one" stays.
 * `tools/speech-checks` holds a Python twin; both are tested with `speech/tidy_vectors.tsv`.
 */
object SpokenText {
    private val small = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen",
        "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen").withIndex().associate { it.value to it.index.toLong() }
    private val tens = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety").withIndex().associate { it.value to (it.index + 2) * 10L }
    private val units = setOf("second", "seconds", "minute", "minutes", "hour", "hours", "day", "days", "week", "weeks", "percent", "am", "pm", "oclock",
        "people", "kilometers", "kilometres", "km", "miles", "kg", "kilos", "shillings", "dollars")
    private val before = setOf("split", "between", "volume", "plus", "minus", "times", "calculate")
    private val after = setOf("plus", "minus", "times", "divided", "multiplied")
    private val timeWords = setOf("today", "tomorrow", "tonight", "to")
    private val appNames = listOf("what's up" to "whatsapp", "whats app" to "whatsapp", "what's app" to "whatsapp", "you tube" to "youtube", "g mail" to "gmail",
        "face book" to "facebook", "tick tock" to "tiktok", "play store" to "play store")

    private class Tok(val words: String, val value: String?)

    private fun under100(w: List<String>, i: Int): Pair<Long, Int>? {
        val word = w.getOrNull(i) ?: return null
        tens[word]?.let { t ->
            val u = w.getOrNull(i + 1)?.let { small[it] }
            return if (u != null && u in 1L..9L) t + u to i + 2 else t to i + 1
        }
        return small[word]?.let { it to i + 1 }
    }

    private fun under1000(w: List<String>, i: Int): Pair<Long, Int>? {
        val a = under100(w, i) ?: if ((w.getOrNull(i) == "a" || w.getOrNull(i) == "an") && (w.getOrNull(i + 1) == "hundred" || w.getOrNull(i + 1) == "thousand")) 1L to i + 1 else return null
        if (w.getOrNull(a.second) != "hundred") return a
        var value = a.first * 100
        var next = a.second + 1
        under100(w, if (w.getOrNull(next) == "and") next + 1 else next)?.let { value += it.first; next = it.second }
        return value to next
    }

    private fun number(w: List<String>, i: Int): Pair<String, Int>? {
        var (value, next) = under1000(w, i) ?: return null
        if (w.getOrNull(next) == "thousand") {
            value *= 1000
            next++
            under1000(w, if (w.getOrNull(next) == "and") next + 1 else next)?.let { value += it.first; next = it.second }
        }
        var out = value.toString()
        if (w.getOrNull(next) == "point") {
            var j = next + 1
            val digits = StringBuilder()
            while (true) { val d = w.getOrNull(j)?.let { small[it] }; if (d == null || d > 9) break; digits.append(d); j++ }
            if (digits.isNotEmpty()) { out += ".$digits"; next = j }
        }
        return out to next
    }

    private fun tokens(w: List<String>): List<Tok> {
        val out = mutableListOf<Tok>()
        var i = 0
        while (i < w.size) {
            // half past five, quarter past five, quarter to six
            val past = w.getOrNull(i + 1)
            if ((w[i] == "half" || w[i] == "quarter") && (past == "past" || (w[i] == "quarter" && past == "to"))) {
                val h = under100(w, i + 2)
                if (h != null && h.first in 1L..12L) {
                    val time = if (past == "to") "${if (h.first == 1L) 12 else h.first - 1}:45" else "${h.first}:${if (w[i] == "half") "30" else "15"}"
                    out += Tok(w.subList(i, h.second).joinToString(" "), time)
                    i = h.second
                    continue
                }
            }
            val n = number(w, i)
            if (n == null) { out += Tok(w[i], null); i++ } else { out += Tok(w.subList(i, n.second).joinToString(" "), n.first); i = n.second }
        }
        return out
    }

    /** "six" "fifteen" after "at" (or before am/pm) is 6:15; "six" "oh" "five" is 6:05. */
    private fun mergeTimes(t: List<Tok>): List<Tok> {
        val out = mutableListOf<Tok>()
        var i = 0
        while (i < t.size) {
            val h = t[i].value?.toIntOrNull()
            var m: Int? = t.getOrNull(i + 1)?.value?.toIntOrNull()?.takeIf { it in 10..59 }
            var used = 2
            if (t.getOrNull(i + 1)?.words == "oh") {
                m = t.getOrNull(i + 2)?.value?.toIntOrNull()?.takeIf { it in 1..9 }
                used = 3
            }
            if (h != null && h in 0..23 && m != null) {
                val prev = out.lastOrNull()?.words
                val next = t.getOrNull(i + used)?.words
                val cued = prev == "at" || prev == "alarm" || (prev == "for" && out.getOrNull(out.size - 2)?.words == "alarm") || next == "am" || next == "pm"
                if (cued) {
                    out += Tok(t.subList(i, i + used).joinToString(" ") { it.words }, "$h:${m.toString().padStart(2, '0')}")
                    i += used
                    continue
                }
            }
            out += t[i]
            i++
        }
        return out
    }

    private fun quantity(t: List<Tok>, i: Int): Boolean {
        val value = t[i].value ?: return false
        val prev = t.getOrNull(i - 1)
        val prev2 = t.getOrNull(i - 2)
        val next = t.getOrNull(i + 1)?.words
        if (':' in value) return true
        if (next != null && (next in units || next in after)) return true
        val p = prev?.words ?: return false
        if (p in before) return true
        if (p == "to" && prev2?.words == "volume") return true
        if (p == "by" && (prev2?.words == "divided" || prev2?.words == "multiplied")) return true
        if (p == "off" && prev2?.words == "percent") return true
        return p == "at" && (next == null || next in timeWords) && (value.toIntOrNull() ?: 99) <= 23
    }

    private fun split(text: String): List<String> {
        val w = text.lowercase().replace("o'clock", "oclock").replace("o clock", "oclock").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        // The recogniser spells "p m" as two letters.
        val out = mutableListOf<String>()
        var i = 0
        while (i < w.size) {
            val prev = out.lastOrNull()
            if ((w[i] == "a" || w[i] == "p") && w.getOrNull(i + 1) == "m" && prev != null && (prev in small || prev in tens || prev == "oclock" || prev.all { it.isDigit() || it == ':' })) {
                out += w[i] + "m"; i += 2
            } else { out += w[i]; i++ }
        }
        return out
    }

    /** Every number word as digits (used to compare a transcript with the expected words). */
    fun numbers(text: String): String = tokens(split(text)).joinToString(" ") { it.value ?: it.words }

    /** The transcript as a command. */
    fun tidy(text: String): String {
        val t = mergeTimes(tokens(split(text)))
        var s = t.indices.joinToString(" ") { i -> if (quantity(t, i)) t[i].value!! else t[i].words }
        if (s.startsWith("what's ")) s = "what is " + s.removePrefix("what's ")
        s = s.replace(Regex("(\\d) percent\\b"), "$1%").replace(Regex("(\\d) oclock\\b"), "$1")
        if (s.startsWith("calculate ") || s.startsWith("what is ")) {
            listOf("plus" to "+", "minus" to "-", "times" to "*", "multiplied by" to "*", "divided by" to "/").forEach { (word, sign) ->
                s = s.replace(Regex("(?<=[\\d%]) $word (?=\\d)"), " $sign ")
            }
        }
        if (s.startsWith("open ") || s.startsWith("launch ") || s.startsWith("start ")) appNames.forEach { (heard, name) -> s = s.replace(heard, name) }
        return s
    }
}
