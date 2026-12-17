package savah.assistant.templates

import android.content.Context
import savah.assistant.core.*
import savah.assistant.security.Vault
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * The person's own templates (made from a flow, or imported) and their small bits of template state: favourites and what was used last.
 * Kept in the app's private storage and sealed with the same Vault key as flows when it is available. Never uploaded.
 * Built-in templates are not stored here; they are code (see [BuiltInTemplates]).
 */
object TemplateRepo {
    private const val MAX_MINE = 200
    private val _mine = MutableStateFlow<List<FlowTemplate>>(emptyList())
    val mine: StateFlow<List<FlowTemplate>> = _mine.asStateFlow()

    private val _favorites = MutableStateFlow<Set<String>>(emptySet())
    val favorites: StateFlow<Set<String>> = _favorites.asStateFlow()

    /** template id -> time it was last turned into a flow. */
    private val _recent = MutableStateFlow<Map<String, Long>>(emptyMap())
    val recent: StateFlow<Map<String, Long>> = _recent.asStateFlow()

    private var dir: File? = null

    @Synchronized
    fun init(ctx: Context) {
        if (dir != null) return
        dir = File(ctx.applicationContext.filesDir, "templates").apply { mkdirs() }
        runCatching {
            val a = JSONArray(read("mine.json") ?: "[]")
            _mine.value = (0 until a.length()).mapNotNull { i ->
                runCatching {
                    val o = a.getJSONObject(i)
                    val src = if (o.optString("src") == "IMPORTED") TemplateSource.IMPORTED else TemplateSource.MINE
                    o.toTemplate(src, UUID.randomUUID().toString()).copy(signer = o.optString("sfp"), signerName = o.optString("snm"))
                }.getOrNull()
            }
        }
        runCatching {
            val o = JSONObject(read("state.json") ?: "{}")
            _favorites.value = o.optJSONArray("fav")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
            _recent.value = o.optJSONObject("recent")?.let { r -> r.keys().asSequence().associateWith { r.optLong(it) } } ?: emptyMap()
        }
    }

    // ------------------------------------------------------------------ storage

    private fun read(name: String): String? {
        val f = File(dir ?: return null, name).takeIf { it.exists() } ?: return null
        val raw = f.readText()
        return if (raw.startsWith("[") || raw.startsWith("{")) raw else Vault.decrypt(raw, "tpl_$name")
    }

    private fun write(name: String, text: String) {
        val d = dir ?: return
        val out = if (Vault.available()) Vault.encrypt(text, "tpl_$name") else text
        val tmp = File(d, "$name.tmp")
        tmp.writeText(out)
        if (!tmp.renameTo(File(d, name))) { File(d, name).writeText(out); tmp.delete() }
    }

    private fun persistMine() {
        write("mine.json", JSONArray(_mine.value.map { t -> t.toJson().put("src", t.source.name).put("sfp", t.signer).put("snm", t.signerName) }).toString())
    }

    private fun persistState() {
        write("state.json", JSONObject()
            .put("fav", JSONArray(_favorites.value.toList()))
            .put("recent", JSONObject().also { o -> _recent.value.entries.sortedByDescending { it.value }.take(40).forEach { o.put(it.key, it.value) } })
            .toString())
    }

    // ------------------------------------------------------------------ changes

    /** True when saved. False when the limit of templates is reached. */
    @Synchronized
    fun save(t: FlowTemplate): Boolean {
        val list = _mine.value.toMutableList()
        val i = list.indexOfFirst { it.id == t.id }
        if (i < 0 && list.size >= MAX_MINE) return false
        val stamped = t.copy(createdAt = t.createdAt.takeIf { it > 0 } ?: System.currentTimeMillis())
        if (i >= 0) list[i] = stamped else list.add(0, stamped)
        _mine.value = list
        persistMine()
        return true
    }

    @Synchronized
    fun delete(id: String) {
        _mine.value = _mine.value.filterNot { it.id == id }
        _favorites.value = _favorites.value - id
        _recent.value = _recent.value - id
        persistMine(); persistState()
    }

    @Synchronized
    fun toggleFavorite(id: String) {
        _favorites.value = if (id in _favorites.value) _favorites.value - id else _favorites.value + id
        persistState()
    }

    @Synchronized
    fun markUsed(id: String) { _recent.value = _recent.value + (id to System.currentTimeMillis()); persistState() }

    // ------------------------------------------------------------------ lookups

    fun everything(): List<FlowTemplate> = BuiltInTemplates.all + _mine.value
    fun find(id: String): FlowTemplate? = everything().firstOrNull { it.id == id }
}
