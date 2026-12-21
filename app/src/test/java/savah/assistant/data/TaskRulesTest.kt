package savah.assistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Step 2.1: what counts as a valid task, and the order tasks are shown in. */
class TaskRulesTest {
    private fun task(id: Long, title: String = "t$id", done: Boolean = false, due: Long? = null, updated: Long = id) =
        TaskEntity(id = id, title = title, done = done, dueAt = due, createdAt = id, updatedAt = updated)

    // ---- cleaning ----
    @Test fun aNormalTitleIsKept() {
        assertEquals(TaskRules.Clean.Ok("Buy milk", ""), TaskRules.clean("Buy milk"))
    }

    @Test fun spacesAtTheEndsAreTrimmedAndRunsOfSpacesBecomeOne() {
        assertEquals(TaskRules.Clean.Ok("Buy fresh milk", ""), TaskRules.clean("   Buy   fresh\n milk  "))
    }

    @Test fun anEmptyOrBlankTitleIsRefused() {
        assertTrue(TaskRules.clean("") is TaskRules.Clean.Bad)
        assertTrue(TaskRules.clean("   \n\t ") is TaskRules.Clean.Bad)
    }

    @Test fun theTitleLimitIsExactly200() {
        assertTrue(TaskRules.clean("a".repeat(200)) is TaskRules.Clean.Ok)
        val bad = TaskRules.clean("a".repeat(201))
        assertTrue(bad is TaskRules.Clean.Bad)
        assertTrue((bad as TaskRules.Clean.Bad).reason.contains("200"))
    }

    @Test fun theLimitCountsTheCleanedTitleNotTheSpaces() {
        assertTrue(TaskRules.clean("   " + "a".repeat(200) + "   ") is TaskRules.Clean.Ok)
    }

    @Test fun notesAreTrimmedAndLimited() {
        assertEquals(TaskRules.Clean.Ok("x", "some notes"), TaskRules.clean("x", "  some notes \n"))
        assertTrue(TaskRules.clean("x", "n".repeat(TaskRules.MAX_NOTES)) is TaskRules.Clean.Ok)
        assertTrue(TaskRules.clean("x", "n".repeat(TaskRules.MAX_NOTES + 1)) is TaskRules.Clean.Bad)
    }

    @Test fun unicodeAndEmojiTitlesAreKept() {
        assertEquals(TaskRules.Clean.Ok("Zahnarzt anrufen \u00fc \u2714", ""), TaskRules.clean("Zahnarzt anrufen \u00fc \u2714"))
    }

    // ---- order ----
    @Test fun openTasksComeBeforeFinishedOnes() {
        val ordered = TaskRules.order(listOf(task(1, done = true), task(2), task(3, done = true), task(4)))
        assertEquals(listOf(false, false, true, true), ordered.map { it.done })
    }

    @Test fun openTasksWithADueDateComeFirstSoonestFirst() {
        val ordered = TaskRules.order(listOf(task(1), task(2, due = 3_000L), task(3, due = 1_000L), task(4)))
        assertEquals(listOf(3L, 2L, 4L, 1L), ordered.map { it.id })   // dated (soonest first), then undated newest first
    }

    @Test fun finishedTasksShowTheMostRecentlyFinishedFirst() {
        val ordered = TaskRules.order(listOf(task(1, done = true, updated = 50), task(2, done = true, updated = 90), task(3, done = true, updated = 70)))
        assertEquals(listOf(2L, 3L, 1L), ordered.map { it.id })
    }

    @Test fun orderingDoesNotLoseOrDuplicateAnything() {
        val input = (1L..40L).map { task(it, done = it % 3 == 0L, due = if (it % 4 == 0L) it * 10 else null) }
        val ordered = TaskRules.order(input)
        assertEquals(input.map { it.id }.sorted(), ordered.map { it.id }.sorted())
    }

    @Test fun anEmptyListStaysEmpty() {
        assertTrue(TaskRules.order(emptyList()).isEmpty())
    }

    // ---- Step 2.2: duplicate rule and pieces used by update_task ----
    @Test fun sameTitleIgnoresCapitalsSpacesAndLineBreaks() {
        assertTrue(TaskRules.sameTitle("Buy milk", "  buy   MILK \n"))
        assertFalse(TaskRules.sameTitle("Buy milk", "Buy milk now"))
        assertFalse(TaskRules.sameTitle("Buy milk", "Buy oat milk"))
    }

    @Test fun titleProblemNamesTheReasonAndIsNullWhenFine() {
        assertNull(TaskRules.titleProblem("Fine"))
        assertTrue(TaskRules.titleProblem("   ")!!.contains("needs a title"))
        assertTrue(TaskRules.titleProblem("x".repeat(201))!!.contains("200"))
    }

    @Test fun notesProblemAllowsEmptyAndLimitsTheLength() {
        assertNull(TaskRules.notesProblem(""))
        assertNull(TaskRules.notesProblem("n".repeat(TaskRules.MAX_NOTES)))
        assertTrue(TaskRules.notesProblem("n".repeat(TaskRules.MAX_NOTES + 1))!!.contains("too long"))
    }
}
