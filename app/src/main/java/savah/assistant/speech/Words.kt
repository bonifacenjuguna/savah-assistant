package savah.assistant.speech

import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** The person's own dictionary, one "heard<TAB>meant" line per entry, in [dir]. */
class WordBook(private val dir: File) {
    data class Entry(val heard: String, val meant: String)

    private val file get() = File(dir, "dictionary.tsv")

    fun entries(): List<Entry> = synchronized(LOCK) {
        if (!file.isFile) emptyList() else file.readLines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size == 2 && p[0].isNotEmpty() && p[1].isNotEmpty()) Entry(p[0], p[1]) else null
        }
    }

    /** Null when saved, or the reason it was not. An entry for the same heard words is replaced. */
    fun add(heard: String, meant: String): String? = synchronized(LOCK) {
        val key = normal(heard)
        val value = meant.replace(Regex("\\s+"), " ").trim()
        problem(key, value)?.let { return it }
        val rest = entries().filter { it.heard != key }
        if (rest.size >= MAX) return "The dictionary is full ($MAX entries). Remove one first."
        save(rest + Entry(key, value))
        null
    }

    fun remove(heard: String): Boolean = synchronized(LOCK) {
        val all = entries()
        val rest = all.filter { it.heard != normal(heard) }
        if (rest.size == all.size) false else { save(rest); true }
    }

    private fun save(list: List<Entry>) {
        dir.mkdirs()
        val side = File(dir, "dictionary.tmp")
        side.writeText(list.sortedBy { it.heard }.joinToString("") { "${it.heard}\t${it.meant}\n" })
        if (!side.renameTo(file)) { file.writeText(side.readText()); side.delete() }
    }

    companion object {
        const val MAX = 1_000
        private val LOCK = Any()
        /** Changing one of these everywhere would break ordinary sentences. A longer phrase containing them is fine. */
        private val tooCommon = setOf("a", "an", "the", "to", "and", "or", "i", "on", "off", "at", "in", "of", "me", "my", "is", "it", "for")

        fun normal(heard: String) = heard.lowercase().replace(Regex("[^\\p{L}\\p{N}' ]"), " ").replace(Regex("\\s+"), " ").trim()

        fun problem(heard: String, meant: String): String? {
            val key = normal(heard)
            return when {
                key.isEmpty() || meant.isBlank() -> "Both the heard words and the meant words are needed."
                key.length > 60 || meant.length > 100 -> "That is too long for a dictionary entry."
                key in tooCommon -> "\"$key\" is too common to change everywhere. Use a longer phrase."
                key == meant.lowercase().trim() -> "Those are already the same."
                else -> null
            }
        }
    }
}

/** The fixed dictionary (shipped in the app) plus imported word lists. Loaded on first use: call off the main thread. */
class Lexicon(private val source: () -> Sequence<String>) {
    private val words: Set<String> by lazy { source().map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toHashSet() }

    val size: Int get() = words.size
    fun contains(word: String) = word.lowercase().trim('\'', '.', ',', '?', '!') in words

    fun suggest(word: String, limit: Int = 5): List<String> {
        val w = word.lowercase().trim()
        if (w.isEmpty()) return emptyList()
        return words.asSequence().filter { kotlin.math.abs(it.length - w.length) <= 2 && it != w }
            .map { it to Sounds.alike(w, it) }.filter { it.second >= 0.55 }
            .sortedWith(compareByDescending<Pair<String, Double>> { it.second }.thenByDescending { it.first.first() == w.first() }.thenBy { it.first })
            .take(limit).map { it.first }.toList()
    }

    /** Crossword style: ? is one letter, * is any number of letters. */
    fun match(pattern: String, limit: Int = 30): List<String> {
        val regex = Regex(pattern.lowercase().map { when (it) { '?' -> "[a-z]"; '*' -> "[a-z]*"; else -> Regex.escape(it.toString()) } }.joinToString(""))
        return words.asSequence().filter { regex.matches(it) }.sorted().take(limit).toList()
    }

