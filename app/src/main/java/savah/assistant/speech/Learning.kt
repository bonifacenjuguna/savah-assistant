package savah.assistant.speech

import java.io.File

/** How voice behaves. Kept with what was learned, so one export or backup carries both. */
data class VoiceOptions(
    val learn: Boolean = true,
    /** You press Send; a pause does not end the recording. */
    val manual: Boolean = false,
    val pauseMs: Int = 1_500,
    val showWords: Boolean = true,
    val boost: Boolean = true,
    val secondGuess: Boolean = true
)

/**
 * Step 5.2c: what Savah learns from the sentences you actually send: how often and at what hour you say them, and which
 * heard words you keep changing. Plain counting on this phone, in one text file, with no engine involved.
 */
class LearnStore(private val dir: File, private val clock: () -> Long = System::currentTimeMillis) {
    data class Phrase(val text: String, val count: Int, val last: Long, val hours: List<Int>)
    data class Change(val heard: String, val meant: String, val count: Int)
    data class State(
        val phrases: List<Phrase> = emptyList(), val changes: List<Change> = emptyList(),
        val sent: Int = 0, val edited: Int = 0, val options: VoiceOptions = VoiceOptions()
    )

    private val file get() = File(dir, "learned.tsv")

    fun state(): State = synchronized(LOCK) { if (file.isFile) decode(file.readText()) else State() }

    private fun save(s: State) {
        dir.mkdirs()
        val side = File(dir, "learned.tmp")
        side.writeText(encode(s))
        if (!side.renameTo(file)) { file.writeText(side.readText()); side.delete() }
    }

    fun options() = state().options
    fun setOptions(o: VoiceOptions) = synchronized(LOCK) { save(state().copy(options = o)) }

    /**
     * Call when a sentence is really sent. [spoken] is what the screen showed after listening (null when typed). [hour] is 0 to 23.
     * A small edit teaches a change. A rewritten sentence teaches nothing about single words.
     */
    fun sent(text: String, spoken: String?, hour: Int) = synchronized(LOCK) {
        val s = state()
        val clean = normal(text)
        if (!s.options.learn || clean.isEmpty() || isSecret(clean)) return@synchronized
        var phrases = s.phrases
        val old = phrases.firstOrNull { it.text == clean }
        val hours = (old?.hours ?: List(24) { 0 }).mapIndexed { h, n -> if (h == hour) n + 1 else n }
        phrases = (listOf(Phrase(clean, (old?.count ?: 0) + 1, clock(), hours)) + phrases.filter { it.text != clean })
            .sortedWith(compareByDescending<Phrase> { it.count }.thenByDescending { it.last }).take(MAX_PHRASES)
        var changes = s.changes
        var edited = false
        if (spoken != null && normal(spoken) != clean) {
            edited = true
            val pairs = Corrector.teach(clean, normal(spoken))
            val touched = pairs.sumOf { it.heard.split(' ').size }
            if (touched * 2 <= normal(spoken).split(' ').size) pairs.forEach { p ->
                // Changing back only removes the earlier lesson; it never teaches the reverse.
                val rest = changes.filter { !(it.heard == p.meant.lowercase() && it.meant == p.heard) }
                if (rest.size != changes.size) { changes = rest; return@forEach }
                val before = changes.firstOrNull { it.heard == p.heard && it.meant == p.meant }?.count ?: 0
                changes = listOf(Change(p.heard, p.meant, before + 1)) + changes.filter { it.heard != p.heard }
            }
        }
        save(s.copy(phrases = phrases, changes = changes.take(MAX_CHANGES), sent = s.sent + if (spoken != null) 1 else 0, edited = s.edited + if (edited) 1 else 0))
    }

    /** Changes seen often enough to act on. */
    fun ready(): List<WordBook.Entry> = state().let { s ->
        if (!s.options.learn) emptyList() else s.changes.filter { it.count >= READY }.map { WordBook.Entry(it.heard, it.meant) }
    }

    /** Ways to finish [prefix]: whole sentences you say, then the likely next word. */
    fun predict(prefix: String, hour: Int, limit: Int = 3): List<String> {
        val p = normal(prefix)
        if (p.isEmpty()) return usual(hour, limit)
        val s = state()
        val all = s.phrases.sortedByDescending { score(it, hour) }.map { it.text } + starters
        val whole = all.filter { it.startsWith(p) && it != p }.distinct()
        if (whole.size >= limit) return whole.take(limit)
        val last = p.substringAfterLast(' ')
        val next = HashMap<String, Int>()
        s.phrases.forEach { phrase -> phrase.text.split(' ').zipWithNext().forEach { (a, b) -> if (a == last) next[b] = (next[b] ?: 0) + phrase.count } }
        return (whole + next.entries.sortedByDescending { it.value }.map { "$p ${it.key}" }).distinct().take(limit)
    }

