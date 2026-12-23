package savah.assistant.lists

import java.io.File

/** Shopping and other named lists. One small text file in [dir], included in backups. No Android in here. */
class ListBook(private val dir: File) {
    data class Item(val list: String, val name: String, val done: Boolean)
    data class Added(val added: List<String>, val already: List<String>, val problem: String? = null)

    private val file get() = File(dir, "lists.tsv")

    fun items(): List<Item> = synchronized(LOCK) { if (file.isFile) decode(file.readText()) else emptyList() }

    /** Open items first, in the order they were added. */
    fun items(list: String): List<Item> = items().filter { it.list == listName(list) }.sortedBy { it.done }

    fun names(): List<String> = items().map { it.list }.distinct().sorted()

    /** Adds "milk, eggs and bread". A ticked item that is added again is opened again. */
    fun add(list: String, text: String): Added = synchronized(LOCK) {
        val name = listName(list)
        val all = items().toMutableList()
        val added = mutableListOf<String>()
        val already = mutableListOf<String>()
        for (one in split(text)) {
            val at = all.indexOfFirst { it.list == name && same(it.name, one) }
            if (at >= 0 && !all[at].done) { already += all[at].name; continue }
            if (at >= 0) all.removeAt(at) else if (all.size >= MAX) return Added(emptyList(), already, "The lists are full ($MAX items). Clear some first.")
            all += Item(name, one, false)
            added += one
        }
        if (added.isNotEmpty()) save(all)
        Added(added, already)
    }

    /** The one item [text] means: the exact name, or the only item containing it. */
    fun find(list: String, text: String): Item? {
        val mine = items(list)
        return mine.firstOrNull { same(it.name, text) } ?: mine.singleOrNull { it.name.contains(text.trim(), ignoreCase = true) }
    }

    fun tick(list: String, text: String, done: Boolean): Item? = synchronized(LOCK) {
        val hit = find(list, text) ?: return null
        save(items().map { if (it == hit) it.copy(done = done) else it })
        hit.copy(done = done)
    }

    fun remove(list: String, text: String): Item? = synchronized(LOCK) {
        val hit = find(list, text) ?: return null
        save(items().filter { it != hit })
        hit
    }

    /** Returns how many items went. */
    fun clear(list: String, doneOnly: Boolean): Int = synchronized(LOCK) {
        val all = items()
        val name = listName(list)
        val rest = all.filterNot { it.list == name && (it.done || !doneOnly) }
        if (rest.size != all.size) save(rest)
        all.size - rest.size
    }

    fun export(): String = encode(items())

    /** Adds what is not there yet. */
    fun merge(text: String): Int = synchronized(LOCK) {
        val all = items()
        val extra = decode(text).filter { e -> all.none { it.list == e.list && same(it.name, e.name) } }.take((MAX - all.size).coerceAtLeast(0))
        if (extra.isNotEmpty()) save(all + extra)
        extra.size
    }

    private fun save(list: List<Item>) {
        dir.mkdirs()
        val side = File(dir, "lists.tmp")
        side.writeText(encode(list))
        if (!side.renameTo(file)) { file.writeText(side.readText()); side.delete() }
    }

    companion object {
        const val MAX = 500
        const val DEFAULT = "shopping"
        private val LOCK = Any()

        fun listName(said: String): String {
            val s = said.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").trim().replace(Regex("^(?:my|the) "), "").removeSuffix(" list").trim().take(30)
            return if (s.isEmpty() || s == "grocery" || s == "groceries" || s == "shop") DEFAULT else s
        }

        fun split(text: String): List<String> = text.split(Regex("""[,;\n]|\s+(?:and|plus|&)\s+""", RegexOption.IGNORE_CASE))
            .map { it.replace(Regex("\\s+"), " ").trim().trimEnd('.', '!').replace(Regex("^(?:and |some |a |an |the )", RegexOption.IGNORE_CASE), "").take(60) }
            .filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

        private fun same(a: String, b: String) = a.trim().equals(b.trim(), ignoreCase = true)
        private fun encode(list: List<Item>) = list.joinToString("") { "${it.list}\t${it.name}\t${if (it.done) 1 else 0}\n" }
        private fun decode(text: String) = text.lines().mapNotNull { line ->
            val p = line.split('\t')
            if (p.size == 3 && p[0].isNotEmpty() && p[1].isNotEmpty()) Item(p[0], p[1], p[2] == "1") else null
        }
    }
}
