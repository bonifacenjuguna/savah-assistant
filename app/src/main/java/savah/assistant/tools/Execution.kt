package savah.assistant.tools

/**
 * Roadmap Step 1.4: what the executor writes down while it works, and what the verifier concludes.
 * The trace is shown on the Tools screen and in the Dev Console, for example:
 * `proposed -> approved -> executed -> verified -> reported`.
 */
enum class Stage(val label: String) {
    PROPOSED("proposed"), REJECTED("rejected"), DECLINED("declined"), APPROVED("approved"),
    EXECUTED("executed"), FAILED("failed"), RETRIED("retried"),
    VERIFIED("verified"), NOT_VERIFIED("not verified"), NOT_CHECKED("not checked"),
    REPORTED("reported")
}

/** One entry of the trace: the stage and a short plain detail (which attempt, which reason). */
data class TraceStep(val stage: Stage, val detail: String = "")

/** The one-line summary of a trace, for example `proposed -> approved -> failed -> retried -> executed -> reported`. */
fun List<TraceStep>.summary(): String = joinToString(" -> ") { it.stage.label }

/** The same trace with the details, one step per line, for the Dev Console. */
fun List<TraceStep>.detailed(): String = joinToString("\n") { if (it.detail.isBlank()) it.stage.label else "${it.stage.label}: ${it.detail}" }

/**
 * What a tool's own check concluded after it ran.
 * [Verified]: the expected outcome was seen. [NotVerified]: it was looked for and not seen (the report is a failure).
 * [NotChecked]: the tool has no check, or the phone cannot be looked at right now (never a failure).
 */
sealed class Verification {
    abstract val message: String
    data class Verified(override val message: String) : Verification()
    data class NotVerified(override val message: String) : Verification()
    data class NotChecked(override val message: String = "") : Verification()
}
