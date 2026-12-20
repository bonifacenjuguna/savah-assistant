package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Step 1.5: every run that goes through the runner is saved, the saved list survives a restart, stays small, never crashes a run,
 * and each saved call can be read back as a call.
 */
class ActionLogTest {
    @get:Rule val tmp = TemporaryFolder()

    private var clockValue = 0L
    private val problems = mutableListOf<String>()

    private fun newLog(file: File = File(tmp.root, "action_log.jsonl"), max: Int = 200, slack: Int = 20) =
        ActionLog(file, max, slack, clock = { clockValue += 1_000L; clockValue }, onProblem = { problems += it })

    private fun run(registry: ToolRegistry, call: ToolCall, log: ActionRecorder, approver: Approver = Approver.DenyAll, replayOf: Long? = null): RunReport = runBlocking {
        ToolRunner.run(registry, call, approver, 1_000, 0L, recorder = log, replayOf = replayOf)
    }

    private val echo get() = registryOf(BuiltInTools.Echo)

    // ---- every kind of run is saved ----
    @Test fun aSuccessfulRunIsSaved() {
        val log = newLog()
        run(echo, ToolCall("echo", mapOf("text" to "hello", "times" to 2)), log)
        val r = log.all().single()
        assertEquals("echo", r.tool)
        assertEquals(Outcome.OK, r.outcome)
        assertEquals("hello hello", r.message)
        assertEquals("proposed -> approved -> executed -> not checked -> reported", r.traceSummary())
        assertEquals("not checked", r.verification)
        assertEquals(1, r.attempts)
        assertNull(r.replayOf)
    }

    @Test fun aRejectedCallIsSaved() {
        val log = newLog()
        run(echo, ToolCall("ecco", mapOf("text" to "x")), log)
        val r = log.all().single()
        assertEquals(Outcome.REJECTED, r.outcome)
        assertTrue(r.message, r.message.contains("Unknown tool"))
        assertEquals("proposed -> rejected -> reported", r.traceSummary())
        assertEquals(0, r.attempts)
    }

    @Test fun aDeclinedHighRiskCallIsSaved() {
        val log = newLog()
        val tool = TestTool(testSpec(risk = RiskLevel.HIGH))
        run(registryOf(tool), ToolCall("demo_tool"), log)
        val r = log.all().single()
        assertEquals(Outcome.DECLINED, r.outcome)
        assertEquals("proposed -> declined -> reported", r.traceSummary())
        assertEquals(0, tool.runs)
    }

    @Test fun aFailedRunIsSavedWithItsRetries() {
        val log = newLog()
        val tool = TestTool(testSpec().copy(retries = 2), next = { ToolResult.Failure("busy", retryable = true) })
        run(registryOf(tool), ToolCall("demo_tool"), log)
        val r = log.all().single()
        assertEquals(Outcome.FAILED, r.outcome)
        assertEquals("busy", r.message)
        assertEquals(3, r.attempts)
        assertEquals("", r.verification)
        assertEquals("proposed -> approved -> failed -> retried -> failed -> retried -> failed -> reported", r.traceSummary())
    }

    @Test fun aRunThatWasNotVerifiedIsSavedAsNotVerified() {
        val log = newLog()
        val tool = TestTool(testSpec(), check = Verification.NotVerified("not in front"))
        run(registryOf(tool), ToolCall("demo_tool"), log)
        val r = log.all().single()
        assertEquals(Outcome.NOT_VERIFIED, r.outcome)
        assertEquals("not verified", r.verification)
        assertFalse(r.ok)
    }

    @Test fun aVerifiedRunIsSavedAsOk() {
        val log = newLog()
        run(registryOf(TestTool(testSpec(), check = Verification.Verified("seen"))), ToolCall("demo_tool"), log)
        val r = log.all().single()
        assertEquals(Outcome.OK, r.outcome)
        assertEquals("verified", r.verification)
        assertTrue(r.ok)
    }

