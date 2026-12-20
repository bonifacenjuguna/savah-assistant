package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Step 1.5: a replay runs the saved call again through the same runner and risk gate, and says plainly whether the result is
 * the same or what is different. A high-risk action asks for confirmation again, every time.
 */
class ActionReplayTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun newLog() = ActionLog(File(tmp.root, "action_log.jsonl"))

    private fun run(registry: ToolRegistry, call: ToolCall, log: ActionLog, approver: Approver = Approver.DenyAll): RunReport = runBlocking {
        ToolRunner.run(registry, call, approver, 1_000, 0L, recorder = log)
    }

    private fun replay(record: ActionRecord, registry: ToolRegistry, log: ActionLog, approver: Approver = Approver.DenyAll): ReplayResult = runBlocking {
        ActionReplay.replay(record, registry, approver, log, approvalTimeoutMs = 1_000, retryDelayMs = 0L)
    }

    private fun ran(r: ReplayResult): ReplayResult.Ran = r as ReplayResult.Ran

    // ---- the same result ----
    @Test fun replayingAnEchoGivesTheSameResult() {
        val log = newLog()
        val registry = registryOf(BuiltInTools.Echo)
        run(registry, ToolCall("echo", mapOf("text" to "hello", "times" to 2, "shout" to true)), log)
        val result = ran(replay(log.all().single(), registry, log))
        assertTrue(result.text(), result.same)
        assertTrue(result.differences.isEmpty())
        assertEquals("Replay of #1: SAME. ok: HELLO HELLO\nproposed -> approved -> executed -> not checked -> reported", result.text())
    }

    @Test fun replayingAFailureGivesTheSameFailure() {
        val log = newLog()
        val registry = registryOf(TestTool(testSpec(), next = { ToolResult.Failure("no such thing") }))
        run(registry, ToolCall("demo_tool"), log)
        val result = ran(replay(log.all().single(), registry, log))
        assertTrue(result.text(), result.same)
        assertEquals(Outcome.FAILED, result.now.outcome)
    }

    @Test fun replayingARejectedCallIsRejectedAgain() {
        val log = newLog()
        val registry = registryOf(BuiltInTools.Echo)
        run(registry, ToolCall("echo", mapOf("txt" to "typo")), log)
        val result = ran(replay(log.all().single(), registry, log))
        assertTrue(result.text(), result.same)
        assertEquals(Outcome.REJECTED, result.now.outcome)
    }

    @Test fun theTimeAndTheDurationAreNotDifferences() {
        val a = ActionRecord(1, 1_000, "t", "{}", Outcome.OK, "m", "not checked", 1, 5, listOf(TraceStep(Stage.REPORTED)))
        val b = a.copy(id = 2, timeMs = 9_999_999, millis = 1_234)
        assertTrue(ActionCompare.differences(a, b).isEmpty())
    }

    // ---- differences are shown ----
    @Test fun aChangedResultIsShownAsADifference() {
        val log = newLog()
        val tool = TestTool(testSpec(), next = { ToolResult.Success("version one") })
        val registry = registryOf(tool)
        run(registry, ToolCall("demo_tool"), log)
        tool.next = { ToolResult.Success("version two") }
        val result = ran(replay(log.all().single(), registry, log))
        assertFalse(result.same)
        assertEquals(1, result.differences.size)
        assertTrue(result.text(), result.differences.single().startsWith("Message: was \"version one\", now \"version two\""))
        assertTrue(result.text(), result.text().startsWith("Replay of #1: DIFFERENT"))
    }

    @Test fun aWorkingToolThatNowFailsShowsTheResultAndTheSteps() {
        val log = newLog()
        val tool = TestTool(testSpec())
        val registry = registryOf(tool)
        run(registry, ToolCall("demo_tool"), log)
        tool.next = { ToolResult.Failure("gone") }
        val result = ran(replay(log.all().single(), registry, log))
        assertFalse(result.same)
        assertTrue(result.differences.toString(), result.differences.contains("Result: was ok, now failed"))
        assertTrue(result.differences.toString(), result.differences.any { it.startsWith("Steps: was proposed -> approved -> executed") })
    }

    @Test fun aCheckThatChangedIsShownAsADifference() {
        val log = newLog()
        val tool = TestTool(testSpec(), check = Verification.Verified("seen"))
        val registry = registryOf(tool)
        run(registry, ToolCall("demo_tool"), log)
        tool.check = Verification.NotVerified("not seen")
        val result = ran(replay(log.all().single(), registry, log))
        assertTrue(result.differences.toString(), result.differences.contains("Result: was ok, now not verified"))
        assertTrue(result.differences.toString(), result.differences.contains("Check: was verified, now not verified"))
    }

    @Test fun aToolThatWasRemovedIsShownAsRejected() {
        val log = newLog()
        run(registryOf(BuiltInTools.Echo), ToolCall("echo", mapOf("text" to "a")), log)
        val result = ran(replay(log.all().single(), ToolRegistry(), log))
        assertFalse(result.same)
        assertTrue(result.differences.toString(), result.differences.contains("Result: was ok, now rejected"))
    }

    @Test fun aToolWhoseRulesChangedIsCheckedAgainstTheNewRules() {
        val log = newLog()
        run(registryOf(TestTool(testSpec())), ToolCall("demo_tool"), log)
        val stricter = TestTool(testSpec(args = listOf(ArgSpec("label", ArgType.STRING, "A label"))))
        val result = ran(replay(log.all().single(), registryOf(stricter), log))
        assertEquals(Outcome.REJECTED, result.now.outcome)
        assertEquals(0, stricter.runs)
        assertFalse(result.same)
    }

    // ---- the risk gate applies again ----
    @Test fun aReplayedHighRiskActionAsksAgainAndRunsOnlyAfterAYes() {
        val log = newLog()
        val tool = TestTool(testSpec(risk = RiskLevel.HIGH))
        val registry = registryOf(tool)
        var asked = 0
        val yes = Approver { asked++; true }
        run(registry, ToolCall("demo_tool"), log, yes)
        assertEquals(1, asked)
        assertEquals(1, tool.runs)
        val first = ran(replay(log.all().first(), registry, log, yes))
        assertEquals(2, asked)
        assertEquals(2, tool.runs)
        assertTrue(first.text(), first.same)
        replay(log.all().first(), registry, log, yes)
        assertEquals(3, asked)           // a yes is never remembered
        assertEquals(3, tool.runs)
    }

    @Test fun aReplayedHighRiskActionWithoutAnApproverDoesNotRun() {
        val log = newLog()
        val tool = TestTool(testSpec(risk = RiskLevel.HIGH))
        val registry = registryOf(tool)
        run(registry, ToolCall("demo_tool"), log, Approver { true })
        val result = ran(replay(log.all().single(), registry, log))     // default approver says no
        assertEquals(1, tool.runs)
        assertEquals(Outcome.DECLINED, result.now.outcome)
        assertFalse(result.same)
        assertTrue(result.differences.toString(), result.differences.contains("Result: was ok, now declined"))
    }

    @Test fun aReplayedHighRiskActionThatYouDeclineDoesNotRun() {
        val log = newLog()
        val tool = TestTool(testSpec(risk = RiskLevel.HIGH))
        val registry = registryOf(tool)
        run(registry, ToolCall("demo_tool"), log, Approver { true })
        val result = ran(replay(log.all().single(), registry, log, Approver { false }))
        assertEquals(1, tool.runs)
        assertEquals(Outcome.DECLINED, result.now.outcome)
    }

    @Test fun aHighRiskReplayIsNeverRetried() {
        val log = newLog()
        val tool = TestTool(testSpec(risk = RiskLevel.HIGH).copy(retries = 3), next = { ToolResult.Failure("busy", retryable = true) })
        val registry = registryOf(tool)
        run(registry, ToolCall("demo_tool"), log, Approver { true })
        replay(log.all().single(), registry, log, Approver { true })
        assertEquals(2, tool.runs)       // one try for the first run, one try for the replay
    }

    // ---- the replay is saved ----
    @Test fun aReplayIsSavedAndPointsAtTheOriginal() {
        val log = newLog()
        val registry = registryOf(BuiltInTools.Echo)
        run(registry, ToolCall("echo", mapOf("text" to "a")), log)
        replay(log.get(1L)!!, registry, log)
        val saved = log.all()
        assertEquals(2, saved.size)
        assertEquals(1L, saved[1].replayOf)
        assertTrue(ActionText.one(saved[1]).contains("replay of #1"))
    }

    @Test fun aReplayOfAReplayIsComparedWithThatReplay() {
        val log = newLog()
        val tool = TestTool(testSpec(), next = { ToolResult.Success("one") })
        val registry = registryOf(tool)
        run(registry, ToolCall("demo_tool"), log)
        tool.next = { ToolResult.Success("two") }
        replay(log.get(1L)!!, registry, log)                       // entry 2 says "two"
        val again = ran(replay(log.get(2L)!!, registry, log))      // compared with entry 2, not with entry 1
        assertTrue(again.text(), again.same)
        assertEquals(2L, log.get(3L)!!.replayOf)
    }

    // ---- a saved call that cannot be read ----
    @Test fun aDamagedSavedCallRunsNothing() {
        val log = newLog()
        val tool = TestTool(testSpec())
        val broken = ActionRecord(5, 0, "demo_tool", "{\"tool\": \"demo_tool\", \"args\": ", Outcome.OK, "m", "", 1, 1, emptyList())
        val result = replay(broken, registryOf(tool), log)
        assertTrue(result is ReplayResult.CouldNotStart)
        assertTrue(result.text(), result.text().startsWith("Replay of #5: nothing ran."))
        assertEquals(0, tool.runs)
        assertEquals(0, log.size())
        assertNotNull(result)
    }

    @Test fun aSavedCallWithTrailingTextIsNotRun() {
        val log = newLog()
        val tool = TestTool(testSpec())
        val broken = ActionRecord(6, 0, "demo_tool", "{\"tool\": \"demo_tool\"} and more", Outcome.OK, "m", "", 1, 1, emptyList())
        assertTrue(replay(broken, registryOf(tool), log) is ReplayResult.CouldNotStart)
        assertEquals(0, tool.runs)
    }
}
