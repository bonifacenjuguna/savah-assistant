package savah.assistant.understand

import savah.assistant.speech.Replies
import java.io.File

/**
 * Phrases the person taught: "when I say movie time I mean volume 80". One "*" stands for any words.
 * Only a whole sentence matches and it is replaced once, so phrases never chain. Kept in [dir], in backups.
 */
class PhraseBook(private val dir: File) {
    data class Entry(val said: String, val meant: String)

    private val file get() = File(dir, "phrases.tsv")

    fun entries(): List<Entry> = synchronized(LOCK) { if (file.isFile) decode(file.readText()) else emptyList() }

    /** Null when saved, or the reason it was not. */
    fun add(said: String, meant: String): String? = synchronized(LOCK) {
        val key = normal(said)
        val value = meant.replace(Regex("\\s+"), " ").trim().trimEnd('.', '!')
        problem(key, value)?.let { return it }
        val rest = entries().filter { it.said != key }
        if (rest.size >= MAX) return "The phrase book is full ($MAX). Forget one first."
        save(rest + Entry(key, value))
        null
    }

    fun remove(said: String): Boolean = synchronized(LOCK) {
        val all = entries()
        val rest = all.filter { it.said != normal(said) }
        if (rest.size == all.size) false else { save(rest); true }
    }

    fun export(): String = encode(entries())

    /** Adds phrases that are not there yet; yours win. */
    fun merge(text: String): Int = decode(text).count { e -> entries().none { it.said == e.said } && add(e.said, e.meant) == null }

    private fun save(list: List<Entry>) {
        dir.mkdirs()
        val side = File(dir, "phrases.tmp")
        side.writeText(encode(list.sortedBy { it.said }))
        if (!side.renameTo(file)) { file.writeText(side.readText()); side.delete() }
    }

    companion object {
        const val MAX = 300
        private val LOCK = Any()

        fun normal(said: String) = said.lowercase().replace('’', '\'').replace(Regex("[^\\p{L}\\p{N}'* ]"), " ").replace(Regex("\\s+"), " ").trim()

        private fun encode(list: List<Entry>) = list.joinToString("") { "${it.said}\t${it.meant}\n" }
        private fun decode(text: String) = text.lines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size == 2 && p[0].isNotEmpty() && p[1].isNotEmpty()) Entry(p[0], p[1]) else null
        }

        fun problem(said: String, meant: String): String? {
            val key = normal(said)
            return when {
                key.replace("*", "").isBlank() || meant.isBlank() -> "Both the phrase and its meaning are needed."
                key.length > 80 || meant.length > 200 -> "That is too long for a phrase."
                key.count { it == '*' } > 1 -> "Use at most one *."
                '*' in meant && '*' !in key -> "The meaning has a * but the phrase does not."
                Replies.control(key) != null || Replies.yesNo(key) != null -> "\"$key\" steers the conversation, so it cannot be changed."
                key == normal(meant) -> "Those are already the same."
                else -> null
            }
        }

        /** The meaning of [input], or null when no taught phrase is the whole sentence. */
        fun apply(entries: List<Entry>, input: String): String? {
            val key = normal(input)
            if (key.isEmpty()) return null
            entries.firstOrNull { '*' !in it.said && it.said == key }?.let { return it.meant }
            val typed = input.trim().trimEnd('.', '!', '?')
            for (e in entries.filter { '*' in it.said }.sortedByDescending { it.said.length }) {
                val pattern = e.said.split('*').joinToString("(.+)") { part ->
                    part.split(' ').joinToString("\\s+") { if (it.isEmpty()) "" else Regex.escape(it) }
                }
                val m = Regex(pattern, RegexOption.IGNORE_CASE).matchEntire(typed) ?: continue
                return e.meant.replace("*", m.groupValues[1].trim())
            }
            return null
        }
    }
}
