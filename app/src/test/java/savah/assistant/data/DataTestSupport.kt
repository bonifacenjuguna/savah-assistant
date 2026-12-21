package savah.assistant.data

import savah.assistant.tools.ActionRecord
import savah.assistant.tools.Outcome
import savah.assistant.tools.Stage
import savah.assistant.tools.TraceStep

/** A pretend task table: the same questions as the real one, answered from a list. Sorting is NOT done here (the real query only sorts by id). */
internal class FakeTaskDao : TaskDao {
    val rows = mutableListOf<TaskEntity>()
    private var next = 1L
    var failWith: RuntimeException? = null

    private fun check() { failWith?.let { throw it } }

    override fun insert(task: TaskEntity): Long { check(); val id = next++; rows += task.copy(id = id); return id }
    override fun all(): List<TaskEntity> { check(); return rows.sortedBy { it.id } }
    override fun get(id: Long): TaskEntity? { check(); return rows.firstOrNull { it.id == id } }
    override fun setDone(id: Long, done: Boolean, now: Long): Int {
        check()
        val i = rows.indexOfFirst { it.id == id }
        if (i < 0) return 0
        rows[i] = rows[i].copy(done = done, updatedAt = now)
        return 1
    }
    override fun update(id: Long, title: String, notes: String, done: Boolean, dueAt: Long?, now: Long): Int {
        check()
        val i = rows.indexOfFirst { it.id == id }
        if (i < 0) return 0
        rows[i] = rows[i].copy(title = title, notes = notes, done = done, dueAt = dueAt, updatedAt = now)
        return 1
    }
    override fun delete(id: Long): Int { check(); return if (rows.removeAll { it.id == id }) 1 else 0 }
    override fun deleteDone(): Int { check(); val n = rows.count { it.done }; rows.removeAll { it.done }; return n }
    override fun count(): Int { check(); return rows.size }
}

/** A pretend action table with the same rules as the real one: ids never repeat, an existing id is ignored, the newest come first. */
internal class FakeActionDao : ActionDao {
    val rows = linkedMapOf<Long, ActionEntity>()
    private var next = 1L
    var failInsert: RuntimeException? = null
    var failRead: RuntimeException? = null
    /** When true every insert answers -1, as the real table does for an id that exists already. */
    var rejectAll = false
    /** Ids that [get] pretends not to find even though they were inserted (to prove the old file is kept when the move cannot be confirmed). */
    val hidden = mutableSetOf<Long>()

    override fun insert(row: ActionEntity): Long {
        failInsert?.let { throw it }
        if (rejectAll) return -1L
        val id = if (row.id == 0L) next else row.id
        if (rows.containsKey(id)) return -1L
        rows[id] = row.copy(id = id)
        if (id >= next) next = id + 1
        return id
    }
    override fun newest(limit: Int): List<ActionEntity> { failRead?.let { throw it }; return rows.values.sortedByDescending { it.id }.take(limit) }
    override fun get(id: Long): ActionEntity? { failRead?.let { throw it }; return if (id in hidden) null else rows[id] }
    override fun count(): Int { failRead?.let { throw it }; return rows.size }
    override fun clear(): Int { val n = rows.size; rows.clear(); return n }
    override fun trimTo(keep: Int): Int {
        val drop = rows.keys.sortedDescending().drop(keep)
        drop.forEach { rows.remove(it) }
        return drop.size
    }
}

internal fun sampleRecord(id: Long, tool: String = "echo", outcome: Outcome = Outcome.OK, replayOf: Long? = null) = ActionRecord(
    id = id, timeMs = 1_000L * id, tool = tool, callJson = "{\"tool\":\"$tool\",\"args\":{\"text\":\"hi $id\"}}", outcome = outcome,
    message = "message $id", verification = "not checked", attempts = 1, millis = 5L,
    trace = listOf(TraceStep(Stage.PROPOSED), TraceStep(Stage.APPROVED), TraceStep(Stage.EXECUTED, "try 1"), TraceStep(Stage.NOT_CHECKED), TraceStep(Stage.REPORTED)),
    replayOf = replayOf
)

/** A pretend note table: newest first, like the real query. */
internal class FakeNoteDao : NoteDao {
    val rows = mutableListOf<NoteEntity>()
    private var next = 1L
    var failWith: RuntimeException? = null

    private fun check() { failWith?.let { throw it } }

    override fun insert(note: NoteEntity): Long { check(); val id = next++; rows += note.copy(id = id); return id }
    override fun all(): List<NoteEntity> { check(); return rows.sortedByDescending { it.id } }
    override fun get(id: Long): NoteEntity? { check(); return rows.firstOrNull { it.id == id } }
    override fun delete(id: Long): Int { check(); return if (rows.removeAll { it.id == id }) 1 else 0 }
    override fun count(): Int { check(); return rows.size }
}
