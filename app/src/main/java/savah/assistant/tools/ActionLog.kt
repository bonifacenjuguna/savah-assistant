package savah.assistant.tools

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Roadmap Step 1.5: the action log and replay.
 *
 * Every call that goes through [ToolRunner] is written down here: the call, what came back, how many tries it took and the
 * trace of stages. The list is shown in Developer > History, and each entry has a Replay button. A replay runs the saved call
 * again THROUGH [ToolRunner] (so the risk gate asks again for a high-risk tool) and says whether the result is the same.
 *
 * Storage in Step 1.5 was one small text file, one JSON object per line, the newest [DEFAULT_MAX_ENTRIES] kept.
 * Since Step 2.1 the entries live in the database (data/RoomActionHistory.kt) and this file is read once and moved into it
 * (data/ActionLogMigration.kt). This class stays to read the old file's format, and for its tests. The file lived in
 * the app's private folder (filesDir), was never uploaded and is not part of any backup.
 */

/** How a recorded action ended. */
enum class Outcome(val label: String) {
    OK("ok"), FAILED("failed"), NOT_VERIFIED("not verified"), REJECTED("rejected"), DECLINED("declined");

    companion object {
        fun fromLabel(label: String): Outcome? = entries.firstOrNull { it.label == label }
    }
}

/** One saved action. [callJson] is the call exactly as it was proposed, so it can be run again. [replayOf] is the id it repeated. */
data class ActionRecord(
    val id: Long,
    val timeMs: Long,
    val tool: String,
    val callJson: String,
    val outcome: Outcome,
    val message: String,
    /** "verified", "not verified", "not checked", or empty when the tool did not succeed (nothing to check). */
    val verification: String,
    val attempts: Int,
    val millis: Long,
    val trace: List<TraceStep>,
    val replayOf: Long? = null
) {
    val ok: Boolean get() = outcome == Outcome.OK
    fun traceSummary(): String = trace.summary()

    companion object {
        const val MAX_MESSAGE = 500

        /** Builds the record of a finished run. The time of the run is kept, but never compared in a replay. */
        fun from(call: ToolCall, report: RunReport, id: Long, timeMs: Long, replayOf: Long? = null): ActionRecord {
            val json = ToolCallCodec.toJson(call)
            return when (report) {
                is RunReport.Rejected -> ActionRecord(
                    id, timeMs, call.tool, json, Outcome.REJECTED,
                    (report.errors.firstOrNull()?.message ?: "Unknown tool").take(MAX_MESSAGE), "", 0, 0L, report.trace, replayOf
                )
                is RunReport.Declined -> ActionRecord(
                    id, timeMs, call.tool, json, Outcome.DECLINED, report.reason.take(MAX_MESSAGE), "", 0, 0L, report.trace, replayOf
                )
                is RunReport.Done -> {
                    val result = report.result
                    val (outcome, message, verification) = when (result) {
                        is ToolResult.Failure -> Triple(Outcome.FAILED, result.reason, "")
                        is ToolResult.Success -> when (report.verification) {
                            is Verification.Verified -> Triple(Outcome.OK, result.historyMessage ?: result.message, "verified")
                            is Verification.NotVerified -> Triple(Outcome.NOT_VERIFIED, result.historyMessage ?: result.message, "not verified")
                            is Verification.NotChecked -> Triple(Outcome.OK, result.historyMessage ?: result.message, "not checked")
                        }
                    }
                    ActionRecord(id, timeMs, call.tool, json, outcome, message.take(MAX_MESSAGE), verification, report.attempts, report.millis, report.trace, replayOf)
                }
            }
        }
    }
}

/** Writes a call as `{"tool": ..., "args": {...}}` text, the same shape [ToolCallParser] reads back. */
object ToolCallCodec {
    fun toJson(call: ToolCall): String = try {
        val args = JSONObject()
        for ((key, value) in call.args) args.put(key, value)
        JSONObject().put("tool", call.tool).put("args", args).toString()
    } catch (e: Exception) {
        JSONObject().put("tool", call.tool).toString()
    }
}

/** The one-line-per-record file format. Kept apart so the tests can read and write it without a file. */
internal object ActionRecordJson {
    fun toLine(r: ActionRecord): String {
        val o = JSONObject()
        o.put("id", r.id)
        o.put("t", r.timeMs)
        o.put("tool", r.tool)
        o.put("call", r.callJson)
        o.put("outcome", r.outcome.label)
        o.put("msg", r.message)
        o.put("verif", r.verification)
        o.put("tries", r.attempts)
        o.put("ms", r.millis)
        val steps = JSONArray()
        for (s in r.trace) steps.put(JSONObject().put("s", s.stage.label).put("d", s.detail))
        o.put("trace", steps)
        val replay = r.replayOf
        if (replay != null) o.put("replay_of", replay)
        return o.toString()
    }

