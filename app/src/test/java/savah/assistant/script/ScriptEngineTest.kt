package savah.assistant.script

import savah.assistant.core.*
import savah.assistant.debug.*
import savah.assistant.vars.VarSpace
import org.junit.Assert.*
import org.junit.Test

private class Collect : ScriptSink {
    val logs = ArrayList<ScriptLogEntry>()
    val traces = ArrayList<ScriptTrace>()
    override fun log(e: ScriptLogEntry) { logs += e }
    override fun trace(t: ScriptTrace) { traces += t }
    override fun vars(list: List<VarInfo>) {}
    override fun flush() {}
    fun texts() = logs.map { it.text }
}

private const val PKG = "com.example.app"
private val ALL = ScriptPermission.entries.toSet()

private fun flow() = Workflow("f1", "Test flow", targetPackage = PKG)

private fun run(
    src: String, granted: Set<ScriptPermission> = ALL, device: DeviceIO = FakeDevice(), timing: Timing = VirtualTiming(),
    limits: ScriptLimits = ScriptLimits(), space: VarSpace? = null, sink: ScriptSink = NoSink, debug: ScriptDebugControl? = null,
    mode: DebugMode = DebugMode.SIMULATE, wf: Workflow = flow()
): ScriptOutcome {
    val script = FlowScript(source = src, granted = granted, limits = limits, enabled = true)
    val host = ScriptHost(wf, script, mode, device, timing, space, setOf(PKG), sink, fixedTime = "12:30", fixedDate = "2026-12-10", debug = debug)
    return ScriptEngine.execute(src, host)
}

private fun space(vararg decls: VarDecl) = VarSpace(emptyList(), "f1", "Test flow", decls.toList(), emptyMap())

/** The engine end to end: what a script may do, what it may not, and what happens when it goes wrong. */
class ScriptEngineTest {

    @Test fun `a script runs and writes to the console`() {
        val c = Collect()
        val o = run("console.log('hi', 1 + 2, true, null, [1,2], {a: 1});", sink = c)
        assertEquals(OutcomeKind.FINISHED, o.kind); assertTrue(o.ok)
        assertEquals("hi 3 true null [1,2] {\"a\":1}", c.texts().single())
    }

    @Test fun `return works at the top and line numbers are the person's own`() {
        val c = Collect()
        val o = run("console.log('a');\nif (true) return;\nconsole.log('b');", sink = c)
        assertTrue(o.ok)
        assertEquals(listOf("a"), c.texts())
        assertEquals(1, c.logs[0].line)
    }

    @Test fun `a click taps what is there and an optional click reports false`() {
        val dev = FakeDevice().also { it.present += "OK" }
        val c = Collect()
        val o = run("console.log(av.click('OK'), av.click('Nope', {optional: true, timeout: 300}));", device = dev, sink = c)
        assertTrue(o.ok)
        assertEquals("true false", c.texts().single())
        assertEquals(listOf("OK"), dev.clicks)
    }

    @Test fun `a click that never finds its target fails the run with the line`() {
        val o = run("console.log('x');\nav.click('Missing', {timeout: 400});")
        assertEquals(OutcomeKind.ERROR, o.kind); assertFalse(o.ok)
        assertEquals(2, o.problem!!.line)
        assertTrue(o.detail, o.detail.contains("Click failed"))
    }

    @Test fun `a script can catch a failed click but not a stop or a fail`() {
        val c = Collect()
        val o = run("try { av.click('Missing', {timeout: 300}); } catch (e) { console.log('caught'); }\ntry { av.fail('no'); } catch (e) { console.log('swallowed'); } finally { console.log('finally'); }", sink = c)
        assertEquals(OutcomeKind.FAILED, o.kind)
        assertEquals(listOf("caught"), c.texts())
        val s = run("try { av.stop('done'); } catch (e) { console.log('swallowed'); }")
        assertEquals(OutcomeKind.STOPPED, s.kind); assertTrue(s.ok); assertEquals("done", s.detail)
    }

