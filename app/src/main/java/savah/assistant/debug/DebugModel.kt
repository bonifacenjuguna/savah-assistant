package savah.assistant.debug

import savah.assistant.core.FlowNode
import savah.assistant.core.FlowVars
import savah.assistant.core.StepResult
import savah.assistant.core.VarScope
import savah.assistant.core.VarType

/**
 * The vocabulary of the Flow Debugger (v0.0.4). Everything in this package is pure Kotlin (no Android classes), so the debugger's
 * logic is unit-tested on a plain JVM. The Android side only supplies a real [DeviceIO] and a screen to show the state on.
 *
 * Privacy rule that runs through all of it: text that was read from the screen is "tainted". A tainted value (and anything worked
 * out from one) is shown masked by default, lives in memory only, and is never written to storage, a log or an exported trace.
 */

/** How a debug session touches the phone. */
enum class DebugMode(val label: String, val blurb: String) {
    SIMULATE("Simulation", "Nothing touches the phone. The flow runs against a pretend screen you control, at full speed."),
    OBSERVE("Observe", "Reads and conditions use the real screen, but nothing is tapped, scrolled, opened or captured."),
    DEVICE("On device", "Runs for real, one step at a time, with safeguards that pause before risky steps.");

    val usesRealScreen: Boolean get() = this != SIMULATE
    val performsActions: Boolean get() = this == DEVICE
}

/** Where a variable's value came from. */
enum class VarOrigin(val label: String) {
    SYSTEM("built in"), LITERAL("typed in the flow"), COMPUTED("worked out from other variables"),
    SCREEN("read from the screen"), EDITED("set in the debugger"), STORED("saved from an earlier run")
}

/** One change to a variable, kept in memory for the Variable Inspector's history. */
data class VarChange(val hop: Int, val old: String?, val new: String?, val tainted: Boolean)

/** A variable as the inspector shows it. [tainted] values are masked unless the person chooses to reveal them. */
data class VarInfo(
    val name: String,
    val value: String,
    val origin: VarOrigin,
    val tainted: Boolean,
    val changed: Boolean,
    val setAtHop: Int,
    val history: List<VarChange> = emptyList(),
    /** For a variable saved in the Variable Manager: where it lives and what it was declared as. Null for a temporary or built-in one. */
    val scope: VarScope? = null,
    val type: VarType? = null,
    val readOnly: Boolean = false,
    /** Hidden by its own settings (sensitive), not because it came from the screen. */
    val masked: Boolean = false
) {
    val length: Int get() = value.length
    val kind: String get() = if (type != null) type.label.lowercase() else when {
        value.isEmpty() -> "empty"
        value.trim().toDoubleOrNull() != null -> "number"
        else -> "text"
    }
    fun shown(reveal: Boolean): String = if ((tainted || masked) && !reveal) "$MASK ($length characters)" else value.ifEmpty { "(empty)" }

    companion object { const val MASK = "•••••" }
}

/** What the debugger tells the interpreter to do with the node it is about to run. */
sealed class NodeDirective {
    object Run : NodeDirective()
    /** Do not run this action; carry on with the next node. Not offered for conditions. */
    object Skip : NodeDirective()
    /** Take this branch of a condition whatever the screen says. */
    data class ForceBranch(val yes: Boolean) : NodeDirective()
    /** Replay: use this result for the action instead of asking the phone. Steps that touch no screen (variables, waits) still run. */
    data class Outcome(val ok: Boolean) : NodeDirective()
    data class Abort(val reason: String) : NodeDirective()
}

/** What to do when a step failed and the flow would stop. */
enum class FailureDirective { FAIL, RETRY, CONTINUE }

enum class FailureKind(val title: String) {
    ELEMENT_NOT_FOUND("Element not found"),
    WRONG_APP("Another app is in front"),
    ACCESSIBILITY_LOST("Accessibility service is not connected"),
    SECRET_FIELD("Password field is never read"),
    EMPTY_TEXT("The element has no text"),
    OCR_EMPTY("No words could be read from the screen"),
    LAUNCH_FAILED("The app could not be opened"),
    NOT_SCROLLABLE("Nothing could be scrolled"),
    GESTURE_FAILED("The system gesture was not performed"),
    VARIABLE_UNSET("A variable in the step has no value"),
    VAR_LIMIT("Too many variables"),
    VAR_REJECTED("A variable refused the value"),
    GUARD("A guard did not hold"),
    CONFIG("The step is not set up properly"),
    LIMIT("A safety limit was reached"),
    TIMEOUT("The flow ran out of time"),
    ABORTED("Stopped from the debugger"),
    UNEXPECTED("Something unexpected happened")
}

/** Position of a node in a run. [visit] counts nodes entered so far (0 based); [hop] is the same count the engine caps at 500. */
data class NodeVisit(val node: FlowNode, val visit: Int, val hop: Int)

/** How one node went. [yes] is set for conditions; [natural] is what the screen said before any forcing. */
data class NodeOutcome(
    val state: Int, val yes: Boolean? = null, val natural: Boolean? = null,
    val forced: Boolean = false, val ms: Long = 0L, val performed: Boolean = true
)

enum class TraceKind(val label: String) {
    START("Start"), NODE("Step"), CONDITION("Condition"), VARIABLE("Variable"), BREAKPOINT("Breakpoint"), LOGPOINT("Log point"),
    PAUSE("Paused"), RESUME("Resumed"), SKIP("Skipped by you"), FORCE("Branch forced"), SAFEGUARD("Safeguard"),
    FAILURE("Failure"), RETRY("Retried"), EDIT("Edited"), INFO("Note"), END("End")
}

/** One line of the Execution Trace. [atMs] counts only time the flow was running (paused time is left out). [result]: 0 none, 1 done, 2 failed, 3 skipped. */
data class TraceEvent(
    val seq: Int, val atMs: Long, val kind: TraceKind, val nodeId: String?,
    val title: String, val detail: String = "", val result: Int = 0, val durationMs: Long = 0L
)

/** How a run ended, as reported to the session by whoever ran it. */
data class RunEnd(val ok: Boolean, val detail: String, val kind: FailureKind? = null, val nodeId: String? = null, val cancelled: Boolean = false,
    /** The step lines of the run, as the run history keeps them. */
    val steps: List<StepResult> = emptyList())

/** Names a node in plain words for the trace. Never contains values read from the screen. */
object NodeNaming {
    fun title(n: FlowNode): String = when (n.kind) {
        savah.assistant.core.NodeKind.TRIGGER -> "Trigger: ${n.trigger.label}"
        savah.assistant.core.NodeKind.CONDITION -> n.condition?.let { c -> "If " + savah.assistant.logic.Logic.title(c) } ?: "Condition"
        savah.assistant.core.NodeKind.ACTION -> n.step?.let { s ->
            when (s.action) {
                savah.assistant.core.ActionType.SET_VAR, savah.assistant.core.ActionType.READ_TEXT, savah.assistant.core.ActionType.READ_OCR ->
                    "${s.action.label}: ${s.target.substringBefore('=').trim()}"
                savah.assistant.core.ActionType.WAIT -> "Wait: ${s.target.ifBlank { "1000" }} ms"
                else -> if (s.target.isBlank()) s.action.label else "${s.action.label}: ${s.target.take(40)}"
            }
        } ?: "Action"
    }
}

/** The names that can be used in `{placeholders}` in a text, found without expanding it. */
internal fun placeholdersIn(text: String): Set<String> =
    FlowVars.names(text)

internal const val CAP_VARS = FlowVars.MAX_VARS
