package savah.assistant.debug

import savah.assistant.core.*
import savah.assistant.vars.GlobalVar
import savah.assistant.vars.VarChangeEvent
import savah.assistant.vars.VarSpace
import savah.assistant.vars.VarState
import org.junit.Assert.*
import org.junit.Test

/** The Variable Manager inside the engine: saved variables are read, written, checked and kept apart from temporary ones. */
class InterpreterVariablesTest {
    private val events = ArrayList<VarChangeEvent>()

    private fun space(globals: List<GlobalVar> = emptyList(), locals: List<VarDecl> = emptyList(), saved: Map<String, VarState> = emptyMap()): VarSpace {
        val sink: (VarChangeEvent) -> Unit = { events += it }
        return VarSpace(globals, "f1", "Test flow", locals, saved, { 5L }, sink)
    }
    private fun g(d: VarDecl, value: String = d.initial) = GlobalVar(d, VarState(value))

    private fun run(w: Workflow, sp: VarSpace?, dev: DeviceIO = FakeDevice()): Pair<String?, FlowInterpreter> {
        val i = FlowInterpreter(dev, VirtualTiming(), space = sp)
        val r = blocking { i.run(w, w.graph!!) }
        return r to i
    }
    private fun fail(w: Workflow, sp: VarSpace?, dev: DeviceIO = FakeDevice()): FlowStop {
        val i = FlowInterpreter(dev, VirtualTiming(), space = sp)
        try { blocking { i.run(w, w.graph!!) }; fail("expected a stop") } catch (e: FlowStop) { return e }
        throw IllegalStateException()
    }

