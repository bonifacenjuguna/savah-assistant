package savah.assistant.script

import savah.assistant.core.*
import savah.assistant.debug.*
import savah.assistant.vars.VarSpace
import org.junit.Assert.*
import org.junit.Test

private const val PKG = "com.example.app"

private fun runScript(src: String, device: DeviceIO, timing: Timing = VirtualTiming(), space: VarSpace? = null): ScriptOutcome {
    val wf = Workflow("f1", "Test flow", targetPackage = PKG)
    val script = FlowScript(source = src, granted = ScriptPermission.entries.toSet(), enabled = true)
    return ScriptEngine.execute(src, ScriptHost(wf, script, DebugMode.SIMULATE, device, timing, space, setOf(PKG), NoSink, fixedTime = "12:30", fixedDate = "2026-12-10"))
}

/** Steps and Canvas written as a script, and the examples that ship with the app. */
class ScriptGenerationTest {

    private fun interpret(w: Workflow, dev: DeviceIO) {
        val i = FlowInterpreter(dev, VirtualTiming())
        try { blocking { i.run(w, w.graph!!) } } catch (e: FlowStop) { }
    }

    @Test fun `quoting handles quotes, backslashes and line breaks`() {
        assertEquals("\"a\\\"b\\\\c\\nd\"", FlowToScript.quote("a\"b\\c\nd"))
        val src = "var s = " + FlowToScript.quote("x\"y\\z\n\tend") + ";"
        assertNull(ScriptEngine.syntax(src))
    }

    @Test fun `every kind of step becomes the call that does the same`() {
        val w = FlowBuilder()
            .action("a", ActionType.CLICK, "Pay {name}")
            .action("b", ActionType.WAIT, "1500")
            .action("c", ActionType.SCROLL_FORWARD, "")
            .action("d", ActionType.LAUNCH_APP, "com.example.app")
            .action("e", ActionType.SCREENSHOT)
            .action("f", ActionType.NOTIFY, "hi")
            .action("g", ActionType.BACK)
            .action("h", ActionType.HOME)
            .action("i", ActionType.SET_VAR, "n={n}+1")
            .action("j", ActionType.SET_VAR, "t=hello")
            .action("k", ActionType.SET_VAR, "x==1+2")
            .action("l", ActionType.READ_TEXT, "p=Total")
            .action("m", ActionType.READ_OCR, "o=")
            .action("n", ActionType.STOP)
            .workflow()
        val g = FlowToScript.generate(w)
        for (expected in listOf(
            "av.click(av.fmt(\"Pay {name}\"));", "av.sleep(1500);", "av.scrollForward();", "av.launch(\"com.example.app\");", "av.screenshot();",
            "av.toast(\"hi\");", "av.back();", "av.home();", "vars.set(\"n\", Number(vars.get(\"n\")) + 1);", "vars.set(\"t\", \"hello\");",
            "vars.set(\"x\", av.formula(\"1+2\"));", "vars.set(\"p\", av.read(\"Total\"));", "vars.set(\"o\", av.readScreen());", "av.stop();"
        )) assertTrue("missing: $expected in\n${g.source}", g.source.contains(expected))
        assertNull(ScriptEngine.syntax(g.source))
        assertTrue(ScriptLint.check(g.source).none { it.isError })
        assertTrue(g.source.startsWith("// Test flow"))
    }

    @Test fun `a step that may fail and carry on becomes an optional call`() {
        val w = FlowBuilder().action("a", ActionType.CLICK, "X", FailureMode.CONTINUE, 8000).workflow()
        assertTrue(FlowToScript.generate(w).source.contains("av.click(\"X\", { timeout: 8000, optional: true });"))
    }

    @Test fun `a condition becomes an if with both paths`() {
        val w = FlowBuilder().cond("c", ConditionType.ELEMENT_EXISTS, "X")
            .action("y", ActionType.CLICK, "Y", after = "c", port = 0)
            .action("n", ActionType.CLICK, "N", after = "c", port = 1).workflow()
        val s = FlowToScript.generate(w).source
        assertTrue(s, s.contains("if (av.exists(\"X\")) {"))
        assertTrue(s, s.contains("} else {"))
        assertNull(ScriptEngine.syntax(s))
        val v = FlowBuilder().cond("c", ConditionType.VAR_GREATER, "n=3").workflow()
        assertTrue(FlowToScript.generate(v).source.contains("av.check(\"VAR_GREATER\", \"n=3\")"))
    }

    @Test fun `a script written from the steps does what the steps do, merge included`() {
        fun flowOf() = FlowBuilder().cond("c", ConditionType.ELEMENT_EXISTS, "X")
            .action("y", ActionType.CLICK, "Y", after = "c", port = 0)
            .action("n", ActionType.CLICK, "N", after = "c", port = 1)
            .action("m", ActionType.CLICK, "M", after = "y")
            .edge("n", 0, "m")
            .workflow()
        for (present in listOf(setOf("X", "Y", "M"), setOf("N", "M"))) {
            val w = flowOf()
            val byStepsDev = FakeDevice().also { it.present += present }
            interpret(w, byStepsDev)
            val src = FlowToScript.generate(w).source
            assertTrue(src, src.contains("function step_m()"))
            val byScriptDev = FakeDevice().also { it.present += present }
            val o = runScript(src, byScriptDev)
            assertTrue("$present: ${o.detail}\n$src", o.ok)
            assertEquals(byStepsDev.clicks, byScriptDev.clicks)
            assertTrue(byScriptDev.clicks.isNotEmpty())
        }
    }

