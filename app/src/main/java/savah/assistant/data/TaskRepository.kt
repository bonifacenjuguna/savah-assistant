package savah.assistant.data

/** The rules for a task, in plain Kotlin so the unit tests can prove them. Step 2.2's tools use the same rules. */
object TaskRules {
    const val MAX_TITLE = 200
    const val MAX_NOTES = 2000

    sealed class Clean {
        data class Ok(val title: String, val notes: String) : Clean()
        data class Bad(val reason: String) : Clean()
    }

    /** The title as it is saved: trimmed, and every run of spaces and line breaks turned into one space. */
    fun normalizeTitle(title: String): String = title.trim().replace(Regex("\\s+"), " ")

    /** Null when the title is fine, otherwise the reason it is not. */
    fun titleProblem(title: String): String? {
        val t = normalizeTitle(title)
        if (t.isEmpty()) return "A task needs a title."
        if (t.length > MAX_TITLE) return "The title is too long (at most $MAX_TITLE characters)."
        return null
    }

    /** Null when the notes are fine (empty is fine), otherwise the reason they are not. */
    fun notesProblem(notes: String): String? =
        if (notes.trim().length > MAX_NOTES) "The notes are too long (at most $MAX_NOTES characters)." else null

    /** True when two titles are the same task: same words, whatever the capitals, spaces or line breaks (Step 2.2's duplicate rule). */
    fun sameTitle(a: String, b: String): Boolean =
        normalizeTitle(a).lowercase(java.util.Locale.ROOT) == normalizeTitle(b).lowercase(java.util.Locale.ROOT)

    /** Trims, turns every run of spaces and line breaks in the title into one space, and checks the lengths. */
    fun clean(title: String, notes: String = ""): Clean {
        titleProblem(title)?.let { return Clean.Bad(it) }
        notesProblem(notes)?.let { return Clean.Bad(it) }
        return Clean.Ok(normalizeTitle(title), notes.trim())
    }

    /**
     * The order shown on screen: open tasks first (the soonest due date first, tasks without a date after those, newest first),
     * then finished tasks (most recently finished first).
     */
    fun order(tasks: List<TaskEntity>): List<TaskEntity> {
        val open = tasks.filter { !it.done }.sortedWith(
            compareBy<TaskEntity> { it.dueAt == null }.thenBy { it.dueAt ?: 0L }.thenByDescending { it.id }
        )
        val done = tasks.filter { it.done }.sortedWith(compareByDescending<TaskEntity> { it.updatedAt }.thenByDescending { it.id })
        return open + done
    }
}

/** What came of adding a task. */
sealed class AddResult {
    data class Added(val task: TaskEntity) : AddResult()
    data class Invalid(val reason: String) : AddResult()
    data class Failed(val reason: String) : AddResult()
}

/**
 * What an update wants to change. A null field is left as it is. [clearDue] removes the due time (and wins over [dueAt]).
 * [notes] = "" clears the notes.
 */
data class TaskChange(
    val title: String? = null,
    val notes: String? = null,
    val done: Boolean? = null,
    val dueAt: Long? = null,
    val clearDue: Boolean = false
) {
    val isEmpty: Boolean get() = title == null && notes == null && done == null && dueAt == null && !clearDue
}

/** What came of updating a task. */
sealed class UpdateResult {
    data class Updated(val before: TaskEntity, val after: TaskEntity) : UpdateResult()
    object NotFound : UpdateResult()
    object NothingToChange : UpdateResult()
    data class Invalid(val reason: String) : UpdateResult()
    data class Failed(val reason: String) : UpdateResult()
}

/**
 * The tasks, with the rules applied. Blocking: call it off the main thread. A database problem becomes a [AddResult.Failed]
 * or a false, never a crash. Step 2.2's tools (create_task, update_task) will go through this class.
 */
class TaskRepository(
    private val dao: TaskDao,
    private val clock: () -> Long = System::currentTimeMillis,
    private val onProblem: (String) -> Unit = {}
) {
    fun add(title: String, notes: String = "", dueAt: Long? = null): AddResult {
        val clean = when (val c = TaskRules.clean(title, notes)) {
            is TaskRules.Clean.Bad -> return AddResult.Invalid(c.reason)
            is TaskRules.Clean.Ok -> c
        }
        return try {
            val now = clock()
            val draft = TaskEntity(title = clean.title, notes = clean.notes, dueAt = dueAt, createdAt = now, updatedAt = now)
            val id = dao.insert(draft)
            AddResult.Added(draft.copy(id = id))
        } catch (e: Exception) {
            onProblem("Could not save a task: ${e.javaClass.simpleName}: ${e.message ?: ""}")
            AddResult.Failed("The task could not be saved.")
        }
    }

    /** The first task that is still open and has the same title (see [TaskRules.sameTitle]), or null. Finished tasks never count. */
    fun findOpen(title: String): TaskEntity? = try {
        dao.all().firstOrNull { !it.done && TaskRules.sameTitle(it.title, title) }
    } catch (e: Exception) {
        onProblem("Could not look for a duplicate task: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        null
    }

    /** Changes one task (Step 2.2). Nothing is written when any part of the change is invalid. */
    fun update(id: Long, change: TaskChange): UpdateResult {
        if (change.isEmpty) return UpdateResult.NothingToChange
        change.title?.let { TaskRules.titleProblem(it)?.let { reason -> return UpdateResult.Invalid(reason) } }
        change.notes?.let { TaskRules.notesProblem(it)?.let { reason -> return UpdateResult.Invalid(reason) } }
        return try {
            val before = dao.get(id) ?: return UpdateResult.NotFound
            val after = before.copy(
                title = change.title?.let { TaskRules.normalizeTitle(it) } ?: before.title,
                notes = change.notes?.trim() ?: before.notes,
                done = change.done ?: before.done,
                dueAt = if (change.clearDue) null else (change.dueAt ?: before.dueAt),
                updatedAt = clock()
            )
            if (dao.update(id, after.title, after.notes, after.done, after.dueAt, after.updatedAt) > 0) UpdateResult.Updated(before, after) else UpdateResult.NotFound
        } catch (e: Exception) {
            onProblem("Could not update a task: ${e.javaClass.simpleName}: ${e.message ?: ""}")
            UpdateResult.Failed("The task could not be saved.")
        }
    }

    /** Every task in screen order (see [TaskRules.order]). */
    fun list(): List<TaskEntity> = try {
        TaskRules.order(dao.all())
    } catch (e: Exception) {
        onProblem("Could not read the tasks: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        emptyList()
    }

    fun get(id: Long): TaskEntity? = try { dao.get(id) } catch (e: Exception) { onProblem("Could not read a task: ${e.javaClass.simpleName}"); null }

    /** True when a task with that id existed and was changed. */
    fun setDone(id: Long, done: Boolean): Boolean = try {
        dao.setDone(id, done, clock()) > 0
    } catch (e: Exception) {
        onProblem("Could not update a task: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        false
    }

    fun delete(id: Long): Boolean = try {
        dao.delete(id) > 0
    } catch (e: Exception) {
        onProblem("Could not delete a task: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        false
    }

    /** Deletes every finished task. Returns how many were deleted. */
    fun clearDone(): Int = try {
        dao.deleteDone()
    } catch (e: Exception) {
        onProblem("Could not clear finished tasks: ${e.javaClass.simpleName}: ${e.message ?: ""}")
        0
    }

    fun count(): Int = try { dao.count() } catch (e: Exception) { 0 }
}
