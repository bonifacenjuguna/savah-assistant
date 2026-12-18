package savah.assistant.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Step 1.1: the contract rejects unknown tools and bad arguments, and accepts good ones. */
class ToolContractTest {

    private class Fake(override val spec: ToolSpec) : Tool {
        override suspend fun execute(args: Map<String, Any?>): ToolResult = ToolResult.Success("ok")
    }

    private val demo = ToolSpec(
        name = "demo", description = "A demo", risk = RiskLevel.LOW, expect = "Nothing",
        args = listOf(
            ArgSpec("text", ArgType.STRING, "Text", maxLength = 10),
            ArgSpec("count", ArgType.INTEGER, "Count", required = false, min = 1.0, max = 5.0),
            ArgSpec("ratio", ArgType.NUMBER, "Ratio", required = false, min = 0.0, max = 1.0),
            ArgSpec("flag", ArgType.BOOLEAN, "Flag", required = false),
            ArgSpec("mode", ArgType.STRING, "Mode", required = false, allowed = listOf("fast", "slow"))
        )
    )

    private fun registry() = ToolRegistry().apply { register(Fake(demo)) }
    private fun codes(v: Validation) = (v as Validation.Invalid).errors.map { it.code }

    // ---- unknown tools ----
    @Test fun unknownToolIsRejected() {
        val v = registry().validate(ToolCall("launch_missiles"))
        assertEquals(listOf(ErrorCode.UNKNOWN_TOOL), codes(v))
    }
    @Test fun unknownToolSuggestsTheNearestName() {
        val v = registry().validate(ToolCall("demp")) as Validation.Invalid
        assertTrue(v.errors.single().message, v.errors.single().message.contains("Did you mean 'demo'"))
    }
    @Test fun farAwayNameGetsNoSuggestion() {
        val v = registry().validate(ToolCall("something_else")) as Validation.Invalid
        assertFalse(v.errors.single().message.contains("Did you mean"))
    }
    @Test fun toolNamesAreCaseSensitive() {
        assertEquals(listOf(ErrorCode.UNKNOWN_TOOL), codes(registry().validate(ToolCall("DEMO", mapOf("text" to "x")))))
    }

    // ---- arguments ----
    @Test fun goodCallPasses() {
        val v = registry().validate(ToolCall("demo", mapOf("text" to "hi", "count" to 3, "flag" to true, "mode" to "fast")))
        assertTrue(v.toString(), v.isValid)
    }
    @Test fun missingRequiredArgumentIsRejected() {
        assertEquals(listOf(ErrorCode.MISSING_ARGUMENT), codes(registry().validate(ToolCall("demo"))))
    }
    @Test fun nullCountsAsMissing() {
        assertEquals(listOf(ErrorCode.MISSING_ARGUMENT), codes(registry().validate(ToolCall("demo", mapOf("text" to null)))))
    }
    @Test fun extraArgumentIsRejected() {
        val v = registry().validate(ToolCall("demo", mapOf("text" to "hi", "extra" to 1)))
        assertEquals(listOf(ErrorCode.UNKNOWN_ARGUMENT), codes(v))
    }
    @Test fun misspeltArgumentGetsAHint() {
        val v = registry().validate(ToolCall("demo", mapOf("txt" to "hi"))) as Validation.Invalid
        assertTrue(v.errors.any { it.code == ErrorCode.UNKNOWN_ARGUMENT && it.message.contains("Did you mean 'text'") })
        assertTrue(v.errors.any { it.code == ErrorCode.MISSING_ARGUMENT })
    }
    @Test fun wrongTypesAreRejected() {
        val r = registry()
        assertEquals(listOf(ErrorCode.WRONG_TYPE), codes(r.validate(ToolCall("demo", mapOf("text" to 5)))))
        assertEquals(listOf(ErrorCode.WRONG_TYPE), codes(r.validate(ToolCall("demo", mapOf("text" to "a", "count" to "3")))))
        assertEquals(listOf(ErrorCode.WRONG_TYPE), codes(r.validate(ToolCall("demo", mapOf("text" to "a", "flag" to "true")))))
        assertEquals(listOf(ErrorCode.WRONG_TYPE), codes(r.validate(ToolCall("demo", mapOf("text" to "a", "count" to true)))))
        assertEquals(listOf(ErrorCode.WRONG_TYPE), codes(r.validate(ToolCall("demo", mapOf("text" to listOf("a"))))))
    }
    @Test fun blankRequiredStringIsRejected() {
        assertEquals(listOf(ErrorCode.EMPTY), codes(registry().validate(ToolCall("demo", mapOf("text" to "   ")))))
    }
    @Test fun tooLongStringIsRejected() {
        assertEquals(listOf(ErrorCode.TOO_LONG), codes(registry().validate(ToolCall("demo", mapOf("text" to "12345678901")))))
        assertTrue(registry().validate(ToolCall("demo", mapOf("text" to "1234567890"))).isValid)
    }
    @Test fun numbersOutsideTheRangeAreRejected() {
        val r = registry()
        assertEquals(listOf(ErrorCode.OUT_OF_RANGE), codes(r.validate(ToolCall("demo", mapOf("text" to "a", "count" to 0)))))
        assertEquals(listOf(ErrorCode.OUT_OF_RANGE), codes(r.validate(ToolCall("demo", mapOf("text" to "a", "count" to 6)))))
        assertEquals(listOf(ErrorCode.OUT_OF_RANGE), codes(r.validate(ToolCall("demo", mapOf("text" to "a", "ratio" to 1.5)))))
        assertTrue(r.validate(ToolCall("demo", mapOf("text" to "a", "count" to 1))).isValid)   // edges are inclusive
        assertTrue(r.validate(ToolCall("demo", mapOf("text" to "a", "count" to 5))).isValid)
    }
    @Test fun nanAndInfinityAreRejected() {
        val r = registry()
        assertEquals(listOf(ErrorCode.OUT_OF_RANGE), codes(r.validate(ToolCall("demo", mapOf("text" to "a", "ratio" to Double.NaN)))))
        assertEquals(listOf(ErrorCode.OUT_OF_RANGE), codes(r.validate(ToolCall("demo", mapOf("text" to "a", "ratio" to Double.POSITIVE_INFINITY)))))
    }
    @Test fun integerAcceptsWholeDecimalsButNotFractions() {
        val r = registry()   // JSON parsers hand over 3.0 for 3
        val ok = r.validate(ToolCall("demo", mapOf("text" to "a", "count" to 3.0))) as Validation.Valid
        assertEquals(3L, ok.args["count"])
        assertEquals(listOf(ErrorCode.WRONG_TYPE), codes(r.validate(ToolCall("demo", mapOf("text" to "a", "count" to 2.5)))))
    }
    @Test fun valueOutsideTheAllowedListIsRejected() {
        assertEquals(listOf(ErrorCode.NOT_ALLOWED), codes(registry().validate(ToolCall("demo", mapOf("text" to "a", "mode" to "FAST")))))
    }
    @Test fun everyProblemIsReportedAtOnce() {
        val v = registry().validate(ToolCall("demo", mapOf("count" to 99, "extra" to 1, "mode" to "x")))
        assertEquals(setOf(ErrorCode.UNKNOWN_ARGUMENT, ErrorCode.MISSING_ARGUMENT, ErrorCode.OUT_OF_RANGE, ErrorCode.NOT_ALLOWED), codes(v).toSet())
    }
    @Test fun validCallReturnsCleanedArguments() {
        val v = registry().validate(ToolCall("demo", mapOf("text" to "hi", "count" to 2, "ratio" to 1))) as Validation.Valid
        assertEquals(2L, v.args["count"]); assertEquals(1.0, v.args["ratio"]); assertEquals("hi", v.args["text"])
        assertFalse(v.args.containsKey("flag"))   // not given, not invented
    }
    @Test fun validatingNeverThrows() {
        val r = registry()
        val weird = listOf<Any?>(Any(), Unit, Char.MIN_VALUE, ByteArray(1), Double.NaN, Long.MAX_VALUE, "", mapOf("a" to 1))
        for (w in weird) for (key in listOf("text", "count", "ratio", "flag", "mode")) r.validate(ToolCall("demo", mapOf(key to w)))
    }

