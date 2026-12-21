package savah.assistant.data

import java.text.Normalizer
import java.util.Locale

/** The rules for a note (Step 2.2). */
object NoteRules {
    const val MAX_TITLE = 200
    const val MAX_BODY = 5000

    sealed class Clean {
        data class Ok(val title: String, val body: String) : Clean()
        data class Bad(val reason: String) : Clean()
    }

    fun clean(title: String, body: String = ""): Clean {
        val t = title.trim().replace(Regex("\\s+"), " ")
        if (t.isEmpty()) return Clean.Bad("A note needs a title.")
        if (t.length > MAX_TITLE) return Clean.Bad("The title is too long (at most $MAX_TITLE characters).")
        val b = body.trim()
        if (b.length > MAX_BODY) return Clean.Bad("The note is too long (at most $MAX_BODY characters).")
        return Clean.Ok(t, b)
    }
}

/**
 * Finding notes (Step 2.2). Plain Kotlin so the unit tests can prove it.
 * A note matches when EVERY word of the query is somewhere in its title or text. Capitals and accents do not matter
 * ("cafe" finds "Café"). Notes with a word in the title come first, then the newest.
 */
object NoteSearch {
    const val MAX_WORDS = 8

    fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

    fun words(query: String): List<String> = fold(query).split(Regex("\\s+")).filter { it.isNotEmpty() }.distinct().take(MAX_WORDS)

    fun search(notes: List<NoteEntity>, query: String, limit: Int): List<NoteEntity> {
        val ws = words(query)
        if (ws.isEmpty() || limit < 1) return emptyList()
        return notes.mapNotNull { n ->
            val title = fold(n.title)
            val all = title + "\n" + fold(n.body)
            if (ws.all { it in all }) Pair(n, ws.count { it in title }) else null
        }.sortedWith(compareByDescending<Pair<NoteEntity, Int>> { it.second }.thenByDescending { it.first.id }).take(limit).map { it.first }
    }

    /** One line about a note for a result message: `#5 Title: the first 80 characters of the text`. */
    fun line(n: NoteEntity): String {
        val body = n.body.replace(Regex("\\s+"), " ").trim()
        val shown = if (body.length > 80) body.take(80) + "..." else body
        return "#${n.id} ${n.title}" + if (shown.isEmpty()) "" else ": $shown"
    }
}

sealed class NoteAddResult {
    data class Added(val note: NoteEntity) : NoteAddResult()
    data class Invalid(val reason: String) : NoteAddResult()
    data class Failed(val reason: String) : NoteAddResult()
}

/** The notes, with the rules applied. Blocking: call it off the main thread. A database problem never throws out of here. */
class NoteRepository(
    private val dao: NoteDao,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onProblem: (String) -> Unit = {}
) {
    fun add(title: String, body: String = ""): NoteAddResult {
        val clean = when (val c = NoteRules.clean(title, body)) {
            is NoteRules.Clean.Bad -> return NoteAddResult.Invalid(c.reason)
            is NoteRules.Clean.Ok -> c
        }
        return try {
            val now = clock()
            val draft = NoteEntity(title = clean.title, body = clean.body, createdAt = now, updatedAt = now)
            NoteAddResult.Added(draft.copy(id = dao.insert(draft)))
        } catch (e: Exception) {
            onProblem("Could not save a note: ${e.javaClass.simpleName}: ${e.message ?: ""}")
            NoteAddResult.Failed("The note could not be saved.")
        }
    }

    /** Every note, newest first. */
    fun list(): List<NoteEntity> = try {
        dao.all()
    } catch (e: Exception) {
        onProblem("Could not read the notes: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        emptyList()
    }

    fun get(id: Long): NoteEntity? = try { dao.get(id) } catch (e: Exception) { onProblem("Could not read a note: ${e.javaClass.simpleName}"); null }

    /** The notes that match [query] (see [NoteSearch]), at most [limit]. */
    fun search(query: String, limit: Int = 5): List<NoteEntity> = NoteSearch.search(list(), query, limit)

    fun delete(id: Long): Boolean = try {
        dao.delete(id) > 0
    } catch (e: Exception) {
        onProblem("Could not delete a note: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        false
    }

    fun count(): Int = try { dao.count() } catch (e: Exception) { 0 }
}
