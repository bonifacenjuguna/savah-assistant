package savah.assistant.tools

import savah.assistant.core.UiNode
import savah.assistant.screen.ScreenMatch
import savah.assistant.screen.ScreenRead
import savah.assistant.screen.ScreenReader

/**
 * Step 4.2: observe, act, verify. Every screen action goes through [run]: look, act once, look again until the expected change
 * shows or the time is up. The action is never repeated. A change that is not seen is reported as NOT verified, which stops a flow.
 */
object ScreenAct {
    const val POLLS = 10
    const val POLL_MS = 300L

    val DELAY = ArgSpec("delay_seconds", ArgType.INTEGER, "Wait first, so you can switch to the other app (0 to 10)", required = false, min = 0.0, max = 10.0)
    val EXPECT = ArgSpec("expect", ArgType.STRING, "Words that must be on the screen afterwards", required = false, maxLength = 80)
    val GONE = ArgSpec("expect_gone", ArgType.STRING, "Words that must no longer be on the screen afterwards", required = false, maxLength = 80)

    class Look(val pkg: String, val nodes: List<UiNode>)

    suspend fun pauseFirst(screen: ScreenReader, args: Map<String, Any?>) = screen.pause(((args["delay_seconds"] as? Long) ?: 0L) * 1000)

    /** Why the screen cannot be used, or null. */
    fun problem(read: ScreenRead): String? = when (read) {
        ScreenRead.ServiceOff -> "Accessibility is off. Turn it on (Privilege Status shows how)."
        ScreenRead.EngineOff -> "The Accessibility engine or the master switch is off in Savah."
        ScreenRead.NoWindow -> "Android gave no window to work with."
        ScreenRead.OwnApp -> "Savah itself is in front. Use delay_seconds and switch to the other app."
        is ScreenRead.NotSupported -> "${read.packageName} is not in Supported Apps. Add it there first."
        is ScreenRead.Ok -> null
    }

    /** After an action the phone may land somewhere Savah cannot read; that still counts as a look (with no elements). */
    private fun look(read: ScreenRead): Look = when (read) {
        is ScreenRead.Ok -> Look(read.packageName, read.nodes)
        is ScreenRead.NotSupported -> Look(read.packageName, emptyList())
        ScreenRead.OwnApp -> Look("savah", emptyList())
        else -> Look("", emptyList())
    }

    fun failure(screen: ScreenReader, tool: String, reason: String): ToolResult.Failure {
        screen.show("$tool failed: $reason")
        return ToolResult.Failure(reason)
    }

    /** [act] does the one action and returns null, or why it could not. [switchOn] also checks the switch in [target]'s row. */
    suspend fun run(
        screen: ScreenReader, tool: String, args: Map<String, Any?>, done: String,
        target: String = "", switchOn: Boolean? = null, typed: String? = null,
        act: (ScreenRead.Ok) -> String?
    ): ToolResult {
        pauseFirst(screen, args)
        val first = screen.read()
        if (first !is ScreenRead.Ok) return failure(screen, tool, problem(first)!!)
        val before = Look(first.packageName, first.nodes)
        act(first)?.let { return failure(screen, tool, it) }

        val expect = (args["expect"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
        val gone = (args["expect_gone"] as? String)?.trim()?.takeIf { it.isNotEmpty() }
        var after = before
        var missing: String? = "nothing changed on the screen"
        for (poll in 1..POLLS) {
            screen.pause(POLL_MS)
            after = look(screen.read())
            val changed = after.pkg != before.pkg || ScreenMatch.print(after.nodes) != ScreenMatch.print(before.nodes)
            val explicit = expect != null || gone != null || switchOn != null || typed != null
            missing = when {
                !explicit -> if (changed) null else "nothing changed on the screen"
                expect != null && !ScreenMatch.has(after.nodes, expect) -> "'$expect' did not appear"
                // words that were there before prove nothing unless the screen also moved
                expect != null && ScreenMatch.has(before.nodes, expect) && !changed -> "nothing changed on the screen"
                gone != null && (after.nodes.isEmpty() || ScreenMatch.has(after.nodes, gone)) -> "'$gone' was not seen to go away"
                switchOn != null && ScreenMatch.switchState(after.nodes, target) != switchOn -> "the switch is not ${if (switchOn) "on" else "off"}"
                typed != null && !ScreenMatch.has(after.nodes, typed.take(80)) -> "the typed text is not on the screen"
                else -> null
            }
            if (missing == null) break
        }

        val old = ScreenMatch.labels(before.nodes)
        val new = ScreenMatch.labels(after.nodes)
        val head = "$tool in ${before.pkg}: ${old.size} -> ${new.size} labels" + if (after.pkg != before.pkg) ", now in ${after.pkg}" else ""
        screen.show("$head\n  gone: ${(old - new.toSet()).take(6)}\n  new: ${(new - old.toSet()).take(6)}\n  check: ${missing ?: "seen"}")
        return ToolResult.Success(done, mapOf("verified" to (missing == null), "check" to (missing ?: "The expected change was seen.")), historyMessage = head)
    }

    fun verification(result: ToolResult.Success): Verification {
        val note = result.data["check"] as? String ?: return Verification.NotChecked()
        return if (result.data["verified"] == true) Verification.Verified(note) else Verification.NotVerified("Stopped: $note.")
    }
}
