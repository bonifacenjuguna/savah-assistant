package savah.assistant.tools

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Step 1.3: a high-risk tool can NEVER run without a clear "yes" to exactly that call.
 * Every refusing path is tested: no approver, "no", a crash while asking, no answer in time, the screen going away.
 */
class RiskGateTest {

    private class Counting(override val spec: ToolSpec) : Tool {
        var runs = 0
        var lastArgs: Map<String, Any?>? = null
        override suspend fun execute(args: Map<String, Any?>): ToolResult { runs++; lastArgs = args; return ToolResult.Success("ran") }
    }

    private fun spec(name: String, risk: RiskLevel) = ToolSpec(
        name, "Does $name", risk = risk, expect = "Something happens",
        args = listOf(ArgSpec("label", ArgType.STRING, "A label", required = false))
    )

    private fun registryOf(vararg t: Tool) = ToolRegistry().apply { t.forEach { register(it) } }
    private fun run(t: Tool, args: Map<String, Any?> = emptyMap(), approver: Approver? = null, timeout: Long = 60_000): RunReport = runBlocking {
        val registry = registryOf(t)
        if (approver == null) ToolRunner.run(registry, ToolCall(t.spec.name, args))
        else ToolRunner.run(registry, ToolCall(t.spec.name, args), approver, timeout)
    }

    // ---- every way of saying "no" leaves the tool unrun ----
    @Test fun noApproverMeansNo() {
        val t = Counting(spec("scary_tool", RiskLevel.HIGH))
        val r = run(t)
        assertTrue(r is RunReport.Declined)
        assertEquals(0, t.runs)
    }
    @Test fun theDefaultApproverRefuses() {
        assertFalse(runBlocking { Approver.DenyAll.approve(ConfirmationRequest("x", "d", emptyMap(), RiskLevel.HIGH, "e")) })
    }
    @Test fun aNoFromThePersonMeansNo() {
        val t = Counting(spec("scary_tool", RiskLevel.HIGH))
        val r = run(t, approver = Approver { false })
        assertTrue(r is RunReport.Declined)
        assertTrue(r.text(), r.text().contains("You declined"))
        assertEquals(0, t.runs)
    }
    @Test fun aCrashWhileAskingMeansNo() {
        val t = Counting(spec("scary_tool", RiskLevel.HIGH))
        val r = run(t, approver = Approver { error("dialog blew up") })
        assertTrue(r is RunReport.Declined)
        assertTrue(r.text(), r.text().contains("IllegalStateException"))
        assertEquals(0, t.runs)
    }
    @Test fun noAnswerInTimeMeansNo() {
        val t = Counting(spec("scary_tool", RiskLevel.HIGH))
        val r = run(t, approver = Approver { delay(10_000); true }, timeout = 150)
        assertTrue(r is RunReport.Declined)
        assertTrue(r.text(), r.text().contains("No answer within"))
        assertEquals(0, t.runs)
    }
    @Test fun aLateYesAfterTheTimeoutDoesNotRunItEither() {
        val t = Counting(spec("scary_tool", RiskLevel.HIGH))
        run(t, approver = Approver { delay(400); true }, timeout = 100)
        Thread.sleep(600)
        assertEquals(0, t.runs)
    }
    @Test fun theScreenGoingAwayStopsTheCallAndRunsNothing() {
        val t = Counting(spec("scary_tool", RiskLevel.HIGH))
        try {
            run(t, approver = Approver { throw CancellationException("screen closed") })
            fail("the cancellation must reach the caller")
        } catch (e: CancellationException) {
            // expected: the caller stops, nothing ran
        }
        assertEquals(0, t.runs)
    }