    @Test fun `steps not connected to the trigger are left out and said so`() {
        val b = FlowBuilder().action("a", ActionType.CLICK, "A")
        val w = b.workflow().let { it.copy(graph = it.graph!!.copy(nodes = it.graph!!.nodes + FlowNode("loose", NodeKind.ACTION, 0f, 0f, step = Step(ActionType.CLICK, "Loose")))) }
        val g = FlowToScript.generate(w)
        assertFalse(g.source.contains("Loose"))
        assertTrue(g.notes.any { it.contains("not connected") })
    }

    @Test fun `a flow with nothing connected still gives a valid script`() {
        val g = FlowToScript.generate(Workflow("x", "Empty", graph = FlowGraph(nodes = listOf(FlowNode("t", NodeKind.TRIGGER, 0f, 0f)), edges = emptyList())))
        assertNull(ScriptEngine.syntax(g.source))
    }

    @Test fun `every example is free of errors and runs to the end in a simulation`() {
        assertTrue(ScriptExamples.all.size >= 10)
        assertEquals(ScriptExamples.all.size, ScriptExamples.all.map { it.id }.toSet().size)
        for (e in ScriptExamples.all) {
            val problems = ScriptLint.check(e.source, ScriptPermission.entries.toSet())
            assertTrue("${e.id}: $problems", problems.none { it.isError })
            assertNull(e.id, ScriptEngine.syntax(e.source))
            val timing = VirtualTiming()
            val decls = if (e.setup.isNotBlank()) listOf(VarDecl(e.setup, VarType.NUMBER, "0")) else emptyList()
            val sp = VarSpace(emptyList(), "f1", "Test flow", decls, emptyMap())
            val o = runScript(e.source, SimulatedDevice(Scenario.HAPPY, timing, PKG), timing, sp)
            assertTrue("${e.id}: ${o.kind} ${o.detail}", o.kind == OutcomeKind.FINISHED || o.kind == OutcomeKind.STOPPED)
        }
    }

    @Test fun `the starter script is valid and every example names what it needs`() {
        assertNull(ScriptEngine.syntax(ScriptExamples.starter))
        assertTrue(ScriptExamples.starter.length < 400)
        assertTrue(ScriptExamples.find("wait-and-tap")!!.needs().containsAll(setOf(ScriptPermission.SCREEN_READ, ScriptPermission.SCREEN_ACT)))
        assertTrue(ScriptExamples.find("hello")!!.needs().none { it.risk >= 2 })
    }

    @Test fun `a script flow is seen by the rest of the app as what it does`() {
        val w = Workflow("f", "S", targetPackage = PKG, script = FlowScript(source = "av.click('Pay now'); if (av.exists('x')) av.screenshot();", enabled = true))
        assertTrue(w.runsScript)
        assertTrue(w.hasContent()); assertTrue(w.hasConditions())
        assertEquals(listOf(ActionType.CLICK, ActionType.SCREENSHOT), w.allSteps().map { it.action })
        val off = w.copy(script = w.script!!.copy(enabled = false))
        assertFalse(off.runsScript)
        assertTrue(off.allSteps().isEmpty())
    }

    @Test fun `a flow keeps its script through its saved form, permissions included`() {
        val w = Workflow("f", "S", script = FlowScript(source = "av.back();", granted = setOf(ScriptPermission.SCREEN_ACT), enabled = true))
        val back = w.toJson().toWorkflow()
        assertEquals(w.script, back.script)
        assertNull(Workflow("g", "T").toJson().toWorkflow().script)
    }

    @Test fun `flow issues for a script flow block on errors and missing permissions`() {
        val apps = setOf(PKG)
        fun w(src: String, granted: Set<ScriptPermission> = emptySet()) = Workflow("f", "S", targetPackage = PKG, script = FlowScript(source = src, granted = granted, enabled = true))
        assertTrue(ScriptChecks.issues(w(""), apps).any { it.blocking })
        assertTrue(ScriptChecks.issues(w("var = ;"), apps).any { it.blocking })
        assertTrue(ScriptChecks.issues(w("av.click('x');"), apps).any { it.blocking && it.message.contains("permission") })
        assertTrue(ScriptChecks.issues(w("av.click('x');", setOf(ScriptPermission.SCREEN_ACT)), apps).none { it.blocking })
        assertTrue(ScriptChecks.issues(w("console.log(1);").copy(targetPackage = "com.other"), apps).any { it.blocking })
        val py = w("print(1)").copy(script = FlowScript(ScriptLanguage.PYTHON, "print(1)", enabled = true))
        assertTrue(ScriptChecks.issues(py, apps).any { it.blocking && it.message.contains("Python") })
    }

    @Test fun `tidy fixes indentation by brackets and leaves multi line text alone`() {
        val messy = "function f() {\nvar a = 1;   \n    if (a) {\nreturn a;\n}\n}\nvar s = `x\n   y`;\n"
        val expected = "function f() {\n  var a = 1;\n  if (a) {\n    return a;\n  }\n}\nvar s = `x\n   y`;\n"
        assertEquals(expected, savah.assistant.ui.ScriptEditing.tidy(messy))
    }
}
