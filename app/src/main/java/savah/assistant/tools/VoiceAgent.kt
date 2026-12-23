package savah.assistant.tools

import savah.assistant.brain.Brain
import savah.assistant.speech.Replies
import savah.assistant.speech.ReplyStyle
import savah.assistant.speech.SayResult
import savah.assistant.speech.Speakable
import savah.assistant.speech.TalkNumbers
import savah.assistant.speech.TalkSettings
import java.time.LocalDateTime

/** One thing the microphone gave back. [silent] means nobody spoke, which ends a conversation quietly. */
sealed class Hearing {
    data class Words(val text: String, val confidence: Int? = null, val unsure: Boolean = false) : Hearing()
    data class Nothing(val reason: String, val silent: Boolean = true) : Hearing()
}

/** Everything the conversation needs from outside, so it runs the same in the app and in tests. */
interface VoiceIo {
    suspend fun hear(): Hearing
    suspend fun say(text: String): SayResult
    fun settings(): TalkSettings
    fun brain(): Brain
    suspend fun routines(): Map<String, String>
    /** Phrases the person taught. */
    suspend fun taught(): List<savah.assistant.understand.PhraseBook.Entry> = emptyList()
    /** List items, so "got the milk" is understood. */
    suspend fun listed(): List<savah.assistant.lists.ListBook.Item> = emptyList()
    suspend fun run(call: ToolCall, approver: Approver): RunReport
    fun risk(tool: String): RiskLevel?
    fun count(edit: (TalkNumbers) -> TalkNumbers) {}
    /** Changes the speaking speed and returns the new one, or null when it cannot be changed. */
    fun faster(step: Double): Double? = null
    fun now(): LocalDateTime = LocalDateTime.now()
    fun nanoTime(): Long = System.nanoTime()
    /** Lets the speaker's sound die away before the microphone opens. */
    suspend fun settle() {}
    /** True when the person can see the question on screen, so listening still makes sense if it was not spoken. */
    val showsText: Boolean get() = true
    /** A sentence from the microphone that was understood and worked, so Savah can predict it next time. */
    suspend fun learned(sentence: String) {}
}

enum class VoicePhase { IDLE, LISTENING, THINKING, ASKING, RUNNING, SPEAKING, NEEDS_TAP }

data class VoiceLine(val you: Boolean, val text: String)

data class VoiceState(
    val phase: VoicePhase = VoicePhase.IDLE,
    val lines: List<VoiceLine> = emptyList(),
    /** Calls waiting for a yes or a tap. */
    val pending: List<ToolCall> = emptyList(),
    /** Time from the words to the decision, and for the last action. */
    val routeMs: Long? = null,
    val actionMs: Long? = null,
    /** Why the last reply was not heard, or null. */
    val unspoken: String? = null
)

/** [reply] is the last thing said or shown, [ran] how many actions worked, [waiting] the calls left for a yes or a tap. */
data class VoiceOutcome(val reply: String, val ran: Int, val failed: Int, val waiting: List<ToolCall>, val problem: String? = null, val unspoken: String? = null)

/**
 * Step 5.3 + 5.4: transcript, router, risk policy, runner, spoken answer; with questions, confirmations and follow-ups.
 *
 * Safety rules (all tested): a high-risk call is never run by voice; only a clear yes runs a waiting call; the microphone
 * opens only after Savah has finished speaking; its own voice is ignored; a conversation is at most [MAX_TURNS] turns.
 * Use one call at a time.
 */
class VoiceAgent(private val io: VoiceIo, private val onState: (VoiceState) -> Unit = {}) {
    var state = VoiceState()
        private set

    private var asked = ""
    private var lastSaid = ""
    private var doubted = 0
    private var ran = 0
    private var failed = 0
    private var waitingSince = 0L
    private var silent = false
    /** The microphone sentence being worked on, or null when it was typed. */
    private var spoken: String? = null
    /** The last actions that worked, so "make it 10" or "again" has something to point at. */
    private var last: List<ToolCall> = emptyList()
    private var lastAt = 0L
    /** A sentence that was not understood, then the pair offered for learning. */
    private var missed: String? = null
    private var missedAt = 0L
    private var offer: Pair<String, String>? = null
    private var meaning = ""