    /** What you tend to say around this time of day. */
    fun usual(hour: Int, limit: Int = 3): List<String> =
        state().phrases.filter { it.count >= 2 }.sortedByDescending { score(it, hour) }.take(limit).map { it.text }

    private fun score(p: Phrase, hour: Int) = p.count + 3 * p.hours[hour] + p.hours[(hour + 1) % 24] + p.hours[(hour + 23) % 24]

    fun summary(): String {
        val s = state()
        val right = if (s.sent == 0) "No spoken sentences sent yet." else "${(s.sent - s.edited) * 100 / s.sent}% of ${s.sent} spoken sentences needed no edit."
        return "$right Knows ${s.phrases.size} sentence(s) and ${s.changes.size} correction(s), ${s.changes.count { it.count >= READY }} applied by itself."
    }

    fun forget(what: String): Boolean = synchronized(LOCK) {
        val s = state()
        val key = normal(what)
        val next = s.copy(phrases = s.phrases.filter { it.text != key }, changes = s.changes.filter { it.heard != key })
        if (next == s) false else { save(next); true }
    }

    /** Forgets everything learned; the voice settings stay. */
    fun clear() = synchronized(LOCK) { save(State(options = state().options)) }

    fun export(): String = encode(state())

    /** Adds another export to this one, keeping the larger count, so importing twice changes nothing. */
    fun merge(text: String): Int = synchronized(LOCK) {
        val mine = state()
        val other = decode(text)
        val phrases = (mine.phrases + other.phrases).groupBy { it.text }.map { (_, l) -> l.maxByOrNull { it.count }!! }
            .sortedByDescending { it.count }.take(MAX_PHRASES)
        val changes = (mine.changes + other.changes).groupBy { it.heard }.map { (_, l) -> l.maxByOrNull { it.count }!! }.take(MAX_CHANGES)
        val added = (phrases.map { it.text } - mine.phrases.map { it.text }.toSet()).size + (changes.map { it.heard } - mine.changes.map { it.heard }.toSet()).size
        save(mine.copy(phrases = phrases, changes = changes, sent = maxOf(mine.sent, other.sent), edited = maxOf(mine.edited, other.edited)))
        added
    }

    companion object {
        const val READY = 2
        const val MAX_PHRASES = 500
        const val MAX_CHANGES = 300
        private val LOCK = Any()
        private val starters = listOf("open chrome", "remind me to", "set a timer for 10 minutes", "turn on the torch", "add task", "what next")

        fun normal(text: String) = text.lowercase().replace(Regex("[\\t\\n\\r]+"), " ").replace(Regex(" +"), " ").trim().trimEnd('.', '?', '!').take(200)

        /** Never keep what looks like a secret or a long number. */
        fun isSecret(text: String) = Regex("password|passcode|\\bpin\\b|\\d[\\d -]{5,}\\d").containsMatchIn(text)

        fun encode(s: State): String = buildString {
            val o = s.options
            append("O\t${o.learn}\t${o.manual}\t${o.pauseMs}\t${o.showWords}\t${o.boost}\t${o.secondGuess}\n")
            append("S\t${s.sent}\t${s.edited}\n")
            s.phrases.forEach { append("P\t${it.count}\t${it.last}\t${it.hours.joinToString(",")}\t${it.text}\n") }
            s.changes.forEach { append("C\t${it.count}\t${it.heard}\t${it.meant}\n") }
        }

        /** Unreadable lines are skipped. */
        fun decode(text: String): State {
            var options = VoiceOptions()
            var sent = 0
            var edited = 0
            val phrases = mutableListOf<Phrase>()
            val changes = mutableListOf<Change>()
            text.lineSequence().forEach { line ->
                val f = line.split('\t')
                runCatching {
                    when (f[0]) {
                        "O" -> options = VoiceOptions(f[1].toBoolean(), f[2].toBoolean(), f[3].toInt().coerceIn(800, 4_000), f[4].toBoolean(), f[5].toBoolean(), f[6].toBoolean())
                        "S" -> { sent = f[1].toInt(); edited = f[2].toInt() }
                        "P" -> {
                            val hours = f[3].split(',').map { it.toInt() }
                            if (hours.size == 24) phrases += Phrase(f[4], f[1].toInt(), f[2].toLong(), hours)
                        }
                        "C" -> changes += Change(f[2], f[3], f[1].toInt())
                    }
                }
            }
            return State(phrases, changes, sent, edited, options)
        }
    }
}
