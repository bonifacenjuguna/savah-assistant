package savah.assistant.script

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * A script saved in the library, to be reused in any flow. A library script carries no permissions: permissions belong to a flow's
 * own script and are granted by the person, so a script that is imported or shared can never arrive already allowed to do anything.
 */
data class ScriptItem(
    val id: String,
    val name: String,
    val description: String = "",
    val language: ScriptLanguage = ScriptLanguage.JAVASCRIPT,
    val source: String = "",
    val tags: List<String> = emptyList(),
    val created: Long = 0L,
    val modified: Long = 0L,
    val favorite: Boolean = false
) {
    fun needs(): Set<ScriptPermission> = ScriptScan.analyze(source).needs
    val lines: Int get() = ScriptText.lineCount(source)
}

object ScriptLibraryCodec {
    fun toJson(list: List<ScriptItem>): String = JSONArray(list.map { i ->
        JSONObject().put("id", i.id).put("n", i.name).put("d", i.description).put("l", i.language.name).put("s", i.source)
            .put("t", JSONArray(i.tags)).put("c", i.created).put("m", i.modified).apply { if (i.favorite) put("f", true) }
    }).toString()

    /** Never throws. Unreadable entries are dropped, the rest are kept. */
    fun parse(text: String): List<ScriptItem> = runCatching {
        val a = JSONArray(text)
        val seen = HashSet<String>()
        val out = ArrayList<ScriptItem>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val id = o.optString("id")
            if (id.isBlank()) continue
            if (!seen.add(id) || out.size >= ScriptCaps.MAX_LIBRARY) continue
            val tags = o.optJSONArray("t")?.let { t -> (0 until t.length()).map { t.optString(it).take(24) }.filter { it.isNotBlank() } } ?: emptyList()
            out += ScriptItem(
                id, o.optString("n").ifBlank { "Untitled script" }.take(ScriptCaps.MAX_NAME), o.optString("d").take(200),
                ScriptLanguage.parse(o.optString("l")), o.optString("s").take(ScriptCaps.MAX_SOURCE), tags.take(8),
                o.optLong("c", 0L), o.optLong("m", 0L), o.optBoolean("f", false)
            )
        }
        out
    }.getOrDefault(emptyList())
}

/** The saved scripts, kept in step with storage. Safe to call from any thread. */
object ScriptRepo {
    private val _items = MutableStateFlow<List<ScriptItem>>(emptyList())
    val items: StateFlow<List<ScriptItem>> = _items.asStateFlow()

    /** Set by the app at start-up to write the list somewhere. Left null in unit tests. */
    @Volatile var persist: ((String) -> Unit)? = null

    @Synchronized fun load(text: String) { _items.value = ScriptLibraryCodec.parse(text) }

    private fun commit(list: List<ScriptItem>) {
        _items.value = list
        runCatching { persist?.invoke(ScriptLibraryCodec.toJson(list)) }
    }

    /** A name no other script uses: "Name", then "Name 2", "Name 3"... */
    fun uniqueName(base: String, ignoreId: String? = null): String {
        val taken = _items.value.filter { it.id != ignoreId }.map { it.name.trim().lowercase() }.toSet()
        val b = base.trim().ifBlank { "Untitled script" }.take(ScriptCaps.MAX_NAME - 4)
        if (b.lowercase() !in taken) return b
        var n = 2
        while ("$b $n".lowercase() in taken) n++
        return "$b $n"
    }

    /** Null when the library is full. */
    @Synchronized fun add(name: String, description: String, source: String, language: ScriptLanguage = ScriptLanguage.JAVASCRIPT, now: Long = System.currentTimeMillis()): ScriptItem? {
        if (_items.value.size >= ScriptCaps.MAX_LIBRARY) return null
        val item = ScriptItem(UUID.randomUUID().toString(), uniqueName(name), description.take(200), language, source.take(ScriptCaps.MAX_SOURCE), emptyList(), now, now)
        commit(listOf(item) + _items.value)
        return item
    }

