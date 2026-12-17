package savah.assistant.debug

import savah.assistant.core.*
import savah.assistant.vars.GlobalVar
import savah.assistant.vars.VarChangeEvent
import savah.assistant.vars.VarSpace
import savah.assistant.vars.VarState
import org.junit.Assert.*
import org.junit.Test

/**
 * Declared variables in a real run, through the interpreter's VarSpace. It replaces the tests written for the old VarBackend.
 * Most of those scenarios are covered by InterpreterVariablesTest (typed refusals, read-only, screen text, hidden values, local
 * resets, runs without saved variables) and were retired. These are the ones that file does not cover: a global kept across separate
 * runs, Yes/No tidying on a real write, what a refused or read-only write saves, and the debugger working on a copy.
 */
class DeclaredVarsTest {
    private val events = ArrayList<VarChangeEvent>()

    private fun space(vararg globals: VarDecl): VarSpace {
        val sink: (VarChangeEvent) -> Unit = { events += it }
        return VarSpace(globals.map { GlobalVar(it, VarState(it.initial)) }, "f1", "Test flow", emptyList(), emptyMap(), { 5L }, sink)
    }

    private fun go(w: Workflow, sp: VarSpace): FlowInterpreter {
        val i = FlowInterpreter(FakeDevice(), VirtualTiming(), space = sp)
        blocking { i.run(w, w.graph!!) }
        return i
    }

    private fun stop(w: Workflow, sp: VarSpace): FlowStop {
        val i = FlowInterpreter(FakeDevice(), VirtualTiming(), space = sp)
        try { blocking { i.run(w, w.graph!!) }; fail("expected a stop") } catch (e: FlowStop) { return e }
        throw IllegalStateException()
    }

    @Test fun `a global counter keeps counting across separate runs`() {
        val sp = space(VarDecl("runs", VarType.NUMBER, "10"))
        val w = FlowBuilder().action("a", ActionType.SET_VAR, "runs={runs}+1").workflow()
        go(w, sp); go(w, sp)
        assertEquals("12", sp.read("runs"))
        assertEquals(2, events.size); assertEquals("12", events.last().state.value)
    }

    @Test fun `yes and no are tidied when a flow writes them`() {
        val sp = space(VarDecl("on", VarType.BOOLEAN))
        go(FlowBuilder().action("a", ActionType.SET_VAR, "on=Yes").workflow(), sp)
        assertEquals("true", sp.read("on"))
    }

    @Test fun `a refused value saves nothing`() {
        val sp = space(VarDecl("n", VarType.NUMBER, "1"))
        val e = stop(FlowBuilder().action("a", ActionType.SET_VAR, "n=banana").workflow(), sp)
        assertEquals(FailureKind.VAR_REJECTED, e.kind)
        assertEquals("1", sp.read("n")); assertTrue(events.isEmpty())
    }

    @Test fun `a read-only variable stops the flow and saves nothing`() {
        val sp = space(VarDecl("k", initial = "x", readOnly = true))
        val e = stop(FlowBuilder().action("a", ActionType.SET_VAR, "k=y").workflow(), sp)
        assertEquals(FailureKind.VAR_REJECTED, e.kind)
        assertEquals("x", sp.read("k")); assertTrue(events.isEmpty())
    }

    @Test fun `a debugger edit on a sandbox copy leaves the real values alone`() {
        val real = space(VarDecl("n", VarType.NUMBER, "1"))
        val box = real.copy()
        val i = go(FlowBuilder().action("a", ActionType.NOTIFY, "{n}").workflow(), box)
        assertTrue(i.setVariable("n", "5")); assertFalse(i.setVariable("n", "five"))
        assertEquals("5", box.read("n")); assertEquals("1", real.read("n"))
        assertTrue(events.isEmpty())
    }
}