    /** Words that can be made from these letters, longest first. */
    fun from(letters: String, limit: Int = 30): List<String> {
        val have = letters.lowercase().filter { it.isLetter() }.groupingBy { it }.eachCount()
        return words.asSequence().filter { w -> w.length >= 3 && w.groupingBy { it }.eachCount().all { (c, n) -> (have[c] ?: 0) >= n } }
            .sortedWith(compareByDescending<String> { it.length }.thenBy { it }).take(limit).toList()
    }
}

/** Everything the voice tools and pages need: both dictionaries and the names worth matching. No Android in here. */
class Words(
    private val dir: File,
    private val base: () -> Sequence<String>,
    private val apps: () -> List<String> = { emptyList() },
    private val titles: () -> List<String> = { emptyList() }
) {
    val book = WordBook(dir)
    val learning = LearnStore(dir)
    val phrases = savah.assistant.understand.PhraseBook(dir)
    val lists = savah.assistant.lists.ListBook(dir)
    private val imported get() = File(dir, "imported.txt")
    @Volatile private var cache: Lexicon? = null

    val lexicon: Lexicon
        get() = cache ?: Lexicon { base() + (if (imported.isFile) imported.readLines().asSequence() else emptySequence()) }.also { cache = it }

    /** Dictionary entries first, then [tidy] (numbers and times), then command and app name repairs. */
    fun correct(text: String, tidy: (String) -> String = { it }): Correction {
        val entries = book.entries()
        val said = VoiceEdits.apply(text)
        // Your own entries win over learned ones. A learned change to a real word is only suggested.
        val learned = learning.ready().filter { l -> entries.none { it.heard == l.heard } }
        val (soft, sure) = learned.partition { ' ' !in it.heard && lexicon.contains(it.heard) }
        val mine = Corrector.personal(said, entries + sure)
        val mid = tidy(mine.text)
        val own = entries.flatMap { it.meant.lowercase().split(' ') }.toSet()
        val hints = (entries.map { it.meant } + titles().flatMap { it.split(' ') }).filter { it.length >= 3 }
        val rest = Corrector.commands(mid, { it in own || lexicon.contains(it) }, apps(), hints)
        val asked = soft.filter { e -> rest.text.split(' ').any { it == e.heard } }.map { Suggestion(it.heard, it.meant) }
        return Correction(text, rest.text, mine.fixes + rest.fixes, asked + rest.suggestions)
    }

    /** A plain list, a hunspell .dic, or a .zip / .oxt holding .dic files. Returns how many new words were added. */
    fun importWords(input: InputStream, maxBytes: Int = MAX_IMPORT): Int {
        fun take(stream: InputStream): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                require(out.size() + n <= maxBytes) { "That word list is too big." }
                out.write(buffer, 0, n)
            }
            return out.toByteArray()
        }
        val bytes = take(input)
        val texts = mutableListOf<String>()
        if (bytes.size > 3 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            ZipInputStream(bytes.inputStream()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.name.endsWith(".dic") && "hyph" !in e.name) texts += String(take(zip), Charsets.UTF_8)
                }
            }
        } else texts += String(bytes, Charsets.UTF_8)
        val old = if (imported.isFile) imported.readLines().toHashSet() else hashSetOf()
        val before = old.size
        texts.forEach { t ->
            t.lineSequence().map { it.substringBefore('/').substringBefore('\t').trim().lowercase() }
                .filter { w -> w.length in 2..30 && w.all { it.isLetter() || it == '\'' || it == '-' } }
                .forEach { if (old.size < MAX_WORDS) old.add(it) }
        }
        if (old.size > before) {
            dir.mkdirs()
            imported.writeText(old.sorted().joinToString("\n"))
            cache = null
        }
        return old.size - before
    }

    companion object {
        const val MAX_IMPORT = 8 * 1024 * 1024
        const val MAX_WORDS = 300_000
    }
}
