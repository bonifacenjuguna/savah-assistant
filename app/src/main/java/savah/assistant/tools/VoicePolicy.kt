package savah.assistant.tools

import savah.assistant.speech.Trust

/** Step 5.3: what a spoken command may do without asking. This only ever adds caution on top of the risk gate. */
object VoicePolicy {
    enum class Decision { RUN, ASK, TAP, REFUSE }

    /** Easy to see and to undo. */
    private val harmless = setOf(
        "flashlight", "set_volume", "media_control", "set_timer", "set_alarm", "open_map", "web_search",
        "open_settings_page", "dial_number", "compose_sms", "compose_email", "log_note", "speak", "add_to_list", "tick_item"
    )

    /** Removes something, or can press anything on screen. Asked even when the person chose the boldest setting. */
    private val alwaysAsk = setOf(
        "cancel_reminder", "clear_notifications", "clear_shown_reminders", "learning_forget", "dictionary_remove", "teach_phrase", "forget_phrase",
        "remove_list_item", "clear_list",
        "shizuku_command", "tap", "type_text", "press_key", "run_scenarios", "quick_command", "voice_turn"
    )

    /** Low risk, but it changes what is on screen: a badly heard word should not do it. */
    private val moves = setOf("open_app", "scroll")

    /**
     * [doubt] is true when the words or their meaning were not certain. [risk] gives null for a tool that does not exist.
     * The strictest call decides for the whole chain, so half a chain never runs before a question.
     */
    fun decide(tools: List<String>, risk: (String) -> RiskLevel?, trust: Trust, doubt: Boolean): Decision {
        if (tools.isEmpty()) return Decision.REFUSE
        var out = Decision.RUN
        for (tool in tools) {
            val level = risk(tool) ?: return Decision.REFUSE
            val one = when {
                level.needsConfirmation -> Decision.TAP
                tool in alwaysAsk -> Decision.ASK
                level == RiskLevel.LOW -> if (tool in moves && (doubt || trust == Trust.CAREFUL)) Decision.ASK else Decision.RUN
                doubt || trust == Trust.CAREFUL -> Decision.ASK
                trust == Trust.BOLD || tool in harmless -> Decision.RUN
                else -> Decision.ASK
            }
            if (one == Decision.TAP) out = Decision.TAP
            else if (one == Decision.ASK && out == Decision.RUN) out = Decision.ASK
        }
        return out
    }
}
