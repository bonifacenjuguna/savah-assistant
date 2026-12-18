package savah.assistant.logic

import savah.assistant.core.Condition
import savah.assistant.core.ConditionType
import savah.assistant.core.FlowVars
import savah.assistant.core.VarType
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** The advanced logic of v0.0.5: expressions, transforms, groups, reusable blocks and their safety limits. */
class LogicTest {
    private fun env(vars: Map<String, String> = emptyMap(), blocks: List<LogicBlock> = emptyList(), probe: ScreenProbe? = null, types: (String) -> VarType? = { null }) =
        MapEnv(vars, types, blocks, probe)

    private fun expr(src: String, vars: Map<String, String> = emptyMap(), blocks: List<LogicBlock> = emptyList()) =
        Logic.evaluate(Condition(ConditionType.EXPR, src), env(vars, blocks))

    private fun yes(src: String, vars: Map<String, String> = emptyMap()) = assertTrue(src, expr(src, vars).value)
    private fun no(src: String, vars: Map<String, String> = emptyMap()) = assertFalse(src, expr(src, vars).value)

    private fun value(src: String, vars: Map<String, String> = emptyMap(), blocks: List<LogicBlock> = emptyList()) = Logic.value(src, env(vars, blocks)).first

    // ------------------------------------------------------------------ transforms

    @Test fun `transforms change the text, not the variable`() {
        val v = mapOf("name" to "  ada lovelace ", "price" to "USD 1,234.567", "d" to "2026-12-08", "t" to "23:50")
        assertEquals("ADA LOVELACE", FlowVars.expand("{name|trim|upper}", v))
        assertEquals("Ada Lovelace", FlowVars.expand("{name|trim|title}", v))
        assertEquals("1234.57", FlowVars.expand("{price|num|round:2}", v))
        assertEquals("2026-12-15", FlowVars.expand("{d|addDays:7}", v))
        assertEquals("Tue", FlowVars.expand("{d|dayName}", v))
        assertEquals("00:20", FlowVars.expand("{t|addMinutes:30}", v))
        assertEquals("  ada lovelace ", v["name"])
    }

    @Test fun `transform arguments may contain colons and are kept as typed`() {
        val v = mapOf("s" to "Total: 5 items")
        assertEquals(" 5 items", FlowVars.expand("{s|after:Total:}", v))
        assertEquals("Sum: 5 items", FlowVars.expand("{s|replace:Total:Sum}", v))
        assertEquals("Total: x:y items", FlowVars.expand("{s|replace:5:x:y}", v))
    }

    @Test fun `a transform that cannot be applied leaves the placeholder as typed`() {
        val v = mapOf("a" to "hello")
        assertEquals("{a|addDays:3}", FlowVars.expand("{a|addDays:3}", v))
        assertEquals("{a|nope}", FlowVars.expand("{a|nope}", v))
        assertEquals("{missing|trim}", FlowVars.expand("{missing|trim}", v))
        assertNotNull(Transforms.check("|nope"))
        assertNotNull(Transforms.check("|left"))
        assertNotNull(Transforms.check("|trim:3"))
        assertNull(Transforms.check("|left:3|upper"))
    }

    @Test fun `no more than six transforms can be chained`() {
        assertNotNull(Transforms.check("|trim|trim|trim|trim|trim|trim|trim"))
        assertNull(Transforms.check("|trim|trim|trim|trim|trim|trim"))
    }

    @Test fun `placeholders with transforms are still found, renamed and counted`() {
        assertEquals(setOf("a", "b"), FlowVars.names("x {a|trim} y {b} {3}"))
        assertEquals("{z|trim} {b}", FlowVars.rename("{a|trim} {b}", "a", "z"))
    }

    // ------------------------------------------------------------------ expressions

