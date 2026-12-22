package savah.assistant.tools

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import savah.assistant.brain.Brain
import savah.assistant.brain.RuleBrain
import savah.assistant.speech.ReplyStyle
import savah.assistant.speech.SayResult
import savah.assistant.speech.TalkNumbers
import savah.assistant.speech.TalkSettings
import savah.assistant.speech.Trust
import java.time.LocalDateTime

/** Step 5.3 + 5.4: the whole conversation, with a pretend microphone, speaker and phone. */
class VoiceAgentTest {

    private class Phone(vararg heard: Any, var settings: TalkSettings = TalkSettings()) : VoiceIo {
        val heard = ArrayDeque(heard.map { if (it is Hearing) it else Hearing.Words(it as String) })
        val said = mutableListOf<String>()
        val ran = mutableListOf<ToolCall>()
        /** "hear" and "say" in the order they happened. */
        val order = mutableListOf<String>()
        var numbers = TalkNumbers()
        var failing = setOf<String>()
        var clock = 0L
        var approved = 0
        private val risks = mapOf(
            "open_app" to RiskLevel.LOW, "battery_status" to RiskLevel.LOW, "flashlight" to RiskLevel.MEDIUM, "create_task" to RiskLevel.MEDIUM,
            "set_reminder" to RiskLevel.MEDIUM, "create_note" to RiskLevel.MEDIUM, "delete_task" to RiskLevel.HIGH, "set_timer" to RiskLevel.MEDIUM,
            "speak" to RiskLevel.MEDIUM, "stop_speaking" to RiskLevel.LOW
        )
        override suspend fun hear(): Hearing { order += "hear"; return heard.removeFirstOrNull() ?: Hearing.Nothing("I heard no words.") }
        override suspend fun say(text: String): SayResult { order += "say"; said += text; return mouth }
        override fun settings() = settings
        override fun brain(): Brain = RuleBrain()
        override suspend fun routines() = mapOf("night" to "torch off then battery")
        override suspend fun run(call: ToolCall, approver: Approver): RunReport {
            if (risks[call.tool]?.needsConfirmation == true) {
                if (!approver.approve(ConfirmationRequest(call.tool, "", call.args, RiskLevel.HIGH, ""))) return RunReport.Declined(call.tool, "no")
                approved++
            }
            ran += call
            val result = if (call.tool in failing) ToolResult.Failure("It broke.") else ToolResult.Success("Battery 50%.")
            return RunReport.Done(call.tool, result, 1)
        }
        override fun risk(tool: String) = risks[tool]
        override fun count(edit: (TalkNumbers) -> TalkNumbers) { numbers = edit(numbers) }
        override fun now(): LocalDateTime = LocalDateTime.of(2026, 12, 22, 14, 0)
        override fun nanoTime() = clock.also { clock += 1_000_000 }
        val learnt = mutableListOf<String>()
        var mouth: SayResult = SayResult.Spoken
        var visible = true
        override val showsText get() = visible
        override suspend fun learned(sentence: String) { learnt += sentence }
        fun tools() = ran.map { it.tool }
    }

    private fun talk(phone: Phone, first: String? = null) = runBlocking { VoiceAgent(phone).converse(first) }

    @Test fun openChromeRunsAtOnce() {
        val p = Phone("open chrome")
        val out = talk(p)
        assertEquals(listOf("open_app"), p.tools())
        assertEquals("Opening chrome.", out.reply)
        assertEquals(1, out.ran)
    }

    @Test fun aQuestionIsAnsweredAloud() {
        val p = Phone("battery")
        talk(p)
        assertEquals(listOf("Battery 50 percent."), p.said)
    }

    @Test fun aChangeAsksFirstAndRunsOnYes() {
        val p = Phone("add task buy milk", "yes")
        talk(p)
        assertEquals("Add the task buy milk. Shall I?", p.said[0])
        assertEquals(listOf("create_task"), p.tools())
        assertEquals("Added the task buy milk.", p.said[1])
    }

    @Test fun theMicrophoneOpensOnlyAfterTheQuestionIsSaid() {
        val p = Phone("add task buy milk", "yes")
        talk(p)
        assertEquals(listOf("hear", "say", "hear", "say"), p.order)
    }

    @Test fun noMeansNothingRuns() {
        val p = Phone("add task buy milk", "no")
        val out = talk(p)
        assertTrue(p.ran.isEmpty())
        assertTrue(out.waiting.isEmpty())
        assertEquals(1, p.numbers.cancelled)
    }

