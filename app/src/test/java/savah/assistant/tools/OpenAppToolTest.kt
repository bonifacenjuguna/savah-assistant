package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Step 1.2: the open_app tool and the runner that the debug box uses. */
class OpenAppToolTest {

    private fun runOpen(launcher: FakeLauncher, name: String): RunReport {
        val registry = ToolRegistry().apply { BuiltInTools.all(launcher).forEach { register(it) } }
        return runBlocking { ToolRunner.run(registry, ToolCall("open_app", mapOf("name" to name))) }
    }
    private fun failure(r: RunReport) = ((r as RunReport.Done).result as ToolResult.Failure).reason

    @Test fun opensTheAppAndSaysWhich() {
        val l = FakeLauncher()
        val r = runOpen(l, "chrome") as RunReport.Done
        assertTrue(r.ok)
        assertEquals(listOf("com.android.chrome"), l.launched)
        val ok = r.result as ToolResult.Success
        assertEquals("Opened Chrome (com.android.chrome)", ok.message)
        assertEquals("com.android.chrome", ok.data["package"])
    }
    @Test fun unknownAppIsAClearFailureAndNothingOpens() {
        val l = FakeLauncher()
        val r = runOpen(l, "chrmoe")
        assertFalse(r.ok)
        assertTrue(failure(r), failure(r).contains("No installed app matches 'chrmoe'") && failure(r).contains("Did you mean: Chrome"))
        assertTrue(l.launched.isEmpty())
    }
    @Test fun ambiguousNameOpensNothingAndListsPackages() {
        val l = FakeLauncher()
        val r = runOpen(l, "Files")
        assertFalse(r.ok)
        assertTrue(failure(r).contains("com.android.documentsui"))
        assertTrue(l.launched.isEmpty())
    }
    @Test fun anAppWithoutAScreenIsAFailureNotACrash() {
        val r = runOpen(FakeLauncher(outcome = LaunchOutcome.NoLaunchScreen), "chrome")
        assertTrue(failure(r), failure(r).contains("no screen"))
    }
    @Test fun androidRefusingIsAFailureNotACrash() {
        val r = runOpen(FakeLauncher(outcome = LaunchOutcome.Blocked("background start")), "chrome")
        assertTrue(failure(r), failure(r).contains("would not let Savah open Chrome") && failure(r).contains("background start"))
    }
    @Test fun aPackageNameOpensItsApp() {
        val l = FakeLauncher()
        assertTrue(runOpen(l, "com.android.settings").ok)
        assertEquals(listOf("com.android.settings"), l.launched)
    }
    @Test fun badArgumentsNeverReachTheLauncher() {
        val l = FakeLauncher()
        val registry = ToolRegistry().apply { BuiltInTools.all(l).forEach { register(it) } }
        for (call in listOf(ToolCall("open_app"), ToolCall("open_app", mapOf("name" to 5)), ToolCall("open_app", mapOf("name" to " ")),
            ToolCall("open_app", mapOf("name" to "x".repeat(101))), ToolCall("open_app", mapOf("name" to "chrome", "extra" to 1)))) {
            assertTrue(call.toString(), runBlocking { ToolRunner.run(registry, call) } is RunReport.Rejected)
        }
        assertTrue(l.launched.isEmpty())
    }
    @Test fun itIsLowRiskWithAShortTimeout() {
        val spec = OpenAppTool(FakeLauncher()).spec
        assertEquals(RiskLevel.LOW, spec.risk); assertTrue(spec.timeoutMs <= 10_000)
    }

    // ---- the runner ----
    private class Counting(override val spec: ToolSpec, private val body: suspend () -> ToolResult) : Tool {
        var runs = 0
        override suspend fun execute(args: Map<String, Any?>): ToolResult { runs++; return body() }
    }
    private fun registryOf(vararg t: Tool) = ToolRegistry().apply { t.forEach { register(it) } }
    private fun spec(name: String, risk: RiskLevel, timeout: Long = 5_000) = ToolSpec(name, "d", risk = risk, expect = "e", timeoutMs = timeout)

    @Test fun aHighRiskToolIsNeverRunWhenNobodyIsAsking() {
        // No approver passed: the default is "no". (The full gate tests are in RiskGateTest.)
        val t = Counting(spec("scary_tool", RiskLevel.HIGH)) { ToolResult.Success("ran") }
        val r = runBlocking { ToolRunner.run(registryOf(t), ToolCall("scary_tool")) }
        assertTrue(r is RunReport.Declined)
        assertEquals(0, t.runs)
        assertTrue(r.text().contains("high risk"))
    }
    @Test fun theBuiltInDangerousTestToolIsNotRunEither() {
        val registry = ToolRegistry().apply { BuiltInTools.all(FakeLauncher()).forEach { register(it) } }
        val r = runBlocking { ToolRunner.run(registry, ToolCall("test_dangerous", mapOf("label" to "x"))) }
        assertTrue(r is RunReport.Declined)
    }
    @Test fun mediumAndLowToolsRun() {
        val m = Counting(spec("mid_tool", RiskLevel.MEDIUM)) { ToolResult.Success("ok") }
        assertTrue(runBlocking { ToolRunner.run(registryOf(m), ToolCall("mid_tool")) }.ok)
        assertEquals(1, m.runs)
    }
    @Test fun unknownToolIsRejected() {
        assertTrue(runBlocking { ToolRunner.run(registryOf(), ToolCall("nope")) } is RunReport.Rejected)
    }
    @Test fun aToolThatThrowsBecomesAFailure() {
        val t = Counting(spec("boom_tool", RiskLevel.LOW)) { error("kaboom") }
        val r = runBlocking { ToolRunner.run(registryOf(t), ToolCall("boom_tool")) } as RunReport.Done
        assertFalse(r.ok)
        assertTrue(r.text(), r.text().contains("IllegalStateException") && r.text().contains("kaboom"))
    }
    @Test fun aToolThatHangsIsStopped() {
        val t = Counting(spec("slow_tool", RiskLevel.LOW, timeout = 150)) { kotlinx.coroutines.delay(10_000); ToolResult.Success("late") }
        val r = runBlocking { ToolRunner.run(registryOf(t), ToolCall("slow_tool")) } as RunReport.Done
        assertFalse(r.ok)
        assertTrue(r.text(), r.text().contains("Took longer than 150 ms"))
    }
    @Test fun theTimeIsMeasuredFromTheClockItIsGiven() {
        val t = Counting(spec("tick_tool", RiskLevel.LOW)) { ToolResult.Success("ok") }
        val times = listOf(1_000_000_000L, 1_042_000_000L).iterator()
        val r = runBlocking { ToolRunner.run(registryOf(t), ToolCall("tick_tool")) { times.next() } } as RunReport.Done
        assertEquals(42L, r.millis)
        assertEquals("ok (42 ms)", r.text())
    }
    @Test fun theLogLineSaysWhatHappened() {
        val t = Counting(spec("log_tool", RiskLevel.LOW)) { ToolResult.Failure("nope") }
        val r = runBlocking { ToolRunner.run(registryOf(t), ToolCall("log_tool")) }
        assertTrue(r.logLine(), r.logLine().startsWith("log_tool failed in") && r.logLine().endsWith("nope"))
    }
}
