package savah.assistant.tools

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Roadmap Step 1.3: the risk gate. A HIGH-risk tool runs only after a person said yes to exactly this call.
 *
 * The rule is fail-closed: anything that is not a clear "yes" (no answer, a "no", a crash while asking, a timeout, the screen
 * closing, no approver at all) means the tool does NOT run. There is no approval cache: every call is asked again.
 */

/** What the person is shown before a high-risk tool runs. Built from the already validated call, never from raw text. */
data class ConfirmationRequest(
    val tool: String,
    val description: String,
    val args: Map<String, Any?>,
    val risk: RiskLevel,
    val expect: String
) {
    /** Plain lines for the dialog: what, how risky, with which values, and what should happen. */
    fun lines(): List<String> = buildList {
        add("Tool: $tool (${risk.label} risk)")
        add(description)
        if (args.isEmpty()) add("Arguments: none")
        else add("Arguments: " + args.entries.joinToString(", ") { "${it.key} = ${it.value}" })
        add("Expected result: $expect")
    }
}

/** Asks the person. It must return true only when the person approved this exact request. */
fun interface Approver {
    suspend fun approve(request: ConfirmationRequest): Boolean

    companion object {
        /** The default everywhere: nobody is asking, so the answer is no. */
        val DenyAll: Approver = Approver { false }
    }
}

/** The gate's verdict. Only [Approved] and [NotNeeded] let a tool run. */
sealed class GateDecision {
    /** Low and medium risk: nothing to ask. */
    object NotNeeded : GateDecision()
    object Approved : GateDecision()
    data class Declined(val reason: String) : GateDecision()

    val mayRun: Boolean get() = this is NotNeeded || this is Approved
}

object RiskGate {
    /** How long the dialog may wait for a person. After this the answer is "no". */
    const val DEFAULT_APPROVAL_TIMEOUT_MS = 60_000L

    suspend fun decide(
        valid: Validation.Valid,
        approver: Approver,
        timeoutMs: Long = DEFAULT_APPROVAL_TIMEOUT_MS
    ): GateDecision {
        if (!valid.spec.risk.needsConfirmation) return GateDecision.NotNeeded
        val request = ConfirmationRequest(valid.spec.name, valid.spec.description, valid.args, valid.spec.risk, valid.spec.expect)
        val answer: Boolean? = try {
            withTimeoutOrNull(timeoutMs) { approver.approve(request) }
        } catch (e: CancellationException) {
            throw e   // the screen or the job went away: the caller stops too, and nothing runs
        } catch (e: Exception) {
            return GateDecision.Declined("Could not ask for confirmation (${e.javaClass.simpleName}), so nothing ran.")
        }
        return when (answer) {
            true -> GateDecision.Approved
            false -> GateDecision.Declined("You declined, so nothing ran.")
            null -> GateDecision.Declined("No answer within ${timeoutMs / 1000} s, so nothing ran.")
        }
    }
}
