package savah.assistant.tools

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Step 1.4: the executor retries what may be retried (and nothing else), never repeats a high-risk tool, checks the outcome
 * after a success, and writes the trace `proposed -> approved -> executed -> verified -> reported`.
 */
class ExecutorTest {

    /** Plays a script: each try runs the next step; the last step repeats. Counts tries and checks. */
    private class Scripted(
        override val spec: ToolSpec,
        private val steps: List<suspend () -> ToolResult>,
        private val check: suspend (ToolResult.Success) -> Verification = { Verification.NotChecked("no check") }
    ) : Tool {
        var runs = 0
        var checks = 0
        override suspend fun execute(args: Map<String, Any?>): ToolResult { val i = minOf(runs, steps.size - 1); runs++; return steps[i]() }
        override suspend fun verify(args: Map<String, Any?>, result: ToolResult.Success): Verification { checks++; return check(result) }
    }

    private fun spec(name: String = "demo_tool", risk: RiskLevel = RiskLevel.LOW, retries: Int = 0, timeout: Long = 5_000) =
        ToolSpec(name, "d", risk = risk, expect = "e", retries = retries, timeoutMs = timeout)

    private fun ok(msg: String = "ok"): suspend () -> ToolResult = { ToolResult.Success(msg) }
    private fun fail(reason: String = "no", retryable: Boolean = false): suspend () -> ToolResult = { ToolResult.Failure(reason, retryable) }
    private fun boom(): suspend () -> ToolResult = { error("kaboom") }
    private fun slow(): suspend () -> ToolResult = { delay(10_000); ToolResult.Success("late") }

    private fun go(t: Tool, approver: Approver = Approver.DenyAll, verifyTimeout: Long = 4_000): RunReport = runBlocking {
        val registry = ToolRegistry().apply { register(t) }
        ToolRunner.run(registry, ToolCall(t.spec.name), approver, 1_000, 0L, verifyTimeout)
    }

    // ---- the trace ----
    @Test fun aVerifiedRunHasTheFullTrace() {
        val t = Scripted(spec(), listOf(ok()), { Verification.Verified("seen") })
        val r = go(t) as RunReport.Done
        assertEquals("proposed -> approved -> executed -> verified -> reported", r.traceText())
        assertTrue(r.ok)
        assertTrue(r.text(), r.text().contains("Verified: seen"))
    }
    @Test fun aToolWithoutACheckSaysNotChecked() {
        val r = go(Scripted(spec(), listOf(ok()))) as RunReport.Done
        assertEquals("proposed -> approved -> executed -> not checked -> reported", r.traceText())
        assertTrue(r.ok)
    }
    @Test fun aRejectedCallHasAShortTrace() {
        val registry = ToolRegistry()
        val r = runBlocking { ToolRunner.run(registry, ToolCall("nope")) }
        assertEquals("proposed -> rejected -> reported", r.traceText())
    }
    @Test fun aDeclinedHighRiskCallHasAShortTrace() {
        val r = go(Scripted(spec(risk = RiskLevel.HIGH), listOf(ok())))
        assertEquals("proposed -> declined -> reported", r.traceText())
    }
    @Test fun anApprovedHighRiskCallSaysApproved() {
        val t = Scripted(spec(risk = RiskLevel.HIGH), listOf(ok()))
        val r = go(t, Approver { true })
        assertEquals("proposed -> approved -> executed -> not checked -> reported", r.traceText())
        assertTrue(r.trace.first { it.stage == Stage.APPROVED }.detail.contains("you confirmed"))
    }