    @Test fun `a global counter is read and counted up and saved`() {
        val sp = space(listOf(g(VarDecl("count", VarType.NUMBER, "5"))))
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "count={count}+1").action("b", ActionType.SET_VAR, "count={count}+1").workflow()
        val (_, i) = run(w, sp)
        assertEquals("7", sp.read("count"))
        assertEquals("7", events.last().state.value)
        val v = i.variables().first { it.name == "count" }
        assertEquals(VarScope.GLOBAL, v.scope); assertEquals(VarType.NUMBER, v.type); assertEquals("7", v.value)
    }

    @Test fun `a temporary variable is still made when the name is not declared`() {
        val sp = space(listOf(g(VarDecl("count", VarType.NUMBER, "1"))))
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "tmp=hello").workflow()
        val (_, i) = run(w, sp)
        assertNull(i.variables().first { it.name == "tmp" }.scope)
        assertTrue(events.isEmpty())
    }

    @Test fun `a refused value fails the step with the reason and never the value`() {
        val sp = space(listOf(g(VarDecl("n", VarType.NUMBER, "1"))))
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "n=banana").workflow()
        val e = fail(w, sp)
        assertTrue(e.message!!.contains("{n} refused the value"))
        assertFalse("the reason must not echo what was refused", e.message!!.substringAfter("(").contains("banana"))
        assertEquals(FailureKind.VAR_REJECTED, e.kind)
        assertEquals("1", sp.read("n"))
    }

    @Test fun `skip and continue lets the flow go on after a refused value`() {
        val sp = space(listOf(g(VarDecl("n", VarType.NUMBER, "1"))))
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "n=banana", onFail = FailureMode.CONTINUE).action("b", ActionType.SET_VAR, "n=9").workflow()
        run(w, sp)
        assertEquals("9", sp.read("n"))
    }

    @Test fun `a read-only variable cannot be changed by a flow`() {
        val sp = space(listOf(g(VarDecl("url", initial = "x", readOnly = true))))
        val e = fail(FlowBuilder().action("a", ActionType.SET_VAR, "url=y").workflow(), sp)
        assertTrue(e.message!!.contains("read-only")); assertEquals("x", sp.read("url"))
    }

    @Test fun `screen text is refused by a kept variable and accepted by one that opted in`() {
        val dev = FakeDevice().also { it.texts["Total"] = ElementRead.Text("Total 42 USD") }
        val closed = space(listOf(g(VarDecl("price", VarType.NUMBER))))
        val e = fail(FlowBuilder().action("a", ActionType.READ_TEXT, "price=Total").workflow(), closed, dev)
        assertTrue(e.message!!.contains("screen")); assertEquals("", closed.read("price"))

        val open = space(listOf(g(VarDecl("price", VarType.NUMBER, allowScreen = true))))
        val (_, i) = run(FlowBuilder().action("a", ActionType.READ_TEXT, "price=Total").workflow(), open, dev)
        assertEquals("42", open.read("price"))
        val v = i.variables().first { it.name == "price" }
        assertTrue(v.tainted); assertFalse(v.shown(false).contains("42"))
    }

    @Test fun `a value built from screen text is refused by a kept variable too`() {
        val dev = FakeDevice().also { it.texts["Total"] = ElementRead.Text("9") }
        val sp = space(listOf(g(VarDecl("saved", VarType.TEXT))))
        val w = FlowBuilder().action("a", ActionType.READ_TEXT, "tmp=Total").action("b", ActionType.SET_VAR, "saved=Paid {tmp}").workflow()
        val e = fail(w, sp, dev)
        assertEquals(FailureKind.VAR_REJECTED, e.kind)
        assertEquals("", sp.read("saved"))
    }

    @Test fun `a local variable wins over a global of the same name`() {
        val sp = space(listOf(g(VarDecl("x", initial = "global"))), listOf(VarDecl("x", initial = "local")))
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "seen={x}").workflow()
        val (_, i) = run(w, sp)
        assertEquals("local", i.variables().first { it.name == "seen" }.value)
    }

    @Test fun `a local that does not persist starts every run fresh`() {
        val sp = space(locals = listOf(VarDecl("tries", VarType.NUMBER, "0", persist = false)))
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "tries={tries}+1").workflow()
        run(w, sp); run(w, sp)
        assertEquals("1", sp.read("tries"))
        assertTrue("a value that is not kept is not saved", events.isEmpty())
    }

    @Test fun `a persistent local carries on between runs`() {
        val sp = space(locals = listOf(VarDecl("runs", VarType.NUMBER, "0")))
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "runs={runs}+1").workflow()
        run(w, sp); run(w, sp); run(w, sp)
        assertEquals("3", sp.read("runs"))
    }

    @Test fun `conditions compare dates and yes no by their type`() {
        val sp = space(listOf(g(VarDecl("due", VarType.DATE, "2026-06-01")), g(VarDecl("on", VarType.BOOLEAN, "true"))))
        val w = FlowBuilder().cond("c1", ConditionType.VAR_LESS, "due=2026-12-31").action("a", ActionType.SET_VAR, "r1=early", after = "c1")
            .cond("c2", ConditionType.VAR_EQUALS, "on=yes", after = "a").action("b", ActionType.SET_VAR, "r2=enabled", after = "c2").workflow()
        val (_, i) = run(w, sp)
        val v = i.variables().associateBy { it.name }
        assertEquals("early", v.getValue("r1").value); assertEquals("enabled", v.getValue("r2").value)
    }

    @Test fun `a hidden variable shows as dots in a message but is real elsewhere`() {
        val sp = space(listOf(g(VarDecl("pin", initial = "1234", sensitive = true))))
        val cap = CapturingDevice(FakeDevice())
        val w = FlowBuilder().action("a", ActionType.NOTIFY, "pin is {pin}").workflow()
        run(w, sp, cap)
        assertEquals(listOf("pin is •••••"), cap.messages)
    }

    @Test fun `the inspector masks hidden variables and tells where each lives`() {
        val sp = space(listOf(g(VarDecl("pin", initial = "1234", sensitive = true))))
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "x=1").workflow()
        val (_, i) = run(w, sp)
        val v = i.variables().first { it.name == "pin" }
        assertFalse(v.shown(false).contains("1234")); assertTrue(v.shown(true).contains("1234"))
        assertEquals(VarOrigin.STORED, v.origin)
        assertTrue("pin" in i.varView().tainted)
    }

    @Test fun `a debugger edit goes through the same checks`() {
        val sp = space(listOf(g(VarDecl("n", VarType.NUMBER, "1"))))
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "n=2").workflow()
        val (_, i) = run(w, sp)
        assertFalse(i.setVariable("n", "oops")); assertEquals("2", sp.read("n"))
        assertTrue(i.setVariable("n", "8")); assertEquals("8", sp.read("n"))
    }

    @Test fun `without saved variables the engine behaves as before`() {
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "n=1").action("b", ActionType.SET_VAR, "n={n}+1").workflow()
        val (d, i) = run(w, null)
        assertEquals("Completed 2 step(s)", d); assertEquals("2", i.variables().first { it.name == "n" }.value)
    }

    @Test fun `the new built-in names are filled in`() {
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "who={flow}").workflow()
        val (_, i) = run(w, null)
        assertEquals("Test flow", i.variables().first { it.name == "who" }.value)
        assertTrue(i.variables().any { it.name == "weekday" && it.origin == VarOrigin.SYSTEM })
    }
}

/** Passes everything to a [FakeDevice] and remembers the messages shown. */
internal class CapturingDevice(private val d: FakeDevice) : DeviceIO by d {
    val messages = ArrayList<String>()
    override suspend fun message(text: String) { messages += text }
}
