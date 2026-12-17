package savah.assistant.debug

import savah.assistant.core.*
import org.junit.Assert.*
import org.junit.Test

/** The interpreter must behave exactly as the engine did before v0.0.4: these pin the rules a flow depends on. */
class FlowInterpreterTest {
    private fun run(w: Workflow, dev: DeviceIO, t: Timing = VirtualTiming(), legacy: Boolean = false): Pair<String?, FlowInterpreter> {
        val i = FlowInterpreter(dev, t)
        val r = blocking { if (legacy) i.runLegacy(w) else i.run(w, w.graph!!) }
        return r to i
    }
    private fun fail(w: Workflow, dev: DeviceIO): FlowStop {
        val i = FlowInterpreter(dev, VirtualTiming())
        try { blocking { i.run(w, w.graph!!) }; fail("expected a stop") } catch (e: FlowStop) { return e }
        throw IllegalStateException()
    }

    @Test fun `a linear flow completes and logs each step`() {
        val dev = FakeDevice().also { it.present += "OK" }
        val w = FlowBuilder().action("a", ActionType.CLICK, "OK").action("b", ActionType.WAIT, "500").workflow()
        val (d, i) = run(w, dev)
        assertEquals("Completed 2 step(s)", d)
        assertEquals(listOf("Click element: OK", "Wait: 500 ms"), i.stepLog.map { it.label })
        assertTrue(i.stepLog.all { it.result == FlowInterpreter.OK })
        assertEquals(listOf("OK"), dev.clicks)
    }

    @Test fun `a failed step stops the flow by default`() {
        val e = fail(FlowBuilder().action("a", ActionType.CLICK, "Missing", wait = 600).workflow(), FakeDevice())
        assertEquals("Step failed: Click element Missing", e.message); assertFalse(e.success)
        assertEquals(FailureKind.ELEMENT_NOT_FOUND, e.kind)
    }

    @Test fun `skip and continue lets the flow go on and the step is logged as skipped`() {
        val dev = FakeDevice().also { it.present += "B" }
        val w = FlowBuilder().action("a", ActionType.CLICK, "A", FailureMode.CONTINUE, 300).action("b", ActionType.CLICK, "B").workflow()
        val (d, i) = run(w, dev)
        assertEquals("Completed 2 step(s)", d)
        assertEquals(listOf(FlowInterpreter.SKIPPED, FlowInterpreter.OK), i.stepLog.map { it.result })
    }

    @Test fun `a stop step ends the flow successfully`() {
        val w = FlowBuilder().action("a", ActionType.STOP).action("b", ActionType.CLICK, "never").workflow()
        val e = fail(w, FakeDevice()); assertTrue(e.success); assertEquals("Stopped by flow step", e.message)
    }

    @Test fun `a condition follows yes or no`() {
        fun flow() = FlowBuilder().cond("c", ConditionType.ELEMENT_EXISTS, "X")
            .action("y", ActionType.NOTIFY, "yes", after = "c", port = 0).action("n", ActionType.NOTIFY, "no", after = "c", port = 1).workflow()
        val (_, no) = run(flow(), FakeDevice())
        assertEquals(listOf("If Element exists → no", "Show message: no"), no.stepLog.map { it.label })
        val (_, yes) = run(flow(), FakeDevice().also { it.present += "X" })
        assertEquals(listOf("If Element exists → yes", "Show message: yes"), yes.stepLog.map { it.label })
    }