    // ---- retries ----
    @Test fun aRetryableFailureIsRetriedUntilItWorks() {
        val t = Scripted(spec(retries = 2), listOf(fail("flaky", true), fail("flaky", true), ok("fine")))
        val r = go(t) as RunReport.Done
        assertEquals(3, t.runs)
        assertEquals(3, r.attempts)
        assertTrue(r.ok)
        assertEquals("proposed -> approved -> failed -> retried -> failed -> retried -> executed -> not checked -> reported", r.traceText())
        assertTrue(r.text(), r.text().contains("after 3 attempts"))
    }
    @Test fun retriesStopAtTheLimitAndTheFailureIsReported() {
        val t = Scripted(spec(retries = 1), listOf(fail("flaky", true)))
        val r = go(t) as RunReport.Done
        assertEquals(2, t.runs)
        assertFalse(r.ok)
        assertEquals("proposed -> approved -> failed -> retried -> failed -> reported", r.traceText())
        assertTrue(r.logLine(), r.logLine().contains("after 2 attempts") && r.logLine().endsWith("flaky"))
    }
    @Test fun aPlainFailureIsNotRetried() {
        val t = Scripted(spec(retries = 3), listOf(fail("no such app", false)))
        val r = go(t) as RunReport.Done
        assertEquals(1, t.runs)
        assertEquals("proposed -> approved -> failed -> reported", r.traceText())
    }
    @Test fun aCrashIsNotRetried() {
        val t = Scripted(spec(retries = 3), listOf(boom()))
        val r = go(t) as RunReport.Done
        assertEquals(1, t.runs)
        assertTrue(r.text(), r.text().contains("kaboom"))
    }
    @Test fun aTimeoutIsRetried() {
        val t = Scripted(spec(retries = 1, timeout = 150), listOf(slow(), ok("quick")))
        val r = go(t) as RunReport.Done
        assertEquals(2, t.runs)
        assertTrue(r.text(), r.ok)
        assertTrue(r.trace.any { it.stage == Stage.FAILED && it.detail.contains("Took longer than 150 ms") })
    }
    @Test fun neverMoreTriesThanTheSpecAllows() {
        for (retries in 0..3) {
            val t = Scripted(spec(retries = retries), listOf(fail("x", true)))
            val r = go(t) as RunReport.Done
            assertEquals(1 + retries, t.runs)
            assertEquals(1 + retries, r.attempts)
        }
    }
    @Test fun aHighRiskToolIsNeverRetriedEvenAfterAYes() {
        val t = Scripted(spec(risk = RiskLevel.HIGH, retries = 3), listOf(fail("flaky", true), ok()))
        val r = go(t, Approver { true }) as RunReport.Done
        assertEquals(1, t.runs)
        assertFalse(r.ok)
        assertFalse(r.trace.any { it.stage == Stage.RETRIED })
    }
    @Test fun aHighRiskToolIsNotAskedAgainEitherSoItCannotRunTwice() {
        val t = Scripted(spec(risk = RiskLevel.HIGH, retries = 3), listOf(ok()))
        var asked = 0
        go(t, Approver { asked++; true })
        assertEquals(1, asked)
        assertEquals(1, t.runs)
    }

    // ---- verification ----
    @Test fun aFailedCheckMakesTheReportAFailureAndIsNotRetried() {
        val t = Scripted(spec(retries = 3), listOf(ok("did it")), { Verification.NotVerified("not there") })
        val r = go(t) as RunReport.Done
        assertEquals(1, t.runs)
        assertFalse(r.ok)
        assertEquals("proposed -> approved -> executed -> not verified -> reported", r.traceText())
        assertTrue(r.text(), r.text().contains("NOT verified: not there"))
        assertTrue(r.logLine(), r.logLine().startsWith("demo_tool ran but was not verified"))
    }
    @Test fun aCheckThatCrashesIsNotCheckedAndDoesNotFailTheRun() {
        val t = Scripted(spec(), listOf(ok()), { error("probe broke") })
        val r = go(t) as RunReport.Done
        assertTrue(r.ok)
        assertEquals("proposed -> approved -> executed -> not checked -> reported", r.traceText())
    }
    @Test fun aCheckThatNeverAnswersIsNotVerified() {
        val t = Scripted(spec(), listOf(ok()), { delay(10_000); Verification.Verified("late") })
        val r = go(t, verifyTimeout = 120) as RunReport.Done
        assertFalse(r.ok)
        assertTrue(r.text(), r.text().contains("did not finish within 120 ms"))
    }
    @Test fun theCheckIsOnlyAskedAfterASuccess() {
        val t = Scripted(spec(), listOf(fail("no")), { Verification.Verified("x") })
        go(t)
        assertEquals(0, t.checks)
    }
    @Test fun theCheckGetsTheResultOfTheTry() {
        var seen = ""
        val t = Scripted(spec(), listOf(ok("hello")), { seen = it.message; Verification.NotChecked() })
        go(t)
        assertEquals("hello", seen)
    }

    // ---- open_app and test_flaky ----
    private fun registry(launcher: FakeLauncher, flaky: BuiltInTools.TestFlaky = BuiltInTools.TestFlaky()) =
        ToolRegistry().apply { listOf<Tool>(OpenAppTool(launcher, 10, 60), flaky).forEach { register(it) } }