    @Test fun theTraceDetailsAreSavedToo() {
        val log = newLog()
        run(echo, ToolCall("echo", mapOf("text" to "x")), log)
        val first = log.all().single().trace.first()
        assertEquals(Stage.PROPOSED, first.stage)
        assertEquals("echo", first.detail)
    }

    @Test fun aRunWithoutARecorderSavesNothing() {
        val log = newLog()
        runBlocking { ToolRunner.run(echo, ToolCall("echo", mapOf("text" to "x"))) }
        assertEquals(0, log.size())
    }

    // ---- order, ids, restart ----
    @Test fun newestComesFirstAndIdsGoUp() {
        val log = newLog()
        for (w in listOf("one", "two", "three")) run(echo, ToolCall("echo", mapOf("text" to w)), log)
        assertEquals(listOf(1L, 2L, 3L), log.all().map { it.id })
        assertEquals(listOf("three", "two", "one"), log.recent().map { it.message })
        assertEquals(listOf("three", "two"), log.recent(2).map { it.message })
    }

    @Test fun theTimeOfEachRunIsSaved() {
        val log = newLog()
        run(echo, ToolCall("echo", mapOf("text" to "a")), log)
        run(echo, ToolCall("echo", mapOf("text" to "b")), log)
        assertEquals(listOf(1_000L, 2_000L), log.all().map { it.timeMs })
    }

    @Test fun theListSurvivesARestartAndIdsKeepCounting() {
        val file = File(tmp.root, "action_log.jsonl")
        run(echo, ToolCall("echo", mapOf("text" to "before")), newLog(file))
        val again = newLog(file)
        assertEquals(1, again.size())
        run(echo, ToolCall("echo", mapOf("text" to "after")), again)
        assertEquals(listOf(1L, 2L), again.all().map { it.id })
        assertEquals("before", again.get(1L)?.message)
    }

    @Test fun getFindsOneRecordById() {
        val log = newLog()
        run(echo, ToolCall("echo", mapOf("text" to "a")), log)
        assertNotNull(log.get(1L))
        assertNull(log.get(99L))
    }

    // ---- the saved call can be read back ----
    @Test fun theSavedCallReadsBackAsTheSameCall() {
        val log = newLog()
        val registry = registryOf(BuiltInTools.Echo)
        run(registry, ToolCall("echo", mapOf("text" to "say \"hi\"\nnow", "times" to 3, "shout" to true)), log)
        val (call, problem) = ToolCallParser.parse(log.all().single().callJson)
        assertNull(problem, problem)
        assertEquals("echo", call!!.tool)
        assertEquals("say \"hi\"\nnow", call.args["text"])
        assertEquals(3L, (call.args["times"] as Number).toLong())
        assertEquals(true, call.args["shout"])
    }

    @Test fun aCallWithNoArgumentsIsSavedAsACall() {
        val json = ToolCallCodec.toJson(ToolCall("get_time"))
        val (call, problem) = ToolCallParser.parse(json)
        assertNull(problem, problem)
        assertEquals("get_time", call!!.tool)
        assertTrue(call.args.isEmpty())
    }

    // ---- it stays small ----
    @Test fun onlyTheNewestRecordsAreKept() {
        val log = newLog(max = 3, slack = 0)
        for (i in 1..5) run(echo, ToolCall("echo", mapOf("text" to "n$i")), log)
        assertEquals(listOf(3L, 4L, 5L), log.all().map { it.id })
        assertEquals(listOf("n5", "n4", "n3"), log.recent().map { it.message })
    }

    @Test fun theFileMayGrowABitBeforeItIsRewritten() {
        val log = newLog(max = 3, slack = 2)
        for (i in 1..5) run(echo, ToolCall("echo", mapOf("text" to "n$i")), log)
        assertEquals(5, log.size())
        run(echo, ToolCall("echo", mapOf("text" to "n6")), log)
        assertEquals(listOf(4L, 5L, 6L), log.all().map { it.id })
    }

