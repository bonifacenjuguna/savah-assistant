package savah.assistant.understand

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import savah.assistant.brain.RuleBrain
import savah.assistant.tools.ToolCall
import savah.assistant.tools.Understand
import java.time.LocalDateTime

/** Step 6.1b: everyday wording, taught phrases, follow-ups, guesses and grammar. */
class UnderstandingTest {
    @get:Rule val folder = TemporaryFolder()
    private val now = LocalDateTime.of(2026, 12, 22, 14, 0)

    private fun read(text: String, context: Understand.Context = Understand.Context()) =
        Understand.read(text, RuleBrain(), emptyMap(), "", now, context)

    private fun vectors() = javaClass.getResourceAsStream("/understand/vectors.tsv")!!.bufferedReader().readLines()
        .filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split(" => ") }

    @Test fun everyVectorIsRewrittenAsExpected() {
        val wrong = vectors().filter { !Rewriter.rewrite(it[0]).text.equals(it[1], ignoreCase = true) }.map { "${it[0]} -> ${Rewriter.rewrite(it[0]).text}" }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test fun everyVectorReachesItsTool() {
        val all = vectors().filter { it[2] != "-" }
        val wrong = all.filter { read(it[0]).calls.firstOrNull()?.tool != it[2] }.map { "${it[0]} -> ${read(it[0]).calls.map { c -> c.tool }}" }
        assertEquals("${all.size - wrong.size}/${all.size} understood", emptyList<String>(), wrong)
    }

    @Test fun reminderTimeAndWordsAreSeparated() {
        val call = read("don't let me forget to call mum tomorrow at 5pm").calls.single()
        assertEquals("2026-12-23 17:00", call.args["at"])
        assertEquals("Call mum", call.args["title"])
    }

    @Test fun aDayInATaskBecomesItsDueDate() {
        val call = read("add task pay rent tomorrow at 9").calls.single()
        assertEquals("pay rent", call.args["title"])
        assertEquals("2026-12-23 09:00", call.args["due"])
    }

    @Test fun nonsenseIsStillNotUnderstood() {
        assertTrue(read("blorp the zib").unknown)
        assertTrue(read("blorp then zib").calls.isEmpty())
    }

    @Test fun chainsOfEverydayWords() =
        assertEquals(listOf("flashlight", "set_alarm"), read("it's too dark and wake me tomorrow at 6 am").calls.map { it.tool })

    @Test fun followUps() {
        val timer = listOf(ToolCall("set_timer", mapOf("seconds" to 300L)))
        assertEquals(600L, read("make it 10", Understand.Context(last = timer)).calls.single().args["seconds"])
        assertEquals(timer, read("again", Understand.Context(last = timer)).calls)
        val torch = listOf(ToolCall("flashlight", mapOf("state" to "on")))
        assertEquals("off", read("off", Understand.Context(last = torch)).calls.single().args["state"])
        val task = listOf(ToolCall("create_task", mapOf("title" to "buy milk")))
        assertEquals("eggs", read("eggs too", Understand.Context(last = task)).calls.single().args["title"])
    }

    @Test fun taughtPhrasesWithAndWithoutASlot() {
        val book = PhraseBook(folder.root)
        assertNull(book.add("movie time", "volume 80"))
        assertNull(book.add("buzz me * later", "remind me in 10 minutes to *"))
        val context = Understand.Context(taught = book.entries())
        assertEquals("set_volume", read("Movie time!", context).calls.single().tool)
        assertEquals("stretch", read("buzz me stretch later", context).calls.single().args["title"])
        assertEquals(0, book.merge(book.export()))
    }

    @Test fun wordsThatSteerCannotBeTaught() {
        val book = PhraseBook(folder.root)
        assertNotNull(book.add("yes", "torch on"))
        assertNotNull(book.add("stop", "torch on"))
    }

    @Test fun teachingByVoice() {
        val call = read("when i say movie time i mean volume 80").calls.single()
        assertEquals("teach_phrase", call.tool)
        assertEquals("movie time", call.args["phrase"])
        assertEquals("volume 80", call.args["means"])
    }

    @Test fun aNearMissIsOfferedAsAGuess() {
        val read = read("torch onn")
        assertEquals("flashlight", read.calls.single().tool)
        assertTrue(read.repaired)
    }

    @Test fun grammar() {
        assertEquals("I don't have an apple on Monday", Grammar.tidy("i dont have a apple on monday"))
        assertEquals("Buy the", Grammar.tidy("buy the the"))
    }
}