    @Test fun `a call without its permission stops the run and names the permission`() {
        val o = run("av.click('OK');", granted = emptySet())
        assertEquals(OutcomeKind.PERMISSION, o.kind); assertFalse(o.ok)
        assertTrue(o.detail, o.detail.contains(ScriptPermission.SCREEN_ACT.label))
        val dev = FakeDevice().also { it.present += "OK" }
        run("av.click('OK');", granted = emptySet(), device = dev)
        assertTrue("nothing may be tapped without the permission", dev.clicks.isEmpty())
    }

    @Test fun `a permission error cannot be caught and carried on from`() {
        val c = Collect()
        run("try { av.exists('x'); } catch (e) { console.log('carried on'); }", granted = emptySet(), sink = c)
        assertTrue(c.logs.isEmpty())
    }

    @Test fun `java is out of reach`() {
        for (src in listOf("java.lang.System.exit(0);", "Packages.java.lang.System.exit(0);", "importClass(java.io.File);", "new java.io.File('/');")) {
            val o = run(src)
            assertEquals(src, OutcomeKind.ERROR, o.kind)
        }
        val o = run("console.log(typeof Packages, typeof java, typeof importPackage);", sink = Collect().also { })
        assertTrue(o.ok)
    }

    @Test fun `the host objects cannot be replaced from inside`() {
        val c = Collect()
        val o = run("av.click = function () { console.log('hijacked'); };\nconsole.log('after');", sink = c)
        assertFalse(o.ok)
        assertTrue(c.texts().none { it == "hijacked" || it == "after" })
        val d = Collect()
        run("delete av.click; delete vars.get; console.log(typeof av.click, typeof vars.get);", sink = d)
        assertTrue(d.texts().isEmpty() || d.texts().single() == "function function")
    }

    @Test fun `a loop that never ends stops at the operation limit`() {
        val t0 = System.currentTimeMillis()
        val o = run("while (true) {}", limits = ScriptLimits(maxOps = 50_000))
        assertEquals(OutcomeKind.LIMIT, o.kind)
        assertTrue(o.detail, o.detail.contains("Operation limit"))
        assertTrue(System.currentTimeMillis() - t0 < 5_000)
    }

    @Test fun `too many actions stop the run`() {
        val dev = FakeDevice().also { it.present += "OK" }
        val o = run("for (var i = 0; i < 10; i++) av.click('OK');", device = dev, limits = ScriptLimits(maxActions = 3))
        assertEquals(OutcomeKind.LIMIT, o.kind)
        assertEquals(3, dev.clicks.size)
    }

    @Test fun `a script that sleeps past the time limit times out`() {
        val o = run("av.sleep(60000); av.sleep(60000);", wf = flow().copy(timeoutMs = 60_000))
        assertEquals(OutcomeKind.TIMEOUT, o.kind)
        val ok = run("av.sleep(5000); console.log(av.now());", wf = flow().copy(timeoutMs = 60_000))
        assertTrue(ok.ok)
    }

    @Test fun `endless recursion is caught`() {
        val o = run("function f() { return f() + 1; } f();")
        assertFalse(o.ok)
        assertTrue(o.kind == OutcomeKind.LIMIT || o.kind == OutcomeKind.ERROR)
    }

    @Test fun `a syntax error is reported with its line and nothing runs`() {
        val c = Collect()
        val o = run("console.log('first');\nvar = ;", sink = c)
        assertEquals(OutcomeKind.SYNTAX, o.kind)
        assertEquals(2, o.problem!!.line)
        assertTrue(c.logs.isEmpty())
        assertNotNull(ScriptEngine.syntax("if ("))
        assertNull(ScriptEngine.syntax("return 1;"))
    }

    @Test fun `a runtime error carries its line`() {
        val o = run("var a = 1;\nvar b = 2;\nnope();")
        assertEquals(OutcomeKind.ERROR, o.kind)
        assertEquals(3, o.problem!!.line)
        assertTrue(o.detail, o.detail.contains("nope"))
    }

