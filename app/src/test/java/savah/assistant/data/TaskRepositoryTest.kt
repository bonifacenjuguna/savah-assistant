package savah.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Step 2.1: the task repository applies the rules and never lets a database problem crash the screen. */
class TaskRepositoryTest {
    private val dao = FakeTaskDao()
    private val problems = mutableListOf<String>()
    private var now = 1_000L
    private val repo = TaskRepository(dao, clock = { now += 10; now }, onProblem = { problems += it })

    @Test fun anAddedTaskIsSavedWithItsTimes() {
        val r = repo.add("  Buy   milk ") as AddResult.Added
        assertEquals("Buy milk", r.task.title)
        assertTrue(r.task.id > 0)
        assertFalse(r.task.done)
        assertEquals(r.task.createdAt, r.task.updatedAt)
        assertEquals(listOf("Buy milk"), dao.rows.map { it.title })
    }

    @Test fun anEmptyTitleSavesNothing() {
        val r = repo.add("   ")
        assertTrue(r is AddResult.Invalid)
        assertTrue(dao.rows.isEmpty())
    }

    @Test fun aTooLongTitleSavesNothing() {
        assertTrue(repo.add("x".repeat(201)) is AddResult.Invalid)
        assertEquals(0, repo.count())
    }

    @Test fun aDueDateIsKept() {
        val r = repo.add("Pay rent", dueAt = 5_000L) as AddResult.Added
        assertEquals(5_000L, repo.get(r.task.id)?.dueAt)
    }

    @Test fun twoTasksWithTheSameTitleAreBothKeptForNow() {
        // Duplicate handling is decided in Step 2.2 (tools); until then the screen does not silently drop what the person typed.
        repo.add("Same"); repo.add("Same")
        assertEquals(2, repo.count())
    }

    @Test fun finishingATaskMovesItToTheEndAndUntickingBringsItBack() {
        val a = (repo.add("a") as AddResult.Added).task
        val b = (repo.add("b") as AddResult.Added).task
        assertTrue(repo.setDone(a.id, true))
        assertEquals(listOf("b", "a"), repo.list().map { it.title })
        assertTrue(repo.setDone(a.id, false))
        assertEquals(listOf(b.id, a.id).toSet(), repo.list().map { it.id }.toSet())
        assertEquals(listOf(false, false), repo.list().map { it.done })
    }

    @Test fun finishingATaskThatDoesNotExistChangesNothing() {
        assertFalse(repo.setDone(999L, true))
        assertFalse(repo.delete(999L))
    }

    @Test fun deleteRemovesOnlyThatTask() {
        val a = (repo.add("a") as AddResult.Added).task
        repo.add("b")
        assertTrue(repo.delete(a.id))
        assertEquals(listOf("b"), repo.list().map { it.title })
        assertNull(repo.get(a.id))
    }

    @Test fun clearDoneRemovesOnlyFinishedTasksAndSaysHowMany() {
        val a = (repo.add("a") as AddResult.Added).task
        val b = (repo.add("b") as AddResult.Added).task
        repo.add("c")
        repo.setDone(a.id, true); repo.setDone(b.id, true)
        assertEquals(2, repo.clearDone())
        assertEquals(listOf("c"), repo.list().map { it.title })
        assertEquals(0, repo.clearDone())
    }

    @Test fun aDatabaseProblemOnAddIsReportedNotThrown() {
        dao.failWith = IllegalStateException("disk full")
        val r = repo.add("x")
        assertTrue(r is AddResult.Failed)
        assertTrue(problems.single().contains("disk full"))
    }

    @Test fun aDatabaseProblemOnReadingGivesAnEmptyListNotACrash() {
        repo.add("x")
        dao.failWith = IllegalStateException("locked")
        assertTrue(repo.list().isEmpty())
        assertFalse(repo.setDone(1L, true))
        assertFalse(repo.delete(1L))
        assertEquals(0, repo.clearDone())
        assertEquals(0, repo.count())
        assertNull(repo.get(1L))
    }

