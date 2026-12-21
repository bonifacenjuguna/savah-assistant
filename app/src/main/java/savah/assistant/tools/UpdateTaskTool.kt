package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.data.DueDate
import savah.assistant.data.TaskChange
import savah.assistant.data.TaskRules
import savah.assistant.data.UpdateResult

/**
 * Roadmap Step 2.2: changes one task: its title, notes, done flag or due time. MEDIUM risk.
 * At least one change must be given. Only what is given changes. `due` = "none" removes the due time; a due time in the past is refused.
 */
class UpdateTaskTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "update_task",
        description = "Changes a task by its number: title, notes, done (true or false) or due time (none removes it). Only what you give changes; at least one change is needed.",
        args = listOf(
            ArgSpec("id", ArgType.INTEGER, "The task number (shown as #N in results and on the Tasks screen)", min = 1.0, max = 2_000_000_000.0),
            ArgSpec("title", ArgType.STRING, "New title (optional)", required = false, maxLength = TaskRules.MAX_TITLE),
            ArgSpec("notes", ArgType.STRING, "New notes, an empty text clears them (optional)", required = false, maxLength = TaskRules.MAX_NOTES),
            ArgSpec("done", ArgType.BOOLEAN, "True to finish the task, false to open it again (optional)", required = false),
            ArgSpec("due", ArgType.STRING, "New due date 2026-12-31 or date and time 2026-12-31 18:30, or none to remove it (optional)", required = false, maxLength = 30)
        ),
        risk = RiskLevel.MEDIUM,
        expect = "The task on the Tasks screen shows the change."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        val id = (args["id"] as? Long) ?: return@withContext ToolResult.Failure("Missing the task number.")
        var dueAt: Long? = null
        var clearDue = false
        val dueText = args["due"] as? String
        if (dueText != null) {
            when (val d = DueDate.parse(dueText, data.nowMs(), data.zone)) {
                is DueDate.Parsed.Bad -> return@withContext ToolResult.Failure(d.reason)
                is DueDate.Parsed.At -> dueAt = d.ms
                is DueDate.Parsed.None -> clearDue = true
            }
        }
        val change = TaskChange(
            title = args["title"] as? String, notes = args["notes"] as? String, done = args["done"] as? Boolean,
            dueAt = dueAt, clearDue = clearDue
        )
        when (val r = data.tasks.update(id, change)) {
            is UpdateResult.NotFound -> ToolResult.Failure("There is no task #$id.")
            is UpdateResult.NothingToChange -> ToolResult.Failure("Nothing to change: give title, notes, done or due.")
            is UpdateResult.Invalid -> ToolResult.Failure(r.reason)
            is UpdateResult.Failed -> ToolResult.Failure(r.reason)
            is UpdateResult.Updated -> {
                val parts = buildList {
                    if (r.after.title != r.before.title) add("title '${r.after.title}'")
                    if (r.after.notes != r.before.notes) add(if (r.after.notes.isEmpty()) "notes cleared" else "notes changed")
                    if (r.after.done != r.before.done) add(if (r.after.done) "marked done" else "opened again")
                    if (r.after.dueAt != r.before.dueAt) add(r.after.dueAt?.let { "due ${DueDate.show(it, data.zone)}" } ?: "due time removed")
                }
                ToolResult.Success(
                    "Updated task #$id: " + if (parts.isEmpty()) "nothing was different" else parts.joinToString(", "),
                    mapOf("id" to id, "title" to r.after.title, "done" to r.after.done, "due_at" to r.after.dueAt)
                )
            }
        }
    }

    /** Reads the task again: what the result says it is now must be what is saved. */
    override suspend fun verify(args: Map<String, Any?>, result: ToolResult.Success): Verification = withContext(Dispatchers.IO) {
        val id = result.data["id"] as? Long ?: return@withContext Verification.NotChecked("The result has no task number.")
        val saved = data.tasks.get(id) ?: return@withContext Verification.NotVerified("Task #$id was not found after the update.")
        if (saved.title == result.data["title"] && saved.done == result.data["done"] && saved.dueAt == result.data["due_at"]) Verification.Verified("Task #$id is saved as reported.")
        else Verification.NotVerified("Task #$id is not saved the way the result says.")
    }
}