    @Test fun `variables are typed and temporary ones are limited`() {
        val c = Collect()
        val o = run("vars.set('n', 5); vars.add('n', 2); vars.set('b', true); vars.set('s', 'x');\nconsole.log(vars.get('n') + 1, vars.get('b') === true, vars.get('s'), vars.get('missing', 'fallback'), vars.has('n'), vars.has('zz'), vars.get('time'));", sink = c)
        assertTrue(o.detail, o.ok)
        assertEquals("8 true x fallback true false 12:30", c.texts().single())
        val many = run("for (var i = 0; i < 40; i++) vars.set('v' + i, i);")
        assertEquals(OutcomeKind.ERROR, many.kind)
    }

    @Test fun `variables need their permission and built in names cannot be set`() {
        assertEquals(OutcomeKind.PERMISSION, run("vars.get('x');", granted = emptySet()).kind)
        assertEquals(OutcomeKind.ERROR, run("vars.set('time', '1');").kind)
        assertEquals(OutcomeKind.ERROR, run("vars.set('bad name', '1');").kind)
        assertEquals(OutcomeKind.ERROR, run("vars.set('o', {a: 1});").kind)
    }

    @Test fun `a saved variable keeps its type rules`() {
        val sp = space(VarDecl("count", VarType.NUMBER, "0"))
        val c = Collect()
        val o = run("vars.set('count', 4); console.log(vars.add('count', 1), typeof vars.get('count'));", space = sp, sink = c)
        assertTrue(o.detail, o.ok)
        assertEquals("5 number", c.texts().single())
        assertEquals("5", sp.read("count"))
        val bad = run("vars.set('count', 'words');", space = sp)
        assertEquals(OutcomeKind.ERROR, bad.kind)
        assertEquals("5", sp.read("count"))
    }

    @Test fun `text read from the screen is hidden in the console and kept out of saved variables`() {
        val dev = FakeDevice().also { it.texts["Price"] = ElementRead.Text("Total 5.20 USD") }
        val c = Collect()
        val sp = space(VarDecl("note", VarType.TEXT, ""))
        val o = run("var t = av.text('Price'); console.log('got ' + t); console.log('plain');", device = dev, sink = c, space = sp)
        assertTrue(o.ok)
        assertEquals("got Total 5.20 USD", c.logs[0].text)
        assertFalse(c.logs[0].shown.contains("5.20"))
        assertTrue(c.logs[0].shown.contains(ScriptHost.MASK))
        assertFalse(c.logs[1].hidden)
        val saved = run("vars.set('note', av.text('Price'));", device = dev, space = sp)
        assertEquals(OutcomeKind.ERROR, saved.kind)
        assertEquals("", sp.read("note"))
        val temp = run("vars.set('scratch', av.text('Price')); console.log(vars.get('scratch'));", device = dev, sink = Collect())
        assertTrue("a temporary variable may hold it", temp.ok)
    }

    @Test fun `a password field is never read`() {
        val dev = FakeDevice().also { it.texts["Pass"] = ElementRead.Secret }
        val c = Collect()
        run("console.log(av.text('Pass'));", device = dev, sink = c)
        assertEquals("null", c.texts().single())
        assertEquals(OutcomeKind.ERROR, run("av.read('Pass');", device = dev).kind)
    }

    @Test fun `av check, expr, formula and fmt use the same rules as the steps`() {
        val c = Collect()
        val o = run(
            "vars.set('n', 5); vars.set('name', 'ann');\n" +
                "console.log(av.check('VAR_GREATER', 'n=3'), av.check('VAR_BETWEEN', 'n=1..4'), av.expr('{n} >= 5 and {name} == \"ann\"'), av.formula('{n} * 2 + 1'), av.fmt('hi {name|upper}'));",
            sink = c
        )
        assertTrue(o.detail, o.ok)
        assertEquals("true false true 11 hi ANN", c.texts().single())
        assertEquals(OutcomeKind.ERROR, run("av.check('NOPE', 'x');").kind)
    }

    @Test fun `av matches is whole text and safe`() {
        val c = Collect()
        run("console.log(av.matches('ABC-1234', '[A-Z]{3}-[0-9]{4}'), av.matches('ABC-12345', '[A-Z]{3}-[0-9]{4}'), av.matches('x', '('));", sink = c)
        assertEquals("true false false", c.texts().last())
    }