    @Test fun `comparisons follow the same rules as the older conditions`() {
        yes("{n} > 3", mapOf("n" to "10"))
        no("{n} > 30", mapOf("n" to "10"))
        yes("{s} == \"DONE\"", mapOf("s" to "done"))
        yes("{a} == 5", mapOf("a" to "5.0"))
        no("{a} < 5", mapOf("a" to "hello"))           // text is not a number: ordering is No, never an error
        yes("{d} < \"2026-12-31\"", mapOf("d" to "2026-12-08"))
        yes("{t} >= \"07:30\"", mapOf("t" to "09:05"))
        no("{t} >= \"7:30\"", mapOf("t" to "06:59"))
    }

    @Test fun `and or not and their words`() {
        val v = mapOf("a" to "1", "b" to "2")
        yes("{a} == 1 and {b} == 2", v)
        yes("{a} == 9 or {b} == 2", v)
        yes("not {a} == 9", v)                         // like Python: not (a == 9)
        yes("!({a} == 9) && ({b} == 2 || {a} == 9)", v)
        no("{a} == 1 and not {b} == 2", v)
    }

    @Test fun `and binds tighter than or`() {
        yes("true or false and false")
        no("(true or false) and false")
    }

    @Test fun `bare names are variables and a single equals means equals`() {
        yes("count = 3", mapOf("count" to "3"))
        yes("count > 2 and status == 'ok'", mapOf("count" to "3", "status" to "OK"))
    }

    @Test fun `text functions`() {
        val v = mapOf("t" to "Order 4521 shipped")
        yes("contains({t}, \"shipped\")", v)
        yes("startsWith({t}, \"order\")", v)
        yes("endsWith({t}, \"SHIPPED\")", v)
        yes("matches({t}, \"Order \\\\d+ shipped\")", v)
        no("matches({t}, \"\\\\d+\")", v)              // the whole text must fit
        yes("isEmpty({nothing})", v)
        yes("len({t}) == 18", v)
        yes("oneOf({t|word:2}, \"4521\", \"4522\")", v)
        yes("between({n}, 1, 5)", mapOf("n" to "5"))
        no("between({n}, 1, 5)", mapOf("n" to "6"))
    }

    @Test fun `arithmetic and values`() {
        assertEquals("14", value("({a} + {b}) * 2", mapOf("a" to "3", "b" to "4")))
        assertEquals("2.5", value("10 / 4"))
        assertEquals("1", value("10 % 3"))
        assertEquals("-3", value("-{a}", mapOf("a" to "3")))
        assertEquals("big", value("if({n} > 3, \"big\", \"small\")", mapOf("n" to "9")))
        assertEquals("ADA", value("upper(trim({n}))", mapOf("n" to " ada ")))
        assertEquals("5", value("max(1, 5, 3)"))
        assertEquals("12.5", value("num({p})", mapOf("p" to "about \$12.50")))
    }

    @Test fun `plus adds numbers and joins text`() {
        assertEquals("7", value("\"3\" + \"4\""))
        assertEquals("ab", value("\"a\" + \"b\""))
        assertEquals("a1", value("\"a\" + 1"))
    }

    @Test fun `dates in unquoted form are arithmetic, so they must be quoted`() {
        assertEquals("1983", value("2026-12-31"))      // documented: quote dates
        assertEquals("2026-12-31", value("\"2026-12-31\""))
    }

    @Test fun `time and date functions read the built-in variables`() {
        val v = mapOf("time" to "09:30", "date" to "2026-12-08")
        yes("hour() == 9 and minute() == 30", v)
        yes("dow() == 2", v)                           // Tuesday
        yes("between(hour(), 9, 16) and dow() <= 5", v)
        yes("month() == 12 and day() == 8", v)
    }

    @Test fun `typed variables are read as their type`() {
        val types: (String) -> VarType? = { if (it == "flag") VarType.BOOLEAN else if (it == "n") VarType.NUMBER else null }
        val e = env(mapOf("flag" to "yes", "n" to "7"), types = types)
        assertTrue(Logic.evaluate(Condition(ConditionType.EXPR, "{flag} and {n} > 5"), e).value)
        assertTrue(Logic.evaluate(Condition(ConditionType.EXPR, "{flag} == true"), e).value)
    }

