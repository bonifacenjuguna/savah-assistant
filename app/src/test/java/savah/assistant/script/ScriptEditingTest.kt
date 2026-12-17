package savah.assistant.script

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import savah.assistant.ui.ScriptEditing
import savah.assistant.ui.ScriptEditorState
import org.junit.Assert.*
import org.junit.Test

/** What the editor does while someone types. */
class ScriptEditingTest {
    private fun tv(s: String, at: Int = s.length) = TextFieldValue(s, TextRange(at))
    private fun type(old: TextFieldValue, ch: String): TextFieldValue {
        val a = old.selection.start
        val t = old.text.substring(0, a) + ch + old.text.substring(a)
        return ScriptEditing.afterTyping(old, TextFieldValue(t, TextRange(a + ch.length)))
    }

    @Test fun `an opening bracket brings its closing one and the cursor goes between`() {
        val r = type(tv(""), "(")
        assertEquals("()", r.text); assertEquals(1, r.selection.start)
        assertEquals("\"\"", type(tv(""), "\"").text)
    }

    @Test fun `typing the closing bracket that is already there moves over it`() {
        val r = type(tv("()", 1), ")")
        assertEquals("()", r.text); assertEquals(2, r.selection.start)
    }

    @Test fun `no pair is added in front of a word or after one`() {
        assertEquals("(abc", type(tv("abc", 0), "(").text)
        assertEquals("don'", type(tv("don"), "'").text)
    }

    @Test fun `enter keeps the indent and opens a block inside braces`() {
        val a = type(tv("  foo();"), "\n")
        assertEquals("  foo();\n  ", a.text)
        val b = type(tv("if (x) {}", 8), "\n")
        assertEquals("if (x) {\n  \n}", b.text)
        assertEquals(11, b.selection.start)
    }

    @Test fun `deleting an opening bracket takes its empty pair with it`() {
        val old = tv("a()", 2)
        val r = ScriptEditing.afterTyping(old, TextFieldValue("a)", TextRange(1)))
        assertEquals("a", r.text)
    }

    @Test fun `pasting or changing many characters is left alone`() {
        val r = ScriptEditing.afterTyping(tv("a"), TextFieldValue("a(b", TextRange(3)))
        assertEquals("a(b", r.text)
    }

    @Test fun `comment toggles lines on and off`() {
        val on = ScriptEditing.toggleComment(TextFieldValue("a();\n  b();", TextRange(0, 10)))
        assertEquals("// a();\n//   b();", on.text)
        val off = ScriptEditing.toggleComment(TextFieldValue(on.text, TextRange(0, on.text.length)))
        assertEquals("a();\n  b();", off.text)
    }

    @Test fun `suggestions come from the api, the keywords and the script's own names`() {
        assertTrue(ScriptEditing.suggestionsFor("av.cl", 5).any { it.label == "click" })
        val t = "var counter = 0;\nco"
        assertTrue(ScriptEditing.suggestionsFor(t, t.length).any { it.label == "counter" })
        assertTrue(ScriptEditing.suggestionsFor("ret", 3).any { it.label == "return" })
        assertTrue(ScriptEditing.suggestionsFor("x", 1).isEmpty())
    }

    @Test fun `undo and redo step through edits and breakpoints follow their lines`() {
        val s = ScriptEditorState("a\nb\nc")
        s.toggleBreakpoint(3)
        s.onChange(TextFieldValue("x\na\nb\nc", TextRange(2)), 0L)
        assertEquals(setOf(4), s.breakpoints)
        s.onChange(TextFieldValue("x\na\nb\nc!", TextRange(8)), 5_000L)
        assertTrue(s.canUndo)
        s.undo()
        assertEquals("x\na\nb\nc", s.text)
        s.undo()
        assertEquals("a\nb\nc", s.text)
        assertEquals(setOf(3), s.breakpoints)
        s.redo()
        assertEquals("x\na\nb\nc", s.text)
    }

    @Test fun `quick typing is one undo step and a pause starts a new one`() {
        val s = ScriptEditorState("")
        s.onChange(TextFieldValue("a", TextRange(1)), 0L)
        s.onChange(TextFieldValue("ab", TextRange(2)), 100L)
        s.onChange(TextFieldValue("abc", TextRange(3)), 200L)
        s.undo()
        assertEquals("", s.text)
        s.redo()
        s.onChange(TextFieldValue("abcd", TextRange(4)), 5_000L)
        s.undo()
        assertEquals("abc", s.text)
    }
}