    /** A question or a waiting action goes stale: a "yes" much later must not run something forgotten. */
    private fun expire() {
        if (waitingSince != 0L && (io.nanoTime() - waitingSince) / 1_000_000 > STALE_MS) {
            asked = ""
            doubted = 0
            waitingSince = 0L
            update { it.copy(pending = emptyList()) }
        }
    }

    private fun update(change: (VoiceState) -> VoiceState) { state = change(state); onState(state) }
    private fun phase(p: VoicePhase) = update { it.copy(phase = p) }
    private fun line(you: Boolean, text: String) = update { it.copy(lines = (it.lines + VoiceLine(you, text)).takeLast(MAX_LINES)) }

    private suspend fun tell(text: String) {
        if (text.isBlank()) return
        line(false, text)
        lastSaid = text
        if (io.settings().reply == ReplyStyle.OFF) { silent = true; return }
        phase(VoicePhase.SPEAKING)
        val why = when (val said = io.say(text)) {
            is SayResult.Skipped -> said.reason
            is SayResult.Failed -> said.reason
            SayResult.Spoken, SayResult.Interrupted -> null
        }
        silent = why != null
        update { it.copy(unspoken = why) }
    }

    private fun outcome(problem: String? = null): VoiceOutcome {
        waitingSince = if (state.pending.isEmpty() && asked.isEmpty()) 0L else io.nanoTime()
        phase(if (state.pending.isEmpty()) VoicePhase.IDLE else if (needsTap(state.pending)) VoicePhase.NEEDS_TAP else VoicePhase.ASKING)
        return VoiceOutcome(lastSaid.ifEmpty { if (ran > 0) "Done." else "" }, ran, failed, state.pending, problem, state.unspoken)
    }

    private fun needsTap(calls: List<ToolCall>) = calls.any { io.risk(it.tool)?.needsConfirmation == true }

    private enum class Next { END, ANSWER, MORE }

    /** Runs a whole conversation. [first] is used as the first sentence instead of listening (typed, or a test). */
    suspend fun converse(first: String? = null, listenAfter: Boolean = true): VoiceOutcome {
        expire()
        ran = 0
        failed = 0
        update { it.copy(unspoken = null) }
        var text = first
        var next = Next.ANSWER
        try {
            var turn = 0
            while (turn < MAX_TURNS) {
                var confidence: Int? = null
                var unsure = false
                spoken = null
                if (text == null) {
                    if (turn > 0) io.settle()
                    phase(VoicePhase.LISTENING)
                    when (val heard = io.hear()) {
                        is Hearing.Words -> { text = heard.text; confidence = heard.confidence; unsure = heard.unsure }
                        is Hearing.Nothing -> return outcome(if (turn == 0 || !heard.silent) heard.reason else null)
                    }
                    if (turn > 0 && Replies.isEcho(text!!, lastSaid)) return outcome()
                    spoken = text
                }
                turn++
                next = turn(text!!.trim(), confidence, unsure)
                text = null
                val s = io.settings()
                val goOn = when (next) {
                    Next.END -> false
                    Next.ANSWER -> s.followUp
                    Next.MORE -> s.keepListening
                }
                // Never ask blind: a question nobody heard or saw gets no microphone.
                if (!goOn || !listenAfter || (silent && !io.showsText)) break
            }
            return outcome()
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            update { it.copy(phase = VoicePhase.IDLE, pending = emptyList()) }
            asked = ""
            throw e
        }
    }