    @Test fun silenceNeverRunsAWaitingAction() {
        val p = Phone("add task buy milk")
        val out = talk(p)
        assertTrue(p.ran.isEmpty())
        assertEquals(listOf("create_task"), out.waiting.map { it.tool })
    }

    @Test fun unclearAnswersAreAskedOnceThenDropped() {
        val p = Phone("add task buy milk", "purple elephants", "green giraffes")
        val out = talk(p)
        assertTrue(p.ran.isEmpty())
        assertTrue(out.waiting.isEmpty())
        assertTrue("Say yes or no." in p.said)
    }

    @Test fun sayingTheCommandAgainIsAYes() {
        val p = Phone("add task buy milk", "add task buy milk")
        talk(p)
        assertEquals(listOf("create_task"), p.tools())
    }

    @Test fun aNewCommandReplacesTheWaitingOne() {
        val p = Phone("add task buy milk", "open chrome")
        val out = talk(p)
        assertEquals(listOf("open_app"), p.tools())
        assertTrue(out.waiting.isEmpty())
    }

    @Test fun highRiskIsNeverRunByVoice() {
        val p = Phone("delete task 3", "yes", settings = TalkSettings(trust = Trust.BOLD))
        val brain = object : VoiceIo by p {
            override fun brain() = object : Brain {
                override val id = "x"
                override fun think(text: String, now: LocalDateTime) = savah.assistant.brain.Plan(listOf(savah.assistant.brain.Proposal("delete_task", mapOf("id" to 3L), 1.0)))
            }
        }
        val agent = VoiceAgent(brain)
        val out = runBlocking { agent.converse() }
        assertTrue(p.ran.isEmpty())
        assertEquals(listOf("delete_task"), out.waiting.map { it.tool })
        assertEquals(1, p.heard.size)   // it did not even listen for a yes
        assertEquals(VoicePhase.NEEDS_TAP, agent.state.phase)
    }

    @Test fun highRiskRunsFromTheScreenOnlyWithItsApproval() {
        val p = Phone()
        val io = object : VoiceIo by p {
            override fun brain() = object : Brain {
                override val id = "x"
                override fun think(text: String, now: LocalDateTime) = savah.assistant.brain.Plan(listOf(savah.assistant.brain.Proposal("delete_task", mapOf("id" to 3L), 1.0)))
            }
        }
        val agent = VoiceAgent(io)
        runBlocking { agent.converse("delete task 3"); agent.approve() }
        assertEquals(0, p.approved)
        runBlocking { agent.converse("delete task 3"); agent.approve(Approver { true }) }
        assertEquals(1, p.approved)
    }

    @Test fun aMissingTimeIsAskedForAndCompleted() {
        val p = Phone("remind me to call mom", "at 5pm", "yes")
        talk(p)
        assertEquals("When should I remind you to call mom? Add: at 5pm, or in 10 minutes.", p.said[0])
        assertEquals(listOf("set_reminder"), p.tools())
        assertEquals("I will remind you today at 5 p m: call mom.", p.said.last())
    }

    @Test fun uncertainWordsAreCheckedEvenForOpeningAnApp() {
        val p = Phone(Hearing.Words("open chrome", confidence = 30), "yes")
        talk(p)
        assertEquals("Did you mean: open chrome?", p.said[0])
        assertEquals(listOf("open_app"), p.tools())
    }

    @Test fun carefulAsksAndBoldDoesNot() {
        val careful = Phone("torch on", settings = TalkSettings(trust = Trust.CAREFUL))
        talk(careful)
        assertTrue(careful.ran.isEmpty())
        val bold = Phone("add task buy milk", settings = TalkSettings(trust = Trust.BOLD))
        talk(bold)
        assertEquals(listOf("create_task"), bold.tools())
    }

    @Test fun savahIgnoresItsOwnVoice() {
        val p = Phone("add task buy milk", "task buy milk shall i")
        talk(p)
        assertTrue(p.ran.isEmpty())
        assertEquals(1, p.said.size)
    }

    @Test fun repliesOffMeansSilentButStillShown() {
        val p = Phone("torch on", settings = TalkSettings(reply = ReplyStyle.OFF))
        val out = talk(p)
        assertTrue(p.said.isEmpty())
        assertEquals("Torch on.", out.reply)
    }

