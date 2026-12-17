package savah.assistant.debug

import savah.assistant.core.*
import org.junit.Assert.*
import org.junit.Test

class WatchExprTest {
    private val v = VarView(mapOf("n" to "3", "price" to "42 USD", "name" to "Ann", "time" to "09:30"), tainted = setOf("price"))
    private fun e(x: String) = WatchExpr.evaluate(x, v)

    @Test fun `a bare name shows its value and an unset one says so`() { assertEquals("3", e("n").text); assertEquals("(unset)", e("nothing").text) }
    @Test fun `sums use variables and numbers`() { assertEquals("4", e("n+1").text); assertEquals("9", e("n*n").text); assertEquals("4", e("{n}+1").text) }
    @Test fun `comparisons need numbers for greater and less`() {
        assertEquals(true, e("n > 2").bool); assertEquals(false, e("n >= 4").bool); assertEquals(true, e("n <= 3").bool)
        assertEquals(false, e("name > 2").bool)
    }
    @Test fun `equality ignores case and compares numbers as numbers`() {
        assertEquals(true, e("name == ann").bool); assertEquals(true, e("n = 3.0").bool); assertEquals(true, e("name != Bob").bool)
    }
    @Test fun `contains`() { assertEquals(true, e("price contains USD").bool); assertEquals(false, e("name contains zz").bool) }
    @Test fun `functions`() { assertEquals("3", e("len(name)").text); assertEquals(true, e("isset(n)").bool); assertEquals(false, e("isset(zzz)").bool) }
    @Test fun `screen values taint the result`() { assertTrue(e("price").tainted); assertTrue(e("price contains USD").tainted); assertFalse(e("n").tainted) }
    @Test fun `bad input gives an error value and never throws`() {
        assertTrue(e("").isError); assertTrue(e("n >").isError); assertTrue(e("x".repeat(500)).isError)
        assertNull(WatchExpr.truth("n >", v)); assertEquals(true, WatchExpr.truth("n", v)); assertEquals(false, WatchExpr.truth("n > 9", v))
    }
    @Test fun `log point text masks screen values`() { assertEquals("n=3 p=${VarInfo.MASK}", WatchExpr.template("n={n} p={price}", v)) }
}

class FailureInspectorTest {
    private fun ctx(a: ActionType, target: String = "OK", connected: Boolean = true, active: String = "p", labels: List<String> = emptyList(), vars: Map<String, String> = emptyMap(), read: ElementRead? = null, cap: Boolean = false, sim: Boolean = false, iv: List<String> = emptyList()) =
        FailureContext(FlowNode("n", NodeKind.ACTION, 0f, 0f, step = Step(a, target)), Step(a, target), connected, active, "p", labels, VarView(vars), 1, iv, read, cap, sim, target)

    @Test fun `near matches find a typo, other capitals and a longer label`() {
        val m = FailureInspector.nearMatches("Confirm", listOf("Cancel", "Confirmm", "CONFIRM ORDER", "confirm", "Zebra"))
        assertTrue("Confirmm" in m); assertTrue("confirm" in m); assertFalse("Zebra" in m)
        assertTrue(FailureInspector.nearMatches("", listOf("a")).isEmpty())
    }
    @Test fun `a missing element offers the closest label as a fix`() {
        val r = FailureInspector.inspect(ctx(ActionType.CLICK, "Confirm", labels = listOf("Confirmm")))
        assertEquals(FailureKind.ELEMENT_NOT_FOUND, r.kind)
        assertTrue(r.fixes.any { it.patch == NodePatch.Target("Confirmm") }); assertTrue(r.fixes.any { it.patch is NodePatch.WaitTimeout })
    }
    @Test fun `each cause is told apart`() {
        assertEquals(FailureKind.ACCESSIBILITY_LOST, FailureInspector.inspect(ctx(ActionType.CLICK, connected = false)).kind)
        assertEquals(FailureKind.WRONG_APP, FailureInspector.inspect(ctx(ActionType.CLICK, active = "other")).kind)
        assertEquals(FailureKind.VARIABLE_UNSET, FailureInspector.inspect(ctx(ActionType.CLICK, "{label}")).kind)
        assertEquals(FailureKind.SECRET_FIELD, FailureInspector.inspect(ctx(ActionType.READ_TEXT, "p=Pass", read = ElementRead.Secret)).kind)
        assertEquals(FailureKind.EMPTY_TEXT, FailureInspector.inspect(ctx(ActionType.READ_TEXT, "p=Img", read = ElementRead.Empty)).kind)
        assertEquals(FailureKind.OCR_EMPTY, FailureInspector.inspect(ctx(ActionType.READ_OCR, "t")).kind)
        assertEquals(FailureKind.LAUNCH_FAILED, FailureInspector.inspect(ctx(ActionType.LAUNCH_APP, "x")).kind)
        assertEquals(FailureKind.NOT_SCROLLABLE, FailureInspector.inspect(ctx(ActionType.SCROLL_FORWARD, "")).kind)
        assertEquals(FailureKind.VAR_LIMIT, FailureInspector.inspect(ctx(ActionType.SET_VAR, "a=1", cap = true)).kind)
    }
    @Test fun `a set variable is not mistaken for unset`() { assertEquals(FailureKind.ELEMENT_NOT_FOUND, FailureInspector.inspect(ctx(ActionType.CLICK, "{label}", vars = mapOf("label" to "OK"))).kind) }
    @Test fun `the report never repeats the target text`() {
        val r = FailureInspector.inspect(ctx(ActionType.CLICK, "SECRET-TARGET-123", labels = listOf("x")))
        assertFalse((r.causes + r.observed + r.fixes.map { it.label }).any { it.contains("SECRET-TARGET-123") })
    }
    @Test fun `interventions are named as a likely cause`() {
        assertTrue(FailureInspector.inspect(ctx(ActionType.CLICK, iv = listOf("skipped \"Launch app\""))).causes.any { it.contains("skipped") })
    }
    @Test fun `non-step endings are explained`() {
        val t = FailureInspector.fromStop("Timed out after 5s", FailureKind.TIMEOUT, null, 5000)
        assertTrue(t.causes.first().contains("5 s")); assertEquals(FailureKind.LIMIT, FailureInspector.fromStop("x", FailureKind.LIMIT, null).kind)
    }
}