    private suspend fun turn(text: String, confidence: Int?, unsure: Boolean): Next {
        if (text.isEmpty()) return Next.END
        line(true, text)
        val start = io.nanoTime()
        phase(VoicePhase.THINKING)
        val control = Replies.control(text)
        val waiting = state.pending

        if (waiting.isNotEmpty()) {
            val answer = Replies.yesNo(text)
            if (answer == true) {
                if (needsTap(waiting)) { tell("That one needs your tap on the screen."); return Next.END }
                return execute(waiting, Approver.DenyAll)
            }
            if (answer == false || control == Replies.Control.STOP) return drop()
            if (control == Replies.Control.REPEAT) { tell(lastSaid); return Next.ANSWER }
        }
        when (control) {
            Replies.Control.STOP, Replies.Control.BYE -> {
                asked = ""
                update { it.copy(pending = emptyList()) }
                tell(if (control == Replies.Control.BYE) "Bye." else "Okay.")
                return Next.END
            }
            Replies.Control.REPEAT -> { tell(lastSaid.ifEmpty { "I have not said anything yet." }); return Next.ANSWER }
            Replies.Control.HELP -> { tell(Replies.HELP); return Next.ANSWER }
            Replies.Control.SLOWER, Replies.Control.FASTER -> {
                val step = if (control == Replies.Control.FASTER) 0.2 else -0.2
                val now = io.faster(step)
                tell(if (now == null) "I cannot change my speed here." else if (step > 0) "Okay, faster." else "Okay, slower.")
                // A question that was waiting is still waiting.
                return if (waiting.isNotEmpty()) Next.ANSWER else Next.MORE
            }
            null -> {}
        }

        if (Regex("remember (?:that|this)", RegexOption.IGNORE_CASE).matches(text.trimEnd('.', '!'))) offer?.let { (said, meant) ->
            offer = null
            return execute(listOf(ToolCall("teach_phrase", mapOf("phrase" to said, "means" to meant))), Approver.DenyAll)
        }
        val recent = if ((io.nanoTime() - lastAt) / 1_000_000 > FOLLOW_MS) emptyList() else last
        val read = Understand.read(text, io.brain(), io.routines(), asked, io.now(), Understand.Context(io.taught(), recent, io.listed()))
        if (read.unknown && waiting.isEmpty()) { missed = text; missedAt = io.nanoTime() } else if (read.calls.isNotEmpty()) meaning = text
        val routeMs = (io.nanoTime() - start) / 1_000_000
        io.count { it.copy(turns = it.turns + 1, routeMs = it.routeMs + routeMs, routed = it.routed + 1) }
        update { it.copy(routeMs = routeMs) }

        // Saying the same command again is a yes.
        if (waiting.isNotEmpty()) {
            if (read.calls == waiting && !needsTap(waiting)) return execute(waiting, Approver.DenyAll)
            if (read.unknown) {
                if (++doubted > 1) { doubted = 0; return drop() }
                tell("Say yes or no.")
                return Next.ANSWER
            }
        }

        read.question?.let {
            update { s -> s.copy(pending = emptyList()) }
            // Asked twice and still unclear: give up instead of going round.
            if (++doubted > MAX_DOUBTS) { doubted = 0; asked = ""; tell("I still did not get that, so I did nothing."); return Next.END }
            // Never glue the next sentence onto words that made no sense.
            asked = if (read.unknown) "" else read.asked
            tell(if (read.unknown && "Try:" in it) "Sorry, I did not understand." else it)
            return Next.ANSWER
        }
        asked = ""
        if (read.calls.isEmpty()) { tell("I did not understand, so I did nothing."); return Next.END }
        doubted = 0

        val doubt = unsure || read.repaired || (confidence != null && confidence < SURE)
        return when (VoicePolicy.decide(read.calls.map { it.tool }, io::risk, io.settings().trust, doubt)) {
            VoicePolicy.Decision.RUN -> { update { it.copy(pending = emptyList()) }; execute(read.calls, Approver.DenyAll) }
            VoicePolicy.Decision.ASK -> {
                update { it.copy(pending = read.calls) }
                tell(Speakable.question(read.calls.map { it.tool to it.args }, io.now(), doubt))
                Next.ANSWER
            }
            VoicePolicy.Decision.TAP -> {
                update { it.copy(pending = read.calls) }
                io.count { it.copy(tapped = it.tapped + 1) }
                tell("That needs your tap: " + Speakable.question(read.calls.map { it.tool to it.args }, io.now(), false))
                Next.END
            }
            VoicePolicy.Decision.REFUSE -> { update { it.copy(pending = emptyList()) }; tell("I cannot do that."); Next.END }
        }
    }

