package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import savah.assistant.speech.ListenOutcome
import savah.assistant.speech.OutputStatus
import savah.assistant.speech.SayResult
import savah.assistant.speech.Speech
import savah.assistant.speech.SpeechOutput
import savah.assistant.speech.SpeechStatus
import savah.assistant.speech.TalkStore
import savah.assistant.speech.VoiceKit
import java.io.File

/** Step 5.4: the voice tools, run through the real runner as a flow would. */
class TalkToolsTest {
    private class Mouth(var result: SayResult = SayResult.Spoken) : SpeechOutput {
        val said = mutableListOf<String>()
        var stops = 0
        override suspend fun say(text: String): SayResult { said += text; return result }
        override fun stop() { stops++ }
        override suspend fun status() = OutputStatus(true, "engine", "en-voice")
    }

    private class Ears(var heard: String) : Speech {
        var opened = 0
        override fun status() = SpeechStatus("model", microphone = true, listening = false)
        override suspend fun listen(maxSeconds: Int): ListenOutcome { opened++; return ListenOutcome.Heard(heard, 90, 1) }
    }

    private val dir = File(System.getProperty("java.io.tmpdir"), "voice-${System.nanoTime()}")
    private val mouth = Mouth()
    private val ears = Ears("yes please")
    private val store = TalkStore(dir)
    private val registry = ToolRegistry().apply {
        BuiltInTools.all(FakeLauncher(), speech = ears, voice = VoiceKit(mouth, store)).forEach { register(it) }
    }

    @After fun tidy() { dir.deleteRecursively() }

    private fun run(tool: String, args: Map<String, Any?> = emptyMap()) = runBlocking { ToolRunner.run(registry, ToolCall(tool, args)) } as RunReport.Done
    private fun RunReport.Done.message() = (result as ToolResult.Success).message

    @Test fun speakSaysItAndKeepsTheWordsOutOfTheHistory() {
        val r = run("speak", mapOf("text" to "hello there"))
        assertEquals(listOf("hello there"), mouth.said)
        assertEquals("Said 11 characters.", (r.result as ToolResult.Success).historyMessage)
    }

    @Test fun askAloudGivesYes() = assertEquals("yes", run("ask_aloud", mapOf("question" to "Ready?", "expect" to "yes_no")).message())

    @Test fun askAloudDoesNotListenWhenTheQuestionWasNotHeard() {
        mouth.result = SayResult.Skipped("Quiet hours are on.")
        val r = run("ask_aloud", mapOf("question" to "Ready?"))
        assertTrue(r.result is ToolResult.Failure)
        assertEquals(0, ears.opened)
    }

    @Test fun settingsCanBeChangedButTrustCannot() {
        run("set_voice_replies", mapOf("reply" to "off", "speed" to 1.5))
        assertEquals("off", store.settings().reply.id)
        assertEquals(1.5, store.settings().rate, 0.0)
        assertTrue(registry.get("set_voice_replies")!!.spec.args.none { it.name == "trust" })
        assertTrue(run("set_voice_replies").result is ToolResult.Failure)
    }

    @Test fun aTypedVoiceTurnRunsAndAnswers() {
        val r = run("voice_turn", mapOf("text" to "20% off 500"))
        assertTrue(r.message(), r.message().contains("400"))
        assertTrue(mouth.said.single().contains("400"))
        assertTrue(store.numbers().turns == 1)
    }

    @Test fun statusAndStop() {
        assertTrue(run("voice_out_status").message().startsWith("Ready: en-voice"))
        run("stop_speaking")
        assertEquals(1, mouth.stops)
    }
}
