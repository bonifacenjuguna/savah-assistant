package savah.assistant.backup

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import savah.assistant.data.Databases
import savah.assistant.data.NoteEntity
import savah.assistant.data.ReminderEntity
import savah.assistant.data.TaskEntity
import savah.assistant.reminders.Reminders
import savah.assistant.speech.AndroidWords
import savah.assistant.speech.LearnStore
import savah.assistant.speech.TalkSettings
import savah.assistant.speech.TalkStore
import savah.assistant.speech.WordBook

/** Tasks, notes, reminders and your dictionary inside a backup. Restoring only adds what is missing. Call off the main thread. */
object PlanBackup {
    const val KEY = "plan_data"
    const val MAX_CHARS = 4_000_000

    class Data(val tasks: List<TaskEntity>, val notes: List<NoteEntity>, val reminders: List<ReminderEntity>, val words: List<WordBook.Entry> = emptyList(), val learned: String = "", val talk: String = "", val phrases: String = "", val lists: String = "", val bench: String = "", val accuracy: String = "") {
        val size get() = tasks.size + notes.size + reminders.size + words.size + (if (learned.isEmpty()) 0 else 1) + (if (talk.isEmpty()) 0 else 1) + (if (phrases.isEmpty()) 0 else 1) + (if (lists.isEmpty()) 0 else 1) + (if (bench.isEmpty()) 0 else 1) + (if (accuracy.isEmpty()) 0 else 1)
    }

    fun encode(d: Data): String = JSONObject()
        .put("tasks", JSONArray(d.tasks.map {
            JSONObject().put("title", it.title).put("notes", it.notes).put("done", it.done).put("due", it.dueAt ?: -1L)
                .put("created", it.createdAt).put("updated", it.updatedAt)
        }))
        .put("notes", JSONArray(d.notes.map {
            JSONObject().put("title", it.title).put("body", it.body).put("created", it.createdAt).put("updated", it.updatedAt)
        }))
        .put("reminders", JSONArray(d.reminders.map {
            JSONObject().put("title", it.title).put("at", it.remindAt).put("done", it.done).put("created", it.createdAt)
        }))
        .put("learned", d.learned)
        .put("talk", d.talk)
        .put("phrases", d.phrases)
        .put("lists", d.lists)
        .put("bench", d.bench)
        .put("accuracy", d.accuracy)
        .put("words", JSONArray(d.words.map { JSONObject().put("heard", it.heard).put("meant", it.meant) }))
        .toString()

    fun decode(json: String): Data {
        val o = JSONObject(json)
        fun list(name: String): List<JSONObject> = o.optJSONArray(name)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
        return Data(
            list("tasks").map {
                TaskEntity(title = it.getString("title"), notes = it.optString("notes"), done = it.optBoolean("done"),
                    dueAt = it.optLong("due", -1L).takeIf { v -> v >= 0 }, createdAt = it.getLong("created"), updatedAt = it.getLong("updated"))
            },
            list("notes").map { NoteEntity(title = it.getString("title"), body = it.optString("body"), createdAt = it.getLong("created"), updatedAt = it.getLong("updated")) },
            list("reminders").map { ReminderEntity(title = it.getString("title"), remindAt = it.getLong("at"), done = it.optBoolean("done"), createdAt = it.getLong("created")) },
            list("words").map { WordBook.Entry(it.getString("heard"), it.getString("meant")) },
            o.optString("learned"),
            o.optString("talk"),
            o.optString("phrases"),
            o.optString("lists"),
            o.optString("bench"),
            o.optString("accuracy")
        )
    }

    /** Null when there is nothing to save. */
    fun export(context: Context): String? {
        val db = Databases.get(context)
        val d = Data(db.tasks().all(), db.notes().all(), db.reminders().all(), WordBook(AndroidWords.folder(context)).entries(),
            LearnStore(AndroidWords.folder(context)).let { s -> s.state().let { if (it.phrases.isEmpty() && it.changes.isEmpty()) "" else s.export() } },
            TalkStore(AndroidWords.folder(context)).settings().let { if (it == TalkSettings()) "" else it.encode() },
            savah.assistant.understand.PhraseBook(AndroidWords.folder(context)).export(),
            savah.assistant.lists.ListBook(AndroidWords.folder(context)).export(),
            savah.assistant.llm.BenchLog(AndroidWords.folder(context)).export(),
            savah.assistant.llm.AccuracyLog(AndroidWords.folder(context)).export())
        return if (d.size == 0) null else encode(d)
    }

    /** Adds what is not there yet and returns how many were added. */
    fun merge(context: Context, json: String): Int {
        val db = Databases.get(context)
        val d = decode(json)
        var added = 0
        val tasks = db.tasks().all().map { it.title to it.createdAt }.toSet()
        d.tasks.filter { (it.title to it.createdAt) !in tasks }.forEach { db.tasks().insert(it); added++ }
        val notes = db.notes().all().map { it.title to it.createdAt }.toSet()
        d.notes.filter { (it.title to it.createdAt) !in notes }.forEach { db.notes().insert(it); added++ }
        val reminders = db.reminders().all().map { it.title to it.createdAt }.toSet()
        d.reminders.filter { (it.title to it.createdAt) !in reminders }.forEach {
            val id = db.reminders().insert(it)
            added++
            if (!it.done && it.remindAt > System.currentTimeMillis()) Reminders.schedule(context, id, it.remindAt)
        }
        val book = WordBook(AndroidWords.folder(context))
        val mine = book.entries().map { it.heard }.toSet()
        d.words.filter { WordBook.normal(it.heard) !in mine }.forEach { if (book.add(it.heard, it.meant) == null) added++ }
        if (d.phrases.isNotEmpty()) added += savah.assistant.understand.PhraseBook(AndroidWords.folder(context)).merge(d.phrases)
        if (d.lists.isNotEmpty()) added += savah.assistant.lists.ListBook(AndroidWords.folder(context)).merge(d.lists)
        if (d.bench.isNotEmpty()) added += savah.assistant.llm.BenchLog(AndroidWords.folder(context)).merge(d.bench)
        if (d.accuracy.isNotEmpty()) added += savah.assistant.llm.AccuracyLog(AndroidWords.folder(context)).merge(d.accuracy)
        if (d.learned.isNotEmpty()) added += LearnStore(AndroidWords.folder(context)).merge(d.learned)
        // Restoring only adds: your own voice settings are kept if you have changed any.
        val talk = TalkStore(AndroidWords.folder(context))
        if (d.talk.isNotEmpty() && talk.settings() == TalkSettings()) { talk.save(TalkSettings.decode(d.talk)); added++ }
        return added
    }
}
