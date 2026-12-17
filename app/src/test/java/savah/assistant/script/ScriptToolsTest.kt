package savah.assistant.script

import org.junit.Assert.*
import org.junit.Test

/** The lexer, the reader that finds what a script needs, the linter and the library format. All plain Kotlin, no engine needed. */
class ScriptToolsTest {

    @Test fun `the lexer tells a regular expression from a division`() {
        val a = ScriptLexer.lex("var x = a / b / c;").map { it.kind }
        assertFalse(Tok.REGEX in a)
        val b = ScriptLexer.lex("var m = /[0-9]+/.exec(s);").map { it.kind }
        assertTrue(Tok.REGEX in b)
    }

    @Test fun `unfinished strings and comments never throw and end where the text ends`() {
        for (src in listOf("var s = \"abc", "/* never closed", "var t = `abc \${1 + ", "// only a comment", "'")) {
            val toks = ScriptLexer.lex(src)
            assertTrue(toks.all { it.end <= src.length && it.start < it.end })
        }
    }

    @Test fun `a keyword after a dot is a plain name`() {
        val src = "p.catch(x)"
        val kinds = ScriptLexer.lex(src).filter { it.kind != Tok.SPACE }.map { src.substring(it.start, it.end) to it.kind }
        assertEquals(Tok.IDENT, kinds.first { it.first == "catch" }.second)
    }

    @Test fun `reading a script finds the permissions it needs and the variables it names`() {
        val f = ScriptScan.analyze("""
            if (av.exists("OK")) av.click("OK");
            av.launch("com.example.app");
            vars.set("count", 1);
            var n = vars.get("total");
            // av.screenshot() in a comment does not count
            var s = "av.toast(x)";
        """.trimIndent())
        assertEquals(setOf(ScriptPermission.SCREEN_READ, ScriptPermission.SCREEN_ACT, ScriptPermission.APPS, ScriptPermission.VARIABLES), f.needs)
        assertEquals(setOf("total"), f.varsRead)
        assertEquals(setOf("count"), f.varsWritten)
        assertEquals(listOf("OK"), f.literals("av.click"))
    }

    @Test fun `av check needs what its condition type reads`() {
        assertTrue(ScriptPermission.VARIABLES in ScriptScan.analyze("av.check(\"VAR_EQUALS\", \"n=1\")").needs)
        assertTrue(ScriptPermission.SCREEN_READ in ScriptScan.analyze("av.check(\"ELEMENT_MISSING\", \"x\")").needs)
        assertTrue(ScriptPermission.SCREEN_READ in ScriptScan.analyze("av.expr(\"onScreen(\\\"x\\\")\")").needs)
    }

    @Test fun `a script flow is described to the rest of the app as the steps it amounts to`() {
        val steps = ScriptScan.steps("av.click(\"Pay now\"); av.launch(\"com.x\"); av.screenshot(); av.click(label);")
        assertEquals(listOf("Pay now", "com.x", "", "…"), steps.map { it.target })
    }

    @Test fun `unknown api names are errors with a suggestion`() {
        val p = ScriptLint.check("av.clik(\"x\");").single { it.isError }
        assertTrue(p.message.contains("av.clik"))
        assertEquals("Did you mean av.click?", p.hint)
        assertEquals(1, p.line)
    }

    @Test fun `syntax the engine lacks is named in plain words`() {
        val msgs = ScriptLint.check("class A {}\nasync function f() {}\nvar x = a?.b;\nvar y = a ?? b;\nawait av.click(\"x\");").filter { it.isError }.map { it.message }
        assertTrue(msgs.any { it.startsWith("Classes") })
        assertTrue(msgs.any { it.startsWith("async") })
        assertTrue(msgs.any { it.startsWith("?.") })
        assertTrue(msgs.any { it.startsWith("??") })
        assertTrue(msgs.any { it.startsWith("await") })
    }

    @Test fun `a decimal after a question mark is not optional chaining`() {
        assertTrue(ScriptLint.check("var x = ok ?.5 : 1;").none { it.isError })
    }

    @Test fun `a missing permission is a warning on its first use`() {
        val ps = ScriptLint.check("av.click(\"a\");\nav.click(\"b\");", granted = emptySet())
        val w = ps.filter { it.level == ProblemLevel.WARNING && it.message.contains("permission") }
        assertEquals(1, w.size)
        assertEquals(1, w[0].line)
        assertTrue(ScriptLint.check("av.click(\"a\");", granted = setOf(ScriptPermission.SCREEN_ACT)).none { it.message.contains("permission") })
    }

    @Test fun `a loop with no way out is warned about and one with a break is not`() {
        assertTrue(ScriptLint.check("while (true) { av.sleep(10); }").any { it.level == ProblemLevel.WARNING && it.message.contains("loop") })
        assertTrue(ScriptLint.check("while (true) { if (x) break; }").none { it.message.contains("loop") })
        assertTrue(ScriptLint.check("for (;;) { av.stop(); }").none { it.message.contains("loop") })
    }