    // ---- registry ----
    @Test fun duplicateNamesAreRefused() {
        val r = registry()
        try { r.register(Fake(demo)); fail("expected an error") } catch (e: IllegalArgumentException) { assertTrue(e.message!!.contains("already registered")) }
        assertEquals(1, r.size())
    }
    @Test fun toolsComeOutSortedByName() {
        val r = ToolRegistry()
        for (n in listOf("zeta", "alpha", "mid")) r.register(Fake(ToolSpec(n, "d", risk = RiskLevel.LOW, expect = "e")))
        assertEquals(listOf("alpha", "mid", "zeta"), r.specs().map { it.name })
        assertNotNull(r.get("mid")); assertNull(r.get("nope"))
    }

    // ---- specs refuse to be built wrong ----
    private fun rejects(build: () -> Unit) { try { build(); fail("expected IllegalArgumentException") } catch (e: IllegalArgumentException) { assertTrue(e.message!!.isNotBlank()) } }
    @Test fun badSpecsAreRefused() {
        rejects { ToolSpec("Bad Name", "d", risk = RiskLevel.LOW, expect = "e") }
        rejects { ToolSpec("x", "d", risk = RiskLevel.LOW, expect = "e") }              // too short
        rejects { ToolSpec("ok_name", " ", risk = RiskLevel.LOW, expect = "e") }
        rejects { ToolSpec("ok_name", "d", risk = RiskLevel.LOW, expect = "") }
        rejects { ToolSpec("ok_name", "d", risk = RiskLevel.LOW, expect = "e", timeoutMs = 5) }
        rejects { ToolSpec("ok_name", "d", risk = RiskLevel.LOW, expect = "e", retries = 9) }
        rejects { ToolSpec("ok_name", "d", risk = RiskLevel.LOW, expect = "e", args = listOf(ArgSpec("aa", ArgType.STRING, "d"), ArgSpec("aa", ArgType.STRING, "d"))) }
        rejects { ArgSpec("aa", ArgType.BOOLEAN, "d", min = 1.0) }
        rejects { ArgSpec("aa", ArgType.INTEGER, "d", min = 5.0, max = 1.0) }
        rejects { ArgSpec("aa", ArgType.INTEGER, "d", allowed = listOf("x")) }
        rejects { ArgSpec("aa", ArgType.STRING, "d", allowed = listOf("x", "x")) }
        rejects { ArgSpec("aa", ArgType.STRING, "") }
    }

    // ---- risk ----
    @Test fun onlyHighRiskNeedsConfirmation() {
        assertFalse(RiskLevel.LOW.needsConfirmation); assertFalse(RiskLevel.MEDIUM.needsConfirmation); assertTrue(RiskLevel.HIGH.needsConfirmation)
    }
}
