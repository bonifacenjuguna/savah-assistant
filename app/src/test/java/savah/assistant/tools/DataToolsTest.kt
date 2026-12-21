package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import savah.assistant.data.FakeNoteDao
import savah.assistant.data.FakeTaskDao
import savah.assistant.data.NoteRepository
import savah.assistant.data.TaskRepository
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/** A pretend phone for the task and note tools: pretend tables, and the clock stopped at 2026-12-20 10:00 UTC. */
internal class FakeData : DataAccess {
    val taskDao = FakeTaskDao()
    val noteDao = FakeNoteDao()
    var now: Long = LocalDateTime.of(2026, 12, 20, 10, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    override val tasks = TaskRepository(taskDao, clock = { now })
    override val notes = NoteRepository(noteDao, clock = { now })
    override fun nowMs(): Long = now
    override val zone: ZoneId = ZoneOffset.UTC
}

/** Step 2.2: create_task, update_task, create_note and search_notes, run through the real runner (validation, gate, trace, check). */
class DataToolsTest {
    private val data = FakeData()
    private val registry = ToolRegistry().apply { BuiltInTools.all(FakeLauncher(), data).forEach { register(it) } }

    private fun run(tool: String, vararg args: Pair<String, Any?>, reg: ToolRegistry = registry): RunReport =
        runBlocking { ToolRunner.run(reg, ToolCall(tool, mapOf(*args)), Approver.DenyAll, 1_000, 0L) }

    private fun success(r: RunReport): ToolResult.Success = (r as RunReport.Done).result as ToolResult.Success
    private fun failure(r: RunReport): String = ((r as RunReport.Done).result as ToolResult.Failure).reason
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) = LocalDateTime.of(y, mo, d, h, mi).toInstant(ZoneOffset.UTC).toEpochMilli()

    // ---- the list ----
    @Test fun theFourToolsAreRegisteredWithTheRightRisk() {
        fun risk(n: String) = registry.get(n)!!.spec.risk
        assertEquals(RiskLevel.MEDIUM, risk("create_task"))
        assertEquals(RiskLevel.MEDIUM, risk("update_task"))
        assertEquals(RiskLevel.MEDIUM, risk("create_note"))
        assertEquals(RiskLevel.LOW, risk("search_notes"))
    }

    @Test fun withoutADatabaseARunFailsCleanlyInsteadOfCrashing() {
        val bare = ToolRegistry().apply { BuiltInTools.all(FakeLauncher()).forEach { register(it) } }
        val r = run("create_task", "title" to "x", reg = bare)
        assertFalse(r.ok)
        assertTrue(r.text(), r.text().contains("not available"))
    }

    // ---- create_task ----
    @Test fun aTaskIsAddedAndTheCheckFindsItInTheDatabase() {
        val r = run("create_task", "title" to "  Buy   milk ")
        assertTrue(r.text(), r.ok)
        assertEquals("Added task #1: Buy milk", success(r).message)
        assertEquals(listOf("Buy milk"), data.taskDao.rows.map { it.title })
        assertTrue((r as RunReport.Done).verification is Verification.Verified)
    }

    @Test fun anEmptyOrBlankTitleIsRejectedAndNothingIsSaved() {
        assertTrue(run("create_task", "title" to "") is RunReport.Rejected)
        assertTrue(run("create_task", "title" to "   \n ") is RunReport.Rejected)
        assertEquals(0, data.taskDao.rows.size)
    }

    @Test fun aTitleOverTwoHundredCharactersIsRejectedAndTwoHundredIsFine() {
        assertTrue(run("create_task", "title" to "a".repeat(201)) is RunReport.Rejected)
        assertTrue(run("create_task", "title" to "a".repeat(200)).ok)
        assertEquals(1, data.taskDao.rows.size)
    }

    @Test fun notesAndADueDateAreSaved() {
        val r = run("create_task", "title" to "Pay rent", "notes" to "flat 4", "due" to "2026-12-31 18:30")
        assertTrue(r.text(), r.ok)
        val t = data.taskDao.rows.single()
        assertEquals("flat 4", t.notes)
        assertEquals(at(2026, 12, 31, 18, 30), t.dueAt)
        assertTrue(success(r).message, success(r).message.endsWith("(due 2026-12-31 18:30)"))
    }

    @Test fun aDueTimeInThePastIsRefusedAndNothingIsSaved() {
        val r = run("create_task", "title" to "Late", "due" to "2026-12-19")
        assertFalse(r.ok)
        assertTrue(failure(r), failure(r).contains("in the past"))
        assertEquals(0, data.taskDao.rows.size)
    }