    @Test fun `launch only opens apps from supported apps`() {
        assertTrue(run("av.launch('$PKG');").ok)
        assertTrue(run("av.launch();").ok)
        assertEquals(OutcomeKind.ERROR, run("av.launch('com.other.app');").kind)
    }

    @Test fun `the screen functions answer from the device and respect a missing service`() {
        val dev = FakeDevice().also { it.present += "A"; it.front = PKG }
        val c = Collect()
        run("console.log(av.exists('A'), av.exists('B'), av.waitFor('B', 500), av.isActive(), av.activeApp(), av.connected());", device = dev, sink = c)
        assertEquals("true false false true $PKG true", c.texts().single())
        dev.isConnected = false
        val c2 = Collect()
        run("console.log(av.exists('A'), av.connected());", device = dev, sink = c2)
        assertEquals("false false", c2.texts().single())
    }

    @Test fun `mode and dry run say how the run touches the phone`() {
        val c = Collect()
        run("console.log(av.mode, av.dryRun, av.flow, av.target);", sink = c)
        assertEquals("simulate true Test flow $PKG", c.texts().single())
        val d = Collect()
        run("console.log(av.mode, av.dryRun);", sink = d, mode = DebugMode.DEVICE)
        assertEquals("device false", d.texts().single())
    }

    @Test fun `the trace holds calls and no values`() {
        val dev = FakeDevice().also { it.present += "Secret label" }
        val c = Collect()
        val o = run("av.click('Secret label');\nav.sleep(10);", device = dev, sink = c)
        assertEquals(listOf("click", "sleep"), c.traces.map { it.call })
        assertTrue(o.steps.none { it.label.contains("Secret") })
        assertEquals("Line 1 · click", o.steps[0].label)
    }

    @Test fun `every entry of the catalog exists in the engine`() {
        val sb = StringBuilder()
        for (e in ScriptApi.all) {
            val check = if (e.isCall) "typeof ${e.name} === 'function'" else "typeof ${e.name} !== 'undefined'"
            sb.append("if (!($check)) console.error('missing ${e.name}');\n")
        }
        val c = Collect()
        val o = run(sb.toString(), sink = c)
        assertTrue(o.detail, o.ok)
        assertEquals(emptyList<String>(), c.texts())
    }

    @Test fun `a breakpoint pauses on its line and shows the values so far`() {
        val ctl = ScriptDebugControl(setOf(3))
        var line = 0
        var locals = emptyList<ScriptLocal>()
        ctl.listener = { info -> if (info != null) { line = info.line; locals = info.locals; ctl.send(DebugCommand.CONTINUE) } }
        val c = Collect()
        val o = run("var a = 1;\nvar b = 2;\nconsole.log(a + b);", debug = ctl, sink = c)
        assertTrue(o.detail, o.ok)
        assertEquals(3, line)
        assertTrue(locals.any { it.name == "a" && it.value == "1" })
        assertEquals(listOf("3"), c.texts())
    }

    @Test fun `stepping goes line by line and over a function call`() {
        val ctl = ScriptDebugControl(emptySet(), startPaused = true)
        val seen = ArrayList<Int>()
        ctl.listener = { info -> if (info != null) { seen += info.line; ctl.send(DebugCommand.STEP_OVER) } }
        val o = run("function f() {\n  return 1;\n}\nvar x = f();\nvar y = 2;", debug = ctl)
        assertTrue(o.detail, o.ok)
        assertFalse("stepping over must not enter the function body", 2 in seen)
        assertTrue(4 in seen && 5 in seen)
    }

    @Test fun `aborting a paused run ends it`() {
        val ctl = ScriptDebugControl(setOf(1))
        ctl.listener = { info -> if (info != null) ctl.send(DebugCommand.ABORT) }
        val o = run("var a = 1;", debug = ctl)
        assertEquals(OutcomeKind.CANCELLED, o.kind)
    }
}
