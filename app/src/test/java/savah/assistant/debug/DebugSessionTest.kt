package savah.assistant.debug

import savah.assistant.core.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class DebugSessionTest {
    private fun flow3() = FlowBuilder().action("a", ActionType.WAIT, "100").action("b", ActionType.WAIT, "100").action("c", ActionType.WAIT, "100").workflow()
    private val noStart = DebugConfig(startPaused = false)

    /** Lets the run finish by continuing at every stop (stepping after a skip or retry stops again by design). */
    private suspend fun DebugSession.runOut(): DebugState {
        while (true) {
            val st = state.value
            if (st.phase == Phase.ENDED) return st
            if (st.phase == Phase.PAUSED) resume()
            kotlinx.coroutines.delay(2)
        }
    }

    @Test fun `it starts paused before the first step and continue runs to the end`() = blockingTest {
        val (s, job) = startSim(flow3())
        val p = s.awaitPaused()
        assertEquals(PauseReason.START, p.reason); assertEquals("a", p.nodeId)
        s.resume()
        val end = s.awaitEnded()
        assertTrue(end.end!!.ok); assertEquals(3, end.end!!.nodesRun)
        job.join()
    }

    @Test fun `step over stops at each node in turn`() = blockingTest {
        val (s, _) = startSim(flow3())
        assertEquals("a", s.awaitPaused().nodeId); s.stepOver()
        assertEquals("b", s.state.first { it.phase == Phase.PAUSED && it.pause?.nodeId == "b" }.pause!!.nodeId)
        s.stepOver()
        assertEquals("c", s.state.first { it.phase == Phase.PAUSED && it.pause?.nodeId == "c" }.pause!!.nodeId)
        s.resume(); assertTrue(s.awaitEnded().end!!.ok)
    }

    @Test fun `a breakpoint stops a run that is otherwise going straight through`() = blockingTest {
        val (s, _) = startSim(flow3(), bps = BreakpointSet().toggle("b"), config = noStart)
        val p = s.awaitPaused()
        assertEquals(PauseReason.BREAKPOINT, p.reason); assertEquals("b", p.nodeId)
        assertEquals(FlowInterpreter.OK, s.state.value.nodeStates["a"])
        s.resume(); assertTrue(s.awaitEnded().end!!.ok)
    }

    @Test fun `a conditional breakpoint stops only when its expression is true`() = blockingTest {
        val w = FlowBuilder().action("s", ActionType.SET_VAR, "n=1").action("u", ActionType.SET_VAR, "n={n}+4").action("x", ActionType.WAIT, "10").workflow()
        val never = BreakpointSet(listOf(Breakpoint("x", condition = "n > 9")))
        val (s1, _) = startSim(w, bps = never, config = noStart); assertTrue(s1.awaitEnded().end!!.ok)
        val hit = BreakpointSet(listOf(Breakpoint("x", condition = "n > 3")))
        val (s2, _) = startSim(w, bps = hit, config = noStart)
        val p = s2.awaitPaused(); assertTrue(p.detail.contains("n > 3"))
        s2.resume(); s2.awaitEnded()
    }

    @Test fun `a log point writes to the trace and never stops`() = blockingTest {
        val w = FlowBuilder().action("s", ActionType.SET_VAR, "n=7").action("x", ActionType.WAIT, "10").workflow()
        val (s, _) = startSim(w, bps = BreakpointSet(listOf(Breakpoint("x", logMessage = "n is {n}"))), config = noStart)
        s.awaitEnded()
        assertTrue(s.trace.value.any { it.kind == TraceKind.LOGPOINT && it.title == "n is 7" })
    }

    @Test fun `every Nth hit and one-shot breakpoints`() = blockingTest {
        val w = flow3()
        val (s, _) = startSim(w, bps = BreakpointSet(listOf(Breakpoint("b", once = true))), config = noStart)
        s.awaitPaused(); s.resume(); assertTrue(s.awaitEnded().end!!.ok)
        val (s2, _) = startSim(w, bps = BreakpointSet(listOf(Breakpoint("b", everyNth = 2))), config = noStart)
        assertTrue("first visit is not the 2nd", s2.awaitEnded().end!!.ok)
    }

    @Test fun `skipping a step runs the next one and later failures mention it`() = blockingTest {
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "x=1").action("b", ActionType.CLICK, "Go", wait = 300).workflow()
        val (s, _) = startSim(w, Scenario.EMPTY)
        s.awaitPaused(); s.skipNode()
        s.state.first { it.phase == Phase.PAUSED && it.pause?.nodeId == "b" }
        assertNull("x was never set because the step was skipped", s.state.value.variables.firstOrNull { it.name == "x" })
        s.resume()
        val fp = s.state.first { it.phase == Phase.PAUSED && it.pause?.reason == PauseReason.FAILURE }.pause!!
        assertEquals(PauseReason.FAILURE, fp.reason)
        assertTrue(fp.failure!!.causes.any { it.contains("skipped") })
        s.abort(); assertTrue(s.awaitEnded().end!!.stoppedByYou)
    }

    @Test fun `forcing a condition takes the other branch`() = blockingTest {
        val w = FlowBuilder().cond("c", ConditionType.ELEMENT_EXISTS, "X").action("y", ActionType.NOTIFY, "yes", after = "c", port = 0)
            .action("n", ActionType.NOTIFY, "no", after = "c", port = 1).workflow()
        val (s, _) = startSim(w, Scenario.HAPPY, bps = BreakpointSet(listOf(Breakpoint("c"))), config = noStart)
        val p = s.awaitPaused(); assertTrue(p.canForce); assertNull("a simulated screen cannot preview an element check", p.preview)
        s.forceBranch(false)
        val end = s.runOut()
        assertTrue(s.trace.value.any { it.kind == TraceKind.CONDITION && it.detail.contains("forced") })
        assertTrue(end.end!!.ok)
    }

    @Test fun `a failing step pauses so it can be retried after the screen is fixed`() = blockingTest {
        val dev = FakeDevice()
        val w = FlowBuilder().action("a", ActionType.CLICK, "Go", wait = 300).workflow()
        val t = VirtualTiming()
        val sess = DebugSession(w, w.graph!!, DebugMode.DEVICE, t, noStart)
        DebugRunner.start(this, sess, dev)
        val p = sess.awaitPaused()
        assertEquals(PauseReason.FAILURE, p.reason); assertEquals(FailureKind.ELEMENT_NOT_FOUND, p.failure!!.kind)
        dev.present += "Go"
        sess.retry()
        val end = sess.awaitEnded()
        assertTrue(end.end!!.ok); assertEquals(listOf("Go"), dev.clicks)
    }

    @Test fun `a failed step can be skipped and the flow carries on`() = blockingTest {
        val w = FlowBuilder().action("a", ActionType.CLICK, "Nope", wait = 300).action("b", ActionType.WAIT, "10").workflow()
        val (s, _) = startSim(w, Scenario.EMPTY, config = noStart)
        s.awaitPaused(); s.skipFailedStep()
        assertTrue(s.runOut().end!!.ok)
    }

    @Test fun `failure stops can be switched off`() = blockingTest {
        val w = FlowBuilder().action("a", ActionType.CLICK, "Nope", wait = 300).workflow()
        val (s, _) = startSim(w, Scenario.EMPTY, bps = BreakpointSet(onFailure = false), config = noStart)
        val end = s.awaitEnded().end!!
        assertFalse(end.ok); assertEquals(FailureKind.ELEMENT_NOT_FOUND, end.failure!!.kind)
    }

    @Test fun `editing a variable while stopped changes what runs next`() = blockingTest {
        val w = FlowBuilder().action("s", ActionType.SET_VAR, "n=1").cond("c", ConditionType.VAR_GREATER, "n=5")
            .action("big", ActionType.NOTIFY, "big", after = "c", port = 0).action("small", ActionType.NOTIFY, "small", after = "c", port = 1).workflow()
        val (s, _) = startSim(w, bps = BreakpointSet(listOf(Breakpoint("c"))), config = noStart)
        s.awaitPaused(); s.setVariable("n", "10")
        s.state.first { st -> st.variables.any { it.name == "n" && it.value == "10" && it.origin == VarOrigin.EDITED } }
        s.resume(); s.awaitEnded()
        assertTrue(s.trace.value.any { it.title.contains("big") })
    }

    @Test fun `run to a step skips the stops in between`() = blockingTest {
        val (s, _) = startSim(flow3())
        s.awaitPaused(); s.runTo("c")
        assertEquals("c", s.state.first { it.phase == Phase.PAUSED && it.pause?.nodeId == "c" }.pause!!.nodeId)
        s.resume(); s.awaitEnded()
    }

    @Test fun `commands sent while the run is not stopped are ignored`() = blockingTest {
        val (s, _) = startSim(flow3(), config = noStart)
        s.resume(); s.skipNode(); s.forceBranch(true)
        assertTrue(s.awaitEnded().end!!.ok)
    }

    @Test fun `a stopped session ends itself when left alone`() = blockingTest {
        val (s, _) = startSim(flow3(), config = DebugConfig(idleAbortMs = 80))
        s.awaitPaused()
        val end = s.awaitEnded().end!!
        assertFalse(end.ok); assertTrue(end.detail.contains("without activity"))
    }

    @Test fun `time spent stopped does not count against the timeout`() = blockingTest {
        val w = FlowBuilder().action("a", ActionType.WAIT, "1000").action("b", ActionType.WAIT, "1000").workflow(timeoutMs = 3_000)
        val (s, _) = startSim(w, config = noStart, bps = BreakpointSet(listOf(Breakpoint("b"))))
        s.awaitPaused()
        kotlinx.coroutines.delay(120)   // real time passes while stopped
        s.resume()
        assertTrue(s.awaitEnded().end!!.ok)
    }

    @Test fun `the timeout still applies to time actually spent running`() = blockingTest {
        val w = FlowBuilder().action("a", ActionType.WAIT, "40000").workflow(timeoutMs = 5_000)
        val (s, _) = startSim(w, config = noStart)
        val e = s.awaitEnded().end!!
        assertFalse(e.ok); assertEquals(FailureKind.TIMEOUT, e.failure!!.kind)
    }

    @Test fun `watch expressions follow the variables and flag changes`() = blockingTest {
        val w = FlowBuilder().action("s", ActionType.SET_VAR, "n=1").action("u", ActionType.SET_VAR, "n={n}+1").action("x", ActionType.WAIT, "10").workflow()
        val (s, _) = startSim(w, watches = listOf("n", "n > 1"))
        s.awaitPaused(); s.stepOver()
        s.state.first { it.phase == Phase.PAUSED && it.pause?.nodeId == "u" }
        s.stepOver()
        val st = s.state.first { it.phase == Phase.PAUSED && it.pause?.nodeId == "x" }
        assertEquals("2", st.watches[0].value.text); assertTrue(st.watches[0].changed)
        assertEquals(true, st.watches[1].value.bool)
        s.resume(); s.awaitEnded()
    }

    @Test fun `a watchpoint stops after the variable changes`() = blockingTest {
        val w = FlowBuilder().action("s", ActionType.SET_VAR, "n=1").action("x", ActionType.WAIT, "10").workflow()
        val (s, _) = startSim(w, bps = BreakpointSet(onVarChange = setOf("n")), config = noStart)
        val p = s.awaitPaused(); assertEquals(PauseReason.WATCHPOINT, p.reason); assertEquals("x", p.nodeId)
        s.resume(); s.awaitEnded()
    }

    @Test fun `a risky tap on the device stops with a warning, and observe mode does not`() = blockingTest {
        val dev = FakeDevice().also { it.present += "Pay now" }
        val w = FlowBuilder().action("a", ActionType.CLICK, "Pay now").workflow()
        val sess = DebugSession(w, w.graph!!, DebugMode.DEVICE, VirtualTiming(), noStart)
        DebugRunner.start(this, sess, dev)
        val p = sess.awaitPaused()
        assertEquals(PauseReason.SAFEGUARD, p.reason); assertTrue(p.warning!!.contains("pay"))
        assertTrue("nothing was tapped yet", dev.clicks.isEmpty())
        sess.skipNode(); assertTrue(sess.awaitEnded().end!!.ok); assertTrue(dev.clicks.isEmpty())

        val (obs, _) = startSim(w, mode = DebugMode.OBSERVE, config = noStart)
        assertTrue(obs.awaitEnded().end!!.ok)
    }

    @Test fun `continuing with another app in front asks once`() = blockingTest {
        val dev = FakeDevice().also { it.present += "Go"; it.front = "com.other" }
        val w = FlowBuilder().action("a", ActionType.CLICK, "Go").workflow()
        val sess = DebugSession(w, w.graph!!, DebugMode.DEVICE, VirtualTiming(), DebugConfig())
        DebugRunner.start(this, sess, dev)
        sess.awaitPaused(); sess.resume()
        val warned = sess.state.first { it.pause?.warning?.contains("not in front") == true }
        assertEquals(PauseReason.START, warned.pause!!.reason)
        dev.front = "com.example.app"
        sess.resume(); assertTrue(sess.awaitEnded().end!!.ok); assertEquals(listOf("Go"), dev.clicks)
    }

    @Test fun `a run that is stopped from outside ends cleanly and keeps its trace`() = blockingTest {
        val (s, job) = startSim(flow3(), config = noStart, bps = BreakpointSet(listOf(Breakpoint("b"))))
        s.awaitPaused(); s.abort()
        val e = s.awaitEnded().end!!
        assertTrue(e.stoppedByYou); assertNull(e.failure); job.join()
        assertTrue(s.trace.value.any { it.kind == TraceKind.END })
    }

    @Test fun `automatic runs never stop`() = blockingTest {
        val (s, _) = startSim(flow3(), bps = BreakpointSet(listOf(Breakpoint("b"))), config = DebugConfig(interactive = false))
        assertTrue(s.awaitEnded().end!!.ok)
    }

    @Test fun `only one session is active at a time`() = blockingTest {
        val (s, _) = startSim(flow3())
        s.awaitPaused()
        assertTrue(DebugHub.begin(s)); val second = startSim(flow3()).first; assertFalse(DebugHub.begin(second)); second.abort()
        s.abort(); s.awaitEnded(); DebugHub.clear(); assertNull(DebugHub.session.value)
    }

    @Test fun `values from the screen never reach the trace or the export`() = blockingTest {
        val dev = FakeDevice().also { it.texts["Total"] = ElementRead.Text("SECRET-9876") }
        val w = FlowBuilder().action("a", ActionType.READ_TEXT, "price=Total").action("b", ActionType.SET_VAR, "note=hi").workflow()
        val sess = DebugSession(w, w.graph!!, DebugMode.OBSERVE, VirtualTiming(), noStart)
        DebugRunner.start(this, sess, ObserveDevice(dev))
        val end = sess.awaitEnded()
        val text = DebugExport.trace(end, sess.trace.value, anonymise = false)
        assertFalse(text.contains("SECRET-9876")); assertFalse(sess.trace.value.any { it.title.contains("SECRET") || it.detail.contains("SECRET") })
        assertTrue(text.contains("{price} read from the screen"))
        assertTrue("the footer says values are not exported", text.contains("values are never exported"))
    }
}
