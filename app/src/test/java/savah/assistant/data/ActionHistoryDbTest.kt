package savah.assistant.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import savah.assistant.tools.ActionHistory
import savah.assistant.tools.ActionReplay
import savah.assistant.tools.Approver
import savah.assistant.tools.BuiltInTools
import savah.assistant.tools.Outcome
import savah.assistant.tools.ToolCall
import savah.assistant.tools.ToolRegistry
import savah.assistant.tools.ToolRunner

/** Step 2.1: the action log stored in the database behaves like the old file version, and a row loses nothing on the way in and out. */
class ActionHistoryDbTest {
    private val dao = FakeActionDao()
    private val problems = mutableListOf<String>()
    private var clockValue = 0L
    private fun history(max: Int = 200) = RoomActionHistory(dao, max, clock = { clockValue += 1_000L; clockValue }, onProblem = { problems += it })
    private val echo = ToolRegistry().apply { register(BuiltInTools.Echo) }

    private fun run(h: ActionHistory, text: String, replayOf: Long? = null) = runBlocking {
        ToolRunner.run(echo, ToolCall("echo", mapOf("text" to text)), Approver.DenyAll, 1_000, 0L, recorder = h, replayOf = replayOf)
    }

    // ---- row <-> record ----
    @Test fun aRecordSurvivesTheTripIntoARowAndBack() {
        val r = sampleRecord(7, replayOf = 3)
        assertEquals(r, ActionRows.toRecord(ActionRows.toEntity(r, keepId = true)))
    }

    @Test fun everyOutcomeSurvivesTheTrip() {
        for (o in Outcome.entries) {
            val r = sampleRecord(1, outcome = o)
            assertEquals(o, ActionRows.toRecord(ActionRows.toEntity(r, keepId = true))?.outcome)
        }
    }

    @Test fun aRowWithAnUnknownOutcomeIsSkippedNotACrash() {
        dao.insert(ActionRows.toEntity(sampleRecord(1), true).copy(outcome = "from the future"))
        dao.insert(ActionRows.toEntity(sampleRecord(2), true))
        assertEquals(listOf(2L), history().recent(10).map { it.id })
    }

    @Test fun aBrokenTraceTextGivesAnEmptyTraceNotACrash() {
        assertTrue(ActionRows.traceFromText("not json at all").isEmpty())
        assertTrue(ActionRows.traceFromText("").isEmpty())
    }

    // ---- recording ----
    @Test fun aRunThroughTheRunnerIsSavedWithAnId() {
        val h = history()
        run(h, "hello")
        val r = h.recent(10).single()
        assertEquals("echo", r.tool)
        assertEquals(Outcome.OK, r.outcome)
        assertEquals("hello", r.message)
        assertTrue(r.id > 0)
        assertEquals("proposed -> approved -> executed -> not checked -> reported", r.traceSummary())
    }

    @Test fun newestComesFirstAndLimitIsHonoured() {
        val h = history()
        run(h, "one"); run(h, "two"); run(h, "three")
        assertEquals(listOf("three", "two", "one"), h.recent(10).map { it.message })
        assertEquals(listOf("three", "two"), h.recent(2).map { it.message })
    }

    @Test fun getFindsOneByIdAndNullWhenMissing() {
        val h = history()
        run(h, "one")
        val id = h.recent(1).single().id
        assertEquals("one", h.get(id)?.message)
        assertNull(h.get(id + 100))
    }

    @Test fun onlyTheNewestMaxEntriesAreKept() {
        val h = history(max = 5)
        repeat(12) { run(h, "n$it") }
        assertEquals(5, h.size())
        assertEquals(listOf("n11", "n10", "n9", "n8", "n7"), h.recent(10).map { it.message })
    }

    @Test fun clearEmptiesTheLogAndIdsKeepCountingUp() {
        val h = history()
        run(h, "a"); run(h, "b")
        val before = h.recent(10).maxOf { it.id }
        h.clear()
        assertEquals(0, h.size())
        run(h, "c")
        assertTrue(h.recent(1).single().id > before)
    }

    @Test fun aReplayPointsBackAtTheOriginal() {
        val h = history()
        run(h, "x")
        val original = h.recent(1).single()
        val result = runBlocking { ActionReplay.replay(original, echo, Approver.DenyAll, h, 1_000, 0L) }
        assertTrue(result.text(), result.text().contains("SAME"))
        val newest = h.recent(1).single()
        assertEquals(original.id, newest.replayOf)
        assertTrue(newest.id > original.id)
    }

    // ---- problems never crash a run ----
    @Test fun aFailingSaveIsReportedAndTheRunStillReturnsItsReport() {
        dao.failInsert = IllegalStateException("disk full")
        val h = history()
        val report = run(h, "x")
        assertTrue(report.ok)
        assertTrue(problems.single().contains("disk full"))
        assertEquals(0, dao.rows.size)
    }

    @Test fun aFailingReadGivesEmptyAnswersNotACrash() {
        val h = history()
        run(h, "x")
        dao.failRead = IllegalStateException("locked")
        assertTrue(h.recent(10).isEmpty())
        assertNull(h.get(1))
        assertEquals(0, h.size())
        assertTrue(problems.size >= 3)
    }

    @Test fun aSaveThatTheDatabaseRefusesIsReportedAndTheRunStillReturnsItsReport() {
        dao.rejectAll = true
        val h = history()
        val report = run(h, "a")
        assertTrue(report.ok)
        assertTrue(problems.single().contains("did not accept"))
        assertNull(h.add(ToolCall("echo", mapOf("text" to "b")), report))
    }

    // ---- the lazy wrapper ----
    @Test fun theOneTimeMoveRunsBeforeTheFirstUseAndOnlyOnce() {
        var moves = 0
        val order = mutableListOf<String>()
        val lazy = LazyActionHistory({ moves++; order += "move" }, object : ActionHistory by history() {
            override fun size(): Int { order += "size"; return 0 }
        })
        lazy.size(); lazy.size(); lazy.recent(1); lazy.clear()
        assertEquals(1, moves)
        assertEquals("move", order.first())
    }

    @Test fun aFailingMoveIsReportedAndTheLogStillWorks() {
        val seen = mutableListOf<String>()
        val lazy = LazyActionHistory({ throw IllegalStateException("boom") }, history(), onProblem = { seen += it })
        run(lazy, "still works")
        assertEquals("still works", lazy.recent(1).single().message)
        assertTrue(seen.single().contains("boom"))
    }
}
