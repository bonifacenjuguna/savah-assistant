package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.data.AddResult
import savah.assistant.data.DueDate
import savah.assistant.data.TaskRules

/**
 * Roadmap Step 2.2: adds a task to the Tasks list. MEDIUM risk: it changes what the person has saved, so it is logged prominently.
 * Edge cases: an empty or too long title is refused; a due time in the past is refused; a task that is still open with the same
 * title is not added twice unless `allow_duplicate` is true.
 */
class CreateTaskTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "create_task",
        description = "Adds a task to the Tasks list (Menu > Plan > Tasks). Refuses an empty title, a due time in the past, and a second open task with the same title (unless allow_duplicate is true).",
        args = listOf(
            ArgSpec("title", ArgType.STRING, "What has to be done", maxLength = TaskRules.MAX_TITLE),
            ArgSpec("notes", ArgType.STRING, "More detail (optional)", required = false, maxLength = TaskRules.MAX_NOTES),
            ArgSpec("due", ArgType.STRING, "Due date 2026-12-31 (end of that day) or date and time 2026-12-31 18:30 (optional)", required = false, maxLength = 30),
            ArgSpec("allow_duplicate", ArgType.BOOLEAN, "True to add it even when an open task has the same title (default false)", required = false)
        ),
        risk = RiskLevel.MEDIUM,
        expect = "The task appears in Menu > Plan > Tasks."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        val title = (args["title"] as? String).orEmpty()
        val notes = (args["notes"] as? String).orEmpty()
        when (val c = TaskRules.clean(title, notes)) {
            is TaskRules.Clean.Bad -> return@withContext ToolResult.Failure(c.reason)
            is TaskRules.Clean.Ok -> {}
        }
        var dueAt: Long? = null
        val dueText = args["due"] as? String
        if (dueText != null) {
            when (val d = DueDate.parse(savah.assistant.brain.WhenParser.loose(dueText, data.nowMs(), data.zone), data.nowMs(), data.zone)) {
                is DueDate.Parsed.Bad -> return@withContext ToolResult.Failure(d.reason)
                is DueDate.Parsed.At -> dueAt = d.ms
                is DueDate.Parsed.None -> dueAt = null
            }
        }
        if (args["allow_duplicate"] != true) {
            val same = data.tasks.findOpen(title)
            if (same != null) {
                return@withContext ToolResult.Failure("A task named '${same.title}' is already open (#${same.id}). Nothing was added. Use allow_duplicate=true to add it anyway.")
            }
        }
        when (val r = data.tasks.add(title, notes, dueAt)) {
            is AddResult.Added -> ToolResult.Success(
                "Added task #${r.task.id}: ${r.task.title}" + (dueAt?.let { " (due ${DueDate.show(it, data.zone)})" } ?: ""),
                mapOf("id" to r.task.id, "title" to r.task.title, "due_at" to dueAt)
            )
            is AddResult.Invalid -> ToolResult.Failure(r.reason)
            is AddResult.Failed -> ToolResult.Failure(r.reason)
        }
    }

    /** Looks the task up again: it must really be in the database with the title that was reported. */
    override suspend fun verify(args: Map<String, Any?>, result: ToolResult.Success): Verification = withContext(Dispatchers.IO) {
        val id = result.data["id"] as? Long ?: return@withContext Verification.NotChecked("The result has no task number.")
        val saved = data.tasks.get(id)
        if (saved != null && saved.title == result.data["title"]) Verification.Verified("Task #$id is in the database.")
        else Verification.NotVerified("Task #$id was not found in the database after it was added.")
    }
}
