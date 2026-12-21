package savah.assistant.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import savah.assistant.core.AppLog
import savah.assistant.tools.ActionHistory
import savah.assistant.tools.ActionLogs
import java.io.File

/**
 * Roadmap Step 2.1: Savah's database. One file in the app's private folder (databases/savah.db), never uploaded, not part of any
 * backup yet (allowBackup is off). The exported table layouts live in app/schemas: commit them with every build.
 *
 * HOW TO CHANGE A TABLE (the gate checks every point, see docs/DATABASE.md):
 *  1. change the entity in Entities.kt, 2. raise [VERSION] here, 3. add `Migration(old, new)` to Migrations.kt that moves the data,
 *  4. build once so Room writes app/schemas/.../<new>.json, and commit it with the old ones.
 * There is deliberately NO "start again with an empty database" fallback: a forgotten migration must stop the build, not delete data.
 */
@Database(
    entities = [TaskEntity::class, NoteEntity::class, ReminderEntity::class, ActionEntity::class],
    version = SavahDatabase.VERSION,
    exportSchema = true
)
abstract class SavahDatabase : RoomDatabase() {
    abstract fun tasks(): TaskDao
    abstract fun notes(): NoteDao
    abstract fun reminders(): ReminderDao
    abstract fun actions(): ActionDao

    companion object {
        const val VERSION = 1
        const val FILE_NAME = "savah.db"
    }
}

/** Opens the database once and hands out the things built on it. Nothing here touches the disk until the first query. */
object Databases {
    @Volatile private var db: SavahDatabase? = null
    @Volatile private var history: ActionHistory? = null
    @Volatile private var tasks: TaskRepository? = null
    @Volatile private var notes: NoteRepository? = null

    fun get(context: Context): SavahDatabase = db ?: synchronized(this) {
        db ?: Room.databaseBuilder(context.applicationContext, SavahDatabase::class.java, SavahDatabase.FILE_NAME)
            .addMigrations(*Migrations.ALL)
            .build()
            .also { db = it }
    }

    /** The action log, backed by the database. The first call of any of its methods moves the old action_log.jsonl in (once). */
    fun actionHistory(context: Context): ActionHistory = history ?: synchronized(this) {
        history ?: run {
            val app = context.applicationContext
            LazyActionHistory(
                prepare = { moveOldActionLog(app) },
                inner = RoomActionHistory(get(app).actions(), onProblem = { AppLog.w("Database", it) })
            )
        }.also { history = it }
    }

    fun tasks(context: Context): TaskRepository = tasks ?: synchronized(this) {
        tasks ?: TaskRepository(get(context).tasks()).also { tasks = it }
    }

    fun notes(context: Context): NoteRepository = notes ?: synchronized(this) {
        notes ?: NoteRepository(get(context).notes(), onProblem = { AppLog.w("Database", it) }).also { notes = it }
    }

    /**
     * Opens the database and moves the old action log file in. Call it off the main thread (Core.init does, in a small thread),
     * so the first screen that needs the database does not wait. Never throws: a problem is written to the Console.
     */
    fun warmUp(context: Context) {
        try {
            val app = context.applicationContext
            actionHistory(app).size()   // runs the one-time move
            val counts = counts(app)
            AppLog.i("Database", "Opened ${SavahDatabase.FILE_NAME} (schema ${SavahDatabase.VERSION}): $counts")
        } catch (e: Exception) {
            AppLog.w("Database", "Could not open the database: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        }
    }

    /** One line of row counts, for the Console and the Tasks screen. Call off the main thread. */
    fun counts(context: Context): String {
        val d = get(context)
        return "${d.tasks().count()} tasks, ${d.notes().count()} notes, ${d.reminders().count()} reminders, ${d.actions().count()} saved actions"
    }

    private fun moveOldActionLog(context: Context) {
        val file = ActionLogs.legacyFile(context)
        when (val r = ActionLogMigration.moveOnce(file, get(context).actions())) {
            is MoveResult.NothingToMove -> {}
            is MoveResult.Moved -> AppLog.i(
                "Database", "Moved ${r.moved} saved action(s) from ${file.name} into the database" +
                    (if (r.alreadyThere > 0) " (${r.alreadyThere} were already there)" else "") +
                    (if (r.unreadable > 0) "; skipped ${r.unreadable} unreadable line(s)" else "") + ". The old file was removed."
            )
            is MoveResult.Failed -> AppLog.w("Database", "Could not move ${file.name} into the database: ${r.reason}. The file was kept and will be tried again next time.")
        }
    }
}