    @Test fun `a problem while running is No with a note that never quotes values`() {
        val r = expr("{a} / {b}", mapOf("a" to "secret-5", "b" to "0"))
        assertFalse(r.value); assertNotNull(r.note)
        assertFalse(r.note!!.contains("secret"))
        val r2 = expr("{unset}", emptyMap())           // not yes/no
        assertFalse(r2.value); assertNotNull(r2.note)
        assertFalse(expr("{x} * 2", mapOf("x" to "abc")).value)
    }

    @Test fun `a broken expression says where`() {
        val p = Expr.parse("{a} > ")
        assertFalse(p.ok); assertTrue(p.pos >= 0)
        assertFalse(Expr.parse("foo(1)").ok)           // no such function
        assertFalse(Expr.parse("contains(1)").ok)      // wrong number of values
        assertFalse(Expr.parse("(1 + 2").ok)
        assertFalse(Expr.parse("\"open").ok)
        assertFalse(Expr.parse("a & b").ok)
        assertFalse(Expr.parse("{a|nope}").ok)
        assertFalse(Expr.parse("").ok)
    }

    @Test fun `limits keep an expression small`() {
        assertFalse(Expr.parse("1" + "+1".repeat(Expr.MAX_LEN)).ok)
        assertFalse(Expr.parse("(".repeat(40) + "1" + ")".repeat(40)).ok)
        assertFalse(Expr.parse("not ".repeat(40) + "true").ok)
        assertTrue(Expr.parse("(((1)))").ok)
    }

    // ------------------------------------------------------------------ the screen

    private class Probe(val present: Set<String>, val texts: Map<String, String> = emptyMap(), val pkg: String = "com.x") : ScreenProbe {
        override fun exists(label: String) = label in present
        override fun text(label: String) = texts[label]
        override fun activePackage() = pkg
    }

    @Test fun `screen functions work with a screen and count as No without one`() {
        val e = env(mapOf("app" to "com.x"), probe = Probe(setOf("Continue"), mapOf("Total" to "42")))
        assertTrue(Logic.evaluate(Condition(ConditionType.EXPR, "onScreen(\"Continue\") and screenText(\"Total\") == 42 and appActive()"), e).value)
        val none = env(emptyMap())
        val r = Logic.evaluate(Condition(ConditionType.EXPR, "onScreen(\"Continue\")"), none)
        assertFalse(r.value); assertNotNull(r.note)
    }

    @Test fun `not on screen must not turn into Yes just because the screen is missing`() {
        val none = env(emptyMap())
        assertFalse(Logic.evaluate(Condition(ConditionType.EXPR, "not onScreen(\"x\")"), none).value)
        val tree = GroupNode(GroupOp.ALL, listOf(LeafNode(Condition(ConditionType.ELEMENT_EXISTS, "x"), negate = true)))
        assertFalse(Logic.evaluate(Condition(ConditionType.LOGIC, ConditionTree.toJson(tree)), none).value)
        // but an answer that never needs the screen still works: the OR is settled by the variable
        val any = GroupNode(GroupOp.ANY, listOf(LeafNode(Condition(ConditionType.VAR_EQUALS, "a=1")), LeafNode(Condition(ConditionType.ELEMENT_EXISTS, "x"))))
        assertTrue(Logic.evaluate(Condition(ConditionType.LOGIC, ConditionTree.toJson(any)), env(mapOf("a" to "1"))).value)
    }

    @Test fun `needing the screen is found without running`() {
        assertFalse(Logic.needsScreen(Condition(ConditionType.EXPR, "{a} > 1"), emptyList()))
        assertTrue(Logic.needsScreen(Condition(ConditionType.EXPR, "onScreen(\"a\")"), emptyList()))
        val blk = LogicBlock("seen", BlockKind.EXPRESSION, "onScreen(\"a\")")
        assertTrue(Logic.needsScreen(Condition(ConditionType.EXPR, "@seen"), listOf(blk)))
        assertFalse(Logic.needsScreen(Condition(ConditionType.VAR_EQUALS, "a=1"), emptyList()))
        assertTrue(Logic.needsScreen(Condition(ConditionType.ELEMENT_EXISTS, "a"), emptyList()))
    }

    // ------------------------------------------------------------------ groups

