package savah.assistant.debug

import savah.assistant.core.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class ReplayAndPathsTest {
    private fun flow() = FlowBuilder().action("open", ActionType.LAUNCH_APP, "com.example.app")
        .cond("c", ConditionType.ELEMENT_EXISTS, "Banner")
        .action("dismiss", ActionType.CLICK, "Close", after = "c", port = 0)
        .action("go", ActionType.CLICK, "Go", after = "c", port = 1, wait = 500).edge("dismiss", 0, "go").workflow()

    private fun record(vararg s: Pair<String, Int>, ok: Boolean = false) =
        RunRecord(5L, "Test flow", ok, "x", "f1", s.map { StepResult(it.first, it.second, 10) })

    @Test fun `a past run is rebuilt from the run history, even one that started by itself`() {
        val r = record("Launch app: com.example.app" to 1, "If Element exists → yes" to 1, "Click element: Close" to 1, "Click element: Go" to 2)
        val c = ReplayContext.fromRunRecord(r, flow())!!
        assertEquals(listOf("open", "c", "dismiss", "go"), c.visits.map { it.nodeId })
        assertEquals(true, c.visits[1].yes); assertNull(c.divergedAt); assertFalse(c.exact)
    }
    @Test fun `a changed flow is reported as diverged and a refused run has nothing to replay`() {
        val r = record("Launch app: com.example.app" to 1, "Click element: Something else" to 1)
        assertEquals(1, ReplayContext.fromRunRecord(r, flow())!!.divergedAt)
        assertNull(ReplayContext.fromRunRecord(record(), flow()))
    }

    @Test fun `replaying a recorded failure reproduces it in simulation without touching the phone`() = blockingTest {
        val w = flow()
        val r = record("Launch app: com.example.app" to 1, "If Element exists → no" to 1, "Click element: Go" to 2)
        val ctx = ReplayContext.fromRunRecord(r, w)!!
        // the happy pretend screen would succeed; the recording says the click failed, so the replay must too
        val (s, _) = startSim(w, Scenario.HAPPY, bps = BreakpointSet(onFailure = false), config = DebugConfig(startPaused = false), replay = ctx)
        val end = s.awaitEnded().end!!
        assertFalse(end.ok); assertTrue(s.state.value.replaying)
        assertEquals(listOf("open", "c", "go"), s.trace.value.filter { it.kind == TraceKind.NODE || it.kind == TraceKind.CONDITION }.mapNotNull { it.nodeId })
    }

    @Test fun `a debugged device run is recorded and can be replayed`() = blockingTest {
        val dev = FakeDevice().also { it.present += setOf("Go") }
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "n=2").action("b", ActionType.CLICK, "Go").workflow()
        val sess = DebugSession(w, w.graph!!, DebugMode.DEVICE, VirtualTiming(), DebugConfig(startPaused = false))
        var rec: ReplayContext? = null
        sess.onEnded = { rec = it }
        DebugRunner.start(this, sess, dev); sess.awaitEnded()
        val c = rec!!
        assertEquals(listOf("a", "b"), c.visits.map { it.nodeId }); assertEquals("2", c.variablesAfter(0)["n"]); assertTrue(c.matches(w.graph!!))
        val (s2, _) = startSim(w, Scenario.EMPTY, config = DebugConfig(startPaused = false), replay = c)
        assertTrue("the recording says the click worked", s2.awaitEnded().end!!.ok)
    }

    @Test fun `simulation never produces a recording`() = blockingTest {
        var called = false; var rec: ReplayContext? = null
        val (s, _) = startSim(FlowBuilder().action("a", ActionType.WAIT, "5").workflow(), config = DebugConfig(startPaused = false))
        s.onEnded = { called = true; rec = it }
        s.awaitEnded(); Thread.sleep(50)
        assertNull(rec)
    }

    @Test fun `explore lists every path, the slowest and what each failure would do`() {
        val w = flow()
        val r = PathExplorer.explore(w, w.graph!!)
        assertEquals(2, r.paths.size); assertEquals(2L, r.totalPaths)
        assertTrue(r.failureEffects.any { it.title.contains("Close") && it.fatal })
        assertEquals(setOf(true, false), r.paths.map { it.choices["c"] }.toSet())
        assertTrue(r.paths.all { it.simulated != null })
        assertTrue(r.unreachable.isEmpty())
    }
    @Test fun `explore warns when the slowest path can outlast the timeout`() {
        val w = FlowBuilder().action("a", ActionType.CLICK, "A", FailureMode.CONTINUE, 30_000).action("b", ActionType.CLICK, "B", FailureMode.CONTINUE, 30_000).workflow(timeoutMs = 20_000)
        val r = PathExplorer.explore(w, w.graph!!)
        assertTrue(r.timeoutRisk); assertTrue(r.notes.any { it.contains("timeout") })
    }
    @Test fun `explore finds steps that can never run and flows with no trigger`() {
        val g = FlowBuilder().action("a", ActionType.WAIT, "5").graph()
        val orphan = g.copy(nodes = g.nodes + FlowNode("z", NodeKind.ACTION, 0f, 0f, step = Step(ActionType.WAIT, "5")))
        val w = Workflow("f", "x", graph = orphan, schema = 2)
        assertEquals(1, PathExplorer.explore(w, orphan).unreachable.size)
        assertTrue(PathExplorer.explore(w, FlowGraph()).notes.isNotEmpty())
    }
    @Test fun `many conditions are capped but still counted`() {
        val b = FlowBuilder()
        repeat(8) { i -> b.cond("c$i", ConditionType.VAR_EQUALS, "x=1").action("y$i", ActionType.WAIT, "1", after = "c$i", port = 0).edge("c$i", 1, "y$i") }
        val w = b.workflow()
        val r = PathExplorer.explore(w, w.graph!!)
        assertTrue(r.paths.size <= PathExplorer.MAX_PATHS)
        assertTrue(r.totalPaths >= r.paths.size)
    }

    @Test fun `scenarios change the answer`() = blockingTest {
        val w = FlowBuilder().action("a", ActionType.CLICK, "Go", wait = 1_000).workflow()
        for ((sc, ok) in listOf(Scenario.HAPPY to true, Scenario.EMPTY to false, Scenario.SLOW to false, Scenario.OFFLINE to false, Scenario.WRONG_APP to true)) {
            val (s, _) = startSim(w, sc, bps = BreakpointSet(onFailure = false), config = DebugConfig(startPaused = false))
            assertEquals(sc.name, ok, s.awaitEnded().end!!.ok)
        }
        val (s, _) = startSim(w, Scenario.WRONG_APP, bps = BreakpointSet(onFailure = false), config = DebugConfig(startPaused = false))
        s.awaitEnded()
        val flaky = Scenario(preset = SimPreset.FLAKY, failureRate = 0.5, seed = 7)
        val a = ArrayList<Boolean>(); repeat(2) { val (f, _) = startSim(FlowBuilder().action("a", ActionType.CLICK, "Go", wait = 300).workflow(), flaky, bps = BreakpointSet(onFailure = false), config = DebugConfig(startPaused = false)); a += f.awaitEnded().end!!.ok }
        assertEquals("a fixed seed repeats", a[0], a[1])
    }

    @Test fun `observe mode looks at the real screen and taps nothing`() = blockingTest {
        val dev = FakeDevice().also { it.present += "Go" }
        val w = FlowBuilder().action("a", ActionType.CLICK, "Go").workflow()
        val sess = DebugSession(w, w.graph!!, DebugMode.OBSERVE, VirtualTiming(), DebugConfig(startPaused = false))
        DebugRunner.start(this, sess, ObserveDevice(dev))
        assertTrue(sess.awaitEnded().end!!.ok); assertTrue(dev.clicks.isEmpty())
        val missing = DebugSession(w, w.graph!!, DebugMode.OBSERVE, VirtualTiming(), DebugConfig(startPaused = false), BreakpointSet(onFailure = false))
        DebugRunner.start(this, missing, ObserveDevice(FakeDevice()))
        assertFalse(missing.awaitEnded().end!!.ok)
    }

    @Test fun `the preview says what a step would find before it runs`() = blockingTest {
        val dev = FakeDevice().also { it.present += "Go" }
        val w = FlowBuilder().action("a", ActionType.CLICK, "Go").workflow()
        val sess = DebugSession(w, w.graph!!, DebugMode.OBSERVE, VirtualTiming(), DebugConfig())
        DebugRunner.start(this, sess, ObserveDevice(dev))
        assertEquals("The element is on screen now", sess.awaitPaused().preview)
        sess.abort()
    }
}