    private suspend fun drop(): Next {
        asked = ""
        update { it.copy(pending = emptyList()) }
        io.count { it.copy(cancelled = it.cancelled + 1) }
        tell("Okay, I will not.")
        return Next.END
    }

    private suspend fun execute(calls: List<ToolCall>, approver: Approver): Next {
        update { it.copy(pending = emptyList(), phase = VoicePhase.RUNNING) }
        val s = io.settings()
        val replies = mutableListOf<String>()
        var leaves = false
        for (call in calls) {
            phase(VoicePhase.RUNNING)
            val start = io.nanoTime()
            val report = io.run(call, approver)
            val ms = (io.nanoTime() - start) / 1_000_000
            val success = (report as? RunReport.Done)?.result as? ToolResult.Success
            replies += if (success != null && !report.ok) "I tried, but I could not confirm that it worked."
                else Speakable.reply(call.tool, call.args, report.ok, success?.message ?: report.text(), s.reply, s.readPrivate, io.now())
            update { it.copy(actionMs = ms) }
            if (report.ok) {
                ran++
                io.count { it.copy(ran = it.ran + 1, actionMs = it.actionMs + ms) }
                if (call.tool in leavesSavah) leaves = true
            } else {
                failed++
                io.count { it.copy(failed = it.failed + 1) }
                // A later step may depend on this one, so stop here.
                if (calls.size > replies.size) replies += "I stopped there."
                break
            }
        }
        if (replies.size == calls.size && failed == 0) {
            spoken?.let { io.learned(it) }
            if (calls.none { it.tool.endsWith("_phrase") || it.tool == "list_phrases" }) {
                last = calls
                lastAt = io.nanoTime()
                val before = missed?.takeIf { (io.nanoTime() - missedAt) / 1_000_000 <= STALE_MS }
                if (before != null && meaning.isNotEmpty() && before != meaning) {
                    offer = before to meaning
                    replies += "If that is what you meant before, say: remember that."
                }
                missed = null
            }
        }
        tell(replies.filter { it.isNotBlank() }.joinToString(" "))
        // Android gives a background app silence, so there is nothing to listen with once another app is in front.
        return if (leaves || calls.any { it.tool == "stop_speaking" }) Next.END else Next.MORE
    }

    /** The Do it button. [approver] shows the confirmation box for a high-risk call. */
    suspend fun approve(approver: Approver = Approver.DenyAll): VoiceOutcome {
        expire()
        val calls = state.pending
        ran = 0
        failed = 0
        if (calls.isNotEmpty()) execute(calls, approver)
        return outcome()
    }

    /** The Cancel button. */
    fun dismiss() {
        if (state.pending.isNotEmpty()) io.count { it.copy(cancelled = it.cancelled + 1) }
        asked = ""
        update { it.copy(pending = emptyList(), phase = VoicePhase.IDLE) }
    }

    fun clear() { asked = ""; lastSaid = ""; doubted = 0; last = emptyList(); missed = null; offer = null; update { VoiceState() } }

    companion object {
        const val MAX_TURNS = 8
        const val MAX_DOUBTS = 2
        const val MAX_LINES = 60
        const val STALE_MS = 120_000L
        /** How long "make it 10" can point back. */
        const val FOLLOW_MS = 300_000L
        /** Below this the words are read back before anything changes. */
        const val SURE = 60

        private val leavesSavah = setOf(
            "open_app", "open_map", "web_search", "open_link", "open_settings_page", "dial_number", "compose_sms", "compose_email", "share_text"
        )
    }
}
