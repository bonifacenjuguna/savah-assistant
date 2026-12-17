package savah.assistant.vars

import savah.assistant.core.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VarUsageTest {
    private fun flow(id: String, vararg steps: Step, vars: List<VarDecl> = emptyList(), branches: List<Branch> = emptyList()) =
        Workflow(id, "Flow $id", steps = steps.toList(), branches = branches, vars = vars)

    private fun set(spec: String) = Step(ActionType.SET_VAR, spec)

    @Test fun `uses tells reads from writes`() {
        val w = flow("a", set("n={n}+1"), Step(ActionType.READ_TEXT, "price=Total {label}"), Step(ActionType.NOTIFY, "Paid {price}"), Step(ActionType.READ_OCR, "ocr"))
        val u = VarUsage.uses(w)
        assertEquals(VarUse(reads = true, writes = true), u["n"])
        assertEquals(VarUse(reads = true, writes = true), u["price"])
        assertEquals(VarUse(reads = true, writes = false), u["label"])
        assertEquals(VarUse(reads = false, writes = true), u["ocr"])
    }

    @Test fun `conditions and guards count as reads`() {
        val g = Step(ActionType.CLICK, "OK", guard = Condition(ConditionType.VAR_GREATER, "score={limit}"))
        val w = flow("a", g, branches = listOf(Branch(Condition(ConditionType.VAR_EQUALS, "mode=fast"), listOf(set("x=1")))))
        val u = VarUsage.uses(w)
        assertTrue(u.getValue("score").reads); assertTrue(u.getValue("limit").reads); assertTrue(u.getValue("mode").reads)
        assertTrue(u.getValue("x").writes)
    }

    @Test fun `a graph flow is scanned through its nodes`() {
        val g = FlowGraph(nodes = listOf(
            FlowNode("t", NodeKind.TRIGGER, 0f, 0f),
            FlowNode("c", NodeKind.CONDITION, 0f, 0f, condition = Condition(ConditionType.VAR_EQUALS, "k=1")),
            FlowNode("s", NodeKind.ACTION, 0f, 0f, step = set("m=2"))
        ), edges = emptyList())
        val u = VarUsage.uses(Workflow("g", "G", graph = g, schema = 2))
        assertTrue(u.containsKey("k")); assertTrue(u.getValue("m").writes)
    }

    @Test fun `rename changes the name everywhere and nothing else`() {
        val w = flow("a",
            set("count={count}+1"), set("other={counter}"), Step(ActionType.NOTIFY, "At {count} of {total}"),
            Step(ActionType.READ_TEXT, "count=Label {count}"), Step(ActionType.READ_OCR, "count"),
            Step(ActionType.CLICK, "Go", guard = Condition(ConditionType.VAR_EQUALS, "count={count}")),
            vars = listOf(VarDecl("count"))
        )
        val r = VarUsage.rename(w, "count", "total2")
        assertEquals("total2={total2}+1", r.steps[0].target)
        assertEquals("other={counter}", r.steps[1].target)
        assertEquals("At {total2} of {total}", r.steps[2].target)
        assertEquals("total2=Label {total2}", r.steps[3].target)
        assertEquals("total2", r.steps[4].target)
        assertEquals("total2={total2}", r.steps[5].guard!!.value)
        assertEquals("total2", r.vars.single().name)
        assertFalse(VarUsage.uses(r).containsKey("count"))
    }

    @Test fun `renaming to the same name changes nothing`() {
        val w = flow("a", set("n=1"))
        assertSame(w, VarUsage.rename(w, "n", "n"))
    }

    @Test fun `a local of the same name keeps a flow out of a global rename`() {
        val own = flow("a", set("x=1"), vars = listOf(VarDecl("x")))
        val plain = flow("b", set("x=1"))
        assertEquals(listOf("b"), VarUsage.flowsUsingGlobal("x", listOf(own, plain)).map { it.id })
    }

    @Test fun `literal writes exclude placeholders`() {
        val w = flow("a", set("age=abc"), set("age={n}"), Step(ActionType.CLICK, "age=1"))
        assertEquals(listOf(VarLiteralWrite("age", "abc")), VarUsage.literalWrites(w))
    }

    @Test fun `screen writes and shown names`() {
        val w = flow("a", Step(ActionType.READ_TEXT, "p=Total"), Step(ActionType.READ_OCR, "q"), Step(ActionType.NOTIFY, "{p} and {z}"))
        assertEquals(setOf("p", "q"), VarUsage.screenWrites(w)); assertEquals(setOf("p", "z"), VarUsage.shownInMessages(w))
    }

    // ------------------------------------------------------------ health

    private fun gv(d: VarDecl, value: String = d.initial) = GlobalVar(d, VarState(value))
    private fun titles(g: List<GlobalVar>, f: List<Workflow>) = VarHealth.check(g, f).map { it.title }

    @Test fun `a variable read but never set is flagged`() {
        val t = titles(emptyList(), listOf(flow("a", Step(ActionType.NOTIFY, "Hello {nam}"))))
        assertTrue(t.any { it.contains("{nam}") && it.contains("never set") })
    }

    @Test fun `built-in names are never flagged`() {
        assertTrue(titles(emptyList(), listOf(flow("a", Step(ActionType.NOTIFY, "It is {time} on {weekday}")))).isEmpty())
    }

    @Test fun `writing a read-only variable is a problem`() {
        val issues = VarHealth.check(listOf(gv(VarDecl("c", readOnly = true))), listOf(flow("a", set("c=2"))))
        assertTrue(issues.any { it.severity == VarSeverity.PROBLEM && it.title.contains("read-only") })
    }

    @Test fun `a typed-in value that does not fit is a problem`() {
        val issues = VarHealth.check(listOf(gv(VarDecl("n", VarType.NUMBER, max = 5.0))), listOf(flow("a", set("n=abc"), set("n=9"))))
        assertEquals(2, issues.count { it.title.contains("refuse") })
    }

    @Test fun `screen text into a kept variable is a problem unless it opted in`() {
        val f = listOf(flow("a", Step(ActionType.READ_TEXT, "p=Total")))
        assertTrue(VarHealth.check(listOf(gv(VarDecl("p"))), f).any { it.severity == VarSeverity.PROBLEM })
        assertTrue(VarHealth.check(listOf(gv(VarDecl("p", allowScreen = true))), f).none { it.severity == VarSeverity.PROBLEM })
    }

    @Test fun `a local that does not persist may take screen text`() {
        val f = flow("a", Step(ActionType.READ_TEXT, "p=Total"), vars = listOf(VarDecl("p", persist = false)))
        assertTrue(VarHealth.check(emptyList(), listOf(f)).none { it.severity == VarSeverity.PROBLEM })
    }

    @Test fun `unused and shared and hiding are reported`() {
        val globals = listOf(gv(VarDecl("idle")), gv(VarDecl("shared")), gv(VarDecl("dup")))
        val flows = listOf(flow("a", set("shared=1")), flow("b", set("shared=2")), flow("c", set("dup=1"), vars = listOf(VarDecl("dup"))))
        val t = titles(globals, flows)
        assertTrue(t.any { it.contains("{idle}") && it.contains("not used") })
        assertTrue(t.any { it.contains("{shared}") && it.contains("2 flows") })
        assertTrue(t.any { it.contains("{dup}") && it.contains("hides") })
    }

    @Test fun `a global holding a wrong value is reported`() {
        val t = titles(listOf(gv(VarDecl("n", VarType.NUMBER), "oops")), emptyList())
        assertTrue(t.any { it.contains("wrong kind") })
    }

    @Test fun `problems come first`() {
        val issues = VarHealth.check(listOf(gv(VarDecl("c", readOnly = true)), gv(VarDecl("idle"))), listOf(flow("a", set("c=2"))))
        assertEquals(VarSeverity.PROBLEM, issues.first().severity)
    }

    // ------------------------------------------------------------ codec and transfer

    @Test fun `the store round trips with history and screen flags`() {
        val st = VarState("5", 100L, "Flow", true, listOf(VarEdit(100L, "Flow", "4", "5"), VarEdit(90L, "You", null, null)))
        val snap = VarSnapshot(listOf(GlobalVar(VarDecl("n", VarType.NUMBER, "1", min = 0.0, max = 9.0, description = "d", allowScreen = true), st)), mapOf("f1" to mapOf("k" to VarState("v", 7L, "You"))))
        val back = VarStoreCodec.parse(VarStoreCodec.toJson(snap))
        assertEquals(snap, back)
    }

    @Test fun `damaged stores give an empty set instead of crashing`() {
        for (bad in listOf("", "not json", "[]", "{\"globals\":5}", "{\"globals\":[{\"n\":\"1bad\"}]}")) assertEquals(VarSnapshot(), VarStoreCodec.parse(bad))
    }

    @Test fun `duplicate and invalid names are dropped on read`() {
        val text = """{"v":1,"globals":[{"n":"a","t":"TEXT"},{"n":"A","t":"TEXT"},{"n":"b c"}],"locals":{"f":{"ok":{"v":"1"},"no way":{"v":"2"}}}}"""
        val s = VarStoreCodec.parse(text)
        assertEquals(listOf("a"), s.globals.map { it.decl.name }); assertEquals(setOf("ok"), s.locals.getValue("f").keys)
    }

    @Test fun `a flow carries its local definitions through its own json`() {
        val w = flow("a", set("n=1"), vars = listOf(VarDecl("n", VarType.NUMBER, "3", persist = false, readOnly = true, min = 1.0)))
        val back = JSONObject(w.toJson().toString()).toWorkflow()
        assertEquals(w.vars, back.vars)
    }

    @Test fun `an old flow without variables still reads`() {
        val w = JSONObject("""{"id":"x","name":"X","steps":[],"branches":[]}""").toWorkflow()
        assertTrue(w.vars.isEmpty())
    }

    @Test fun `export leaves out hidden values and keeps the rest`() {
        val shown = GlobalVar(VarDecl("a", initial = "1"), VarState("2"))
        val hidden = GlobalVar(VarDecl("b", initial = "x", sensitive = true), VarState("secret"))
        val screen = GlobalVar(VarDecl("c", allowScreen = true), VarState("42 USD"))
        val text = VarTransfer.export(listOf(shown, hidden, screen))
        assertFalse(text.contains("secret")); assertFalse(text.contains("42 USD")); assertFalse("a hidden starting value is not exported either", text.contains("\"x\""))
        val back = VarTransfer.parse(text)!!.associateBy { it.decl.name }
        assertEquals("2", back.getValue("a").state.value); assertEquals("", back.getValue("b").state.value); assertTrue(back.getValue("c").decl.allowScreen)
    }

    @Test fun `an imported value that does not fit its type falls back to the starting value`() {
        val text = """{"globals":[{"n":"n","t":"NUMBER","i":"3","cur":"abc"}]}"""
        assertEquals("3", VarTransfer.parse(text)!!.single().state.value)
        assertNull(VarTransfer.parse("nonsense"))
    }

    @Test fun `merge adds missing and only replaces when asked`() {
        val mine = listOf(GlobalVar(VarDecl("a", initial = "mine"), VarState("mine")))
        val theirs = listOf(GlobalVar(VarDecl("A", initial = "theirs"), VarState("theirs")), GlobalVar(VarDecl("b"), VarState("new")))
        val add = VarTransfer.merge(mine, theirs, VarTransfer.Mode.ADD_MISSING, 1L)
        assertEquals(1, add.added); assertEquals(1, add.kept); assertEquals("mine", add.globals.first { it.decl.name == "a" }.state.value)
        val rep = VarTransfer.merge(mine, theirs, VarTransfer.Mode.REPLACE, 1L)
        assertEquals(1, rep.replaced); assertEquals("theirs", rep.globals.first { it.decl.name == "a" }.state.value)
        assertEquals("a", rep.globals.first { it.state.value == "theirs" }.decl.name)
        assertSame(mine, VarTransfer.merge(mine, theirs, VarTransfer.Mode.SKIP, 1L).globals)
    }

    @Test fun `a shared flow carries the definitions of the globals it uses but not their values`() {
        val globals = listOf(gv(VarDecl("used", VarType.NUMBER, "1"), "99"), gv(VarDecl("other")))
        val need = VarTransfer.requiredBy(flow("a", set("used={used}+1")), globals)
        assertEquals(listOf("used"), need.map { it.decl.name }); assertEquals("1", need.single().state.value)
        assertTrue(VarTransfer.requiredBy(flow("a", set("used=1"), vars = listOf(VarDecl("used"))), globals).isEmpty())
    }
}