    // ---- Step 2.2: findOpen and update ----
    private fun added(title: String, due: Long? = null) = (repo.add(title, dueAt = due) as AddResult.Added).task

    @Test fun findOpenFindsAnOpenTaskWithTheSameTitleWhateverTheCapitals() {
        val a = added("Buy milk")
        assertEquals(a.id, repo.findOpen("  buy   MILK ")?.id)
        assertNull(repo.findOpen("Buy bread"))
    }

    @Test fun aFinishedTaskIsNotAnOpenDuplicate() {
        val a = added("Buy milk")
        repo.setDone(a.id, true)
        assertNull(repo.findOpen("Buy milk"))
    }

    @Test fun updateChangesOnlyWhatIsGiven() {
        val a = added("Old", due = 5_000L)
        val r = repo.update(a.id, TaskChange(title = "  New   title ")) as UpdateResult.Updated
        assertEquals("New title", r.after.title)
        assertEquals(5_000L, r.after.dueAt)
        assertEquals(false, r.after.done)
        assertEquals("New title", repo.get(a.id)?.title)
        assertTrue(r.after.updatedAt > r.before.updatedAt)
    }

    @Test fun updateCanFinishAndReopen() {
        val a = added("x")
        assertEquals(true, (repo.update(a.id, TaskChange(done = true)) as UpdateResult.Updated).after.done)
        assertEquals(false, (repo.update(a.id, TaskChange(done = false)) as UpdateResult.Updated).after.done)
    }

    @Test fun updateCanSetClearAndKeepTheDueTime() {
        val a = added("x")
        assertEquals(9_000L, (repo.update(a.id, TaskChange(dueAt = 9_000L)) as UpdateResult.Updated).after.dueAt)
        assertEquals(9_000L, (repo.update(a.id, TaskChange(title = "y")) as UpdateResult.Updated).after.dueAt)
        assertNull((repo.update(a.id, TaskChange(clearDue = true)) as UpdateResult.Updated).after.dueAt)
    }

    @Test fun clearDueWinsOverADueTimeInTheSameChange() {
        val a = added("x", due = 5_000L)
        assertNull((repo.update(a.id, TaskChange(dueAt = 7_000L, clearDue = true)) as UpdateResult.Updated).after.dueAt)
    }

    @Test fun updateCanSetAndClearTheNotes() {
        val a = added("x")
        assertEquals("some notes", (repo.update(a.id, TaskChange(notes = " some notes ")) as UpdateResult.Updated).after.notes)
        assertEquals("", (repo.update(a.id, TaskChange(notes = "")) as UpdateResult.Updated).after.notes)
    }

    @Test fun updateOfAMissingTaskIsNotFound() {
        assertEquals(UpdateResult.NotFound, repo.update(42L, TaskChange(done = true)))
    }

    @Test fun anEmptyChangeIsRefusedBeforeAnythingIsRead() {
        val a = added("x")
        assertEquals(UpdateResult.NothingToChange, repo.update(a.id, TaskChange()))
        assertEquals(UpdateResult.NothingToChange, repo.update(999L, TaskChange()))
    }

    @Test fun anInvalidTitleChangesNothingAtAll() {
        val a = added("keep")
        assertTrue(repo.update(a.id, TaskChange(title = "   ", done = true)) is UpdateResult.Invalid)
        assertTrue(repo.update(a.id, TaskChange(title = "x".repeat(201))) is UpdateResult.Invalid)
        val still = repo.get(a.id)!!
        assertEquals("keep", still.title)
        assertEquals(false, still.done)
    }

    @Test fun aDatabaseProblemOnUpdateIsReportedNotThrown() {
        val a = added("x")
        dao.failWith = IllegalStateException("locked")
        assertTrue(repo.update(a.id, TaskChange(done = true)) is UpdateResult.Failed)
        assertNull(repo.findOpen("x"))
        assertTrue(problems.size >= 2)
    }
}