class StoresTest {
    @Test fun `breakpoints survive a round trip and ghosts are pruned`() {
        val s = BreakpointSet(listOf(Breakpoint("a", condition = "n > 1", everyNth = 2, once = true), Breakpoint("b", enabled = false, logMessage = "hi {n}")), onFailure = false, onEveryCondition = true, onVarChange = setOf("n"))
        val back = BreakpointStore.parse(BreakpointStore.toJson(mapOf("f" to s)))["f"]!!
        assertEquals(s, back)
        assertEquals(listOf("a"), back.pruned(setOf("a")).points.map { it.nodeId })
        assertEquals(setOf("a"), s.activeIds - "b"); assertEquals(emptySet<String>(), s.logIds)
    }
    @Test fun `unreadable breakpoint data gives nothing and bad names are dropped`() {
        assertTrue(BreakpointStore.parse("not json").isEmpty())
        val m = BreakpointStore.parse("""{"f":{"p":[{"n":""},{"n":"x"}],"v":["ok","1bad"]}}""")["f"]!!
        assertEquals(listOf("x"), m.points.map { it.nodeId }); assertEquals(setOf("ok"), m.onVarChange)
    }
    @Test fun `toggling and the limit`() {
        var s = BreakpointSet(); repeat(BreakpointSet.MAX_POINTS + 5) { s = s.toggle("n$it") }
        assertEquals(BreakpointSet.MAX_POINTS, s.points.size); assertFalse(s.toggle("n0").has("n0"))
    }

    private fun ctx(changes: List<Pair<String, String>>) = ReplayContext("f", "Flow", 7, 1000L, "DEVICE", false, "Step failed: Click", listOf(
        VisitRecord("a", NodeKind.ACTION, 1, null, 120, changes), VisitRecord("c", NodeKind.CONDITION, 1, true, 0), VisitRecord("b", NodeKind.ACTION, 2, null, 5000)), exact = true)

    @Test fun `replay recordings round trip and keep no screen text`() {
        val c = ctx(listOf("n" to "5", "p" to ReplayContext.SCREEN_MARK))
        val json = ReplayStore.toJson(mapOf("f" to listOf(c)))
        assertFalse(json.contains("42 USD"))
        val back = ReplayStore.parse(json)["f"]!!.single()
        assertEquals(c.visits, back.visits); assertEquals(mapOf("n" to "5", "p" to ReplayContext.SCREEN_MARK), back.variablesAfter(0)); assertEquals(false, back.ok)
    }
    @Test fun `stored values are redacted and capped, and the store is bounded`() {
        val c = ctx(listOf("t" to "token=abcdef123456 " + "x".repeat(200)))
        val j = ReplayStore.toJson(mapOf("f" to listOf(c)))
        assertFalse(j.contains("abcdef123456"))
        var all = emptyMap<String, List<ReplayContext>>(); repeat(12) { all = ReplayStore.add(all, c.copy(startedAt = it.toLong())) }
        assertEquals(ReplayStore.PER_FLOW, all["f"]!!.size); assertEquals(11L, all["f"]!!.first().startedAt)
        assertTrue(ReplayStore.parse("garbage").isEmpty())
    }
    @Test fun `the flow fingerprint ignores where boxes sit but not what they do`() {
        val g = FlowBuilder().action("a", ActionType.CLICK, "OK").graph()
        val moved = g.copy(nodes = g.nodes.map { it.copy(x = it.x + 50f) })
        val changed = g.copy(nodes = g.nodes.map { n -> if (n.id == "a") n.copy(step = n.step!!.copy(target = "No")) else n })
        assertEquals(ReplayKeys.of(g), ReplayKeys.of(moved)); assertNotEquals(ReplayKeys.of(g), ReplayKeys.of(changed))
    }
}
