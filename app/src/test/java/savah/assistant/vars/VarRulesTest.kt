package savah.assistant.vars

import savah.assistant.core.FlowVars
import savah.assistant.core.VarDecl
import savah.assistant.core.VarType
import org.junit.Assert.*
import org.junit.Test

class VarRulesTest {
    @Test fun `names follow the flow rules and avoid built-ins`() {
        assertNull(VarRules.checkName("count", emptyList()))
        assertNotNull(VarRules.checkName("", emptyList()))
        assertNotNull(VarRules.checkName("1abc", emptyList()))
        assertNotNull(VarRules.checkName("a-b", emptyList()))
        assertTrue(VarRules.checkName("time", emptyList())!!.contains("built in"))
        assertNotNull(VarRules.checkName("weekday", emptyList()))
    }

    @Test fun `a name that differs only by case counts as taken`() {
        assertNotNull(VarRules.checkName("Count", listOf("count")))
        assertNull(VarRules.checkName("total", listOf("count")))
    }

    @Test fun `numbers are strict and written in one form`() {
        assertEquals("3", VarRules.normalise(VarType.NUMBER, " 3.0 ").value)
        assertEquals("-0.5", VarRules.normalise(VarType.NUMBER, "-.5").value)
        assertEquals("1000", VarRules.normalise(VarType.NUMBER, "1e3").value)
        for (bad in listOf("abc", "NaN", "Infinity", "1.5f", "0x10", "1,5", "1 2")) assertFalse("$bad should be refused", VarRules.normalise(VarType.NUMBER, bad).ok)
    }

    @Test fun `empty is always allowed and means not set`() {
        VarType.entries.forEach { assertTrue(VarRules.normalise(it, "").ok); assertEquals("", VarRules.normalise(it, "  ").value.trim()) }
    }

    @Test fun `screen text gives its one number`() {
        assertEquals("1234.5", VarRules.normalise(VarType.NUMBER, "Total: \$1,234.50 USD", lenient = true).value)
        assertEquals("1234.5", VarRules.normalise(VarType.NUMBER, "1.234,50 €", lenient = true).value)
        assertEquals("12.5", VarRules.normalise(VarType.NUMBER, "12,5 kg", lenient = true).value)
        assertEquals("-7", VarRules.normalise(VarType.NUMBER, "Balance -7", lenient = true).value)
        assertEquals("1234567", VarRules.normalise(VarType.NUMBER, "1.234.567", lenient = true).value)
    }

    @Test fun `screen text with no number or two numbers is refused`() {
        assertFalse(VarRules.normalise(VarType.NUMBER, "no digits here", lenient = true).ok)
        assertFalse(VarRules.normalise(VarType.NUMBER, "3 items for \$12", lenient = true).ok)
        assertFalse("strict mode never searches", VarRules.normalise(VarType.NUMBER, "Total: 5").ok)
    }

    @Test fun `yes no accepts the usual words and keeps true or false`() {
        for (y in listOf("yes", "TRUE", " On ", "1", "y")) assertEquals("true", VarRules.normalise(VarType.BOOLEAN, y).value)
        for (n in listOf("no", "False", "off", "0", "N")) assertEquals("false", VarRules.normalise(VarType.BOOLEAN, n).value)
        assertFalse(VarRules.normalise(VarType.BOOLEAN, "maybe").ok)
    }

    @Test fun `dates and times must be real`() {
        assertEquals("2026-12-31", VarRules.normalise(VarType.DATE, " 2026-12-31 ").value)
        assertFalse(VarRules.normalise(VarType.DATE, "2026-02-30").ok)
        assertFalse(VarRules.normalise(VarType.DATE, "31/12/2026").ok)
        assertEquals("07:05", VarRules.normalise(VarType.TIME, "7:05").value)
        assertFalse(VarRules.normalise(VarType.TIME, "24:00").ok)
        assertFalse(VarRules.normalise(VarType.TIME, "12:60").ok)
    }

    @Test fun `a range is enforced for numbers only`() {
        val d = VarDecl("n", VarType.NUMBER, min = 0.0, max = 10.0)
        assertTrue(VarRules.validate(d, "0").ok); assertTrue(VarRules.validate(d, "10").ok)
        assertFalse(VarRules.validate(d, "-1").ok); assertFalse(VarRules.validate(d, "10.5").ok)
        assertTrue("empty is not out of range", VarRules.validate(d, "").ok)
    }

    @Test fun `an unusable starting value falls back to empty`() {
        assertEquals("", VarRules.safeInitial(VarDecl("n", VarType.NUMBER, initial = "abc")))
        assertEquals("5", VarRules.safeInitial(VarDecl("n", VarType.NUMBER, initial = "5")))
        assertEquals("", VarRules.safeInitial(VarDecl("n", VarType.NUMBER, initial = "50", max = 10.0)))
    }

    @Test fun `a refusal names the variable but never the value`() {
        val d = VarDecl("age", VarType.NUMBER)
        val msg = VarRules.refusal(d, VarRules.validate(d, "secret-text"))
        assertTrue(msg.contains("{age}")); assertFalse(msg.contains("secret-text"))
    }

    @Test fun `guessing a type from a value`() {
        assertEquals(VarType.NUMBER, VarRules.guessType("42")); assertEquals(VarType.DATE, VarRules.guessType("2026-01-02"))
        assertEquals(VarType.TIME, VarRules.guessType("09:30")); assertEquals(VarType.BOOLEAN, VarRules.guessType("yes"))
        assertEquals(VarType.TEXT, VarRules.guessType("hello")); assertEquals(VarType.TEXT, VarRules.guessType(""))
    }

    private fun test(op: FlowVars.Op, spec: String, vars: Map<String, String>, t: VarType?) = VarRules.test(op, spec, vars) { t }

    @Test fun `dates compare by when they are`() {
        val v = mapOf("d" to "2026-03-01")
        assertTrue(test(FlowVars.Op.GREATER, "d=2026-02-28", v, VarType.DATE))
        assertTrue(test(FlowVars.Op.LESS, "d=2026-12-01", v, VarType.DATE))
        assertFalse(test(FlowVars.Op.LESS, "d=2026-01-01", v, VarType.DATE))
    }

    @Test fun `yes equals true and a yes no variable has no order`() {
        val v = mapOf("b" to "true")
        assertTrue(test(FlowVars.Op.EQUALS, "b=yes", v, VarType.BOOLEAN))
        assertFalse(test(FlowVars.Op.EQUALS, "b=no", v, VarType.BOOLEAN))
        assertFalse(test(FlowVars.Op.GREATER, "b=no", v, VarType.BOOLEAN))
    }

    @Test fun `text and number comparisons are exactly as before`() {
        val v = mapOf("n" to "10", "s" to "hello")
        assertTrue(test(FlowVars.Op.GREATER, "n=9", v, VarType.NUMBER)); assertTrue(test(FlowVars.Op.GREATER, "n=9", v, null))
        assertTrue(test(FlowVars.Op.CONTAINS, "s=ell", v, VarType.TEXT))
        assertEquals(FlowVars.test(FlowVars.Op.EQUALS, "s=hello", v), test(FlowVars.Op.EQUALS, "s=hello", v, null))
    }
}
