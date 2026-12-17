package savah.assistant.vars

import savah.assistant.core.VarDecl
import savah.assistant.core.VarScope
import savah.assistant.core.VarType
import org.junit.Assert.*
import org.junit.Test

class VarSpaceTest {
    private var now = 1_000L
    private val events = ArrayList<VarChangeEvent>()

    private fun space(
        globals: List<GlobalVar> = emptyList(), locals: List<VarDecl> = emptyList(), saved: Map<String, VarState> = emptyMap(), sink: Boolean = true
    ): VarSpace {
        val collect: ((VarChangeEvent) -> Unit)? = if (sink) { e: VarChangeEvent -> events += e } else null
        return VarSpace(globals, "f1", "My flow", locals, saved, { now++ }, collect)
    }

    private fun g(name: String, type: VarType = VarType.TEXT, initial: String = "", ro: Boolean = false, screen: Boolean = false, hidden: Boolean = false, value: String = initial) =
        GlobalVar(VarDecl(name, type, initial, readOnly = ro, allowScreen = screen, sensitive = hidden), VarState(value))

    @Test fun `a local hides a global of the same name`() {
        val s = space(listOf(g("x", value = "global")), listOf(VarDecl("x", initial = "local")))
        assertEquals("local", s.read("x")); assertEquals(VarScope.LOCAL, s.scopeOf("x"))
        assertEquals("local", s.snapshot()["x"])
    }

    @Test fun `a write is checked against the type and changes nothing when refused`() {
        val s = space(listOf(g("n", VarType.NUMBER, "5")))
        val r = s.write("n", "abc", fromScreen = false)
        assertTrue(r is VarWrite.Rejected); assertEquals(VarReject.WRONG_TYPE, (r as VarWrite.Rejected).reason)
        assertEquals("5", s.read("n")); assertTrue(events.isEmpty())
        assertEquals("7", (s.write("n", "7.0", false) as VarWrite.Stored).value)
    }

    @Test fun `range violations are told apart from wrong types`() {
        val s = space(listOf(GlobalVar(VarDecl("n", VarType.NUMBER, "5", max = 10.0), VarState("5"))))
        assertEquals(VarReject.OUT_OF_RANGE, (s.write("n", "11", false) as VarWrite.Rejected).reason)
    }

    @Test fun `read-only refuses flows but not a person`() {
        val s = space(listOf(g("c", initial = "1", ro = true)))
        assertEquals(VarReject.READ_ONLY, (s.write("c", "2", false) as VarWrite.Rejected).reason)
        assertTrue(s.set("c", "2", "You") is VarWrite.Stored); assertEquals("2", s.read("c"))
    }

    @Test fun `screen text is refused by a variable that is kept unless it opted in`() {
        val s = space(listOf(g("plain"), g("open", screen = true)))
        assertEquals(VarReject.SCREEN_NOT_ALLOWED, (s.write("plain", "x", fromScreen = true) as VarWrite.Rejected).reason)
        assertTrue(s.write("open", "x", fromScreen = true) is VarWrite.Stored)
        assertTrue(s.isScreen("open")); assertTrue(s.isMasked("open")); assertFalse(s.isMasked("plain"))
    }

    @Test fun `a local that resets may hold screen text because it is never kept`() {
        val s = space(locals = listOf(VarDecl("t", persist = false)))
        assertTrue(s.write("t", "from screen", fromScreen = true) is VarWrite.Stored)
        assertTrue("a value that is not kept is not saved", events.isEmpty())
    }

    @Test fun `screen number text is read leniently into a number variable`() {
        val s = space(listOf(g("price", VarType.NUMBER, screen = true)))
        assertEquals("19.99", (s.write("price", "Only \$19.99!", fromScreen = true) as VarWrite.Stored).value)
        assertTrue(s.write("price", "2 for \$5", fromScreen = true) is VarWrite.Rejected)
    }

    @Test fun `a changed value is reported once and an unchanged one not at all`() {
        val s = space(listOf(g("a", initial = "1")))
        s.write("a", "2", false); s.write("a", "2", false)
        assertEquals(1, events.size)
        assertEquals("a", events[0].name); assertEquals(VarScope.GLOBAL, events[0].scope); assertEquals("2", events[0].state.value)
    }

    @Test fun `a local change carries the flow id and the writer`() {
        val s = space(locals = listOf(VarDecl("n", VarType.NUMBER, "0")))
        s.write("n", "3", false)
        assertEquals("f1", events.single().flowId); assertEquals("My flow", events.single().state.by)
    }

    @Test fun `history keeps the newest changes and hides values of hidden variables`() {
        val s = space(listOf(g("a", initial = "0"), g("h", hidden = true)))
        for (i in 1..12) s.write("a", "$i", false)
        s.write("h", "secret", false)
        val a = events.last { it.name == "a" }.state.history
        assertEquals(8, a.size); assertEquals("12", a[0].new); assertEquals("11", a[0].old)
        val h = events.last { it.name == "h" }.state.history
        assertNull(h[0].old); assertNull(h[0].new)
    }

    @Test fun `a local that does not persist starts every run at its starting value`() {
        val s = space(locals = listOf(VarDecl("n", VarType.NUMBER, "1", persist = false)), saved = mapOf("n" to VarState("99")))
        assertEquals("1", s.read("n"))
        s.write("n", "5", false); s.beginRun(); assertEquals("1", s.read("n"))
    }

    @Test fun `a persistent local keeps its saved value and survives beginRun`() {
        val s = space(locals = listOf(VarDecl("n", VarType.NUMBER, "1")), saved = mapOf("n" to VarState("42")))
        s.beginRun(); assertEquals("42", s.read("n"))
    }

    @Test fun `a saved value that no longer fits the type is replaced by the starting value`() {
        val s = space(locals = listOf(VarDecl("n", VarType.NUMBER, "7")), saved = mapOf("n" to VarState("not a number")))
        assertEquals("7", s.read("n"))
    }

    @Test fun `a copy changes nothing outside itself`() {
        val s = space(listOf(g("a", initial = "1")), listOf(VarDecl("l", initial = "x")))
        val c = s.copy()
        c.write("a", "2", false); c.write("l", "y", false)
        assertEquals("2", c.read("a")); assertEquals("1", s.read("a")); assertEquals("x", s.read("l"))
        assertTrue(events.isEmpty())
    }

    @Test fun `a copy keeps in-run values of non persistent locals`() {
        val s = space(locals = listOf(VarDecl("t", initial = "a", persist = false)))
        s.write("t", "b", false)
        assertEquals("b", s.copy().read("t"))
    }

    @Test fun `masked names are the hidden and screen ones that are visible`() {
        val s = space(listOf(g("shown"), g("hid", hidden = true), g("scr", screen = true)), listOf(VarDecl("hid", sensitive = false)))
        assertEquals(setOf("scr"), s.maskedNames())
    }

    @Test fun `an unknown name is not declared`() {
        assertTrue(space().write("nope", "1", false) is VarWrite.NotDeclared)
    }

    @Test fun `entries list locals first and skip globals that a local hides`() {
        val s = space(listOf(g("a"), g("b")), listOf(VarDecl("a")))
        assertEquals(listOf("a" to VarScope.LOCAL, "b" to VarScope.GLOBAL), s.entries().map { it.name to it.scope })
    }
}