    // ---- the one way to "yes" ----
    @Test fun onlyAYesRunsTheToolAndItRunsOnce() {
        val t = Counting(spec("scary_tool", RiskLevel.HIGH))
        val r = run(t, mapOf("label" to "x"), Approver { true })
        assertTrue(r is RunReport.Done && r.ok)
        assertEquals(1, t.runs)
        assertEquals(mapOf<String, Any?>("label" to "x"), t.lastArgs)
    }
    @Test fun everyCallIsAskedAgain() {
        val t = Counting(spec("scary_tool", RiskLevel.HIGH))
        var asked = 0
        val ask = Approver { asked++; true }
        run(t, approver = ask); run(t, approver = ask)
        assertEquals(2, asked)
        assertEquals(2, t.runs)
    }
    @Test fun aYesForOneCallDoesNotCoverTheNext() {
        val t = Counting(spec("scary_tool", RiskLevel.HIGH))
        val answers = listOf(true, false).iterator()
        val ask = Approver { answers.next() }
        run(t, approver = ask)
        run(t, approver = ask)
        assertEquals(1, t.runs)
    }
    @Test fun theDialogGetsTheCheckedCallNotRawText() {
        val t = Counting(spec("scary_tool", RiskLevel.HIGH))
        var seen: ConfirmationRequest? = null
        run(t, mapOf("label" to "hello"), Approver { seen = it; false })
        assertNotNull(seen)
        val req = seen!!
        assertEquals("scary_tool", req.tool)
        assertEquals(mapOf<String, Any?>("label" to "hello"), req.args)
        assertEquals(RiskLevel.HIGH, req.risk)
        val text = req.lines().joinToString("\n")
        assertTrue(text, text.contains("scary_tool") && text.contains("label = hello") && text.contains("high risk") && text.contains("Something happens"))
    }

    // ---- the gate only guards what needs guarding ----
    @Test fun anInvalidHighRiskCallIsRejectedBeforeAnyoneIsAsked() {
        val t = Counting(spec("scary_tool", RiskLevel.HIGH))
        var asked = 0
        val r = run(t, mapOf("surprise" to 1), Approver { asked++; true })
        assertTrue(r is RunReport.Rejected)
        assertEquals(0, asked)
        assertEquals(0, t.runs)
    }
    @Test fun lowAndMediumToolsAreNotAsked() {
        for (risk in listOf(RiskLevel.LOW, RiskLevel.MEDIUM)) {
            val t = Counting(spec("tool_${risk.label}", risk))
            var asked = 0
            val r = run(t, approver = Approver { asked++; false })
            assertTrue(r.ok)
            assertEquals(0, asked)
            assertEquals(1, t.runs)
        }
    }
    @Test fun aToolThatFailsAfterApprovalIsANormalFailure() {
        val bad = object : Tool {
            override val spec = spec("flaky_tool", RiskLevel.HIGH)
            override suspend fun execute(args: Map<String, Any?>): ToolResult = error("broke")
        }
        val r = run(bad, approver = Approver { true })
        assertTrue(r is RunReport.Done && !r.ok)
    }

    // ---- the built-in tools ----
    @Test fun noBuiltInHighRiskToolRunsWithoutAYes() {
        val registry = ToolRegistry().apply { BuiltInTools.all(FakeLauncher()).forEach { register(it) } }
        val refusers = listOf(
            "no approver" to null,
            "no" to Approver { false },
            "crash" to Approver { error("x") },
            "silence" to Approver { delay(10_000); true }
        )
        val high = registry.specs().filter { it.risk == RiskLevel.HIGH }
        assertTrue("there should be a high-risk tool to guard", high.isNotEmpty())
        for (spec in high) for ((why, approver) in refusers) {
            val call = ToolCall(spec.name, spec.args.filter { it.required }.associate { it.name to if (it.type == ArgType.INTEGER) 1L else "x" })
            val r = runBlocking {
                if (approver == null) ToolRunner.run(registry, call) else ToolRunner.run(registry, call, approver, 100)
            }
            assertTrue("${spec.name} with $why must not run: ${r.text()}", r is RunReport.Declined)
        }
    }
    @Test fun theDangerousTestToolRunsOnlyAfterAYesAndStillDoesNothing() {
        val registry = ToolRegistry().apply { BuiltInTools.all(FakeLauncher()).forEach { register(it) } }
        val r = runBlocking { ToolRunner.run(registry, ToolCall("test_dangerous", mapOf("label" to "x")), Approver { true }) }
        assertTrue(r.text(), r is RunReport.Done && r.ok)
    }

    // ---- the decision on its own ----
    @Test fun theGateSaysWhoMayRun() {
        assertTrue(GateDecision.NotNeeded.mayRun)
        assertTrue(GateDecision.Approved.mayRun)
        assertFalse(GateDecision.Declined("no").mayRun)
    }
    @Test fun theLogLineSaysWhyNothingRan() {
        val t = Counting(spec("scary_tool", RiskLevel.HIGH))
        val r = run(t, approver = Approver { false })
        assertTrue(r.logLine(), r.logLine().startsWith("scary_tool not run:"))
    }
}