    @Test fun `variables count and compare without the accessibility service`() {
        val dev = FakeDevice().also { it.isConnected = false }
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "n=0").action("b", ActionType.SET_VAR, "n={n}+1").action("c", ActionType.SET_VAR, "n={n}+1")
            .cond("d", ConditionType.VAR_GREATER, "n=1").action("e", ActionType.NOTIFY, "big", after = "d").workflow()
        val (d, i) = run(w, dev)
        assertEquals("Completed 4 step(s)", d)
        assertTrue(i.stepLog.any { it.label == "If Variable is greater than → yes" })
        assertEquals("2", i.variables().first { it.name == "n" }.value)
    }

    @Test fun `a read value is tainted and so is anything built from it`() {
        val dev = FakeDevice().also { it.texts["Total"] = ElementRead.Text("42 USD") }
        val w = FlowBuilder().action("a", ActionType.READ_TEXT, "price=Total").action("b", ActionType.SET_VAR, "copy=Paid {price}").action("c", ActionType.SET_VAR, "fixed=hello").workflow()
        val (_, i) = run(w, dev)
        val v = i.variables().associateBy { it.name }
        assertTrue(v.getValue("price").tainted); assertTrue(v.getValue("copy").tainted); assertFalse(v.getValue("fixed").tainted)
        assertEquals(VarOrigin.SCREEN, v.getValue("price").origin)
        assertEquals(VarOrigin.COMPUTED, v.getValue("copy").origin)
        assertFalse(v.getValue("price").shown(false).contains("42"))
        assertTrue(v.getValue("price").shown(true).contains("42"))
    }

    @Test fun `a password field is never read`() {
        val dev = FakeDevice().also { it.texts["Pass"] = ElementRead.Secret }
        val e = fail(FlowBuilder().action("a", ActionType.READ_TEXT, "p=Pass").workflow(), dev)
        assertEquals(FailureKind.SECRET_FIELD, e.kind)
    }

    @Test fun `a flow that outlasts its debug deadline times out in virtual time`() {
        val t = VirtualTiming()
        val w = FlowBuilder().action("a", ActionType.CLICK, "Never", wait = 30_000).workflow(timeoutMs = 2_000)
        val i = FlowInterpreter(SimulatedDevice(Scenario.EMPTY, t, "p"), t, deadline = Deadline(t, 2_000))
        try { blocking { i.run(w, w.graph!!) }; fail() } catch (e: FlowStop) { assertEquals(FailureKind.TIMEOUT, e.kind); assertEquals("Timed out after 2s", e.message) }
    }

    @Test fun `legacy flows still run steps then the first matching branch`() {
        val dev = FakeDevice().also { it.present += "Not now" }
        val w = Workflow("l", "old", targetPackage = "p", steps = listOf(Step(ActionType.WAIT, "100")),
            branches = listOf(Branch(Condition(ConditionType.ELEMENT_EXISTS, "Not now"), listOf(Step(ActionType.CLICK, "Not now")))))
        val (d, _) = run(w, dev, legacy = true)
        assertEquals("Completed 2 step(s)", d)
        val none = Workflow("l", "old", steps = emptyList(), branches = w.branches)
        try { run(none, FakeDevice(), legacy = true); fail() } catch (e: FlowStop) { assertEquals("No branch matched; stopped (safe default)", e.message) }
    }

    @Test fun `a click retries until the element shows up`() {
        val t = VirtualTiming()
        val sc = Scenario(elements = listOf(SimElement("Go", appearsAfterMs = 1_200)), preset = SimPreset.NOTHING_PRESENT)
        val w = FlowBuilder().action("a", ActionType.CLICK, "Go", wait = 5_000).workflow()
        val i = FlowInterpreter(SimulatedDevice(sc, t, "com.example.app"), t)
        assertEquals("Completed 1 step(s)", blocking { i.run(w, w.graph!!) })
    }

    @Test fun `the same click is too slow when the wait is shorter than the delay`() {
        val t = VirtualTiming()
        val sc = Scenario(elements = listOf(SimElement("Go", appearsAfterMs = 4_000)), preset = SimPreset.NOTHING_PRESENT)
        val w = FlowBuilder().action("a", ActionType.CLICK, "Go", wait = 1_000).workflow()
        val i = FlowInterpreter(SimulatedDevice(sc, t, "com.example.app"), t)
        try { blocking { i.run(w, w.graph!!) }; fail() } catch (e: FlowStop) { assertEquals(FailureKind.ELEMENT_NOT_FOUND, e.kind) }
    }
}
