package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.data.NoteAddResult
import savah.assistant.data.NoteRules

/** Roadmap Step 2.2: saves a note (a title and optional text). MEDIUM risk: it changes what the person has saved. */
class CreateNoteTool(private val data: DataAccess) : Tool {
    override val spec = ToolSpec(
        name = "create_note",
        description = "Saves a note with a title and optional text (Menu > Plan > Notes). Refuses an empty title.",
        args = listOf(
            ArgSpec("title", ArgType.STRING, "A short title", maxLength = NoteRules.MAX_TITLE),
            ArgSpec("body", ArgType.STRING, "The text of the note (optional)", required = false, maxLength = NoteRules.MAX_BODY)
        ),
        risk = RiskLevel.MEDIUM,
        expect = "The note appears in Menu > Plan > Notes."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        when (val r = data.notes.add((args["title"] as? String).orEmpty(), (args["body"] as? String).orEmpty())) {
            is NoteAddResult.Added -> ToolResult.Success("Saved note #${r.note.id}: ${r.note.title}", mapOf("id" to r.note.id, "title" to r.note.title))
            is NoteAddResult.Invalid -> ToolResult.Failure(r.reason)
            is NoteAddResult.Failed -> ToolResult.Failure(r.reason)
        }
    }

    override suspend fun verify(args: Map<String, Any?>, result: ToolResult.Success): Verification = withContext(Dispatchers.IO) {
        val id = result.data["id"] as? Long ?: return@withContext Verification.NotChecked("The result has no note number.")
        val saved = data.notes.get(id)
        if (saved != null && saved.title == result.data["title"]) Verification.Verified("Note #$id is in the database.")
        else Verification.NotVerified("Note #$id was not found in the database after it was saved.")
    }
}
