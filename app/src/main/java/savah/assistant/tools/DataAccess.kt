package savah.assistant.tools

import savah.assistant.data.Databases
import savah.assistant.data.NoteRepository
import savah.assistant.data.TaskRepository
import java.time.ZoneId

/**
 * Step 2.2: what the task and note tools need from the phone: the saved tasks and notes, the clock and the time zone.
 * The app uses [AndroidDataAccess]; the unit tests use pretend tables and a fixed clock. A registry built without
 * data ([Unavailable]) still lists the tools, but running one fails with a clear message instead of touching a database.
 */
interface DataAccess {
    val tasks: TaskRepository
    val notes: NoteRepository
    fun nowMs(): Long = System.currentTimeMillis()
    val zone: ZoneId get() = ZoneId.systemDefault()

    companion object {
        val Unavailable: DataAccess = object : DataAccess {
            override val tasks: TaskRepository get() = throw IllegalStateException("The database is not available in this registry.")
            override val notes: NoteRepository get() = throw IllegalStateException("The database is not available in this registry.")
        }
    }
}

/** The real thing: Savah's own database (opened the first time a tool needs it). */
class AndroidDataAccess(private val context: android.content.Context) : DataAccess {
    override val tasks: TaskRepository get() = Databases.tasks(context)
    override val notes: NoteRepository get() = Databases.notes(context)
}