    @Test fun openAppIsVerifiedWhenTheAppComesToTheFront() {
        val l = FakeLauncher().apply { foreground = "com.android.chrome" }
        val r = runBlocking { ToolRunner.run(registry(l), ToolCall("open_app", mapOf("name" to "Chrome"))) } as RunReport.Done
        assertTrue(r.text(), r.verification is Verification.Verified)
        assertEquals("proposed -> approved -> executed -> verified -> reported", r.traceText())
    }
    @Test fun openAppIsNotVerifiedWhenAnotherAppStaysInFront() {
        val l = FakeLauncher().apply { foreground = "com.android.settings" }
        val r = runBlocking { ToolRunner.run(registry(l), ToolCall("open_app", mapOf("name" to "Chrome"))) } as RunReport.Done
        assertFalse(r.ok)
        assertTrue(r.text(), r.text().contains("com.android.settings is in front"))
    }
    @Test fun openAppIsNotCheckedWhenSavahCannotSeeTheFrontApp() {
        val l = FakeLauncher().apply { foreground = null }
        val r = runBlocking { ToolRunner.run(registry(l), ToolCall("open_app", mapOf("name" to "Chrome"))) } as RunReport.Done
        assertTrue(r.ok)
        assertTrue(r.verification.message, r.verification is Verification.NotChecked && r.verification.message.contains("Accessibility"))
    }
    @Test fun openAppSeesAnAppThatArrivesLate() {
        val l = object : AppLauncher {
            var polls = 0
            override fun installedApps() = FakeLauncher.DEFAULT_APPS
            override fun launch(packageName: String) = LaunchOutcome.Started
            override fun foregroundPackage(): String = if (++polls >= 3) "com.android.chrome" else "savah.assistant"
        }
        val reg = ToolRegistry().apply { register(OpenAppTool(l, 10, 500)) }
        val r = runBlocking { ToolRunner.run(reg, ToolCall("open_app", mapOf("name" to "Chrome"))) } as RunReport.Done
        assertTrue(r.text(), r.verification is Verification.Verified)
    }
    @Test fun aFailedOpenAppIsNotVerified() {
        val l = FakeLauncher().apply { foreground = "com.android.chrome" }
        val r = runBlocking { ToolRunner.run(registry(l), ToolCall("open_app", mapOf("name" to "chrmoe"))) } as RunReport.Done
        assertFalse(r.ok)
        assertEquals("proposed -> approved -> failed -> reported", r.traceText())
    }
    @Test fun testFlakyWorksAfterTwoPlannedFailures() {
        val r = runBlocking { ToolRunner.run(registry(FakeLauncher()), ToolCall("test_flaky", mapOf("fail_first" to 2)), retryDelayMs = 0) } as RunReport.Done
        assertTrue(r.text(), r.ok)
        assertEquals(3, r.attempts)
        assertEquals("proposed -> approved -> failed -> retried -> failed -> retried -> executed -> not checked -> reported", r.traceText())
    }
    @Test fun testFlakyGivesUpWhenItFailsMoreOftenThanTheRetriesAllow() {
        val r = runBlocking { ToolRunner.run(registry(FakeLauncher()), ToolCall("test_flaky", mapOf("fail_first" to 5)), retryDelayMs = 0) } as RunReport.Done
        assertFalse(r.ok)
        assertEquals(3, r.attempts)
        assertEquals("proposed -> approved -> failed -> retried -> failed -> retried -> failed -> reported", r.traceText())
        assertTrue(r.text(), r.text().contains("Planned failure 3 of 5"))
    }
    @Test fun testFlakyWithZeroFailuresWorksAtOnce() {
        val r = runBlocking { ToolRunner.run(registry(FakeLauncher()), ToolCall("test_flaky", mapOf("fail_first" to 0)), retryDelayMs = 0) } as RunReport.Done
        assertEquals(1, r.attempts)
    }
    @Test fun testFlakyStartsAgainAfterAPause() {
        val flaky = BuiltInTools.TestFlaky()
        var now = 0L
        flaky.clock = { now }
        val reg = registry(FakeLauncher(), flaky)
        val first = runBlocking { ToolRunner.run(reg, ToolCall("test_flaky", mapOf("fail_first" to 5)), retryDelayMs = 0) } as RunReport.Done
        assertFalse(first.ok)
        now += 10_000
        val second = runBlocking { ToolRunner.run(reg, ToolCall("test_flaky", mapOf("fail_first" to 1)), retryDelayMs = 0) } as RunReport.Done
        assertTrue(second.text(), second.ok)
        assertEquals(2, second.attempts)
    }

    // ---- the log ----
    @Test fun theDetailedTraceNamesEachStep() {
        val t = Scripted(spec(retries = 1), listOf(fail("flaky", true), ok()))
        val r = go(t)
        val text = r.trace.detailed()
        assertTrue(text, text.contains("failed: try 1: flaky") && text.contains("retried: try 2 of 2") && text.contains("proposed: demo_tool"))
    }
}
