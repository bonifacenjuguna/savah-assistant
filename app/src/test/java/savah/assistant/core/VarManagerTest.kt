package savah.assistant.core

import savah.assistant.vars.GlobalVar
import savah.assistant.vars.VarHealth
import savah.assistant.vars.VarRules
import savah.assistant.vars.VarSpace
import savah.assistant.vars.VarState
import org.junit.Assert.*
import org.junit.Test

/**
 * Variable Manager rules that only this file covers, written against VarDecl, VarRules, VarSpace and VarHealth.
 *
 * It replaces the tests of the old VarDef / VarBook model. Most of those scenarios now live elsewhere and were retired:
 * types and names (VarRulesTest), read-only and screen-text rules (VarSpaceTest, InterpreterVariablesTest), reads and writes,
 * rename, health, local definitions in the flow json, export, import and the store's json (VarUsageTest).
 * The old "a flow only sees the globals it names" rule is gone on purpose: a flow now sees every global.
 */
class VarManagerTest {
    private fun flow(id: String, vararg steps: Step) = Workflow(id, "Flow $id", steps = steps.toList())

    @Test fun `text is kept exactly as written while other types are tidied`() {
        assertEquals(" as is ", VarRules.normalise(VarType.TEXT, " as is ").value)
        assertEquals("3", VarRules.normalise(VarType.NUMBER, " 3.0 ").value)
        assertEquals("2.5", VarRules.normalise(VarType.NUMBER, "2.50").value)
        assertEquals("true", VarRules.normalise(VarType.BOOLEAN, "Yes").value)
        assertEquals("false", VarRules.normalise(VarType.BOOLEAN, "0").value)
        assertFalse(VarRules.normalise(VarType.NUMBER, "abc").ok)
        assertFalse(VarRules.normalise(VarType.BOOLEAN, "maybe").ok)
    }

    @Test fun `a blank starting value means not set, whatever the type`() {
        // The old model filled in 0 or false. Now empty means "not set yet" for every type.
        for (t in VarType.entries) assertEquals("", VarRules.safeInitial(VarDecl("v", t)))
    }

    @Test fun `a value that still fits after a settings change is kept and one that does not starts again`() {
        val n = VarDecl("n", VarType.NUMBER, "5")
        assertEquals("9", VarRules.validate(n.copy(initial = "7"), "9").value)          // changed starting value: 9 still fits
        val asYesNo = n.copy(type = VarType.BOOLEAN, initial = "")
        assertFalse(VarRules.validate(asYesNo, "9").ok)                                  // 9 is not a yes/no ...
        assertEquals("", VarRules.safeInitial(asYesNo))                                  // ... so it goes back to the starting value
        assertFalse(VarRules.validate(n.copy(max = 8.0), "9").ok)                        // a new range can push a value out as well
    }

    @Test fun `saved local values belong to one flow`() {
        val n = VarDecl("n", VarType.NUMBER, "0")
        val first = VarSpace(emptyList(), "f1", "One", listOf(n), mapOf("n" to VarState("4")))
        val second = VarSpace(emptyList(), "f2", "Two", listOf(n), emptyMap())
        assertEquals("4", first.read("n"))
        assertEquals("0", second.read("n"))
    }

    @Test fun `a flow sees every global, used or not`() {
        val globals = listOf("a", "b").map { GlobalVar(VarDecl(it, initial = "x"), VarState("x")) }
        val s = VarSpace(globals, "f1", "Flow", emptyList(), emptyMap())
        assertEquals(setOf("a", "b"), s.snapshot().keys)
    }

    @Test fun `a variable the flow sets itself is not reported as never set`() {
        val own = flow("a", Step(ActionType.SET_VAR, "t=1"), Step(ActionType.NOTIFY, "{t}"))
        assertTrue(VarHealth.check(emptyList(), listOf(own)).none { it.title.contains("never set") })
        val typo = flow("b", Step(ActionType.NOTIFY, "{typo}"))
        assertTrue(VarHealth.check(emptyList(), listOf(typo)).any { it.title.contains("never set") && it.name == "typo" })
    }

    @Test fun `a rename may not merge two variables or take a built-in name`() {
        val taken = listOf("a", "b")
        assertNotNull(VarRules.checkName("b", taken.filter { !it.equals("a", true) }))
        assertNotNull(VarRules.checkName("time", taken))
        assertNull(VarRules.checkName("c", taken.filter { !it.equals("a", true) }))
    }
}
