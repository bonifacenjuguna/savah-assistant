package savah.assistant.tools

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import savah.assistant.speech.ReplyStyle
import savah.assistant.speech.TalkStore

/** Lets a flow go quiet at night. It cannot change what runs without asking: that is only on the screen. */
class SetVoiceRepliesTool(private val store: TalkStore?) : Tool {
    override val spec = ToolSpec(
        name = "set_voice_replies",
        description = "Changes how Savah answers aloud: off, short or full, the speed, headphones only, follow-up listening and spoken reminders.",
        args = listOf(
            ArgSpec("reply", ArgType.STRING, "How much to say", required = false, allowed = listOf("off", "short", "full")),
            ArgSpec("speed", ArgType.NUMBER, "0.5 is slow, 1 is normal, 2 is fast", required = false, min = 0.5, max = 2.0),
            ArgSpec("headphones_only", ArgType.BOOLEAN, "Speak only with headphones", required = false),
            ArgSpec("follow_up", ArgType.BOOLEAN, "Listen for the answer after a question", required = false),
            ArgSpec("speak_reminders", ArgType.BOOLEAN, "Say reminders aloud when they ring", required = false)
        ),
        risk = RiskLevel.MEDIUM,
        expect = "The new settings are saved."
    )

    override suspend fun execute(args: Map<String, Any?>): ToolResult {
        val store = store ?: return ToolResult.Failure("Voice settings are not available in this registry.")
        if (args.values.all { it == null }) return ToolResult.Failure("Say what to change: reply, speed, headphones_only, follow_up or speak_reminders.")
        val s = withContext(Dispatchers.IO) { store.change { old ->
            old.copy(
                reply = ReplyStyle.values().firstOrNull { it.id == args["reply"] } ?: old.reply,
                rate = (args["speed"] as? Number)?.toDouble() ?: old.rate,
                headphonesOnly = args["headphones_only"] as? Boolean ?: old.headphonesOnly,
                followUp = args["follow_up"] as? Boolean ?: old.followUp,
                speakReminders = args["speak_reminders"] as? Boolean ?: old.speakReminders
            )
        } }
        return ToolResult.Success("Replies ${s.reply.id}, speed ${s.rate}, headphones only ${if (s.headphonesOnly) "on" else "off"}, follow-up ${if (s.followUp) "on" else "off"}, spoken reminders ${if (s.speakReminders) "on" else "off"}.")
    }
}
