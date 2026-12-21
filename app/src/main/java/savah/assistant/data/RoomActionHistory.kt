package savah.assistant.data

import org.json.JSONArray
import org.json.JSONObject
import savah.assistant.tools.ActionHistory
import savah.assistant.tools.ActionRecord
import savah.assistant.tools.Outcome
import savah.assistant.tools.RunReport
import savah.assistant.tools.Stage
import savah.assistant.tools.ToolCall
import savah.assistant.tools.TraceStep

/** Turns a saved action into a database row and back. Kept plain so the unit tests can prove nothing is lost on the way. */
internal object ActionRows {
    fun toEntity(r: ActionRecord, keepId: Boolean): ActionEntity = ActionEntity(
        id = if (keepId) r.id else 0L, timeMs = r.timeMs, tool = r.tool, callJson = r.callJson, outcome = r.outcome.label,
        message = r.message, verification = r.verification, attempts = r.attempts, millis = r.millis,
        trace = traceToText(r.trace), replayOf = r.replayOf
    )

    /** Null when the row cannot be read (an outcome label this version does not know). */
    fun toRecord(e: ActionEntity): ActionRecord? {
        val outcome = Outcome.fromLabel(e.outcome) ?: return null
        return ActionRecord(
            e.id, e.timeMs, e.tool, e.callJson, outcome, e.message, e.verification, e.attempts, e.millis,
            traceFromText(e.trace), e.replayOf
        )
    }

    fun traceToText(trace: List<TraceStep>): String {
        val steps = JSONArray()
        for (s in trace) steps.put(JSONObject().put("s", s.stage.label).put("d", s.detail))
        return steps.toString()
    }

    fun traceFromText(text: String): List<TraceStep> = try {
        val steps = JSONArray(text)
        val out = ArrayList<TraceStep>()
        for (i in 0 until steps.length()) {
            val s = steps.optJSONObject(i) ?: continue
            val stage = Stage.entries.firstOrNull { it.label == s.optString("s") } ?: continue
            out += TraceStep(stage, s.optString("d"))
        }
        out
    } catch (e: Exception) {
        emptyList()
    }
}

/**
 * The action log stored in the database (Step 2.1). Same promises as the old file version: it keeps the newest [maxEntries],
 * and a problem is reported through [onProblem], never thrown into the run that was being recorded.
 * Database calls are blocking: call this off the main thread (the tool runner and the History tab already do).
 */
class RoomActionHistory(
    private val dao: ActionDao,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onProblem: (String) -> Unit = {}
) : ActionHistory {
    init { require(maxEntries >= 1) { "maxEntries must be at least 1" } }

    override fun record(call: ToolCall, report: RunReport, replayOf: Long?) {
        add(call, report, replayOf)
    }

    /** Saves one run. Returns the saved record (with its new id), or null when it could not be saved. */
    fun add(call: ToolCall, report: RunReport, replayOf: Long? = null): ActionRecord? = try {
        val draft = ActionRecord.from(call, report, 0L, clock(), replayOf)
        val id = dao.insert(ActionRows.toEntity(draft, keepId = false))
        if (id <= 0L) {
            onProblem("Could not save an action: the database did not accept it")
            null
        } else {
            dao.trimTo(maxEntries)
            draft.copy(id = id)
        }
    } catch (e: Exception) {
        onProblem("Could not save an action: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        null
    }

    override fun recent(limit: Int): List<ActionRecord> = try {
        dao.newest(limit.coerceIn(1, maxEntries)).mapNotNull { ActionRows.toRecord(it) }
    } catch (e: Exception) {
        onProblem("Could not read the action log: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        emptyList()
    }

    override fun get(id: Long): ActionRecord? = try {
        dao.get(id)?.let { ActionRows.toRecord(it) }
    } catch (e: Exception) {
        onProblem("Could not read an action: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        null
    }

    override fun size(): Int = try {
        dao.count()
    } catch (e: Exception) {
        onProblem("Could not count the actions: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        0
    }

    override fun clear() {
        try {
            dao.clear()
        } catch (e: Exception) {
            onProblem("Could not clear the action log: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        }
    }

    companion object {
        /** Same size as the old file. The log stays small: it is a debugging tool, not an archive. */
        const val DEFAULT_MAX_ENTRIES = 200
    }
}

/**
 * Runs [prepare] (the one-time move of the old file) before the first use of [inner], whichever method comes first, and only once.
 * If [prepare] throws, the problem is passed on and the log still works: the move is tried again next time the app starts.
 */
class LazyActionHistory(
    private val prepare: () -> Unit,
    private val inner: ActionHistory,
    private val onProblem: (String) -> Unit = {}
) : ActionHistory {
    private var prepared = false

    @Synchronized
    private fun ensureReady() {
        if (prepared) return
        prepared = true   // set first: a failing prepare is not retried on every call, only at the next start of the app
        try {
            prepare()
        } catch (e: Exception) {
            onProblem("Preparing the action log failed: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        }
    }

    override fun record(call: ToolCall, report: RunReport, replayOf: Long?) { ensureReady(); inner.record(call, report, replayOf) }
    override fun recent(limit: Int): List<ActionRecord> { ensureReady(); return inner.recent(limit) }
    override fun get(id: Long): ActionRecord? { ensureReady(); return inner.get(id) }
    override fun size(): Int { ensureReady(); return inner.size() }
    override fun clear() { ensureReady(); inner.clear() }
}
