package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import savah.assistant.brain.Brains
import savah.assistant.speech.ListenOutcome
import savah.assistant.speech.Speech
import savah.assistant.speech.SpeechStatus

class VoiceToolsTest {
    private class Says(private val outcome: ListenOutcome) : Speech {
        override fun status() = SpeechStatus("small", microphone = true, listening = false)
        override suspend fun listen(maxSeconds: Int) = outcome
    }

    private val data = FakeData()

    private fun run(tool: String, args: Map<String, Any?> = emptyMap(), speech: Speech = Speech.Unavailable): ToolResult {
        val registry = ToolRegistry().apply { BuiltInTools.all(FakeLauncher(), data, speech = speech).forEach { register(it) } }
        return (runBlocking { ToolRunner.run(registry, ToolCall(tool, args)) } as RunReport.Done).result
    }

    @Test fun listenGivesOnlyTheWordsAndHidesThemFromHistory() {
        val r = run("listen", speech = Says(ListenOutcome.Heard("timer for ten minutes", 90, 100))) as ToolResult.Success
        assertEquals("timer for 10 minutes", r.message)
        assertEquals("Heard 4 word(s).", r.historyMessage)
        val raw = run("listen", mapOf("tidy" to false), Says(ListenOutcome.Heard("ten minutes", null, 0))) as ToolResult.Success
        assertEquals("ten minutes", raw.message)
    }

    @Test fun aFailedListenFails() {
        assertTrue(run("listen") is ToolResult.Failure)
    }

    @Test fun scoresAreSavedInOneNoteAndReported() {
        for (heard in listOf("open chrome", "open")) run("speech_accuracy", mapOf("expected" to "open chrome", "heard" to heard, "condition" to "quiet"))
        assertEquals(1, data.notes.list().size)
        assertEquals("quiet: 75% of words right, 2 test(s)", (run("speech_report") as ToolResult.Success).message)
    }

    @Test fun theChosenBrainIsUsedAndCanBeSwitchedBack() {
        try {
            Brains.activeId = "fake"
            val r = run("brain_plan", mapOf("text" to "open chrome")) as ToolResult.Success
            assertTrue(r.message, "FakeBrain" in r.message)
        } finally {
            Brains.activeId = "rule"
        }
    }
}