    @Test fun `variable names and expressions are checked when they are written out`() {
        assertTrue(ScriptLint.check("vars.set(\"1bad\", 1);").any { it.isError })
        assertTrue(ScriptLint.check("vars.set(\"time\", 1);").any { it.isError })
        assertTrue(ScriptLint.check("av.expr(\"{a} >\");").any { it.isError })
        assertTrue(ScriptLint.check("av.expr(\"{a} > 1\");").none { it.isError })
        assertTrue(ScriptLint.check("av.check(\"NOT_A_TYPE\", \"x\");").any { it.isError })
    }

    @Test fun `calling a value as a function is an error`() {
        assertTrue(ScriptLint.check("av.mode();").any { it.isError })
        assertTrue(ScriptLint.check("var m = av.mode;").none { it.isError })
    }

    @Test fun `every catalog entry is spelled the way the editor offers it`() {
        for (e in ScriptApi.all) {
            assertTrue(e.name, e.name == "sleep" || e.name.startsWith(e.owner + "."))
            assertTrue(e.name, e.back in 0..e.snippet.length)
        }
        assertEquals(ScriptApi.all.size, ScriptApi.all.map { it.name }.toSet().size)
    }

    @Test fun `suggestions follow what is typed`() {
        assertTrue(ScriptApi.suggest("av.cl").any { it.name == "av.click" })
        assertTrue(ScriptApi.suggest("vars.").size >= 4)
        assertTrue(ScriptApi.suggest("zzz.").isEmpty())
        assertTrue(ScriptApi.suggest("cons").any { it.name == "console" })
        assertTrue(ScriptApi.suggest("av.click").none { it.name == "av.click" })
    }

    @Test fun `a script round trips through the flow format and loses its permissions on import`() {
        val s = FlowScript(source = "av.click(\"x\");", granted = setOf(ScriptPermission.SCREEN_ACT), limits = ScriptLimits(5_000_000L, 40, 30), enabled = true)
        val back = s.toJson().toFlowScript()
        assertEquals(s, back)
        assertTrue(back.withoutGrants().granted.isEmpty())
        assertEquals(FlowScript(), org.json.JSONObject("{}").toFlowScript().copy(source = ""))
    }

    @Test fun `limits can never be set above the fixed ceilings`() {
        val l = ScriptLimits(Long.MAX_VALUE, Int.MAX_VALUE, Int.MAX_VALUE).clamped()
        assertEquals(ScriptCaps.MAX_OPS_CEILING, l.maxOps)
        assertEquals(ScriptCaps.MAX_ACTIONS_CEILING, l.maxActions)
        assertEquals(ScriptCaps.MAX_SECONDS_CEILING, l.maxSeconds)
        assertTrue(ScriptLimits(0, 0, -5).clamped().maxOps >= 10_000L)
    }

    @Test fun `the share file carries a header and brings back the name and the code`() {
        val item = ScriptItem("1", "Tap thing", "Taps the thing", ScriptLanguage.JAVASCRIPT, "av.click(\"Thing\");\n")
        val text = ScriptShare.export(item)
        assertTrue(text.startsWith("/* savah-script"))
        assertTrue(text.contains("Permissions are not included"))
        val r = ScriptShare.parse(text, "x.js").parsed!!
        assertEquals("Tap thing", r.name)
        assertEquals("Taps the thing", r.description)
        assertEquals("av.click(\"Thing\");\n", r.source)
    }

    @Test fun `a plain js file imports with the file name, and junk is refused`() {
        assertEquals("hello", ScriptShare.parse("console.log(1);", "hello.js").parsed!!.name)
        assertNotNull(ScriptShare.parse("// only a comment", "x.js").error)
        assertNotNull(ScriptShare.parse("a\u0000b", "x.js").error)
        assertNotNull(ScriptShare.parse("x".repeat(ScriptShare.MAX_FILE + 1), "x.js").error)
    }

    @Test fun `the library codec survives damage`() {
        val items = listOf(ScriptItem("a", "One", "", ScriptLanguage.JAVASCRIPT, "x", listOf("t"), 1L, 2L, true))
        assertEquals(items, ScriptLibraryCodec.parse(ScriptLibraryCodec.toJson(items)))
        assertTrue(ScriptLibraryCodec.parse("not json").isEmpty())
        assertEquals(1, ScriptLibraryCodec.parse("[{\"id\":\"a\"},{\"id\":\"a\"},{}]").size)
    }

    @Test fun `library names stay unique`() {
        ScriptRepo.persist = null
        ScriptRepo.load("[]")
        val a = ScriptRepo.add("Same", "", "x", now = 1L)!!
        val b = ScriptRepo.add("Same", "", "y", now = 2L)!!
        assertEquals("Same", a.name); assertEquals("Same 2", b.name)
        ScriptRepo.remove(a.id)
        assertEquals(1, ScriptRepo.items.value.size)
        ScriptRepo.load("[]")
    }
}
