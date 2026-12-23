package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import savah.assistant.brain.Brain
import savah.assistant.brain.Brains
import savah.assistant.speech.ReplyStyle
import savah.assistant.speech.SayResult
import savah.assistant.speech.Speech
import savah.assistant.speech.SpeechOutput
import savah.assistant.speech.TalkNumbers
import savah.assistant.speech.TalkSettings
import savah.assistant.speech.TalkStore
import savah.assistant.speech.VoiceKit
import savah.assistant.speech.Words

/** [VoiceIo] made of the app's own parts: the listen tool, the speaker, the rules and the runner. */
class ToolVoiceIo(
    private val tools: ToolSource,
    private val data: DataAccess,
    private val speech: Speech,
    private val words: Words?,
    private val kit: VoiceKit,
    private val history: HistorySource,
    /** True in the Control Center, where the person sees the words and can tap Send. */
    private val onScreen: Boolean = false,
    /** False once the person left the page: the microphone must not open behind their back. */
    private val visible: () -> Boolean = { true }
) : VoiceIo {
    private val registry by lazy { ToolRegistry().apply { tools().forEach { register(it) } } }

    private fun recorder(): ActionRecorder = history() ?: ActionRecorder.None

    override suspend fun hear(): Hearing {
        if (!visible()) return Hearing.Nothing("The page was closed.")
        val manual = onScreen && withContext(Dispatchers.IO) { words?.learning?.options()?.manual == true }
        val report = ToolRunner.run(registry, ToolCall("listen", if (manual) mapOf("manual" to true) else emptyMap()), recorder = recorder())
        return when (val r = (report as? RunReport.Done)?.result) {
            is ToolResult.Success -> Hearing.Words(r.message, r.data["confidence"] as? Int, (r.data["unsure"] as? List<*>)?.isNotEmpty() == true)
            is ToolResult.Failure -> Hearing.Nothing(r.reason, silent = r.reason.startsWith("I heard no words") || r.reason == "Cancelled.")
            null -> Hearing.Nothing(report.text(), silent = false)
        }
    }

    override suspend fun say(text: String): SayResult = kit.output.say(text)

    override fun settings(): TalkSettings = kit.store?.settings() ?: TalkSettings(reply = ReplyStyle.OFF, followUp = false)

    override fun brain(): Brain = Brains.active()

    override suspend fun routines(): Map<String, String> = withContext(Dispatchers.IO) {
        runCatching {
            data.notes.list().filter { it.title.startsWith(ActionCommands.PREFIX) }.sortedBy { it.id }
                .associate { it.title.removePrefix(ActionCommands.PREFIX).lowercase() to it.body }
        }.getOrDefault(emptyMap())
    }

    override suspend fun listed() = withContext(Dispatchers.IO) { runCatching { words?.lists?.items() }.getOrNull().orEmpty() }
    override suspend fun taught() = withContext(Dispatchers.IO) { runCatching { words?.phrases?.entries() }.getOrNull().orEmpty() }

    override suspend fun run(call: ToolCall, approver: Approver): RunReport = ToolRunner.run(registry, call, approver, recorder = recorder())

    override fun risk(tool: String): RiskLevel? = registry.get(tool)?.spec?.risk

    override fun count(edit: (TalkNumbers) -> TalkNumbers) { kit.store?.count(edit) }

    override suspend fun settle() = delay(SETTLE_MS)

    override val showsText get() = onScreen

    override fun faster(step: Double): Double? = kit.store?.change { it.copy(rate = (Math.round((it.rate + step) * 10) / 10.0).coerceIn(0.5, 2.0)) }?.rate

    override suspend fun learned(sentence: String) = withContext(Dispatchers.IO) {
        // Only sentences: a lone "yes" is not worth predicting.
        if (sentence.contains(' ')) words?.learning?.sent(sentence, null, now().hour)
        Unit
    }

    private companion object { const val SETTLE_MS = 350L }
}

/** Step 5.3: one spoken command from start to finish, as a tool, so flows can use it and it can be tried by typing. */
class VoiceTurnTool(
    private val tools: ToolSource,
    private val data: DataAccess,
    private val speech: Speech,
    private val words: Words?,
    private val kit: VoiceKit,
    private val history: HistorySource
) : Tool {
    override val spec = ToolSpec(
        name = "voice_turn",
        description = "Listens, does what you asked and answers aloud. Asks before changes it is not sure of; never does high-risk things. Give text to try it without the microphone.",
        args = listOf(ArgSpec("text", ArgType.STRING, "Act as if this was said, instead of listening", required = false, maxLength = 200)),
        risk = RiskLevel.MEDIUM,
        expect = "The command is done, or you are asked first.",
        timeoutMs = 120_000
    )

    /** One agent for the app, so a "yes" or a "5 pm" in the next run still finds the question. */
    private val agent by lazy { VoiceAgent(ToolVoiceIo(tools, data, speech, words, kit, history)) }

    private val oneAtATime = Mutex()

    override suspend fun execute(args: Map<String, Any?>): ToolResult = withContext(Dispatchers.IO) {
        if (!oneAtATime.tryLock()) return@withContext ToolResult.Failure("A voice command is already running.")
        try { turn(args) } finally { oneAtATime.unlock() }
    }

    private suspend fun turn(args: Map<String, Any?>): ToolResult {
        val typed = (args["text"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
        val out = agent.converse(typed)
        val waiting = out.waiting.joinToString(", ") { it.tool }
        val message = listOfNotNull(
            out.reply.ifEmpty { out.problem ?: "I heard nothing." },
            "Waiting for your yes: $waiting".takeIf { out.waiting.isNotEmpty() },
            out.unspoken?.let { "(Not said aloud: $it)" }
        ).joinToString("\n")
        if (out.problem != null && out.reply.isEmpty()) return ToolResult.Failure(out.problem)
        // The history keeps counts, never what was said.
        return ToolResult.Success(message, historyMessage = "Voice: ${out.ran} done, ${out.failed} failed, ${out.waiting.size} waiting.")
    }
}
