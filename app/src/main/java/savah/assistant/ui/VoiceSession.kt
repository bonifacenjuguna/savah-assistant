package savah.assistant.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import savah.assistant.speech.AndroidSpeaker
import savah.assistant.speech.AndroidSpeech
import savah.assistant.speech.AndroidWords
import savah.assistant.speech.VoiceKit
import savah.assistant.tools.ActionLogs
import savah.assistant.tools.AndroidDataAccess
import savah.assistant.tools.ToolVoiceIo
import savah.assistant.tools.Tools
import savah.assistant.tools.VoiceAgent
import savah.assistant.tools.VoiceState

/**
 * The Control Center's conversation. It lives outside the screen, so opening another app or page does not lose it.
 * Kept in memory only: nothing you say is saved.
 */
object VoiceSession {
    var state by mutableStateOf(VoiceState())
        private set
    var busy by mutableStateOf(false)
        private set
    var problem by mutableStateOf("")
        private set
    val approvals = ApprovalState("Voice")

    private var agent: VoiceAgent? = null
    private var job: Job? = null
    private var talkAskedAt = 0L
    /** Goes up each time the tile or shortcut is used, so an open page notices. */
    var talkRequests by mutableIntStateOf(0)
        private set
    /** True while the Control Center is on screen. */
    @Volatile var onPage = false

    private fun agent(context: Context): VoiceAgent = agent ?: run {
        val app = context.applicationContext
        val speaker = AndroidSpeaker.get(app)
        val io = ToolVoiceIo(
            { Tools.get(app).all() }, AndroidDataAccess(app), AndroidSpeech.get(app), AndroidWords.get(app),
            VoiceKit(speaker, speaker.store), { ActionLogs.get(app) }, onScreen = true, visible = { onPage }
        )
        VoiceAgent(io) { state = it }.also { agent = it }
    }

    private fun run(context: Context, work: suspend (VoiceAgent) -> savah.assistant.tools.VoiceOutcome) {
        if (busy) return
        busy = true
        problem = ""
        val a = agent(context)
        // Off the main thread: the conversation reads and writes its small files.
        job = ToolRuns.scope.launch(Dispatchers.Default) {
            try {
                problem = work(a).problem.orEmpty()
            } finally {
                busy = false
            }
        }
    }

    fun listen(context: Context) = run(context) { it.converse() }

    /** Typed or tapped sentences do not open the microphone afterwards. */
    fun send(context: Context, text: String) {
        if (text.isNotBlank()) run(context) { it.converse(text.trim().take(200), listenAfter = false) }
    }

    fun doIt(context: Context) = run(context) { it.approve(approvals.approver) }

    fun cancel() { if (!busy) ToolRuns.scope.launch(Dispatchers.Default) { agent?.dismiss() } }

    /** Stops listening, talking and the conversation at once. */
    fun stop(context: Context) {
        job?.cancel()
        AndroidSpeech.get(context).cancel()
        AndroidSpeaker.get(context).stop()
        approvals.pending?.answer?.complete(false)
    }

    fun clear() {
        if (busy) return
        agent?.clear()
        problem = ""
        state = VoiceState()
    }

    /** Set by the tile and the launcher shortcut. Kept in memory, so no other app can ask for the microphone. */
    fun askToTalk() { talkAskedAt = System.currentTimeMillis(); talkRequests++ }

    fun takeTalkRequest(): Boolean = (System.currentTimeMillis() - talkAskedAt < 20_000).also { talkAskedAt = 0L }
}