    /** Returns null for a line that cannot be read (a half-written line after a crash, a damaged file). */
    fun fromLine(line: String): ActionRecord? = try {
        val o = JSONObject(line)
        val tool = o.optString("tool")
        val outcome = Outcome.fromLabel(o.optString("outcome"))
        if (tool.isBlank() || outcome == null || !o.has("id")) {
            null
        } else {
            val trace = ArrayList<TraceStep>()
            val steps = o.optJSONArray("trace")
            if (steps != null) {
                for (i in 0 until steps.length()) {
                    val s = steps.optJSONObject(i) ?: continue
                    val stage = Stage.entries.firstOrNull { it.label == s.optString("s") } ?: continue
                    trace += TraceStep(stage, s.optString("d"))
                }
            }
            ActionRecord(
                id = o.getLong("id"), timeMs = o.optLong("t"), tool = tool, callJson = o.optString("call"),
                outcome = outcome, message = o.optString("msg"), verification = o.optString("verif"),
                attempts = o.optInt("tries"), millis = o.optLong("ms"), trace = trace,
                replayOf = if (o.has("replay_of")) o.getLong("replay_of") else null
            )
        }
    } catch (e: Exception) {
        null
    }
}

/**
 * The saved list as the screens see it (Step 2.1): the database version is [savah.assistant.data.RoomActionHistory], the old file
 * version is [ActionLog]. Methods are blocking: call them off the main thread.
 */
interface ActionHistory : ActionRecorder {
    /** The newest records first, at most [limit]. */
    fun recent(limit: Int): List<ActionRecord>
    fun get(id: Long): ActionRecord?
    fun size(): Int
    /** Deletes every saved record. */
    fun clear()
}

/** Something [ToolRunner] tells about every run. The default does nothing. A recorder must never throw into the run. */
fun interface ActionRecorder {
    fun record(call: ToolCall, report: RunReport, replayOf: Long?)

    companion object {
        val None: ActionRecorder = ActionRecorder { _, _, _ -> }
    }
}

/**
 * The saved list. Thread safe. Keeps at most [maxEntries] records (the newest); the file may grow [trimSlack] records past that
 * before it is rewritten, so a run does not rewrite the file every time. A line that cannot be read is skipped, never a crash.
 */