    @Test fun aLongMessageIsCut() {
        val log = newLog()
        val tool = TestTool(testSpec(), next = { ToolResult.Success("x".repeat(2_000)) })
        run(registryOf(tool), ToolCall("demo_tool"), log)
        assertEquals(ActionRecord.MAX_MESSAGE, log.all().single().message.length)
    }

    @Test fun clearRemovesEverythingButIdsKeepCounting() {
        val log = newLog()
        run(echo, ToolCall("echo", mapOf("text" to "a")), log)
        run(echo, ToolCall("echo", mapOf("text" to "b")), log)
        log.clear()
        assertEquals(0, log.size())
        run(echo, ToolCall("echo", mapOf("text" to "c")), log)
        assertEquals(listOf(3L), log.all().map { it.id })
    }

    // ---- it never breaks a run ----
    @Test fun aRecorderThatThrowsDoesNotBreakTheRun() {
        val boom = ActionRecorder { _, _, _ -> error("disk full") }
        val report = run(echo, ToolCall("echo", mapOf("text" to "still works")), boom) as RunReport.Done
        assertTrue(report.ok)
        assertEquals("still works", (report.result as ToolResult.Success).message)
    }

    @Test fun aFileThatCannotBeWrittenIsReportedNotThrown() {
        val blocker = tmp.newFile("blocker")
        val log = newLog(File(blocker, "sub/log.jsonl"))
        val report = run(echo, ToolCall("echo", mapOf("text" to "x")), log) as RunReport.Done
        assertTrue(report.ok)
        assertEquals(0, log.size())
        assertTrue(problems.toString(), problems.any { it.startsWith("Could not save an action") })
    }

    @Test fun unreadableLinesAreSkippedAndReportedOnce() {
        val file = File(tmp.root, "action_log.jsonl")
        val log = newLog(file)
        run(echo, ToolCall("echo", mapOf("text" to "good")), log)
        file.appendText("this is not json\n{\"id\":7}\n{\"tool\":\"echo\",\"id\":8,\"outcome\":\"ok\",\"msg\":\"half")
        assertEquals(1, log.all().size)
        assertEquals(1, log.all().size)
        assertEquals(1, problems.count { it.startsWith("Skipped") })
        assertTrue(problems.toString(), problems.single { it.startsWith("Skipped") }.contains("3 unreadable"))
    }

    @Test fun anEmptyOrMissingFileIsJustEmpty() {
        val log = newLog()
        assertTrue(log.all().isEmpty())
        assertTrue(log.recent().isEmpty())
        log.clear()
        assertTrue(log.all().isEmpty())
    }

    // ---- replays and text ----
    @Test fun aReplayIsSavedAsANewEntryThatPointsBack() {
        val log = newLog()
        run(echo, ToolCall("echo", mapOf("text" to "a")), log)
        run(echo, ToolCall("echo", mapOf("text" to "a")), log, replayOf = 1L)
        val all = log.all()
        assertEquals(2, all.size)
        assertEquals(1L, all[1].replayOf)
        assertNull(all[0].replayOf)
    }

    @Test fun theTextExportNamesEveryEntry() {
        val log = newLog()
        run(echo, ToolCall("echo", mapOf("text" to "hello")), log)
        run(echo, ToolCall("ecco"), log)
        val text = ActionText.all(log.all())
        assertTrue(text, text.contains("#1 "))
        assertTrue(text, text.contains("echo [ok]"))
        assertTrue(text, text.contains("[rejected]"))
        assertTrue(text, text.contains("steps: proposed -> rejected -> reported"))
    }

    @Test fun everyOutcomeHasADifferentLabelThatReadsBack() {
        val labels = Outcome.entries.map { it.label }
        assertEquals(labels.size, labels.toSet().size)
        for (o in Outcome.entries) assertEquals(o, Outcome.fromLabel(o.label))
        assertNull(Outcome.fromLabel("nonsense"))
    }
}