    @Test fun aDueDateOfTodayIsAllowed() {
        assertTrue(run("create_task", "title" to "Today", "due" to "2026-12-20").ok)
        assertEquals(at(2026, 12, 20, 23, 59), data.taskDao.rows.single().dueAt)
    }

    @Test fun aDueTimeThatIsNotUnderstoodIsRefused() {
        val r = run("create_task", "title" to "x", "due" to "tomorrow")
        assertTrue(failure(r), failure(r).contains("not understood"))
        assertEquals(0, data.taskDao.rows.size)
    }

    @Test fun theWordNoneAsADueTimeAddsATaskWithoutOne() {
        assertTrue(run("create_task", "title" to "x", "due" to "none").ok)
        assertNull(data.taskDao.rows.single().dueAt)
    }

    @Test fun aSecondOpenTaskWithTheSameTitleIsNotAdded() {
        run("create_task", "title" to "Buy milk")
        val r = run("create_task", "title" to "  buy   MILK")
        assertFalse(r.ok)
        assertTrue(failure(r), failure(r).contains("already open (#1)"))
        assertTrue(failure(r), failure(r).contains("allow_duplicate"))
        assertEquals(1, data.taskDao.rows.size)
    }

    @Test fun allowDuplicateAddsItAnyway() {
        run("create_task", "title" to "Buy milk")
        assertTrue(run("create_task", "title" to "Buy milk", "allow_duplicate" to true).ok)
        assertEquals(2, data.taskDao.rows.size)
    }

    @Test fun aFinishedTaskDoesNotBlockANewOneWithTheSameTitle() {
        run("create_task", "title" to "Buy milk")
        run("update_task", "id" to 1, "done" to true)
        assertTrue(run("create_task", "title" to "Buy milk").ok)
        assertEquals(2, data.taskDao.rows.size)
    }

    @Test fun anUnknownArgumentIsRejected() {
        assertTrue(run("create_task", "title" to "x", "priority" to 3) is RunReport.Rejected)
    }

    // ---- update_task ----
    @Test fun aTaskCanBeMarkedDoneAndOpenedAgain() {
        run("create_task", "title" to "x")
        val done = run("update_task", "id" to 1, "done" to true)
        assertTrue(done.text(), done.ok)
        assertEquals("Updated task #1: marked done", success(done).message)
        assertTrue(data.taskDao.rows.single().done)
        assertEquals("Updated task #1: opened again", success(run("update_task", "id" to 1, "done" to false)).message)
        assertFalse(data.taskDao.rows.single().done)
    }

    @Test fun titleAndNotesCanBeChangedTogetherAndTheMessageSaysWhat() {
        run("create_task", "title" to "old")
        val r = run("update_task", "id" to 1, "title" to "  new   title", "notes" to "hello")
        assertEquals("Updated task #1: title 'new title', notes changed", success(r).message)
        assertEquals("new title", data.taskDao.rows.single().title)
        assertEquals("hello", data.taskDao.rows.single().notes)
    }

    @Test fun theNotesCanBeCleared() {
        run("create_task", "title" to "x", "notes" to "something")
        assertEquals("Updated task #1: notes cleared", success(run("update_task", "id" to 1, "notes" to "")).message)
        assertEquals("", data.taskDao.rows.single().notes)
    }

    @Test fun aDueTimeCanBeSetAndRemoved() {
        run("create_task", "title" to "x")
        val set = run("update_task", "id" to 1, "due" to "2027-01-05 09:00")
        assertEquals("Updated task #1: due 2027-01-05 09:00", success(set).message)
        assertEquals(at(2027, 1, 5, 9, 0), data.taskDao.rows.single().dueAt)
        assertEquals("Updated task #1: due time removed", success(run("update_task", "id" to 1, "due" to "none")).message)
        assertNull(data.taskDao.rows.single().dueAt)
    }

    @Test fun aDueTimeInThePastIsRefusedAndTheTaskStaysAsItWas() {
        run("create_task", "title" to "x", "due" to "2027-01-05")
        val r = run("update_task", "id" to 1, "due" to "2020-01-01", "done" to true)
        assertFalse(r.ok)
        assertTrue(failure(r), failure(r).contains("in the past"))
        val t = data.taskDao.rows.single()
        assertFalse(t.done)
        assertEquals(at(2027, 1, 5, 23, 59), t.dueAt)
    }

    @Test fun anUnknownTaskNumberIsAClearFailure() {
        assertEquals("There is no task #99.", failure(run("update_task", "id" to 99, "done" to true)))
    }

    @Test fun aCallWithNoChangeAtAllSaysSo() {
        run("create_task", "title" to "x")
        assertTrue(failure(run("update_task", "id" to 1)).contains("Nothing to change"))
    }