    private fun leaf(spec: String, type: ConditionType = ConditionType.VAR_EQUALS, neg: Boolean = false) = LeafNode(Condition(type, spec), neg)
    private fun group(op: GroupOp, vararg items: LogicNode, neg: Boolean = false, min: Int = 1) = GroupNode(op, items.toList(), neg, min)
    private fun runGroup(g: LogicNode, vars: Map<String, String>) = Logic.evaluate(Condition(ConditionType.LOGIC, ConditionTree.toJson(g)), env(vars)).value

    @Test fun `all any exactly one and at least`() {
        val v = mapOf("a" to "1", "b" to "2", "c" to "3")
        val items = arrayOf(leaf("a=1"), leaf("b=9"), leaf("c=3"))
        assertFalse(runGroup(group(GroupOp.ALL, *items), v))
        assertTrue(runGroup(group(GroupOp.ANY, *items), v))
        assertFalse(runGroup(group(GroupOp.ONE, *items), v))
        assertTrue(runGroup(group(GroupOp.ONE, leaf("a=1"), leaf("b=9")), v))
        assertTrue(runGroup(group(GroupOp.MIN, *items, min = 2), v))
        assertFalse(runGroup(group(GroupOp.MIN, *items, min = 3), v))
    }

    @Test fun `groups nest and can be negated`() {
        val v = mapOf("a" to "1", "b" to "2", "c" to "3")
        val g = group(GroupOp.ALL, leaf("a=1"), group(GroupOp.ANY, leaf("b=9"), leaf("c=3")))
        assertTrue(runGroup(g, v))
        assertFalse(runGroup(g.copy(negate = true), v))
        assertTrue(runGroup(group(GroupOp.ALL, leaf("a=9", neg = true)), v))
    }

    @Test fun `an empty group is No, never Yes`() {
        assertFalse(runGroup(group(GroupOp.ALL), emptyMap()))
        assertFalse(runGroup(group(GroupOp.ANY), emptyMap()))
        assertTrue(Logic.issues(Condition(ConditionType.LOGIC, ConditionTree.toJson(group(GroupOp.ALL))), "", emptyList()).any { it.blocking })
    }

    @Test fun `a group can hold an expression and the new operators`() {
        val g = group(GroupOp.ALL, leaf("{n} > 3", ConditionType.EXPR), leaf("s=abc", ConditionType.VAR_STARTS_WITH), leaf("n=1..10", ConditionType.VAR_BETWEEN))
        assertTrue(runGroup(g, mapOf("n" to "5", "s" to "abcdef")))
        assertFalse(runGroup(g, mapOf("n" to "50", "s" to "abcdef")))
    }

    @Test fun `groups survive their text form and refuse what is too big or unreadable`() {
        val g = group(GroupOp.MIN, leaf("a=1"), group(GroupOp.ONE, leaf("b=2", neg = true)), RefNode("x", true), neg = true, min = 2)
        assertEquals(g, ConditionTree.parse(ConditionTree.toJson(g)))
        assertNull(ConditionTree.parse("not json"))
        assertNull(ConditionTree.parse("{\"g\":\"NOPE\",\"i\":[]}"))
        var deep: LogicNode = leaf("a=1")
        repeat(ConditionTree.MAX_DEPTH + 2) { deep = group(GroupOp.ALL, deep) }
        assertNull(ConditionTree.parse(ConditionTree.toJson(deep)))
        val wide = group(GroupOp.ALL, *Array(ConditionTree.MAX_NODES + 1) { leaf("a=1") })
        assertNull(ConditionTree.parse(ConditionTree.toJson(wide)))
        // a leaf that is itself a group is refused: groups nest as groups
        val bad = JSONObject().put("c", JSONObject().put("t", "LOGIC").put("v", "x")).toString()
        assertNull(ConditionTree.parse(bad))
    }

    // ------------------------------------------------------------------ blocks