class ActionLog(
    private val file: File,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val trimSlack: Int = DEFAULT_TRIM_SLACK,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onProblem: (String) -> Unit = {}
) : ActionHistory {
    private var nextId = 0L        // 0 means "not read from the file yet"
    private var count = -1         // -1 means "not counted yet"
    private var warnedAboutBadLines = false

    init {
        require(maxEntries >= 1) { "maxEntries must be at least 1" }
        require(trimSlack >= 0) { "trimSlack must not be negative" }
    }

    override fun record(call: ToolCall, report: RunReport, replayOf: Long?) {
        add(call, report, replayOf)
    }

    /** Saves one run. Returns the saved record, or null when the file could not be written (the problem is reported, never thrown). */
    @Synchronized
    fun add(call: ToolCall, report: RunReport, replayOf: Long? = null): ActionRecord? = try {
        loadCounters()
        val record = ActionRecord.from(call, report, nextId, clock(), replayOf)
        file.parentFile?.mkdirs()
        file.appendText(ActionRecordJson.toLine(record) + "\n", Charsets.UTF_8)
        nextId++
        count++
        if (count > maxEntries + trimSlack) trim()
        record
    } catch (e: Exception) {
        onProblem("Could not save an action: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        null
    }

    /** Every saved record, oldest first. */
    @Synchronized
    fun all(): List<ActionRecord> {
        if (!file.isFile) return emptyList()
        val out = ArrayList<ActionRecord>()
        var bad = 0
        try {
            for (line in file.readLines(Charsets.UTF_8)) {
                if (line.isBlank()) continue
                val record = ActionRecordJson.fromLine(line)
                if (record == null) bad++ else out += record
            }
        } catch (e: Exception) {
            onProblem("Could not read the action log: ${e.javaClass.simpleName}: ${e.message ?: ""}")
            return emptyList()
        }
        if (bad > 0 && !warnedAboutBadLines) {
            warnedAboutBadLines = true
            onProblem("Skipped $bad unreadable line(s) in the action log")
        }
        return out
    }

    /** The newest records first, at most [limit]. */
    override fun recent(limit: Int): List<ActionRecord> = all().asReversed().take(limit)

    fun recent(): List<ActionRecord> = recent(maxEntries)

    override fun get(id: Long): ActionRecord? = all().firstOrNull { it.id == id }

    @Synchronized
    override fun size(): Int = all().size

    /** Deletes every saved record. New ids keep counting up, so an id is never used twice in one run of the app. */
    @Synchronized
    override fun clear() {
        loadCounters()
        try {
            if (file.exists()) file.delete()
        } catch (e: Exception) {
            onProblem("Could not clear the action log: ${e.javaClass.simpleName}")
        }
        count = 0
    }

    private fun loadCounters() {
        if (nextId != 0L && count >= 0) return
        val saved = all()
        nextId = (saved.maxOfOrNull { it.id } ?: 0L) + 1L
        count = saved.size
    }

    /** Keeps the newest [maxEntries] records. Written to a side file first, so a crash in the middle loses nothing. */
    private fun trim() {
        val keep = all().takeLast(maxEntries)
        val side = File(file.path + ".tmp")
        side.writeText(keep.joinToString("") { ActionRecordJson.toLine(it) + "\n" }, Charsets.UTF_8)
        Files.move(side.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        count = keep.size
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES = 200
        const val DEFAULT_TRIM_SLACK = 20
    }
}

/**
 * The app's own action log. Since Step 2.1 it lives in the database (see [savah.assistant.data.Databases.actionHistory]).
 * Before that it was the text file action_log.jsonl in the app's private folder (filesDir); that file is read once and moved
 * into the database, and the old [ActionLog] class stays only to read it and for its tests.
 */
object ActionLogs {
    fun get(context: android.content.Context): ActionHistory = savah.assistant.data.Databases.actionHistory(context)

    /** Where the old text file was (the app's private folder, never shared storage). */
    fun legacyFile(context: android.content.Context): File = File(context.applicationContext.filesDir, "action_log.jsonl")
}

/** The history as plain text, for pasting into a chat or a bug report. */
object ActionText {
    fun one(r: ActionRecord): String {
        val time = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date(r.timeMs))
        val tries = if (r.attempts > 0) " (${r.attempts} ${if (r.attempts == 1) "try" else "tries"}, ${r.millis} ms)" else ""
        return buildString {
            append("#${r.id} $time ${r.tool} [${r.outcome.label}]")
            if (r.replayOf != null) append(" replay of #${r.replayOf}")
            append("\ncall: ${r.callJson}")
            append("\nmessage: ${r.message}")
            if (r.verification.isNotBlank()) append("\ncheck: ${r.verification}")
            append("\nsteps: ${r.traceSummary()}$tries")
        }
    }

    fun all(records: List<ActionRecord>): String = records.joinToString("\n\n") { one(it) }
}

/** Compares a saved action with what happened when it ran again. The time of the run and the time it took are never compared. */
object ActionCompare {
    fun differences(before: ActionRecord, after: ActionRecord): List<String> = buildList {
        if (before.outcome != after.outcome) add("Result: was ${before.outcome.label}, now ${after.outcome.label}")
        if (before.message != after.message) add("Message: was \"${shorten(before.message)}\", now \"${shorten(after.message)}\"")
        if (before.verification != after.verification) add("Check: was ${named(before.verification)}, now ${named(after.verification)}")
        if (before.traceSummary() != after.traceSummary()) add("Steps: was ${before.traceSummary()}, now ${after.traceSummary()}")
    }

    private fun named(v: String) = v.ifBlank { "none" }
    private fun shorten(s: String) = if (s.length > 80) s.take(80) + "..." else s
}

/** What came of a replay. */
sealed class ReplayResult {
    /** The saved call could not even be read, so nothing ran. */
    data class CouldNotStart(val original: ActionRecord, val reason: String) : ReplayResult()

    /** The call ran again (through the runner and the risk gate). [differences] is empty when the result is the same. */
    data class Ran(
        val original: ActionRecord,
        val report: RunReport,
        val now: ActionRecord,
        val differences: List<String>
    ) : ReplayResult() {
        val same: Boolean get() = differences.isEmpty()
    }

    fun text(): String = when (this) {
        is CouldNotStart -> "Replay of #${original.id}: nothing ran. $reason"
        is Ran -> if (same) {
            "Replay of #${original.id}: SAME. ${now.outcome.label}: ${now.message}\n${now.traceSummary()}"
        } else {
            "Replay of #${original.id}: DIFFERENT\n" + differences.joinToString("\n") { "- $it" } + "\nNow: ${now.outcome.label}: ${now.message}"
        }
    }
}

/**
 * Runs a saved call again. It goes through [ToolRunner] like any other call, so validation, the risk gate (a high-risk call asks
 * for confirmation AGAIN; no approver means no) and the retries all apply. The run is saved as a new entry that points back at
 * the original ([ActionRecord.replayOf]).
 */
object ActionReplay {
    suspend fun replay(
        record: ActionRecord,
        registry: ToolRegistry,
        approver: Approver = Approver.DenyAll,
        recorder: ActionRecorder = ActionRecorder.None,
        approvalTimeoutMs: Long = RiskGate.DEFAULT_APPROVAL_TIMEOUT_MS,
        retryDelayMs: Long = ToolRunner.DEFAULT_RETRY_DELAY_MS
    ): ReplayResult {
        val (call, problem) = ToolCallParser.parse(record.callJson)
        if (call == null) return ReplayResult.CouldNotStart(record, problem ?: "The saved call cannot be read.")
        val report = ToolRunner.run(
            registry, call, approver,
            approvalTimeoutMs = approvalTimeoutMs, retryDelayMs = retryDelayMs,
            recorder = recorder, replayOf = record.id
        )
        val now = ActionRecord.from(call, report, 0L, 0L)
        return ReplayResult.Ran(record, report, now, ActionCompare.differences(record, now))
    }
}