    @Test fun keepListeningTakesTheNextCommandUntilStop() {
        val p = Phone("torch on", "battery", "stop", "torch off", settings = TalkSettings(keepListening = true))
        talk(p)
        assertEquals(listOf("flashlight", "battery_status"), p.tools())
        assertEquals("Okay.", p.said.last())
    }

    @Test fun openingAnotherAppEndsListening() {
        val p = Phone("open chrome", "torch on", settings = TalkSettings(keepListening = true))
        talk(p)
        assertEquals(listOf("open_app"), p.tools())
        assertEquals(1, p.heard.size)
    }

    @Test fun aConversationCannotGoOnForEver() {
        val p = Phone(*Array(30) { "battery" }, settings = TalkSettings(keepListening = true))
        talk(p)
        assertEquals(VoiceAgent.MAX_TURNS, p.ran.size)
    }

    @Test fun aFailedStepStopsTheChain() {
        val p = Phone("torch on and then battery")
        p.failing = setOf("flashlight")
        val out = talk(p)
        assertEquals(listOf("flashlight"), p.tools())
        assertEquals("Sorry. It broke. I stopped there.", out.reply)
    }

    @Test fun aRoutineRunsByName() {
        val p = Phone("run night")
        talk(p)
        assertEquals(listOf("flashlight", "battery_status"), p.tools())
    }

    @Test fun typedTextWorksWithoutTheMicrophone() {
        val p = Phone()
        talk(p, "torch on")
        assertEquals(listOf("flashlight"), p.tools())
        assertEquals("say", p.order.first())
    }

    @Test fun aLateYesDoesNotRunAForgottenAction() {
        val p = Phone()
        val agent = VoiceAgent(p)
        runBlocking { agent.converse("add task buy milk") }
        p.clock += (VoiceAgent.STALE_MS + 1_000) * 1_000_000
        runBlocking { agent.converse("yes") }
        assertTrue(p.ran.isEmpty())
    }

    @Test fun sayEverythingAfterSayIsSpokenNotRun() {
        val p = Phone("say open chrome and torch on", "yes")
        talk(p)
        assertEquals(listOf("speak"), p.tools())
        assertEquals("open chrome and torch on", p.ran[0].args["text"])
    }

    @Test fun routingIsTimedAndCounted() {
        val p = Phone("battery")
        val agent = VoiceAgent(p)
        runBlocking { agent.converse() }
        assertEquals(1, p.numbers.turns)
        assertEquals(1, p.numbers.ran)
        assertTrue(agent.state.routeMs != null)
    }

    @Test fun aQuestionNobodyHeardOrSawGetsNoMicrophone() {
        val p = Phone("add task buy milk", "yes")
        p.mouth = SayResult.Skipped("Quiet hours are on.")
        p.visible = false
        val out = talk(p)
        assertTrue(p.ran.isEmpty())
        assertEquals("Quiet hours are on.", out.unspoken)
        assertEquals(1, p.heard.size)
    }

    @Test fun onlySpokenSentencesThatWorkedAreLearned() {
        val p = Phone("torch on")
        talk(p)
        talk(p, "torch off")
        assertEquals(listOf("torch on"), p.learnt)
        val bad = Phone("torch on")
        bad.failing = setOf("flashlight")
        talk(bad)
        assertTrue(bad.learnt.isEmpty())
    }

    // ---- the policy on its own ----
    private fun risk(t: String) = when (t) { "delete_task" -> RiskLevel.HIGH; "open_app", "battery_status" -> RiskLevel.LOW; "nothing" -> null; else -> RiskLevel.MEDIUM }

    @Test fun policyNeverLetsHighRiskPast() = Trust.values().forEach {
        assertEquals(VoicePolicy.Decision.TAP, VoicePolicy.decide(listOf("open_app", "delete_task"), ::risk, it, false))
    }

    @Test fun policyAlwaysAsksForDestructiveOrBlindTools() =
        listOf("cancel_reminder", "tap", "type_text", "shizuku_command", "quick_command", "voice_turn").forEach {
            assertEquals(it, VoicePolicy.Decision.ASK, VoicePolicy.decide(listOf(it), ::risk, Trust.BOLD, false))
        }

    @Test fun policyRefusesWhatDoesNotExist() {
        assertEquals(VoicePolicy.Decision.REFUSE, VoicePolicy.decide(listOf("nothing"), ::risk, Trust.BOLD, false))
        assertEquals(VoicePolicy.Decision.REFUSE, VoicePolicy.decide(emptyList(), ::risk, Trust.BOLD, false))
    }
}