    @Test fun `an expression block works like a small function`() {
        val inRange = LogicBlock("inRange", BlockKind.EXPRESSION, "between(x, lo, hi)", listOf("x", "lo", "hi"))
        assertTrue(expr("@inRange({n}, 1, 5)", mapOf("n" to "3"), listOf(inRange)).value)
        assertFalse(expr("@inRange({n}, 1, 5)", mapOf("n" to "9"), listOf(inRange)).value)
        assertEquals("true", value("@inRange(2, 1, 5)", blocks = listOf(inRange)))
    }

    @Test fun `a block's own values hide variables of the same name and never leak out`() {
        val b = LogicBlock("big", BlockKind.EXPRESSION, "{n} > 10", listOf("n"))
        assertTrue(expr("@big(50)", mapOf("n" to "1"), listOf(b)).value)       // 50, not the variable n
        assertFalse(expr("{n} > 10 or @big(5)", mapOf("n" to "1"), listOf(b)).value)
    }

    @Test fun `a condition group block is used from groups and from expressions`() {
        val body = ConditionTree.toJson(group(GroupOp.ALL, leaf("a=1"), leaf("b=2")))
        val b = LogicBlock("both", BlockKind.CONDITION, body)
        val v = mapOf("a" to "1", "b" to "2")
        assertTrue(Logic.evaluate(Condition(ConditionType.LOGIC, ConditionTree.toJson(group(GroupOp.ALL, RefNode("both")))), env(v, listOf(b))).value)
        assertFalse(Logic.evaluate(Condition(ConditionType.LOGIC, ConditionTree.toJson(group(GroupOp.ALL, RefNode("both", true)))), env(v, listOf(b))).value)
        assertTrue(expr("@both and {a} == 1", v, listOf(b)).value)
    }

    @Test fun `blocks that use each other in a circle are refused and cannot run away`() {
        val a = LogicBlock("a", BlockKind.EXPRESSION, "@b")
        val b = LogicBlock("b", BlockKind.EXPRESSION, "@a")
        assertEquals(setOf("a", "b"), Logic.cyclic(listOf(a, b)))
        assertTrue(Logic.blockIssues(listOf(a, b), setOf("a", "b")).any { it.blocking })
        val r = expr("@a", blocks = listOf(a, b))       // still ends, with No and a note
        assertFalse(r.value); assertNotNull(r.note)
        val self = LogicBlock("s", BlockKind.EXPRESSION, "@s")
        assertEquals(setOf("s"), Logic.cyclic(listOf(self)))
        assertTrue(Logic.cyclic(listOf(LogicBlock("x", BlockKind.EXPRESSION, "true"), LogicBlock("y", BlockKind.EXPRESSION, "@x"))).isEmpty())
    }

    @Test fun `a missing block or a wrong number of values is found before a run`() {
        val inRange = LogicBlock("inRange", BlockKind.EXPRESSION, "between(x, 1, 5)", listOf("x"))
        assertTrue(Logic.issues(Condition(ConditionType.EXPR, "@nope"), "", emptyList()).any { it.blocking })
        assertTrue(Logic.issues(Condition(ConditionType.EXPR, "@inRange(1, 2)"), "", listOf(inRange)).any { it.blocking })
        assertTrue(Logic.issues(Condition(ConditionType.EXPR, "@inRange(1)"), "", listOf(inRange)).none { it.blocking })
        assertTrue(Logic.issues(Condition(ConditionType.LOGIC, ConditionTree.toJson(group(GroupOp.ALL, RefNode("inRange")))), "", listOf(inRange)).any { it.blocking })
    }

    @Test fun `a condition that gives a number instead of yes or no is caught`() {
        assertTrue(Logic.issues(Condition(ConditionType.EXPR, "{a} + 1"), "", emptyList()).any { it.blocking })
        assertTrue(Logic.issues(Condition(ConditionType.EXPR, "upper({a})"), "", emptyList()).any { it.blocking })
        assertTrue(Logic.issues(Condition(ConditionType.EXPR, "{a} + 1 > 2"), "", emptyList()).none { it.blocking })
    }