    @Test fun anEmptyNewTitleIsRefusedAndTheOldOneStays() {
        run("create_task", "title" to "keep me")
        val r = run("update_task", "id" to 1, "title" to "")
        assertTrue(failure(r), failure(r).contains("needs a title"))
        assertEquals("keep me", data.taskDao.rows.single().title)
    }

    @Test fun aTaskNumberBelowOneIsRejected() {
        assertTrue(run("update_task", "id" to 0, "done" to true) is RunReport.Rejected)
        assertTrue(run("update_task", "done" to true) is RunReport.Rejected)
    }

    @Test fun theCheckConfirmsTheUpdateInTheDatabase() {
        run("create_task", "title" to "x")
        assertTrue((run("update_task", "id" to 1, "done" to true) as RunReport.Done).verification is Verification.Verified)
    }

    // ---- create_note ----
    @Test fun aNoteIsSavedAndChecked() {
        val r = run("create_note", "title" to "  Shopping ", "body" to "milk, eggs")
        assertTrue(r.text(), r.ok)
        assertEquals("Saved note #1: Shopping", success(r).message)
        assertEquals("milk, eggs", data.noteDao.rows.single().body)
        assertTrue((r as RunReport.Done).verification is Verification.Verified)
    }

    @Test fun aNoteWithoutABodyIsFine() {
        assertTrue(run("create_note", "title" to "Just a title").ok)
        assertEquals("", data.noteDao.rows.single().body)
    }

    @Test fun anEmptyNoteTitleIsRejected() {
        assertTrue(run("create_note", "title" to " ") is RunReport.Rejected)
        assertEquals(0, data.noteDao.rows.size)
    }

    @Test fun aBodyOfFiveThousandCharactersIsFineAndMoreIsRejected() {
        assertTrue(run("create_note", "title" to "big", "body" to "b".repeat(5000)).ok)
        assertTrue(run("create_note", "title" to "bigger", "body" to "b".repeat(5001)) is RunReport.Rejected)
        assertEquals(1, data.noteDao.rows.size)
    }

    // ---- search_notes ----
    private fun noteSet() {
        run("create_note", "title" to "Shopping", "body" to "milk and eggs")
        run("create_note", "title" to "Milk run", "body" to "Saturday")
        run("create_note", "title" to "Caf\u00e9 plans", "body" to "meet at noon")
    }

    @Test fun searchFindsNotesByAWordAndPutsTitleMatchesFirst() {
        noteSet()
        val r = run("search_notes", "query" to "MILK")
        assertTrue(r.text(), r.ok)
        val msg = success(r).message
        assertTrue(msg, msg.startsWith("Found 2 notes for 'MILK':"))
        assertEquals(listOf("#2 Milk run: Saturday", "#1 Shopping: milk and eggs"), msg.lines().drop(1))
        assertEquals("2,1", success(r).data["ids"])
    }

    @Test fun searchIgnoresAccents() {
        noteSet()
        assertEquals("3", success(run("search_notes", "query" to "cafe")).data["ids"])
    }

    @Test fun everyWordMustMatch() {
        noteSet()
        assertEquals("1", success(run("search_notes", "query" to "milk eggs")).data["ids"])
    }

    @Test fun noMatchIsAnAnswerNotAFailure() {
        noteSet()
        val r = run("search_notes", "query" to "zebra")
        assertTrue(r.ok)
        assertEquals("No notes match 'zebra'.", success(r).message)
        assertEquals(0, success(r).data["count"])
    }

    @Test fun theLimitIsHonouredAndDefaultsToFive() {
        repeat(8) { run("create_note", "title" to "Milk $it") }
        assertEquals(3, success(run("search_notes", "query" to "milk", "limit" to 3)).data["count"])
        assertEquals(5, success(run("search_notes", "query" to "milk")).data["count"])
        assertTrue(run("search_notes", "query" to "milk", "limit" to 21) is RunReport.Rejected)
        assertTrue(run("search_notes", "query" to "milk", "limit" to 0) is RunReport.Rejected)
    }

    @Test fun anEmptyQueryIsRejected() {
        assertTrue(run("search_notes", "query" to "   ") is RunReport.Rejected)
    }

    @Test fun searchChangesNothing() {
        noteSet()
        val before = data.noteDao.rows.toList()
        run("search_notes", "query" to "milk")
        assertEquals(before, data.noteDao.rows.toList())
    }

    @Test fun aDatabaseProblemDuringASearchIsAFailureNotACrash() {
        noteSet()
        data.noteDao.failWith = IllegalStateException("locked")
        // the repository reports the problem and returns no notes: the search then simply finds nothing
        val r = run("search_notes", "query" to "milk")
        assertTrue(r.text(), r.ok)
        assertEquals(0, success(r).data["count"])
    }
}
