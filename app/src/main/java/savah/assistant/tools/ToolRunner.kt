package savah.assistant.tools

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/** What came back from asking the runner to run a call. Every report carries the [trace] of what the runner did. */
sealed class RunReport {
    abstract val ok: Boolean
    abstract val trace: List<TraceStep>
    abstract fun text(): String

    /** `proposed -> approved -> executed -> verified -> reported` */
    fun traceText(): String = trace.summary()

    data class Rejected(val tool: String, val errors: List<ArgError>, override val trace: List<TraceStep> = emptyList()) : RunReport() {
        override val ok: Boolean = false
        override fun text() = "Not run. The call is invalid:\n" + errors.joinToString("\n") { "- ${it.message}" }
    }

    /** A high-risk tool that was not approved (declined, no answer, nobody to ask). Nothing ran. */
    data class Declined(val tool: String, val reason: String, override val trace: List<TraceStep> = emptyList()) : RunReport() {
        override val ok: Boolean = false
        override fun text() = "Not run. '$tool' is high risk. $reason"
    }

    /**
     * The tool was started. [attempts] is how many tries it took, [millis] is the time of all tries together (without the check),
     * [verification] is what the tool's own check concluded (only looked at after a success).
     */
    data class Done(
        val tool: String,
        val result: ToolResult,
        val millis: Long,
        val attempts: Int = 1,
        val verification: Verification = Verification.NotChecked(),
        override val trace: List<TraceStep> = emptyList()
    ) : RunReport() {
        /** A run that succeeded but whose outcome was looked for and not seen is not ok. */
        override val ok: Boolean get() = result is ToolResult.Success && verification !is Verification.NotVerified

        private fun tries() = if (attempts > 1) " after $attempts attempts" else ""

        override fun text() = when (result) {
            is ToolResult.Success -> "${result.message} (${millis} ms)${tries()}" + when (verification) {
                is Verification.Verified -> "\nVerified: ${verification.message}"
                is Verification.NotVerified -> "\nNOT verified: ${verification.message}"
                is Verification.NotChecked -> ""
            }
            is ToolResult.Failure -> "${result.reason} (${millis} ms)${tries()}"
        }
    }

    /** One line for the Dev Console log. */
    fun logLine(): String = when (this) {
        is Rejected -> "$tool rejected: ${errors.firstOrNull()?.message ?: "unknown tool"}"
        is Declined -> "$tool not run: $reason"
        is Done -> when {
            result is ToolResult.Failure -> "$tool failed in $millis ms${if (attempts > 1) " after $attempts attempts" else ""}: ${result.reason}"
            verification is Verification.NotVerified -> "$tool ran but was not verified: ${verification.message}"
            else -> "$tool ok in $millis ms${if (attempts > 1) " after $attempts attempts" else ""}"
        }
    }
}

/**
 * The executor: validate, ask the [RiskGate], run with the tool's own timeout, retry what may be retried, then let the tool check
 * its own outcome. Every step is written to a trace, for example `proposed -> approved -> failed -> retried -> executed -> verified -> reported`.
 *
 * THE ONLY PATH to a tool's execute function in the app goes through the gate below (`tools/tool-checks` fails if another file calls it).
 * [approver] defaults to [Approver.DenyAll]: a caller that does not pass one can never run a high-risk tool.
 *
 * Retry rules (all tested):
 * - only a failure marked `retryable`, or a timeout, is retried; a crash or a plain failure is not;
 * - at most 1 + `spec.retries` tries, with a growing pause ([retryDelayMs] times the try number);
 * - **a high-risk tool is never retried**: your one yes covers one try;
 * - a failed check ("not verified") is reported, never retried, because repeating an action that did work could do it twice.
 */
object ToolRunner {
    /**
     * Runs one call and tells the [recorder] (the action log, Step 1.5) how it went. [replayOf] is the id of the saved action this
     * run repeats, or null. A recorder that fails never breaks the run: the report still comes back.
     */
    suspend fun run(
        registry: ToolRegistry,
        call: ToolCall,
        approver: Approver = Approver.DenyAll,
        approvalTimeoutMs: Long = RiskGate.DEFAULT_APPROVAL_TIMEOUT_MS,
        retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS,
        verifyTimeoutMs: Long = DEFAULT_VERIFY_TIMEOUT_MS,
        recorder: ActionRecorder = ActionRecorder.None,
        replayOf: Long? = null,
        nanoTime: () -> Long = System::nanoTime   // last, so a trailing lambda still means the clock
    ): RunReport {
        val report = runCore(registry, call, approver, approvalTimeoutMs, retryDelayMs, verifyTimeoutMs, nanoTime)
        try {
            recorder.record(call, report, replayOf)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The log is a helper. If it cannot write, the run itself is still reported.
        }
        return report
    }