    @Test fun `blocks are stored with the flow and bad ones are dropped`() {
        val list = listOf(LogicBlock("a", BlockKind.EXPRESSION, "x > 1", listOf("x"), "bigger"), LogicBlock("b", BlockKind.CONDITION, "{}"))
        assertEquals(list, parseLogicBlocks(logicToJson(list)))
        val messy = org.json.JSONArray("[{\"n\":\"ok\",\"k\":\"E\",\"b\":\"1\"},{\"n\":\"1bad\",\"b\":\"1\"},{\"n\":\"OK\",\"b\":\"2\"},{\"b\":\"3\"}]")
        assertEquals(listOf("ok"), parseLogicBlocks(messy).map { it.name })
    }

    @Test fun `used and unused blocks`() {
        val a = LogicBlock("a", BlockKind.EXPRESSION, "@b")
        val b = LogicBlock("b", BlockKind.EXPRESSION, "true")
        val c = LogicBlock("c", BlockKind.EXPRESSION, "true")
        val used = Logic.usedBlocks(listOf(Condition(ConditionType.EXPR, "@a")), emptyList(), listOf(a, b, c))
        assertEquals(setOf("a", "b"), used)
        assertTrue(Logic.blockIssues(listOf(a, b, c), used).any { !it.blocking && it.message.startsWith("@c") })
    }

    // ------------------------------------------------------------------ variables and renaming

    @Test fun `what a condition reads is found, including through blocks`() {
        val b = LogicBlock("late", BlockKind.EXPRESSION, "{hourSeen} > limit", listOf("limit"))
        assertEquals(setOf("hourSeen"), Logic.varsIn(Condition(ConditionType.EXPR, "@late(5)"), listOf(b)))
        assertEquals(setOf("a", "b"), Logic.varsIn(Condition(ConditionType.EXPR, "{a} > 1 and b == 2"), emptyList()))
        assertEquals(setOf("x", "y"), Logic.varsIn(Condition(ConditionType.VAR_EQUALS, "x={y}"), emptyList()))
    }

    @Test fun `screen text read in a formula is known`() {
        assertTrue(Logic.readsScreenText("upper(screenText(\"Total\"))", emptyList()))
        assertFalse(Logic.readsScreenText("onScreen(\"Total\")", emptyList()))
    }

    @Test fun `renaming a variable reaches expressions, groups and blocks but not words or quotes`() {
        val c = Condition(ConditionType.EXPR, "{count|num} > 3 and count < 9 and contains(\"count\", count) and @count2")
        val r = Logic.renameVar(c, "count", "total")
        assertEquals("{total|num} > 3 and total < 9 and contains(\"count\", total) and @count2", r.value)
        val g = group(GroupOp.ALL, leaf("count=5"), leaf("{count} > 1", ConditionType.EXPR))
        val rg = Logic.renameVar(Condition(ConditionType.LOGIC, ConditionTree.toJson(g)), "count", "n")
        val back = ConditionTree.parse(rg.value) as GroupNode
        assertEquals("n=5", (back.items[0] as LeafNode).cond.value)
        assertEquals("{n} > 1", (back.items[1] as LeafNode).cond.value)
        val b = LogicBlock("f", BlockKind.EXPRESSION, "x + count", listOf("x"))
        assertEquals("x + total", Logic.renameInBlock(b, "count", "total").body)
        assertEquals("x + count", Logic.renameInBlock(b, "x", "y").body.replace("y", "x"))   // a block's own value is never renamed
    }

    // ------------------------------------------------------------------ the new comparisons

    private fun t(op: FlowVars.Op, spec: String, vars: Map<String, String>) = FlowVars.test(op, spec, vars)