    @Synchronized fun update(item: ScriptItem, now: Long = System.currentTimeMillis()) {
        val cur = _items.value
        if (cur.none { it.id == item.id }) return
        commit(cur.map { if (it.id == item.id) item.copy(name = uniqueName(item.name, item.id), source = item.source.take(ScriptCaps.MAX_SOURCE), modified = now) else it })
    }

    @Synchronized fun remove(id: String) { commit(_items.value.filterNot { it.id == id }) }

    @Synchronized fun duplicate(id: String, now: Long = System.currentTimeMillis()): ScriptItem? {
        val src = _items.value.firstOrNull { it.id == id } ?: return null
        return add(src.name + " copy", src.description, src.source, src.language, now)?.also { copy -> update(copy.copy(tags = src.tags), now) }
    }

    @Synchronized fun toggleFavorite(id: String) { commit(_items.value.map { if (it.id == id) it.copy(favorite = !it.favorite) else it }) }

    fun find(id: String): ScriptItem? = _items.value.firstOrNull { it.id == id }

    /** Replaces the whole library (used by a restore). */
    @Synchronized fun replaceAll(list: List<ScriptItem>) { commit(list.take(ScriptCaps.MAX_LIBRARY)) }
}

/**
 * The file a script is shared as: plain JavaScript, with a comment block on top that says what it is. Anyone can open it in any
 * editor, and importing a plain .js file with no block works too. The block is never trusted: what a script needs is worked out
 * from its code, not from what the header claims, and nothing in it grants a permission.
 */
object ScriptShare {
    const val MARK = "savah-script"
    const val MAX_FILE = 200_000

    class Parsed(val name: String, val description: String, val source: String, val language: ScriptLanguage)

    fun export(item: ScriptItem): String {
        val sb = StringBuilder()
        sb.append("/* ").append(MARK).append('\n')
        sb.append(" * name: ").append(item.name.replace('\n', ' ')).append('\n')
        if (item.description.isNotBlank()) sb.append(" * description: ").append(item.description.replace('\n', ' ')).append('\n')
        val needs = item.needs()
        sb.append(" * needs: ").append(if (needs.isEmpty()) "nothing" else needs.joinToString(", ") { it.label }).append('\n')
        sb.append(" * Permissions are not included. Whoever uses this script allows them again.\n")
        sb.append(" */\n")
        sb.append(item.source.trimEnd()).append('\n')
        return sb.toString()
    }

    /** Null (with the reason in [error]) when the text is not a usable script. */
    class Result(val parsed: Parsed?, val error: String?)

    fun parse(text: String, fallbackName: String, language: ScriptLanguage = ScriptLanguage.JAVASCRIPT): Result {
        if (text.length > MAX_FILE) return Result(null, "That file is too large to be a script.")
        if (text.indexOf('\u0000') >= 0) return Result(null, "That file is not text.")
        var body = text.replace("\r\n", "\n").removePrefix("\uFEFF")
        var name = fallbackName.removeSuffix(".js").removeSuffix(".txt").trim()
        var desc = ""
        val t = body.trimStart()
        if (t.startsWith("/*") && t.substring(2).trimStart().startsWith(MARK)) {
            val end = t.indexOf("*/")
            if (end > 0) {
                val head = t.substring(0, end)
                head.lineSequence().forEach { raw ->
                    val l = raw.trim().removePrefix("*").trim()
                    if (l.startsWith("name:")) name = l.removePrefix("name:").trim()
                    else if (l.startsWith("description:")) desc = l.removePrefix("description:").trim()
                }
                body = t.substring(end + 2).trimStart('\n')
            }
        }
        if (body.length > ScriptCaps.MAX_SOURCE) return Result(null, "That script is longer than ${ScriptCaps.MAX_SOURCE} characters.")
        if (!ScriptScan.hasCode(body)) return Result(null, "That file has no code in it.")
        return Result(Parsed(name.ifBlank { "Imported script" }.take(ScriptCaps.MAX_NAME), desc.take(200), body.trimEnd() + "\n", language), null)
    }
}