    private suspend fun runCore(
        registry: ToolRegistry,
        call: ToolCall,
        approver: Approver,
        approvalTimeoutMs: Long,
        retryDelayMs: Long,
        verifyTimeoutMs: Long,
        nanoTime: () -> Long
    ): RunReport {
        val trace = ArrayList<TraceStep>()
        fun step(stage: Stage, detail: String = "") { trace += TraceStep(stage, detail) }
        step(Stage.PROPOSED, call.tool)

        val valid = when (val v = registry.validate(call)) {
            is Validation.Invalid -> {
                step(Stage.REJECTED, v.errors.firstOrNull()?.message.orEmpty()); step(Stage.REPORTED)
                return RunReport.Rejected(v.tool, v.errors, trace)
            }
            is Validation.Valid -> v
        }
        when (val gate = RiskGate.decide(valid, approver, approvalTimeoutMs)) {
            is GateDecision.Declined -> {
                step(Stage.DECLINED, gate.reason); step(Stage.REPORTED)
                return RunReport.Declined(valid.spec.name, gate.reason, trace)
            }
            GateDecision.Approved -> step(Stage.APPROVED, "you confirmed")
            GateDecision.NotNeeded -> step(Stage.APPROVED, "${valid.spec.risk.label} risk, no confirmation needed")
        }
        val tool = registry.get(valid.spec.name)
        if (tool == null) {
            step(Stage.REJECTED, "tool vanished"); step(Stage.REPORTED)
            return RunReport.Rejected(call.tool, emptyList(), trace)
        }

        // A high-risk tool gets exactly one try: the person's yes covers one try, never a repeat.
        val maxAttempts = if (valid.spec.risk.needsConfirmation) 1 else 1 + valid.spec.retries

        val start = nanoTime()
        var attempts = 0
        var result: ToolResult = ToolResult.Failure("Not run.")
        while (true) {
            attempts++
            val tried = attempt(tool, valid.spec, valid.args)
            val outcome = tried.result
            result = outcome
            if (outcome !is ToolResult.Failure) { step(Stage.EXECUTED, "try $attempts of $maxAttempts"); break }
            step(Stage.FAILED, "try $attempts: ${outcome.reason}")
            val mayRetry = (outcome.retryable || tried.timedOut) && attempts < maxAttempts
            if (!mayRetry) break
            step(Stage.RETRIED, "try ${attempts + 1} of $maxAttempts")
            if (retryDelayMs > 0) delay(retryDelayMs * attempts)
        }
        val millis = (nanoTime() - start) / 1_000_000

        var verification: Verification = Verification.NotChecked()
        val done = result
        if (done is ToolResult.Success) {
            verification = verifyOutcome(tool, valid.args, done, verifyTimeoutMs)
            when (val v = verification) {
                is Verification.Verified -> step(Stage.VERIFIED, v.message)
                is Verification.NotVerified -> step(Stage.NOT_VERIFIED, v.message)
                is Verification.NotChecked -> step(Stage.NOT_CHECKED, v.message)
            }
        }
        step(Stage.REPORTED)
        return RunReport.Done(valid.spec.name, result, millis, attempts, verification, trace)
    }

    const val DEFAULT_RETRY_DELAY_MS = 250L
    const val DEFAULT_VERIFY_TIMEOUT_MS = 4_000L

    private class Tried(val result: ToolResult, val timedOut: Boolean)

    /** One try, with the tool's own timeout. A tool that throws or hangs becomes a normal failure, never a crash. */
    private suspend fun attempt(tool: Tool, spec: ToolSpec, args: Map<String, Any?>): Tried = try {
        Tried(withTimeout(spec.timeoutMs) { tool.execute(args) }, false)
    } catch (e: TimeoutCancellationException) {
        Tried(ToolResult.Failure("Took longer than ${spec.timeoutMs} ms and was stopped."), true)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Tried(ToolResult.Failure("Crashed inside the tool: ${e.javaClass.simpleName}: ${e.message ?: ""}"), false)
    }

    /** The tool's own check. A check that crashes is "not checked" (not the tool's fault); one that never answers is "not verified". */
    private suspend fun verifyOutcome(tool: Tool, args: Map<String, Any?>, result: ToolResult.Success, timeoutMs: Long): Verification = try {
        withTimeoutOrNull(timeoutMs) { tool.verify(args, result) }
            ?: Verification.NotVerified("The check did not finish within $timeoutMs ms.")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Verification.NotChecked("The check itself failed (${e.javaClass.simpleName}).")
    }
}