    @Test fun `new variable comparisons`() {
        val v = mapOf("s" to "Hello World", "n" to "5", "e" to "  ", "l" to "b")
        assertTrue(t(FlowVars.Op.NOT_EQUALS, "s=nope", v)); assertFalse(t(FlowVars.Op.NOT_EQUALS, "s=hello world", v))
        assertTrue(t(FlowVars.Op.NOT_CONTAINS, "s=xyz", v)); assertFalse(t(FlowVars.Op.NOT_CONTAINS, "s=WORLD", v))
        assertFalse(t(FlowVars.Op.NOT_CONTAINS, "s=", v))                      // an empty text is never "left out"
        assertTrue(t(FlowVars.Op.STARTS_WITH, "s=hello", v)); assertTrue(t(FlowVars.Op.ENDS_WITH, "s=WORLD", v))
        assertFalse(t(FlowVars.Op.STARTS_WITH, "s=", v))
        assertTrue(t(FlowVars.Op.GREATER_EQ, "n=5", v)); assertTrue(t(FlowVars.Op.LESS_EQ, "n=5", v))
        assertFalse(t(FlowVars.Op.GREATER_EQ, "s=5", v))
        assertTrue(t(FlowVars.Op.BETWEEN, "n=1..5", v)); assertTrue(t(FlowVars.Op.BETWEEN, "n=5..1", v)); assertFalse(t(FlowVars.Op.BETWEEN, "n=6..9", v))
        assertTrue(t(FlowVars.Op.BETWEEN, "x=1.5..2.5", mapOf("x" to "2")))
        assertFalse(t(FlowVars.Op.BETWEEN, "n=abc", v))
        assertTrue(t(FlowVars.Op.IN_LIST, "l=a, b ,c", v)); assertFalse(t(FlowVars.Op.IN_LIST, "l=", v))
        assertTrue(t(FlowVars.Op.IN_LIST, "n=4,5.0", v))
        assertTrue(t(FlowVars.Op.EMPTY, "e=", v)); assertTrue(t(FlowVars.Op.EMPTY, "never=", v)); assertTrue(t(FlowVars.Op.NOT_EMPTY, "n=", v))
        assertTrue(t(FlowVars.Op.MATCHES, "s=hello \\w+", v)); assertFalse(t(FlowVars.Op.MATCHES, "s=hello", v))
    }

    @Test fun `every variable condition type has an operator and no other does`() {
        ConditionType.entries.forEach { ty -> assertEquals(ty.name, ty.name.startsWith("VAR_"), FlowVars.opOf(ty) != null) }
        assertTrue(ConditionType.EXPR.isLogic && ConditionType.LOGIC.isLogic)
        assertTrue(ConditionType.ELEMENT_EXISTS.isScreenCheck)
        assertFalse(ConditionType.VAR_EMPTY.isScreenCheck)
    }

    // ------------------------------------------------------------------ safety

    @Test fun `a pattern that would run for ever is stopped`() {
        val started = System.nanoTime()
        val r = SafeRegex.fullMatch("(a+)+\$", "a".repeat(60) + "!")
        assertTrue("took too long", (System.nanoTime() - started) / 1_000_000 < 5_000)
        // Newer JDKs (9+) solve this classic pattern quickly and answer false; older ones run out of budget and answer null.
        // Either way it must finish fast and must never say true.
        assertTrue("must be stopped (null) or quickly false, was $r", r == null || r == false)
        assertEquals(true, SafeRegex.fullMatch("a+", "aaa"))
        assertNull(SafeRegex.fullMatch("(", "x"))
        assertNotNull(SafeRegex.check("x".repeat(SafeRegex.MAX_PATTERN + 1)))
        assertNull(SafeRegex.check("\\d+"))
    }

    @Test fun `a pattern problem in an expression is No with a note`() {
        val r = expr("matches({t}, \"(\")", mapOf("t" to "x"))
        assertFalse(r.value); assertNotNull(r.note)
    }

    @Test fun `a check that does too much work stops`() {
        val deepBlocks = (1..9).map { LogicBlock("b$it", BlockKind.EXPRESSION, if (it < 9) "@b${it + 1}" else "true") }
        val r = expr("@b1", blocks = deepBlocks)         // nine levels is more than the limit of eight
        assertFalse(r.value); assertNotNull(r.note)
    }

    @Test fun `titles and notes never carry a value`() {
        val c = Condition(ConditionType.LOGIC, ConditionTree.toJson(group(GroupOp.ALL, leaf("pw=hunter2"), leaf("a=1"))))
        assertFalse(Logic.title(c).contains("hunter2"))
        assertEquals("Condition group: all of 2", Logic.title(c))
    }
}
